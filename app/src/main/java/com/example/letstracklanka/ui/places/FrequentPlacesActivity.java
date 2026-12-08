package com.example.letstracklanka.ui.places;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import com.example.letstracklanka.R;
import com.example.letstracklanka.data.model.DashboardVehicle;
import com.example.letstracklanka.data.model.SavedPlaceResponse;
import com.example.letstracklanka.data.model.TripSummary;
import com.example.letstracklanka.data.model.TripsReportResponse;
import com.example.letstracklanka.data.remote.ApiClient;
import com.example.letstracklanka.data.remote.ApiService;
import com.example.letstracklanka.data.remote.ShaloTrackApi;
import com.example.letstracklanka.ui.common.EdgeToEdge;
import com.example.letstracklanka.ui.common.EmptyState;
import com.example.letstracklanka.ui.common.InlineBanner;
import com.example.letstracklanka.ui.common.MapLinks;
import com.example.letstracklanka.ui.common.NetworkWatcher;
import com.example.letstracklanka.ui.common.Pill;
import com.example.letstracklanka.ui.common.Segments;
import com.example.letstracklanka.ui.common.TimeText;
import com.example.letstracklanka.ui.common.TopBar;
import com.example.letstracklanka.ui.common.VehicleField;
import com.example.letstracklanka.ui.main.AddressResolver;
import com.example.letstracklanka.utils.ApiErrors;
import com.example.letstracklanka.utils.ApiJson;
import com.example.letstracklanka.utils.FrequentPlaces;
import com.example.letstracklanka.utils.InputValidator;
import com.example.letstracklanka.utils.SecureScreen;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.BitmapDescriptor;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.LatLngBounds;
import com.google.android.gms.maps.model.MapStyleOptions;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.material.button.MaterialButton;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * "Where does this vehicle usually go?" Every finished trip's end point, from the vehicle's own tracker (never
 * the phone's GPS), grouped by FrequentPlaces (same rules as Fleet). Shows a small lite-mode map with numbered
 * pins, the vehicle and period, then the ranked list: visits, typical stay and the last visit. A place that is
 * already saved shows its name; the others offer "Name it", which saves that spot as a Place through the same
 * api/SavedPlaces call the Places screen uses (the server validates the name and coordinates again).
 *
 * Typical stay is the time between arriving (a trip's end) and leaving again (the next trip's start); the trip's
 * own duration is driving time and is never shown as a stay. Errors and empty results stay on the screen.
 */
public class FrequentPlacesActivity extends AppCompatActivity {

    private static final String STATE_DAYS = "days";
    private static final String STATE_VEHICLE = "vehicle";
    private static final int[] PERIOD_DAYS = {30, 90};
    private static final DateTimeFormatter WEEKDAY = DateTimeFormatter.ofPattern("EEE", Locale.getDefault());
    private static final DateTimeFormatter DAY_MONTH = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault());

    private ShaloTrackApi trackingApi;
    private ApiService api;

    private VehicleField vehicleField;
    private Segments segments;
    private InlineBanner banner;
    private EmptyState empty;
    private ProgressBar progress;
    private LinearLayout list;
    private TextView hint;
    private View mapFrame;
    @Nullable private GoogleMap map;

    @Nullable private DashboardVehicle vehicle;
    private int days = PERIOD_DAYS[0];
    @Nullable private String restoredVehicleId;
    /** Places on screen, so the map can draw them once it is ready. */
    private final List<FrequentPlaces.Place> shown = new ArrayList<>();
    /** The trips behind the list, so naming a place only re-reads the saved places, not 90 days of trips. */
    private List<TripSummary> lastTrips = new ArrayList<>();
    /** Newest request wins: a slow answer for a vehicle or period the customer already left is dropped. */
    private int requestSerial = 0;
    private boolean lastLoadFailed;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_frequent_places);
        SecureScreen.guardTouches(this);
        TopBar.bind(this, R.string.freq_title);
        EdgeToEdge.padBottom(findViewById(R.id.freqContent));

        if (savedInstanceState != null) {
            int d = savedInstanceState.getInt(STATE_DAYS, PERIOD_DAYS[0]);
            days = d == PERIOD_DAYS[1] ? PERIOD_DAYS[1] : PERIOD_DAYS[0];
            restoredVehicleId = savedInstanceState.getString(STATE_VEHICLE);
        }

        trackingApi = ApiClient.getClient().create(ShaloTrackApi.class);
        api = ApiClient.getClient().create(ApiService.class);
        banner = InlineBanner.in(this);
        empty = new EmptyState(findViewById(R.id.emptyState));
        progress = findViewById(R.id.progress);
        list = findViewById(R.id.listPlaces);
        hint = findViewById(R.id.tvFreqHint);
        mapFrame = findViewById(R.id.freqMapFrame);

        segments = Segments.build(findViewById(R.id.segmentsPeriod),
                new CharSequence[]{getString(R.string.freq_last_30), getString(R.string.freq_last_90)},
                days == PERIOD_DAYS[1] ? 1 : 0, index -> {
                    days = PERIOD_DAYS[index];
                    load();
                });

        vehicleField = new VehicleField(this, findViewById(R.id.stVehicleField), false);
        vehicleField.setListener(v -> {
            vehicle = v;
            if (v == null) {
                clear();
                if (vehicleField.hasNoVehicles()) {
                    empty.show(getString(R.string.freq_no_vehicles), null, null, null);
                }
                return;
            }
            load();
        });

        SupportMapFragment fragment = (SupportMapFragment) getSupportFragmentManager().findFragmentById(R.id.mapFrequent);
        if (fragment != null) fragment.getMapAsync(this::onMapReady);

        NetworkWatcher.watch(this, new NetworkWatcher.Listener() {
            @Override
            public void onLost() {
                banner.showOffline(R.string.st_error_network, null);
            }

            @Override
            public void onRestored() {
                banner.hide();
                if (lastLoadFailed && vehicle != null) load();
            }
        });

        vehicleField.load(restoredVehicleId);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_DAYS, days);
        if (vehicle != null) outState.putString(STATE_VEHICLE, vehicle.getVehicleId());
    }

    // ------------------------------------------------------------------------------- map

    private void onMapReady(@NonNull GoogleMap googleMap) {
        map = googleMap;
        try {
            map.setMapStyle(MapStyleOptions.loadRawResourceStyle(this, R.raw.map_style_daylight));
        } catch (Exception ignored) {
            // the default style is fine
        }
        map.getUiSettings().setMapToolbarEnabled(false);
        // Lite mode opens the Google Maps app on any tap by default; the rows below do that on purpose instead.
        map.setOnMapClickListener(latLng -> { });
        map.setOnMarkerClickListener(marker -> true);
        drawPins();
    }

    private void drawPins() {
        if (map == null) return;
        map.clear();
        if (shown.isEmpty()) {
            mapFrame.setVisibility(View.GONE);
            return;
        }
        mapFrame.setVisibility(View.VISIBLE);
        LatLngBounds.Builder bounds = new LatLngBounds.Builder();
        for (int i = 0; i < shown.size(); i++) {
            FrequentPlaces.Place p = shown.get(i);
            LatLng at = new LatLng(p.lat, p.lng);
            map.addMarker(new MarkerOptions().position(at).icon(numberPin(i + 1)).anchor(0.5f, 0.5f));
            bounds.include(at);
        }
        final LatLngBounds area = bounds.build();
        final boolean single = shown.size() == 1;
        mapFrame.post(() -> {
            if (map == null || isFinishing() || isDestroyed()) return;
            int w = mapFrame.getWidth();
            int h = mapFrame.getHeight();
            if (single || w == 0 || h == 0) {
                map.moveCamera(CameraUpdateFactory.newLatLngZoom(area.getCenter(), 14f));
            } else {
                int pad = Math.round(32 * getResources().getDisplayMetrics().density);
                map.moveCamera(CameraUpdateFactory.newLatLngBounds(area, w, h, Math.min(pad, Math.min(w, h) / 4)));
            }
        });
    }

    /** Navy disc with a white ring and the rank, matching the list. */
    private BitmapDescriptor numberPin(int rank) {
        float d = getResources().getDisplayMetrics().density;
        int size = Math.round(26 * d);
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(ContextCompat.getColor(this, R.color.st_surface));
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint);
        paint.setColor(ContextCompat.getColor(this, R.color.st_navy));
        canvas.drawCircle(size / 2f, size / 2f, size / 2f - 2 * d, paint);
        paint.setColor(ContextCompat.getColor(this, R.color.st_surface));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12, getResources().getDisplayMetrics()));
        Typeface bold = ResourcesCompat.getFont(this, R.font.inter_bold);
        paint.setTypeface(bold != null ? bold : Typeface.DEFAULT_BOLD);
        Paint.FontMetrics fm = paint.getFontMetrics();
        canvas.drawText(String.valueOf(rank), size / 2f, size / 2f - (fm.ascent + fm.descent) / 2f, paint);
        return BitmapDescriptorFactory.fromBitmap(bitmap);
    }

    // ------------------------------------------------------------------------------ data

    private void clear() {
        ++requestSerial;
        shown.clear();
        list.removeAllViews();
        list.setVisibility(View.GONE);
        hint.setVisibility(View.GONE);
        progress.setVisibility(View.GONE);
        empty.hide();
        drawPins();
    }

    private void load() {
        DashboardVehicle v = vehicle;
        if (v == null) return;
        clear();
        banner.hide();
        final int serial = requestSerial;
        final String vehicleId = v.getVehicleId();
        progress.setVisibility(View.VISIBLE);
        vehicleField.setEnabled(false);
        segments.setEnabled(false);

        // The API rejects ranges over 90 days, so stay a few minutes inside the limit.
        Instant to = Instant.now();
        Instant from = to.minus(Duration.ofDays(days)).plus(Duration.ofMinutes(5));

        trackingApi.getTripsSummary(vehicleId, from.toString(), to.toString()).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                if (serial != requestSerial || isFinishing() || isDestroyed()) {
                    ApiErrors.close(response);
                    return;
                }
                if (response.isSuccessful()) {
                    TripsReportResponse report = null;
                    try (ResponseBody body = response.body()) {
                        if (body != null) report = ApiJson.object(body.string(), TripsReportResponse.class);
                    } catch (Exception ignored) {
                        report = null;
                    }
                    if (report == null) {
                        failed(getString(R.string.st_report_load_failed));
                        return;
                    }
                    List<TripSummary> trips = report.getTrips() != null ? report.getTrips() : new ArrayList<>();
                    lastTrips = trips;
                    loadSavedThenShow(trips, serial);
                    return;
                }
                if (response.code() == 401) {
                    ApiErrors.close(response);
                    failed(getString(R.string.st_error_session_expired));
                    return;
                }
                failed(ApiErrors.read(response, getString(R.string.st_report_load_failed)).message);
            }

            @Override
            public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
                if (serial != requestSerial || isFinishing() || isDestroyed()) return;
                failed(getString(R.string.st_error_network));
            }
        });
    }

    private void failed(CharSequence message) {
        lastLoadFailed = true;
        progress.setVisibility(View.GONE);
        vehicleField.setEnabled(true);
        segments.setEnabled(true);
        banner.showError(message, this::load);
    }

    /** After "Name it": the same trips with the new name on them. */
    private void refreshNames() {
        loadSavedThenShow(lastTrips, ++requestSerial);
    }

    /** Saved places only add names. If they can't be loaded the list still shows, without names. */
    private void loadSavedThenShow(List<TripSummary> trips, int serial) {
        api.getMyPlaces().enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                List<FrequentPlaces.Saved> saved = new ArrayList<>();
                if (response.isSuccessful()) {
                    try (ResponseBody body = response.body()) {
                        List<SavedPlaceResponse> places = body != null
                                ? ApiJson.list(body.string(), SavedPlaceResponse.class) : null;
                        if (places != null) {
                            for (SavedPlaceResponse p : places) {
                                saved.add(new FrequentPlaces.Saved(p.getName(), p.getLatitude(), p.getLongitude()));
                            }
                        }
                    } catch (Exception ignored) {
                        saved.clear();
                    }
                } else {
                    ApiErrors.close(response);
                }
                show(trips, saved, serial);
            }

            @Override
            public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
                show(trips, new ArrayList<>(), serial);
            }
        });
    }

    private void show(List<TripSummary> trips, List<FrequentPlaces.Saved> saved, int serial) {
        if (serial != requestSerial || isFinishing() || isDestroyed()) return;
        lastLoadFailed = false;
        progress.setVisibility(View.GONE);
        vehicleField.setEnabled(true);
        segments.setEnabled(true);

        shown.clear();
        shown.addAll(FrequentPlaces.build(visits(trips), saved));
        drawPins();
        list.removeAllViews();
        if (shown.isEmpty()) {
            list.setVisibility(View.GONE);
            hint.setVisibility(View.GONE);
            empty.show(getString(R.string.freq_empty_title), getString(R.string.freq_empty, days), null, null);
            return;
        }
        empty.hide();
        LayoutInflater inflater = LayoutInflater.from(this);
        for (int i = 0; i < shown.size(); i++) {
            list.addView(row(inflater, shown.get(i), i + 1, serial));
        }
        list.setVisibility(View.VISIBLE);
        hint.setVisibility(View.VISIBLE);
    }

    /**
     * Finished trips as visits, oldest first. A visit's stay runs from that trip's end to the next trip's start;
     * the latest trip's stay is unknown (the vehicle may still be there), as is one that overlaps the next trip.
     */
    private static List<FrequentPlaces.Visit> visits(List<TripSummary> trips) {
        List<TripSummary> done = new ArrayList<>();
        for (TripSummary t : trips) {
            if (t != null && !t.isInProgress() && TimeText.parse(t.getStartTime()) != null) done.add(t);
        }
        Collections.sort(done, (a, b) -> TimeText.parse(a.getStartTime()).compareTo(TimeText.parse(b.getStartTime())));
        List<FrequentPlaces.Visit> out = new ArrayList<>();
        for (int i = 0; i < done.size(); i++) {
            TripSummary t = done.get(i);
            int stay = -1;
            Instant end = TimeText.parse(t.getEndTime());
            if (end != null && i + 1 < done.size()) {
                Instant nextStart = TimeText.parse(done.get(i + 1).getStartTime());
                if (nextStart != null && !nextStart.isBefore(end)) {
                    stay = (int) Math.min(Integer.MAX_VALUE, Duration.between(end, nextStart).toMinutes());
                }
            }
            out.add(new FrequentPlaces.Visit(t.getEndLatitude(), t.getEndLongitude(), t.getEndTime(),
                    (int) Math.round(t.getDurationMinutes()), stay));
        }
        return out;
    }

    // ------------------------------------------------------------------------------- rows

    private View row(LayoutInflater inflater, FrequentPlaces.Place p, int rank, int serial) {
        View row = inflater.inflate(R.layout.item_frequent_place, list, false);
        View open = row.findViewById(R.id.placeOpen);
        TextView tvTitle = row.findViewById(R.id.tvPlaceTitle);
        TextView tvMeta = row.findViewById(R.id.tvPlaceMeta);
        TextView tvSaved = row.findViewById(R.id.tvPlaceSaved);
        MaterialButton btnName = row.findViewById(R.id.btnNameIt);

        ((TextView) row.findViewById(R.id.tvRank)).setText(String.valueOf(rank));
        final String coords = String.format(Locale.US, "%.4f, %.4f", p.lat, p.lng);
        final String[] label = {p.savedName != null ? p.savedName : coords};
        final String[] address = {null};
        String meta = meta(p);
        tvTitle.setText(label[0]);
        tvMeta.setText(meta);

        if (p.savedName != null) {
            Pill.apply(tvSaved, p.savedName, Pill.Tone.NAVY);
            tvSaved.setVisibility(View.VISIBLE);
            btnName.setVisibility(View.GONE);
            open.setContentDescription(getString(R.string.freq_open_map, p.savedName, meta));
        } else {
            tvSaved.setVisibility(View.GONE);
            btnName.setVisibility(View.VISIBLE);
            btnName.setContentDescription(getString(R.string.freq_name_it_a11y, label[0]));
            btnName.setOnClickListener(v -> SavePlaceSheet.showAt(this, p.lat, p.lng, address[0], name -> {
                banner.showSuccess(getString(R.string.st_place_saved, name));
                refreshNames();
            }));
            open.setContentDescription(getString(R.string.freq_open_map, label[0], meta));
            // A street or area name is what people recognise; the coordinates stay as the fallback.
            AddressResolver.resolveCached(this, p.lat, p.lng, resolved -> {
                if (serial != requestSerial || isFinishing() || isDestroyed()) return;
                String clean = InputValidator.cleanLine(resolved);
                if (clean.isEmpty() || clean.matches("^-?\\d+[.,]\\d+, ?-?\\d+[.,]\\d+$")) return;
                label[0] = clean;
                address[0] = clean;
                tvTitle.setText(clean);
                open.setContentDescription(getString(R.string.freq_open_map, clean, meta));
                btnName.setContentDescription(getString(R.string.freq_name_it_a11y, clean));
            });
        }
        open.setOnClickListener(v -> {
            if (!MapLinks.open(this, p.lat, p.lng, label[0])) banner.showError(R.string.freq_no_maps, null);
        });
        return row;
    }

    /** "38 visits · about 11 h each · today", or without the stay when none is known. */
    private String meta(FrequentPlaces.Place p) {
        String last = lastVisit(p.lastVisitIso);
        int stay = p.averageStayMinutes();
        if (stay < 0) return getString(R.string.freq_meta_plain, p.visits, last);
        String each = stay < 60 ? getString(R.string.freq_about_min, Math.max(1, stay))
                : getString(R.string.freq_about_h, Math.round(stay / 60f));
        return getString(R.string.freq_meta_stay, p.visits, each, last);
    }

    /** "today", "yesterday", a weekday within the week, otherwise "9 Nov". */
    private String lastVisit(String iso) {
        LocalDate day = TimeText.localDay(iso);
        if (day == null) return "";
        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        if (day.equals(today)) return getString(R.string.freq_day_today);
        if (day.equals(today.minusDays(1))) return getString(R.string.freq_day_yesterday);
        if (day.isAfter(today.minusDays(7)) && !day.isAfter(today)) return day.format(WEEKDAY);
        return day.format(DAY_MONTH);
    }
}
