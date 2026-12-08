package com.example.letstracklanka.ui.main.reports;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.letstracklanka.R;
import com.example.letstracklanka.data.model.AlertReportResponse;
import com.example.letstracklanka.data.model.AlertResponse;
import com.example.letstracklanka.data.remote.ApiClient;
import com.example.letstracklanka.data.remote.ApiService;
import com.example.letstracklanka.ui.common.EdgeToEdge;
import com.example.letstracklanka.ui.common.EmptyState;
import com.example.letstracklanka.ui.common.Figures;
import com.example.letstracklanka.ui.common.InlineBanner;
import com.example.letstracklanka.ui.common.Pill;
import com.example.letstracklanka.ui.common.TopBar;
import com.example.letstracklanka.ui.main.AlertAdapter;
import com.example.letstracklanka.utils.ApiErrors;
import com.example.letstracklanka.utils.ApiJson;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Alert report (GET api/Alerts/report): how many alerts of each kind in the chosen days, then every alert,
 * grouped by day with the same rows as the Alerts tab. A report is a read-only snapshot: tapping a row
 * does nothing and opening it never marks alerts as read. No Toast or dialog.
 */
public class AlertReportActivity extends AppCompatActivity {

    public static final String EXTRA_VEHICLE_ID = ReportRange.EXTRA_VEHICLE_ID;
    public static final String EXTRA_VEHICLE_NAME = ReportRange.EXTRA_VEHICLE_NAME;
    public static final String EXTRA_FROM_MILLIS = ReportRange.EXTRA_FROM_MILLIS;
    public static final String EXTRA_TO_MILLIS = ReportRange.EXTRA_TO_MILLIS;

    private ApiService api;
    private ReportRange range;

    private InlineBanner banner;
    private EmptyState empty;
    private View progress, summary, note;
    private TextView tvTotal, tvTotalLabel;
    private ViewGroup counts;
    private RecyclerView list;
    private AlertAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_alert_report);
        range = ReportRange.from(getIntent());
        TopBar.bind(this, getString(R.string.st_report_title_alerts), range.plate, range.label(this));
        EdgeToEdge.padBottom(findViewById(R.id.alertReportContent));

        api = ApiClient.getClient().create(ApiService.class);
        banner = InlineBanner.in(this);
        empty = new EmptyState(findViewById(R.id.emptyState));
        progress = findViewById(R.id.alertReportProgress);
        summary = findViewById(R.id.alertSummary);
        note = findViewById(R.id.tvAlertReportNote);
        tvTotal = findViewById(R.id.tvAlertReportTotal);
        tvTotalLabel = findViewById(R.id.tvAlertReportTotalLabel);
        counts = findViewById(R.id.groupAlertCounts);
        list = findViewById(R.id.rvAlertReport);

        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new AlertAdapter(new ArrayList<>(), alert -> { /* read-only */ });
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
        api.getAlertReport(range.vehicleId, range.fromIso(), range.toIso()).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                if (isFinishing() || isDestroyed()) {
                    ApiErrors.close(response);
                    return;
                }
                progress.setVisibility(View.GONE);
                if (response.isSuccessful()) {
                    AlertReportResponse report = null;
                    try (ResponseBody body = response.body()) {
                        if (body != null) report = ApiJson.object(body.string(), AlertReportResponse.class);
                    } catch (Exception ignored) {
                        report = null;
                    }
                    if (report == null) {
                        banner.showError(R.string.st_report_load_failed, () -> load());
                        return;
                    }
                    render(report);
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

    private void render(AlertReportResponse report) {
        List<AlertResponse> alerts = report.getAlerts() != null ? report.getAlerts() : new ArrayList<>();
        int total = Math.max(report.getTotalCount(), alerts.size());
        if (total == 0) {
            summary.setVisibility(View.GONE);
            list.setVisibility(View.GONE);
            note.setVisibility(View.GONE);
            empty.show(getString(R.string.st_alert_report_empty_title), getString(R.string.st_alert_report_empty_body), null, null);
            return;
        }
        empty.hide();
        summary.setVisibility(View.VISIBLE);
        list.setVisibility(View.VISIBLE);
        note.setVisibility(View.VISIBLE);

        tvTotal.setText(Figures.count(total));
        tvTotalLabel.setText(getResources().getQuantityString(R.plurals.st_alert_report_total, total));

        // Per kind, highest first. Unknown kinds fold into "Other".
        Map<AlertAdapter.Kind, Integer> byKind = new EnumMap<>(AlertAdapter.Kind.class);
        if (report.getCountsByType() != null) {
            for (Map.Entry<String, Integer> e : report.getCountsByType().entrySet()) {
                if (e.getValue() == null || e.getValue() <= 0) continue;
                AlertAdapter.Kind k = AlertAdapter.Kind.of(e.getKey());
                Integer was = byKind.get(k);
                byKind.put(k, (was == null ? 0 : was) + e.getValue());
            }
        }
        List<Map.Entry<AlertAdapter.Kind, Integer>> sorted = new ArrayList<>(byKind.entrySet());
        sorted.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        counts.removeAllViews();
        StringBuilder spoken = new StringBuilder(tvTotal.getText() + " " + tvTotalLabel.getText());
        LayoutInflater inflater = LayoutInflater.from(this);
        for (Map.Entry<AlertAdapter.Kind, Integer> e : sorted) {
            TextView chip = (TextView) inflater.inflate(R.layout.item_st_count_pill, counts, false);
            String label = getString(e.getKey().titleRes());
            Pill.apply(chip, label + "  " + Figures.count(e.getValue()), e.getKey().pillTone());
            counts.addView(chip);
            spoken.append(". ").append(getString(R.string.st_alert_report_count, label, e.getValue()));
        }
        summary.setContentDescription(spoken);

        adapter.updateAlerts(this, alerts);
    }
}
