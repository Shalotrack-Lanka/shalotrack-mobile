package com.example.letstracklanka.ui.common;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.letstracklanka.R;

import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Numbers as people read them: "1,284" km, "48.2" km, "41 h 20 m", "Wed 26 Nov". */
public final class Figures {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault());

    private Figures() {}

    /** Distance without the unit: whole kilometres from 100 up, one decimal below. */
    public static String km(double km) {
        if (Double.isNaN(km) || km < 0) km = 0;
        NumberFormat f = NumberFormat.getNumberInstance(Locale.getDefault());
        f.setMaximumFractionDigits(km >= 100 ? 0 : 1);
        f.setMinimumFractionDigits(km >= 100 || km == Math.floor(km) ? 0 : 1);
        return f.format(km);
    }

    /** "48.2 km". */
    public static String kmWithUnit(@NonNull Context c, double km) {
        return c.getString(R.string.st_fig_km, km(km));
    }

    /** Whole number with grouping ("1,284"). */
    public static String count(long n) {
        return NumberFormat.getIntegerInstance(Locale.getDefault()).format(Math.max(0, n));
    }

    /** Speed without the unit, whole km/h. */
    public static String speed(double kmh) {
        return count(Math.round(Double.isNaN(kmh) ? 0 : kmh));
    }

    /** "41 h 20 m", "3 h", "26 min", "0 min". */
    public static String hoursMinutes(@NonNull Context c, double minutes) {
        long m = Math.max(0, Math.round(Double.isNaN(minutes) ? 0 : minutes));
        if (m < 60) return c.getString(R.string.st_fig_minutes, m);
        long h = m / 60;
        long rest = m % 60;
        return rest == 0 ? c.getString(R.string.st_fig_hours, h) : c.getString(R.string.st_fig_hours_minutes, h, rest);
    }

    /** "Wed 26 Nov" for an API date ("2026-11-26"), or the text as given when it can't be read. */
    public static String day(@Nullable String isoDate) {
        if (isoDate == null) return "";
        try {
            String d = isoDate.length() >= 10 ? isoDate.substring(0, 10) : isoDate;
            return LocalDate.parse(d).format(DAY);
        } catch (Exception e) {
            return isoDate;
        }
    }
}
