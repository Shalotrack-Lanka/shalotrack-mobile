package com.example.letstracklanka.ui.main.reports;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.letstracklanka.R;
import com.example.letstracklanka.data.model.StopSummary;
import com.example.letstracklanka.ui.common.Figures;
import com.example.letstracklanka.ui.common.Pill;
import com.example.letstracklanka.ui.common.TimeText;
import com.example.letstracklanka.ui.main.AddressResolver;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Stop report list: day headings (item_alert_day_header, as in the Alerts tab) and one card per stop,
 * newest first. Addresses are looked up on the phone from the stop's coordinates and cached.
 */
public class StopReportAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface OnStopClick {
        void onStop(StopSummary stop, String address);
    }

    private static final int TYPE_DAY = 0;
    private static final int TYPE_STOP = 1;

    private final OnStopClick listener;
    private final List<Object> rows = new ArrayList<>();

    public StopReportAdapter(OnStopClick listener) {
        this.listener = listener;
    }

    public void updateStops(Context c, List<StopSummary> stops) {
        List<StopSummary> sorted = new ArrayList<>();
        for (StopSummary s : stops) if (s != null && TimeText.parse(s.getStartTime()) != null) sorted.add(s);
        Collections.sort(sorted, (a, b) -> {
            Instant ia = TimeText.parse(a.getStartTime());
            Instant ib = TimeText.parse(b.getStartTime());
            return ib.compareTo(ia);
        });
        rows.clear();
        LocalDate current = null;
        for (StopSummary s : sorted) {
            LocalDate day = TimeText.localDay(s.getStartTime());
            if (day != null && !day.equals(current)) {
                current = day;
                rows.add(TimeText.dayHeader(c, day));
            }
            rows.add(s);
        }
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        return rows.get(position) instanceof String ? TYPE_DAY : TYPE_STOP;
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_DAY) {
            return new DayHolder(inflater.inflate(R.layout.item_alert_day_header, parent, false));
        }
        return new StopHolder(inflater.inflate(R.layout.item_stop_report, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Object row = rows.get(position);
        if (holder instanceof DayHolder) {
            ((DayHolder) holder).title.setText((String) row);
            ((DayHolder) holder).count.setText("");
            return;
        }
        StopHolder h = (StopHolder) holder;
        StopSummary stop = (StopSummary) row;
        Context c = h.itemView.getContext();

        String start = TimeText.clock(stop.getStartTime());
        String span;
        if (stop.isInProgress()) {
            span = c.getString(R.string.st_stop_span_now, start);
            Pill.apply(h.duration, c.getString(R.string.st_stop_now), Pill.Tone.GREEN);
        } else {
            LocalDate startDay = TimeText.localDay(stop.getStartTime());
            LocalDate endDay = TimeText.localDay(stop.getEndTime());
            String startText = startDay != null && endDay != null && !startDay.equals(endDay)
                    ? TimeText.dayAndTime(c, TimeText.parse(stop.getStartTime())) : start;
            span = c.getString(R.string.st_stop_span, startText, TimeText.clock(stop.getEndTime()));
            Pill.apply(h.duration, Figures.hoursMinutes(c, stop.getDurationMinutes()), Pill.Tone.GREY);
        }
        h.span.setText(span);

        String key = stop.getStartTime();
        h.itemView.setTag(key);
        String coords = String.format(java.util.Locale.US, "%.5f, %.5f", stop.getLatitude(), stop.getLongitude());
        h.address.setText(coords);
        final String[] address = {coords};
        AddressResolver.resolveCached(c, stop.getLatitude(), stop.getLongitude(), resolved -> {
            if (key != null && key.equals(h.itemView.getTag())) {
                address[0] = resolved;
                h.address.setText(resolved);
                h.itemView.setContentDescription(resolved + ", " + span + ", " + h.duration.getText());
            }
        });
        h.itemView.setContentDescription(coords + ", " + span + ", " + h.duration.getText());
        h.itemView.setOnClickListener(v -> listener.onStop(stop, address[0]));
    }

    static final class DayHolder extends RecyclerView.ViewHolder {
        final TextView title, count;

        DayHolder(@NonNull View v) {
            super(v);
            title = v.findViewById(R.id.tvAlertDayTitle);
            count = v.findViewById(R.id.tvAlertDayCount);
        }
    }

    static final class StopHolder extends RecyclerView.ViewHolder {
        final TextView address, span, duration;

        StopHolder(@NonNull View v) {
            super(v);
            address = v.findViewById(R.id.tvStopAddress);
            span = v.findViewById(R.id.tvStopTimeRange);
            duration = v.findViewById(R.id.tvStopDuration);
        }
    }
}
