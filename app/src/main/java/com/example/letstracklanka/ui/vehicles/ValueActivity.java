package com.example.letstracklanka.ui.vehicles;

import android.os.Bundle;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.letstracklanka.R;
import com.example.letstracklanka.data.model.DailyStatResponse;
import com.example.letstracklanka.data.model.VehicleStatsResponse;
import com.example.letstracklanka.data.remote.ApiClient;
import com.example.letstracklanka.data.remote.ApiService;
import com.example.letstracklanka.ui.common.BarChartView;
import com.example.letstracklanka.ui.common.EdgeToEdge;
import com.example.letstracklanka.ui.common.EmptyState;
import com.example.letstracklanka.ui.common.Figures;
import com.example.letstracklanka.ui.common.InlineBanner;
import com.example.letstracklanka.ui.common.Segments;
import com.example.letstracklanka.ui.common.StatTile;
import com.example.letstracklanka.ui.common.TopBar;
import com.example.letstracklanka.utils.ApiErrors;
import com.example.letstracklanka.utils.ApiJson;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Statistics for one vehicle (GET api/VehicleStats/{id}?period=): a period choice, six figures and a chart
 * of the chosen figure per day. The server checks the caller may see the vehicle. Reports for a chosen
 * date range live in the Distance report (KmReportActivity), so this screen has no date-range mode.
 * Answers for an older period choice are dropped. No Toast or dialog.
 */
public class ValueActivity extends AppCompatActivity {

    public static final String EXTRA_VEHICLE_ID = "extra_vehicle_id";
    public static final String EXTRA_VEHICLE_NAME = "extra_vehicle_name";
    public static final String EXTRA_VEHICLE_MODEL = "extra_vehicle_model";
    /** False for a tracker with no ignition wire (LK208): its engine-on time is always zero, so that tile is left out. */
    public static final String EXTRA_SHOW_IGNITION = "extra_show_ignition";

