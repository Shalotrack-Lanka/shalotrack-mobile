package com.example.letstracklanka.ui.stats;

import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import com.example.letstracklanka.R;
import com.example.letstracklanka.data.model.VehicleResponse;
import com.example.letstracklanka.data.model.VehicleStatsResponse;
import com.example.letstracklanka.data.remote.ApiClient;
import com.example.letstracklanka.data.remote.ApiService;
import com.example.letstracklanka.ui.common.EdgeToEdge;
import com.example.letstracklanka.ui.common.Figures;
import com.example.letstracklanka.ui.common.InlineBanner;
import com.example.letstracklanka.ui.common.Plates;
import com.example.letstracklanka.ui.common.Segments;
import com.example.letstracklanka.ui.common.TopBar;
import com.example.letstracklanka.utils.ApiErrors;
import com.example.letstracklanka.utils.ApiJson;
import com.example.letstracklanka.utils.VehicleLoader;

import java.util.ArrayList;
import java.util.List;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Compare 2 or 3 of the customer's vehicles side by side (same idea as Fleet's /stats/compare). One call
 * per picked vehicle to the per-vehicle stats endpoint, so the server's ownership checks apply to each.
 *
 * Abuse limits: at most 3 vehicles; picks are debounced by 400 ms (quick taps send one round of calls,
 * not one per tap); an answer for an out-of-date selection is thrown away. The first two vehicles are
 * picked to start with, so the screen shows numbers straight away. No Toast or dialog.
 */
public class StatsCompareActivity extends AppCompatActivity {

    private static final int MAX_VEHICLES = 3;
    private static final String[] PERIODS = {"today", "week", "month"};

    private interface Metric {
        double of(VehicleStatsResponse s);
    }

    private interface Format {
        String of(double v);
    }

    private ApiService api;
    private final List<VehicleResponse> vehicles = new ArrayList<>();
    private final List<String> picked = new ArrayList<>();
    private final List<TextView> chips = new ArrayList<>();
    private int period = 1;
    private int serial = 0;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable loadRunnable = this::loadStats;

