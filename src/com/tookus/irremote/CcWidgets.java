package com.tookus.irremote;

import android.app.Activity;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RemoteViews;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;

/** Home-screen widgets: Device / Room / Favorites.
 *
 *  Battery contract (explicit user requirement): updatePeriodMillis=0,
 *  no alarms, no WorkManager, no polling, no wakelocks, no foreground
 *  service, and NO network in the render path — widgets render from
 *  cached local state (SharedPreferences) only. Refreshes happen only
 *  on explicit events: config saved/reconfigured, device renamed /
 *  deleted / reordered, room or theme changed (MainActivity persist*
 *  hooks), widget resized, or a widget tap action completing. A tap
 *  runs one short-lived background send via CcEngine, then stops.
 *
 *  UX: one hero action (red power) + supporting quick buttons, 48dp+
 *  tap targets, optimistic state flip the instant power is tapped
 *  (reverted with a toast if the send fails), streaming shortcut
 *  chips on Smart TV widgets, reconfigurable via long-press. */
final class CcWidgets {
    private CcWidgets() {}

    static final String ACTION_TAP = "com.tookus.irremote.WIDGET_TAP";
    private static final String PREFS = "remotes";

    // ---------- config storage ----------
    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
    static WidgetProtocol.Config loadConfig(Context c, int id, String kind) {
        return WidgetProtocol.decode(prefs(c).getString("widget_cfg_" + id, ""), kind);
    }
    static void saveConfig(Context c, int id, WidgetProtocol.Config cfg) {
        prefs(c).edit().putString("widget_cfg_" + id, WidgetProtocol.encode(cfg)).commit();
    }
    static void deleteConfig(Context c, int id) {
        prefs(c).edit().remove("widget_cfg_" + id).apply();
    }

