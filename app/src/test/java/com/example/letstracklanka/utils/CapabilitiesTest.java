package com.example.letstracklanka.utils;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class CapabilitiesTest {

    private static final List<String> V5 = Arrays.asList("engine_cut", "geofence", "ignition_status", "live_tracking");
    private static final List<String> LK208 = Arrays.asList("geofence", "live_tracking", "low_battery_alert", "sos_button");

    @Test public void unknownList_keepsTodaysScreens_butHidesNewActions() {
        assertTrue(Capabilities.shows(null, Capabilities.IGNITION_STATUS));
        assertTrue(Capabilities.shows(null, Capabilities.POWER_CUT_ALERT));
        assertFalse(Capabilities.has(null, Capabilities.ENGINE_CUT));
    }

    @Test public void lk208_hidesIgnitionIdleAndPowerCut() {
        assertFalse(Capabilities.shows(LK208, Capabilities.IGNITION_STATUS));
        assertFalse(Capabilities.shows(LK208, Capabilities.IDLE_ALERT));
        assertFalse(Capabilities.shows(LK208, Capabilities.POWER_CUT_ALERT));
        assertTrue(Capabilities.shows(LK208, Capabilities.SOS_BUTTON));
        assertFalse(Capabilities.has(LK208, Capabilities.ENGINE_CUT));
    }

    @Test public void v5_showsIgnitionAndHasEngineCut() {
        assertTrue(Capabilities.shows(V5, Capabilities.IGNITION_STATUS));
        assertTrue(Capabilities.has(V5, Capabilities.ENGINE_CUT));
    }

    @Test public void knownEmptyList_hidesEverything() {
        assertFalse(Capabilities.shows(Collections.emptyList(), Capabilities.IGNITION_STATUS));
        assertFalse(Capabilities.has(Collections.emptyList(), Capabilities.ENGINE_CUT));
    }

    @Test public void unknownCode_isIgnored() {
        List<String> future = Arrays.asList("live_tracking", "tyre_pressure");
        assertTrue(Capabilities.shows(future, Capabilities.LIVE_TRACKING));
        assertFalse(Capabilities.has(future, Capabilities.ENGINE_CUT));
    }
}
