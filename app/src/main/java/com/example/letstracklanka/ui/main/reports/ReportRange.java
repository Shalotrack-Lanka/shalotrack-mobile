package com.example.letstracklanka.ui.main.reports;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.letstracklanka.R;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * What a report screen was opened for: one vehicle and a window of local days, as passed by
 * ReportFilterBottomSheet. Shared by the Distance, Alert and Stop reports so they read the same extras,
 * send the same UTC timestamps and show the range the same way.
 */
final class ReportRange {

    static final String EXTRA_VEHICLE_ID = "extra_vehicle_id";
    static final String EXTRA_VEHICLE_NAME = "extra_vehicle_name";
    static final String EXTRA_FROM_MILLIS = "extra_from_millis";
    static final String EXTRA_TO_MILLIS = "extra_to_millis";

    private static final DateTimeFormatter DAY_MONTH = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault());
    private static final DateTimeFormatter FULL = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault());

    @Nullable final String vehicleId;
    @Nullable final String plate;
    final long fromMillis;
    final long toMillis;

    private ReportRange(@Nullable String vehicleId, @Nullable String plate, long fromMillis, long toMillis) {
        this.vehicleId = vehicleId;
        this.plate = plate;
        this.fromMillis = fromMillis;
        this.toMillis = toMillis;
    }

    static ReportRange from(@NonNull Intent intent) {
        return new ReportRange(intent.getStringExtra(EXTRA_VEHICLE_ID), intent.getStringExtra(EXTRA_VEHICLE_NAME),
                intent.getLongExtra(EXTRA_FROM_MILLIS, -1), intent.getLongExtra(EXTRA_TO_MILLIS, -1));
    }

    boolean valid() {
        return vehicleId != null && !vehicleId.trim().isEmpty() && fromMillis > 0 && toMillis > fromMillis;
    }

    /** The API takes UTC instants. */
    String fromIso() {
        return Instant.ofEpochMilli(fromMillis).toString();
    }

    String toIso() {
        return Instant.ofEpochMilli(toMillis).toString();
    }

    /** "27 Oct to 26 Nov 2026", or "26 Nov 2026" for one day. */
    String label(@NonNull Context c) {
        if (fromMillis <= 0 || toMillis <= 0) return "";
        ZoneId zone = ZoneId.systemDefault();
        ZonedDateTime a = Instant.ofEpochMilli(fromMillis).atZone(zone);
        ZonedDateTime b = Instant.ofEpochMilli(toMillis).atZone(zone);
        if (a.toLocalDate().equals(b.toLocalDate())) return b.format(FULL);
        String start = a.getYear() == b.getYear() ? a.format(DAY_MONTH) : a.format(FULL);
        return c.getString(R.string.st_report_range, start, b.format(FULL));
    }
}
