package app.kholo.reader.tools

import kotlin.math.abs

/**
 * Kata hua page kis taraf ghumana hai ki seedha ho. Extension ka `pageTurn` (scanCrop.ts) bilkul yahi hai.
 *
 * Text ki lines ki disha akshar ke padosi batate hain: akshar ke beech ka faasla lines ke beech se chhota hota hai.
 * Bagal wale page me kaun sa sira upar hai, yeh line shuru hone ki jagah batati hai: lines seedhe hashiye se shuru
 * hoti hain aur aage-peeche khatam. Ulta (180) yahan se kabhi nahi: daayen amount wale bill isse dhokha dete hain.
 * Woh faisla text padhne wala (ML Kit) ya user karta hai.
 */

/** [sideways]: lines upar-neeche chalti hain; null jab text itna kam ho ki pata na chale. [turn] ghadi ki disha me. */
internal class TurnGuess(val sideways: Boolean?, val turn: Int, val sure: Boolean)

/** Ek dabba: left, top, right, bottom. */
private const val BOX = 4
private const val TOP = 1
private const val RIGHT = 2
private const val BOTTOM = 3

/** Shuru wala hashiya doosre se itna seedha ho. */
private const val ALIGN_GAIN = 2f
private const val MIN_TEXT_LINES = 4
private const val TURN_INK = 0.6f
private const val TURN_REACH = 4
private const val TURN_MIN_GROUND = 90

/** Akshar ya shabd page ke chhote kinare ke is hisse se chhote hote hain. */
private const val PIECE_MAX = 0.05f
private const val MIN_PIECES = 30
private const val MIN_PIECE_PIXELS = 3

/** Padosi line ke saath milte hain: ek taraf doosri se itne zyada. */
private const val NEIGHBOUR_GAIN = 1.5f
private const val NEIGHBOUR_REACH = 0.06f
private const val LINE_SHARE = 0.5f

internal const val QUARTER = 90
internal const val THREE_QUARTERS = 270

internal fun pageTurn(argb: IntArray, width: Int, height: Int): TurnGuess {
    val ink = turnInk(argb, width, height)
    val sideways = lineAxis(ink, width, height) ?: return TurnGuess(null, 0, false)
    val profile = FloatArray(if (sideways) width else height)
    for (y in 0 until height) {
        for (x in 0 until width) if (ink[y * width + x].toInt() != 0) profile[if (sideways) x else y]++
    }
    // Kam lines par dono ek jaise bhatakte maane jaate hain: tab koi pakka faisla nahi.
    val (start, end) = lineEnds(ink, width, height, profile, sideways) ?: (1f to 1f)
    val startsFirst = start * ALIGN_GAIN < end
    val startsLast = end * ALIGN_GAIN < start
    return when {
        !sideways -> TurnGuess(false, 0, startsFirst)
        // Upar se shuru hoti khadi lines upar se neeche padhi jati hain: page chauthai ghadi ki disha me ghuma tha.
        startsFirst -> TurnGuess(true, THREE_QUARTERS, true)
        startsLast -> TurnGuess(true, QUARTER, true)
        else -> TurnGuess(true, THREE_QUARTERS, false)
    }
}

/** Syahi: paas ke sabse ujle pixel se kaafi gehra pixel, jab woh ujla hissa kaagaz ho. */
private fun turnInk(argb: IntArray, width: Int, height: Int): ByteArray {
    val gray = IntArray(argb.size) { luma((argb[it] shr 16) and 0xFF, (argb[it] shr 8) and 0xFF, argb[it] and 0xFF) }
    val across = IntArray(gray.size)
    for (y in 0 until height) {
        for (x in 0 until width) {
            var best = 0
            for (k in maxOf(0, x - TURN_REACH)..minOf(width - 1, x + TURN_REACH)) {
                best = maxOf(best, gray[y * width + k])
            }
            across[y * width + x] = best
        }
    }
    return ByteArray(gray.size) { at ->
        val x = at % width
        val y = at / width
        var ground = 0
        for (k in maxOf(0, y - TURN_REACH)..minOf(height - 1, y + TURN_REACH)) {
            ground = maxOf(ground, across[k * width + x])
        }
        if (ground >= TURN_MIN_GROUND && gray[at] < ground * TURN_INK) 1 else 0
    }
}

/**
 * Lines kis disha me chalti hain: har akshar ya shabd apne sabse paas wale padosi ke saath ek hi line me hota hai.
 * Faasla kinare se kinare tak, aaju-baaju ya upar-neeche wale tukdon ke beech. Khadi lines par true, saaf na ho
 * to null.
 */
