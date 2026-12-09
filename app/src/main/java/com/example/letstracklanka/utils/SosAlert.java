package com.example.letstracklanka.utils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * An SOS push (API SosPushMessage): the tracker's SOS button or the app's SOS button was pressed on a vehicle.
 *
 * The push data reaches the app two ways, both as plain string key/values: in onMessageReceived while the app is
 * open, and as extras on the launch intent when the customer taps a notification Android drew itself.
 *
 * Security: SplashActivity is exported (it is the launcher), so any app on the phone can start it with these
 * extras. Everything here is therefore treated as an untrusted hint:
 *   - only a well-formed vehicle id and a recent time are accepted (older than {@link #MAX_AGE} or from the
 *     future is dropped, so an old notification never raises a fresh-looking alarm);
 *   - HomeActivity acts on it only for a vehicle in the signed-in customer's own dashboard list;
 *   - nothing here sends, calls or changes anything: it focuses the map and shows a banner. Call 119 opens the
 *     dialer and never places the call.
 *
 * The keys are a contract with the API (only ever added to, never renamed).
 */
public final class SosAlert {

    public static final String KEY_TYPE = "type";
    public static final String KEY_SOURCE = "source";
    public static final String KEY_VEHICLE_ID = "vehicleId";
    public static final String KEY_VEHICLE_NUMBER = "vehicleNumber";
    public static final String KEY_TRIGGERED_AT = "triggeredAt";
    public static final String KEY_LATITUDE = "latitude";
    public static final String KEY_LONGITUDE = "longitude";

    public static final String TYPE_SOS = "sos";
    public static final String SOURCE_APP = "app";
    public static final String SOURCE_DEVICE = "device";

    /** After this the banner goes and an SOS tap just opens the vehicle like any other. */
    public static final Duration MAX_AGE = Duration.ofMinutes(60);
    /** Phone clocks drift; a time a little ahead of ours is still fine. */
    private static final Duration CLOCK_SKEW = Duration.ofMinutes(2);

    public final String vehicleId;
    public final boolean fromApp;
    public final Instant triggeredAt;
    @Nullable public final String vehicleNumber;
    @Nullable public final Double latitude;
    @Nullable public final Double longitude;

    private SosAlert(String vehicleId, boolean fromApp, Instant triggeredAt, @Nullable String vehicleNumber,
                     @Nullable Double latitude, @Nullable Double longitude) {
        this.vehicleId = vehicleId;
        this.fromApp = fromApp;
        this.triggeredAt = triggeredAt;
        this.vehicleNumber = vehicleNumber;
        this.latitude = latitude;
        this.longitude = longitude;
    }

    /** The SOS in this push data, or null when it is not an SOS or does not pass the checks above. */
    @Nullable
    public static SosAlert from(@Nullable Map<String, String> data, @NonNull Instant now) {
        if (data == null || !TYPE_SOS.equals(data.get(KEY_TYPE))) return null;

        String vehicleId = data.get(KEY_VEHICLE_ID);
        if (vehicleId == null) return null;
        try {
            vehicleId = UUID.fromString(vehicleId.trim()).toString();
        } catch (IllegalArgumentException e) {
            return null;
        }

        Instant at;
        try {
            String raw = data.get(KEY_TRIGGERED_AT);
            if (raw == null) return null;
            at = OffsetDateTime.parse(raw.trim()).toInstant();
        } catch (Exception e) {
            return null;
        }
        if (at.isAfter(now.plus(CLOCK_SKEW)) || at.isBefore(now.minus(MAX_AGE))) return null;

        Double lat = coordinate(data.get(KEY_LATITUDE), 90);
        Double lng = coordinate(data.get(KEY_LONGITUDE), 180);
        if (lat == null || lng == null) {   // both or neither
            lat = null;
            lng = null;
        }

        String plate = data.get(KEY_VEHICLE_NUMBER);
        if (plate != null) {
            plate = plate.trim();
            if (plate.isEmpty() || plate.length() > 20) plate = null;
        }

        return new SosAlert(vehicleId, SOURCE_APP.equals(data.get(KEY_SOURCE)), at, plate, lat, lng);
    }

    /** Still recent enough to show the banner. */
    public boolean isCurrent(@NonNull Instant now) {
        return !triggeredAt.isBefore(now.minus(MAX_AGE));
    }

    public boolean isFor(@Nullable String otherVehicleId) {
        return otherVehicleId != null && vehicleId.equalsIgnoreCase(otherVehicleId.trim());
    }

    public boolean hasPosition() {
        return latitude != null && longitude != null;
    }

    /** The same keys the API sends, to pass this SOS on in an intent or a saved state. */
    @NonNull
    public Map<String, String> toData() {
        Map<String, String> m = new HashMap<>();
        m.put(KEY_TYPE, TYPE_SOS);
        m.put(KEY_SOURCE, fromApp ? SOURCE_APP : SOURCE_DEVICE);
        m.put(KEY_VEHICLE_ID, vehicleId);
        m.put(KEY_TRIGGERED_AT, triggeredAt.toString());
        if (vehicleNumber != null) m.put(KEY_VEHICLE_NUMBER, vehicleNumber);
        if (hasPosition()) {
            m.put(KEY_LATITUDE, String.valueOf(latitude));
            m.put(KEY_LONGITUDE, String.valueOf(longitude));
        }
        return m;
    }

    @Nullable
    private static Double coordinate(@Nullable String raw, double limit) {
        if (raw == null) return null;
        try {
            double v = Double.parseDouble(raw.trim());
            return Double.isNaN(v) || Math.abs(v) > limit ? null : v;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ── Hand-off from the launcher to Home ──────────────────────────────────

    @Nullable private static volatile SosAlert pending;

    /**
     * SplashActivity hands the SOS on here; HomeActivity takes it once the customer is signed in, whichever way
     * they get there (straight to Home, or through RouteAfterLoginActivity). Memory only, never stored.
     */
    public static synchronized void offer(@Nullable SosAlert sos) {
        if (sos != null) pending = sos;
    }

    @Nullable
    public static synchronized SosAlert take() {
        SosAlert s = pending;
        pending = null;
        return s;
    }
}
