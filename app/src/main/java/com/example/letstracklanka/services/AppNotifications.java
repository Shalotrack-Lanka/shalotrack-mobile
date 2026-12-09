package com.example.letstracklanka.services;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.example.letstracklanka.R;
import com.example.letstracklanka.ui.main.SplashActivity;
import com.example.letstracklanka.utils.SosAlert;

import java.util.HashMap;
import java.util.Map;

/**
 * The app's notification channels, and the SOS notification the app draws itself while it is open.
 *
 * Channels are created at app start (ShaloTrackApp), not on the first push: a push that arrives while the app is
 * in the background is drawn by Android on the channel the API names, and if that channel does not exist yet it
 * lands on a generic "Miscellaneous" channel with default importance.
 */
public final class AppNotifications {

    private static final String TAG = "AppNotifications";

    /** Everyday alerts. Same id as before, so customers keep their own settings for it. */
    public static final String CHANNEL_ALERTS = "shalotrack_alerts";
    /** SOS only (API SosPushMessage.AndroidChannelId). Separate so muting everyday alerts never mutes SOS. */
    public static final String CHANNEL_SOS = "shalotrack_sos";

    /** Long, insistent pattern: three 0.8 s pulses. */
    private static final long[] SOS_VIBRATION = {0, 800, 300, 800, 300, 800};

    private AppNotifications() {}

    public static void createChannels(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;

        NotificationChannel alerts = new NotificationChannel(
                CHANNEL_ALERTS, context.getString(R.string.st_channel_alerts_name), NotificationManager.IMPORTANCE_HIGH);
        alerts.setDescription(context.getString(R.string.st_channel_alerts_description));
        manager.createNotificationChannel(alerts);

        NotificationChannel sos = new NotificationChannel(
                CHANNEL_SOS, context.getString(R.string.st_channel_sos_name), NotificationManager.IMPORTANCE_HIGH);
        sos.setDescription(context.getString(R.string.st_channel_sos_description));
        sos.enableVibration(true);
        sos.setVibrationPattern(SOS_VIBRATION);
        sos.enableLights(true);
        sos.setLightColor(ContextCompat.getColor(context, R.color.st_danger));
        sos.setLockscreenVisibility(android.app.Notification.VISIBILITY_PUBLIC);
        sos.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build());
        // Creating an existing channel again only updates its name and description; the customer's own sound,
        // vibration and importance choices are kept, as Android intends.
        manager.createNotificationChannel(sos);
    }

    /**
     * Shows an SOS that arrived while the app is open, looking like the one Android draws in the background
     * (board "Device SOS: notification"). Tapping it goes through SplashActivity like that one does, so sign-in
     * is always checked before the vehicle opens.
     */
    public static void showSos(@NonNull Context context, @NonNull SosAlert sos, @Nullable String title, @Nullable String body) {
        createChannels(context);

        Intent intent = new Intent(context, SplashActivity.class);
        for (Map.Entry<String, String> e : sos.toData().entrySet()) intent.putExtra(e.getKey(), e.getValue());
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        int requestCode = ("sos-" + sos.vehicleId).hashCode();
        PendingIntent tap = PendingIntent.getActivity(context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String plate = sos.vehicleNumber != null ? sos.vehicleNumber : "";
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_SOS)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(ContextCompat.getColor(context, R.color.st_danger))
                .setContentTitle(title != null ? title : context.getString(R.string.st_sos_push_title, plate))
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setVibrate(SOS_VIBRATION)
                .setWhen(sos.triggeredAt.toEpochMilli())
                .setShowWhen(true)
                .setAutoCancel(true)
                .setContentIntent(tap);

        try {
            // Same tag as the API's (sos-<vehicleId>): a repeat replaces the last one instead of stacking.
            NotificationManagerCompat.from(context).notify("sos-" + sos.vehicleId, 0, builder.build());
        } catch (SecurityException e) {
            Log.w(TAG, "Notification permission not granted, could not show SOS", e);
        }
    }

    /** The push data Android put on the launch intent as string extras (any other extra is ignored). */
    @NonNull
    public static Map<String, String> sosData(@Nullable Intent intent) {
        Map<String, String> data = new HashMap<>();
        if (intent == null) return data;
        try {
            Bundle extras = intent.getExtras();
            if (extras == null) return data;
            for (String key : new String[]{SosAlert.KEY_TYPE, SosAlert.KEY_SOURCE, SosAlert.KEY_VEHICLE_ID,
                    SosAlert.KEY_VEHICLE_NUMBER, SosAlert.KEY_TRIGGERED_AT, SosAlert.KEY_LATITUDE, SosAlert.KEY_LONGITUDE}) {
                String v = extras.getString(key);   // null when missing or not a string
                if (v != null) data.put(key, v);
            }
        } catch (RuntimeException e) {
            // A malformed bundle from another app (the launcher is exported) must never crash app start.
            return new HashMap<>();
        }
        return data;
    }
}