    private static final String STATE_PERIOD = "period";
    private static final String STATE_METRIC = "metric";
    private static final String[] PERIODS = {"today", "week", "month", "all"};
    private static final DateTimeFormatter DAY_MONTH = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault());
    private static final DateTimeFormatter DAY_ONLY = DateTimeFormatter.ofPattern("EEE", Locale.getDefault());
    private static final DateTimeFormatter DATE_ONLY = DateTimeFormatter.ofPattern("d", Locale.getDefault());

    private enum Metric { DISTANCE, TRIPS, STOPS, ENGINE_ON, AVG_SPEED, TOP_SPEED }

    private ApiService api;
    private String vehicleId;
    private int period = 1;
    private Metric metric = Metric.DISTANCE;
    private int request;
    @Nullable private VehicleStatsResponse stats;

    private InlineBanner banner;
    private EmptyState empty;
    private View progress, group;
    private Segments segments;
    private final StatTile[] tiles = new StatTile[Metric.values().length];
    private TextView tvChartTitle, tvChartRange, tvHint;
    private BarChartView chart;
    private HorizontalScrollView chartScroll;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_value);
        vehicleId = getIntent().getStringExtra(EXTRA_VEHICLE_ID);
        TopBar.bind(this, getString(R.string.st_stats_title), getIntent().getStringExtra(EXTRA_VEHICLE_NAME),
                getIntent().getStringExtra(EXTRA_VEHICLE_MODEL));
        EdgeToEdge.padBottom(findViewById(R.id.valueContent));
        if (savedInstanceState != null) {
            period = Math.max(0, Math.min(PERIODS.length - 1, savedInstanceState.getInt(STATE_PERIOD, 1)));
            int m = savedInstanceState.getInt(STATE_METRIC, 0);
            if (m >= 0 && m < Metric.values().length) metric = Metric.values()[m];
        }

        api = ApiClient.getClient().create(ApiService.class);
        banner = InlineBanner.in(this);
        empty = new EmptyState(findViewById(R.id.emptyState));
        progress = findViewById(R.id.progressValue);
        group = findViewById(R.id.groupValueStats);
        tvChartTitle = findViewById(R.id.tvChartTitle);
        tvChartRange = findViewById(R.id.tvChartRange);
        tvHint = findViewById(R.id.tvOverspeedSummary);
        chart = findViewById(R.id.chartValue);
        chartScroll = findViewById(R.id.scrollChart);

        segments = Segments.build(findViewById(R.id.segmentsPeriod), new CharSequence[]{
                getString(R.string.st_stats_today), getString(R.string.st_stats_week),
                getString(R.string.st_stats_month), getString(R.string.st_stats_all)}, period, i -> {
            period = i;
            load();
        });

        LinearLayout tileBox = findViewById(R.id.valueTiles);
        StatTile[] first = StatTile.row(tileBox, 3, 8, 0);
        // An LK208 has no ignition wire: no engine-on tile (its tile slot stays null), so the second row has two.
        boolean showIgnition = getIntent().getBooleanExtra(EXTRA_SHOW_IGNITION, true);
        StatTile[] second = StatTile.row(tileBox, showIgnition ? 3 : 2, 8, 8);
        int k = 0;
        tiles[Metric.DISTANCE.ordinal()] = first[0].label(getString(R.string.st_stats_distance), R.drawable.ic_st_route);
        tiles[Metric.TRIPS.ordinal()] = first[1].label(getString(R.string.st_stats_trips), R.drawable.ic_st_flag);
        tiles[Metric.STOPS.ordinal()] = first[2].label(getString(R.string.st_stats_stops), R.drawable.ic_st_stop);
        if (showIgnition) tiles[Metric.ENGINE_ON.ordinal()] = second[k++].label(getString(R.string.st_stats_engine_on), R.drawable.ic_st_clock);
        tiles[Metric.AVG_SPEED.ordinal()] = second[k++].label(getString(R.string.st_stats_avg_speed), R.drawable.ic_st_gauge);
        tiles[Metric.TOP_SPEED.ordinal()] = second[k].label(getString(R.string.st_stats_top_speed), R.drawable.ic_st_gauge);
        for (Metric m : Metric.values()) {
            if (tiles[m.ordinal()] != null) tiles[m.ordinal()].setOnClickListener(v -> choose(m));
        }
        if (tiles[metric.ordinal()] == null) metric = Metric.DISTANCE;

        if (vehicleId == null || vehicleId.trim().isEmpty()) {
            progress.setVisibility(View.GONE);
            banner.showError(R.string.st_stats_no_vehicle, null);
            return;
        }
        load();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_PERIOD, period);
        outState.putInt(STATE_METRIC, metric.ordinal());
    }

    // ------------------------------------------------------------------------------ data

    private void load() {
        final int mine = ++request;
        banner.hide();
        progress.setVisibility(View.VISIBLE);
        api.getVehicleStats(vehicleId, PERIODS[period]).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                if (mine != request || isFinishing() || isDestroyed()) {
                    ApiErrors.close(response);
                    return;
                }
                progress.setVisibility(View.GONE);
                if (response.isSuccessful()) {
                    VehicleStatsResponse parsed = null;
                    try (ResponseBody body = response.body()) {
                        if (body != null) parsed = ApiJson.object(body.string(), VehicleStatsResponse.class);
                    } catch (Exception ignored) {
                        parsed = null;
                    }
                    if (parsed == null) {
                        banner.showError(R.string.st_stats_load_failed, () -> load());
                        return;
                    }
                    render(parsed);
                    return;
                }
                if (response.code() == 401) {
                    ApiErrors.close(response);
                    banner.showError(R.string.st_error_session_expired, null);
                    return;
                }
                banner.showError(ApiErrors.read(response, getString(R.string.st_stats_load_failed)).message, () -> load());
            }

            @Override
            public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
                if (mine != request || isFinishing() || isDestroyed()) return;
                progress.setVisibility(View.GONE);
                banner.showError(R.string.st_error_network, () -> load());
            }
        });
    }

    private void render(VehicleStatsResponse s) {
        stats = s;
        if (s.getTotalTripCount() == 0 && s.getTotalStopCount() == 0 && s.getTotalDistanceKm() <= 0) {
            group.setVisibility(View.GONE);
            empty.show(getString(R.string.st_stats_empty_title), getString(R.string.st_stats_empty_body), null, null);
            return;
        }
        empty.hide();
        group.setVisibility(View.VISIBLE);
        tiles[Metric.DISTANCE.ordinal()].value(Figures.km(s.getTotalDistanceKm()), getString(R.string.st_fig_km_unit));
        tiles[Metric.TRIPS.ordinal()].value(Figures.count(s.getTotalTripCount()), null);
        tiles[Metric.STOPS.ordinal()].value(Figures.count(s.getTotalStopCount()), null);
        if (tiles[Metric.ENGINE_ON.ordinal()] != null) {
            tiles[Metric.ENGINE_ON.ordinal()].value(Figures.hoursMinutes(this, s.getTotalIgnitionOnMinutes()), null);
        }
        tiles[Metric.AVG_SPEED.ordinal()].value(Figures.speed(s.getAverageSpeed()), getString(R.string.st_fig_kmh));
        tiles[Metric.TOP_SPEED.ordinal()].value(Figures.speed(s.getMaxSpeed()), getString(R.string.st_fig_kmh));
        int over = s.getOverspeedIncidentCount();
        tvHint.setText(over > 0
                ? getResources().getQuantityString(R.plurals.st_stats_hint_overspeed, over, over)
                : getString(R.string.st_stats_hint));
        choose(metric);
    }

    private void choose(Metric m) {
        metric = m;
        for (Metric each : Metric.values()) {
            if (tiles[each.ordinal()] != null) tiles[each.ordinal()].setSelected(each == m);
        }
        if (stats == null) return;

        List<DailyStatResponse> days = new ArrayList<>();
        if (stats.getDailyBreakdown() != null) for (DailyStatResponse d : stats.getDailyBreakdown()) if (d != null) days.add(d);
        double[] values = new double[days.size()];
        String[] labels = new String[days.size()];
        boolean shortRange = days.size() <= 8;
        for (int i = 0; i < days.size(); i++) {
            values[i] = valueFor(days.get(i), m);
            LocalDate date = parseDay(days.get(i).getDate());
            labels[i] = date == null ? "" : date.format(shortRange ? DAY_ONLY : DATE_ONLY);
        }
        String name = tileName(m);
        tvChartTitle.setText(getString(R.string.st_stats_chart_title, name));
        tvChartRange.setText(rangeText(days));
        chart.setData(values, labels, days.size() - 1, v -> format(m, v));
        chartScroll.post(() -> chartScroll.fullScroll(View.FOCUS_RIGHT));
    }

    private String tileName(Metric m) {
        switch (m) {
            case TRIPS: return getString(R.string.st_stats_trips);
            case STOPS: return getString(R.string.st_stats_stops);
            case ENGINE_ON: return getString(R.string.st_stats_engine_on);
            case AVG_SPEED: return getString(R.string.st_stats_avg_speed);
            case TOP_SPEED: return getString(R.string.st_stats_top_speed);
            case DISTANCE:
            default: return getString(R.string.st_stats_distance);
        }
    }

    private static double valueFor(DailyStatResponse day, Metric m) {
        switch (m) {
            case TRIPS: return day.getTripCount();
            case STOPS: return day.getStopCount();
            case ENGINE_ON: return day.getIgnitionOnMinutes();
            case AVG_SPEED: return day.getAverageSpeed();
            case TOP_SPEED: return day.getMaxSpeed();
            case DISTANCE:
            default: return day.getDistanceKm();
        }
    }

    private String format(Metric m, double v) {
        switch (m) {
            case TRIPS:
            case STOPS: return Figures.count(Math.round(v));
            case ENGINE_ON: return Figures.hoursMinutes(this, v);
            case AVG_SPEED:
            case TOP_SPEED: return Figures.speed(v);
            case DISTANCE:
            default: return Figures.km(v);
        }
    }

    @Nullable
    private static LocalDate parseDay(@Nullable String iso) {
        if (iso == null || iso.length() < 10) return null;
        try {
            return LocalDate.parse(iso.substring(0, 10));
        } catch (Exception e) {
            return null;
        }
    }

    private String rangeText(List<DailyStatResponse> days) {
        if (days.isEmpty()) return "";
        LocalDate a = parseDay(days.get(0).getDate());
        LocalDate b = parseDay(days.get(days.size() - 1).getDate());
        if (a == null || b == null) return "";
        if (a.equals(b)) return b.format(DAY_MONTH);
        return getString(R.string.st_report_range, a.format(DAY_MONTH), b.format(DAY_MONTH));
    }
}
