package com.example.letstracklanka.ui.main.reports;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.letstracklanka.R;
import com.example.letstracklanka.data.model.DailyStatResponse;
import com.example.letstracklanka.ui.common.Figures;

import java.util.ArrayList;
import java.util.List;

/** Distance report rows: one per day, newest first. */
public class KmReportDailyAdapter extends RecyclerView.Adapter<KmReportDailyAdapter.DayViewHolder> {

    private List<DailyStatResponse> days = new ArrayList<>();

    public void updateDays(List<DailyStatResponse> newDays) {
        days = newDays != null ? newDays : new ArrayList<>();
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public DayViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new DayViewHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_km_report_day, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull DayViewHolder h, int position) {
        DailyStatResponse day = days.get(position);
        Context c = h.itemView.getContext();
        int trips = day.getTripCount();
        String date = Figures.day(day.getDate());
        String distance = Figures.kmWithUnit(c, day.getDistanceKm());
        String detail = trips == 0
                ? c.getString(R.string.st_km_day_no_trips)
                : c.getString(R.string.st_km_day_detail,
                        c.getResources().getQuantityString(R.plurals.st_km_day_trips, trips, trips),
                        Figures.hoursMinutes(c, day.getIgnitionOnMinutes()));
        h.tvDate.setText(date);
        h.tvDetail.setText(detail);
        h.tvDistance.setText(distance);
        h.itemView.setContentDescription(date + ", " + distance + ", " + detail);
    }

    @Override
    public int getItemCount() {
        return days.size();
    }

    static class DayViewHolder extends RecyclerView.ViewHolder {
        final TextView tvDate, tvDetail, tvDistance;

        DayViewHolder(@NonNull View itemView) {
            super(itemView);
            tvDate = itemView.findViewById(R.id.tvKmDayDate);
            tvDetail = itemView.findViewById(R.id.tvKmDayDetail);
            tvDistance = itemView.findViewById(R.id.tvKmDayDistance);
        }
    }
}
