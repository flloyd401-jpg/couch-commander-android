package com.tookus.irremote;

import android.app.Application;
import android.content.Context;

/**
 * Process entry point. Crash capture is installed here, before any
 * activity, service, widget or receiver runs: a cold-start crash in
 * ThemeKeepAliveService (redelivered by the system into a fresh
 * process) or a widget provider previously happened before
 * MainActivity.onCreate could install the handler, so the process
 * died with no trace saved and the next tap simply opened -- exactly
 * Justin's v7.39 report ("fully closed, open it, it crashes, click
 * again and it opens").
 */
public class CcApplication extends Application {
    private static boolean crashCaptureInstalled;

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        installCrashCapture(base);
    }

    @Override public void onCreate() {
        super.onCreate();
        installCrashCapture(this);
    }

    static synchronized void installCrashCapture(final Context ctx) {
        if (crashCaptureInstalled) return;
        crashCaptureInstalled = true;
        final Context app = ctx.getApplicationContext() != null
                ? ctx.getApplicationContext() : ctx;
        final Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                String trace = android.util.Log.getStackTraceString(error);
                if (trace.length() > 4000) trace = trace.substring(0, 4000);
                String version = "7.40";
                try {
                    String v = app.getPackageManager()
                            .getPackageInfo(app.getPackageName(), 0).versionName;
                    if (v != null && !v.isEmpty()) version = v;
                } catch (Exception ignored) {}
                // commit(), not apply(): the process is about to die.
                app.getSharedPreferences("remotes", MODE_PRIVATE).edit()
                    .putString("pending_crash_report", trace)
                    .putString("pending_crash_version", version)
                    .putLong("pending_crash_at", System.currentTimeMillis())
                    .commit();
            } catch (Exception ignored) {}
            if (previous != null) previous.uncaughtException(thread, error);
            else {
                android.os.Process.killProcess(android.os.Process.myPid());
                System.exit(10);
            }
        });
    }
}
