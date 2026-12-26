package com.tookus.irremote;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/**
 * Result of a PackageInstaller-session update install (v7.47).
 * The old ACTION_VIEW handoff let the OEM installer read our
 * content:// URI, and when that failed Android only said
 * "App not installed". A session streams the bytes ourselves and
 * reports the real status here: pending-user-action (show the
 * system confirmation), success, or the exact failure reason,
 * which is persisted for MainActivity to show + diagnostics.
 */
public class InstallResultReceiver extends BroadcastReceiver {
    static final String ACTION = "com.tookus.irremote.INSTALL_RESULT";

    @Override public void onReceive(Context ctx, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS,
                PackageInstaller.STATUS_FAILURE);
        String message = intent.getStringExtra(
                PackageInstaller.EXTRA_STATUS_MESSAGE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = android.os.Build.VERSION.SDK_INT >= 33
                    ? intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class)
                    : intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try { ctx.startActivity(confirm); return; }
                catch (Exception ignored) {}
            }
            record(ctx, "confirmation screen could not be opened", true);
            return;
        }
        if (status == PackageInstaller.STATUS_SUCCESS) {
            record(ctx, "success", false);
            Toast.makeText(ctx, "Couch Commander updated",
                    Toast.LENGTH_LONG).show();
            return;
        }
        String why = describe(status)
                + (message == null || message.isEmpty()
                        ? "" : " (" + message + ")");
        record(ctx, why, true);
        Toast.makeText(ctx, "Update didn't install: " + why,
                Toast.LENGTH_LONG).show();
    }

    private void record(Context ctx, String result, boolean failure) {
        try {
            android.content.SharedPreferences.Editor e = ctx
                    .getSharedPreferences("remotes", Context.MODE_PRIVATE).edit()
                    .putString("install_last_result",
                            result + " at " + new java.util.Date());
            if (failure) e.putString("install_failure_pending",
                    "Android refused the update: " + result
                    + ".\n\nIf it mentions a signature/certificate "
                    + "mismatch, the installed copy was signed with a "
                    + "different key: export a backup in Settings, "
                    + "uninstall Couch Commander, install the new "
                    + "version, then restore the backup.");
            e.apply();
        } catch (Exception ignored) {}
    }

    static String describe(int status) {
        switch (status) {
            case PackageInstaller.STATUS_FAILURE_ABORTED:
                return "install was cancelled";
            case PackageInstaller.STATUS_FAILURE_BLOCKED:
                return "install blocked by the phone";
            case PackageInstaller.STATUS_FAILURE_CONFLICT:
                return "conflicts with the installed copy "
                        + "(signature or version)";
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE:
                return "not compatible with this phone";
            case PackageInstaller.STATUS_FAILURE_INVALID:
                return "downloaded APK was invalid";
            case PackageInstaller.STATUS_FAILURE_STORAGE:
                return "not enough storage";
            default:
                return "install failed (status " + status + ")";
        }
    }
}
