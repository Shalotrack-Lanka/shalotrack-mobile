package com.example.letstracklanka.ui.history;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.letstracklanka.R;
import com.example.letstracklanka.data.model.TrackingPoint;
import com.example.letstracklanka.data.remote.ApiClient;
import com.example.letstracklanka.data.remote.ShaloTrackApi;
import com.example.letstracklanka.ui.common.EdgeToEdge;
import com.example.letstracklanka.ui.common.Figures;
import com.example.letstracklanka.ui.common.InlineBanner;
import com.example.letstracklanka.ui.common.StatTile;
import com.example.letstracklanka.ui.common.TimeText;
import com.example.letstracklanka.ui.common.TopBar;
import com.example.letstracklanka.ui.main.AddressResolver;
import com.example.letstracklanka.utils.ApiErrors;
import com.example.letstracklanka.utils.ApiJson;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.BitmapDescriptor;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.LatLngBounds;
import com.google.android.gms.maps.model.MapStyleOptions;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.gms.maps.model.Polyline;
import com.google.android.gms.maps.model.PolylineOptions;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Trip playback: loads the GPS points for one trip's time window (GET api/GpsTracking/history) and lets
 * the customer play or scrub through the route, watching the vehicle retrace it. Start, end and figures
 * come from the trip list that opened this screen; stops and idle time are worked out here from the
 * points (stationary for a minute or more). No Toast or dialog.
 */
public class TripDetailActivity extends AppCompatActivity {

    public static final String EXTRA_VEHICLE_ID = "vehicle_id";
    public static final String EXTRA_FROM_ISO = "from_iso";
    public static final String EXTRA_TO_ISO = "to_iso";
    public static final String EXTRA_VEHICLE_NAME = "vehicle_name";
    public static final String EXTRA_DISTANCE_KM = "distance_km";
    public static final String EXTRA_DURATION_MIN = "duration_min";
    public static final String EXTRA_MAX_SPEED = "max_speed";
    public static final String EXTRA_AVG_SPEED = "avg_speed";

    private static final int PLAYBACK_INTERVAL_MS = 300;
    private static final int[] SPEED_MULTIPLIERS = {1, 2, 4};
    /**
     * The API returns points newest first and stops at the requested count, so a long trip with more points
     * than this would lose its beginning. Not a server cap; a request-side ceiling.
     */
    private static final int MAX_TRIP_HISTORY_POINTS = 10000;
    private static final double STATIONARY_KMH = 3.0;
    private static final long STATIONARY_MIN_MS = 60_000;

    private ShaloTrackApi trackingApi;
    private String vehicleId, fromIso, toIso;

    private GoogleMap map;
    private Marker playbackMarker;
    private Polyline traveledPolyline;
    private final List<TrackingPoint> points = new ArrayList<>();
    private final List<LatLng> route = new ArrayList<>();
    private int currentIndex = 0;
    private boolean playing = false;
    private boolean programmaticSeek = false;
    private int speedIndex = 0;

