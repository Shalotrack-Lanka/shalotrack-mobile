package com.example.letstracklanka.ui.main;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.util.Pair;

import com.example.letstracklanka.R;
import com.example.letstracklanka.data.model.DashboardVehicle;
import com.example.letstracklanka.ui.common.InlineBanner;
import com.example.letstracklanka.ui.common.VehicleField;
import com.example.letstracklanka.ui.history.TripHistoryActivity;
import com.example.letstracklanka.ui.main.reports.AlertReportActivity;
import com.example.letstracklanka.ui.main.reports.KmReportActivity;
import com.example.letstracklanka.ui.main.reports.StopReportActivity;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.MaterialDatePicker;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * The one filter step for the four reports on More (Distance, Trips, Alerts, Stops): which vehicle
 * (owned, shared or demo; the server checks access) and which days. Quick choices are the last 7, 30
 * or 90 days; "Custom" opens a date-range picker that can't go past today. Reports cover at most 90 days,
 * the same ceiling the API enforces, checked here so the customer gets the reason straight away.
 * Days are the phone's local days (Sri Lanka time), from 00:00 on the first to 23:59:59 on the last.
 * Errors stay in the sheet; no Toast or dialog.
 */
public class ReportFilterBottomSheet {

    public enum ReportType {
        KM(R.string.st_report_title_distance),
        TRIP(R.string.st_report_title_trips),
        ALERT(R.string.st_report_title_alerts),
        STOP_ALERT(R.string.st_report_title_stops);

        @StringRes final int title;

        ReportType(@StringRes int title) {
            this.title = title;
        }
    }

