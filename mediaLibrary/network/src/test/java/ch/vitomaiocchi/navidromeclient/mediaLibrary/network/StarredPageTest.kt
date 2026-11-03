/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests how the starred fallback pages its rows, matching the local cache ordering and text matching.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.network

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class StarredPageTest {

    private data class Row(
        val name: String,
        val artist: String = "",
        val starredAt: Long? = null,
        val id: String = name,
    )

    private fun rows(vararg rows: Row): List<Row> = rows.toList()

    private fun page(
        all: List<Row>,
        order: SortOrder,
        query: String = "",
        offset: Int = 0,
        size: Int = Int.MAX_VALUE,
    ) = starredPage(
        all,
        order,
        query,
        { row, needle -> row.name.contains(needle, true) || row.artist.contains(needle, true) },
        Row::starredAt,
        Row::id,
        offset,
        size,
    )

    @Test
    fun `rows are ordered by their starred date instead of their wire order`() {
        val all = rows(Row("a", starredAt = 300), Row("b", starredAt = 100), Row("c", starredAt = 200))

        assertEquals(listOf("b", "c", "a"), page(all, SortOrder.ASCENDING).items.map { it.name })
        assertEquals(listOf("a", "c", "b"), page(all, SortOrder.DESCENDING).items.map { it.name })
    }

    @Test
    fun `rows with no starred date sort before dated ones when ascending`() {
        val all = rows(Row("dated", starredAt = 5), Row("undated", starredAt = null))

        assertEquals(listOf("undated", "dated"), page(all, SortOrder.ASCENDING).items.map { it.name })
    }

    @Test
    fun `rows starred at the same instant keep a stable id order in both directions`() {
        val all = rows(
            Row("c", starredAt = 7, id = "c"),
            Row("a", starredAt = 7, id = "a"),
            Row("b", starredAt = 7, id = "b"),
        )

        assertEquals(listOf("a", "b", "c"), page(all, SortOrder.ASCENDING).items.map { it.name })
        assertEquals(listOf("a", "b", "c"), page(all, SortOrder.DESCENDING).items.map { it.name })
    }

    @Test
    fun `paging over tied rows never repeats or skips a row`() {
        val all = rows(
            Row("d", starredAt = 7, id = "d"),
            Row("a", starredAt = 7, id = "a"),
            Row("c", starredAt = 8, id = "c"),
            Row("b", starredAt = 8, id = "b"),
        )

        val walked = (0 until 4).map { offset ->
            page(all, SortOrder.DESCENDING, offset = offset, size = 1).items.single().name
        }

        assertEquals(listOf("b", "c", "a", "d"), walked)
    }

    @Test
    fun `a query matches anywhere in the name or the artist`() {
        val all = rows(
            Row("Love Me Do", starredAt = 1),
            Row("Something", artist = "The Lovely Band", starredAt = 2),
            Row("Other", starredAt = 3),
        )

        assertEquals(listOf("love me do", "something"), page(all, SortOrder.ASCENDING, "LOVE").items.map { it.name.lowercase() })
    }

    @Test
    fun `a query with surrounding space is trimmed`() {
        val all = rows(Row("Love Me Do", starredAt = 1), Row("Other", starredAt = 2))

        assertEquals(1, page(all, SortOrder.ASCENDING, "  love  ").total)
    }

    @Test
    fun `paging reports the full match count and slices the ordered rows`() {
        val all = rows(Row("a", starredAt = 1), Row("b", starredAt = 2), Row("c", starredAt = 3))
        val result = page(all, SortOrder.DESCENDING, offset = 1, size = 1)

        assertEquals(3, result.total)
        assertEquals(listOf("b"), result.items.map { it.name })
    }
}