    private final Handler playbackHandler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (currentIndex >= points.size() - 1) {
                pause();
                return;
            }
            currentIndex = Math.min(currentIndex + SPEED_MULTIPLIERS[speedIndex], points.size() - 1);
            showPosition(currentIndex);
            playbackHandler.postDelayed(this, PLAYBACK_INTERVAL_MS);
        }
    };

    private InlineBanner banner;
    private SeekBar seek;
    private ImageButton btnPlay;
    private TextView btnSpeed, tvSpeed, tvSpeedTime, tvPlaybackStart, tvPlaybackEnd;
    private TextView tvStartAddress, tvEndAddress, tvStartTime, tvEndTime;
    private View progress, speedCard, tripStart, tripEnd;
    private StatTile stopsTile, idleTile;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_trip_detail);

        vehicleId = getIntent().getStringExtra(EXTRA_VEHICLE_ID);
        fromIso = getIntent().getStringExtra(EXTRA_FROM_ISO);
        toIso = getIntent().getStringExtra(EXTRA_TO_ISO);
        String plate = getIntent().getStringExtra(EXTRA_VEHICLE_NAME);
        TopBar.bind(this, getString(R.string.st_trip_title), plate, headerLine());
        EdgeToEdge.padBottom(findViewById(R.id.tripContent));

        trackingApi = ApiClient.getClient().create(ShaloTrackApi.class);
        banner = InlineBanner.in(this);
        seek = findViewById(R.id.seekPlayback);
        btnPlay = findViewById(R.id.btnPlayPause);
        btnSpeed = findViewById(R.id.btnPlaybackSpeed);
        tvSpeed = findViewById(R.id.tvSpeedometerValue);
        tvSpeedTime = findViewById(R.id.tvSpeedometerTime);
        tvPlaybackStart = findViewById(R.id.tvPlaybackStart);
        tvPlaybackEnd = findViewById(R.id.tvPlaybackEnd);
        tvStartAddress = findViewById(R.id.tvDetailStartAddress);
        tvEndAddress = findViewById(R.id.tvDetailEndAddress);
        tvStartTime = findViewById(R.id.tvDetailStartTime);
        tvEndTime = findViewById(R.id.tvDetailEndTime);
        progress = findViewById(R.id.progressTripDetail);
        speedCard = findViewById(R.id.cardTripSpeed);
        tripStart = findViewById(R.id.tripStart);
        tripEnd = findViewById(R.id.tripEnd);

        tvStartAddress.setText(R.string.st_trip_finding);
        tvEndAddress.setText(R.string.st_trip_finding);
        tvStartTime.setText(TimeText.clock(fromIso));
        tvEndTime.setText(TimeText.clock(toIso));
        tvPlaybackStart.setText(TimeText.clock(fromIso));
        tvPlaybackEnd.setText(TimeText.clock(toIso));
        speedCard.setVisibility(View.INVISIBLE);
        buildTiles();
        bindControls();

        SupportMapFragment fragment = (SupportMapFragment) getSupportFragmentManager().findFragmentById(R.id.mapTripDetail);
        if (fragment != null) fragment.getMapAsync(this::onMapReady);
    }

    private String headerLine() {
        Instant start = TimeText.parse(fromIso);
        if (start == null) return "";
        return getString(R.string.st_trip_line,
                Figures.day(start.atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()),
                TimeText.clock(fromIso), TimeText.clock(toIso));
    }

    private void buildTiles() {
        double distance = getIntent().getDoubleExtra(EXTRA_DISTANCE_KM, 0);
        double minutes = getIntent().getDoubleExtra(EXTRA_DURATION_MIN, 0);
        double avg = getIntent().getDoubleExtra(EXTRA_AVG_SPEED, 0);
        double top = getIntent().getDoubleExtra(EXTRA_MAX_SPEED, 0);
        LinearLayout box = findViewById(R.id.tripTiles);
        StatTile[] a = StatTile.row(box, 3, 8, 10);
        a[0].label(getString(R.string.st_trip_distance), 0).value(Figures.km(distance), getString(R.string.st_fig_km_unit));
        a[1].label(getString(R.string.st_trip_time), 0).value(Figures.hoursMinutes(this, minutes), null);
        stopsTile = a[2].label(getString(R.string.st_trip_stops), 0).value("–", null);
        StatTile[] b = StatTile.row(box, 3, 8, 8);
        b[0].label(getString(R.string.st_trip_avg), 0).value(Figures.speed(avg), getString(R.string.st_fig_kmh));
        b[1].label(getString(R.string.st_trip_top), 0).value(Figures.speed(top), getString(R.string.st_fig_kmh));
        idleTile = b[2].label(getString(R.string.st_trip_idle), 0).value("–", null);
    }

    private void bindControls() {
        btnPlay.setOnClickListener(v -> {
            if (playing) pause();
            else play();
        });
        showSpeedLabel();
        btnSpeed.setOnClickListener(v -> {
            speedIndex = (speedIndex + 1) % SPEED_MULTIPLIERS.length;
            showSpeedLabel();
        });
        findViewById(R.id.btnRecenter).setOnClickListener(v -> {
            if (map == null || points.isEmpty()) return;
            map.animateCamera(CameraUpdateFactory.newLatLngZoom(route.get(Math.min(currentIndex, route.size() - 1)), 16f));
        });
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int value, boolean fromUser) {
                if (fromUser && !programmaticSeek && !points.isEmpty()) {
                    pause();
                    currentIndex = Math.min(value, points.size() - 1);
                    showPosition(currentIndex);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) { }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) { }
        });
    }

    private void showSpeedLabel() {
        int x = SPEED_MULTIPLIERS[speedIndex];
        btnSpeed.setText(getString(R.string.st_trip_speed_label, x));
        btnSpeed.setContentDescription(getString(R.string.st_trip_speed, x));
    }

    // ------------------------------------------------------------------------------ map + data

    private void onMapReady(GoogleMap googleMap) {
        map = googleMap;
        try {
            map.setMapStyle(MapStyleOptions.loadRawResourceStyle(this, R.raw.map_style_daylight));
        } catch (Exception ignored) {
            // the default style is fine
        }
        map.getUiSettings().setMapToolbarEnabled(false);
        load();
    }

    private void load() {
        if (vehicleId == null || fromIso == null || toIso == null) {
            banner.showError(R.string.st_trip_missing, null);
            return;
        }
        progress.setVisibility(View.VISIBLE);
        trackingApi.getTrackingHistory(vehicleId, fromIso, toIso, MAX_TRIP_HISTORY_POINTS).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                if (isFinishing() || isDestroyed()) {
                    ApiErrors.close(response);
                    return;
                }
                progress.setVisibility(View.GONE);
                if (!response.isSuccessful()) {
                    if (response.code() == 401) {
                        ApiErrors.close(response);
                        banner.showError(R.string.st_error_session_expired, null);
                    } else {
                        banner.showError(ApiErrors.read(response, getString(R.string.st_trip_load_failed)).message, () -> load());
                    }
                    return;
                }
                List<TrackingPoint> loaded = null;
                try (ResponseBody body = response.body()) {
                    if (body != null) loaded = ApiJson.list(body.string(), TrackingPoint.class);
                } catch (Exception ignored) {
                    loaded = null;
                }
                if (loaded == null) {
                    banner.showError(R.string.st_trip_load_failed, () -> load());
                    return;
                }
                show(loaded);
            }

            @Override
            public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
                if (isFinishing() || isDestroyed()) return;
                progress.setVisibility(View.GONE);
                banner.showError(R.string.st_error_network, () -> load());
            }
        });
    }

    private void show(List<TrackingPoint> loaded) {
        points.clear();
        for (TrackingPoint p : loaded) {
            if (p != null && TimeText.parse(p.getEventTime()) != null && valid(p.getLatitude(), p.getLongitude())) points.add(p);
        }
        Collections.sort(points, (a, b) -> TimeText.parse(a.getEventTime()).compareTo(TimeText.parse(b.getEventTime())));
        if (points.isEmpty()) {
            banner.showInfo(getString(R.string.st_trip_no_points), null, null);
            return;
        }
        route.clear();
        for (TrackingPoint p : points) route.add(new LatLng(p.getLatitude(), p.getLongitude()));
        drawRoute();
        resolveEnds();
        countStationary();
        seek.setMax(Math.max(points.size() - 1, 1));
        seek.setEnabled(true);
        btnPlay.setEnabled(true);
        speedCard.setVisibility(View.VISIBLE);
        currentIndex = 0;
        showPosition(0);
    }

    private void drawRoute() {
        int navy = ContextCompat.getColor(this, R.color.st_navy);
        map.addPolyline(new PolylineOptions().addAll(route).width(10f).color(0x33021F4A).geodesic(true));
        traveledPolyline = map.addPolyline(new PolylineOptions().width(10f).color(navy).geodesic(true));
        LatLng start = route.get(0);
        LatLng end = route.get(route.size() - 1);
        map.addMarker(new MarkerOptions().position(start).icon(dot(R.color.st_tone_green_dot))
                .anchor(0.5f, 0.5f).title(getString(R.string.st_trip_start_marker)));
        map.addMarker(new MarkerOptions().position(end).icon(dot(R.color.st_tone_red_dot))
                .anchor(0.5f, 0.5f).title(getString(R.string.st_trip_end_marker)));
        playbackMarker = map.addMarker(new MarkerOptions().position(start).icon(carIcon())
                .anchor(0.5f, 0.5f).flat(true).zIndex(2f));
        LatLngBounds.Builder bounds = new LatLngBounds.Builder();
        for (LatLng p : route) bounds.include(p);
        try {
            map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds.build(), Math.round(48 * getResources().getDisplayMetrics().density)));
        } catch (Exception e) {
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(start, 14f));
        }
    }

    /** A white-ringed dot, as in the design. */
    private BitmapDescriptor dot(@ColorRes int color) {
        int size = Math.round(20 * getResources().getDisplayMetrics().density);
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xFFFFFFFF);
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint);
        paint.setColor(ContextCompat.getColor(this, color));
        canvas.drawCircle(size / 2f, size / 2f, size / 2f - size * 0.18f, paint);
        return BitmapDescriptorFactory.fromBitmap(bitmap);
    }

    /** The car marker as a bitmap (a raw resource id breaks on some devices). */
    private BitmapDescriptor carIcon() {
        Drawable drawable = ContextCompat.getDrawable(this, R.drawable.ic_car_marker);
        if (drawable == null) return BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE);
        int size = Math.round(36 * getResources().getDisplayMetrics().density);
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        drawable.setBounds(0, 0, size, size);
        drawable.draw(canvas);
        return BitmapDescriptorFactory.fromBitmap(bitmap);
    }

    private void resolveEnds() {
        TrackingPoint first = points.get(0);
        TrackingPoint last = points.get(points.size() - 1);
        tvStartTime.setText(TimeText.clock(first.getEventTime()));
        tvEndTime.setText(TimeText.clock(last.getEventTime()));
        AddressResolver.resolveCached(this, first.getLatitude(), first.getLongitude(), a -> {
            if (isDestroyed()) return;
            tvStartAddress.setText(a);
            tripStart.setContentDescription(getString(R.string.st_trip_start, tvStartTime.getText(), a));
        });
        AddressResolver.resolveCached(this, last.getLatitude(), last.getLongitude(), a -> {
            if (isDestroyed()) return;
            tvEndAddress.setText(a);
            tripEnd.setContentDescription(getString(R.string.st_trip_end, tvEndTime.getText(), a));
        });
    }

    /**
     * Stops (stationary for at least a minute) and total time stationary, from the points. The tracker
     * data has no ignition flag per point, so a stop and idling with the engine on look the same here.
     */
    private void countStationary() {
        int stops = 0;
        long stationaryMs = 0;
        Instant since = null;
        boolean counted = false;
        for (TrackingPoint p : points) {
            Instant t = TimeText.parse(p.getEventTime());
            if (t == null) continue;
            if (p.getSpeed() <= STATIONARY_KMH) {
                if (since == null) {
                    since = t;
                    counted = false;
                } else if (!counted && t.toEpochMilli() - since.toEpochMilli() >= STATIONARY_MIN_MS) {
                    stops++;
                    counted = true;
                }
            } else {
                if (since != null && counted) stationaryMs += t.toEpochMilli() - since.toEpochMilli();
                since = null;
                counted = false;
            }
        }
        if (since != null && counted) {
            Instant lastT = TimeText.parse(points.get(points.size() - 1).getEventTime());
            if (lastT != null) stationaryMs += lastT.toEpochMilli() - since.toEpochMilli();
        }
        stopsTile.value(Figures.count(stops), null);
        idleTile.value(Figures.hoursMinutes(this, stationaryMs / 60000.0), null);
    }

    // -------------------------------------------------------------------------------- playback

    private void play() {
        if (points.isEmpty()) return;
        if (currentIndex >= points.size() - 1) currentIndex = 0;
        playing = true;
        btnPlay.setImageResource(R.drawable.ic_st_pause);
        btnPlay.setContentDescription(getString(R.string.st_trip_pause));
        playbackHandler.removeCallbacks(tick);
        playbackHandler.postDelayed(tick, PLAYBACK_INTERVAL_MS);
    }

    private void pause() {
        playing = false;
        btnPlay.setImageResource(R.drawable.ic_st_play);
        btnPlay.setContentDescription(getString(R.string.st_trip_play));
        playbackHandler.removeCallbacks(tick);
    }

    private void showPosition(int index) {
        if (points.isEmpty() || index < 0 || index >= points.size()) return;
        TrackingPoint p = points.get(index);
        if (playbackMarker != null) {
            playbackMarker.setPosition(route.get(index));
            playbackMarker.setRotation(bearingToNext(index));
        }
        // A view of the existing list, not a copy per tick.
        if (traveledPolyline != null) traveledPolyline.setPoints(route.subList(0, index + 1));
        String speed = Figures.speed(p.getSpeed());
        String time = TimeText.clock(p.getEventTime());
        tvSpeed.setText(speed);
        tvSpeedTime.setText(time);
        speedCard.setContentDescription(getString(R.string.st_trip_at, speed, time));
        programmaticSeek = true;
        seek.setProgress(index);
        programmaticSeek = false;
    }

    /** Points carry no heading, so the car turns toward the next point. */
    private float bearingToNext(int index) {
        if (index >= points.size() - 1) return playbackMarker != null ? playbackMarker.getRotation() : 0f;
        TrackingPoint from = points.get(index);
        TrackingPoint to = points.get(index + 1);
        double lat1 = Math.toRadians(from.getLatitude());
        double lat2 = Math.toRadians(to.getLatitude());
        double dLon = Math.toRadians(to.getLongitude() - from.getLongitude());
        double y = Math.sin(dLon) * Math.cos(lat2);
        double x = Math.cos(lat1) * Math.sin(lat2) - Math.sin(lat1) * Math.cos(lat2) * Math.cos(dLon);
        return (float) ((Math.toDegrees(Math.atan2(y, x)) + 360) % 360);
    }

    private static boolean valid(double lat, double lng) {
        return !(lat == 0 && lng == 0) && lat >= -90 && lat <= 90 && lng >= -180 && lng <= 180;
    }

    @Override
    protected void onPause() {
        super.onPause();
        pause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        playbackHandler.removeCallbacks(tick);
    }
}
