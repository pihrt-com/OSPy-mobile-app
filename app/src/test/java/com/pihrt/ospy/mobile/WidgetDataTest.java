package com.pihrt.ospy.mobile;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class WidgetDataTest {
    @Test public void unavailableTemperatureDoesNotAppearAsReading() {
        assertFalse(WidgetData.valid(reading(-127), false));
        assertFalse(WidgetData.valid(reading(Double.NaN), false));
        assertTrue(WidgetData.valid(reading(-12.5), false));
    }

    @Test public void tankAcceptsBothEndpointsAndRejectsInvalidPercentages() {
        assertTrue(WidgetData.valid(reading(0), true));
        assertTrue(WidgetData.valid(reading(100), true));
        assertFalse(WidgetData.valid(reading(-1), true));
        assertFalse(WidgetData.valid(reading(101), true));
    }

    private WidgetData.Reading reading(double value) {
        return new WidgetData.Reading("sensor", "Sensor", value, Double.NaN);
    }
}
