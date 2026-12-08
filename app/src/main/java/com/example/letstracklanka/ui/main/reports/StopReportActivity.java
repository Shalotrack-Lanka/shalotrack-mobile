package com.example.letstracklanka.ui.main.reports;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.letstracklanka.R;
import com.example.letstracklanka.data.model.StopSummary;
import com.example.letstracklanka.data.model.TripsReportResponse;
import com.example.letstracklanka.data.remote.ApiClient;
import com.example.letstracklanka.data.remote.ShaloTrackApi;
import com.example.letstracklanka.ui.common.EdgeToEdge;
import com.example.letstracklanka.ui.common.EmptyState;
import com.example.letstracklanka.ui.common.Figures;
import com.example.letstracklanka.ui.common.InlineBanner;
import com.example.letstracklanka.ui.common.MapLinks;
import com.example.letstracklanka.ui.common.StatTile;
import com.example.letstracklanka.ui.common.TopBar;
import com.example.letstracklanka.utils.ApiErrors;
import com.example.letstracklanka.utils.ApiJson;

import java.util.ArrayList;
import java.util.List;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Stop report: every stop in the chosen days, grouped by day, with the number of stops, the total time
 * stopped and the longest stop on top. Uses the stops the trips endpoint already returns
 * (GET api/GpsTracking/trips); no extra server call. Tapping a stop opens it in the phone's maps app.
 * No Toast or dialog.
 */
public class StopReportActivity extends AppCompatActivity {

    public static final String EXTRA_VEHICLE_ID = ReportRange.EXTRA_VEHICLE_ID;
    public static final String EXTRA_VEHICLE_NAME = ReportRange.EXTRA_VEHICLE_NAME;
    public static final String EXTRA_FROM_MILLIS = ReportRange.EXTRA_FROM_MILLIS;
    public static final String EXTRA_TO_MILLIS = ReportRange.EXTRA_TO_MILLIS;

    private ShaloTrackApi trackingApi;
    private ReportRange range;

    private InlineBanner banner;
    private EmptyState empty;
    private View progress, hint;
    private ViewGroup summary;
    private StatTile count, total, longest;
    private RecyclerView list;
    private StopReportAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_stop_report);
        range = ReportRange.from(getIntent());
        TopBar.bind(this, getString(R.string.st_report_title_stops), range.plate, range.label(this));
        EdgeToEdge.padBottom(findViewById(R.id.stopReportContent));

        trackingApi = ApiClient.getClient().create(ShaloTrackApi.class);
        banner = InlineBanner.in(this);
        empty = new EmptyState(findViewById(R.id.emptyState));
        progress = findViewById(R.id.stopReportProgress);
        hint = findViewById(R.id.tvStopReportHint);
        summary = findViewById(R.id.stopSummary);
        list = findViewById(R.id.rvStopReport);

        StatTile[] tiles = StatTile.row(summary, 3, 8, 0);
        count = tiles[0].label(getString(R.string.st_stop_count), R.drawable.ic_st_stop);
        total = tiles[1].label(getString(R.string.st_stop_total), R.drawable.ic_st_clock);
        longest = tiles[2].label(getString(R.string.st_stop_longest), R.drawable.ic_st_flag);

        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new StopReportAdapter((stop, address) -> {
            if (!MapLinks.open(this, stop.getLatitude(), stop.getLongitude(), address)) {
                banner.showError(R.string.freq_no_maps, null);
            }
        });
        list.setAdapter(adapter);

        if (!range.valid()) {
            progress.setVisibility(View.GONE);
            banner.showError(R.string.st_report_missing, null);
            return;
        }
        load();
    }

    private void load() {
        progress.setVisibility(View.VISIBLE);
        trackingApi.getTripsSummary(range.vehicleId, range.fromIso(), range.toIso()).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                if (isFinishing() || isDestroyed()) {
                    ApiErrors.close(response);
                    return;
                }
                progress.setVisibility(View.GONE);
                if (response.isSuccessful()) {
                    TripsReportResponse report = null;
                    try (ResponseBody body = response.body()) {
                        if (body != null) report = ApiJson.object(body.string(), TripsReportResponse.class);
                    } catch (Exception ignored) {
                        report = null;
                    }
                    if (report == null) {
                        banner.showError(R.string.st_report_load_failed, () -> load());
                        return;
                    }
                    render(report.getStops());
                    return;
                }
                if (response.code() == 401) {
                    ApiErrors.close(response);
                    banner.showError(R.string.st_error_session_expired, null);
                    return;
                }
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

    private void render(List<StopSummary> stops) {
        List<StopSummary> clean = new ArrayList<>();
        if (stops != null) for (StopSummary s : stops) if (s != null) clean.add(s);
        if (clean.isEmpty()) {
            summary.setVisibility(View.GONE);
            list.setVisibility(View.GONE);
            hint.setVisibility(View.GONE);
            empty.show(getString(R.string.st_stop_empty_title), getString(R.string.st_stop_empty_body), null, null);
            return;
        }
        empty.hide();
        double sum = 0;
        double max = 0;
        for (StopSummary s : clean) {
            double m = Math.max(0, s.getDurationMinutes());
            sum += m;
            max = Math.max(max, m);
        }
        count.value(Figures.count(clean.size()), null);
        total.value(Figures.hoursMinutes(this, sum), null);
        longest.value(Figures.hoursMinutes(this, max), null);
        summary.setVisibility(View.VISIBLE);
        list.setVisibility(View.VISIBLE);
        hint.setVisibility(View.VISIBLE);
        adapter.updateStops(this, clean);
    }
}
