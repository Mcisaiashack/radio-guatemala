package com.israelchoxom.radiogt

import org.junit.Assert.*
import org.junit.Test

class UpdateTest {
    @Test fun versions() {
        assertTrue(Update.isNewer("v1.0.1", "1.0.0"))
        assertTrue(Update.isNewer("v1.10", "1.9.9"))
        assertFalse(Update.isNewer("v1.0.0", "1.0.0"))
        assertFalse(Update.isNewer("v0.9", "1.0.0"))
    }
}
