package com.tookus.irremote;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.animation.DecelerateInterpolator;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

// NOTE: manifest components MUST be public top-level classes in their
// own files. Android instantiates activities/receivers reflectively;
// a package-private class throws IllegalAccessException on launch,
// which silently dumped the user into MainActivity (v5.7/v5.8 bug).
/** Placement + long-press reconfigure UI for all three widget kinds.
 *  Styled to match the app: hero buddy header, themed section cards,
 *  device rows with type-icon tiles like the home cards, accent
 *  radio/check states, theme chips, big accent Save. Follows the
 *  app theme (light/dark/OLED) + accent; large-font safe (sp text,
 *  wrap heights, full outlines inside 20dp screen padding). */
public class WidgetConfigActivity extends Activity {
    private int widgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private String kind = WidgetProtocol.KIND_DEVICE;
    private WidgetProtocol.Config cfg;
    private int ink, sub, bg, card, chip, tint, edge, accent;
    private boolean dark, oled;
    private EditText labelInput;
    private final List<RadioButton> memberRadios = new ArrayList<>();
    private final List<String> memberKeys = new ArrayList<>();
    private final List<View> memberRows = new ArrayList<>();
    private final List<CheckBox> actionBoxes = new ArrayList<>();
    private final List<View> actionRows = new ArrayList<>();
    private final List<CheckBox> favoriteBoxes = new ArrayList<>();
    private final List<String> favoriteKeys = new ArrayList<>();
    private final List<View> favoriteRows = new ArrayList<>();
    private final List<RadioButton> roomRadios = new ArrayList<>();
    private final List<String> roomIds = new ArrayList<>();
    private final List<View> roomRows = new ArrayList<>();
    private final List<Button> themeButtons = new ArrayList<>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        // No stale row state across recreate/reconfigure.
        memberRadios.clear(); memberKeys.clear(); memberRows.clear();
        actionBoxes.clear(); actionRows.clear();
        favoriteBoxes.clear(); favoriteKeys.clear(); favoriteRows.clear();
        roomRadios.clear(); roomIds.clear(); roomRows.clear();
        themeButtons.clear();
        setResult(RESULT_CANCELED);
        widgetId = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID);
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return; }
        String provider = null;
        try {
            android.appwidget.AppWidgetProviderInfo info =
                    AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId);
            if (info != null && info.provider != null)
                provider = info.provider.getClassName();
        } catch (Exception ignored) {}
        kind = WidgetProtocol.resolveKind(
                getIntent().getStringExtra("widget_kind"), provider);
        cfg = CcWidgets.loadConfig(this, widgetId, kind);
        cfg.kind = kind;

        CcWidgets.Palette pal = CcWidgets.palette(this, "app");
        ink = pal.ink; sub = pal.sub; accent = pal.accent;
        dark = ink == 0xFFFFFFFF || ink == 0xFFF2F4F8;
        oled = CcWidgets.prefs(this).getString("theme", "").equals("oled");
        if (oled) {
            bg = 0xFF000000; card = 0xFF0A0A0A; chip = 0xFF111111;
            tint = blend(accent, bg, 0.20f); edge = 0xFF2A2A2A;
        } else if (dark) {
            bg = 0xFF0F1115; card = 0xFF1C1F26; chip = 0xFF262B35;
            tint = blend(accent, bg, 0.22f); edge = 0xFF333A47;
        } else {
            bg = 0xFFF2F3F5; card = 0xFFFFFFFF; chip = 0xFFE9EBEF;
            tint = blend(accent, 0xFFFFFFFF, 0.12f); edge = 0xFFD8DCE3;
        }
        getWindow().setBackgroundDrawable(
                new android.graphics.drawable.ColorDrawable(bg));

        CcEngine engine = new CcEngine(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int wDp = (int) (getResources().getDisplayMetrics().widthPixels
                / getResources().getDisplayMetrics().density);
        int side = wDp > 680 ? dp(20 + (wDp - 680) / 2) : dp(20);
        root.setPadding(side, dp(20), side, dp(28));
        root.setBackgroundColor(bg);
        root.setClipChildren(false); root.setClipToPadding(false);

        root.addView(hero());

        // Label section
        LinearLayout labelCard = section(root, "Label",
                "Optional — leave blank to use the device/room name.");
        labelInput = new EditText(this);
        labelInput.setText(cfg.label);
        labelInput.setHint(kind.equals(WidgetProtocol.KIND_FAVORITES)
                ? "Favorites" : "Use the device/room name");
        labelInput.setSingleLine(true);
        labelInput.setTextSize(16);
        labelInput.setTextColor(ink); labelInput.setHintTextColor(sub);
        labelInput.setBackground(round(chip, 16, edge, 1));
        labelInput.setPadding(dp(16), dp(14), dp(16), dp(14));
        labelCard.addView(labelInput, lp(10));

        // Theme section: styled chips, 2 per row (large-font safe)
        LinearLayout themeCard = section(root, "Theme",
                "Widget colors, independent of the app if you want.");
        LinearLayout themeRow = null;
        for (int i = 0; i < WidgetProtocol.THEMES.length; i++) {
            if (i % 2 == 0) {
                themeRow = new LinearLayout(this);
                themeRow.setOrientation(LinearLayout.HORIZONTAL);
                themeCard.addView(themeRow, lp(i == 0 ? 10 : 8));
            }
            Button btn = new Button(this);
            btn.setText(WidgetProtocol.THEME_LABELS[i]);
            btn.setTextSize(14);
            btn.setTypeface(Typeface.DEFAULT_BOLD);
            btn.setAllCaps(false);
            btn.setMinHeight(dp(52));
            final String theme = WidgetProtocol.THEMES[i];
            btn.setOnClickListener(v -> { cfg.theme = theme; styleThemeButtons(); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            if (i % 2 == 1) p.leftMargin = dp(8);
            themeRow.addView(btn, p);
            themeButtons.add(btn);
        }
        styleThemeButtons();

        if (kind.equals(WidgetProtocol.KIND_DEVICE)) buildDevicePicker(root, engine);
        else if (kind.equals(WidgetProtocol.KIND_ROOM)) buildRoomPicker(root, engine);
        else buildFavoritesPicker(root, engine);

        Button save = new Button(this);
        save.setText("Save widget");
        save.setTextSize(17);
        save.setTypeface(Typeface.DEFAULT_BOLD);
        save.setAllCaps(false);
        save.setBackground(round(accent, 18, 0, 0));
        save.setTextColor(0xFFFFFFFF);
        if (Build.VERSION.SDK_INT >= 21) save.setElevation(dp(4));
        save.setOnClickListener(v -> save());
        root.addView(save, new LinearLayout.LayoutParams(-1, dp(60)) {{
            topMargin = dp(24);
        }});
        TextView note = text("Battery-friendly: widgets never poll or run in "
                + "the background — they only act when you tap them.", 13, false);
        note.setGravity(Gravity.CENTER);
        root.addView(note, lp(12));

        ScrollView scroll = new ScrollView(this);
        scroll.setClipChildren(false); scroll.setClipToPadding(false);
        scroll.addView(root);
        setContentView(scroll);
        // Subtle entrance matching the app (v6.7): fade + rise, gated by
        // the Animations toggle and system reduced-motion scale.
        float scale = 1f;
        try {
            scale = Settings.Global.getFloat(getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        } catch (Exception ignored) {}
        if (AnimProtocol.enabled(
                getSharedPreferences("remotes", MODE_PRIVATE)
                        .getBoolean("animations", true), scale)) {
            scroll.setAlpha(0f);
            scroll.setTranslationY(dp(16));
            scroll.post(() -> scroll.animate().alpha(1f).translationY(0f)
                    .setDuration(AnimProtocol.ENTER_MS)
                    .setInterpolator(new DecelerateInterpolator(1.6f))
                    .start());
        }
    }

    /** Hero-ish header matching home: buddy icon with accent ring +
     *  tilt, stacked Couch/Commander, pill tagline. */
    private View hero() {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setClipChildren(false); head.setClipToPadding(false);

        FrameLayout buddyWrap = new FrameLayout(this);
        buddyWrap.setBackground(round(tint, 24, accent, 2));
        buddyWrap.setPadding(dp(3), dp(3), dp(3), dp(3));
        buddyWrap.setRotation(-3f);
        buddyWrap.setImportantForAccessibility(
                View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        ImageView buddy = new ImageView(this);
        int iconId = getResources().getIdentifier(
                "ic_launcher", "mipmap", getPackageName());
        if (iconId != 0) buddy.setImageResource(iconId);
        buddy.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (Build.VERSION.SDK_INT >= 21) {
            buddy.setClipToOutline(true);
            buddy.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, android.graphics.Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(20));
                }
            });
        }
        buddyWrap.addView(buddy, new FrameLayout.LayoutParams(-1, -1));
        head.addView(buddyWrap, new LinearLayout.LayoutParams(dp(76), dp(76)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1);
        tp.leftMargin = dp(16);
        titles.setLayoutParams(tp);
        TextView couch = text("Couch", 32, true);
        couch.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC));
        couch.setIncludeFontPadding(false);
        TextView commander = text("Commander", 32, true);
        commander.setTextColor(accent);
        commander.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC));
        commander.setIncludeFontPadding(false);
        titles.addView(couch);
        titles.addView(commander);
        TextView pill = text(kind.equals(WidgetProtocol.KIND_ROOM)
                ? "ROOM WIDGET" : kind.equals(WidgetProtocol.KIND_FAVORITES)
                ? "FAVORITES WIDGET" : "DEVICE WIDGET", 11, true);
        pill.setTextColor(accent);
        if (Build.VERSION.SDK_INT >= 21) pill.setLetterSpacing(0.12f);
        pill.setBackground(round(tint, 99, edge, 1));
        pill.setPadding(dp(12), dp(5), dp(12), dp(5));
        LinearLayout pillRow = new LinearLayout(this);
        pillRow.addView(pill, new LinearLayout.LayoutParams(-2, -2));
        titles.addView(pillRow, lp(6));
        head.addView(titles);
        return head;
    }

    /** Themed section card with title + subtitle; returns content box. */
    private LinearLayout section(LinearLayout root, String title, String subtitle) {
        LinearLayout cardBox = new LinearLayout(this);
        cardBox.setOrientation(LinearLayout.VERTICAL);
        cardBox.setBackground(round(card, 22, edge, 1));
        cardBox.setPadding(dp(16), dp(16), dp(16), dp(16));
        cardBox.setClipChildren(false); cardBox.setClipToPadding(false);
        cardBox.addView(text(title, 17, true));
        if (subtitle != null) cardBox.addView(text(subtitle, 13, false), lp(3));
        root.addView(cardBox, lp(16));
        return cardBox;
    }

    private GradientDrawable round(int color, int radiusDp, int stroke, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) g.setStroke(Math.max(1, dp(strokeDp)), stroke);
        return g;
    }
    private void paintRow(View row, boolean selected) {
        row.setSelected(selected);
        row.setBackground(round(selected ? tint : chip, 18,
                selected ? accent : edge, selected ? 2 : 1));
        row.refreshDrawableState();
        row.invalidate();
    }
    /** Single-select refresh: clear EVERY radio + highlight, then set
     *  only the chosen one. The v6.2 bug (multiple green dots,
     *  highlight on a different row) came from the RadioButtons
     *  themselves consuming taps: with no RadioGroup each tapped
     *  radio checked itself and the row handler never ran. Radios/
     *  checks are now non-clickable (rowRadio/rowCheck) so the row
     *  is the only tap target, and selection always goes through
     *  these full-list refreshes. */
    private void selectMember(int chosen) {
        for (int i = 0; i < memberRadios.size(); i++) {
            memberRadios.get(i).setChecked(i == chosen);
            memberRadios.get(i).refreshDrawableState();
            paintRow(memberRows.get(i), i == chosen);
        }
    }
    private void selectRoom(int chosen) {
        for (int i = 0; i < roomRadios.size(); i++) {
            roomRadios.get(i).setChecked(i == chosen);
            roomRadios.get(i).refreshDrawableState();
            paintRow(roomRows.get(i), i == chosen);
        }
    }
    private void refreshChecks(List<CheckBox> boxes, List<View> rows) {
        for (int i = 0; i < boxes.size(); i++) {
            boxes.get(i).refreshDrawableState();
            paintRow(rows.get(i), boxes.get(i).isChecked());
        }
    }
    private ColorStateList tintList() {
        return new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{accent, sub});
    }

    /** Selectable row like a home card: type-icon tile, name + sub,
     *  accent radio/check at the end. Whole row is the tap target. */
    private LinearLayout pickerRow(String iconKind, String name, String subText) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setMinimumHeight(dp(68));
        row.setClipChildren(false); row.setClipToPadding(false);
        GlyphView icon = new GlyphView(this, iconKind);
        row.addView(icon, new LinearLayout.LayoutParams(dp(52), dp(52)));
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(0, -2, 1);
        mp.leftMargin = dp(14); mp.rightMargin = dp(8);
        mid.setLayoutParams(mp);
        mid.addView(text(name, 16, true));
        if (subText != null && !subText.isEmpty())
            mid.addView(text(subText, 13, false), lp(2));
        row.addView(mid);
        return row;
    }
    private RadioButton rowRadio() {
        RadioButton r = new RadioButton(this);
        if (Build.VERSION.SDK_INT >= 21) r.setButtonTintList(tintList());
        r.setMinWidth(dp(48)); r.setMinHeight(dp(48));
        // Display-only: the row handles taps and owns the state.
        // A clickable radio checks ITSELF (no RadioGroup here) and
        // leaves every other dot/highlight stale — the v6.2 bug.
        r.setClickable(false); r.setFocusable(false);
        r.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return r;
    }
    private CheckBox rowCheck() {
        CheckBox c = new CheckBox(this);
        if (Build.VERSION.SDK_INT >= 21) c.setButtonTintList(tintList());
        c.setMinWidth(dp(48)); c.setMinHeight(dp(48));
        c.setClickable(false); c.setFocusable(false);
        c.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return c;
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        int id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID);
        if (id != AppWidgetManager.INVALID_APPWIDGET_ID && id != widgetId) {
            widgetId = id;
            recreate();
        }
    }

    private void buildDevicePicker(LinearLayout root, CcEngine engine) {
        LinearLayout box = section(root, "Device",
                "Which saved device this widget controls.");
        List<JSONObject> devs = engine.saved();
        List<JSONObject> lights = engine.lights();
        if (devs.isEmpty() && lights.isEmpty())
            box.addView(text("No saved devices yet — add one in Couch "
                    + "Commander first, then place the widget again.", 14, false), lp(10));
        // Exactly one pre-selected row: the saved member if it still
        // exists, else the first device. (Matching cfg.member per
        // row could check several rows if keys ever duplicated.)
        List<String> allKeys = new ArrayList<>();
        for (JSONObject d : devs) allKeys.add("dev:" + d.optString("ccId"));
        for (JSONObject l : lights) allKeys.add("light:" + l.optString("ccId"));
        String selectedKey = allKeys.contains(cfg.member) ? cfg.member
                : allKeys.isEmpty() ? "" : allKeys.get(0);
        for (JSONObject d : devs) {
            String key = "dev:" + d.optString("ccId");
            addMemberRadio(box, key, key.equals(selectedKey),
                    d.optString("name"),
                    d.optString("type") + "  •  " + d.optString("brand"),
                    typeKind(d.optString("type")));
            if (key.equals(selectedKey)) selectedKey = ""; // first match only
        }
        for (JSONObject l : lights) {
            String key = "light:" + l.optString("ccId");
            addMemberRadio(box, key, key.equals(selectedKey),
                    l.optString("name"), l.optString("brand") + " light", "light");
            if (key.equals(selectedKey)) selectedKey = "";
        }

        LinearLayout actions = section(root, "Quick buttons",
                "Pick up to " + WidgetProtocol.MAX_ACTIONS
                        + " — power + volume are always shown.");
        List<String> chosen = WidgetProtocol.ensurePowerVolume(
                cfg.actions.isEmpty()
                        ? WidgetProtocol.defaultActions(
                                cfg.member.startsWith("light:"), false)
                        : cfg.actions,
                cfg.member.startsWith("light:"));
        for (int i = 0; i < WidgetProtocol.ACTIONS.length; i++) {
            final int idx = i;
            LinearLayout row = pickerRow(actionKind(WidgetProtocol.ACTIONS[i]),
                    WidgetProtocol.ACTION_LABELS[i], null);
            CheckBox check = rowCheck();
            check.setChecked(chosen.contains(WidgetProtocol.ACTIONS[i]));
            row.addView(check);
            paintRow(row, check.isChecked());
            row.setContentDescription(WidgetProtocol.ACTION_LABELS[i]);
            row.setOnClickListener(v -> {
                check.setChecked(!check.isChecked());
                refreshChecks(actionBoxes, actionRows);
            });
            actions.addView(row, lp(idx == 0 ? 10 : 8));
            actionBoxes.add(check); actionRows.add(row);
        }
        actions.addView(text("Smart TV widgets also get Netflix / Disney+ / "
                + "YouTube chips when the widget is tall enough.", 13, false), lp(10));
    }
    private void addMemberRadio(LinearLayout box, String key, boolean selected,
                                String name, String subText, String iconKind) {
        LinearLayout row = pickerRow(iconKind, name, subText);
        RadioButton radio = rowRadio();
        radio.setChecked(selected);
        row.addView(radio);
        paintRow(row, selected);
        row.setContentDescription(name + ", " + subText);
        final int index = memberRadios.size();
        row.setOnClickListener(v -> selectMember(index));
        box.addView(row, lp(memberRows.isEmpty() ? 10 : 8));
        memberRadios.add(radio); memberKeys.add(key); memberRows.add(row);
    }
    private void buildRoomPicker(LinearLayout root, CcEngine engine) {
        LinearLayout box = section(root, "Room",
                "All on / All off for everything in the room.");
        List<JSONObject> rooms = engine.rooms();
        if (rooms.isEmpty())
            box.addView(text("No rooms yet — create one on the Couch "
                    + "Commander home screen first.", 14, false), lp(10));
        String selectedRoom = cfg.room;
        boolean roomExists = false;
        for (JSONObject room : rooms)
            if (room.optString("id").equals(selectedRoom)) roomExists = true;
        if (!roomExists)
            selectedRoom = rooms.isEmpty() ? "" : rooms.get(0).optString("id");
        for (JSONObject room : rooms) {
            int n = CcEngine.roomMembers(room).size();
            LinearLayout row = pickerRow("room", room.optString("name"),
                    n + (n == 1 ? " device" : " devices"));
            RadioButton radio = rowRadio();
            boolean selected = room.optString("id").equals(selectedRoom);
            radio.setChecked(selected);
            if (selected) selectedRoom = ""; // first match only
            row.addView(radio);
            paintRow(row, selected);
            row.setContentDescription(room.optString("name"));
            final int index = roomRadios.size();
            row.setOnClickListener(v -> selectRoom(index));
            box.addView(row, lp(roomRows.isEmpty() ? 10 : 8));
            roomRadios.add(radio); roomIds.add(room.optString("id"));
            roomRows.add(row);
        }
    }
    private void buildFavoritesPicker(LinearLayout root, CcEngine engine) {
        LinearLayout box = section(root, "Favorite devices",
                "Up to " + WidgetProtocol.MAX_FAVORITES
                        + " one-tap power tiles.");
        List<JSONObject> devs = engine.saved();
        List<JSONObject> lights = engine.lights();
        if (devs.isEmpty() && lights.isEmpty())
            box.addView(text("No saved devices yet — add one in Couch "
                    + "Commander first.", 14, false), lp(10));
        for (JSONObject d : devs)
            addFavoriteBox(box, "dev:" + d.optString("ccId"),
                    d.optString("name"),
                    d.optString("type") + "  •  " + d.optString("brand"),
                    typeKind(d.optString("type")));
        for (JSONObject l : lights)
            addFavoriteBox(box, "light:" + l.optString("ccId"),
                    l.optString("name"), l.optString("brand") + " light", "light");
    }
    private void addFavoriteBox(LinearLayout box, String key, String name,
                                String subText, String iconKind) {
        LinearLayout row = pickerRow(iconKind, name, subText);
        CheckBox check = rowCheck();
        // A duplicated key checks only its first row.
        check.setChecked(!favoriteKeys.contains(key)
                && (cfg.members.contains(key)
                    || (cfg.members.isEmpty() && favoriteBoxes.size() < 4)));
        row.addView(check);
        paintRow(row, check.isChecked());
        row.setContentDescription(name + ", " + subText);
        row.setOnClickListener(v -> {
            check.setChecked(!check.isChecked());
            refreshChecks(favoriteBoxes, favoriteRows);
        });
        box.addView(row, lp(favoriteRows.isEmpty() ? 10 : 8));
        favoriteBoxes.add(check); favoriteKeys.add(key); favoriteRows.add(row);
    }

    private String typeKind(String type) {
        if (type == null) return "remote";
        switch (type) {
            case "Smart TV": case "TV": case "Streaming": return "tv";
            case "Soundbar": case "Speaker": case "Receiver": return "soundbar";
            case "Fan": return "fan";
            case "AC": return "snow";
            case "Light": case "Smart light": return "light";
            default: return "remote";
        }
    }
    private String actionKind(String action) {
        switch (action) {
            case "volup": case "voldown": return "speaker";
            case "mute": return "mute";
            case "playpause": return "play";
            case "chup": return "up";
            case "chdown": return "down";
            case "home": return "room";
            case "back": return "back";
            case "bright25": case "bright50": case "bright100": return "light";
            case "open": return "remote";
            default: return "dot";
        }
    }

    private void save() {
        cfg.label = labelInput.getText().toString().trim();
        // Save NEVER blocks placement (see v5.8): empty selection still
        // places a tap-to-set-up widget; over-picks are trimmed.
        if (kind.equals(WidgetProtocol.KIND_DEVICE)) {
            cfg.member = "";
            for (int i = 0; i < memberRadios.size(); i++)
                if (memberRadios.get(i).isChecked()) cfg.member = memberKeys.get(i);
            List<String> actions = new ArrayList<>();
            for (int i = 0; i < actionBoxes.size(); i++)
                if (actionBoxes.get(i).isChecked()
                        && actions.size() < WidgetProtocol.MAX_ACTIONS)
                    actions.add(WidgetProtocol.ACTIONS[i]);
            cfg.actions = WidgetProtocol.ensurePowerVolume(actions,
                    cfg.member.startsWith("light:"));
        } else if (kind.equals(WidgetProtocol.KIND_ROOM)) {
            cfg.room = "";
            for (int i = 0; i < roomRadios.size(); i++)
                if (roomRadios.get(i).isChecked()) cfg.room = roomIds.get(i);
        } else {
            List<String> members = new ArrayList<>();
            for (int i = 0; i < favoriteBoxes.size(); i++)
                if (favoriteBoxes.get(i).isChecked()
                        && members.size() < WidgetProtocol.MAX_FAVORITES)
                    members.add(favoriteKeys.get(i));
            cfg.members = members;
        }
        CcWidgets.saveConfig(this, widgetId, cfg);
        Intent result = new Intent();
        result.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
        setResult(RESULT_OK, result);
        CcWidgets.updateOne(this, widgetId, kind);
        finish();
    }

    private void styleThemeButtons() {
        for (int i = 0; i < themeButtons.size(); i++) {
            boolean selected = WidgetProtocol.THEMES[i].equals(cfg.theme);
            themeButtons.get(i).setBackground(selected
                    ? round(accent, 16, 0, 0)
                    : round(chip, 16, edge, 1));
            themeButtons.get(i).setTextColor(selected ? 0xFFFFFFFF : ink);
        }
    }
    private TextView text(String s, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp);
        t.setTextColor(bold ? ink : sub);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    private LinearLayout.LayoutParams lp(int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(topDp);
        return p;
    }
    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
    private static int blend(int fg, int bgc, float a) {
        int r = (int) (Color.red(fg) * a + Color.red(bgc) * (1 - a));
        int g = (int) (Color.green(fg) * a + Color.green(bgc) * (1 - a));
        int b = (int) (Color.blue(fg) * a + Color.blue(bgc) * (1 - a));
        return Color.rgb(r, g, b);
    }
    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    /** Type icon in a rounded tint tile, drawn (no emoji/glyphs),
     *  matching the home-card icon tiles. */
    private class GlyphView extends View {
        final String kind;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        GlyphView(Context c, String kind) {
            super(c); this.kind = kind;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            p.setStyle(Paint.Style.FILL); p.setColor(tint);
            cv.drawRoundRect(new RectF(0, 0, w, h), dp(14), dp(14), p);
            if (oled) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1, dp(1))); p.setColor(edge);
                float in = p.getStrokeWidth() / 2f;
                cv.drawRoundRect(new RectF(in, in, w - in, h - in),
                        dp(14), dp(14), p);
            }
            float cx = w / 2f, cy = h / 2f, s = Math.min(w, h) * 0.30f;
            float sw = Math.max(dp(2), s * 0.20f);
            p.setColor(accent);
            switch (kind) {
                case "tv":
                    stroke(sw);
                    cv.drawRoundRect(new RectF(cx - s, cy - s * 0.68f,
                            cx + s, cy + s * 0.55f), s * 0.16f, s * 0.16f, p);
                    cv.drawLine(cx - s * 0.4f, cy + s * 0.9f,
                            cx + s * 0.4f, cy + s * 0.9f, p);
                    break;
                case "soundbar":
                    stroke(sw);
                    cv.drawRoundRect(new RectF(cx - s, cy - s * 0.3f,
                            cx + s, cy + s * 0.3f), s * 0.3f, s * 0.3f, p);
                    fill();
                    cv.drawCircle(cx - s * 0.62f, cy, s * 0.13f, p);
                    cv.drawCircle(cx + s * 0.62f, cy, s * 0.13f, p);
                    break;
                case "fan":
                    fill();
                    for (int i = 0; i < 4; i++) {
                        double a = i * Math.PI / 2 + 0.6;
                        cv.drawCircle(cx + (float) Math.cos(a) * s * 0.58f,
                                cy + (float) Math.sin(a) * s * 0.58f, s * 0.34f, p);
                    }
                    cv.drawCircle(cx, cy, s * 0.2f, p);
                    break;
                case "snow":
                    stroke(sw);
                    for (int i = 0; i < 3; i++) {
                        double a = i * Math.PI / 3;
                        cv.drawLine(cx - (float) Math.cos(a) * s,
                                cy - (float) Math.sin(a) * s,
                                cx + (float) Math.cos(a) * s,
                                cy + (float) Math.sin(a) * s, p);
                    }
                    break;
                case "light":
                    stroke(sw);
                    cv.drawCircle(cx, cy - s * 0.18f, s * 0.62f, p);
                    cv.drawLine(cx - s * 0.3f, cy + s * 0.72f,
                            cx + s * 0.3f, cy + s * 0.72f, p);
                    cv.drawLine(cx - s * 0.3f, cy + s * 0.95f,
                            cx + s * 0.3f, cy + s * 0.95f, p);
                    break;
                case "room":
                    stroke(sw);
                    cv.drawLine(cx - s, cy - s * 0.1f, cx, cy - s * 0.95f, p);
                    cv.drawLine(cx, cy - s * 0.95f, cx + s, cy - s * 0.1f, p);
                    cv.drawRoundRect(new RectF(cx - s * 0.72f, cy - s * 0.1f,
                            cx + s * 0.72f, cy + s * 0.9f), s * 0.12f, s * 0.12f, p);
                    break;
                case "speaker": case "mute": {
                    fill();
                    android.graphics.Path sp = new android.graphics.Path();
                    sp.moveTo(cx - s * 0.85f, cy - s * 0.32f);
                    sp.lineTo(cx - s * 0.35f, cy - s * 0.32f);
                    sp.lineTo(cx + s * 0.25f, cy - s * 0.8f);
                    sp.lineTo(cx + s * 0.25f, cy + s * 0.8f);
                    sp.lineTo(cx - s * 0.35f, cy + s * 0.32f);
                    sp.lineTo(cx - s * 0.85f, cy + s * 0.32f);
                    sp.close(); cv.drawPath(sp, p);
                    stroke(sw * 0.95f);
                    if (kind.equals("mute")) {
                        cv.drawLine(cx + s * 0.48f, cy - s * 0.42f,
                                cx + s * 0.95f, cy + s * 0.42f, p);
                        cv.drawLine(cx + s * 0.95f, cy - s * 0.42f,
                                cx + s * 0.48f, cy + s * 0.42f, p);
                    } else {
                        cv.drawArc(new RectF(cx + s * 0.1f, cy - s * 0.55f,
                                cx + s, cy + s * 0.55f), -55, 110, false, p);
                    }
                    break;
                }
                case "play": {
                    fill();
                    android.graphics.Path t = new android.graphics.Path();
                    t.moveTo(cx - s * 0.55f, cy - s * 0.8f);
                    t.lineTo(cx + s * 0.85f, cy);
                    t.lineTo(cx - s * 0.55f, cy + s * 0.8f);
                    t.close(); cv.drawPath(t, p);
                    break;
                }
                case "up": case "down": case "back": {
                    stroke(sw * 1.15f);
                    if (kind.equals("up")) {
                        cv.drawLine(cx - s * 0.7f, cy + s * 0.35f, cx, cy - s * 0.55f, p);
                        cv.drawLine(cx, cy - s * 0.55f, cx + s * 0.7f, cy + s * 0.35f, p);
                    } else if (kind.equals("down")) {
                        cv.drawLine(cx - s * 0.7f, cy - s * 0.35f, cx, cy + s * 0.55f, p);
                        cv.drawLine(cx, cy + s * 0.55f, cx + s * 0.7f, cy - s * 0.35f, p);
                    } else {
                        cv.drawLine(cx + s * 0.45f, cy - s * 0.85f, cx - s * 0.45f, cy, p);
                        cv.drawLine(cx - s * 0.45f, cy, cx + s * 0.45f, cy + s * 0.85f, p);
                    }
                    break;
                }
                case "remote":
                    stroke(sw);
                    cv.drawRoundRect(new RectF(cx - s * 0.55f, cy - s,
                            cx + s * 0.55f, cy + s), s * 0.28f, s * 0.28f, p);
                    fill();
                    cv.drawCircle(cx, cy - s * 0.55f, s * 0.14f, p);
                    cv.drawCircle(cx, cy, s * 0.14f, p);
                    cv.drawCircle(cx, cy + s * 0.55f, s * 0.14f, p);
                    break;
                default:
                    fill(); cv.drawCircle(cx, cy, s * 0.4f, p);
                    break;
            }
        }
        void stroke(float width) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(width);
            p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(accent);
        }
        void fill() { p.setStyle(Paint.Style.FILL); p.setColor(accent); }
    }
}
