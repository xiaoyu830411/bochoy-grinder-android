package com.yanglinkui.bochoy.grinder.ui.safety

import com.yanglinkui.bochoy.grinder.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyPresentationTest {

    @Test
    fun `real mode without acknowledgment requires safety reminder`() {
        assertTrue(
            SafetyPresentation.shouldRequireAcknowledgment(
                isRealMode = true,
                acknowledgedVersion = 0,
            ),
        )
    }

    @Test
    fun `demo mode never automatically requires safety reminder`() {
        assertFalse(
            SafetyPresentation.shouldRequireAcknowledgment(
                isRealMode = false,
                acknowledgedVersion = 0,
            ),
        )
    }

    @Test
    fun `acknowledging current version dismisses prompt until content version increases`() {
        assertFalse(
            SafetyPresentation.shouldRequireAcknowledgment(
                isRealMode = true,
                acknowledgedVersion = 1,
                currentVersion = 1,
            ),
        )
        assertTrue(
            SafetyPresentation.shouldRequireAcknowledgment(
                isRealMode = true,
                acknowledgedVersion = 1,
                currentVersion = 2,
            ),
        )
        assertFalse(
            SafetyPresentation.shouldRequireAcknowledgment(
                isRealMode = true,
                acknowledgedVersion = 2,
                currentVersion = 2,
            ),
        )
    }

    @Test
    fun `safety content structure matches frozen iOS order and copy keys`() {
        assertEquals(R.string.safety_compatibility, SafetyPresentation.compatibilityRes)
        assertEquals(
            listOf(
                SafetyPointKind.Monitor,
                SafetyPointKind.Bluetooth,
                SafetyPointKind.Stop,
                SafetyPointKind.Manual,
            ),
            SafetyPresentation.orderedPoints,
        )
        assertEquals(R.string.safety_monitor_title, SafetyPointKind.Monitor.titleRes)
        assertEquals(R.string.safety_monitor_body, SafetyPointKind.Monitor.detailRes)
        assertEquals(R.string.safety_bluetooth_title, SafetyPointKind.Bluetooth.titleRes)
        assertEquals(R.string.safety_bluetooth_body, SafetyPointKind.Bluetooth.detailRes)
        assertEquals(R.string.safety_stop_title, SafetyPointKind.Stop.titleRes)
        assertEquals(R.string.safety_stop_body, SafetyPointKind.Stop.detailRes)
        assertEquals(R.string.safety_manual_title, SafetyPointKind.Manual.titleRes)
        assertEquals(R.string.safety_manual_body, SafetyPointKind.Manual.detailRes)
    }
}
