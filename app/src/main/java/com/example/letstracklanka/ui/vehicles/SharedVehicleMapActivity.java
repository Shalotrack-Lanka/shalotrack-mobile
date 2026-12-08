package com.example.letstracklanka.ui.vehicles;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.letstracklanka.R;
import com.example.letstracklanka.data.model.LocationResponse;
import com.example.letstracklanka.data.remote.ApiClient;
import com.example.letstracklanka.data.remote.ShaloTrackApi;
import com.example.letstracklanka.ui.common.EdgeToEdge;
import com.example.letstracklanka.ui.common.InlineBanner;
import com.example.letstracklanka.ui.common.NetworkWatcher;
import com.example.letstracklanka.ui.common.Pill;
import com.example.letstracklanka.ui.common.Plates;
import com.example.letstracklanka.ui.common.TimeText;
import com.example.letstracklanka.ui.common.VehicleStatus;
import com.example.letstracklanka.ui.main.AddressResolver;
import com.example.letstracklanka.ui.main.RealtimeLocationClient;
import com.example.letstracklanka.ui.main.RealtimeLocationPayload;
import com.example.letstracklanka.ui.main.VehicleTrailRenderer;
import com.example.letstracklanka.utils.ApiErrors;
import com.example.letstracklanka.utils.ApiJson;
import com.example.letstracklanka.utils.FrequentPlaces;
import com.example.letstracklanka.utils.SecureScreen;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.MapStyleOptions;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * A vehicle someone shared with the viewer, live and view only. Same animated marker as the Map tab
 * (VehicleTrailRenderer), positions from the vehicle's tracker only.
 *
 * Live updates come by push (RealtimeLocationClient, the same SignalR hub as the Map tab), with a slow fallback
 * poll: every 30 s while push is connected, every 5 s while it is down. This replaces a 1 s poll that cost 3,600
 * API calls an hour per viewer and kept running in the background. Nothing runs while the screen is not visible.
 *
 * Access can end at any time (the owner stops sharing). The server checks access on every poll and re-checks the
 * push group every minute, sending "AccessEnded". Either way the screen stops updating, removes the vehicle from
 * the map and says so; the last position is not left on screen. A 404 after a position was already shown means
 * the same thing, because the location endpoint answers "not found" rather than confirm a vehicle to someone who
 * may no longer see it.
 */
public class SharedVehicleMapActivity extends AppCompatActivity {

    public static final String EXTRA_VEHICLE_ID = "extra_vehicle_id";
    /** Make and model, e.g. "Toyota Prius". */
    public static final String EXTRA_VEHICLE_TITLE = "extra_vehicle_title";
    public static final String EXTRA_VEHICLE_PLATE = "extra_vehicle_plate";
    public static final String EXTRA_OWNER_NAME = "extra_owner_name";

    private static final long POLL_WHEN_PUSH_UP_MS = 30_000;
    private static final long POLL_WHEN_PUSH_DOWN_MS = 5_000;
    private static final long POLL_NO_FIX_MS = 30_000;
    private static final long AGO_TICK_MS = 10_000;
    /** Same as the Fleet rule: no position for 30 minutes means the tracker is offline. */
    private static final long OFFLINE_AFTER_MS = 30 * 60_000L;
    private static final float FOLLOW_ZOOM = 16f;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private ShaloTrackApi trackingApi;
    private AddressResolver addressResolver;
    @Nullable private RealtimeLocationClient realtime;
    @Nullable private GoogleMap map;
    @Nullable private VehicleTrailRenderer trail;

    private String vehicleId;
    private String plateText;

    private InlineBanner banner;
    private TextView tvStatus;
    private TextView tvUpdated;
    private TextView tvAddress;
    private TextView tvNote;
    private ProgressBar progress;
    private View btnRecenter;

    @Nullable private LatLng position;
    @Nullable private String updatedAt;
    private double speed;
    private float heading;
    private boolean ignition;
    private boolean cameraPlaced;
    private boolean hadFix;
    private boolean followCamera = true;
    private boolean trailLoaded;
    private boolean ended;
    private boolean visible;