    private ViewGroup chipsVehicles;
    private ProgressBar progress;
    private TextView tvMessage;
    private View note;
    private LinearLayout table;
    private InlineBanner banner;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_stats_compare);
        TopBar.bind(this, R.string.cmp_title);
        EdgeToEdge.padBottom(findViewById(R.id.compareContent));
        api = ApiClient.getClient().create(ApiService.class);

        chipsVehicles = findViewById(R.id.chipsVehicles);
        progress = findViewById(R.id.progress);
        tvMessage = findViewById(R.id.tvMessage);
        table = findViewById(R.id.tableCompare);
        note = findViewById(R.id.tvCompareNote);
        banner = InlineBanner.in(this);

        Segments.build(findViewById(R.id.segmentsPeriod), new CharSequence[]{
                getString(R.string.cmp_today), getString(R.string.cmp_this_week), getString(R.string.cmp_this_month)},
                period, i -> {
                    period = i;
                    scheduleLoad();
                });

        showMessage(getString(R.string.freq_loading_vehicles));
        VehicleLoader.load(new VehicleLoader.Callback2() {
            @Override
            public void onLoaded(List<VehicleResponse> loaded) {
                if (isFinishing() || isDestroyed()) return;
                vehicles.clear();
                for (VehicleResponse v : loaded) if (v != null && v.getVehicleId() != null) vehicles.add(v);
                if (vehicles.size() < 2) {
                    showMessage(getString(R.string.cmp_need_two));
                    return;
                }
                for (int i = 0; i < 2; i++) picked.add(vehicles.get(i).getVehicleId());
                buildChips();
                loadStats();
            }

            @Override
            public void onError(String message) {
                if (isFinishing() || isDestroyed()) return;
                tvMessage.setVisibility(View.GONE);
                banner.showError(message, null);
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(loadRunnable);
    }

    // ---------------------------------------------------------------------------- choosing

    private void buildChips() {
        chipsVehicles.removeAllViews();
        chips.clear();
        LayoutInflater inflater = LayoutInflater.from(this);
        for (VehicleResponse v : vehicles) {
            TextView chip = (TextView) inflater.inflate(R.layout.item_st_choice_chip, chipsVehicles, false);
            chip.setText(Plates.plain(v.getVehicleNumber()));
            chip.setTag(v.getVehicleId());
            chip.setOnClickListener(x -> toggle(chip));
            chipsVehicles.addView(chip);
            chips.add(chip);
        }
        refreshChips();
    }

    private void toggle(TextView chip) {
        String id = (String) chip.getTag();
        banner.hide();
        if (picked.contains(id)) {
            picked.remove(id);
        } else {
            if (picked.size() >= MAX_VEHICLES) {
                banner.showInfo(getString(R.string.cmp_max, MAX_VEHICLES), null, null);
                return;
            }
            picked.add(id);
        }
        refreshChips();
        scheduleLoad();
    }

    private void refreshChips() {
        for (TextView chip : chips) {
            boolean on = picked.contains((String) chip.getTag());
            chip.setSelected(on);
            chip.setCompoundDrawablesRelativeWithIntrinsicBounds(on ? tick() : null, null, null, null);
            chip.setContentDescription(chip.getText() + (on ? ", " + getString(R.string.st_a11y_selected) : ""));
        }
    }

    private android.graphics.drawable.Drawable tick() {
        android.graphics.drawable.Drawable d = ContextCompat.getDrawable(this, R.drawable.ic_st_check);
        if (d == null) return null;
        d = d.mutate();
        int px = Math.round(14 * getResources().getDisplayMetrics().density);
        d.setBounds(0, 0, px, px);
        d.setTint(ContextCompat.getColor(this, R.color.st_surface));
        return d;
    }

    private void scheduleLoad() {
        handler.removeCallbacks(loadRunnable);
        handler.postDelayed(loadRunnable, 400);
    }

    // ------------------------------------------------------------------------------ loading

    private void loadStats() {
        final int mySerial = ++serial;
        table.setVisibility(View.GONE);
        note.setVisibility(View.GONE);
        if (picked.size() < 2) {
            progress.setVisibility(View.GONE);
            showMessage(getString(R.string.cmp_pick_prompt));
            return;
        }
        tvMessage.setVisibility(View.GONE);
        progress.setVisibility(View.VISIBLE);

        final List<String> ids = new ArrayList<>(picked);
        final VehicleStatsResponse[] results = new VehicleStatsResponse[ids.size()];
        final int[] pending = {ids.size()};
        final boolean[] failed = {false};

        for (int i = 0; i < ids.size(); i++) {
            final int index = i;
            api.getVehicleStats(ids.get(i), PERIODS[period]).enqueue(new Callback<ResponseBody>() {
                @Override
                public void onResponse(@NonNull Call<ResponseBody> call, @NonNull Response<ResponseBody> response) {
                    if (response.isSuccessful()) {
                        try (ResponseBody body = response.body()) {
                            if (body != null) results[index] = ApiJson.object(body.string(), VehicleStatsResponse.class);
                        } catch (Exception ignored) {
                            results[index] = null;
                        }
                    } else {
                        ApiErrors.close(response);
                    }
                    if (results[index] == null) failed[0] = true;
                    done();
                }

                @Override
                public void onFailure(@NonNull Call<ResponseBody> call, @NonNull Throwable t) {
                    failed[0] = true;
                    done();
                }

                private void done() {
                    if (--pending[0] > 0) return;
                    if (mySerial != serial || isFinishing() || isDestroyed()) return;
                    progress.setVisibility(View.GONE);
                    if (failed[0]) {
                        banner.showError(getString(R.string.cmp_failed), () -> loadStats());
                        return;
                    }
                    render(ids, results);
                }
            });
        }
    }

    // ------------------------------------------------------------------------------- table

    private void render(List<String> ids, VehicleStatsResponse[] stats) {
        table.removeAllViews();
        List<String> plates = new ArrayList<>();
        for (String id : ids) plates.add(plateOf(id));
        CharSequence[] periodNames = {getString(R.string.cmp_today), getString(R.string.cmp_this_week),
                getString(R.string.cmp_this_month)};
        table.addView(row(periodNames[period].toString(), plates, -1, true));

        addMetric(stats, plates, R.string.cmp_distance, VehicleStatsResponse::getTotalDistanceKm,
                v -> Figures.kmWithUnit(this, v));
        addMetric(stats, plates, R.string.cmp_trips, s -> s.getTotalTripCount(), v -> Figures.count(Math.round(v)));
        addMetric(stats, plates, R.string.cmp_stops, s -> s.getTotalStopCount(), v -> Figures.count(Math.round(v)));
        addMetric(stats, plates, R.string.cmp_driving, VehicleStatsResponse::getTotalDrivingMinutes,
                v -> Figures.hoursMinutes(this, v));
        addMetric(stats, plates, R.string.cmp_idle, VehicleStatsResponse::getTotalIdleMinutes,
                v -> Figures.hoursMinutes(this, v));
        addMetric(stats, plates, R.string.cmp_avg_speed, VehicleStatsResponse::getAverageSpeed, Figures::speed);
        addMetric(stats, plates, R.string.cmp_max_speed, VehicleStatsResponse::getMaxSpeed, Figures::speed);
        addMetric(stats, plates, R.string.cmp_overspeed, s -> s.getOverspeedIncidentCount(), v -> Figures.count(Math.round(v)));

        table.setVisibility(View.VISIBLE);
        note.setVisibility(View.VISIBLE);
    }

    private void addMetric(VehicleStatsResponse[] stats, List<String> plates, @StringRes int labelRes, Metric m, Format f) {
        double best = -1;
        int bestIndex = -1;
        boolean allSame = true;
        List<String> values = new ArrayList<>();
        for (int i = 0; i < stats.length; i++) {
            double v = m.of(stats[i]);
            values.add(f.of(v));
            if (v > best) {
                best = v;
                bestIndex = i;
            }
            if (v != m.of(stats[0])) allSame = false;
        }
        String label = getString(labelRes);
        View row = row(label, values, allSame || best <= 0 ? -1 : bestIndex, false);
        StringBuilder spoken = new StringBuilder(label);
        for (int i = 0; i < values.size(); i++) {
            spoken.append(". ").append(getString(R.string.cmp_cell, plates.get(i), values.get(i)));
            if (i == bestIndex && !allSame && best > 0) spoken.append(", ").append(getString(R.string.cmp_highest));
        }
        row.setContentDescription(spoken);
        addDivider();
        table.addView(row);
    }

    private View row(String label, List<String> cells, int highlight, boolean header) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(8), dp(12), dp(8));
        row.setMinimumHeight(dp(44));
        row.setFocusable(!header);
        row.setImportantForAccessibility(header ? View.IMPORTANT_FOR_ACCESSIBILITY_NO : View.IMPORTANT_FOR_ACCESSIBILITY_YES);

        TextView l = cell(label, 1.3f, header, false);
        l.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        l.setTextColor(ContextCompat.getColor(this, header ? R.color.st_text_3 : R.color.st_text_2));
        row.addView(l);
        for (int i = 0; i < cells.size(); i++) row.addView(cell(cells.get(i), 1f, header, i == highlight));
        return row;
    }

    private TextView cell(String text, float weight, boolean header, boolean highlight) {
        TextView t = new TextView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        lp.setMarginStart(dp(4));
        t.setLayoutParams(lp);
        t.setText(text);
        t.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, header ? 12 : 13);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(dp(6), dp(3), dp(6), dp(3));
        t.setFontFeatureSettings("tnum");
        t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        Typeface face = ResourcesCompat.getFont(this, header ? R.font.archivo_extrabold
                : highlight ? R.font.inter_bold : R.font.inter_regular);
        t.setTypeface(face);
        t.setTextColor(ContextCompat.getColor(this, highlight ? R.color.st_navy : R.color.st_text_1));
        if (highlight) t.setBackgroundResource(R.drawable.bg_st_cell_best);
        return t;
    }

    private void addDivider() {
        View line = new View(this);
        line.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        line.setBackgroundColor(ContextCompat.getColor(this, R.color.st_line_soft));
        line.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        table.addView(line);
    }

    private String plateOf(String vehicleId) {
        for (VehicleResponse v : vehicles) if (vehicleId.equals(v.getVehicleId())) return Plates.plain(v.getVehicleNumber());
        return "-";
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void showMessage(String text) {
        tvMessage.setText(text);
        tvMessage.setVisibility(View.VISIBLE);
    }
}
