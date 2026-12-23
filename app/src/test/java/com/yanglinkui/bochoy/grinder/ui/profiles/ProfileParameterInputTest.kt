package com.yanglinkui.bochoy.grinder.ui.profiles

import com.yanglinkui.bochoy.grinder.domain.Bean
import com.yanglinkui.bochoy.grinder.domain.GrindParameters
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileParameterInputTest {

    @Test
    fun deviceParameterFiltersNonDigitsAndClampsToRanges() {
        assertEquals("1200", ProfileParameterInput.filterDeviceParameterInput("1,200abc"))
        assertNull(ProfileParameterInput.parseDeviceParameter("", GrindParameters.GRIND_RANGE))
        assertNull(ProfileParameterInput.parseDeviceParameter("abc", GrindParameters.GRIND_RANGE))
        assertEquals(1500, ProfileParameterInput.parseDeviceParameter("9999", GrindParameters.GRIND_RANGE))
        assertEquals(150, ProfileParameterInput.parseDeviceParameter("999", GrindParameters.FEED_RANGE))
        assertEquals(830, ProfileParameterInput.commitDeviceParameter("", previous = 830, GrindParameters.GRIND_RANGE))
        assertEquals(830, ProfileParameterInput.commitDeviceParameter("abc", previous = 830, GrindParameters.GRIND_RANGE))
    }

    @Test
    fun stepDeviceParameterStopsAtBounds() {
        assertEquals(0, ProfileParameterInput.stepDeviceParameter(0, -1, GrindParameters.MOTOR_RANGE))
        assertEquals(1500, ProfileParameterInput.stepDeviceParameter(1500, 1, GrindParameters.MOTOR_RANGE))
        assertEquals(1499, ProfileParameterInput.stepDeviceParameter(1500, -1, GrindParameters.MOTOR_RANGE))
        assertEquals(0, ProfileParameterInput.stepDeviceParameter(1, -1, GrindParameters.FEED_RANGE))
        assertEquals(150, ProfileParameterInput.stepDeviceParameter(149, 1, GrindParameters.FEED_RANGE))
    }

    @Test
    fun formatDeviceParameterHasNoGroupingSeparators() {
        assertEquals("0", ProfileParameterInput.formatDeviceParameter(0))
        assertEquals("1200", ProfileParameterInput.formatDeviceParameter(1200))
        assertEquals("1500", ProfileParameterInput.formatDeviceParameter(1500))
    }

    @Test
    fun doseInputNormalizesCommaAndAllowsOnlyOneDecimalSeparator() {
        assertEquals("18.5", ProfileParameterInput.filterDoseInput("18,5"))
        assertEquals("18.52", ProfileParameterInput.filterDoseInput("18.5.2"))
        assertEquals(".5", ProfileParameterInput.filterDoseInput(".5"))
    }

    @Test
    fun blankOrLoneDotDoseParsesToNull() {
        assertNull(ProfileParameterInput.parseDoseOrNull(""))
        assertNull(ProfileParameterInput.parseDoseOrNull("   "))
        assertNull(ProfileParameterInput.parseDoseOrNull("."))
        assertTrue(ProfileParameterInput.isDoseInputValid(""))
        assertTrue(ProfileParameterInput.isDoseInputValid("."))
        assertNull(ProfileParameterInput.normalizedDoseOrNull(""))
        assertNull(ProfileParameterInput.normalizedDoseOrNull("."))
    }

    @Test
    fun doseFormattingAndNormalization() {
        assertEquals("", ProfileParameterInput.formatDose(null))
        assertEquals("18", ProfileParameterInput.formatDose(18.0))
        assertEquals("18.5", ProfileParameterInput.formatDose(18.50))
        assertEquals("0.25", ProfileParameterInput.formatDose(0.25))
        assertEquals(1.0, ProfileParameterInput.normalizedDoseOrNull("0.2")!!, 0.0001)
        assertEquals(100.0, ProfileParameterInput.normalizedDoseOrNull("250")!!, 0.0001)
        assertFalse(ProfileParameterInput.isWithinDoseRange("0.5"))
        assertFalse(ProfileParameterInput.isWithinDoseRange("101"))
        assertTrue(ProfileParameterInput.isWithinDoseRange("18.5"))
    }

    @Test
    fun profileBeanNamesPreservesLinkOrder() {
        val a = Bean(name = "Ethiopia", color = "#4a6fa5")
        val b = Bean(name = "Colombia", color = "#a6533f")
        assertEquals(listOf("Colombia", "Ethiopia"), profileBeanNames(listOf(b.id, a.id, UUID.randomUUID()), listOf(a, b)))
        assertTrue(profileBeanNames(emptyList(), listOf(a)).isEmpty())
    }
}
