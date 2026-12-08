package com.example.letstracklanka.ui.main.reports;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.letstracklanka.R;
import com.example.letstracklanka.data.model.DailyStatResponse;
import com.example.letstracklanka.data.model.VehicleStatsResponse;
import com.example.letstracklanka.data.remote.ApiClient;
import com.example.letstracklanka.data.remote.ApiService;
import com.example.letstracklanka.ui.common.EdgeToEdge;
import com.example.letstracklanka.ui.common.EmptyState;
import com.example.letstracklanka.ui.common.Figures;
import com.example.letstracklanka.ui.common.InlineBanner;
import com.example.letstracklanka.ui.common.RowDividers;
import com.example.letstracklanka.ui.common.StatTile;
import com.example.letstracklanka.ui.common.TopBar;
import com.example.letstracklanka.utils.ApiErrors;
import com.example.letstracklanka.utils.ApiJson;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Distance report: totals for the chosen days, then one row per day (newest first). One call to
 * GET api/VehicleStats/{id}/range, whose response already carries a breakdown per local day; the server
 * checks the caller may see the vehicle and caps the range at 90 days. No Toast or dialog.
 */
public class KmReportActivity extends AppCompatActivity {

    public static final String EXTRA_VEHICLE_ID = ReportRange.EXTRA_VEHICLE_ID;
    public static final String EXTRA_VEHICLE_NAME = ReportRange.EXTRA_VEHICLE_NAME;
    public static final String EXTRA_FROM_MILLIS = ReportRange.EXTRA_FROM_MILLIS;
    public static final String EXTRA_TO_MILLIS = ReportRange.EXTRA_TO_MILLIS;

    private ApiService api;
    private ReportRange range;

    private InlineBanner banner;
    private EmptyState empty;
    private View progress, summary;
    private TextView tvOverspeed;
    private StatTile distance, engineOn, trips, stops, topSpeed;
    private KmReportDailyAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_km_report);
        range = ReportRange.from(getIntent());
        TopBar.bind(this, getString(R.string.st_report_title_distance), range.plate, range.label(this));
        EdgeToEdge.padBottom(findViewById(R.id.kmContent));

        api = ApiClient.getClient().create(ApiService.class);
        banner = InlineBanner.in(this);
        empty = new EmptyState(findViewById(R.id.emptyState));
        progress = findViewById(R.id.kmProgress);
        summary = findViewById(R.id.kmSummary);
        tvOverspeed = findViewById(R.id.tvKmOverspeed);

        android.view.ViewGroup tiles = findViewById(R.id.kmTiles);
        StatTile[] top = StatTile.row(tiles, 2, 8, 0);
        distance = top[0].label(getString(R.string.st_km_distance), R.drawable.ic_st_route).big(true);
        engineOn = top[1].label(getString(R.string.st_km_engine_on), R.drawable.ic_st_clock).big(true);
        StatTile[] second = StatTile.row(tiles, 3, 8, 8);
        trips = second[0].label(getString(R.string.st_km_trips), R.drawable.ic_st_flag);
        stops = second[1].label(getString(R.string.st_km_stops), R.drawable.ic_st_stop);
        topSpeed = second[2].label(getString(R.string.st_km_top_speed), R.drawable.ic_st_gauge);

        RecyclerView list = findViewById(R.id.rvKmDailyBreakdown);
        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new KmReportDailyAdapter();
        list.setAdapter(adapter);
        RowDividers.attach(list, false);

        if (!range.valid()) {
            progress.setVisibility(View.GONE);
            banner.showError(R.string.st_report_missing, null);
            return;
        }
        load();
    }

    private void load() {
        progress.setVisibility(View.VISIBLE);
        api.getVehicleStatsForRange(range.vehicleId, range.fromIso(), range.toIso()).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                if (isFinishing() || isDestroyed()) {
                    ApiErrors.close(response);
                    return;
                }
                progress.setVisibility(View.GONE);
                VehicleStatsResponse stats = null;
                if (response.isSuccessful()) {
                    try (ResponseBody body = response.body()) {
                        if (body != null) stats = ApiJson.object(body.string(), VehicleStatsResponse.class);
                    } catch (Exception ignored) {
                        stats = null;
                    }
                    if (stats == null) {
                        banner.showError(R.string.st_report_load_failed, () -> load());
                        return;
                    }
                    render(stats);
                    return;
                }
                if (response.code() == 401) {
                    ApiErrors.close(response);
                    banner.showError(R.string.st_error_session_expired, null);
                    return;
                }
                // 4xx carry the server's own words (e.g. the 90-day limit); 5xx never shown.
                banner.showError(ApiErrors.read(response, getString(R.string.st_report_load_failed)).message, () -> load());
            }

            @Override
            public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
                if (isFinishing() || isDestroyed()) return;
                progress.setVisibility(View.GONE);
                banner.showError(R.string.st_error_network, () -> load());
            }
        });
    }

    private void render(VehicleStatsResponse stats) {
        if (stats.getTotalTripCount() == 0 && stats.getTotalStopCount() == 0 && stats.getTotalDistanceKm() <= 0) {
            summary.setVisibility(View.GONE);
            empty.show(getString(R.string.st_km_empty_title), getString(R.string.st_km_empty_body), null, null);
            return;
        }
        empty.hide();
        summary.setVisibility(View.VISIBLE);

        distance.value(Figures.km(stats.getTotalDistanceKm()), getString(R.string.st_fig_km_unit));
        engineOn.value(Figures.hoursMinutes(this, stats.getTotalIgnitionOnMinutes()), null);
        trips.value(Figures.count(stats.getTotalTripCount()), null);
        stops.value(Figures.count(stats.getTotalStopCount()), null);
        topSpeed.value(Figures.speed(stats.getMaxSpeed()), getString(R.string.st_fig_kmh));

        int over = stats.getOverspeedIncidentCount();
        String avg = Figures.speed(stats.getAverageSpeed());
        tvOverspeed.setText(over > 0
                ? getResources().getQuantityString(R.plurals.st_km_overspeed, over, over, avg)
                : getString(R.string.st_km_no_overspeed, avg));

        // The API lists days oldest first (for charts); a report reads newest first.
        List<DailyStatResponse> days = new ArrayList<>();
        if (stats.getDailyBreakdown() != null) {
            for (DailyStatResponse d : stats.getDailyBreakdown()) if (d != null) days.add(d);
        }
        Collections.reverse(days);
        adapter.updateDays(days);
    }
}