    private final Runnable locationTick = new Runnable() {
        @Override
        public void run() {
            fetchLocation();
            boolean pushUp = realtime != null && realtime.isConnected();
            handler.postDelayed(this, !hadFix ? POLL_NO_FIX_MS : pushUp ? POLL_WHEN_PUSH_UP_MS : POLL_WHEN_PUSH_DOWN_MS);
        }
    };

    private final Runnable agoTick = new Runnable() {
        @Override
        public void run() {
            renderStatus();
            handler.postDelayed(this, AGO_TICK_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_shared_vehicle_map);
        SecureScreen.guardTouches(this);
        EdgeToEdge.padSystemBars(findViewById(R.id.sharedOverlay));

        trackingApi = ApiClient.getClient().create(ShaloTrackApi.class);
        addressResolver = new AddressResolver(this);

        banner = InlineBanner.in(this);
        tvStatus = findViewById(R.id.tvSharedStatus);
        tvUpdated = findViewById(R.id.tvSharedUpdated);
        tvAddress = findViewById(R.id.tvSharedAddress);
        tvNote = findViewById(R.id.tvSharedNote);
        progress = findViewById(R.id.progressShared);
        btnRecenter = findViewById(R.id.btnSharedRecenter);
        findViewById(R.id.btnSharedBack).setOnClickListener(v -> finish());
        btnRecenter.setOnClickListener(v -> recenter());
        Pill.apply(findViewById(R.id.tvViewOnly), getString(R.string.shm_view_only), Pill.Tone.NAVY);

        vehicleId = validId(getIntent().getStringExtra(EXTRA_VEHICLE_ID));
        String plate = getIntent().getStringExtra(EXTRA_VEHICLE_PLATE);
        String model = clean(getIntent().getStringExtra(EXTRA_VEHICLE_TITLE));
        String owner = clean(getIntent().getStringExtra(EXTRA_OWNER_NAME));
        bindHeader(plate, model, owner);

        if (vehicleId == null) {
            ended = true;
            progress.setVisibility(View.GONE);
            tvAddress.setText("");
            banner.showError(R.string.shm_missing, null);
            return;
        }

        NetworkWatcher.watch(this, new NetworkWatcher.Listener() {
            @Override
            public void onLost() {
                if (!ended) banner.showOffline(R.string.shm_offline, null);
            }

            @Override
            public void onRestored() {
                if (ended) return;
                banner.hide();
                if (visible) restartTicks();
            }
        });

        SupportMapFragment fragment = (SupportMapFragment) getSupportFragmentManager().findFragmentById(R.id.mapShared);
        if (fragment != null) fragment.getMapAsync(this::onMapReady);
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        if (ended || vehicleId == null) return;
        startPush();
        // The first position comes from the trail load in onMapReady; after that the ticks keep it fresh.
        if (trailLoaded) restartTicks();
    }

    @Override
    protected void onStop() {
        super.onStop();
        visible = false;
        stopUpdates();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopUpdates();
    }

    // ---------------------------------------------------------------------------- header

    private void bindHeader(@Nullable String plate, @Nullable String model, @Nullable String owner) {
        TextView tvPlate = findViewById(R.id.tvSharedPlate);
        TextView tvLine = findViewById(R.id.tvSharedLine);
        plateText = plate != null && !plate.trim().isEmpty() ? Plates.plain(plate) : (model != null ? model : "");
        if (plate != null && !plate.trim().isEmpty()) {
            tvPlate.setText(Plates.format(this, plate));
            tvPlate.setVisibility(View.VISIBLE);
        } else {
            tvPlate.setVisibility(View.GONE);
        }
        String line;
        if (model != null && owner != null) line = getString(R.string.shm_line, model, owner);
        else if (owner != null) line = getString(R.string.shm_line_owner, owner);
        else line = model != null ? model : "";
        tvLine.setText(line);
        tvLine.setVisibility(line.isEmpty() ? View.GONE : View.VISIBLE);
        findViewById(R.id.sharedHeading).setContentDescription(
                plateText + (line.isEmpty() ? "" : ", " + line) + ", " + getString(R.string.shm_view_only));
        tvNote.setText(owner != null ? getString(R.string.shm_note, owner) : getString(R.string.shm_note_no_owner));
    }

    // ------------------------------------------------------------------------------- map

    private void onMapReady(@NonNull GoogleMap googleMap) {
        if (isFinishing() || isDestroyed()) return;
        map = googleMap;
        try {
            map.setMapStyle(MapStyleOptions.loadRawResourceStyle(this, R.raw.map_style_daylight));
        } catch (Exception ignored) {
            // the default style is fine
        }
        map.getUiSettings().setMapToolbarEnabled(false);
        map.getUiSettings().setCompassEnabled(false);
        map.setOnCameraMoveStartedListener(reason -> {
            if (reason == GoogleMap.OnCameraMoveStartedListener.REASON_GESTURE && followCamera) {
                followCamera = false;
                btnRecenter.setVisibility(hadFix ? View.VISIBLE : View.GONE);
            }
        });
        if (ended) return;
        trail = new VehicleTrailRenderer(this, map, trackingApi);
        if (position != null) placeVehicle();   // a push arrived before the map was ready
        trail.loadInitialTrail(vehicleId, () -> {
            if (isFinishing() || isDestroyed() || ended) return;
            trailLoaded = true;
            if (visible) restartTicks();
        });
    }

    private void recenter() {
        followCamera = true;
        btnRecenter.setVisibility(View.GONE);
        if (map != null && position != null) map.animateCamera(CameraUpdateFactory.newLatLngZoom(position, FOLLOW_ZOOM));
    }

    // --------------------------------------------------------------------------- updates

    private void startPush() {
        if (realtime != null) return;
        RealtimeLocationClient client = new RealtimeLocationClient();
        client.setAccessEndedListener(id -> runOnUiThread(() -> {
            if (vehicleId != null && vehicleId.equalsIgnoreCase(id)) endAccess();
        }));
        client.connect(vehicleId, payload -> runOnUiThread(() -> onPush(payload)));
        realtime = client;
    }

    private void restartTicks() {
        handler.removeCallbacks(locationTick);
        handler.removeCallbacks(agoTick);
        handler.post(locationTick);
        handler.postDelayed(agoTick, AGO_TICK_MS);
    }

    private void stopUpdates() {
        handler.removeCallbacks(locationTick);
        handler.removeCallbacks(agoTick);
        if (realtime != null) {
            realtime.stop();
            realtime = null;
        }
    }

    private void onPush(@Nullable RealtimeLocationPayload p) {
        if (ended || isFinishing() || p == null || p.getVehicleId() == null) return;
        if (!p.getVehicleId().equalsIgnoreCase(vehicleId)) return;
        String when = p.getLastUpdate() != null ? p.getLastUpdate() : Instant.now().toString();
        apply(p.getLatitude(), p.getLongitude(), (float) p.getHeading(), p.getSpeed(), p.isIgnitionOn(), when);
    }

    private void fetchLocation() {
        if (ended || vehicleId == null) return;
        trackingApi.getVehicleLocation(vehicleId).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                if (ended || isFinishing() || isDestroyed()) {
                    ApiErrors.close(response);
                    return;
                }
                if (response.isSuccessful()) {
                    LocationResponse loc = null;
                    try (ResponseBody body = response.body()) {
                        if (body != null) loc = ApiJson.object(body.string(), LocationResponse.class);
                    } catch (Exception ignored) {
                        loc = null;
                    }
                    if (loc != null) {
                        apply(loc.getLatitude(), loc.getLongitude(), loc.getHeading(), loc.getSpeed(),
                                loc.isIgnitionOn(), loc.getLastUpdate());
                    } else if (!hadFix) {
                        noFixYet();
                    }
                    if (banner.isShowing() && NetworkWatcher.isOnline(SharedVehicleMapActivity.this)) banner.hide();
                    return;
                }
                int code = response.code();
                if (code == 404) {
                    ApiErrors.close(response);
                    // Before any position: the tracker hasn't reported yet. After one: access has gone.
                    if (hadFix) endAccess(); else noFixYet();
                    return;
                }
                if (code == 401 || code == 403) {
                    ApiErrors.close(response);
                    if (code == 401) {
                        stopUpdates();
                        ended = true;
                        progress.setVisibility(View.GONE);
                        banner.showError(R.string.st_error_session_expired, null);
                    } else {
                        endAccess();
                    }
                    return;
                }
                if (code == 402) {
                    String message = ApiErrors.read(response, getString(R.string.shm_renewal)).message;
                    stopUpdates();
                    ended = true;
                    clearVehicle();
                    banner.showError(message, null);
                    return;
                }
                ApiErrors.close(response);
                if (!hadFix) banner.showError(R.string.shm_load_failed, null);
            }

            @Override
            public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
                // NetworkWatcher reports the connection; one missed poll needs no banner.
            }
        });
    }

    private void apply(double lat, double lng, float heading, double kmh, boolean ignitionOn, @Nullable String when) {
        if (!FrequentPlaces.validCoordinate(lat, lng)) {
            if (!hadFix) noFixYet();
            return;
        }
        // An older fix (a poll answer landing after a fresher push) must not move the vehicle backwards.
        Instant incoming = TimeText.parse(when);
        Instant current = TimeText.parse(updatedAt);
        if (incoming != null && current != null && incoming.isBefore(current)) return;

        hadFix = true;
        progress.setVisibility(View.GONE);
        position = new LatLng(lat, lng);
        this.heading = heading;
        speed = kmh;
        ignition = ignitionOn;
        updatedAt = when;
        placeVehicle();
        addressResolver.resolveAddress(lat, lng, address -> {
            if (!ended && !isFinishing() && !isDestroyed()) tvAddress.setText(address);
        });
        renderStatus();
    }

    private void placeVehicle() {
        if (position == null) return;
        if (trail != null) trail.updatePosition(position, heading, plateText);
        if (map == null) return;
        if (!cameraPlaced) {
            cameraPlaced = true;
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(position, FOLLOW_ZOOM));
        } else if (followCamera) {
            map.animateCamera(CameraUpdateFactory.newLatLng(position));
        }
    }

    private void renderStatus() {
        if (ended || !hadFix) return;
        Instant at = TimeText.parse(updatedAt);
        boolean stale = at == null || Duration.between(at, Instant.now()).toMillis() > OFFLINE_AFTER_MS;
        VehicleStatus status = stale ? VehicleStatus.OFFLINE : VehicleStatus.ofLive(speed, ignition);
        status.applyToPill(tvStatus);
        if (status == VehicleStatus.MOVING) {
            tvStatus.setText(getString(R.string.shm_moving_speed, String.format(Locale.getDefault(), "%.0f", speed)));
        }
        tvStatus.setVisibility(View.VISIBLE);
        tvUpdated.setText(getString(R.string.shm_updated, TimeText.ago(this, updatedAt)));
    }

    private void noFixYet() {
        progress.setVisibility(View.GONE);
        tvAddress.setText(R.string.shm_no_location);
    }

    /** The owner stopped sharing (or the viewer lost access another way): stop, and take the vehicle off. */
    private void endAccess() {
        if (ended) return;
        ended = true;
        stopUpdates();
        clearVehicle();
        Pill.apply(tvStatus, getString(R.string.shm_status_ended), Pill.Tone.GREY);
        tvStatus.setVisibility(View.VISIBLE);
        banner.showError(R.string.shm_access_ended, null);
    }

    private void clearVehicle() {
        progress.setVisibility(View.GONE);
        if (map != null) map.clear();
        trail = null;
        position = null;
        btnRecenter.setVisibility(View.GONE);
        tvAddress.setText("");
        tvUpdated.setText("");
    }

    // ------------------------------------------------------------------------------ input

    /** The id goes into an API path and the hub group, so only a real UUID is accepted. */
    @Nullable
    private static String validId(@Nullable String id) {
        if (id == null) return null;
        try {
            return UUID.fromString(id.trim()).toString();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Nullable
    private static String clean(@Nullable String s) {
        if (s == null) return null;
        String t = s.replaceAll("[\\p{Cntrl}]", " ").trim();
        if (t.length() > 80) t = t.substring(0, 80);
        return t.isEmpty() ? null : t;
    }
}