private fun lineAxis(ink: ByteArray, width: Int, height: Int): Boolean? {
    val short = minOf(width, height)
    val boxes = pieces(ink, width, height, short * PIECE_MAX)
    if (boxes.size / BOX < MIN_PIECES) return null
    val reach = short * NEIGHBOUR_REACH
    val cell = kotlin.math.ceil(reach).toInt().coerceAtLeast(1)
    val cols = (width + cell - 1) / cell
    val grid = HashMap<Int, MutableList<Int>>()
    fun keyOf(k: Int): Int {
        val row = (boxes[k + TOP] + boxes[k + BOTTOM]) / 2 / cell
        return row * cols + (boxes[k] + boxes[k + RIGHT]) / 2 / cell
    }
    for (k in boxes.indices step BOX) grid.getOrPut(keyOf(k)) { ArrayList() } += k
    var across = 0
    var down = 0
    for (k in boxes.indices step BOX) {
        when (nearestWay(boxes, k, grid, cols, cell, reach)) {
            1 -> across++
            2 -> down++
        }
    }
    return when {
        across >= down * NEIGHBOUR_GAIN -> false
        down >= across * NEIGHBOUR_GAIN -> true
        else -> null
    }
}

/** Sabse paas wala padosi kis taraf: 1 aaju-baaju, 2 upar-neeche, 0 koi nahi. */
private fun nearestWay(boxes: IntArray, k: Int, grid: Map<Int, List<Int>>, cols: Int, cell: Int, reach: Float): Int {
    val left = boxes[k]
    val top = boxes[k + 1]
    val right = boxes[k + 2]
    val bottom = boxes[k + 3]
    val gx = (left + right) / 2 / cell
    val gy = (top + bottom) / 2 / cell
    var best = reach
    var way = 0
    for (dy in -1..1) {
        for (dx in -1..1) {
            for (other in grid[(gy + dy) * cols + gx + dx].orEmpty()) {
                if (other == k) continue
                val gapX = (maxOf(boxes[other], left) - minOf(boxes[other + 2], right)).toFloat()
                val gapY = (maxOf(boxes[other + 1], top) - minOf(boxes[other + 3], bottom)).toFloat()
                // Aaju-baaju: panktiyan saajhi. Upar-neeche: column saajhe.
                if (gapY < 0 && gapX >= 0 && gapX < best) {
                    best = gapX
                    way = 1
                } else if (gapX < 0 && gapY >= 0 && gapY < best) {
                    best = gapY
                    way = 2
                }
            }
        }
    }
    return way
}

/** Syahi ke jude tukdon ke dabbe (left, top, right, bottom lagatar), jo [maxSize] se chhote hon. */
private fun pieces(ink: ByteArray, width: Int, height: Int, maxSize: Float): IntArray {
    val boxes = ArrayList<Int>()
    val seen = BooleanArray(ink.size)
    val queue = IntArray(ink.size)
    for (start in ink.indices) {
        if (ink[start].toInt() == 0 || seen[start]) continue
        var tail = 0
        queue[tail++] = start
        seen[start] = true
        var left = width
        var right = 0
        var top = height
        var bottom = 0
        var head = 0
        while (head < tail) {
            val at = queue[head++]
            val x = at % width
            val y = at / width
            left = minOf(left, x)
            right = maxOf(right, x)
            top = minOf(top, y)
            bottom = maxOf(bottom, y)
            for (dy in -1..1) {
                for (dx in -1..1) {
                    val nx = x + dx
                    val ny = y + dy
                    if (nx !in 0 until width || ny !in 0 until height) continue
                    val near = ny * width + nx
                    if (ink[near].toInt() != 0 && !seen[near]) {
                        seen[near] = true
                        queue[tail++] = near
                    }
                }
            }
        }
        if (tail >= MIN_PIECE_PIXELS && maxOf(right - left, bottom - top) + 1 <= maxSize) {
            boxes += listOf(left, top, right, bottom)
        }
    }
    return boxes.toIntArray()
}

/** Har line ki syahi kahan shuru aur khatam hoti hai; shuruaat aur ant kitne bhatakte hain. Kam lines par null. */
private fun lineEnds(
    ink: ByteArray,
    width: Int,
    height: Int,
    profile: FloatArray,
    sideways: Boolean,
): Pair<Float, Float>? {
    val mean = profile.average().toFloat()
    val starts = ArrayList<Int>()
    val ends = ArrayList<Int>()
    val length = if (sideways) height else width
    var from = -1
    for (at in 0..profile.size) {
        val inLine = at < profile.size && profile[at] > mean * LINE_SHARE
        if (inLine && from < 0) from = at
        if (!inLine && from >= 0) {
            var first = length
            var last = -1
            for (band in from until at) {
                for (along in 0 until length) {
                    val lit = if (sideways) ink[along * width + band] else ink[band * width + along]
                    if (lit.toInt() == 0) continue
                    first = minOf(first, along)
                    last = maxOf(last, along)
                }
            }
            if (last >= 0 && at - from >= 2) {
                starts += first
                ends += last
            }
            from = -1
        }
    }
    return if (starts.size < MIN_TEXT_LINES) null else wander(starts) to wander(ends)
}

private fun wander(values: List<Int>): Float {
    val sorted = values.sorted()
    val middle = sorted[sorted.size / 2]
    return sorted.map { abs(it - middle) }.sorted()[sorted.size / 2] + 1f
}
