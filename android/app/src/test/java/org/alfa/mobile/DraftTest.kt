package org.alfa.mobile

import org.junit.Assert.*
import org.junit.Test

class DraftTest {
    @Test fun preserveExactInput() {
        val original = "دەستکارییان مەکە.\nقیمت.txt"
        assertFalse(canSave(original, original))
        assertTrue(canSave("$original ", original))
    }

    @Test fun neverEraseBySaving() {
        assertFalse(canSave("  \n", "old"))
        assertFalse(canSave("", "old"))
    }

    @Test fun boundSavedState() {
        assertTrue(canSave("ی".repeat(DRAFT_LIMIT), ""))
        assertFalse(canSave("ی".repeat(DRAFT_LIMIT + 1), ""))
    }
}