    /** Same ceiling as the API's report endpoints. */
    static final int MAX_REPORT_DAYS = 90;
    private static final int[] QUICK_DAYS = {7, 30, 90};
    private static final DateTimeFormatter SHOWN = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault());

    private final AppCompatActivity activity;
    private final ReportType type;
    private final BottomSheetDialog sheet;
    private final VehicleField vehicle;
    private final InlineBanner banner;
    private final TextView tvFrom;
    private final TextView tvTo;
    private final TextView[] chips;
    private LocalDate from;
    private LocalDate to;

    @SuppressLint("InflateParams") // dialog content has no parent to measure against
    private ReportFilterBottomSheet(@NonNull AppCompatActivity activity, @NonNull ReportType type) {
        this.activity = activity;
        this.type = type;
        sheet = new BottomSheetDialog(activity);
        View view = activity.getLayoutInflater().inflate(R.layout.bottom_sheet_report_filter, null);
        sheet.setContentView(view);

        ((TextView) view.findViewById(R.id.tvSelectedReportTitle)).setText(type.title);
        vehicle = new VehicleField(activity, view.findViewById(R.id.stVehicleField), false);
        banner = new InlineBanner(view.findViewById(R.id.inlineBanner));
        tvFrom = view.findViewById(R.id.tvFromDate);
        tvTo = view.findViewById(R.id.tvToDate);
        chips = new TextView[]{
                view.findViewById(R.id.chipRange7), view.findViewById(R.id.chipRange30),
                view.findViewById(R.id.chipRange90), view.findViewById(R.id.chipRangeCustom)};

        for (int i = 0; i < QUICK_DAYS.length; i++) {
            final int days = QUICK_DAYS[i];
            chips[i].setOnClickListener(v -> quick(days));
        }
        chips[3].setOnClickListener(v -> pickRange());
        tvFrom.setOnClickListener(v -> pickRange());
        tvTo.setOnClickListener(v -> pickRange());
        view.findViewById(R.id.btnCloseFilter).setOnClickListener(v -> sheet.dismiss());
        view.findViewById(R.id.btnSubmitReport).setOnClickListener(v -> submit());

        quick(30);
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        sheet.getBehavior().setSkipCollapsed(true);
    }

    public static void show(AppCompatActivity activity, ReportType type) {
        ReportFilterBottomSheet s = new ReportFilterBottomSheet(activity, type);
        s.sheet.show();
        s.vehicle.load(null);
    }

    // ------------------------------------------------------------------------------- range

    private static LocalDate today() {
        return LocalDate.now(ZoneId.systemDefault());
    }

    private void quick(int days) {
        to = today();
        from = to.minusDays(days - 1L);
        showRange(days == 7 ? 0 : days == 30 ? 1 : 2);
    }

    private void showRange(int chip) {
        banner.hide();
        tvFrom.setText(from.format(SHOWN));
        tvTo.setText(to.format(SHOWN));
        tvFrom.setContentDescription(activity.getString(R.string.st_report_from) + ", " + tvFrom.getText());
        tvTo.setContentDescription(activity.getString(R.string.st_report_to) + ", " + tvTo.getText());
        for (int i = 0; i < chips.length; i++) {
            boolean on = i == chip;
            chips[i].setSelected(on);
            chips[i].setContentDescription(chips[i].getText() + (on ? ", " + activity.getString(R.string.st_a11y_selected) : ""));
        }
    }

    /** Date-range picker; selections are UTC midnights, as MaterialDatePicker works. */
    private void pickRange() {
        if (activity.getSupportFragmentManager().isStateSaved()) return;
        CalendarConstraints constraints = new CalendarConstraints.Builder()
                .setEnd(utcMillis(today()))
                .setValidator(DateValidatorPointBackward.before(utcMillis(today()) + 1))
                .build();
        MaterialDatePicker<Pair<Long, Long>> picker = MaterialDatePicker.Builder.dateRangePicker()
                .setTitleText(activity.getString(R.string.st_report_pick_days))
                .setSelection(new Pair<>(utcMillis(from), utcMillis(to)))
                .setCalendarConstraints(constraints)
                .setPositiveButtonText(activity.getString(R.string.st_action_done))
                .build();
        picker.addOnPositiveButtonClickListener(sel -> {
            if (sel == null || sel.first == null || sel.second == null) return;
            from = Instant.ofEpochMilli(sel.first).atZone(ZoneOffset.UTC).toLocalDate();
            to = Instant.ofEpochMilli(sel.second).atZone(ZoneOffset.UTC).toLocalDate();
            showRange(3);
            if (days() > MAX_REPORT_DAYS) {
                banner.showError(activity.getString(R.string.st_report_too_long, MAX_REPORT_DAYS), null);
            }
        });
        picker.show(activity.getSupportFragmentManager(), "report_range");
    }

    private static long utcMillis(LocalDate d) {
        return d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
    }

    private long days() {
        return ChronoUnit.DAYS.between(from, to) + 1;
    }

    // ------------------------------------------------------------------------------ submit

    private void submit() {
        banner.hide();
        DashboardVehicle chosen = vehicle.get();
        if (chosen == null) {
            banner.showError(activity.getString(vehicle.hasNoVehicles()
                    ? R.string.st_report_no_vehicles : R.string.st_field_vehicle_pick), null);
            return;
        }
        if (to.isBefore(from)) {
            banner.showError(activity.getString(R.string.st_report_order), null);
            return;
        }
        if (days() > MAX_REPORT_DAYS) {
            banner.showError(activity.getString(R.string.st_report_too_long, MAX_REPORT_DAYS), null);
            return;
        }
        ZoneId zone = ZoneId.systemDefault();
        long fromMillis = from.atStartOfDay(zone).toInstant().toEpochMilli();
        long toMillis = to.atTime(23, 59, 59).atZone(zone).toInstant().toEpochMilli();
        sheet.dismiss();
        launch(chosen, fromMillis, toMillis);
    }

    private void launch(DashboardVehicle v, long fromMillis, long toMillis) {
        Intent intent;
        switch (type) {
            case TRIP:
                intent = new Intent(activity, TripHistoryActivity.class);
                intent.putExtra(TripHistoryActivity.EXTRA_VEHICLE_ID, v.getVehicleId());
                intent.putExtra(TripHistoryActivity.EXTRA_VEHICLE_NAME, v.getVehicleNumber());
                intent.putExtra(TripHistoryActivity.EXTRA_REPORT_FROM_MILLIS, fromMillis);
                intent.putExtra(TripHistoryActivity.EXTRA_REPORT_TO_MILLIS, toMillis);
                break;
            case ALERT:
                intent = new Intent(activity, AlertReportActivity.class);
                break;
            case STOP_ALERT:
                intent = new Intent(activity, StopReportActivity.class);
                break;
            case KM:
            default:
                intent = new Intent(activity, KmReportActivity.class);
                break;
        }
        if (type != ReportType.TRIP) {
            // The three report screens share one set of extras (ReportRange).
            intent.putExtra(KmReportActivity.EXTRA_VEHICLE_ID, v.getVehicleId());
            intent.putExtra(KmReportActivity.EXTRA_VEHICLE_NAME, v.getVehicleNumber());
            intent.putExtra(KmReportActivity.EXTRA_FROM_MILLIS, fromMillis);
            intent.putExtra(KmReportActivity.EXTRA_TO_MILLIS, toMillis);
        }
        activity.startActivity(intent);
    }
}
