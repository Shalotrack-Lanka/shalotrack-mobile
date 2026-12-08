package com.example.letstracklanka.ui.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import com.example.letstracklanka.R;

/**
 * Plain bar chart for a value per day: navy bars, the highlighted bar (the latest day, or the one tapped)
 * in signal orange with its value above it, day labels underneath. Wide enough for every bar at a
 * minimum width, so a month sits in a HorizontalScrollView. No chart library.
 */
public class BarChartView extends View {

    public interface Formatter {
        String format(double value);
    }

    private static final float MIN_BAR_DP = 14f;
    private static final float GAP_DP = 6f;
    private static final float LABEL_DP = 18f;
    private static final float VALUE_DP = 16f;

    private double[] values = new double[0];
    private String[] labels = new String[0];
    private int highlight = -1;
    private Formatter formatter = v -> String.valueOf(Math.round(v));

    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint value = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float d;

    public BarChartView(Context context) {
        this(context, null);
    }

    public BarChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        d = getResources().getDisplayMetrics().density;
        bar.setColor(ContextCompat.getColor(context, R.color.st_navy));
        hot.setColor(ContextCompat.getColor(context, R.color.st_signal));
        grid.setColor(ContextCompat.getColor(context, R.color.st_line_soft));
        grid.setStrokeWidth(Math.max(1f, d));
        label.setColor(ContextCompat.getColor(context, R.color.st_text_3));
        label.setTextSize(10 * getResources().getDisplayMetrics().scaledDensity);
        label.setTextAlign(Paint.Align.CENTER);
        value.setColor(ContextCompat.getColor(context, R.color.st_navy));
        value.setTextSize(11 * getResources().getDisplayMetrics().scaledDensity);
        value.setTextAlign(Paint.Align.CENTER);
        value.setTypeface(ResourcesCompat.getFont(context, R.font.inter_bold));
        setOnTouchListener((v, e) -> {
            if (e.getAction() == android.view.MotionEvent.ACTION_UP && values.length > 0) {
                int i = (int) (e.getX() / slot());
                if (i >= 0 && i < values.length) {
                    highlight = i;
                    describe();
                    invalidate();
                    v.performClick();
                }
            }
            return true;
        });
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    public void setData(@NonNull double[] values, @NonNull String[] labels, int highlight, @NonNull Formatter formatter) {
        this.values = values;
        this.labels = labels;
        this.highlight = highlight;
        this.formatter = formatter;
        describe();
        requestLayout();
        invalidate();
    }

    private void describe() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            if (i > 0) sb.append(", ");
            sb.append(i < labels.length ? labels[i] : "").append(' ').append(formatter.format(values[i]));
        }
        setContentDescription(sb);
    }

    private float slot() {
        float available = getWidth() > 0 ? getWidth() : 0;
        float min = (MIN_BAR_DP + GAP_DP) * d;
        return values.length == 0 ? min : Math.max(min, available / values.length);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int wanted = Math.round(values.length * (MIN_BAR_DP + GAP_DP) * d);
        int width = Math.max(wanted, MeasureSpec.getSize(widthMeasureSpec));
        if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY) width = MeasureSpec.getSize(widthMeasureSpec);
        int height = MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED
                ? Math.round(160 * d) : MeasureSpec.getSize(heightMeasureSpec);
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (values.length == 0) return;
        float top = VALUE_DP * d;
        float bottom = getHeight() - LABEL_DP * d;
        float h = Math.max(1, bottom - top);
        double max = 0;
        for (double v : values) max = Math.max(max, v);
        if (max <= 0) max = 1;
        for (int g = 0; g <= 2; g++) {
            float y = bottom - h * g / 2f;
            canvas.drawLine(0, y, getWidth(), y, grid);
        }
        float slot = slot();
        float barW = Math.min(slot - GAP_DP * d, 28 * d);
        for (int i = 0; i < values.length; i++) {
            float cx = slot * i + slot / 2f;
            float bh = (float) Math.max(values[i] > 0 ? 3 * d : 0, h * values[i] / max);
            rect.set(cx - barW / 2f, bottom - bh, cx + barW / 2f, bottom);
            canvas.drawRoundRect(rect, 4 * d, 4 * d, i == highlight ? hot : bar);
            if (i < labels.length && (values.length <= 10 || i % 2 == 0 || i == highlight)) {
                canvas.drawText(labels[i], cx, getHeight() - 4 * d, label);
            }
            if (i == highlight) {
                canvas.drawText(formatter.format(values[i]), cx, Math.max(value.getTextSize(), bottom - bh - 4 * d), value);
            }
        }
    }
}
