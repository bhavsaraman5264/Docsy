package app.kholo.reader.speech

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import app.kholo.reader.core.log.AppLog
import app.kholo.reader.core.log.LogTag
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Phone ka TTS itni der me taiyar na ho to maan lo ki hai hi nahi. */
private const val ENGINE_WAIT_MS = 8_000L

private val HINDI: Locale = Locale.forLanguageTag("hi-IN")
private val ENGLISH: Locale = Locale.forLanguageTag("en-IN")

/** Sunne ki raftaar. Button dabane par agli, aakhri ke baad pehli. */
val READ_SPEEDS = listOf(1f, 1.25f, 1.5f, 2f, 0.75f)

/** Document ka ek page ka text, jaisa bhi mile: PDF ka apna text ya scan ka OCR. */
fun interface PageTextSource {
    suspend fun text(page: Int): String
}

enum class ReadAloudProblem {
    /** Phone me koi text-to-speech app hi nahi. */
    NoEngine,

    /** Hindi ki awaaz phone me nahi. User use TTS settings se daal sakta hai. */
    NoHindiVoice,

    /** Kisi page par padhne laayak kuch nahi mila. */
    NoText,
}

sealed interface ReadAloudState {
    data object Idle : ReadAloudState

    /** [loading]: page ka text (ya scan ka OCR) aa raha hai. [playing] false matlab ruka hua. */
    data class Active(val page: Int, val pageCount: Int, val playing: Boolean, val loading: Boolean) : ReadAloudState

    data class Failed(val problem: ReadAloudProblem) : ReadAloudState
}

/**
 * Document bolkar sunana, phone ki apni awaaz se: koi model ya internet nahi. Poore app me ek hi chalta hai, isliye
 * notification (dekho [ReadAloudService]) aur screen dono isi ko dekhte hain.
 *
 * Page-page chalta hai. Page ka text [speechParts] me toota hai aur har hissa apni bhasha ki awaaz me bolta hai.
 * TTS me pause nahi hota, isliye Pause matlab rukna aur Resume matlab usi hisse se dobara.
 */
class ReadAloud(context: Context) {
    private val appContext = context.applicationContext

