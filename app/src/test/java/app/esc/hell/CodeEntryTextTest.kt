package app.esc.hell

import app.esc.hell.ui.protection.CodeEntryText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CodeEntryTextTest {
    private val both = CodeEntryText.BOTH

    @Test fun placeholderShowsTheLongestCode() {
        assertEquals("XXXXX-XXXXX-XXXXX-XXXXX", CodeEntryText.placeholder(both))
        assertEquals("XXXXX-XXXXX-XXXXX-XXXXX", CodeEntryText.placeholder(listOf(20)))
    }

    @Test fun bothLengthsNeverCountTowardTenOnly() {
        for (n in 0..10) assertFalse(CodeEntryText.counter(n, both).contains("of 10"))
        assertEquals("Friend code: 20 characters. One-time code: 10.", CodeEntryText.counter(0, both))
        assertEquals("11 of 20 characters", CodeEntryText.counter(11, both))
        assertEquals("20 of 20 characters", CodeEntryText.counter(20, both))
    }

    @Test fun singleLengthCountsToIt() {
        assertEquals("0 of 20 characters", CodeEntryText.counter(0, listOf(20)))
        assertEquals("7 of 10 characters", CodeEntryText.counter(7, listOf(10)))
    }

    @Test fun incompleteHintNamesBothCodes() {
        assertEquals("A friend code has 20 characters, a one-time code 10.", CodeEntryText.incomplete(both))
        assertEquals("Enter all 20 characters.", CodeEntryText.incomplete(listOf(20)))
    }
}
