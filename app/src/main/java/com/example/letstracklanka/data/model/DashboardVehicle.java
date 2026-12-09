package com.example.letstracklanka.data.model;

import com.example.letstracklanka.utils.Capabilities;
import com.google.gson.JsonElement;
import com.google.gson.annotations.SerializedName;

import java.util.Collections;
import java.util.List;

/**
 * Matches the shape of each item in GET /api/Customers/{id}/dashboard's
 * "vehicles" array -- distinct from VehicleResponse, since this one carries
 * live status (speed/online/ignition) that the plain vehicle model doesn't.
 */
@SuppressWarnings("unused")
public class DashboardVehicle {

    @SerializedName("vehicleId")
    private String vehicleId;

    @SerializedName("vehicleNumber")
    private String vehicleNumber;

    @SerializedName("make")
    private String make;

    @SerializedName("model")
    private String model;

    // NEW -- needed to show a type-specific icon (car/SUV/van/truck/bike/
    // tuk) instead of one generic icon for every vehicle.
    @SerializedName("vehicleType")
    private String vehicleType;

    public String getVehicleType() { return vehicleType; }

    @SerializedName("deviceId")
    private String deviceId;

    @SerializedName("latitude")
    private JsonElement latitude;

    @SerializedName("longitude")
    private JsonElement longitude;

    @SerializedName("speed")
    private JsonElement speed;

    @SerializedName("online")
    private Boolean online;

    @SerializedName("ignition")
    private Boolean ignition;

    // NEW -- Vehicle Sharing. isShared is false/absent for vehicles the
    // customer actually owns, true for entries merged in from an
    // Accepted share. Used to hide owner-only actions (delete, edit,
    // Immobilize) for shared vehicles -- "full access" for a shared
    // viewer means live tracking and alerts, not the ability to modify
    // or remove someone else's vehicle.
    @SerializedName("isShared")
    private Boolean isShared;

    @SerializedName("ownerName")
    private String ownerName;

    // NEW -- the one, shared demo vehicle every customer can see,
    // regardless of ownership/sharing records. Same reasoning as
    // isShared above: hides owner-only actions (delete, edit, link
    // device, Immobilize), since the demo vehicle is staff-managed only
    // even for whoever the recorded owner happens to be.
    @SerializedName("isDemo")
    private Boolean isDemo;

    // NEW (18 Nov 2026): the API already sent these; the app ignored them.
    @SerializedName(value = "lastUpdate", alternate = {"LastUpdate"})
    private String lastUpdate;

    @SerializedName(value = "heading", alternate = {"Heading"})
    private JsonElement heading;

    // NEW (18 Nov 2026, API change in the same drop): tracker reports it is cut off from vehicle power.
    @SerializedName(value = "powerCut", alternate = {"PowerCut"})
    private Boolean powerCut;

    // NEW (8 Dec 2026): what this vehicle's tracker can do (see utils/Capabilities). Null = unknown (older API,
    // or the device type is not set up in the ERP yet): today's screens stay as they are.
    @SerializedName(value = "capabilities", alternate = {"Capabilities"})
    private List<String> capabilities;

    /** The tracker's capability codes, or null when unknown. Read-only. */
    public List<String> getCapabilities() {
        return capabilities == null ? null : Collections.unmodifiableList(capabilities);
    }

    /** For things the app already shows (ignition, idle, power cut): unknown keeps them. */
    public boolean shows(String code) { return Capabilities.shows(capabilities, code); }

    /** For new actions (engine cut): unknown hides them. */
    public boolean has(String code) { return Capabilities.has(capabilities, code); }

    /** UTC ISO timestamp of the last position, or null when the vehicle never reported. */
    public String getLastUpdate() { return lastUpdate; }

    public float getHeading() {
        if (heading == null || heading.isJsonNull()) return 0f;
        try { return heading.getAsFloat(); } catch (Exception e) { return 0f; }
    }

    public boolean isPowerCut() { return powerCut != null && powerCut; }

    /** True when the vehicle has a usable position to put on the map. */
    public boolean hasPosition() {
        return getLatitude() != 0 || getLongitude() != 0;
    }

    public boolean isShared() { return isShared != null && isShared; }
    public String getOwnerName() { return ownerName; }
    public boolean isDemo() { return isDemo != null && isDemo; }

    public String getVehicleId() { return vehicleId; }
    public String getVehicleNumber() { return vehicleNumber; }
    public String getMake() { return make; }
    public String getModel() { return model; }
    public String getDeviceId() { return deviceId; }
    public boolean hasDevice() { return deviceId != null; }
    public boolean isOnline() { return online != null && online; }
    public boolean isIgnitionOn() { return ignition != null && ignition; }

    public double getSpeed() {
        if (speed == null || speed.isJsonNull()) return 0;
        try { return speed.getAsDouble(); } catch (Exception e) { return 0; }
    }

    public double getLatitude() {
        if (latitude == null || latitude.isJsonNull()) return 0;
        try { return latitude.getAsDouble(); } catch (Exception e) { return 0; }
    }

    public double getLongitude() {
        if (longitude == null || longitude.isJsonNull()) return 0;
        try { return longitude.getAsDouble(); } catch (Exception e) { return 0; }
    }
}