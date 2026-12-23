package com.yanglinkui.bochoy.grinder.domain

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GrinderDomainTest {

    @Test
    fun `grinder separates local UUID from unique transport address`() {
        val localId = UUID.randomUUID()
        val grinder = Grinder(id = localId, transportAddress = "C4:5B:12:34:56:78", name = "吧台磨")
        assertEquals(localId, grinder.id)
        assertEquals("C4:5B:12:34:56:78", grinder.transportAddress)
    }

    @Test
    fun `name is trimmed required and limited to twenty characters`() {
        assertEquals("吧台磨", GrinderRules.normalizeName("  吧台磨 \n"))

        for (bad in listOf("", "   ", "磨".repeat(21))) {
            try {
                GrinderRules.normalizeName(bad)
                throw AssertionError("Expected failure for '$bad'")
            } catch (e: DomainValidationException) {
                assertTrue(e.error == DomainError.BlankName || e.error == DomainError.NameTooLong)
            }
        }

        // Supplementary emoji count as one code point, not two UTF-16 chars.
        val emojiName = "😀".repeat(20)
        assertEquals(emojiName, GrinderRules.normalizeName(emojiName))
        assertEquals(20, GrinderRules.limitNameInput("😀".repeat(25)).codePointCount(0, 40))
    }

    @Test
    fun `transport address must not be blank`() {
        try {
            GrinderRules.normalizeTransportAddress("  ")
            throw AssertionError("Expected InvalidTransportAddress")
        } catch (e: DomainValidationException) {
            assertEquals(DomainError.InvalidTransportAddress, e.error)
        }
    }

    @Test
    fun `onboarding pairing state limits input and validates readiness`() {
        val state = OnboardingPairingState(defaultName = "厨房磨豆机")
        assertFalse(state.canPair)
        state.select("C4:5B:12:34:56:78")
        assertTrue(state.canPair)

        state.updateName("磨".repeat(25))
        assertEquals(20, state.name.length)
        assertEquals("磨".repeat(20), state.validatedNameOrNull())

        state.updateName("   ")
        assertFalse(state.canPair)
        assertNull(state.validatedNameOrNull())

        state.updateName("手冲磨")
        state.isPairing = true
        assertFalse(state.canPair)
    }
}