    // ---------- assumed on/off (optimistic + IR state) ----------
    private static String stateKey(String member) { return "widget_state_" + member; }
    static Boolean shownOn(Context c, CcEngine engine, String member) {
        SharedPreferences p = prefs(c);
        if (p.contains(stateKey(member))) return p.getBoolean(stateKey(member), false);
        return engine.cachedOn(member);
    }
    private static void setAssumedOn(Context c, String member, Boolean on) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (on == null) e.remove(stateKey(member));
        else e.putBoolean(stateKey(member), on);
        e.apply();
    }

    // ---------- theme ----------
    static final class Palette {
        int bgDrawable, chipDrawable, ink, sub, accent;
    }
    static Palette palette(Context c, String configTheme) {
        SharedPreferences p = prefs(c);
        String theme = WidgetProtocol.validTheme(configTheme);
        if (theme.equals("app")) {
            theme = p.getString("theme", "light");
            if (theme.equals("system")) {
                boolean dark = (c.getResources().getConfiguration().uiMode
                        & Configuration.UI_MODE_NIGHT_MASK)
                        == Configuration.UI_MODE_NIGHT_YES;
                theme = dark ? "dark" : "light";
            }
        }
        Palette pal = new Palette();
        pal.accent = p.getInt("accent", 0xFF256FFF) | 0xFF000000;
        switch (theme) {
            case "oled":
                pal.bgDrawable = id(c, "widget_bg_oled", "drawable");
                pal.chipDrawable = id(c, "widget_chip_oled", "drawable");
                pal.ink = 0xFFFFFFFF; pal.sub = 0xFFA8AEB8; break;
            case "dark":
                pal.bgDrawable = id(c, "widget_bg_dark", "drawable");
                pal.chipDrawable = id(c, "widget_chip_dark", "drawable");
                pal.ink = 0xFFF2F4F8; pal.sub = 0xFF9AA3B2; break;
            default:
                pal.bgDrawable = id(c, "widget_bg_light", "drawable");
                pal.chipDrawable = id(c, "widget_chip_light", "drawable");
                pal.ink = 0xFF111318; pal.sub = 0xFF8A8F98; break;
        }
        return pal;
    }
    static int id(Context c, String name, String type) {
        return c.getResources().getIdentifier(name, type, c.getPackageName());
    }

    // ---------- pending intents ----------
    private static int flags() {
        // FLAG_IMMUTABLE exists from API 23 (required on 31+).
        return PendingIntent.FLAG_UPDATE_CURRENT
                | (android.os.Build.VERSION.SDK_INT >= 23
                        ? PendingIntent.FLAG_IMMUTABLE : 0);
    }
    static PendingIntent tapIntent(Context c, Class<?> provider, int widgetId,
                                   String member, String action, String roomId) {
        Intent i = new Intent(c, provider);
        i.setAction(ACTION_TAP);
        i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
        i.putExtra("member", member == null ? "" : member);
        i.putExtra("action", action);
        i.putExtra("room", roomId == null ? "" : roomId);
        int req = (widgetId * 31 + (member + "|" + action + "|" + roomId).hashCode());
        return PendingIntent.getBroadcast(c, req, i, flags());
    }
    static PendingIntent openIntent(Context c, int widgetId, String member, String roomId) {
        Intent i = new Intent(c, MainActivity.class);
        i.setAction(Intent.ACTION_MAIN);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (member != null && !member.isEmpty()) i.putExtra("open_member", member);
        if (roomId != null && !roomId.isEmpty()) i.putExtra("open_room", roomId);
        int req = widgetId * 17 + ("open|" + member + "|" + roomId).hashCode();
        return PendingIntent.getActivity(c, req, i, flags());
    }
    /** Tap-to-set-up: launches the config/device picker DIRECTLY (never
     *  MainActivity). Unique data URI + request code per widget id,
     *  because PendingIntent identity ignores extras. */
    static PendingIntent configIntent(Context c, int widgetId, String kind) {
        Intent i = new Intent(c, WidgetConfigActivity.class);
        i.setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE);
        i.setData(android.net.Uri.parse(
                WidgetProtocol.configDataUri(widgetId, kind)));
        i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
        i.putExtra("widget_kind", WidgetProtocol.validKind(kind));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c,
                WidgetProtocol.configRequestCode(widgetId), i, flags());
    }

    // ---------- rendering (cached state only, no network) ----------
    static void updateOne(Context c, int widgetId, String kind) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(c);
        try {
            mgr.updateAppWidget(widgetId, buildViews(c, widgetId, kind));
        } catch (Exception e) {
            // Never let a render failure kill placement: fall back to the
            // minimal layout with a tap-to-set-up prompt.
            try {
                RemoteViews rv = new RemoteViews(c.getPackageName(),
                        id(c, "widget_initial", "layout"));
                rv.setOnClickPendingIntent(id(c, "w_root", "id"),
                        configIntent(c, widgetId, kind));
                mgr.updateAppWidget(widgetId, rv);
            } catch (Exception ignored) {}
        }
    }
    /** Event-driven refresh of every widget (rename/delete/theme/etc). */
    static void refreshAll(Context c) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(c);
            refreshKind(c, mgr, DeviceWidgetProvider.class, WidgetProtocol.KIND_DEVICE);
            refreshKind(c, mgr, RoomWidgetProvider.class, WidgetProtocol.KIND_ROOM);
            refreshKind(c, mgr, FavoritesWidgetProvider.class, WidgetProtocol.KIND_FAVORITES);
        } catch (Exception ignored) { /* widgets are best-effort */ }
    }
    private static void refreshKind(Context c, AppWidgetManager mgr,
                                    Class<?> provider, String kind) {
        int[] ids = mgr.getAppWidgetIds(new ComponentName(c, provider));
        for (int id : ids) updateOne(c, id, kind);
    }

    private static int tierFor(Context c, int widgetId) {
        try {
            Bundle opts = AppWidgetManager.getInstance(c).getAppWidgetOptions(widgetId);
            // Portrait size = MIN_WIDTH x MAX_HEIGHT, landscape =
            // MAX_WIDTH x MIN_HEIGHT; pick the current orientation's
            // pair (see protocol). 0 = unknown -> STANDARD.
            boolean landscape = c.getResources().getConfiguration().orientation
                    == Configuration.ORIENTATION_LANDSCAPE;
            return WidgetProtocol.tierFromOptions(
                    opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0),
                    opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0),
                    opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0),
                    opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0),
                    landscape);
        } catch (Exception e) { return WidgetProtocol.TIER_STANDARD; }
    }

    static RemoteViews buildViews(Context c, int widgetId, String kind) {
        WidgetProtocol.Config cfg = loadConfig(c, widgetId, kind);
        CcEngine engine = new CcEngine(c);
        Palette pal = palette(c, cfg.theme);
        int tier = tierFor(c, widgetId);
        switch (kind) {
            case WidgetProtocol.KIND_ROOM:
                return roomViews(c, widgetId, cfg, engine, pal, tier);
            case WidgetProtocol.KIND_FAVORITES:
                return favoritesViews(c, widgetId, cfg, engine, pal, tier);
            default:
                return deviceViews(c, widgetId, cfg, engine, pal, tier);
        }
    }

    private static RemoteViews base(Context c, String layout, Palette pal) {
        RemoteViews rv = new RemoteViews(c.getPackageName(), id(c, layout, "layout"));
        rv.setInt(id(c, "w_root", "id"), "setBackgroundResource", pal.bgDrawable);
        rv.setTextColor(id(c, "w_title", "id"), pal.ink);
        rv.setTextColor(id(c, "w_subtitle", "id"), pal.sub);
        rv.setTextColor(id(c, "w_hint", "id"), pal.sub);
        return rv;
    }
    private static void chip(Context c, RemoteViews rv, String viewId,
                             Palette pal, String text) {
        int v = id(c, viewId, "id");
        rv.setViewVisibility(v, View.VISIBLE);
        rv.setInt(v, "setBackgroundResource", pal.chipDrawable);
        rv.setTextColor(v, pal.ink);
        if (text != null) rv.setTextViewText(v, text);
    }
    private static void powerBtn(Context c, RemoteViews rv, String viewId, Boolean on) {
        int v = id(c, viewId, "id");
        rv.setViewVisibility(v, View.VISIBLE);
        rv.setInt(v, "setBackgroundResource",
                id(c, Boolean.FALSE.equals(on) ? "widget_power_off" : "widget_power",
                        "drawable"));
        // Drawn vector icon, never the U+23FB text glyph (missing
        // from some OEM fonts, HONOR included -> invisible button).
        rv.setImageViewResource(v, id(c, "ic_widget_power", "drawable"));
    }
    private static void setupPrompt(Context c, RemoteViews rv, int widgetId,
                                    String kind, String title, String hint) {
        rv.setTextViewText(id(c, "w_title", "id"), title);
        rv.setTextViewText(id(c, "w_subtitle", "id"), "Couch Commander");
        rv.setViewVisibility(id(c, "w_hint", "id"), View.VISIBLE);
        rv.setTextViewText(id(c, "w_hint", "id"), hint);
        PendingIntent cfg = configIntent(c, widgetId, kind);
        for (String v : new String[]{"w_root", "w_title", "w_subtitle", "w_hint"})
            rv.setOnClickPendingIntent(id(c, v, "id"), cfg);
    }

    private static String memberName(CcEngine engine, String member) {
        JSONObject light = engine.lightByKey(member);
        if (light != null) return light.optString("name");
        JSONObject dev = engine.deviceByKey(member);
        return dev == null ? null : dev.optString("name");
    }
    private static String memberSubtitle(CcEngine engine, String member, Boolean on) {
        JSONObject light = engine.lightByKey(member);
        String base;
        if (light != null) base = light.optString("brand") + " light";
        else {
            JSONObject dev = engine.deviceByKey(member);
            if (dev == null) return "";
            if ("Smart TV".equals(dev.optString("type"))) {
                JSONObject smart = dev.optJSONObject("smart");
                base = smart == null ? "Smart TV"
                        : SmartTvProtocol.platformLabel(smart.optString("platform"));
            } else base = dev.optString("type") + "  •  " + dev.optString("brand");
        }
        if (on != null) base += on ? "  •  On" : "  •  Off";
        return base;
    }

    private static RemoteViews deviceViews(Context c, int widgetId,
            WidgetProtocol.Config cfg, CcEngine engine, Palette pal, int tier) {
        boolean inline = tier == WidgetProtocol.TIER_INLINE;
        RemoteViews rv = base(c, inline ? "widget_device_inline" : "widget_device", pal);
        String name = cfg.configured() ? memberName(engine, cfg.member) : null;
        if (name == null) {
            if (inline) {
                rv.setViewVisibility(id(c, "w_a0", "id"), View.GONE);
                rv.setViewVisibility(id(c, "w_a1", "id"), View.GONE);
            } else
                rv.setViewVisibility(id(c, "w_actions", "id"), View.GONE);
            rv.setViewVisibility(id(c, "w_power", "id"), View.GONE);
            setupPrompt(c, rv, widgetId, WidgetProtocol.KIND_DEVICE,
                    cfg.configured() ? "Device removed" : "Set up widget",
                    cfg.configured() ? "Tap to pick another device"
                                     : "Tap to choose a device");
            return rv;
        }
        Boolean on = shownOn(c, engine, cfg.member);
        rv.setTextViewText(id(c, "w_title", "id"),
                cfg.label.isEmpty() ? name : cfg.label);
        if (tier == WidgetProtocol.TIER_COMPACT) {
            // Small (2x1): just the device name; tap opens its pad.
            rv.setViewVisibility(id(c, "w_subtitle", "id"), View.GONE);
            rv.setViewVisibility(id(c, "w_power", "id"), View.GONE);
            rv.setViewVisibility(id(c, "w_actions", "id"), View.GONE);
            rv.setViewVisibility(id(c, "w_chips", "id"), View.GONE);
            rv.setViewVisibility(id(c, "w_hint", "id"), View.GONE);
            PendingIntent open = openIntent(c, widgetId, cfg.member, "");
            for (String v : new String[]{"w_root", "w_header", "w_title"})
                rv.setOnClickPendingIntent(id(c, v, "id"), open);
            return rv;
        }
        // INLINE (wide-but-short ~4x1) uses the one-row layout:
        // name/subtitle left, Vol-/Vol+ + power right. STANDARD/
        // LARGE use the stacked layout. Both share the ids below.
        if (!inline) {
            rv.setViewVisibility(id(c, "w_header", "id"), View.VISIBLE);
            rv.setViewVisibility(id(c, "w_actions", "id"), View.VISIBLE);
            rv.setOnClickPendingIntent(id(c, "w_header", "id"),
                    openIntent(c, widgetId, cfg.member, ""));
        }
        rv.setViewVisibility(id(c, "w_subtitle", "id"), View.VISIBLE);
        rv.setViewVisibility(id(c, "w_hint", "id"), View.GONE);
        rv.setTextViewText(id(c, "w_subtitle", "id"),
                memberSubtitle(engine, cfg.member, on));
        powerBtn(c, rv, "w_power", on);
        rv.setOnClickPendingIntent(id(c, "w_power", "id"),
                tapIntent(c, DeviceWidgetProvider.class, widgetId, cfg.member, "power", ""));
        PendingIntent open = openIntent(c, widgetId, cfg.member, "");
        for (String v : new String[]{"w_root", "w_title", "w_subtitle"})
            rv.setOnClickPendingIntent(id(c, v, "id"), open);

        boolean isSmartTv = engine.deviceByKey(cfg.member) != null
                && "Smart TV".equals(engine.deviceByKey(cfg.member).optString("type"));
        // Medium+: hero power + Vol-/Vol+ always; large adds the rest
        // of the chosen quick buttons (+ streaming chips below).
        List<String> actions = WidgetProtocol.ensurePowerVolume(
                cfg.actions.isEmpty()
                        ? WidgetProtocol.defaultActions(
                                cfg.member.startsWith("light:"), isSmartTv)
                        : cfg.actions,
                cfg.member.startsWith("light:"));
        {
            // Inline row fits exactly the guaranteed pair
            // (Vol-/Vol+, or a light's first two brightness steps).
            int slots = inline ? 2 : 4;
            for (int i = 0; i < slots; i++) {
                String vid = "w_a" + i;
                if (i < actions.size()) {
                    String action = actions.get(i);
                    chip(c, rv, vid, pal, WidgetProtocol.actionGlyph(action));
                    if (android.os.Build.VERSION.SDK_INT >= 31)
                        rv.setContentDescription(id(c, vid, "id"),
                                WidgetProtocol.actionLabel(action));
                    rv.setOnClickPendingIntent(id(c, vid, "id"),
                            action.equals("open")
                                    ? openIntent(c, widgetId, cfg.member, "")
                                    : tapIntent(c, DeviceWidgetProvider.class, widgetId,
                                            cfg.member, action, ""));
                } else rv.setViewVisibility(id(c, vid, "id"), View.GONE);
            }
        }
        // Streaming shortcut chips: Smart TV + room to breathe.
        if (isSmartTv && tier == WidgetProtocol.TIER_LARGE) {
            rv.setViewVisibility(id(c, "w_chips", "id"), View.VISIBLE);
            for (int i = 0; i < WidgetProtocol.STREAM_CHIPS.length; i++) {
                String vid = "w_c" + i;
                chip(c, rv, vid, pal, WidgetProtocol.STREAM_LABELS[i]);
                rv.setOnClickPendingIntent(id(c, vid, "id"),
                        tapIntent(c, DeviceWidgetProvider.class, widgetId, cfg.member,
                                "stream:" + WidgetProtocol.STREAM_CHIPS[i], ""));
            }
        }
        return rv;
    }

    private static RemoteViews roomViews(Context c, int widgetId,
            WidgetProtocol.Config cfg, CcEngine engine, Palette pal, int tier) {
        RemoteViews rv = base(c, "widget_room", pal);
        JSONObject room = cfg.configured() ? engine.roomById(cfg.room) : null;
        if (room == null) {
            rv.setViewVisibility(id(c, "w_roompower", "id"), View.GONE);
            setupPrompt(c, rv, widgetId, WidgetProtocol.KIND_ROOM,
                    cfg.configured() ? "Room removed" : "Set up widget",
                    cfg.configured() ? "Tap to pick another room"
                                     : "Tap to choose a room");
            return rv;
        }
        List<String> members = CcEngine.roomMembers(room);
        rv.setTextViewText(id(c, "w_title", "id"),
                cfg.label.isEmpty() ? room.optString("name") : cfg.label);
        rv.setTextViewText(id(c, "w_subtitle", "id"),
                members.size() + (members.size() == 1 ? " device" : " devices"));
        rv.setOnClickPendingIntent(id(c, "w_title", "id"),
                openIntent(c, widgetId, "", cfg.room));
        rv.setOnClickPendingIntent(id(c, "w_root", "id"),
                openIntent(c, widgetId, "", cfg.room));
        rv.setViewVisibility(id(c, "w_subtitle", "id"), View.VISIBLE);
        rv.setViewVisibility(id(c, "w_roompower", "id"), View.VISIBLE);
        chip(c, rv, "w_allon", pal, "All on");
        chip(c, rv, "w_alloff", pal, "All off");
        rv.setOnClickPendingIntent(id(c, "w_allon", "id"),
                tapIntent(c, RoomWidgetProvider.class, widgetId, "", "room_on", cfg.room));
        rv.setOnClickPendingIntent(id(c, "w_alloff", "id"),
                tapIntent(c, RoomWidgetProvider.class, widgetId, "", "room_off", cfg.room));
        // Default 4x2 must look complete, not clipped: title +
        // All on/off fills it; device rows only when tall (LARGE).
        int rows = tier == WidgetProtocol.TIER_LARGE ? 2 : 0;
        int shown = 0;
        for (String member : members) {
            if (shown >= rows) break;
            String name = memberName(engine, member);
            if (name == null) continue;
            rv.setViewVisibility(id(c, "w_rrow" + shown, "id"), View.VISIBLE);
            chip(c, rv, "w_rname" + shown, pal, name);
            powerBtn(c, rv, "w_rpower" + shown, shownOn(c, engine, member));
            rv.setOnClickPendingIntent(id(c, "w_rname" + shown, "id"),
                    openIntent(c, widgetId, member, ""));
            rv.setOnClickPendingIntent(id(c, "w_rpower" + shown, "id"),
                    tapIntent(c, RoomWidgetProvider.class, widgetId, member, "power", ""));
            shown++;
        }
        for (int i = shown; i < WidgetProtocol.MAX_ROOM_ROWS; i++)
            rv.setViewVisibility(id(c, "w_rrow" + i, "id"), View.GONE);
        if (members.size() > shown && rows > 0) {
            rv.setViewVisibility(id(c, "w_hint", "id"), View.VISIBLE);
            rv.setTextViewText(id(c, "w_hint", "id"),
                    "+ " + (members.size() - shown) + " more in the app");
        }
        return rv;
    }

    private static RemoteViews favoritesViews(Context c, int widgetId,
            WidgetProtocol.Config cfg, CcEngine engine, Palette pal, int tier) {
        RemoteViews rv = base(c, "widget_favorites", pal);
        List<String> members = new ArrayList<>();
        for (String m : cfg.members) if (memberName(engine, m) != null) members.add(m);
        if (members.isEmpty()) {
            setupPrompt(c, rv, widgetId, WidgetProtocol.KIND_FAVORITES,
                    cfg.configured() ? "Devices removed" : "Set up widget",
                    "Tap to choose favorite devices");
            return rv;
        }
        rv.setTextViewText(id(c, "w_title", "id"),
                cfg.label.isEmpty() ? "Favorites" : cfg.label);
        rv.setViewVisibility(id(c, "w_subtitle", "id"), View.VISIBLE);
        rv.setTextViewText(id(c, "w_subtitle", "id"), "Tap to power on/off");
        rv.setOnClickPendingIntent(id(c, "w_title", "id"),
                openIntent(c, widgetId, "", ""));
        rv.setOnClickPendingIntent(id(c, "w_root", "id"),
                openIntent(c, widgetId, "", ""));
        // 4x2 default: one row of 4 tiles fits; 8 only when tall.
        int max = tier == WidgetProtocol.TIER_LARGE
                ? WidgetProtocol.MAX_FAVORITES : 4;
        int shownF = Math.min(members.size(), max);
        for (int i = shownF; i < WidgetProtocol.MAX_FAVORITES; i++)
            rv.setViewVisibility(id(c, "w_f" + i, "id"), View.GONE);
        for (int i = 0; i < shownF; i++) {
            String member = members.get(i);
            Boolean on = shownOn(c, engine, member);
            chip(c, rv, "w_f" + i, pal,
                    memberName(engine, member)
                            + (on == null ? "" : on ? "  •  On" : "  •  Off"));
            rv.setOnClickPendingIntent(id(c, "w_f" + i, "id"),
                    tapIntent(c, FavoritesWidgetProvider.class, widgetId, member, "power", ""));
        }
        return rv;
    }

    // ---------- tap handling (short-lived, optimistic) ----------
    static void handleTap(Context c, Intent intent, AppWidgetProvider provider,
                          String kind) {
        int widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID);
        String member = intent.getStringExtra("member");
        String action = intent.getStringExtra("action");
        String roomId = intent.getStringExtra("room");
        if (action == null) return;
        final Context app = c.getApplicationContext();
        // Optimistic flip first: sub-second visual feedback.
        Boolean previousAssumed = null;
        boolean flipped = false;
        if (action.equals("power") && member != null && !member.isEmpty()) {
            CcEngine engine = new CcEngine(app);
            Boolean shown = shownOn(app, engine, member);
            previousAssumed = prefs(app).contains(stateKey(member))
                    ? prefs(app).getBoolean(stateKey(member), false) : null;
            setAssumedOn(app, member,
                    WidgetProtocol.optimisticFlip(shown == null || shown));
            flipped = true;
            refreshAll(app);
        }
        final boolean didFlip = flipped;
        final Boolean prev = previousAssumed;
        final AppWidgetProvider.PendingResult pending = provider.goAsync();
        Executors.newSingleThreadExecutor().execute(() -> {
            String error = null;
            String route = "";
            try {
                CcEngine engine = new CcEngine(app);
                if (action.equals("room_on")) engine.roomPower(roomId, true);
                else if (action.equals("room_off")) engine.roomPower(roomId, false);
                else engine.execute(member, action);
                route = engine.lastRoute;
            } catch (Exception e) {
                error = e.getMessage() == null ? "couldn't reach it" : e.getMessage();
            }
            if (error != null && didFlip) setAssumedOn(app, member, prev);
            if (error == null && didFlip && member != null
                    && !member.startsWith("dev:")) {
                // Light state now persisted for real; drop the override.
                setAssumedOn(app, member, null);
            }
            if (error == null && action.equals("power") && member != null
                    && member.startsWith("dev:")) {
                // Smart TV state persisted by engine; IR keeps assumed state.
                CcEngine engine = new CcEngine(app);
                JSONObject dev = engine.deviceByKey(member);
                if (dev != null && "Smart TV".equals(dev.optString("type")))
                    setAssumedOn(app, member, null);
            }
            refreshAll(app);
            if (error != null) {
                final String msg = error;
                new Handler(Looper.getMainLooper()).post(() ->
                        Toast.makeText(app, msg, Toast.LENGTH_SHORT).show());
            } else if (route != null && !route.isEmpty()
                    && !action.startsWith("room_")) {
                // Route toast (v7.16), throttled per member+path so
                // repeated widget Vol+ taps don't stack toasts.
                android.content.SharedPreferences wp = prefs(app);
                String rk = "route_toast_" + member + "|" + route;
                long now = System.currentTimeMillis();
                if (now - wp.getLong(rk, 0) >= 4000) {
                    wp.edit().putLong(rk, now).apply();
                    final String msg = action + " via " + route;
                    new Handler(Looper.getMainLooper()).post(() ->
                            Toast.makeText(app, msg,
                                    Toast.LENGTH_SHORT).show());
                }
            }
            pending.finish();
        });
    }
}

