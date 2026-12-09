package com.example.letstracklanka;

import android.app.Application;
import android.content.pm.ApplicationInfo;

import com.example.letstracklanka.data.remote.ApiClient;
import com.example.letstracklanka.services.AppNotifications;
import com.example.letstracklanka.ui.account.PendingDeletionRouter;
import com.example.letstracklanka.ui.renewals.RenewalPrompt;
import com.google.firebase.FirebaseApp;

public class ShaloTrackApp extends Application {

    public static final boolean TEST_MODE = false;

    @Override
    public void onCreate() {
        super.onCreate();

        // Must run before the first ApiClient.getClient() call anywhere in the app.
        ApiClient.setDebuggable((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0);
        RenewalPrompt.install(this);
        PendingDeletionRouter.install(this);

        FirebaseApp.initializeApp(this);

        // Before any push arrives: a push drawn by Android in the background uses the channel the API names
        // (alerts or SOS), and a channel that does not exist yet falls back to a quiet generic one.
        try {
            AppNotifications.createChannels(this);
        } catch (RuntimeException ignored) {
            // A notification channel must never crash app start
        }

        // Debug builds -> Debug provider; release builds -> Play Integrity
        // (two different AppCheckInstaller classes in src/debug and src/release).
        try {
            AppCheckInstaller.install();
        } catch (Exception ignored) {
            // App Check must never crash app start
        }
    }
}