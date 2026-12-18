package app.kholo.reader.recents

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentFolderTest {
    private fun file(uri: String, at: Long, folder: String = "") =
        RecentFile(uri, "doc-$uri", 10L, "PDF", at, folder = folder)

    @Test
    fun `folder survives saving and reading back`() {
        val saved = listOf(file("a", 1, folder = "Bills"), file("b", 2)).toJson()
        val read = recentsFromJson(saved).associateBy { it.uri }
        assertEquals("Bills", read.getValue("a").folder)
        assertEquals("", read.getValue("b").folder)
    }

    @Test
    fun `old saved list without folders still reads`() {
        val old = """[{"uri":"a","name":"x.pdf","size":5,"type":"PDF","openedAt":1,"favorite":false}]"""
        assertEquals("", recentsFromJson(old).single().folder)
    }

    @Test
    fun `opening a file again keeps its folder`() {
        val list = listOf(file("a", 1, folder = "Bills")).upsert(file("a", 5))
        assertEquals("Bills", list.single().folder)
    }

    @Test
    fun `files in a folder are never pushed out by new ones`() {
        var list = listOf(file("kept", 0, folder = "Tax"))
        for (i in 1..150) list = list.upsert(file("n$i", i.toLong()))
        assertTrue(list.any { it.uri == "kept" })
        assertEquals(101, list.size)
    }

    @Test
    fun `folders are listed once in name order`() {
        val list = listOf(file("a", 1, "tax"), file("b", 2, "Bills"), file("c", 3, "tax"), file("d", 4))
        assertEquals(listOf("Bills", "tax"), list.folders())
    }
}
