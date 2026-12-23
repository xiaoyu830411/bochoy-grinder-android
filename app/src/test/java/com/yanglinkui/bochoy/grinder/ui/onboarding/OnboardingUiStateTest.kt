package com.yanglinkui.bochoy.grinder.ui.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingUiStateTest {

    private val deviceA = DiscoveredGrinder("02:00:00:00:0A:12", "CRYSTAL-A12", -42)
    private val deviceB = DiscoveredGrinder("02:00:00:00:0B:07", "CRYSTAL-B07", -68)

    @Test
    fun `selecting device enables pairing with default name`() {
        val state = OnboardingUiState(defaultName = "厨房磨豆机").select(deviceA.transportAddress)

        assertTrue(state.canPair)
        assertEquals("厨房磨豆机", state.name)
        assertEquals(deviceA, state.selectedDevice(listOf(deviceA, deviceB)))
    }

    @Test
    fun `blank or whitespace name disables pairing`() {
        val state = OnboardingUiState(defaultName = "厨房磨豆机")
            .select(deviceA.transportAddress)
            .updateName("  \n\t ")

        assertFalse(state.canPair)
        assertEquals(state, state.pairStarted())
    }

    @Test
    fun `name input is limited to twenty unicode code points`() {
        val state = OnboardingUiState(defaultName = "厨房磨豆机")
            .updateName("磨".repeat(21))

        assertEquals("磨".repeat(20), state.name)
        assertEquals(20, state.name.codePointCount(0, state.name.length))
    }

    @Test
    fun `supplementary code points count as one and never split surrogate pairs`() {
        val emoji = "🚀" // rocket, 2 UTF-16 chars, 1 code point
        val state = OnboardingUiState(defaultName = "")
            .updateName("a".repeat(19) + emoji + emoji + "tail")

        assertEquals("a".repeat(19) + emoji, state.name)
        assertEquals(20, state.name.codePointCount(0, state.name.length))
        assertEquals(21, state.name.length)
    }

    @Test
    fun `rescan clears selection and error but keeps edited name`() {
        val state = OnboardingUiState(defaultName = "厨房磨豆机")
            .select(deviceA.transportAddress)
            .updateName("  吧台磨豆机  ")
            .pairStarted()
            .pairFinished(success = false)
            .rescanStarted()

        assertNull(state.selectedTransportAddress)
        assertEquals("  吧台磨豆机  ", state.name)
        assertFalse(state.showsPairingError)
        assertTrue(state.isScanSettling)
    }

    @Test
    fun `selecting device clears previous pairing error`() {
        val failed = OnboardingUiState(defaultName = "厨房磨豆机")
            .select(deviceA.transportAddress)
            .pairStarted()
            .pairFinished(success = false)

        assertTrue(failed.showsPairingError)
        assertTrue(failed.canPair)

        val reselected = failed.select(deviceB.transportAddress)
        assertFalse(reselected.showsPairingError)
        assertEquals(deviceB.transportAddress, reselected.selectedTransportAddress)
    }

    @Test
    fun `pairing lifecycle sends trimmed name readiness and blocks duplicate start`() {
        val ready = OnboardingUiState(defaultName = "  吧台磨豆机  ")
            .select(deviceA.transportAddress)
        assertEquals("吧台磨豆机", ready.trimmedName)

        val pairing = ready.pairStarted()
        assertTrue(pairing.isPairing)
        assertFalse(pairing.canPair)
        assertEquals(pairing, pairing.pairStarted())
        assertEquals(pairing, pairing.select(deviceB.transportAddress))

        val failed = pairing.pairFinished(success = false)
        assertFalse(failed.isPairing)
        assertTrue(failed.showsPairingError)

        val succeeded = pairing.pairFinished(success = true)
        assertFalse(succeeded.isPairing)
        assertFalse(succeeded.showsPairingError)
    }

    @Test
    fun `signal strength follows minus fifty five dBm threshold`() {
        assertEquals(GrinderSignalStrength.Strong, GrinderSignalStrength.fromRssi(-42))
        assertEquals(GrinderSignalStrength.Strong, GrinderSignalStrength.fromRssi(-55))
        assertEquals(GrinderSignalStrength.Good, GrinderSignalStrength.fromRssi(-56))
        assertEquals(GrinderSignalStrength.Good, GrinderSignalStrength.fromRssi(-68))
    }
}
