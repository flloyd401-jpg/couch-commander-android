package com.tookus.irremote;

import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

// NOTE: manifest components MUST be public top-level classes in their
// own files (reflective instantiation; see WidgetConfigActivity).
/** Success callback for requestPinAppWidget (Settings -> Add widget).
 *  The system fills EXTRA_APPWIDGET_ID into the (mutable) callback
 *  PendingIntent; we then open the device picker directly, since
 *  configuration_optional widgets may not get a launcher-launched
 *  configure screen. WidgetConfigActivity is singleTop, so if the
 *  launcher also opens setup, the two launches collapse into one. */
public class WidgetPinReceiver extends BroadcastReceiver {
    public static final String ACTION_PINNED =
            "com.tookus.irremote.WIDGET_PINNED";

    @Override public void onReceive(Context c, Intent intent) {
        int widgetId = intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID);
        String kind = WidgetProtocol.validKind(
                intent.getStringExtra("widget_kind"));
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            CcWidgets.refreshAll(c);
            return;
        }
        CcWidgets.updateOne(c, widgetId, kind);
        Intent cfg = new Intent(c, WidgetConfigActivity.class);
        cfg.setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE);
        cfg.setData(android.net.Uri.parse(
                WidgetProtocol.configDataUri(widgetId, kind)));
        cfg.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
        cfg.putExtra("widget_kind", kind);
        cfg.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        try {
            c.startActivity(cfg);
        } catch (Exception ignored) {
            // Background activity launch may be blocked on Android 10+; widget stays tappable to configure.
        }
    }
}
