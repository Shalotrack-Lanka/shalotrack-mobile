package com.example.letstracklanka.ui.common;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import com.example.letstracklanka.R;

/**
 * A segmented control (one choice out of a few, such as Today / Week / Month): a grey track with the
 * chosen segment in white. Built into an empty LinearLayout so screens only declare the container.
 */
public final class Segments {

    public interface Listener {
        void onChosen(int index);
    }

    private final TextView[] items;
    private int chosen = -1;

    private Segments(TextView[] items) {
        this.items = items;
    }

    public static Segments build(@NonNull LinearLayout track, @NonNull CharSequence[] labels, int initial,
                                 @NonNull Listener listener) {
        Context c = track.getContext();
        float d = c.getResources().getDisplayMetrics().density;
        track.removeAllViews();
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setBackgroundResource(R.drawable.bg_st_segment);
        int pad = Math.round(3 * d);
        track.setPadding(pad, pad, pad, pad);
        TextView[] items = new TextView[labels.length];
        Segments s = new Segments(items);
        for (int i = 0; i < labels.length; i++) {
            TextView t = new TextView(c);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Math.round(40 * d), 1f);
            if (i > 0) lp.setMarginStart(pad);
            t.setLayoutParams(lp);
            t.setGravity(Gravity.CENTER);
            t.setText(labels[i]);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            t.setTypeface(ResourcesCompat.getFont(c, R.font.inter_bold));
            t.setTextColor(ContextCompat.getColorStateList(c, R.color.st_segment_text));
            t.setBackgroundResource(R.drawable.bg_st_segment_item);
            t.setMaxLines(1);
            t.setFocusable(true);
            t.setClickable(true);
            final int index = i;
            t.setOnClickListener(v -> {
                if (index == s.chosen) return;
                s.select(index);
                listener.onChosen(index);
            });
            track.addView(t);
            items[i] = t;
        }
        s.select(initial);
        return s;
    }

    public void select(int index) {
        chosen = index;
        Context c = items[0].getContext();
        for (int i = 0; i < items.length; i++) {
            boolean on = i == index;
            items[i].setSelected(on);
            items[i].setContentDescription(items[i].getText() + (on ? ", " + c.getString(R.string.st_a11y_selected) : ""));
        }
    }

    public void setEnabled(boolean enabled) {
        for (TextView t : items) t.setEnabled(enabled);
    }

    public int chosen() {
        return chosen;
    }
}
