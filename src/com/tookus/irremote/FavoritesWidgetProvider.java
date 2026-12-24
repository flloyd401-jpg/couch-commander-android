package com.tookus.irremote;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

// NOTE: manifest components MUST be public top-level classes in their
// own files. Android instantiates activities/receivers reflectively;
// a package-private class throws IllegalAccessException on launch,
// which silently dumped the user into MainActivity (v5.7/v5.8 bug).
/** Favorites widget: grid of one-tap power tiles. */
public class FavoritesWidgetProvider extends AppWidgetProvider {
    @Override public void onUpdate(Context c, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) CcWidgets.updateOne(c, id, WidgetProtocol.KIND_FAVORITES);
    }
    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager mgr,
            int id, Bundle opts) {
        CcWidgets.updateOne(c, id, WidgetProtocol.KIND_FAVORITES);
    }
    @Override public void onDeleted(Context c, int[] ids) {
        for (int id : ids) CcWidgets.deleteConfig(c, id);
    }
    @Override public void onReceive(Context c, Intent intent) {
        if (CcWidgets.ACTION_TAP.equals(intent.getAction()))
            CcWidgets.handleTap(c, intent, this, WidgetProtocol.KIND_FAVORITES);
        else super.onReceive(c, intent);
    }
}

