package com.example.letstracklanka.ui.common;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.example.letstracklanka.utils.FrequentPlaces;

import java.util.Locale;

/** Hands a place to the phone's maps app as a plain geo: link. Coordinates are range-checked first. */
public final class MapLinks {

    private MapLinks() {}

    /** False when the coordinates are not real or no maps app is installed. */
    public static boolean open(@NonNull Activity activity, double lat, double lng, @NonNull String label) {
        if (!FrequentPlaces.validCoordinate(lat, lng)) return false;
        Uri uri = Uri.parse(String.format(Locale.US, "geo:%f,%f?q=%f,%f(%s)", lat, lng, lat, lng, Uri.encode(label)));
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, uri));
            return true;
        } catch (ActivityNotFoundException e) {
            return false;
        }
    }
}