    /** Kharab page ya band hua PDF engine kuch bhi phenk sakta hai. App nahi girni chahiye: padhna bas ruk jata hai. */
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, error ->
            AppLog.w(LogTag.OPEN) { "read aloud stopped ${error.javaClass.simpleName}" }
            stop()
        },
    )
    private val audio: AudioManager? = appContext.getSystemService(AudioManager::class.java)

    private val _state = MutableStateFlow<ReadAloudState>(ReadAloudState.Idle)
    val state: StateFlow<ReadAloudState> = _state.asStateFlow()

    private val _speed = MutableStateFlow(READ_SPEEDS.first())
    val speed: StateFlow<Float> = _speed.asStateFlow()

    private var tts: TextToSpeech? = null
    private var owner: Any? = null
    private var source: PageTextSource? = null
    private var pageCount = 0
    private var page = 0
    private var parts: List<SpeechPart> = emptyList()
    private var part = 0
    private var spokeAnything = false
    private var loading: Job? = null

    /** Har stop/pause par badhta hai, taaki purane hisse ka "khatam" wala jawab naya kaam na chheda. */
    private var generation = 0
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    /** Call aaye ya doosri app gaana chalaye to hum ruk jaate hain. */
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener { change ->
            if (change < 0) scope.launch { pause() }
        }
        .build()

    /** [owner] ka document [fromPage] se padhna shuru. Pehle chal raha padhna band ho jata hai. */
    fun start(owner: Any, source: PageTextSource, fromPage: Int, pageCount: Int) {
        stop()
        this.owner = owner
        this.source = source
        this.pageCount = pageCount
        spokeAnything = false
        load(fromPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0)))
    }

    fun toggle() {
        val active = _state.value as? ReadAloudState.Active ?: return
        if (active.playing) pause() else resume()
    }

    fun pause() {
        val active = _state.value as? ReadAloudState.Active ?: return
        if (!active.playing) return
        generation++
        loading?.cancel()
        tts?.stop()
        audio?.abandonAudioFocusRequest(focus)
        _state.value = active.copy(playing = false, loading = false)
    }

    fun resume() {
        val active = _state.value as? ReadAloudState.Active ?: return
        if (active.playing) return
        if (parts.isEmpty()) load(page) else speakCurrent()
    }

    /** Agli raftaar. Bolta hissa nayi raftaar se dobara shuru hota hai. */
    fun nextSpeed() {
        val index = READ_SPEEDS.indexOf(_speed.value)
        _speed.value = READ_SPEEDS[(index + 1) % READ_SPEEDS.size]
        val active = _state.value as? ReadAloudState.Active ?: return
        if (active.playing && !active.loading) speakCurrent()
    }

    fun stop() {
        generation++
        loading?.cancel()
        owner = null
        source = null
        parts = emptyList()
        tts?.stop()
        tts?.shutdown()
        tts = null
        audio?.abandonAudioFocusRequest(focus)
        _state.value = ReadAloudState.Idle
    }

    /** Document band hua: uska padhna bhi band. Doosre document ka padhna chalta rahe. */
    fun stopIfOwner(owner: Any) {
        if (this.owner === owner) stop()
    }

    /** Galti ka message band karna. */
    fun dismiss() {
        if (_state.value is ReadAloudState.Failed) _state.value = ReadAloudState.Idle
    }

    /** [from] page se pehla page jisme kuch padhne laayak ho. Scan wale page ka OCR thoda samay leta hai. */
    private fun load(from: Int) {
        val pages = source ?: return
        generation++
        parts = emptyList()
        part = 0
        // Turant "chal raha hai": notification service isi ko dekh kar tay karti hai ki rehna hai ya nahi.
        _state.value = ReadAloudState.Active(from, pageCount, playing = true, loading = true)
        loading?.cancel()
        loading = scope.launch {
            if (engine() == null) {
                fail(ReadAloudProblem.NoEngine)
                return@launch
            }
            for (index in from until pageCount) {
                page = index
                _state.value = ReadAloudState.Active(index, pageCount, playing = true, loading = true)
                val found = speechParts(pages.text(index))
                if (found.isNotEmpty()) {
                    parts = found
                    speakCurrent()
                    return@launch
                }
            }
            finish()
        }
    }

    private fun speakCurrent() {
        val engine = tts ?: return
        val current = parts.getOrNull(part)
        if (current == null) {
            if (page + 1 < pageCount) load(page + 1) else finish()
            return
        }
        val result = engine.setLanguage(if (current.hindi) HINDI else ENGLISH)
        if (current.hindi && result < TextToSpeech.LANG_AVAILABLE) {
            fail(ReadAloudProblem.NoHindiVoice)
            return
        }
        audio?.requestAudioFocus(focus)
        engine.setSpeechRate(_speed.value)
        generation++
        engine.speak(current.text, TextToSpeech.QUEUE_FLUSH, null, "$generation")
        spokeAnything = true
        _state.value = ReadAloudState.Active(page, pageCount, playing = true, loading = false)
    }

    /** Ek hissa bol diya (ya usme galti thi): agla. */
    private fun onPartDone(id: String?) = scope.launch {
        if (id != "$generation") return@launch
        part++
        speakCurrent()
    }

    private fun finish() {
        val nothing = !spokeAnything
        stop()
        if (nothing) _state.value = ReadAloudState.Failed(ReadAloudProblem.NoText)
    }

    private fun fail(problem: ReadAloudProblem) {
        AppLog.w(LogTag.OPEN) { "read aloud failed $problem" }
        stop()
        _state.value = ReadAloudState.Failed(problem)
    }

    /** TTS pehli baar zaroorat par judta hai aur Stop par chhoot jata hai: chalu na ho to koi kharcha nahi. */
    private suspend fun engine(): TextToSpeech? {
        tts?.let { return it }
        val ready = CompletableDeferred<Boolean>()
        val created = TextToSpeech(appContext) { status -> ready.complete(status == TextToSpeech.SUCCESS) }
        val ok = try {
            withTimeoutOrNull(ENGINE_WAIT_MS) { ready.await() } == true
        } catch (cancel: CancellationException) {
            created.shutdown()
            throw cancel
        }
        if (!ok) {
            created.shutdown()
            return null
        }
        created.setAudioAttributes(attributes)
        created.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onDone(utteranceId: String?) {
                    onPartDone(utteranceId)
                }

                @Deprecated("Purane Android ke liye", ReplaceWith("onError(utteranceId, errorCode)"))
                override fun onError(utteranceId: String?) {
                    onPartDone(utteranceId)
                }
            },
        )
        tts = created
        return created
    }
}
