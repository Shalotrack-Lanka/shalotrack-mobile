package com.example.letstracklanka.ui.common;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.letstracklanka.R;

/**
 * A figure tile (item_st_stat): icon, label, value with a smaller unit ("1,284 km"). Tiles sit in rows of
 * two or three. A selected tile (Statistics' chosen metric) turns navy with white text.
 */
public final class StatTile {

    private final View root;
    private final ImageView icon;
    private final TextView label;
    private final TextView value;
    private CharSequence number = "";
    private CharSequence unit = "";

    private StatTile(View root) {
        this.root = root;
        this.icon = root.findViewById(R.id.imgStatIcon);
        this.label = root.findViewById(R.id.tvStatLabel);
        this.value = root.findViewById(R.id.tvStatValue);
    }

    /** Adds a row of tiles to parent; returns them in order. gapDp between tiles. */
    public static StatTile[] row(@NonNull ViewGroup parent, int count, int gapDp, int topMarginDp) {
        Context c = parent.getContext();
        float d = c.getResources().getDisplayMetrics().density;
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = Math.round(topMarginDp * d);
        row.setLayoutParams(rowLp);
        StatTile[] tiles = new StatTile[count];
        LayoutInflater inflater = LayoutInflater.from(c);
        for (int i = 0; i < count; i++) {
            View v = inflater.inflate(R.layout.item_st_stat, row, false);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
            if (i > 0) lp.setMarginStart(Math.round(gapDp * d));
            row.addView(v, lp);
            tiles[i] = new StatTile(v);
        }
        parent.addView(row);
        return tiles;
    }

    public StatTile label(@NonNull CharSequence text, @DrawableRes int iconRes) {
        label.setText(text);
        if (iconRes != 0) {
            icon.setImageResource(iconRes);
            icon.setVisibility(View.VISIBLE);
        } else {
            icon.setVisibility(View.GONE);
        }
        describe();
        return this;
    }

    /** number shown large; unit (may be empty) smaller and lighter after it. */
    public StatTile value(@NonNull CharSequence number, @Nullable CharSequence unit) {
        this.number = number;
        this.unit = unit == null ? "" : unit;
        render();
        return this;
    }

    public StatTile big(boolean big) {
        value.setTextSize(big ? 26 : 22);
        return this;
    }

    public void setSelected(boolean selected) {
        root.setSelected(selected);
        Context c = root.getContext();
        int text = ContextCompat.getColor(c, selected ? R.color.st_surface : R.color.st_text_1);
        int soft = ContextCompat.getColor(c, selected ? R.color.st_navy_100 : R.color.st_text_3);
        value.setTextColor(text);
        label.setTextColor(soft);
        icon.setImageTintList(ColorStateList.valueOf(soft));
        render();
    }

    public void setOnClickListener(@Nullable View.OnClickListener l) {
        root.setOnClickListener(l);
        root.setClickable(l != null);
    }

    public View view() {
        return root;
    }

    private void render() {
        if (unit.length() == 0) {
            value.setText(number);
        } else {
            SpannableString s = new SpannableString(number + " " + unit);
            int start = number.length() + 1;
            s.setSpan(new RelativeSizeSpan(0.55f), start, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new ForegroundColorSpan(label.getCurrentTextColor()), start, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            value.setText(s);
        }
        describe();
    }

    private void describe() {
        root.setContentDescription(label.getText() + ", " + number + (unit.length() > 0 ? " " + unit : ""));
    }
}
