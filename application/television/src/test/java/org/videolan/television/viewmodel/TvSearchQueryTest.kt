package org.videolan.television.viewmodel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvSearchQueryTest {
    @Test
    fun oneCjkCharacterCanSearchIncludingSupplementaryHan() {
        listOf(" 中 ", "𠀀", "あ", "カ", "한", "ㄅ").forEach { assertTrue(it, it.isTvSearchable()) }
    }

    @Test
    fun latinSearchStillRequiresTwoCharacters() {
        listOf("", "   ", "a", " é ", "😀").forEach { assertFalse(it, it.isTvSearchable()) }
        assertTrue("ab".isTvSearchable())
        assertTrue("éa".isTvSearchable())
    }
}
