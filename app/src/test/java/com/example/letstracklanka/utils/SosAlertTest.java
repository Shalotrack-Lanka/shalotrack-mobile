package com.example.letstracklanka.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

public class SosAlertTest {

    private static final Instant NOW = Instant.parse("2026-12-09T09:02:00Z");
    private static final String VEHICLE = "3f2b8c1e-4d5a-4b6c-9e7f-0a1b2c3d4e5f";

    /** What the API sends (SosPushMessage), pressed 3 minutes ago. */
    private static Map<String, String> push() {
        Map<String, String> m = new HashMap<>();
        m.put("type", "sos");
        m.put("source", "device");
        m.put("vehicleId", VEHICLE);
        m.put("vehicleNumber", "WP BHX-5521");
        m.put("triggeredAt", "2026-12-09T08:59:00.0000000Z");
        m.put("alertId", "812");
        m.put("latitude", "7.012345");
        m.put("longitude", "79.912345");
        return m;
    }

    @Test
    public void readsTheApiPush() {
        SosAlert sos = SosAlert.from(push(), NOW);
        assertNotNull(sos);
        assertEquals(VEHICLE, sos.vehicleId);
        assertFalse(sos.fromApp);
        assertEquals(Instant.parse("2026-12-09T08:59:00Z"), sos.triggeredAt);
        assertEquals("WP BHX-5521", sos.vehicleNumber);
        assertTrue(sos.hasPosition());
        assertEquals(7.012345, sos.latitude, 1e-9);
        assertTrue(sos.isFor(VEHICLE.toUpperCase()));
        assertFalse(sos.isFor("someone-else"));
    }

    @Test
    public void appSourceIsKept() {
        Map<String, String> m = push();
        m.put("source", "app");
        SosAlert sos = SosAlert.from(m, NOW);
        assertNotNull(sos);
        assertTrue(sos.fromApp);
    }

    @Test
    public void notAnSos() {
        Map<String, String> m = push();
        m.put("type", "weekly_summary");
        assertNull(SosAlert.from(m, NOW));
        assertNull(SosAlert.from(null, NOW));
        assertNull(SosAlert.from(new HashMap<>(), NOW));
    }

    @Test
    public void badVehicleIdIsDropped() {
        Map<String, String> m = push();
        m.put("vehicleId", "../../etc");
        assertNull(SosAlert.from(m, NOW));
        m.remove("vehicleId");
        assertNull(SosAlert.from(m, NOW));
    }

    @Test
    public void oldOrFutureTimeIsDropped() {
        Map<String, String> m = push();
        m.put("triggeredAt", NOW.minus(Duration.ofMinutes(61)).toString());
        assertNull(SosAlert.from(m, NOW));
        m.put("triggeredAt", NOW.plus(Duration.ofMinutes(10)).toString());
        assertNull(SosAlert.from(m, NOW));
        m.put("triggeredAt", NOW.plus(Duration.ofMinutes(1)).toString());   // small clock drift is fine
        assertNotNull(SosAlert.from(m, NOW));
        m.put("triggeredAt", "yesterday");
        assertNull(SosAlert.from(m, NOW));
    }

    @Test
    public void halfAPositionIsNoPosition() {
        Map<String, String> m = push();
        m.remove("longitude");
        SosAlert sos = SosAlert.from(m, NOW);
        assertNotNull(sos);
        assertFalse(sos.hasPosition());

        m = push();
        m.put("latitude", "123.0");   // out of range
        sos = SosAlert.from(m, NOW);
        assertNotNull(sos);
        assertFalse(sos.hasPosition());
    }

    @Test
    public void bannerExpiresAfterAnHour() {
        SosAlert sos = SosAlert.from(push(), NOW);
        assertNotNull(sos);
        assertTrue(sos.isCurrent(NOW.plus(Duration.ofMinutes(50))));
        assertFalse(sos.isCurrent(NOW.plus(Duration.ofMinutes(58))));
    }

    @Test
    public void roundTripsThroughItsOwnData() {
        SosAlert sos = SosAlert.from(push(), NOW);
        assertNotNull(sos);
        SosAlert again = SosAlert.from(sos.toData(), NOW);
        assertNotNull(again);
        assertEquals(sos.vehicleId, again.vehicleId);
        assertEquals(sos.triggeredAt, again.triggeredAt);
        assertEquals(sos.fromApp, again.fromApp);
        assertEquals(sos.latitude, again.latitude);
    }

    @Test
    public void handOffIsTakenOnce() {
        SosAlert sos = SosAlert.from(push(), NOW);
        SosAlert.offer(sos);
        assertEquals(sos, SosAlert.take());
        assertNull(SosAlert.take());
        SosAlert.offer(null);   // a launch without an SOS never clears or replaces one
        assertNull(SosAlert.take());
    }
}
