package com.example.scanpro.feature.phonepdfs

import org.junit.Assert.assertEquals
import org.junit.Test

/** Files > Made with tools: the search by name and the three sort orders of its control row. */
class MadeWithToolsSortTest {
    private data class F(val name: String, val size: Long, val time: Long)
    private val files = listOf(F("b merged.pdf", 30, 200), F("A compressed.pdf", 10, 300), F("c signed.pdf", 20, 100))
    private fun order(query: String, sort: MadeSort, ascending: Boolean) =
        files.matchingAndSorted(query, sort, ascending, { it.name }, { it.size }, { it.time }).map { it.name.first().lowercaseChar() }

    @Test fun dateNewestFirstByDefault() = assertEquals(listOf('a', 'b', 'c'), order("", MadeSort.DATE, MadeSort.DATE.defaultAscending))
    @Test fun nameIgnoresCase() = assertEquals(listOf('a', 'b', 'c'), order("", MadeSort.NAME, MadeSort.NAME.defaultAscending))
    @Test fun sizeLargestFirstByDefault() = assertEquals(listOf('b', 'c', 'a'), order("", MadeSort.SIZE, MadeSort.SIZE.defaultAscending))
    @Test fun theDirectionTurnsRound() = assertEquals(listOf('c', 'b', 'a'), order("", MadeSort.DATE, true))
    @Test fun searchMatchesPartOfTheNameWhateverTheCase() = assertEquals(listOf('a'), order(" COMPRESS ", MadeSort.DATE, false))
    @Test fun noMatchGivesAnEmptyList() = assertEquals(emptyList<Char>(), order("zebra", MadeSort.DATE, false))
}
