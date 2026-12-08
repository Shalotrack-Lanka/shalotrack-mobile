package com.example.letstracklanka.ui.common;

import android.app.Activity;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.example.letstracklanka.R;

/**
 * Binds include_st_top_bar (title) or include_st_top_bar_vehicle (title over a plate and a line): back closes
 * the screen, and the bar sits below the status bar.
 */
public final class TopBar {

    private TopBar() {}

    public static void bind(@NonNull Activity activity, @StringRes int title) {
        View bar = activity.findViewById(R.id.stTopBar);
        if (bar == null) return;
        ((TextView) bar.findViewById(R.id.tvTopBarTitle)).setText(title);
        bar.findViewById(R.id.btnTopBarBack).setOnClickListener(v -> activity.finish());
        EdgeToEdge.padTop(bar);
    }

    /** include_st_top_bar_vehicle: title, then the vehicle's plate and a line such as the date range. */
    public static void bind(@NonNull Activity activity, @NonNull CharSequence title, @Nullable String plate,
                            @Nullable CharSequence line) {
        View bar = activity.findViewById(R.id.stTopBar);
        if (bar == null) return;
        ((TextView) bar.findViewById(R.id.tvTopBarTitle)).setText(title);
        TextView plateView = bar.findViewById(R.id.tvTopBarPlate);
        TextView lineView = bar.findViewById(R.id.tvTopBarLine);
        if (plateView != null) {
            boolean hasPlate = plate != null && !plate.trim().isEmpty();
            plateView.setVisibility(hasPlate ? View.VISIBLE : View.GONE);
            if (hasPlate) plateView.setText(Plates.format(activity, plate));
        }
        if (lineView != null) lineView.setText(line == null ? "" : line);
        View heading = bar.findViewById(R.id.topBarHeading);
        if (heading != null) {
            heading.setContentDescription(title + (plate != null ? ", " + Plates.plain(plate) : "")
                    + (line != null && line.length() > 0 ? ", " + line : ""));
        }
        bar.findViewById(R.id.btnTopBarBack).setOnClickListener(v -> activity.finish());
        EdgeToEdge.padTop(bar);
    }
}
