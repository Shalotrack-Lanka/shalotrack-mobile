package com.example.letstracklanka.ui.main;

import android.util.Log;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.microsoft.signalr.HubConnection;
import com.microsoft.signalr.HubConnectionBuilder;
import com.microsoft.signalr.HubConnectionState;

import java.util.concurrent.TimeUnit;

import io.reactivex.rxjava3.core.Single;

/**
 * Real-time push client for live vehicle location (Option B). Connects to the
 * API's SignalR hub and joins the group for one specific vehicle. When the
 * server pushes a "LocationUpdated" event, this hands the parsed payload to
 * whoever registered a listener -- same shape as the existing polling result,
 * so callers can feed it into the exact same trailRenderer.updatePosition()/
 * updateUI() pipeline already built for the poll-based path.

 * This does NOT replace polling -- it's meant to run ALONGSIDE a much-slower
 * fallback poll (see HomeActivity/VehiclesActivity wiring notes). If the push
 * connection drops for any reason (backgrounding, network blip, server
 * restart), the fallback poll keeps the UI from going stale indefinitely
 * while SignalR's automatic reconnect tries to recover in the background.
 */
public class RealtimeLocationClient {

    private static final String TAG = "RealtimeLocationClient";
    private static final String HUB_URL = "https://api.shalotrack.com/hubs/location";

    public interface LocationUpdateListener {
        void onLocationUpdated(RealtimeLocationPayload payload);
    }

    /** The server re-checks access every minute and sends "AccessEnded" (with the vehicle id) when it is gone. */
    public interface AccessEndedListener {
        void onAccessEnded(String vehicleId);
    }

    private HubConnection hubConnection;
    private String pendingVehicleId;
    private LocationUpdateListener listener;
    private volatile AccessEndedListener accessEndedListener;
    private final android.os.Handler reconnectHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private static final long RECONNECT_DELAY_MS = 5000;
    private volatile boolean intentionalStop = false;

    /**
     * Builds the connection and starts it. Safe to call once per screen (Activity)
     * lifecycle -- call stop() in onStop()/onDestroy() to release resources.
     */
    public void connect(String vehicleId, LocationUpdateListener listener) {
        this.pendingVehicleId = vehicleId;
        this.listener = listener;
        this.intentionalStop = false; // fresh connect -- any prior stop() no longer applies

        hubConnection = HubConnectionBuilder.create(HUB_URL)
                .withAccessTokenProvider(getTokenSingle())
                .withHeader("X-Requested-With", "ShaloTrackAndroid")
                .build();

        hubConnection.on("LocationUpdated", this::handlePayload, JsonObject.class);
        hubConnection.on("AccessEnded", id -> {
            AccessEndedListener l = accessEndedListener;
            if (l != null && id != null) l.onAccessEnded(id);
        }, String.class);

        hubConnection.start()
                .subscribe(
                        () -> {
                            Log.d(TAG, "Hub connected, joining group for " + pendingVehicleId);
                            joinVehicleGroup(pendingVehicleId);
                        },
                        error -> Log.e(TAG, "Hub connection failed to start", error)
                );

        // FIX: withAutomaticReconnect()/onReconnecting()/onReconnected()
        // don't exist on this project's actual version of the SignalR
        // Java client (confirmed via a real "cannot resolve method"
        // build error) -- reverted that approach entirely. Reconnecting
        // manually here instead, using only methods already proven to
        // work in this exact file. Re-calling connect() naturally
        // reuses the existing start().subscribe() success path above,
        // which already joins the group -- no separate rejoin logic
        // needed. Guarded against reconnecting after a DELIBERATE
        // stop() via intentionalStop, since onClosed() fires in both
        // cases and only one of them should trigger a retry.
        hubConnection.onClosed(exception -> {
            Log.w(TAG, "Hub connection closed", exception);
            if (intentionalStop) {
                Log.d(TAG, "Connection closed intentionally, not reconnecting.");
                return;
            }
            Log.d(TAG, "Connection dropped unexpectedly, retrying in " + RECONNECT_DELAY_MS + "ms");
            reconnectHandler.postDelayed(() -> connect(pendingVehicleId, listener), RECONNECT_DELAY_MS);
        });
    }

    private void handlePayload(JsonObject json) {
        try {
            Log.d(TAG, "Received LocationUpdated push: " + json.toString());   // NEW — confirms receipt
            RealtimeLocationPayload payload = new Gson().fromJson(json, RealtimeLocationPayload.class);
            if (payload != null && listener != null) {
                listener.onLocationUpdated(payload);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error parsing pushed location payload", e);
        }
    }

    private void joinVehicleGroup(String vehicleId) {
        if (hubConnection == null || hubConnection.getConnectionState() != HubConnectionState.CONNECTED) {
            return;
        }
        hubConnection.send("JoinVehicleGroup", vehicleId);
    }

    /**
     * Firebase ID tokens expire (~1hr). withAccessTokenProvider() is called by the
     * SignalR client on every (re)connection attempt, not just once -- so this
     * always fetches a fresh token rather than risking a stale one on reconnect.
     */
    private Single<String> getTokenSingle() {
        return Single.create(emitter -> {
            FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
            if (user == null) {
                emitter.onError(new IllegalStateException("No signed-in user"));
                return;
            }
            user.getIdToken(false)
                    .addOnSuccessListener(result -> emitter.onSuccess(result.getToken()))
                    .addOnFailureListener(emitter::onError);
        });
    }

    /**
     * Follow a different vehicle on the SAME connection: leave the old vehicle's group, join the new one.
     * Before this, the Map kept listening to whichever vehicle loaded first, so after switching vehicles
     * every live update was for the wrong vehicle and silently ignored (the map only moved on the 5 s poll).
     */
    public void switchVehicle(String vehicleId) {
        if (vehicleId == null || vehicleId.equalsIgnoreCase(pendingVehicleId)) return;
        String previous = pendingVehicleId;
        pendingVehicleId = vehicleId;   // a reconnect after this joins the new group
        if (hubConnection != null && hubConnection.getConnectionState() == HubConnectionState.CONNECTED) {
            if (previous != null) hubConnection.send("LeaveVehicleGroup", previous);
            hubConnection.send("JoinVehicleGroup", vehicleId);
        }
    }

    /** Called on the SignalR thread: post to the main thread before touching views. */
    public void setAccessEndedListener(AccessEndedListener l) {
        this.accessEndedListener = l;
    }

    public String getVehicleId() {
        return pendingVehicleId;
    }

    /** Stops without blocking the main thread (the old version waited up to 3 s for the server). */
    public void stop() {
        intentionalStop = true;
        reconnectHandler.removeCallbacksAndMessages(null); // cancel any pending reconnect attempt
        if (hubConnection != null) {
            try {
                hubConnection.stop()
                        .timeout(3, TimeUnit.SECONDS)
                        .subscribe(() -> { }, e -> Log.w(TAG, "Error stopping hub connection", e));
            } catch (Exception e) {
                Log.w(TAG, "Error stopping hub connection", e);
            }
        }
    }

    public boolean isConnected() {
        return hubConnection != null && hubConnection.getConnectionState() == HubConnectionState.CONNECTED;
    }
}