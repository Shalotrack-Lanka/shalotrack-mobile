package com.example.letstracklanka.utils;

import androidx.annotation.Nullable;

import java.util.Collection;

/**
 * What a vehicle's tracker can do, as the API returns it in "capabilities" (vehicle list, dashboard, vehicle
 * detail and alert settings). The ERP decides what each device type was sold with and the API keeps only what
 * the tracker's protocol can really do, so the app never decides by device name.
 *
 * Two questions, on purpose:
 *  - {@link #shows} for things the app ALREADY shows today (ignition, idle, power cut). An unknown list (null:
 *    an older API, or a device type not set up in the ERP yet) keeps today's screens.
 *  - {@link #has} for NEW actions (engine cut). Unknown means hidden: a button that can stop a vehicle is never
 *    shown on a guess.
 *
 * The server checks every rule again; the app only hides and shows. A code the app does not know is ignored.
 */
public final class Capabilities {

    public static final String LIVE_TRACKING = "live_tracking";
    public static final String GEOFENCE = "geofence";
    public static final String OVERSPEED = "overspeed";
    public static final String IGNITION_STATUS = "ignition_status";
    public static final String IDLE_ALERT = "idle_alert";
    public static final String POWER_CUT_ALERT = "power_cut_alert";
    public static final String LOW_BATTERY_ALERT = "low_battery_alert";
    public static final String SOS_BUTTON = "sos_button";
    public static final String ENGINE_CUT = "engine_cut";
    public static final String DOOR_ALARM = "door_alarm";
    public static final String FUEL_LEVEL = "fuel_level";
    public static final String KEY_FOB = "key_fob";

    private Capabilities() {
    }

    /** For features the app already shows: true when the list is unknown, or known and holds the code. */
    public static boolean shows(@Nullable Collection<String> capabilities, String code) {
        return capabilities == null || capabilities.contains(code);
    }

    /** For new actions: true only when the list is known and holds the code. */
    public static boolean has(@Nullable Collection<String> capabilities, String code) {
        return capabilities != null && capabilities.contains(code);
    }
}
