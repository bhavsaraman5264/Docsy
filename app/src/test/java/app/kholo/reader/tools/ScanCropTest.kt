package app.kholo.reader.tools

import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Kaagaz dhoondhne ki jaanch nakli photo par: farsh, tirchha kaagaz, us par text. Extension ke test jaisa. */
class ScanCropTest {
    private val width = 480
    private val height = 640

    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    private val granite = { x: Int, y: Int ->
        val v = 50 + ((x * 7919 + y * 104729) % 97) * 40 / 97
        rgb(v, v, v + 4)
    }

    /** Photo: charon taraf [floor], [corners] wala kaagaz, kaagaz par text ki lines. */
    private fun photo(corners: FloatArray, floor: (Int, Int) -> Int): IntArray {
        val ax = corners[0]
        val ay = corners[1]
        val bx = corners[2]
        val by = corners[3]
        val dx = corners[6]
        val dy = corners[7]
        val ux = bx - ax
        val uy = by - ay
        val vx = dx - ax
        val vy = dy - ay
        val det = ux * vy - uy * vx
        return IntArray(width * height) { at ->
            val x = at % width
            val y = at / width
            if (!inside(corners, x.toFloat(), y.toFloat())) return@IntArray floor(x, y)
            val s = ((x - ax) * vy - (y - ay) * vx) / det
            val t = (ux * (y - ay) - uy * (x - ax)) / det
            val line = (t * 40).roundToInt()
            val across = s > 0.1f && s < 0.85f && (s * 60).toInt() % 7 != 6
            val text = across && t > 0.08f && t < 0.92f && abs(t * 40 - line) < 0.06f
            if (text) rgb(40, 40, 50) else rgb(232, 234, 244)
        }
    }

    private fun inside(c: FloatArray, x: Float, y: Float): Boolean = (0 until 4).all { k ->
        val n = (k + 1) % 4
        (c[n * 2] - c[k * 2]) * (y - c[k * 2 + 1]) - (c[n * 2 + 1] - c[k * 2 + 1]) * (x - c[k * 2]) >= 0
    }

    private fun assertClose(found: FloatArray?, expected: FloatArray, within: Float) {
        assertNotNull(found)
        for (i in expected.indices) {
            assertTrue("corner $i: ${found!![i]} vs ${expected[i]}", abs(found[i] - expected[i]) < within)
        }
    }

    @Test
    fun `finds a tilted sheet on a dark grainy floor`() {
        val sheet = floatArrayOf(70f, 90f, 400f, 70f, 420f, 560f, 60f, 590f)
        assertClose(findPaper(photo(sheet, granite), width, height), sheet, 9f)
    }

    @Test
    fun `finds a sheet on a light floor a little darker than the paper`() {
        val sheet = floatArrayOf(90f, 60f, 410f, 80f, 395f, 600f, 75f, 585f)
        assertClose(findPaper(photo(sheet) { _, _ -> rgb(196, 192, 186) }, width, height), sheet, 9f)
    }

    @Test
    fun `a sheet running out of the bottom is cut at the photo edge`() {
        val sheet = floatArrayOf(80f, 120f, 420f, 110f, 430f, 700f, 70f, 700f)
        val found = findPaper(photo(sheet, granite), width, height)
        assertNotNull(found)
        assertTrue(found!![5] > height - 8)
        assertTrue(found[7] > height - 8)
        assertTrue(abs(found[1] - 120) < 9)
    }

    @Test
    fun `a normal page with a printed table is never cut`() {
        val white = rgb(255, 255, 255)
        val dark = rgb(20, 20, 20)
        val page = IntArray(width * height) { at ->
            val x = at % width
            val y = at / width
            val rule = (y == 150 || y == 151 || y == 450 || y == 451) && x in 60..420
            val side = (x == 60 || x == 61 || x == 420 || x == 421) && y in 150..451
            val text = y % 18 < 2 && y in 171..429 && x in 81..399 && (x / 9) % 6 != 5
            if (rule || side || text) dark else white
        }
        assertNull(findPaper(page, width, height))
    }

    @Test
    fun `a photo that is already just the page is left alone`() {
        assertNull(findPaper(IntArray(width * height) { rgb(240, 240, 240) }, width, height))
    }

    @Test
    fun `two separate bills become two pages, the top one first`() {
        val top = floatArrayOf(120f, 40f, 360f, 40f, 360f, 290f, 120f, 290f)
        val bottom = floatArrayOf(110f, 350f, 370f, 345f, 375f, 610f, 115f, 615f)
        val first = photo(bottom, granite)
        val second = photo(top) { _, _ -> 0 }
        val both = IntArray(first.size) { if (second[it] != 0) second[it] else first[it] }
        val found = findPapers(both, width, height)
        assertEquals(2, found.size)
        assertTrue(found[0][1] < found[1][1])
    }

    @Test
    fun `one sheet stays one page`() {
        val sheet = floatArrayOf(70f, 90f, 400f, 70f, 420f, 560f, 60f, 590f)
        assertEquals(1, findPapers(photo(sheet, granite), width, height).size)
    }

    @Test
    fun `a photo without writing is not cut`() {
        val plain = IntArray(width * height) { at ->
            val x = at % width
            val y = at / width
            if (x in 101..379 && y in 101..539) rgb(235, 235, 240) else granite(x, y)
        }
        assertTrue(findPapers(plain, width, height).isEmpty())
    }

    /** Baayen se shuru hoti text lines ka page, [turn] degree ghadi ki disha me ghuma hua. */
    private fun textPage(turn: Int): Triple<IntArray, Int, Int> {
        val w = 300
        val h = 420
        val upright = IntArray(w * h) { rgb(240, 240, 240) }
        for (line in 0 until 22) {
            val length = 120 + (line * 53) % 140
            for (x in 30 until 30 + length) {
                if ((x / 5) % 4 == 3) continue
                for (k in 0 until 4) upright[(30 + line * 17 + k) * w + x] = rgb(30, 30, 30)
            }
        }
        if (turn == 0) return Triple(upright, w, h)
        val out = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val nx = if (turn == 90) h - 1 - y else y
                val ny = if (turn == 90) x else w - 1 - x
                out[ny * h + nx] = upright[y * w + x]
            }
        }
        return Triple(out, h, w)
    }

    @Test
    fun `a sideways page is turned upright and an upright one is left`() {
        val (upright, uw, uh) = textPage(0)
        val straight = pageTurn(upright, uw, uh)
        assertEquals(false, straight.sideways)
        assertEquals(0, straight.turn)
        val (right, rw, rh) = textPage(90)
        val turnedRight = pageTurn(right, rw, rh)
        assertEquals(true, turnedRight.sideways)
        assertEquals(270, turnedRight.turn)
        val (left, lw, lh) = textPage(270)
        val turnedLeft = pageTurn(left, lw, lh)
        assertEquals(true, turnedLeft.sideways)
        assertEquals(90, turnedLeft.turn)
    }

    @Test
    fun `the straight page takes the longer of opposite sides`() {
        assertArrayEquals(intArrayOf(50, 40), paperSize(floatArrayOf(0f, 0f, 50f, 0f, 48f, 40f, 2f, 38f)))
    }
}
