package com.tookus.irremote;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.media.AudioManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.hardware.ConsumerIrManager;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.TypedValue;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.animation.DecelerateInterpolator;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.zip.GZIPInputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Executors;

/**
 * Tookus IR Remote — universal IR remote in HONOR Smart Remote (MagicOS) style.
 * Original code; code database derived from open Flipper-IRDB.
 */
public class MainActivity extends Activity {
    // MagicOS palette
    static int BG = 0xFFF2F3F5, CARD = 0xFFFFFFFF, INK = 0xFF111318, SUB = 0xFF8A8F98;
    static int BLUE = 0xFF256FFF, RED = 0xFFE53935, GREEN = 0xFF16A34A, CHIP = 0xFFE9EBEF, TINT = 0xFFEAF1FF;
    static final int[] ACCENTS = {0xFF256FFF, 0xFF7C3AED, 0xFF0E9594, 0xFFF97316, 0xFFDB2777, 0xFF16A34A};
    static final String[] ACCENT_NAMES = {"Blue", "Purple", "Teal", "Orange", "Pink", "Green"};
    boolean darkMode = false, oledMode = false, haptics = true, pressSound = false, animations = true;
    final List<Runnable> accentRefreshers = new ArrayList<>();
    static double luminance(int c) {
        double r = Color.red(c) / 255.0, g = Color.green(c) / 255.0, b = Color.blue(c) / 255.0;
        r = r <= 0.03928 ? r / 12.92 : Math.pow((r + 0.055) / 1.055, 2.4);
        g = g <= 0.03928 ? g / 12.92 : Math.pow((g + 0.055) / 1.055, 2.4);
        b = b <= 0.03928 ? b / 12.92 : Math.pow((b + 0.055) / 1.055, 2.4);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }
    /** Text/icon color that stays readable on top of the accent color. */
    static int onAccent() { return luminance(BLUE) > 0.20 ? 0xFF111318 : Color.WHITE; }
    static int blend(int a, int b, float fa) {
        return Color.rgb((int) (Color.red(a) * fa + Color.red(b) * (1 - fa)),
                (int) (Color.green(a) * fa + Color.green(b) * (1 - fa)),
                (int) (Color.blue(a) * fa + Color.blue(b) * (1 - fa)));
    }
    /** Accent adjusted so it stays readable as text/icons on the background. */
    int accentInk() {
        int c = BLUE;
        if (darkMode) { while (luminance(c) < 0.18) c = blend(c, Color.WHITE, 0.82f); }
        else { while (luminance(c) > 0.42) c = blend(c, Color.BLACK, 0.82f); }
        return c;
    }
    static String hexOf(int c) {
        return String.format(Locale.US, "#%02X%02X%02X", Color.red(c), Color.green(c), Color.blue(c));
    }
    float densityScale = 1f;
    float fontScale() { return getResources().getConfiguration().fontScale; }
    /** Button whose label auto-shrinks (API 26+) instead of clipping at
     *  large system font scales; pre-26 falls back to a scaled-down size. */
    class FitButton extends Button {
        FitButton(Context c) { super(c); setMinWidth(0); setMinimumWidth(0);
            setMinHeight(0); setMinimumHeight(0); setIncludeFontPadding(false);
            setMaxLines(2); setEllipsize(null); }
        @Override public void setTextSize(float size) { setTextSize(TypedValue.COMPLEX_UNIT_SP, size); }
        @Override public void setTextSize(int unit, float size) {
            if (unit != TypedValue.COMPLEX_UNIT_SP) { super.setTextSize(unit, size); return; }
            if (Build.VERSION.SDK_INT >= 26) {
                super.setTextSize(unit, size);
                setAutoSizeTextTypeUniformWithConfiguration(9,
                        Math.max(10, (int) Math.ceil(size)), 1, TypedValue.COMPLEX_UNIT_SP);
            } else super.setTextSize(unit, size / Math.max(1f, fontScale() * 0.9f));
        }
    }
    /** Single-line title that deterministically shrinks to fit instead of
     *  clipping/ellipsizing. Android autosize stops at its minimum size,
     *  which at large font scales is still too wide ("Commander" clipped
     *  to "Comman" on Justin's HONOR) — so we measure with Paint at the
     *  max size and scale down by exactly avail/measured (TextFit),
     *  accounting for fontScale (via scaledDensity), letter spacing,
     *  padding, and italic/shadow overhang. Refits on every size change,
     *  so it is correct on any device width/font scale. */
    class FitTextView extends TextView {
        float maxSp = 0, minSp = 0, explicitAvailPx = 0;
        boolean applyingFit = false;
        FitTextView(Context c) { super(c); setSingleLine(true); setEllipsize(null);
            setIncludeFontPadding(false);
            if (Build.VERSION.SDK_INT >= 26)
                setAutoSizeTextTypeWithDefaults(AUTO_SIZE_TEXT_TYPE_NONE);
        }
        void fit(float maxSp, float minSp) {
            this.maxSp = maxSp; this.minSp = minSp;
            setTextSize(TypedValue.COMPLEX_UNIT_SP, maxSp);
            refit(getWidth());
        }
        /** Fit within an explicit available width (px) — for wrap-content
         *  views like the tagline pill, whose own width is not a bound. */
        float fitWithin(float maxSp, float minSp, float availPx) {
            this.maxSp = maxSp; this.minSp = minSp; this.explicitAvailPx = availPx;
            return refit(availPx);
        }
        /** Measure at maxSp and scale down to fit availPx; returns size used. */
        float refit(float availPx) {
            if (maxSp <= 0 || availPx <= 0 || getText() == null
                    || getText().length() == 0) return getTextSize()
                    / getResources().getDisplayMetrics().scaledDensity;
            float scaledDensity = getResources().getDisplayMetrics().scaledDensity;
            float maxPx = maxSp * scaledDensity; // sp -> px incl. fontScale
            Paint p = new Paint(getPaint());
            p.setTextSize(maxPx);
            String s = getText().toString();
            float measured = p.measureText(s);
            // Letter spacing (em) is added per character by TextView but
            // not fully reflected in Paint.measureText — reserve it.
            if (Build.VERSION.SDK_INT >= 21)
                measured += Math.abs(getLetterSpacing()) * maxPx * s.length();
            // Italic slant + shadow glow overhang past the advance width.
            measured += maxPx * 0.16f;
            // Padding is fixed dp (doesn't shrink with text) — reserve it
            // separately so the scaled text + padding still fits exactly.
            float size = TextFit.fittedSizeSp(measured, availPx, maxSp, minSp,
                    getPaddingLeft() + getPaddingRight());
            float curSp = getTextSize() / scaledDensity;
            if (Math.abs(size - curSp) > 0.05f && !applyingFit) {
                applyingFit = true;
                setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
                applyingFit = false;
            }
            return size;
        }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            float avail = explicitAvailPx > 0 ? Math.min(w, explicitAvailPx) : w;
            refit(avail);
        }
        @Override public void setText(CharSequence text, BufferType type) {
            super.setText(text, type);
            if (maxSp > 0 && getWidth() > 0)
                refit(explicitAvailPx > 0
                        ? Math.min(getWidth(), explicitAvailPx) : getWidth());
        }
    }
    /** Fit-to-width title painted with a horizontal color gradient
     *  (hero branding: "Commander" in the user's accent). The shader is
     *  (re)built on size change so it always spans the measured text. */
    class GradientFitTextView extends FitTextView {
        final int from, to;
        GradientFitTextView(Context c, int from, int to) {
            super(c); this.from = from; this.to = to; setTextColor(from);
        }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            refreshShader();
        }
        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            // Autosize may settle after onSizeChanged; rebuild so the
            // gradient spans the final measured text, not a stale size.
            refreshShader();
        }
        void refreshShader() {
            float tw = Math.max(1f, getPaint().measureText(getText().toString()));
            getPaint().setShader(new LinearGradient(0, 0, tw, 0,
                    from, to, Shader.TileMode.CLAMP));
        }
    }
    TextView fitTitle(String str, int sp, int color) {
        FitTextView t = new FitTextView(this); t.setText(str); t.setTextColor(color);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        // Full width of its column so refit() has a real bound (callers in
        // weighted rows override with weight params). Preferred floor is
        // low — deterministic fit keeps shrinking rather than clipping.
        t.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        t.fit(sp, Math.max(10, sp * 0.5f));
        return t;
    }
    // "Smart TV" first + prominent: full network remote (Roku / LG webOS /
    // Fire TV / Android TV / Samsung) with NO IR blaster needed, so phones
    // without a blaster (most Samsung/Pixel) are first-class too. IR types
    // and Smart light coexist unchanged.
    // v7.44: every remote category (Justin: "everything else too") --
    // 52 tiles, searchable from the Add screen filter.
    static final String[] TYPES = {"Smart TV", "TV", "Soundbar", "AC", "Fan", "Air Purifier",
            "Humidifier", "Dehumidifier", "Robot Vacuum", "Fireplace", "Ceiling Fan", "Air Cooler",
            "Diffuser", "Heater", "Light", "Speaker", "Receiver", "Amplifier", "Radio", "CD Player",
            "Cassette", "Turntable", "DVD", "Blu-ray", "VCR", "Cable Box", "Satellite Box", "Streaming",
            "Game Console", "Projector", "Projector Screen", "Monitor", "Camera", "HDMI Switch",
            "Car Stereo", "Bidet", "Massage Chair", "Exercise", "Range Hood", "Kitchen", "Laundry",
            "Refrigerator", "Blinds & Curtains", "Clock", "Toy", "Pool & Spa", "Garage & Gate", "Pet",
            "Aquarium", "Electric Blanket", "Other", "Smart light"};
    static boolean isApplianceType(String t) {
        switch (t) {
            case "Air Purifier": case "Humidifier": case "Dehumidifier": case "Robot Vacuum":
            case "Fireplace": case "Ceiling Fan": case "Air Cooler": case "Diffuser":
            case "Bidet": case "Massage Chair": case "Exercise": case "Range Hood":
            case "Kitchen": case "Laundry": case "Refrigerator": case "Blinds & Curtains":
            case "Clock": case "Toy": case "Pool & Spa": case "Garage & Gate": case "Pet":
            case "Aquarium": case "Electric Blanket": return true;
            default: return false;
        }
    }
    static final Map<String, String> ONLINE_CAT = new LinkedHashMap<>();
    static {
        ONLINE_CAT.put("TV", "TVs"); ONLINE_CAT.put("Soundbar", "SoundBars"); ONLINE_CAT.put("AC", "ACs");
        ONLINE_CAT.put("Fan", "Fans"); ONLINE_CAT.put("Air Purifier", "Air_Purifiers"); ONLINE_CAT.put("Cable Box", "Cable_Boxes"); ONLINE_CAT.put("DVD", "DVD_Players");
        ONLINE_CAT.put("Blu-ray", "Blu-Ray"); ONLINE_CAT.put("Projector", "Projectors");
        ONLINE_CAT.put("Receiver", "Audio_and_Video_Receivers"); ONLINE_CAT.put("Streaming", "Streaming_Devices");
        ONLINE_CAT.put("Light", "LED_Lighting"); ONLINE_CAT.put("Heater", "Heaters"); ONLINE_CAT.put("Speaker", "Speakers");
        // v7.44 new types map to the closest Flipper-IRDB category.
        ONLINE_CAT.put("Humidifier", "Air_Purifiers"); ONLINE_CAT.put("Dehumidifier", "Air_Purifiers");
        ONLINE_CAT.put("Diffuser", "Air_Purifiers"); ONLINE_CAT.put("Robot Vacuum", "Fans");
        ONLINE_CAT.put("Ceiling Fan", "Fans"); ONLINE_CAT.put("Air Cooler", "Fans");
        ONLINE_CAT.put("Range Hood", "Fans"); ONLINE_CAT.put("Fireplace", "Heaters");
        ONLINE_CAT.put("Electric Blanket", "Heaters"); ONLINE_CAT.put("Amplifier", "Audio_and_Video_Receivers");
        ONLINE_CAT.put("Radio", "Audio_and_Video_Receivers"); ONLINE_CAT.put("Car Stereo", "Audio_and_Video_Receivers");
        ONLINE_CAT.put("CD Player", "DVD_Players"); ONLINE_CAT.put("VCR", "DVD_Players");
        ONLINE_CAT.put("Cassette", "DVD_Players"); ONLINE_CAT.put("Turntable", "DVD_Players");
        ONLINE_CAT.put("Game Console", "Streaming_Devices"); ONLINE_CAT.put("Satellite Box", "Cable_Boxes");
        ONLINE_CAT.put("HDMI Switch", "Cable_Boxes"); ONLINE_CAT.put("Projector Screen", "Projectors");
        ONLINE_CAT.put("Monitor", "TVs"); ONLINE_CAT.put("Camera", "Projectors");
        ONLINE_CAT.put("Blinds & Curtains", "LED_Lighting"); ONLINE_CAT.put("Clock", "LED_Lighting");
        ONLINE_CAT.put("Toy", "LED_Lighting"); ONLINE_CAT.put("Aquarium", "LED_Lighting");
        ONLINE_CAT.put("Bidet", "Fans"); ONLINE_CAT.put("Massage Chair", "Fans");
        ONLINE_CAT.put("Exercise", "Fans"); ONLINE_CAT.put("Kitchen", "Fans");
        ONLINE_CAT.put("Laundry", "Fans"); ONLINE_CAT.put("Refrigerator", "Fans");
        ONLINE_CAT.put("Pool & Spa", "Fans"); ONLINE_CAT.put("Garage & Gate", "LED_Lighting");
        ONLINE_CAT.put("Pet", "Fans");
    }

    Runnable backAction = null; // null = home (back exits)
    ConsumerIrManager ir;
    // v7.28 diagnostics: last IR send, shown in the wizard + share sheet
    // so a tester can prove which output/carrier actually transmitted.
    String lastIrDiag = "";
    int lastCarrierUsed = 0;
    // IR database is lazy via IrDb (v7.48) -- never loaded at startup.
    List<JSONObject> saved = new ArrayList<>();
    List<JSONObject> lights = new ArrayList<>(); // saved Govee smart lights
    // User-created rooms (Google Home-style): {id,name,icon,members[]}.
    // Fully renameable, nothing preset; members are "dev:<ccId>"/"light:<ccId>"
    // and a device/light may be in several rooms. selectedRoomId "" = All.
    List<JSONObject> rooms = new ArrayList<>();
    String selectedRoomId = "";
    // Room view: every device/light card shows its own controls
    // expanded by default (separated per device, scrollable);
    // chevron collapses. Session-only, keyed by member key.
    final Set<String> collapsedRoomCards = new HashSet<>();
    final Handler ui = new Handler(Looper.getMainLooper());
    BroadcastReceiver usbReceiver;
    Runnable pendingSearch;
    Toast activeToast;
    final Object goveeLock = new Object(); // serialize UDP 4002 listener use
    final Map<String, Long> cloudLastCmd = new HashMap<>();
    int screenToken = 0; // invalidates light-screen polling on navigation
    // shared segment state (set by addSegmentSection, used by themes)
    int[] segCountRef; int[][] segColorsRef; Runnable segRebuildRef;
    Compat.StrCallback segApplyRef;
    volatile int themeAnimToken = 0; String themeAnimName = "";
    SharedPreferences prefs;
    int acTempF = 72;
    ScrollView currentScroll; // scroll container of the screen now showing
    UsbManager usbManager;
    static final String USB_PERM_ACTION = "com.tookus.irremote.USB_PERMISSION";
    int pendingScrollY = -1;  // restore this Y on the next screen built
    // UI motion (v6.7): push-over screen transitions + subtle entrances.
    // pendingNavDir is set by back affordances; direction is otherwise
    // inferred from home-ness in setContentView. suppressScreenAnim marks
    // same-screen rebuilds (theme/rename/refresh) that must not slide.
    int pendingNavDir = AnimProtocol.DIR_NONE;
    boolean suppressScreenAnim = false, screenAnimRunning = false;
    FrameLayout screenStage; // push-over stage while a transition runs
    boolean wasHomeScreen = true, heroEntrancePending = true;
    // GitHub-release update check (UpdateProtocol): once-per-launch
    // auto-check + manual check from Settings -> Updates.
    boolean autoUpdateScheduled = false;
    volatile boolean updateCheckRunning = false, updateDownloadCancelled = false;
    HttpURLConnection updateDownloadConn;
    TextView updateLastCheckedView; // live Settings row, refreshed in place
    Button updateCheckButton;
    String pendingInstallPath; // APK waiting on unknown-sources permission
    long pendingInstallAt = 0;
    // Home power-state display: smart/network devices show ONLY what
    // the network just answered (1 on / 0 off / -1 checking / -2 no
    // reply) -- never a stored or guessed state. IR/learned remotes
    // have no readback, so they show plain On/Off from the last toggle.
    final Map<String, Integer> powerStateCache = new HashMap<>();
    // Last probe result per member key, shown in Settings > Power
    // state check so a grey/stale card is diagnosable, not a mystery.
    final Map<String, String> powerProbeDebug = new java.util.concurrent.ConcurrentHashMap<>();
    // Last aggressive-wake stage log per smart id/ip, shown in
    // Settings > Power state check (v7.8 Bedroom Roku diagnosis).
    final Map<String, String> wakeDebug = new java.util.concurrent.ConcurrentHashMap<>();
    volatile long powerProbeAt = 0;
    final List<PowerBinding> powerBindings = new ArrayList<>();
    final java.util.concurrent.ExecutorService powerProbePool =
            Executors.newCachedThreadPool();
    volatile int powerProbeGen = 0;
    // LAN keys run serially (v7.16): rapid Vol+/D-pad taps keep
    // their order and never contend on one ADB/SSAP session.
    final java.util.concurrent.ExecutorService lanKeyPool =
            Executors.newSingleThreadExecutor();
    // v7.29 Google Home tab: last local Cast/Matter scan, persisted
    // so the tab still shows the house when opened offline.
    final List<JSONObject> googleHomeDevices = new ArrayList<>();
    volatile boolean googleHomeScanning = false;
    // v7.32 Hubspace (EcoSmart) cloud session: bearer cached in
    // memory only; refresh token encrypted in the secret store.
    volatile String hubspaceBearer = "";
    volatile long hubspaceBearerAt = 0;
    // v7.50 Midea MSmartHome: last state actually read from each
    // humidifier (by LAN device id), one local connection at a
    // time, and a busy guard so taps can't stack sessions. Token/
    // key live only in the encrypted secret store.
    final Map<String, MideaProtocol.State> mideaStates =
            new java.util.concurrent.ConcurrentHashMap<>();
    final java.util.Set<String> mideaBusy =
            java.util.Collections.newSetFromMap(
                    new java.util.concurrent.ConcurrentHashMap<>());
    final Object mideaLocalLock = new Object();
    String lastRouteKey = "";
    long lastRouteToastAt = 0;
    final Runnable powerPeriodic = new Runnable() {
        @Override public void run() {
            if (isFinishing() || isDestroyed()) return;
            if (backAction == null && !powerBindings.isEmpty())
                refreshPowerStates(false);
            ui.postDelayed(this, 30000);
        }
    };
    static final class PowerBinding {
        String key; JSONObject obj; boolean light;
        PowerButton btn; TextView meta; String baseMeta;
        IconView icon; int tint;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ir = (ConsumerIrManager) getSystemService(Context.CONSUMER_IR_SERVICE);
        usbManager = (UsbManager) getSystemService(Context.USB_SERVICE);
        usbReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent intent) {
                if (USB_PERM_ACTION.equals(intent.getAction())) {
                    boolean granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false);
                    toast(granted ? "USB IR dongle ready" : "USB permission denied — dongle can't send");
                }
            }
        };
        try {
            if (Build.VERSION.SDK_INT >= 33)
                registerReceiver(usbReceiver, new IntentFilter(USB_PERM_ACTION), Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(usbReceiver, new IntentFilter(USB_PERM_ACTION));
        } catch (Throwable ignored) {}
        prefs = getSharedPreferences("remotes", MODE_PRIVATE);
        installCrashCapture(); // v7.39/v7.40: also installed in CcApplication
        try { irOutputMode(); } catch (Throwable ignored) {} // heal stale USB pref
        // v7.48: NO code-database load here. The 61 MB / 22,501-remote
        // database parsed whole in onCreate OOM-crashed fresh installs
        // on opening. IrDb loads a small index lazily (background) when
        // brand search first opens; home needs no database at all.
        // Each fresh-install load is guarded so empty prefs can never
        // take the first frame down either.
        try { applySettings(); } catch (Throwable ignored) {}
        try { loadSaved(); } catch (Throwable ignored) {}
        try { loadLights(); } catch (Throwable ignored) {}
        try { loadRooms(); } catch (Throwable ignored) {}
        try { ensureMemberIds(); } catch (Throwable ignored) {}
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    () -> handleBack());
        }
        // Cold start must never die on the first frame (v7.40): if
        // building home throws for any reason, show a minimal
        // fallback with Retry/Report instead of crashing -- and the
        // crash is captured for the report either way.
        try {
            showHome();
        } catch (Throwable t) {
            showColdStartFallback(t);
        }
        try { handleWidgetIntent(getIntent()); } catch (Throwable ignored) {}
        try { scheduleAutoUpdateCheck(); } catch (Throwable ignored) {}
        ui.postDelayed(this::checkPendingCrashReport, 1200);
    }

    /** Minimal screen if home fails to build on cold start: plain
     *  framework views only, so it cannot fail the same way. */
    void showColdStartFallback(Throwable t) {
        try {
            String trace = android.util.Log.getStackTraceString(t);
            if (trace.length() > 4000) trace = trace.substring(0, 4000);
            prefs.edit().putString("pending_crash_report", trace)
                    .putString("pending_crash_version", currentVersionName())
                    .putLong("pending_crash_at", System.currentTimeMillis())
                    .commit();
        } catch (Throwable ignored) {}
        try {
            LinearLayout l = new LinearLayout(this);
            l.setOrientation(LinearLayout.VERTICAL);
            l.setPadding(dp(24), dp(48), dp(24), dp(24));
            TextView title = new TextView(this);
            title.setText("Couch Commander hit a startup problem");
            title.setTextSize(20);
            l.addView(title);
            TextView body = new TextView(this);
            body.setText("Your devices and settings are safe. Tap Retry, "
                    + "or send the report so it can be fixed.");
            body.setTextSize(15);
            l.addView(body);
            Button retry = new Button(this);
            retry.setText("Retry");
            retry.setOnClickListener(v -> {
                try { showHome(); } catch (Throwable t2) {
                    showColdStartFallback(t2);
                }
            });
            l.addView(retry);
            Button report = new Button(this);
            report.setText("Report an issue");
            report.setOnClickListener(v -> reportIssue("Cold start"));
            l.addView(report);
            super.setContentView(l);
        } catch (Throwable ignored) {}
    }

    @Override protected void onResume() {
        super.onResume();
        if (prefs != null) {
            String fail = prefs.getString("install_failure_pending", "");
            if (!fail.isEmpty()) {
                prefs.edit().remove("install_failure_pending").apply();
                AlertDialog d = themedDialog()
                    .setTitle("Update didn't install")
                    .setMessage(fail)
                    .setPositiveButton("OK", null).create();
                d.setOnShowListener(x -> {
                    styleOledDialog(d); styleDialogButtons(d, false);
                });
                d.show();
            }
        }
        if (backAction == null && !powerBindings.isEmpty()) {
            refreshPowerStates(false);
            ui.removeCallbacks(powerPeriodic);
            ui.postDelayed(powerPeriodic, 30000);
        }
        // Back from the unknown-sources settings screen with an update
        // APK already downloaded: offer the install right away (only
        // for a fresh pending install, never a stale surprise).
        if (pendingInstallPath != null && prefs != null
                && System.currentTimeMillis() - pendingInstallAt < 10 * 60 * 1000L
                && (Build.VERSION.SDK_INT < 26
                    || getPackageManager().canRequestPackageInstalls())) {
            final File apk = new File(pendingInstallPath);
            pendingInstallPath = null;
            if (apk.isFile()) {
                AlertDialog dialog = themedDialog()
                    .setTitle("Ready to install")
                    .setMessage("Couch Commander can now install updates. "
                        + "Install the downloaded update?")
                    .setPositiveButton("Install", (d, w) -> installApk(apk))
                    .setNegativeButton("Later", null).create();
                dialog.setOnShowListener(d -> {
                    styleOledDialog(dialog); styleDialogButtons(dialog, false);
                });
                dialog.show();
            }
        }
    }

    @Override protected void onPause() {
        // v7.62: stop the 30s power probe while backgrounded -- it
        // kept waking the network (and holding this Activity) even
        // after leaving the app. onResume restarts it on home.
        ui.removeCallbacks(powerPeriodic);
        super.onPause();
    }

    @Override protected void onDestroy() {
        ui.removeCallbacks(powerPeriodic);
        if (pendingSearch != null) ui.removeCallbacks(pendingSearch);
        if (activeToast != null) activeToast.cancel();
        if (usbReceiver != null) {
            try { unregisterReceiver(usbReceiver); }
            catch (Throwable ignored) {}
            usbReceiver = null;
        }
        powerProbePool.shutdownNow();
        lanKeyPool.shutdownNow();
        super.onDestroy();
    }

    /** v7.62: coalesce search keystrokes -- rebuilding result
     *  cards on every character janked typing on slower phones. */
    void scheduleSearch(final Runnable r) {
        if (pendingSearch != null) ui.removeCallbacks(pendingSearch);
        pendingSearch = r;
        ui.postDelayed(r, 120);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleWidgetIntent(intent);
    }

    /** Widget deep links: tap a widget header/row to land on that
     *  device's pad (or the room-filtered home). */
    void handleWidgetIntent(Intent intent) {
        if (intent == null) return;
        String member = intent.getStringExtra("open_member");
        String roomId = intent.getStringExtra("open_room");
        intent.removeExtra("open_member");
        intent.removeExtra("open_room");
        if (member != null && member.startsWith("dev:")) {
            String id = member.substring(4);
            for (int i = 0; i < saved.size(); i++)
                if (id.equals(saved.get(i).optString("ccId"))) { showPad(i); return; }
        } else if (member != null && member.startsWith("light:")) {
            String id = member.substring(6);
            for (int i = 0; i < lights.size(); i++)
                if (id.equals(lights.get(i).optString("ccId"))) { showLight(i); return; }
        } else if (roomId != null && roomById(roomId) != null) {
            selectedRoomId = roomId;
            persistRooms();
            showHome();
        }
    }

    void handleBack() {
        Runnable b = backAction;
        if (b != null) {
            backAction = null;
            pendingNavDir = AnimProtocol.DIR_BACK;
            b.run();
        } else finish();
    }
    @Override public void onBackPressed() { handleBack(); }

    // ---------- data ----------
    /** Kick off the background index load once; cb runs on UI. */
    void ensureDbIndex(Runnable cb) {
        if (IrDb.indexOrNull() != null) { if (cb != null) cb.run(); return; }
        new Thread(() -> {
            IrDb.loadIndex(getApplicationContext());
            if (cb != null) runOnUiThread(cb);
        }).start();
    }

    /** Materialize entries (background) then start the wizard. */
    void startWizardFromEntries(String type, List<IrDb.Entry> entries) {
        if (entries.isEmpty()) { toast("No code sets to test"); return; }
        toast("Loading code sets\u2026");
        new Thread(() -> {
            List<JSONObject> remotes = IrDb.materialize(
                    getApplicationContext(), entries);
            runOnUiThread(() -> {
                if (remotes.isEmpty())
                    toast("Code database could not be read"
                            + (IrDb.loadError() == null ? ""
                               : " (" + IrDb.loadError() + ")"));
                else startWizard(type, remotes, 0);
            });
        }).start();
    }

    void loadSaved() {
        saved.clear();
        try {
            JSONArray arr = new JSONArray(prefs.getString("saved", "[]"));
            for (int i = 0; i < arr.length(); i++) saved.add(arr.getJSONObject(i));
        } catch (Exception ignored) {}
    }
    void persistSaved() {
        JSONArray arr = new JSONArray();
        for (JSONObject r : saved) arr.put(r);
        prefs.edit().putString("saved", arr.toString()).apply();
        CcWidgets.refreshAll(this); // rename/delete/reorder -> widgets
    }

    // ---------- Settings / theme ----------
    void applySettings() {
        String theme = prefs.getString("theme", "light");
        boolean systemDark = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        // "system" follows the phone's light/dark setting (dark, not OLED);
        // OLED is an explicit choice so true black is never a surprise.
        oledMode = theme.equals("oled");
        darkMode = oledMode || theme.equals("dark") || (theme.equals("system") && systemDark);
        if (oledMode) {
            // True black: OLED pixels switch fully off, saving battery when
            // the screen is left on. Cards/chips stay barely-there dark grey
            // (with a hairline outline, see round()) so controls still read
            // as separate surfaces; accent + red power are unchanged.
            BG = 0xFF000000; CARD = 0xFF0A0A0A; INK = 0xFFFFFFFF; SUB = 0xFFA8AEB8;
            CHIP = 0xFF111111; TINT = 0xFF0A0A0A; GREEN = 0xFF34D399;
        } else if (darkMode) {
            BG = 0xFF0F1115; CARD = 0xFF1C1F26; INK = 0xFFF2F4F8; SUB = 0xFF9AA3B2;
            CHIP = 0xFF262B35; TINT = 0xFF1E2A44; GREEN = 0xFF34D399;
        } else {
            BG = 0xFFF2F3F5; CARD = 0xFFFFFFFF; INK = 0xFF111318; SUB = 0xFF8A8F98;
            CHIP = 0xFFE9EBEF; TINT = 0xFFEAF1FF; GREEN = 0xFF16A34A;
        }
        BLUE = prefs.getInt("accent", ACCENTS[0]) | 0xFF000000;
        TINT = oledMode ? blend(BLUE, BG, 0.20f)
                : darkMode ? blend(BLUE, BG, 0.28f) : blend(BLUE, onAccent(), 0.12f);
        String dens = prefs.getString("density", "comfortable");
        densityScale = dens.equals("compact") ? 0.85f : dens.equals("large") ? 1.15f : 1f;
        haptics = prefs.getBoolean("haptics", true);
        animations = prefs.getBoolean("animations", true);
        pressSound = prefs.getBoolean("sound", false);
        if (Build.VERSION.SDK_INT >= 21) {
            getWindow().setStatusBarColor(BG);
            getWindow().setNavigationBarColor(BG);
        }
        getWindow().setBackgroundDrawable(new ColorDrawable(BG));
        applySystemBarAppearance();
        ui.post(this::applySystemBarAppearance);
        CcWidgets.refreshAll(this); // theme/accent -> follow-app widgets
    }
    void applySystemBarAppearance() {
        try {
            if (Build.VERSION.SDK_INT >= 21) {
                getWindow().setStatusBarColor(BG);
                getWindow().setNavigationBarColor(BG);
            }
            getWindow().setBackgroundDrawable(new ColorDrawable(BG));
            int bgLum = (Color.red(BG) * 299 + Color.green(BG) * 587 + Color.blue(BG) * 114) / 1000;
            boolean darkBg = darkMode || oledMode || bgLum < 128;
            if (Build.VERSION.SDK_INT >= 30) {
                android.view.WindowInsetsController wic = getWindow().getInsetsController();
                if (wic != null) {
                    int mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    wic.setSystemBarsAppearance(darkBg ? 0 : mask, mask);
                }
            }
            // Also keep legacy flags in sync for OEM skins (MagicOS/MIUI/OneUI) that still read them
            View decor = getWindow().getDecorView();
            int flags = decor.getSystemUiVisibility();
            int lightFlags = 0;
            if (Build.VERSION.SDK_INT >= 23)
                lightFlags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26)
                lightFlags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            if (darkBg) flags &= ~lightFlags; else flags |= lightFlags;
            decor.setSystemUiVisibility(flags);
        } catch (Throwable ignored) {}
    }
    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applySystemBarAppearance();
    }
    void setSetting(String key, String val) { prefs.edit().putString(key, val).apply(); applySettings(); rebuildKeepingScroll(this::showSettings); }
    void styleInput(EditText et) { et.setTextColor(INK); et.setHintTextColor(SUB); }

    // ---------- IR ----------
    boolean hasIr() { try { return ir != null && ir.hasIrEmitter(); } catch (Exception e) { return false; } }
    // Standard ConsumerIrManager only; clamp carrier to device ranges, fall back
    // to 38kHz, and trim over-long patterns (API limit: under 2 seconds).
    /** Returns the carrier actually transmitted (after range clamping). */
    int transmitCompat(IrEncoder.Signal sig) throws Exception {
        int carrier = sig.carrierHz > 0 ? sig.carrierHz : 38000;
        try {
            ConsumerIrManager.CarrierFrequencyRange[] ranges = ir.getCarrierFrequencies();
            if (ranges != null && ranges.length > 0) {
                boolean ok = false; int best = carrier; long bestDist = Long.MAX_VALUE;
                for (ConsumerIrManager.CarrierFrequencyRange r : ranges) {
                    if (carrier >= r.getMinFrequency() && carrier <= r.getMaxFrequency()) { ok = true; break; }
                    int cand = carrier < r.getMinFrequency() ? r.getMinFrequency() : r.getMaxFrequency();
                    long d = Math.abs((long) cand - carrier);
                    if (d < bestDist) { bestDist = d; best = cand; }
                }
                if (!ok) carrier = best;
            }
        } catch (Exception ignored) {}
        int[] pattern = sig.pattern;
        long total = 0; for (int v : pattern) total += v;
        if (total > 1900000L) { // trim trailing repeats to fit API limit
            int n = 0; long acc = 0;
            while (n < pattern.length && acc + pattern[n] <= 1900000L) { acc += pattern[n]; n++; }
            if (n > 0 && n % 2 == 0) n--; // end on a mark
            int[] trimmed = new int[Math.max(n, 1)];
            System.arraycopy(pattern, 0, trimmed, 0, trimmed.length);
            pattern = trimmed;
        }
        try { ir.transmit(carrier, pattern); return carrier; }
        catch (Exception e1) {
            if (carrier != 38000) { // manufacturer quirk fallback
                ir.transmit(38000, pattern); return 38000;
            }
            throw e1;
        }
    }
    /** v7.28: one-line effective-output diagnostic for the wizard,
     *  Settings and Share diagnostics. Names the output that will
     *  actually transmit (not just the stored setting) plus the
     *  built-in emitter's carrier ranges when present. */
    String irOutputDiagLine() {
        String mode = irOutputMode();
        String out = DongleProtocol.resolveIrOutput(mode, hasIr(),
                findDongle() != null, ir != null);
        String via;
        switch (out) {
            case "builtin": via = "Built-in IR blaster"; break;
            case "usb": via = "USB IR dongle"; break;
            case "audio1": via = "Audio IR adapter 1"; break;
            case "audio2": via = "Audio IR adapter 2"; break;
            default: via = "NONE (no blaster/dongle found)"; break;
        }
        StringBuilder sb = new StringBuilder("Sending via: ").append(via)
                .append(" (setting: ").append(mode).append(")");
        if (hasIr()) {
            try {
                ConsumerIrManager.CarrierFrequencyRange[] ranges =
                        ir.getCarrierFrequencies();
                if (ranges != null && ranges.length > 0) {
                    sb.append(" • carrier ");
                    for (int i = 0; i < ranges.length; i++) {
                        if (i > 0) sb.append(", ");
                        sb.append(ranges[i].getMinFrequency() / 1000)
                          .append("-")
                          .append(ranges[i].getMaxFrequency() / 1000)
                          .append("kHz");
                    }
                }
            } catch (Exception ignored) {}
        }
        return sb.toString();
    }
    /** v7.28 blaster self-test: Samsung32 Power (addr 7, cmd 2) is the
     *  most widely compatible TV code there is. If a Samsung TV toggles
     *  or another phone's camera sees the LED flash, the blaster path
     *  works and a non-responding TV means wrong code set, not output. */
    void blasterSelfTest() {
        boolean ok = false;
        try {
            ok = sendCode(new JSONArray(
                    Arrays.asList("Samsung32", 7, 2)));
        } catch (Exception ignored) {}
        toast(ok ? "Self-test sent (Samsung Power) via "
                        + irOutputDiagLine().replace("Sending via: ", "")
                        + " — Samsung TV should toggle; or watch the "
                        + "blaster through another phone's camera"
                : "Self-test FAILED to send — " + lastIrDiag);
    }
    /** Route toast (v7.16): say which transport carried the command,
     *  throttled per device+path so holding Vol+ doesn't stack a
     *  toast per tap. Fallbacks always toast (force=true). */
    void toastRoute(JSONObject remote, String function, String path,
            boolean force) {
        String key = remote.optString("ccId") + "|" + path;
        long now = System.currentTimeMillis();
        if (!force && key.equals(lastRouteKey)
                && now - lastRouteToastAt < 4000) return;
        lastRouteKey = key; lastRouteToastAt = now;
        toast(function + " via " + path + " \u2014 "
                + remote.optString("name"));
    }
    void pressFeedback() {
        if (haptics) {
            try {
                Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
                if (v != null) {
                    if (Build.VERSION.SDK_INT >= 26)
                        v.vibrate(VibrationEffect.createOneShot(18,
                                VibrationEffect.DEFAULT_AMPLITUDE));
                    else v.vibrate(18);
                }
            } catch (Exception ignored) {}
        }
        if (pressSound) {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null) am.playSoundEffect(AudioManager.FX_KEY_CLICK, 0.6f);
        }
    }
    boolean send(JSONObject remote, String function) {
        // Power on a linked IR TV: network first since v7.7.
        if ("Power".equals(function) && saved.contains(remote)
                && !"Smart TV".equals(remote.optString("type"))
                && hasNetLink(remote)) {
            linkedPower(remote, null);
            return true;
        }
        // LAN first (v7.16): a known Smart TV (linked IR remote or
        // embedded smart link) with a LAN equivalent for this
        // function gets the command over the network; IR is only
        // the fallback when LAN fails. Functions with no LAN
        // equivalent (Bass/Treble, fan/AC, presets) stay IR-only.
        // Unsaved wizard remotes have no link, so testing a code
        // set still blasts IR exactly as before.
        JSONObject smart = saved.contains(remote)
                && !"Smart TV".equals(remote.optString("type"))
                && hasNetLink(remote) ? linkedSmart(remote) : null;
        String netAction = smart == null
                || smart.optString("ip").isEmpty() ? null
                : SmartTvProtocol.lanAction(
                        smart.optString("platform"), function);
        if (netAction != null && !"power".equals(netAction)) {
            JSONArray code = findButton(remote, function);
            lanKeyPool.execute(() -> {
                String err = null;
                try { smartTvKeyBlocking(smart, netAction); }
                catch (Exception e) { err = e.getMessage(); }
                final String fe = err;
                onUi(() -> {
                    if (fe == null) {
                        pressFeedback();
                        toastRoute(remote, function, "LAN", false);
                    } else if (code != null && sendCode(code, true,
                            remote.optInt("carrierHz", 0))) {
                        toastRoute(remote, function,
                                "IR (LAN didn't answer)", true);
                    } else {
                        toast(function + " failed over LAN"
                                + (code == null
                                        ? " and no IR code in this remote: "
                                        : " and IR: ") + fe);
                    }
                });
            });
            return true;
        }
        JSONArray code = findButton(remote, function);
        boolean ok = code != null && sendCode(code, false,
                remote.optInt("carrierHz", 0));
        if (code == null) { toast("No " + function + " code in this remote"); return false; }
        if (ok && smart != null)
            toastRoute(remote, function, "IR (no LAN key)", false);
        // IR has no readback: a successful Power blast flips the
        // persisted assumed state (shared with widgets via the same
        // widget_state_ pref), so home/pad/room/widget stay in sync.
        if (ok && "Power".equals(function) && saved.contains(remote)
                && !"Smart TV".equals(remote.optString("type"))) {
            String key = devKey(remote);
            boolean now = !irAssumedOn(key);
            prefs.edit().putBoolean("widget_state_" + key, now).apply();
            powerProbeDebug.put(key, "IR: " + (now ? "on" : "off")
                    + " (last Power toggle; no readback)");
            setPowerState(key, now ? 1 : 0);
        }
        return ok;
    }
    /** IR assumed state: last Power toggle, persisted. Default off
     *  until first toggle (matches widget power-off red). */
    boolean irAssumedOn(String key) {
        return prefs != null && prefs.getBoolean("widget_state_" + key, false);
    }
    /** Linked IR device power: network first (Roku PowerOn + WoL,
     *  Fire/Android ADB wake + WoL, LG WoL, Samsung WoL/key, light
     *  on/off), IR blast only if the network path fails or the TV
     *  still isn't on after a verify re-probe. turnOn null = toggle
     *  from the last network answer. */
    void linkedPower(JSONObject remote, Boolean turnOn) {
        // v7.9: a toggle tap must NOT trust the cached card state --
        // stale "On" (TV turned off since) sent PowerOff instead of
        // waking. Probe fresh in bg: confirmed On -> off; Off or no
        // reply -> wake (discrete PowerOn/WoL are harmless if on).
        setPowerState(devKey(remote), -1);
        JSONObject lt = linkTargetLight(remote);
        JSONObject smart = linkedSmart(remote);
        bg(() -> {
            boolean target;
            if (turnOn != null) target = turnOn;
            else if (lt != null) {
                Integer st = probeLightPower(lt, devKey(remote));
                target = !(st != null && st == 1);
            } else if (smart != null) {
                Integer st = probeSmartOn(smart);
                target = !(st != null && st == 1);
            } else target = true;
            final boolean ftarget = target;
            onUi(() -> toast((ftarget ? "Waking " : "Turning off ")
                    + remote.optString("name") + " via LAN…"));
            String err = null;
            try {
                if (lt != null) {
                    final String[] e = {null};
                    final java.util.concurrent.CountDownLatch latch =
                            new java.util.concurrent.CountDownLatch(1);
                    smartSend(lt, "power", ftarget ? 1 : 0, 0, 0, err2 -> {
                        e[0] = err2; latch.countDown();
                    });
                    latch.await(8, java.util.concurrent.TimeUnit.SECONDS);
                    if (e[0] != null) throw new Exception(e[0]);
                } else if (smart != null && !smart.optString("ip").isEmpty()) {
                    smartTvPowerBlocking(smart, !ftarget);
                } else throw new Exception("no network link");
            } catch (Exception e) { err = e.getMessage(); }
            final String fe = err;
            onUi(() -> {
                if (fe != null) {
                    // Network failed: IR fallback (works in-room), and
                    // only now -- every network attempt above is already
                    // persisted in the power diagnostics log (v7.12).
                    if (smart != null) appendPowerLog(smart,
                            "Network power " + (ftarget ? "ON" : "OFF")
                            + " failed (" + fe + ") -> IR fallback blast");
                    JSONArray code = findButton(remote, "Power");
                    boolean blasted = code != null && sendCode(code, false,
                            remote.optInt("carrierHz", 0));
                    toast(blasted ? "LAN didn't answer — Power via IR to "
                            + remote.optString("name")
                            : "Power: " + fe);
                }
                ui.postDelayed(() -> refreshPowerStates(false), 2500);
                if (ftarget && fe == null) {
                    // Verify: if still not on, one IR blast as backup.
                    ui.postDelayed(() -> {
                        Integer st = powerStateCache.get(devKey(remote));
                        if (st == null || st != 1) {
                            JSONArray code = findButton(remote, "Power");
                            if (code != null && sendCode(code, false,
                                        remote.optInt("carrierHz", 0))) {
                                toast("Still waking — Power via IR to "
                                        + remote.optString("name"));
                                ui.postDelayed(() -> refreshPowerStates(false), 2500);
                            }
                        }
                    }, 6000);
                }
            });
        });
    }
    boolean sendCode(JSONArray code) { return sendCode(code, false, 0); }
    boolean sendCode(JSONArray code, boolean quiet) {
        return sendCode(code, quiet, 0);
    }
    /** quiet: suppress failure toasts when a fallback will report.
     *  carrierHz > 0 overrides the protocol's native carrier (v7.28
     *  carrier-variant code sets). Every attempt updates lastIrDiag. */
    boolean sendCode(JSONArray code, boolean quiet, int carrierHz) {
        String desc = code.optString(0) + " addr=" + code.optLong(1)
                + " cmd=" + code.optLong(2);
        try {
            IrEncoder.Signal sig;
            if ("RAW".equals(code.optString(0))) {
                JSONArray d = code.getJSONArray(2); int[] data = new int[d.length()];
                for (int i = 0; i < d.length(); i++) data[i] = d.getInt(i);
                sig = IrEncoder.raw(code.optInt(1, 38000), data);
            } else {
                sig = IrEncoder.encode(code.optString(0), code.optLong(1), code.optLong(2));
            }
            if (sig == null) {
                lastIrDiag = desc + " -- unsupported code format";
                if (!quiet) toast("Unsupported code format");
                return false;
            }
            sig = IrEncoder.withCarrier(sig, carrierHz);
            long totalUs = 0; for (int v : sig.pattern) totalUs += v;
            lastCarrierUsed = 0;
            transmitAny(sig);
            lastIrDiag = desc + " carrier="
                    + (lastCarrierUsed > 0 ? lastCarrierUsed : sig.carrierHz)
                    + "Hz pattern=" + sig.pattern.length + " marks/"
                    + (totalUs / 1000) + "ms via "
                    + irOutputDiagLine().replace("Sending via: ", "")
                    + " -- sent OK";
            if (haptics) {
                try {
                    Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
                    if (v != null) {
                        if (Build.VERSION.SDK_INT >= 26)
                            v.vibrate(VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE));
                        else v.vibrate(18);
                    }
                } catch (Exception ignored) {}
            }
            if (pressSound) {
                AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                if (am != null) am.playSoundEffect(AudioManager.FX_KEY_CLICK, 0.6f);
            }
            return true;
        } catch (Exception e) {
            lastIrDiag = desc + " -- FAILED: " + e.getMessage()
                    + " (" + irOutputDiagLine() + ")";
            if (!quiet) toast("IR send failed: " + e.getMessage());
            return false;
        }
    }

    static String norm(String s) { return s.toLowerCase(Locale.US).replaceAll("[^a-z0-9]", ""); }
    static final Map<String, String[]> ALIASES = new LinkedHashMap<>();
    static {
        ALIASES.put("Power", new String[]{"power", "powertoggle", "onoff", "poweronoff", "standby", "onstandby", "powa", "poweron"});
        ALIASES.put("Vol+", new String[]{"volup", "volumeup", "vol", "volume", "up"}); // up only as fallback handled below
        ALIASES.put("Vol-", new String[]{"voldn", "voldown", "volumedown", "vdown", "down"});
        ALIASES.put("Mute", new String[]{"mute"});
        ALIASES.put("Input", new String[]{"input", "source", "tvvideo", "inputsource"});
        ALIASES.put("Ch+", new String[]{"chnext", "chup", "channelup", "progup", "prup"});
        ALIASES.put("Ch-", new String[]{"chprev", "chdn", "chdown", "channeldown", "progdown", "prdown"});
        ALIASES.put("Up", new String[]{"up", "directionup", "navup", "arrowup", "cursorup"});
        ALIASES.put("Down", new String[]{"down", "directiondown", "navdn", "navdown", "arrowdown", "cursordown"});
        ALIASES.put("Left", new String[]{"left", "directionleft", "navleft", "arrowleft"});
        ALIASES.put("Right", new String[]{"right", "directionright", "navright", "arrowright"});
        ALIASES.put("OK", new String[]{"ok", "enter", "select", "confirm"});
        ALIASES.put("Back", new String[]{"back", "return", "exit", "prev"});
        ALIASES.put("Menu", new String[]{"menu", "setup", "settings", "home"});
        ALIASES.put("Home", new String[]{"home", "menu"});
        ALIASES.put("Play", new String[]{"play", "playpause"});
        ALIASES.put("Pause", new String[]{"pause", "playpause"});
        ALIASES.put("Stop", new String[]{"stop"});
        ALIASES.put("Next", new String[]{"next", "skipnext", "ff", "fastforward"});
        ALIASES.put("Prev", new String[]{"prev", "previous", "skipprev", "rew", "rewind"});
        ALIASES.put("Bass+", new String[]{"bassup", "bass", "subwooferup", "subup", "swup"});
        ALIASES.put("Bass-", new String[]{"bassdn", "bassdown", "subwooferdown", "subdown", "swdown"});
        ALIASES.put("Treble+", new String[]{"trebleup", "treble"});
        ALIASES.put("Treble-", new String[]{"trebledn", "trebledown"});
        ALIASES.put("Temp+", new String[]{"temp", "tempup", "temperatureup", "up"});
        ALIASES.put("Temp-", new String[]{"temp", "tempdn", "tempdown", "temperaturedown", "down"});
        ALIASES.put("Mode", new String[]{"mode"});
        ALIASES.put("Fan Speed", new String[]{"fan", "fanspeed", "windspeed", "speed"});
        ALIASES.put("Swing", new String[]{"swing", "oscillate", "udwindmode", "lrwindmode"});
        ALIASES.put("Timer", new String[]{"timer", "sleep"});
        ALIASES.put("Speed", new String[]{"speed", "fanspeed", "windspeed"});
        ALIASES.put("Oscillate", new String[]{"oscillate", "swing", "rotate"});
        ALIASES.put("EQ", new String[]{"eq", "soundmode", "sound", "audio", "surround"});
        ALIASES.put("Info", new String[]{"info", "display"});
        ALIASES.put("Guide", new String[]{"guide", "epg"});
        ALIASES.put("Auto", new String[]{"auto", "automode", "fan_auto", "fanauto"});
        ALIASES.put("Purify", new String[]{"purify", "purifyair", "plasma", "ion", "ionizer", "anion", "sterilise", "sterilize"});
        ALIASES.put("Turbo", new String[]{"turbo", "boost", "max"});
        ALIASES.put("Sleep", new String[]{"sleep", "night", "nightmode", "moon"});
        ALIASES.put("Ion", new String[]{"ion", "ionizer", "ion_generator", "anion", "plasma", "purify"});
        ALIASES.put("Plasma", new String[]{"plasma", "ion", "purify"});
        ALIASES.put("Night", new String[]{"night", "nightmode", "sleep", "moon"});
        ALIASES.put("Display", new String[]{"display", "brightness", "light", "mood_light"});
        ALIASES.put("Lock", new String[]{"lock", "childlock"});
        ALIASES.put("Filter", new String[]{"filter", "filter_reset", "filterreset"});
    }
    JSONArray findButton(JSONObject remote, String function) {
        JSONObject btns = remote.optJSONObject("buttons");
        if (btns == null) return null;
        // exact-ish normalized match on function name first
        String want = norm(function);
        Iterator<String> it = btns.keys();
        while (it.hasNext()) { String k = it.next(); if (norm(k).equals(want)) return btns.optJSONArray(k); }
        if (function.length() == 1
                && Character.isDigit(function.charAt(0))) {
            String[] digitNames = {function, "digit" + function,
                    "num" + function, "key" + function};
            for (String dn : digitNames) {
                it = btns.keys();
                while (it.hasNext()) { String k = it.next();
                    if (norm(k).equals(dn)) return btns.optJSONArray(k); }
            }
        }
        String[] aliases = ALIASES.get(function);
        if (aliases != null) for (String a : aliases) {
            // for Vol+/Temp+ the bare "up"/"temp" alias is ambiguous; only accept if no real Vol code exists (handled by order)
            it = btns.keys();
            while (it.hasNext()) { String k = it.next(); if (norm(k).equals(a)) {
                if ((function.equals("Vol+") || function.equals("Vol-")) && (a.equals("up") || a.equals("down"))
                        && hasAny(btns, "volup", "voldn", "volumeup", "volumedown")) continue;
                return btns.optJSONArray(k);
            } }
        }
        // contains match
        it = btns.keys();
        while (it.hasNext()) { String k = it.next(); if (norm(k).contains(want) && want.length() > 2) return btns.optJSONArray(k); }
        return null;
    }
    boolean hasAny(JSONObject btns, String... names) {
        Iterator<String> it = btns.keys();
        while (it.hasNext()) { String nk = norm(it.next()); for (String n : names) if (nk.equals(n)) return true; }
        return false;
    }
    boolean hasFunction(JSONObject r, String f) { return findButton(r, f) != null; }

    // ---------- UI helpers (MagicOS style) ----------
    int dp(int v) { return (int) (v * densityScale * getResources().getDisplayMetrics().density); }
    /** Density-independent size ignoring the button-size setting (for fit-to-screen grids). */
    int dpRaw(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
    /** Transparent background with only a subtle accent ripple while
     *  pressed (API 21+; pressed-state tint before that). */
    Drawable pressRipple() {
        int ripple = (accentInk() & 0x00FFFFFF) | 0x2E000000;
        if (Build.VERSION.SDK_INT >= 21) {
            GradientDrawable mask = new GradientDrawable();
            mask.setColor(Color.WHITE); mask.setCornerRadius(dpRaw(18));
            return new RippleDrawable(ColorStateList.valueOf(ripple), null, mask);
        }
        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(ripple); pressed.setCornerRadius(dpRaw(18));
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, pressed);
        states.addState(new int[]{}, new ColorDrawable(Color.TRANSPARENT));
        return states;
    }
    /** setLetterSpacing is API 21+. */
    static void letterSpacing(TextView t, float v) {
        if (Build.VERSION.SDK_INT >= 21) t.setLetterSpacing(v);
    }
    /** SeekBar tint lists are API 21+; stock look before that. */
    static void tintSeek(SeekBar bar, int progress, int thumb) {
        if (Build.VERSION.SDK_INT >= 21) {
            bar.setProgressTintList(ColorStateList.valueOf(progress));
            if (thumb != 0) bar.setThumbTintList(ColorStateList.valueOf(thumb));
        }
    }
    GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(radiusDp));
        // On true black, near-black cards/chips need a hairline edge or
        // they vanish into the background.
        if (oledMode && (color == CARD || color == CHIP || color == TINT))
            g.setStroke(Math.max(1, dpRaw(1)), 0xFF2A2A2A);
        return g;
    }
    /** Let children draw past their layout bounds (lifted drag card's
     *  outline + shadow, rotated hero icon). Without this, Android clips
     *  a scaled card to its parent's bounds and the left/right outline
     *  is sliced off even though screen padding has room for it. */
    static void unclip(ViewGroup g) {
        g.setClipChildren(false);
        g.setClipToPadding(false);
    }
    LinearLayout root() {
        // NOTE: navigating must NOT stop a playing theme. Govee segment
        // themes revert ~a minute after frames stop, so the stream is
        // owned by ThemeKeepAliveService / the theme thread until the
        // user explicitly stops it or changes the light.
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL); l.setBackgroundColor(BG);
        unclip(l);
        int wDp = (int) (getResources().getDisplayMetrics().widthPixels
                / getResources().getDisplayMetrics().density);
        // Tablet/foldable: cap content width. Minimum 20dp side padding
        // even in compact button-size mode, so a lifted (1.03x) card's
        // full outline + shadow always fits inside the screen edge.
        int side = wDp > 680 ? dp(20 + (wDp - 680) / 2)
                : Math.max(dp(20), dpRaw(20));
        l.setPadding(side, dp(18), side, dp(24));
        return l;
    }
    // ---------- Polished zero-dependency Pull-to-Refresh (v7.54) ----------
    private boolean ptrRefreshing = false;
    private View wrapPullToRefresh(final ScrollView sc) {
        final FrameLayout wrap = new FrameLayout(this);
        wrap.setBackgroundColor(BG);
        wrap.setFitsSystemWindows(true);
        unclip(wrap);
        wrap.addView(sc, new FrameLayout.LayoutParams(-1, -1));

        // Floating pill indicator styled with current theme/accent
        final LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(16), dp(9), dp(18), dp(9));
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(CARD);
        pillBg.setCornerRadius(dp(99));
        pillBg.setStroke(dp(1), CHIP);
        pill.setBackground(pillBg);
        if (Build.VERSION.SDK_INT >= 21) pill.setElevation(dp(8));

        final FrameLayout iconSlot = new FrameLayout(this);
        final TextView glyph = new TextView(this);
        glyph.setText("\u2193");
        glyph.setTextSize(16);
        glyph.setTextColor(BLUE);
        glyph.setTypeface(null, Typeface.BOLD);
        glyph.setGravity(Gravity.CENTER);
        iconSlot.addView(glyph, new FrameLayout.LayoutParams(dp(20), dp(20)));

        final ProgressBar spinner = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
        spinner.setIndeterminate(true);
        if (Build.VERSION.SDK_INT >= 21) {
            spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(BLUE));
        } else if (spinner.getIndeterminateDrawable() != null) {
            spinner.getIndeterminateDrawable().setColorFilter(BLUE, android.graphics.PorterDuff.Mode.SRC_IN);
        }
        spinner.setVisibility(View.GONE);
        iconSlot.addView(spinner, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        pill.addView(iconSlot, new LinearLayout.LayoutParams(dp(20), dp(20)));

        final TextView label = new TextView(this);
        label.setText("Pull to refresh");
        label.setTextSize(13.5f);
        label.setTextColor(INK);
        label.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams lpLbl = new LinearLayout.LayoutParams(-2, -2);
        lpLbl.leftMargin = dp(9);
        pill.addView(label, lpLbl);

        FrameLayout.LayoutParams pillLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        pillLp.topMargin = dp(12);
        pill.setTranslationY(-dp(76));
        pill.setAlpha(0f);
        pill.setScaleX(0.88f);
        pill.setScaleY(0.88f);
        wrap.addView(pill, pillLp);

        final int slop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        final float threshold = dp(68);
        final float maxDrag = dp(112);
        final float holdY = dp(8);
        final float hiddenY = -dp(76);
        final float[] startX = new float[1];
        final float[] startY = new float[1];
        final boolean[] dragging = new boolean[1];
        final boolean[] armed = new boolean[1];
        final int[] activeGen = new int[1];

        final Runnable hidePill = () -> {
            long dur = animations ? 240 : 0;
            pill.animate().translationY(hiddenY).alpha(0f).scaleX(0.88f).scaleY(0.88f)
                    .setDuration(dur)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator())
                    .withEndAction(() -> {
                        spinner.setVisibility(View.GONE);
                        glyph.setVisibility(View.VISIBLE);
                        glyph.setText("\u2193");
                        glyph.setTextColor(BLUE);
                        glyph.setRotation(0f);
                        label.setText("Pull to refresh");
                        label.setTextColor(INK);
                    }).start();
            sc.animate().translationY(0f).setDuration(dur)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        };

        final Runnable triggerRefresh = () -> {
            if (ptrRefreshing) return;
            ptrRefreshing = true;
            final int myGen = ++activeGen[0];
            glyph.setVisibility(View.GONE);
            spinner.setVisibility(View.VISIBLE);
            label.setText("Checking devices\u2026");
            label.setTextColor(INK);
            long dur = animations ? 200 : 0;
            pill.animate().translationY(holdY).alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(dur)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            sc.animate().translationY(dp(50)).setDuration(dur)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();

            final boolean[] finished = new boolean[1];
            final Compat.StrCallback complete = (summary) -> {
                if (finished[0] || myGen != activeGen[0]) return;
                finished[0] = true;
                ptrRefreshing = false;
                spinner.setVisibility(View.GONE);
                glyph.setVisibility(View.VISIBLE);
                glyph.setRotation(0f);
                glyph.setText("\u2713");
                glyph.setTextColor(GREEN);
                label.setText(summary == null || summary.isEmpty() ? "Up to date" : summary);
                label.setTextColor(GREEN);
                ui.postDelayed(() -> {
                    if (myGen == activeGen[0]) hidePill.run();
                }, 950);
            };
            // Safety cap so indicator never spins forever if a device hangs
            ui.postDelayed(() -> complete.accept("Check complete"), 7500);
            refreshPowerStates(true, complete);
        };

        sc.setOnTouchListener((v, ev) -> {
            if (ptrRefreshing) return false;
            int action = ev.getActionMasked();
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                startX[0] = ev.getRawX();
                startY[0] = ev.getRawY();
                dragging[0] = false;
                armed[0] = false;
            } else if (action == android.view.MotionEvent.ACTION_MOVE) {
                float dx = ev.getRawX() - startX[0];
                float dy = ev.getRawY() - startY[0];
                if (!dragging[0]) {
                    if (sc.getScrollY() == 0 && dy > slop && dy > Math.abs(dx) * 1.4f) {
                        dragging[0] = true;
                        startY[0] = ev.getRawY();
                        dy = 0;
                    } else {
                        return false;
                    }
                }
                if (dy < 0) {
                    dragging[0] = false;
                    armed[0] = false;
                    pill.setTranslationY(hiddenY);
                    pill.setAlpha(0f);
                    sc.setTranslationY(0f);
                    return false;
                }
                float pull = Math.min(maxDrag, (float) (maxDrag * (1.0 - Math.exp(-dy / (maxDrag * 1.7)))));
                float p = Math.min(1f, pull / threshold);
                pill.animate().cancel();
                sc.animate().cancel();
                pill.setTranslationY(hiddenY + pull * 1.25f);
                pill.setAlpha(Math.min(1f, p * 1.15f));
                float scale = 0.88f + 0.12f * p;
                pill.setScaleX(scale);
                pill.setScaleY(scale);
                sc.setTranslationY(pull * 0.58f);

                boolean nowArmed = pull >= threshold;
                if (nowArmed != armed[0]) {
                    armed[0] = nowArmed;
                    try {
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    } catch (Throwable ignored) {}
                    if (animations) {
                        glyph.animate().rotation(nowArmed ? 180f : 0f).setDuration(150).start();
                    } else {
                        glyph.setRotation(nowArmed ? 180f : 0f);
                    }
                    label.setText(nowArmed ? "Release to refresh" : "Pull to refresh");
                    label.setTextColor(nowArmed ? BLUE : INK);
                }
                return true;
            } else if (action == android.view.MotionEvent.ACTION_UP
                    || action == android.view.MotionEvent.ACTION_CANCEL) {
                if (dragging[0]) {
                    boolean fire = armed[0] && action == android.view.MotionEvent.ACTION_UP;
                    dragging[0] = false;
                    armed[0] = false;
                    if (fire) {
                        triggerRefresh.run();
                    } else {
                        hidePill.run();
                    }
                    return true;
                }
            }
            return false;
        });

        return wrap;
    }

    ScrollView scroll(View v) { ScrollView s = new ScrollView(this); s.setBackgroundColor(BG);
        unclip(s);
        s.setFillViewport(true);
        v.setLayoutParams(new ScrollView.LayoutParams(-1, -2));
        s.addView(v);
        currentScroll = s;
        if (pendingScrollY > 0) {
            // Same-screen refresh (rename, theme change, ...): put the user
            // back where they were instead of jumping to the top. Restore
            // after first layout so the content height is known (scrollTo
            // would clamp to 0 before measure).
            final int y = pendingScrollY; pendingScrollY = -1;
            s.getViewTreeObserver().addOnGlobalLayoutListener(
                    new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
                public void onGlobalLayout() {
                    s.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                    s.scrollTo(0, y);
                }
            });
        }
        return s; }
    /** Run a same-screen rebuild (showHome/showSettings/...) keeping scroll Y. */
    void rebuildKeepingScroll(Runnable rebuild) {
        pendingScrollY = currentScroll != null ? currentScroll.getScrollY() : -1;
        boolean prev = suppressScreenAnim;
        suppressScreenAnim = true; // same-screen refresh: never slide
        try { rebuild.run(); } finally { suppressScreenAnim = prev; }
    }
    Runnable keepingScroll(Runnable r) { return () -> rebuildKeepingScroll(r); }
    // ---------- UI motion (v6.7) ----------
    // Tasteful, performant, battery-free: 200-300ms decelerate push-over
    // screen transitions (single activity, so view-level), capped list
    // stagger, press feedback, dialog fade/scale. No infinite animations.
    // Gated by Settings -> Feedback -> Animations AND the system animator
    // duration scale (0 = reduced motion, everything instant again).
    float animatorScale() {
        try {
            return Settings.Global.getFloat(getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        } catch (Exception e) { return 1f; }
    }
    boolean animEnabled() {
        return AnimProtocol.enabled(animations, animatorScale());
    }
    static final DecelerateInterpolator DECEL = new DecelerateInterpolator(1.6f);

    /** Every screen in this single-activity app arrives here, so this is
     *  the one place that animates navigation: forward pushes the new
     *  screen in from the right over a parallax-drifting old screen,
     *  back reverses it, home-to-home (room switch) fades/rises.
     *  Same-screen rebuilds (suppressScreenAnim) swap instantly. */
    @Override public void setContentView(View view) {
        ViewGroup content = findViewById(android.R.id.content);
        View old = content != null && content.getChildCount() > 0
                ? content.getChildAt(0) : null;
        boolean refresh = suppressScreenAnim;
        int requested = pendingNavDir;
        pendingNavDir = AnimProtocol.DIR_NONE;
        boolean isHome = backAction == null;
        int dir = AnimProtocol.resolveDirection(requested, wasHomeScreen, isHome);
        wasHomeScreen = isHome;
        int width = getResources().getDisplayMetrics().widthPixels;
        if (old == null || old == view || screenAnimRunning
                || !AnimProtocol.shouldAnimateScreen(animEnabled(), refresh,
                        old != null, width)) {
            // Rapid navigation mid-transition: cancel the stage cleanly
            // so its end action can't clobber this newer screen.
            if (screenStage != null) {
                for (int i = 0; i < screenStage.getChildCount(); i++)
                    screenStage.getChildAt(i).animate().cancel();
                screenStage = null;
                screenAnimRunning = false;
            }
            super.setContentView(view);
            return;
        }
        // Push-over: stack old + new in a frame, slide new in while old
        // drifts opposite at parallax rate, then settle on the new view
        // alone. Old view stops taking touches immediately.
        screenAnimRunning = true;
        old.animate().cancel();
        view.animate().cancel();
        if (old.getParent() instanceof ViewGroup)
            ((ViewGroup) old.getParent()).removeView(old);
        FrameLayout stage = new FrameLayout(this);
        screenStage = stage;
        stage.setBackgroundColor(BG);
        unclip(stage);
        old.setEnabled(false);
        stage.addView(old, new FrameLayout.LayoutParams(-1, -1));
        stage.addView(view, new FrameLayout.LayoutParams(-1, -1));
        // Transparent input blocker for the 260ms transition: prevents
        // double-tap navigation and taps on the exposed old screen.
        View blocker = new View(this);
        blocker.setClickable(true);
        blocker.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        stage.addView(blocker, new FrameLayout.LayoutParams(-1, -1));
        super.setContentView(stage);
        if (dir == AnimProtocol.DIR_NONE) {
            // Room switch / home-to-home: gentle fade + rise, no slide.
            view.setAlpha(0f);
            view.setTranslationY(dpRaw(14));
            view.animate().alpha(1f).translationY(0f)
                    .setDuration(AnimProtocol.ENTER_MS).setInterpolator(DECEL)
                    .withEndAction(() -> settleScreen(stage, view)).start();
            old.animate().alpha(0f).setDuration(AnimProtocol.ENTER_MS)
                    .setInterpolator(DECEL).start();
        } else {
            view.setTranslationX(AnimProtocol.enterOffsetX(dir, width));
            // Hairline shadow edge on the incoming screen (API 21+).
            if (Build.VERSION.SDK_INT >= 21) view.setElevation(dpRaw(8));
            view.animate().translationX(0f)
                    .setDuration(AnimProtocol.SCREEN_MS).setInterpolator(DECEL)
                    .withEndAction(() -> settleScreen(stage, view)).start();
            old.animate().translationX(AnimProtocol.exitOffsetX(dir, width))
                    .alpha(0.55f)
                    .setDuration(AnimProtocol.SCREEN_MS).setInterpolator(DECEL)
                    .start();
        }
    }
    void settleScreen(FrameLayout stage, View view) {
        if (screenStage != stage) return; // superseded by a newer screen
        screenStage = null;
        screenAnimRunning = false;
        view.setAlpha(1f);
        view.setTranslationX(0f);
        view.setTranslationY(0f);
        if (Build.VERSION.SDK_INT >= 21) view.setElevation(0f);
        if (view.getParent() instanceof ViewGroup)
            ((ViewGroup) view.getParent()).removeView(view);
        super.setContentView(view);
    }

    /** Subtle entrance for a list item: fade + small rise, staggered by
     *  position (capped). Skipped on same-screen refreshes so renames /
     *  theme changes don't replay the cascade. */
    void enterItem(View v, int index) {
        if (!animEnabled() || suppressScreenAnim) return;
        v.setAlpha(0f);
        v.setTranslationY(dpRaw(14));
        v.animate().alpha(1f).translationY(0f)
                .setStartDelay(AnimProtocol.staggerDelayMs(index))
                .setDuration(AnimProtocol.ENTER_MS).setInterpolator(DECEL)
                .withEndAction(() -> { v.setAlpha(1f); v.setTranslationY(0f); })
                .start();
    }

    /** Press feedback: quick scale dip while touched, spring back on
     *  release. Returns false from the touch listener so clicks,
     *  long-presses and scrolling behave exactly as before. */
    void pressFeedback(View v, float scale) {
        v.setOnTouchListener((view, e) -> {
            if (animEnabled()) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN)
                    view.animate().scaleX(scale).scaleY(scale)
                            .setDuration(AnimProtocol.PRESS_MS)
                            .setInterpolator(DECEL).start();
                else if (a == MotionEvent.ACTION_UP
                        || a == MotionEvent.ACTION_CANCEL)
                    view.animate().scaleX(1f).scaleY(1f)
                            .setDuration(AnimProtocol.PRESS_MS)
                            .setInterpolator(DECEL).start();
            }
            return false;
        });
    }


    // ---------- Hold-and-drag reorder (home device + light lists) ----------
    // Press and hold a card: it lifts (scale/shadow/accent edge + haptic),
    // then drag up/down — neighbours animate aside, edge auto-scrolls,
    // drop persists the new order immediately. Hold and release WITHOUT
    // dragging opens the options menu (rename / move up / move down /
    // delete), so that path — and TalkBack long-press — still work.
    // A quick tap opens the pad and a swipe scrolls, as before: the lift
    // only starts if the finger stays put for ~320ms (before the system
    // long-press fires, which we then suppress), and the power button is
    // a child view so its taps never reach the card's touch listener.
    class DragState {
        View card; LinearLayout container; List<View> cards; List<?> data;
        Runnable persist; Runnable options;
        // Filtered (room) lists: drop reorders visible slots in the global
        // list instead of moving within `data` directly.
        Compat.PairCallback dropHandler;
        int from, target; float downRawY, lastRawY, scrollComp, maxAbsDy;
        float[] centers; float slot;
        boolean dragging, suppressMenu, dead;
        Runnable liftTimer, scrollTick;
    }
    DragState activeDrag;

    void attachDragReorder(View card, LinearLayout container, List<View> cards,
                           List<?> data, int idx, Runnable persist, Runnable options) {
        attachDragReorder(card, container, cards, data, idx, persist, options, null);
    }
    void attachDragReorder(View card, LinearLayout container, List<View> cards,
                           List<?> data, int idx, Runnable persist, Runnable options,
                           Compat.PairCallback dropHandler) {
        card.setLongClickable(true);
        card.setOnLongClickListener(v -> {
            // Our lift already claimed this hold — don't pop the menu.
            if (activeDrag != null && activeDrag.card == v && activeDrag.suppressMenu)
                return true;
            if (haptics) v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            options.run();
            return true;
        });
        card.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    if (activeDrag != null) return false;
                    DragState s = new DragState();
                    s.card = v; s.container = container; s.cards = cards;
                    s.data = data; s.persist = persist; s.options = options; s.dropHandler = dropHandler;
                    s.from = s.target = idx;
                    s.downRawY = s.lastRawY = e.getRawY();
                    s.liftTimer = () -> liftDrag(s);
                    activeDrag = s;
                    ui.postDelayed(s.liftTimer, 320);
                    if (animEnabled())
                        v.animate().scaleX(AnimProtocol.CARD_PRESS_SCALE)
                                .scaleY(AnimProtocol.CARD_PRESS_SCALE)
                                .setDuration(AnimProtocol.PRESS_MS)
                                .setInterpolator(DECEL).start();
                    return false; // tap / scroll / system long-press proceed
                }
                case MotionEvent.ACTION_MOVE: {
                    DragState s = activeDrag;
                    if (s == null || s.card != v || s.dead) return false;
                    s.lastRawY = e.getRawY();
                    s.maxAbsDy = Math.max(s.maxAbsDy, Math.abs(e.getRawY() - s.downRawY));
                    if (!s.dragging) {
                        if (s.maxAbsDy > dpRaw(10)) { // it's a scroll, not a hold
                            ui.removeCallbacks(s.liftTimer); s.dead = true; activeDrag = null;
                            v.animate().scaleX(1f).scaleY(1f)
                                    .setDuration(AnimProtocol.PRESS_MS).start();
                        }
                        return false;
                    }
                    updateDrag(s);
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    DragState s = activeDrag;
                    if (s == null || s.card != v) return false;
                    ui.removeCallbacks(s.liftTimer);
                    if (!s.dragging) { // tap: click fires, undo press dip
                        activeDrag = null;
                        v.animate().scaleX(1f).scaleY(1f)
                                .setDuration(AnimProtocol.PRESS_MS).start();
                        return false;
                    }
                    finishDrag(s, false);
                    return true; // swallow the click after a drag/menu hold
                }
                case MotionEvent.ACTION_CANCEL: {
                    DragState s = activeDrag;
                    if (s == null || s.card != v) return false;
                    ui.removeCallbacks(s.liftTimer);
                    if (s.dragging) { finishDrag(s, true); return true; }
                    activeDrag = null;
                    v.animate().scaleX(1f).scaleY(1f)
                            .setDuration(AnimProtocol.PRESS_MS).start();
                    return false;
                }
                default: return false;
            }
        });
    }

    void liftDrag(DragState s) {
        if (activeDrag != s || s.dead) return;
        s.dragging = true; s.suppressMenu = true;
        // Unclip every ancestor: the 1.03x lift expands the card past its
        // layout bounds, and any clipping ancestor slices the outline's
        // left/right edges off (Justin's screenshot, v5.4).
        for (android.view.ViewParent p = s.card.getParent(); p instanceof ViewGroup;
                p = ((ViewGroup) p).getParent())
            unclip((ViewGroup) p);
        if (haptics) s.card.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        if (s.card.getParent() != null)
            s.card.getParent().requestDisallowInterceptTouchEvent(true);
        s.centers = new float[s.cards.size()];
        for (int i = 0; i < s.cards.size(); i++) {
            View c = s.cards.get(i);
            s.centers[i] = c.getTop() + c.getHeight() / 2f;
        }
        ViewGroup.LayoutParams lp = s.card.getLayoutParams();
        int margin = lp instanceof ViewGroup.MarginLayoutParams
                ? ((ViewGroup.MarginLayoutParams) lp).topMargin : 0;
        s.slot = s.card.getHeight() + margin;
        GradientDrawable lifted = round(CARD, 22);
        lifted.setStroke(Math.max(2, dpRaw(2)), BLUE);
        s.card.setBackground(lifted);
        if (Build.VERSION.SDK_INT >= 21) s.card.setElevation(dpRaw(14));
        s.card.animate().scaleX(1.03f).scaleY(1.03f).setDuration(140).start();
        // Edge auto-scroll while the finger is held near the viewport edge.
        s.scrollTick = () -> {
            if (activeDrag != s || !s.dragging) return;
            if (currentScroll != null) {
                int[] loc = new int[2];
                currentScroll.getLocationOnScreen(loc);
                int step = ReorderProtocol.autoScrollStep(s.lastRawY, loc[1],
                        loc[1] + currentScroll.getHeight(), dpRaw(76), dpRaw(14));
                if (step != 0) {
                    int before = currentScroll.getScrollY();
                    currentScroll.scrollBy(0, step);
                    int actual = currentScroll.getScrollY() - before;
                    if (actual != 0) { s.scrollComp += actual; updateDrag(s); }
                }
            }
            ui.postDelayed(s.scrollTick, 16);
        };
        ui.postDelayed(s.scrollTick, 16);
    }

    void updateDrag(DragState s) {
        float dy = (s.lastRawY - s.downRawY) + s.scrollComp;
        // Keep the card's centre within the list (half a slot past either end).
        float minDy = s.centers[0] - s.slot / 2f - s.centers[s.from];
        float maxDy = s.centers[s.centers.length - 1] + s.slot / 2f - s.centers[s.from];
        dy = Math.max(minDy, Math.min(maxDy, dy));
        s.card.setTranslationY(dy);
        int target = ReorderProtocol.targetIndex(s.centers, s.from, s.centers[s.from] + dy);
        if (target != s.target) {
            s.target = target;
            if (haptics) s.card.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            for (int i = 0; i < s.cards.size(); i++) {
                if (i == s.from) continue;
                s.cards.get(i).animate()
                        .translationY(ReorderProtocol.offsetFor(i, s.from, target, s.slot))
                        .setDuration(150).start();
            }
        }
    }

    void finishDrag(DragState s, boolean cancelled) {
        s.dragging = false;
        if (s.scrollTick != null) ui.removeCallbacks(s.scrollTick);
        if (s.card.getParent() != null)
            s.card.getParent().requestDisallowInterceptTouchEvent(false);
        boolean moved = s.maxAbsDy > dpRaw(8);
        activeDrag = null;
        boolean reordered = false;
        if (!cancelled && moved && s.target != s.from) {
            if (s.dropHandler != null) { s.dropHandler.accept(s.from, s.target); reordered = true; }
            else reordered = ReorderProtocol.moveTo(s.data, s.from, s.target) >= 0;
        }
        if (reordered) {
            s.persist.run();
            if (haptics) s.card.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            s.card.announceForAccessibility("Moved to position " + (s.target + 1)
                    + " of " + s.cards.size());
            rebuildKeepingScroll(this::showHome); // fresh indices everywhere
            return;
        }
        // Settle back: no move (hold-release), dragged home, or cancelled.
        s.card.animate().translationY(0f).scaleX(1f).scaleY(1f).setDuration(160)
                .withEndAction(() -> {
                    // Unless the same card was grabbed again mid-settle.
                    if (activeDrag == null || activeDrag.card != s.card
                            || !activeDrag.dragging) {
                        if (Build.VERSION.SDK_INT >= 21) s.card.setElevation(0f);
                        s.card.setBackground(round(CARD, 22));
                    }
                }).start();
        for (int i = 0; i < s.cards.size(); i++)
            if (i != s.from) s.cards.get(i).animate().translationY(0f).setDuration(160).start();
        if (!cancelled && !moved) s.options.run(); // hold + release = menu
    }
    /** In-place container rebuild: restore scroll Y after relayout, in case
     *  removing the tapped (focused) button makes Android refocus/scroll. */
    void keepScrollDuring(Runnable body) {
        final ScrollView sv = currentScroll;
        final int y = sv != null ? sv.getScrollY() : 0;
        body.run();
        if (sv != null && y > 0) sv.post(() -> { if (sv == currentScroll) sv.scrollTo(0, y); });
    }
    TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(sp * (densityScale < 1 ? 0.94f : densityScale > 1 ? 1.06f : 1f)); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    Button btn(String label, int bg, int fg, int radius) {
        Button b = new FitButton(this); b.setText(label); b.setTextColor(fg); b.setTextSize(16);
        b.setAllCaps(false); b.setBackground(round(bg, radius));
        b.setContentDescription(label);
        b.setMinHeight(dp(48));
        b.setPadding(dp(6), dp(8), dp(6), dp(8));
        pressFeedback(b, AnimProtocol.PRESS_SCALE);
        return b;
    }
    LinearLayout.LayoutParams lp(int w, int h, int mt) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(mt); return p;
    }
    LinearLayout row() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL); return l; }
    void toast(String s) {
        if (activeToast != null) activeToast.cancel();
        Toast t = Toast.makeText(this, s, Toast.LENGTH_SHORT);
        activeToast = t;
        // Top placement: bottom toasts covered the + Add device button.
        t.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, dp(96));
        t.show();
    }
    View header(String title, Runnable back) {
        LinearLayout h = row(); h.setGravity(Gravity.CENTER_VERTICAL);
        if (back != null) {
            IconView b = new IconView(this, "back", INK, Color.TRANSPARENT, 99, null);
            b.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
            b.setContentDescription("Back");
            b.setOnClickListener(v -> { pendingNavDir = AnimProtocol.DIR_BACK; back.run(); }); h.addView(b);
        }
        TextView ht = fitTitle(title, 26, INK);
        ht.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        h.addView(ht);
        return h;
    }

    // ---------- Home ----------
    /** Hero branding header: big buddy icon + stacked oversized title.
     *  "Couch" in ink, "Commander" in an accent gradient with a soft accent
     *  glow, tagline pill under — colors follow the user's accent/theme.
     *  Sizes derive from screen width and each line is Paint-measured and
     *  deterministically scaled to fit (TextFit) — no clipping on any
     *  device width or font scale. */
    View homeHeader() {
        int accent = accentInk();
        int accentHi = blend(accent, Color.WHITE, darkMode ? 0.45f : 0.30f);
        int glow = (accent & 0x00FFFFFF) | (darkMode ? 0x66000000 : 0x38000000);
        LinearLayout head = row(); head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, dpRaw(2), 0, dpRaw(4));

        // Buddy: flat app icon, prominent, rounded, accent ring, slight tilt.
        FrameLayout buddyWrap = new FrameLayout(this);
        GradientDrawable ring = new GradientDrawable();
        ring.setColor(TINT); ring.setCornerRadius(dpRaw(24));
        ring.setStroke(dpRaw(2), accent);
        buddyWrap.setBackground(ring);
        buddyWrap.setPadding(dpRaw(3), dpRaw(3), dpRaw(3), dpRaw(3));
        buddyWrap.setRotation(-3f);
        buddyWrap.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        ImageView buddy = new ImageView(this);
        int iconId = getResources().getIdentifier("ic_launcher", "mipmap", getPackageName());
        if (iconId != 0) buddy.setImageResource(iconId);
        buddy.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (Build.VERSION.SDK_INT >= 21) {
            buddy.setClipToOutline(true);
            buddy.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dpRaw(20));
                }
            });
        }
        buddyWrap.addView(buddy, new FrameLayout.LayoutParams(-1, -1));
        // Universal fit: buddy/gear/title sizes derive from the actual
        // screen width (dp), then each title line is Paint-measured and
        // scaled to the exact space between buddy and gear — no clipping
        // on narrow screens or large font scales.
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        int screenDp = (int) (dm.widthPixels / dm.density);
        int buddyDp = TextFit.buddyDp(screenDp);
        buddyWrap.setLayoutParams(new LinearLayout.LayoutParams(dpRaw(buddyDp), dpRaw(buddyDp)));
        head.addView(buddyWrap);
        float titleAvailPx = TextFit.heroTitleAvailDp(screenDp, densityScale) * dm.density;
        float heroMaxSp = TextFit.heroTitleMaxSp(titleAvailPx / dm.density);

        // Stacked display title + tagline pill.
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dpRaw(12), 0, dpRaw(2), 0);
        titles.setContentDescription("Couch Commander — Universal Remote");
        Typeface display = Typeface.create("sans-serif-black", Typeface.BOLD_ITALIC);
        // Fit "Commander" (the wide line) first, then set "Couch" to the
        // same size so the stacked logo stays matched at any width.
        GradientFitTextView commander = new GradientFitTextView(this, accent, accentHi);
        commander.setText("Commander"); commander.setTypeface(display);
        letterSpacing(commander, 0.005f); commander.setLineSpacing(0, 0.92f);
        commander.setShadowLayer(dpRaw(10), 0, dpRaw(2), glow);
        float heroSp = commander.fitWithin(heroMaxSp, 18, titleAvailPx);
        FitTextView couch = new FitTextView(this);
        couch.setText("Couch"); couch.setTextColor(INK); couch.setTypeface(display);
        letterSpacing(couch, 0.01f); couch.setLineSpacing(0, 0.92f);
        couch.setShadowLayer(dpRaw(7), 0, dpRaw(2), glow);
        couch.fitWithin(heroSp, 18, titleAvailPx);
        couch.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        titles.addView(couch);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.topMargin = -dpRaw(6);
        titles.addView(commander, cp);
        FitTextView tag = new FitTextView(this);
        tag.setText("UNIVERSAL REMOTE"); tag.setTextColor(accent);
        tag.setTypeface(Typeface.DEFAULT_BOLD); letterSpacing(tag, 0.12f);
        tag.setBackground(round(TINT, 99));
        tag.setPadding(dpRaw(8), dpRaw(4), dpRaw(8), dpRaw(4));
        tag.fitWithin(11, 7, titleAvailPx);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
        tp.topMargin = dpRaw(7);
        titles.addView(tag, tp);
        titles.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(titles);

        IconView gear = new IconView(this, "gear", INK, Color.TRANSPARENT, 99, null);
        gear.iconScale = 0.36f; // proper gear, a touch larger than default icons
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(
                dpRaw(TextFit.GEAR_DP), dpRaw(TextFit.GEAR_DP));
        gp.gravity = Gravity.TOP; gp.topMargin = dpRaw(2);
        gear.setLayoutParams(gp);
        gear.setContentDescription("Settings");
        gear.setOnClickListener(v -> showSettings());
        head.addView(gear);
        if (heroEntrancePending) {
            heroEntrancePending = false;
            if (animEnabled() && !suppressScreenAnim) {
                buddyWrap.setAlpha(0f);
                buddyWrap.setScaleX(0.85f); buddyWrap.setScaleY(0.85f);
                buddyWrap.setRotation(-9f);
                titles.setAlpha(0f); titles.setTranslationY(dpRaw(10));
                gear.setAlpha(0f);
                head.post(() -> {
                    buddyWrap.animate().alpha(1f).scaleX(1f).scaleY(1f)
                            .rotation(-3f).setDuration(AnimProtocol.ENTER_MS)
                            .setInterpolator(DECEL).start();
                    titles.animate().alpha(1f).translationY(0f)
                            .setStartDelay(AnimProtocol.staggerDelayMs(1))
                            .setDuration(AnimProtocol.ENTER_MS)
                            .setInterpolator(DECEL).start();
                    gear.animate().alpha(1f)
                            .setStartDelay(AnimProtocol.staggerDelayMs(2))
                            .setDuration(AnimProtocol.ENTER_MS)
                            .setInterpolator(DECEL).start();
                });
            }
        }
        return head;
    }
    // ---------- Rooms (user-created, Google Home-style) ----------
    void loadRooms() {
        rooms.clear();
        try {
            JSONArray arr = new JSONArray(prefs.getString("rooms", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject r = arr.optJSONObject(i);
                if (r != null && !r.optString("id").isEmpty()) rooms.add(r);
            }
        } catch (Exception ignored) {}
        selectedRoomId = prefs.getString("selected_room", "");
        if (roomById(selectedRoomId) == null) selectedRoomId = "";
    }
    void persistRooms() {
        JSONArray arr = new JSONArray();
        for (JSONObject r : rooms) arr.put(r);
        prefs.edit().putString("rooms", arr.toString())
                .putString("selected_room", selectedRoomId).apply();
        CcWidgets.refreshAll(this);
    }
    JSONObject roomById(String id) {
        if (id == null || id.isEmpty()) return null;
        for (JSONObject r : rooms) if (id.equals(r.optString("id"))) return r;
        return null;
    }
    JSONObject selectedRoom() { return roomById(selectedRoomId); }
    /** Every saved device/light gets a stable id so rooms can reference it
     *  across renames/reorders. Assigned once, then persisted. */
    void ensureMemberIds() {
        boolean changedDev = false, changedLight = false;
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (JSONObject r : saved) {
            String id = r.optString("ccId");
            if (id.isEmpty() || !seen.add("dev:" + id)) {
                id = java.util.UUID.randomUUID().toString();
                try { r.put("ccId", id); } catch (Exception ignored) {}
                seen.add("dev:" + id); changedDev = true;
            }
        }
        for (JSONObject r : lights) {
            String id = r.optString("ccId");
            if (id.isEmpty() || !seen.add("light:" + id)) {
                id = java.util.UUID.randomUUID().toString();
                try { r.put("ccId", id); } catch (Exception ignored) {}
                seen.add("light:" + id); changedLight = true;
            }
        }
        if (changedDev) persistSaved();
        if (changedLight) persistLights();
        pruneRoomMembers();
    }
    String devKey(JSONObject r) { return RoomsProtocol.memberKey("dev", r.optString("ccId")); }
    String lightKey(JSONObject r) { return RoomsProtocol.memberKey("light", r.optString("ccId")); }

    // ---------- Network link (v7.6): IR device <-> Smart TV/light ----------
    // An IR TV (Livingroom TCL, Lucas's Insignia...) can link to its
    // network counterpart: controls stay IR, but home power state is
    // fetched from the network only. Link forms, in priority order:
    //  netLink {kind:"dev"|"light", ccId, name, platform, ip, smartId}
    //    -> an existing saved Smart TV / smart light (snapshot fields
    //       keep probing working if that card is later deleted)
    //  smart {id, platform, ip...} embedded by Link smart TV/streaming.
    JSONObject netLink(JSONObject r) {
        return r == null ? null : r.optJSONObject("netLink");
    }
    boolean hasNetLink(JSONObject r) {
        if (r == null || "Smart TV".equals(r.optString("type"))) return false;
        JSONObject nl = netLink(r);
        if (nl != null && !nl.optString("ccId").isEmpty()) return true;
        JSONObject sm = r.optJSONObject("smart");
        return sm != null && !sm.optString("ip").isEmpty();
    }
    JSONObject linkTargetDev(JSONObject r) {
        JSONObject nl = netLink(r);
        if (nl == null || !"dev".equals(nl.optString("kind"))) return null;
        for (JSONObject d : saved)
            if (nl.optString("ccId").equals(d.optString("ccId"))) return d;
        return null;
    }
    JSONObject linkTargetLight(JSONObject r) {
        JSONObject nl = netLink(r);
        if (nl == null || !"light".equals(nl.optString("kind"))) return null;
        for (JSONObject d : lights)
            if (nl.optString("ccId").equals(d.optString("ccId"))) return d;
        return null;
    }
    /** Smart object to probe/control for a linked IR device. */
    JSONObject linkedSmart(JSONObject r) {
        JSONObject t = linkTargetDev(r);
        if (t != null && t.optJSONObject("smart") != null)
            return t.optJSONObject("smart");
        JSONObject nl = netLink(r);
        if (nl != null && !nl.optString("ip").isEmpty()) {
            try {
                JSONObject sm = new JSONObject();
                sm.put("id", nl.optString("smartId"));
                sm.put("platform", nl.optString("platform"));
                sm.put("ip", nl.optString("ip"));
                sm.put("mac", nl.optString("mac"));
                return sm;
            } catch (Exception ignored) {}
        }
        return r == null ? null : r.optJSONObject("smart");
    }
    String linkLabel(JSONObject r) {
        JSONObject t = linkTargetDev(r);
        if (t != null) return t.optString("name");
        JSONObject lt = linkTargetLight(r);
        if (lt != null) return lt.optString("name");
        JSONObject nl = netLink(r);
        if (nl != null && !nl.optString("name").isEmpty())
            return nl.optString("name");
        JSONObject sm = r == null ? null : r.optJSONObject("smart");
        if (sm != null && !sm.optString("ip").isEmpty())
            return LinkProtocol.platformLabel(sm.optString("platform"));
        return "";
    }
    String linkTargetKey(JSONObject r) {
        JSONObject t = linkTargetDev(r);
        if (t != null) return devKey(t);
        JSONObject lt = linkTargetLight(r);
        if (lt != null) return lightKey(lt);
        return null;
    }
    List<String> roomNamesOf(String memberKey) {
        List<String> out = new ArrayList<>();
        for (JSONObject room : rooms)
            if (roomMembers(room).contains(memberKey))
                out.add(room.optString("name"));
        return out;
    }
    /** Existing Smart TVs/lights scored as link candidates, best first.
     *  Rows: {score, kind, index, reasons}. */
    List<Object[]> linkCandidates(JSONObject r) {
        List<Object[]> out = new ArrayList<>();
        List<String> myRooms = roomNamesOf(devKey(r));
        for (int i = 0; i < saved.size(); i++) {
            JSONObject d = saved.get(i);
            if (d == r || !"Smart TV".equals(d.optString("type"))) continue;
            JSONObject sm = d.optJSONObject("smart");
            List<String> why = new ArrayList<>();
            int sc = LinkProtocol.score(r.optString("name"),
                    r.optString("brand"), r.optString("model"),
                    r.optString("type"), myRooms, d.optString("name"),
                    d.optString("brand"),
                    sm == null ? "" : sm.optString("platform"), false,
                    roomNamesOf(devKey(d)), why);
            out.add(new Object[]{sc, "dev", i, String.join(", ", why)});
        }
        for (int i = 0; i < lights.size(); i++) {
            JSONObject d = lights.get(i);
            List<String> why = new ArrayList<>();
            int sc = LinkProtocol.score(r.optString("name"),
                    r.optString("brand"), r.optString("model"),
                    r.optString("type"), myRooms, d.optString("name"),
                    d.optString("brand"), "", true,
                    roomNamesOf(lightKey(d)), why);
            out.add(new Object[]{sc, "light", i, String.join(", ", why)});
        }
        Collections.sort(out, (x, y) -> (Integer) y[0] - (Integer) x[0]);
        return out;
    }
    void setNetLink(JSONObject r, String kind, JSONObject target) {
        try {
            JSONObject nl = new JSONObject();
            nl.put("kind", kind);
            nl.put("ccId", target.optString("ccId"));
            nl.put("name", target.optString("name"));
            JSONObject sm = target.optJSONObject("smart");
            if (sm != null) {
                nl.put("platform", sm.optString("platform"));
                nl.put("ip", sm.optString("ip"));
                nl.put("smartId", sm.optString("id"));
                nl.put("mac", sm.optString("mac"));
            } else if ("light".equals(kind)) {
                nl.put("platform", target.optString("brand"));
                nl.put("ip", target.optString("ip"));
            }
            r.put("netLink", nl);
        } catch (Exception ignored) {}
        persistSaved();
    }
    void clearNetLink(JSONObject r) {
        r.remove("netLink");
        r.remove("smart");
        persistSaved();
    }
    java.util.Set<String> existingMemberKeys() {
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (JSONObject r : saved) keys.add(devKey(r));
        for (JSONObject r : lights) keys.add(lightKey(r));
        return keys;
    }
    List<String> roomMembers(JSONObject room) {
        List<String> out = new ArrayList<>();
        JSONArray arr = room == null ? null : room.optJSONArray("members");
        if (arr != null) for (int i = 0; i < arr.length(); i++)
            out.add(arr.optString(i));
        return RoomsProtocol.cleanMembers(out);
    }
    void setRoomMembers(JSONObject room, List<String> members) {
        JSONArray arr = new JSONArray();
        for (String m : RoomsProtocol.cleanMembers(members)) arr.put(m);
        try { room.put("members", arr); } catch (Exception ignored) {}
    }
    /** Drop members whose device/light was deleted; persist if changed. */
    void pruneRoomMembers() {
        java.util.Set<String> existing = existingMemberKeys();
        boolean changed = false;
        for (JSONObject room : rooms) {
            List<String> before = roomMembers(room);
            List<String> after = RoomsProtocol.pruneMembers(before, existing);
            if (!before.equals(after)) { setRoomMembers(room, after); changed = true; }
        }
        if (changed) persistRooms();
    }
    List<Integer> roomDeviceIndices(JSONObject room) {
        List<String> keys = new ArrayList<>();
        for (JSONObject r : saved) keys.add(devKey(r));
        return RoomsProtocol.visibleIndices(keys, roomMembers(room));
    }
    List<Integer> roomLightIndices(JSONObject room) {
        List<String> keys = new ArrayList<>();
        for (JSONObject r : lights) keys.add(lightKey(r));
        return RoomsProtocol.visibleIndices(keys, roomMembers(room));
    }
    List<Integer> allIndices(int size) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < size; i++) out.add(i);
        return out;
    }
    void reorderVisibleDevices(List<Integer> visible, int from, int to) {
        List<JSONObject> out = RoomsProtocol.reorderVisibleSlots(saved, visible, from, to);
        if (out != null) { saved.clear(); saved.addAll(out); persistSaved(); }
    }
    void reorderVisibleLights(List<Integer> visible, int from, int to) {
        List<JSONObject> out = RoomsProtocol.reorderVisibleSlots(lights, visible, from, to);
        if (out != null) { lights.clear(); lights.addAll(out); persistLights(); }
    }
    /** Move up/down honoring the selected room: swap with the visible
     *  neighbour, not a hidden device. Returns false at the edge. */
    boolean moveInView(List<JSONObject> list, int idx, int delta, boolean isLight) {
        JSONObject room = selectedRoom();
        if (room == null) return BackupProtocol.move(list, idx, delta) >= 0;
        List<Integer> vis = isLight ? roomLightIndices(room) : roomDeviceIndices(room);
        int pos = vis.indexOf(idx);
        if (pos < 0) return BackupProtocol.move(list, idx, delta) >= 0;
        int to = pos + delta;
        if (to < 0 || to >= vis.size()) return false;
        Collections.swap(list, vis.get(pos), vis.get(to));
        return true;
    }
    void selectRoom(String id) {
        selectedRoomId = id == null ? "" : id;
        persistRooms();
        showHome();
    }

    GradientDrawable chipBg(boolean selected) {
        GradientDrawable g = round(selected ? BLUE : CARD, 99);
        if (!selected)
            g.setStroke(Math.max(1, dpRaw(1)),
                    oledMode ? 0xFF2A2A2A : darkMode ? 0xFF333A47 : 0xFFD8DCE3);
        return g;
    }
    /** Room selector row under the hero: All + user rooms + Add room.
     *  Horizontal scroll; tap selects, hold opens room options. */
    View roomSelector() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout head = row(); head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(text("Rooms", 17, INK, true));
        TextView hint = text(rooms.isEmpty()
                ? "  •  group devices by room"
                : "  •  tap a room, hold to edit", 13, SUB, false);
        head.addView(hint);
        wrap.addView(head, lp(-1, -2, 20));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipChildren(true); hs.setClipToPadding(true);
        hs.setHorizontalFadingEdgeEnabled(true);
        LinearLayout chips = row(); chips.setClipChildren(true);
        chips.setPadding(dpRaw(2), dpRaw(8), dpRaw(2), dpRaw(8));
        chips.addView(roomChip(null));
        for (JSONObject room : rooms) chips.addView(roomChip(room));
        // Add-room chip
        LinearLayout add = row(); add.setGravity(Gravity.CENTER_VERTICAL);
        add.setBackground(chipBg(false));
        add.setPadding(dp(14), dp(10), dp(16), dp(10));
        TextView plus = text("+  Add room", 15, accentInk(), true);
        add.addView(plus);
        add.setContentDescription("Add room");
        pressFeedback(add, AnimProtocol.PRESS_SCALE);
        add.setOnClickListener(v -> showRoomEditor(-1, null));
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-2, -2);
        ap.leftMargin = dp(10); add.setLayoutParams(ap);
        chips.addView(add);
        hs.addView(chips);
        wrap.addView(hs, lp(-1, -2, 2));
        return wrap;
    }
    View roomChip(JSONObject room) {
        boolean isAll = room == null;
        boolean selected = isAll ? selectedRoomId.isEmpty()
                : room.optString("id").equals(selectedRoomId);
        String name = isAll ? "All" : room.optString("name");
        int count = isAll ? saved.size() + lights.size()
                : roomDeviceIndices(room).size() + roomLightIndices(room).size();
        LinearLayout chip = row(); chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setBackground(chipBg(selected));
        chip.setPadding(dp(10), dp(8), dp(16), dp(8));
        IconView icon = new IconView(this,
                isAll ? "home" : RoomsProtocol.validIcon(room.optString("icon")),
                selected ? onAccent() : accentInk(), Color.TRANSPARENT, 99, null);
        icon.setLayoutParams(new LinearLayout.LayoutParams(dp(34), dp(34)));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        chip.addView(icon);
        LinearLayout mid = new LinearLayout(this); mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(dp(6), 0, 0, 0);
        TextView nm = text(name, 15, selected ? onAccent() : INK, true);
        nm.setSingleLine(true);
        nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nm.setMaxWidth(dp(150));
        mid.addView(nm);
        mid.addView(text(count + (count == 1 ? " device" : " devices"), 12,
                selected ? onAccent() : SUB, false));
        chip.addView(mid);
        chip.setContentDescription(isAll ? "All devices"
                : name + " room, " + count + " devices. Hold for room options.");
        pressFeedback(chip, AnimProtocol.PRESS_SCALE);
        chip.setOnClickListener(v -> selectRoom(isAll ? "" : room.optString("id")));
        if (!isAll) chip.setOnLongClickListener(v -> {
            if (haptics) v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            roomOptions(room);
            return true;
        });
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
        if (!isAll || true) cp.leftMargin = isAll ? 0 : dp(10);
        chip.setLayoutParams(cp);
        return chip;
    }
    void roomOptions(JSONObject room) {
        int idx = rooms.indexOf(room);
        if (idx < 0) return;
        String[] labels = {"Edit room", "Move left", "Move right", "Power room…", "Delete room"};
        ArrayAdapter<String> options = new ArrayAdapter<String>(this,
                android.R.layout.simple_list_item_1, labels) {
            @Override public View getView(int pos, View convert, ViewGroup parent) {
                TextView rowv = (TextView) super.getView(pos, convert, parent);
                rowv.setTextColor(pos == 4 ? RED : INK); rowv.setTextSize(17);
                return rowv;
            }
        };
        AlertDialog dialog = themedDialog().setTitle(room.optString("name"))
            .setAdapter(options, (d, w) -> {
                if (w == 0) showRoomEditor(idx, null);
                else if (w == 1 || w == 2) {
                    if (BackupProtocol.move(rooms, idx, w == 1 ? -1 : 1) < 0)
                        toast(w == 1 ? "Already first" : "Already last");
                    else persistRooms();
                    rebuildKeepingScroll(this::showHome);
                }
                else if (w == 3) confirmRoomPower(room);
                else confirmDeleteRoom(room);
            }).create();
        dialog.setOnShowListener(d -> styleOledDialog(dialog));
        dialog.show();
    }
    void confirmDeleteRoom(JSONObject room) {
        String name = room.optString("name");
        AlertDialog dialog = themedDialog().setTitle("Delete room?")
            .setMessage("Remove the \"" + name + "\" room? Its devices and "
                    + "lights stay saved — only the grouping goes away.")
            .setPositiveButton("Delete room", (d, w) -> {
                rooms.remove(room);
                if (room.optString("id").equals(selectedRoomId)) selectedRoomId = "";
                persistRooms();
                toast("Deleted room " + name);
                showHome();
            })
            .setNegativeButton("Cancel", null).create();
        dialog.setOnShowListener(d -> { styleOledDialog(dialog); styleDialogButtons(dialog, true); });
        dialog.show();
    }

    /** Create/edit a room: custom name (generic suggestions optional),
     *  icon picker, device/light checklist. Devices may be in many rooms. */
    void showRoomEditor(int roomIdx, String initialMemberKey) {
        final JSONObject existing = roomIdx >= 0 && roomIdx < rooms.size()
                ? rooms.get(roomIdx) : null;
        backAction = this::showHome;
        LinearLayout l = root();
        l.addView(header(existing == null ? "Add room" : "Edit room", this::showHome));
        l.addView(text("Name it anything you like — suggestions are just starting points. "
                + "A device can be in more than one room.", 14, SUB, false), lp(-1, -2, 6));
        EditText nameEt = new EditText(this); styleInput(nameEt);
        nameEt.setHint("Room name");
        nameEt.setSingleLine(true);
        nameEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        nameEt.setTextSize(18);
        nameEt.setBackground(round(CARD, 16));
        nameEt.setPadding(dp(18), dp(16), dp(18), dp(16));
        if (existing != null) nameEt.setText(existing.optString("name"));
        l.addView(nameEt, lp(-1, -2, 18));
        final String[] chosenIcon = {existing != null
                ? RoomsProtocol.validIcon(existing.optString("icon")) : "sofa"};
        final java.util.Set<String> chosen = new java.util.LinkedHashSet<>(
                existing != null ? roomMembers(existing) : new ArrayList<>());
        if (initialMemberKey != null && RoomsProtocol.isMemberKey(initialMemberKey))
            chosen.add(initialMemberKey);
        // Generic suggestion chips (optional; never preset/personal)
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false); unclip(hs);
        LinearLayout sug = row(); unclip(sug);
        sug.setPadding(dpRaw(2), dpRaw(6), dpRaw(2), dpRaw(6));
        final Runnable[] refreshIcons = new Runnable[1];
        for (String suggestion : RoomsProtocol.SUGGESTED_NAMES) {
            Button b = btn(suggestion, CHIP, INK, 99); b.setTextSize(14);
            b.setPadding(dp(14), dp(8), dp(14), dp(8));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, dp(44));
            bp.leftMargin = dp(8); b.setLayoutParams(bp);
            b.setOnClickListener(v -> {
                nameEt.setText(suggestion);
                nameEt.setSelection(suggestion.length());
                chosenIcon[0] = RoomsProtocol.suggestIcon(suggestion);
                if (refreshIcons[0] != null) refreshIcons[0].run();
            });
            sug.addView(b);
        }
        hs.addView(sug);
        l.addView(hs, lp(-1, -2, 6));
        // Icon picker: two rows of four, selected = accent
        l.addView(text("Icon", 15, SUB, true), lp(-1, -2, 14));
        LinearLayout iconBox = new LinearLayout(this);
        iconBox.setOrientation(LinearLayout.VERTICAL);
        l.addView(iconBox, lp(-1, -2, 8));
        refreshIcons[0] = () -> {
            iconBox.removeAllViews();
            for (int start = 0; start < RoomsProtocol.ICONS.length; start += 4) {
                LinearLayout r = row();
                for (int i = start; i < Math.min(start + 4, RoomsProtocol.ICONS.length); i++) {
                    final String kind = RoomsProtocol.ICONS[i];
                    boolean sel = kind.equals(chosenIcon[0]);
                    LinearLayout cell = new LinearLayout(this);
                    cell.setOrientation(LinearLayout.VERTICAL);
                    cell.setGravity(Gravity.CENTER);
                    cell.setBackground(chipBg(sel));
                    cell.setPadding(dp(4), dp(10), dp(4), dp(10));
                    IconView iv = new IconView(this, kind,
                            sel ? onAccent() : accentInk(), Color.TRANSPARENT, 99, null);
                    iv.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
                    iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    cell.addView(iv);
                    TextView lb = text(RoomsProtocol.ICON_LABELS[i], 12,
                            sel ? onAccent() : SUB, sel);
                    lb.setGravity(Gravity.CENTER);
                    cell.addView(lb);
                    cell.setContentDescription(RoomsProtocol.ICON_LABELS[i] + " icon"
                            + (sel ? ", selected" : ""));
                    cell.setOnClickListener(v -> { chosenIcon[0] = kind; refreshIcons[0].run(); });
                    LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1);
                    if (i > start) cp.leftMargin = dp(8);
                    cell.setLayoutParams(cp);
                    r.addView(cell);
                }
                iconBox.addView(r, lp(-1, -2, start == 0 ? 0 : 8));
            }
        };
        refreshIcons[0].run();
        // Device + light checklist
        l.addView(text("In this room", 15, SUB, true), lp(-1, -2, 20));
        if (saved.isEmpty() && lights.isEmpty())
            l.addView(text("No devices yet — add devices first, then put them in rooms. "
                    + "You can still save the room now.", 14, SUB, false), lp(-1, -2, 8));
        for (JSONObject r : saved)
            l.addView(memberCheckRow(devKey(r), typeKind(r.optString("type")),
                    r.optString("name"),
                    ("Smart TV".equals(r.optString("type")) ? "Smart TV" : r.optString("type"))
                            + "  •  " + r.optString("brand"), chosen), lp(-1, -2, 10));
        for (JSONObject r : lights)
            l.addView(memberCheckRow(lightKey(r), "light", r.optString("name"),
                    lightSubtitle(r), chosen), lp(-1, -2, 10));
        Button save = btn(existing == null ? "Create room" : "Save room", BLUE, onAccent(), 99);
        save.setTextSize(17);
        save.setOnClickListener(v -> {
            String name = RoomsProtocol.cleanName(nameEt.getText().toString());
            if (name.isEmpty()) { toast("Give the room a name"); nameEt.requestFocus(); return; }
            List<String> names = new ArrayList<>();
            for (JSONObject room : rooms) names.add(room.optString("name"));
            if (RoomsProtocol.nameTaken(name, names,
                    existing == null ? null : existing.optString("name"))) {
                toast("There's already a room called " + name); return;
            }
            JSONObject room = existing;
            if (room == null) {
                room = new JSONObject();
                try { room.put("id", java.util.UUID.randomUUID().toString()); }
                catch (Exception ignored) {}
                rooms.add(room);
            }
            try {
                room.put("name", name);
                room.put("icon", RoomsProtocol.validIcon(chosenIcon[0]));
            } catch (Exception ignored) {}
            setRoomMembers(room, new ArrayList<>(chosen));
            selectedRoomId = room.optString("id");
            persistRooms();
            toast((existing == null ? "Created room " : "Saved room ") + name);
            showHome();
        });
        l.addView(save, lp(-1, dp(56), 24));
        if (existing != null) {
            Button del = btn("Delete room", CHIP, RED, 99);
            del.setOnClickListener(v -> confirmDeleteRoom(existing));
            l.addView(del, lp(-1, dp(50), 12));
        }
        setContentView(scroll(l));
    }
    View memberCheckRow(String key, String iconKind, String name, String sub,
                        java.util.Set<String> chosen) {
        LinearLayout card = row(); card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        IconView icon = new IconView(this, iconKind, accentInk(), TINT, 14, null);
        icon.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(icon);
        LinearLayout mid = new LinearLayout(this); mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(dp(14), 0, 0, 0);
        mid.addView(fitTitle(name, 17, INK));
        mid.addView(text(sub, 13, SUB, false));
        mid.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(mid);
        IconView check = new IconView(this, "check", onAccent(), BLUE, 99, null);
        check.setLayoutParams(new LinearLayout.LayoutParams(dp(36), dp(36)));
        check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(check);
        Runnable paint = () -> {
            boolean sel = chosen.contains(key);
            GradientDrawable bg = round(sel ? TINT : CARD, 20);
            bg.setStroke(Math.max(1, dpRaw(sel ? 2 : 1)),
                    sel ? BLUE : oledMode ? 0xFF2A2A2A : darkMode ? 0xFF333A47 : 0xFFD8DCE3);
            card.setBackground(bg);
            check.setVisibility(sel ? View.VISIBLE : View.INVISIBLE);
            card.setContentDescription(name + (sel ? ", in this room" : ", not in this room"));
        };
        paint.run();
        card.setOnClickListener(v -> {
            if (chosen.contains(key)) chosen.remove(key); else chosen.add(key);
            if (haptics) v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            paint.run();
        });
        return card;
    }
    /** Assign one device/light to rooms (multi-select) from its options. */
    void assignToRooms(String memberKey, String deviceName) {
        if (rooms.isEmpty()) { showRoomEditor(-1, memberKey); return; }
        String[] names = new String[rooms.size()];
        boolean[] checked = new boolean[rooms.size()];
        for (int i = 0; i < rooms.size(); i++) {
            names[i] = rooms.get(i).optString("name");
            checked[i] = roomMembers(rooms.get(i)).contains(memberKey);
        }
        AlertDialog dialog = themedDialog().setTitle(deviceName + " — rooms")
            .setMultiChoiceItems(names, checked, (d, w, isChecked) -> checked[w] = isChecked)
            .setPositiveButton("Save", (d, w) -> {
                for (int i = 0; i < rooms.size(); i++) {
                    List<String> members = roomMembers(rooms.get(i));
                    boolean has = members.contains(memberKey);
                    if (checked[i] && !has) members.add(memberKey);
                    if (!checked[i] && has) members.remove(memberKey);
                    setRoomMembers(rooms.get(i), members);
                }
                persistRooms();
                toast("Rooms updated for " + deviceName);
                rebuildKeepingScroll(this::showHome);
            })
            .setNeutralButton("New room…", (d, w) -> showRoomEditor(-1, memberKey))
            .setNegativeButton("Cancel", null).create();
        dialog.setOnShowListener(d -> { styleOledDialog(dialog); styleDialogButtons(dialog, false); });
        dialog.show();
    }

    /** Explicit-tap room power: confirm first, then send sequentially.
     *  Lights/Smart TVs move toward the chosen state; IR devices get a
     *  Power toggle (the phone can't know their current state). */
    void confirmRoomPower(JSONObject room) {
        List<Integer> devs = roomDeviceIndices(room);
        List<Integer> lts = roomLightIndices(room);
        if (devs.isEmpty() && lts.isEmpty()) {
            toast(room.optString("name") + " has no devices yet"); return;
        }
        boolean hasIr = false;
        for (int i : devs) if (!"Smart TV".equals(saved.get(i).optString("type"))) hasIr = true;
        String msg = (devs.size() + lts.size()) + " devices in "
                + room.optString("name") + ". Lights and Smart TVs turn on/off; "
                + (hasIr ? "IR devices get a Power toggle (their current state "
                        + "can't be read). " : "")
                + "Nothing sends until you choose.";
        AlertDialog dialog = themedDialog().setTitle("Power — " + room.optString("name"))
            .setMessage(msg)
            .setPositiveButton("Turn all on", (d, w) -> runRoomPower(room, true))
            .setNeutralButton("Turn all off", (d, w) -> runRoomPower(room, false))
            .setNegativeButton("Cancel", null).create();
        dialog.setOnShowListener(d -> { styleOledDialog(dialog); styleDialogButtons(dialog, false); });
        dialog.show();
    }
    void runRoomPower(JSONObject room, boolean turnOn) {
        List<Integer> devs = roomDeviceIndices(room);
        List<Integer> lts = roomLightIndices(room);
        toast((turnOn ? "Turning on " : "Turning off ") + room.optString("name") + "…");
        roomPowerStep(devs, lts, 0, turnOn, room.optString("name"));
    }
    void roomPowerStep(List<Integer> devs, List<Integer> lts, int step,
                       boolean turnOn, String roomName) {
        if (step < devs.size()) {
            int idx = devs.get(step);
            if (idx >= saved.size()) { roomPowerStep(devs, lts, step + 1, turnOn, roomName); return; }
            JSONObject r = saved.get(idx);
            long delay = 450;
            if ("Smart TV".equals(r.optString("type"))) {
                JSONObject smart = r.optJSONObject("smart");
                Integer cur = powerStateCache.get(devKey(r));
                boolean knownOn = cur != null && cur >= 0 ? cur == 1
                        : smart == null || smart.optBoolean("on", true);
                // Explicit room OFF always runs the verified off path
                // (v7.12): stale cache reads "off" while the set
                // is still PowerOn, and a toggle would wake it.
                if (!turnOn) { smartTvPower(idx, null, false); delay = 3500; }
                else if (!knownOn) { smartTvPower(idx, null, true); delay = 1400; }
            } else if (hasFunction(r, "Power") && hasNetLink(r)) {
                Integer cur = powerStateCache.get(devKey(r));
                // Linked: network power toward the room state. Room
                // OFF always sends (v7.12, see Smart TV branch above).
                if (!turnOn || cur == null || cur < 0 || (cur == 1) != turnOn) {
                    linkedPower(r, turnOn); delay = turnOn ? 1400 : 3500;
                }
            } else if (hasFunction(r, "Power")
                    && irAssumedOn(devKey(r)) != turnOn) {
                send(r, "Power"); // only toggle IR if state differs
            }
            ui.postDelayed(() -> roomPowerStep(devs, lts, step + 1, turnOn, roomName), delay);
            return;
        }
        int li = step - devs.size();
        if (li < lts.size()) {
            int idx = lts.get(li);
            if (idx >= lights.size()) { roomPowerStep(devs, lts, step + 1, turnOn, roomName); return; }
            JSONObject r = lights.get(idx);
            Integer cur = powerStateCache.get(lightKey(r));
            if (cur != null && cur >= 0 && (cur == 1) == turnOn) {
                roomPowerStep(devs, lts, step + 1, turnOn, roomName); return;
            }
            setPowerState(lightKey(r), -1);
            smartSend(r, "power", turnOn ? 1 : 0, 0, 0, err -> {
                if (err != null) setPowerState(lightKey(r), -2);
                ui.postDelayed(() -> roomPowerStep(devs, lts, step + 1, turnOn, roomName), 300);
            });
            return;
        }
        toast(roomName + (turnOn ? " on" : " off"));
        rebuildKeepingScroll(this::showHome);
    }

    // ---------- Home cards ----------
    View deviceCard(int idx, LinearLayout container, List<View> cards,
                    List<Integer> visible) {
        JSONObject r = saved.get(idx);
        boolean expandable = visible != null; // room view only; All unchanged
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(CARD, 22)); card.setPadding(dp(18), dp(16), dp(18), dp(16));
        LinearLayout head = row(); head.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(head);
        IconView icon = new IconView(this, typeKind(r.optString("type")), accentInk(), TINT, 16, null);
        icon.setLayoutParams(new LinearLayout.LayoutParams(dp(54), dp(54)));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        head.addView(icon);
        LinearLayout mid = new LinearLayout(this); mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(dp(14), 0, 0, 0);
        mid.addView(fitTitle(r.optString("name"), 18, INK));
        boolean isSmartTv = "Smart TV".equals(r.optString("type"));
        JSONObject smartObj = r.optJSONObject("smart");
        String baseMeta = isSmartTv
                ? "Smart TV  •  " + r.optString("brand")
                : r.optString("type") + "  •  " + r.optString("brand")
                    + (hasNetLink(r) ? "  •  linked: " + linkLabel(r) : "");
        TextView metaView = text(baseMeta, 14, SUB, false);
        mid.addView(metaView);
        mid.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(mid);
        final LinearLayout devPanel = expandable ? roomDevicePanel(r) : null;
        if (expandable) head.addView(expandChevron(devKey(r), r.optString("name"), devPanel));
        if (isSmartTv || hasFunction(r, "Power")) {
            PowerButton power = new PowerButton(this);
            power.setLayoutParams(new LinearLayout.LayoutParams(dp(58), dp(58)));
            power.setContentDescription("Power — " + r.optString("name"));
            power.setOnClickListener(v -> {
                int cur = saved.indexOf(r);
                if (cur < 0) return;
                if (isSmartTv) smartTvPower(cur, null);
                else if (send(r, "Power")) toast("Power sent — " + r.optString("name"));
            });
            head.addView(power);
            registerPowerBinding(devKey(r), r, false, power, metaView, baseMeta, null, 0);
        }
        if (expandable) card.addView(devPanel);
        card.setContentDescription(r.optString("name")
                + ". Hold and drag to reorder. Long-press for rename, rooms, move and delete options.");
        View.OnClickListener openPad = v -> {
            int cur = saved.indexOf(r);
            if (cur >= 0) showPad(cur);
        };
        card.setOnClickListener(openPad);
        if (expandable) { icon.setOnClickListener(openPad); mid.setOnClickListener(openPad); }
        int pos = cards.size();
        cards.add(card);
        if (visible == null) {
            attachDragReorder(card, container, cards, saved, idx,
                    this::persistSaved,
                    () -> deviceOptions(saved.indexOf(r), keepingScroll(this::showHome)));
        } else {
            attachDragReorder(card, container, cards, saved, pos,
                    this::persistSaved,
                    () -> deviceOptions(saved.indexOf(r), keepingScroll(this::showHome)),
                    (from, to) -> reorderVisibleDevices(visible, from, to));
        }
        return card;
    }

    // ---------- Room view: inline controls per device (v6.9) ----------
    // Selected room shows ALL its devices separated per card, each with
    // its own controls expanded underneath by default (scrollable list);
    // chevron collapses (session-remembered). Tap name/icon = full pad.
    // All view cards stay compact exactly as before.
    IconView expandChevron(String key, String name, LinearLayout panel) {
        boolean expanded = !collapsedRoomCards.contains(key);
        panel.setVisibility(expanded ? View.VISIBLE : View.GONE);
        IconView chev = new IconView(this, "down", accentInk(), CHIP, 99, null);
        chev.iconScale = 0.24f;
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(48), dp(48));
        cp.rightMargin = dp(10); chev.setLayoutParams(cp);
        chev.setRotation(expanded ? 180f : 0f);
        chev.setContentDescription((expanded ? "Collapse" : "Expand")
                + " controls — " + name);
        chev.setOnClickListener(v -> {
            boolean nowExpanded = collapsedRoomCards.contains(key);
            if (nowExpanded) collapsedRoomCards.remove(key);
            else collapsedRoomCards.add(key);
            chev.setContentDescription((nowExpanded ? "Collapse" : "Expand")
                    + " controls — " + name);
            if (animEnabled())
                chev.animate().rotation(nowExpanded ? 180f : 0f)
                        .setDuration(AnimProtocol.ENTER_MS)
                        .setInterpolator(DECEL).start();
            else chev.setRotation(nowExpanded ? 180f : 0f);
            animatePanel(panel, nowExpanded);
        });
        return chev;
    }
    /** Smooth height expand/collapse; instant when animations are off. */
    void animatePanel(final LinearLayout panel, boolean expand) {
        if (!animEnabled()) {
            panel.setVisibility(expand ? View.VISIBLE : View.GONE);
            return;
        }
        if (expand) {
            panel.setVisibility(View.VISIBLE);
            panel.setAlpha(0f);
            panel.post(() -> {
                int target = panel.getHeight();
                if (target <= 0) { panel.setAlpha(1f); return; }
                ValueAnimator a = ValueAnimator.ofInt(0, target);
                a.setDuration(AnimProtocol.ENTER_MS);
                a.setInterpolator(DECEL);
                a.addUpdateListener(an -> {
                    LinearLayout.LayoutParams p =
                            (LinearLayout.LayoutParams) panel.getLayoutParams();
                    p.height = (Integer) an.getAnimatedValue();
                    panel.setLayoutParams(p);
                });
                a.addListener(new android.animation.AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(android.animation.Animator an) {
                        LinearLayout.LayoutParams p =
                                (LinearLayout.LayoutParams) panel.getLayoutParams();
                        p.height = LinearLayout.LayoutParams.WRAP_CONTENT;
                        panel.setLayoutParams(p);
                    }
                });
                panel.animate().alpha(1f)
                        .setDuration(AnimProtocol.ENTER_MS)
                        .setInterpolator(DECEL).start();
                a.start();
            });
        } else {
            final int start = panel.getHeight();
            if (start <= 0) { panel.setVisibility(View.GONE); return; }
            ValueAnimator a = ValueAnimator.ofInt(start, 0);
            a.setDuration(AnimProtocol.ENTER_MS);
            a.setInterpolator(DECEL);
            a.addUpdateListener(an -> {
                LinearLayout.LayoutParams p =
                        (LinearLayout.LayoutParams) panel.getLayoutParams();
                p.height = (Integer) an.getAnimatedValue();
                panel.setLayoutParams(p);
            });
            a.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator an) {
                    panel.setVisibility(View.GONE);
                    LinearLayout.LayoutParams p =
                            (LinearLayout.LayoutParams) panel.getLayoutParams();
                    p.height = LinearLayout.LayoutParams.WRAP_CONTENT;
                    panel.setLayoutParams(p);
                }
            });
            panel.animate().alpha(0f)
                    .setDuration(AnimProtocol.ENTER_MS)
                    .setInterpolator(DECEL).start();
            a.start();
        }
    }
    LinearLayout roomPanelBase() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(0, dp(14), 0, dp(2));
        panel.setClickable(true); // panel taps don't open the full pad
        return panel;
    }
    Button quickBtn(String label, Runnable action) {
        Button b = btn(label, CHIP, INK, 99);
        b.setTextSize(14);
        b.setPadding(dp(2), dp(6), dp(2), dp(6));
        b.setOnClickListener(v -> action.run());
        return b;
    }
    /** Direction quick button: same drawn triangle as the pads' D-pad
     *  (IconView "up"/"down"/"left"/"right", theme INK on CHIP). Never a
     *  text glyph — HONOR's emoji font renders left/right triangles as orange emoji. */
    IconView quickArrowBtn(String kind, String desc, Runnable action) {
        IconView b = new IconView(this, kind, INK, CHIP, 99, null);
        b.iconScale = 0.21f; // match D-pad triangles
        b.setContentDescription(desc);
        b.setOnClickListener(v -> action.run());
        return b;
    }
    /** Lay buttons out in even rows (3/row at large font, else 4). */
    void quickRows(LinearLayout panel, List<? extends View> btns) {
        int cols = fontScale() > 1.15f ? 3 : 4;
        LinearLayout row = null;
        for (int i = 0; i < btns.size(); i++) {
            if (i % cols == 0) { row = row(); panel.addView(row, lp(-1, -2, i == 0 ? 0 : 10)); }
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(52), 1);
            if (i % cols > 0) p.leftMargin = dp(8);
            btns.get(i).setLayoutParams(p);
            row.addView(btns.get(i));
            if (i == btns.size() - 1)
                for (int k = (i % cols) + 1; k < cols; k++) {
                    View sp = new View(this);
                    LinearLayout.LayoutParams spp =
                            new LinearLayout.LayoutParams(0, dp(52), 1);
                    spp.leftMargin = dp(8); sp.setLayoutParams(spp); row.addView(sp);
                }
        }
    }
    void openFullBtn(LinearLayout panel, JSONObject r, boolean light) {
        Button open = btn(light ? "Open light controls" : "Open full remote",
                Color.TRANSPARENT, accentInk(), 99);
        open.setTextSize(14);
        open.setOnClickListener(v -> {
            if (light) { int cur = lights.indexOf(r); if (cur >= 0) showLight(cur); }
            else { int cur = saved.indexOf(r); if (cur >= 0) showPad(cur); }
        });
        panel.addView(open, lp(-1, dp(44), 8));
    }
    LinearLayout roomDevicePanel(JSONObject r) {
        LinearLayout panel = roomPanelBase();
        if ("Smart TV".equals(r.optString("type"))) {
            List<View> btns = new ArrayList<>();
            String[][] acts = {{"voldown", "Vol −"}, {"volup", "Vol +"},
                    {"mute", "Mute"}, {"input", "Input"},
                    {"chdown", "Ch −"}, {"chup", "Ch +"},
                    {"play", "Play"}, {"pause", "Pause"},
                    {"back", "Back"}, {"home", "Home"},
                    {"ok", "OK"}, {"menu", "Menu"}};
            for (String[] a : acts) {
                final String action = a[0];
                btns.add(quickBtn(a[1], () -> {
                    int cur = saved.indexOf(r);
                    if (cur >= 0) sendTvKey(cur, action);
                }));
            }
            quickRows(panel, btns);
            panel.addView(text("Streaming", 14, SUB, true), lp(-1, -2, 14));
            List<Button> chips = new ArrayList<>();
            for (StreamingProtocol.Service svc : StreamingProtocol.SERVICES) {
                final StreamingProtocol.Service s2 = svc;
                chips.add(quickBtn(svc.name, () -> {
                    int cur = saved.indexOf(r);
                    if (cur >= 0) launchService(cur, r, s2, null);
                }));
            }
            // streaming names are long: 2-3 per row like the pad section
            int cols = fontScale() > 1.15f ? 2 : 3;
            LinearLayout row = null;
            for (int i = 0; i < chips.size(); i++) {
                if (i % cols == 0) { row = row(); panel.addView(row, lp(-1, -2, i == 0 ? 8 : 10)); }
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(52), 1);
                if (i % cols > 0) p.leftMargin = dp(8);
                chips.get(i).setLayoutParams(p);
                row.addView(chips.get(i));
                if (i == chips.size() - 1)
                    for (int k = (i % cols) + 1; k < cols; k++) {
                        View sp = new View(this);
                        LinearLayout.LayoutParams spp =
                                new LinearLayout.LayoutParams(0, dp(52), 1);
                        spp.leftMargin = dp(8); sp.setLayoutParams(spp); row.addView(sp);
                    }
            }
            openFullBtn(panel, r, false);
            return panel;
        }
        String type = r.optString("type");
        List<View> btns = new ArrayList<>();
        if (type.equals("AC")) {
            btns.add(quickBtn("Temp −", () -> sendAcTemp(r, "Temp-")));
            btns.add(quickBtn("Temp +", () -> sendAcTemp(r, "Temp+")));
            for (String fn : new String[]{"Mode", "Fan Speed", "Swing", "Timer"})
                if (hasFunction(r, fn)) { final String f = fn;
                    btns.add(quickBtn(fn, () -> send(r, f))); }
        } else if (isApplianceType(type)) {
            for (String fn : new String[]{"Speed", "Auto", "Timer", "Turbo",
                    "Sleep", "Purify", "Ion", "Plasma", "Night", "Mode",
                    "Display", "Lock", "Filter", "Oscillate", "Temp+", "Temp-",
                    "Light", "Fan Speed", "Swing", "Humidity", "Mist", "Clean",
                    "Dock", "Spot", "Edge", "Heat", "Flame", "Open", "Close",
                    "Stop", "Up", "Down", "Start", "Pause", "Wash", "Dry"})
                if (hasFunction(r, fn)) { final String f = fn;
                    btns.add(quickBtn(fn, () -> send(r, f))); }
        } else if (type.equals("Fan")) {
            for (String fn : new String[]{"Speed", "Oscillate", "Timer", "Mode",
                    "Light", "Breeze", "Sleep", "Natural", "Rotate", "Swing"})
                if (hasFunction(r, fn)) { final String f = fn;
                    btns.add(quickBtn(fn, () -> send(r, f))); }
        } else {
            String[][] fns = {{"Vol-", "Vol −"}, {"Vol+", "Vol +"},
                    {"Mute", "Mute"}, {"Input", "Input"},
                    {"Ch-", "Ch −"}, {"Ch+", "Ch +"},
                    {"Play", "Play"}, {"Pause", "Pause"},
                    {"Back", "Back"}, {"Home", "Home"},
                    {"OK", "OK"}, {"Menu", "Menu"}};
            for (String[] f : fns)
                if (hasFunction(r, f[0])) { final String fn = f[0];
                    btns.add(quickBtn(f[1], () -> send(r, fn))); }
            // Directions: drawn triangles like the pads, never text glyphs
            // (left/right triangles render as orange emoji in HONOR's font).
            String[][] dirs = {{"Up", "up"}, {"Down", "down"},
                    {"Left", "left"}, {"Right", "right"}};
            for (String[] d : dirs)
                if (hasFunction(r, d[0])) { final String fn = d[0];
                    btns.add(quickArrowBtn(d[1], fn, () -> send(r, fn))); }
            if (type.equals("Soundbar") || type.equals("Receiver")
                    || type.equals("Speaker"))
                btns.add(quickBtn("EQ", () -> {
                    int cur = saved.indexOf(r);
                    if (cur >= 0) showEq(cur);
                }));
        }
        if (btns.isEmpty())
            panel.addView(text("No quick controls in this code set — "
                    + "tap the name for the full remote.", 14, SUB, false));
        else quickRows(panel, btns);
        openFullBtn(panel, r, false);
        return panel;
    }
    LinearLayout roomLightPanel(JSONObject r, TextView sub, IconView icon, int tint) {
        LinearLayout panel = roomPanelBase();
        Runnable refreshCard = () -> {
            sub.setText(lightSubtitle(r));
            icon.setFgColor(r.optBoolean("on") ? tint : SUB);
        };
        Button onOff = btn(r.optBoolean("on") ? "Turn off" : "Turn on",
                r.optBoolean("on") ? RED : BLUE, Color.WHITE, 99);
        onOff.setTextSize(16);
        onOff.setOnClickListener(v -> {
            int cur = lights.indexOf(r);
            if (cur < 0) return;
            toggleLight(cur, () -> {
                refreshCard.run();
                onOff.setText(r.optBoolean("on") ? "Turn off" : "Turn on");
                onOff.setBackground(round(r.optBoolean("on") ? RED : BLUE, 99));
            });
        });
        panel.addView(onOff, lp(-1, dp(54), 0));
        LinearLayout briRow = row(); briRow.setGravity(Gravity.CENTER_VERTICAL);
        briRow.addView(text("Brightness", 15, INK, false));
        SeekBar bri = new SeekBar(this); bri.setMax(100);
        bri.setProgress(Math.max(1, r.optInt("brightness", 100)));
        tintSeek(bri, BLUE, BLUE);
        bri.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        briRow.addView(bri);
        TextView briPct = text(bri.getProgress() + "%", 14, SUB, false);
        briPct.setMinWidth(dp(46)); briPct.setGravity(Gravity.END);
        briRow.addView(briPct);
        panel.addView(briRow, lp(-1, -2, 10));
        bri.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (fromUser) briPct.setText(Math.max(1, p) + "%");
            }
            public void onStartTrackingTouch(SeekBar sb) {
                if (sb.getParent() != null)
                    sb.getParent().requestDisallowInterceptTouchEvent(true);
            }
            public void onStopTrackingTouch(SeekBar sb) {
                int pct = Math.max(1, sb.getProgress());
                smartSend(r, "brightness", pct, 0, 0, err -> {
                    if (err == null) {
                        try { r.put("brightness", pct); r.put("on", true); }
                        catch (Exception ignored) {}
                        persistLights(); refreshCard.run();
                        onOff.setText("Turn off");
                        onOff.setBackground(round(RED, 99));
                    } else toast("Couldn't reach light: " + err);
                });
            }
        });
        panel.addView(text("Color", 14, SUB, true), lp(-1, -2, 12));
        LinearLayout presetRow = row(); presetRow.setGravity(Gravity.CENTER);
        int[][] presets = {{255,60,60},{255,140,0},{255,210,60},{60,220,90},
                {40,160,255},{140,80,255},{255,80,180},{255,255,255}};
        for (int[] pr : presets) {
            Button sw = btn("", Color.rgb(pr[0], pr[1], pr[2]), Color.WHITE, 99);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, dp(44), 1);
            sp.leftMargin = dp(6); sp.rightMargin = dp(6); sw.setLayoutParams(sp);
            sw.setContentDescription("Preset color");
            final int[] pc = pr;
            sw.setOnClickListener(v -> smartSend(r, "color", pc[0], pc[1], pc[2],
                    err -> {
                        if (err == null) {
                            try { r.put("r", pc[0]); r.put("g", pc[1]);
                                  r.put("b", pc[2]); r.put("kelvin", 0);
                                  r.put("on", true); }
                            catch (Exception ignored) {}
                            persistLights(); refreshCard.run();
                            onOff.setText("Turn off");
                            onOff.setBackground(round(RED, 99));
                        } else toast("Couldn't reach light: " + err);
                    }));
            presetRow.addView(sw);
        }
        panel.addView(presetRow, lp(-1, -2, 8));
        openFullBtn(panel, r, true);
        return panel;
    }
    void addDeviceCards(LinearLayout l, List<Integer> indices, boolean filtered) {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL); unclip(list);
        l.addView(list);
        List<View> cards = new ArrayList<>();
        int pos = 0;
        for (int idx : indices) {
            View card = deviceCard(idx, list, cards, filtered ? indices : null);
            list.addView(card, lp(-1, -2, 12));
            enterItem(card, pos++);
        }
    }
    View lightCard(int idx, LinearLayout container, List<View> cards,
                   List<Integer> visible) {
        JSONObject r = lights.get(idx);
        boolean expandable = visible != null; // room view only; All unchanged
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(CARD, 22)); card.setPadding(dp(18), dp(16), dp(18), dp(16));
        LinearLayout head = row(); head.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(head);
        int tint = Color.rgb(r.optInt("r", 255), r.optInt("g", 180), r.optInt("b", 90));
        IconView icon = new IconView(this, "light",
                r.optBoolean("on") ? tint : SUB, TINT, 16, null);
        icon.setLayoutParams(new LinearLayout.LayoutParams(dp(54), dp(54)));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        head.addView(icon);
        LinearLayout mid = new LinearLayout(this); mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(dp(14), 0, 0, 0);
        mid.addView(fitTitle(r.optString("name"), 18, INK));
        TextView sub = text(lightSubtitle(r), 14, SUB, false);
        mid.addView(sub);
        mid.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(mid);
        final LinearLayout lightPanel = expandable
                ? roomLightPanel(r, sub, icon, tint) : null;
        if (expandable) head.addView(expandChevron(lightKey(r), r.optString("name"), lightPanel));
        PowerButton power = new PowerButton(this);
        power.setLayoutParams(new LinearLayout.LayoutParams(dp(58), dp(58)));
        power.setContentDescription("Power — " + r.optString("name"));
        // Update this card in place — rebuilding home jumps scroll to top.
        power.setOnClickListener(v -> {
            int cur = lights.indexOf(r);
            if (cur < 0) return;
            toggleLight(cur, () -> {
                sub.setText(lightSubtitle(r));
                icon.setFgColor(r.optBoolean("on") ? tint : SUB);
            });
        });
        head.addView(power);
        registerPowerBinding(lightKey(r), r, true, power, sub, null, icon, tint);
        if (expandable) card.addView(lightPanel);
        card.setContentDescription(r.optString("name")
                + ". Hold and drag to reorder. Long-press for rename, rooms, move and delete options.");
        View.OnClickListener openLight = v -> {
            int cur = lights.indexOf(r);
            if (cur >= 0) showLight(cur);
        };
        card.setOnClickListener(openLight);
        if (expandable) { icon.setOnClickListener(openLight); mid.setOnClickListener(openLight); }
        int pos = cards.size();
        cards.add(card);
        if (visible == null) {
            attachDragReorder(card, container, cards, lights, idx,
                    this::persistLights,
                    () -> lightOptions(lights.indexOf(r), keepingScroll(this::showHome)));
        } else {
            attachDragReorder(card, container, cards, lights, pos,
                    this::persistLights,
                    () -> lightOptions(lights.indexOf(r), keepingScroll(this::showHome)),
                    (from, to) -> reorderVisibleLights(visible, from, to));
        }
        return card;
    }
    void addLightCards(LinearLayout l, List<Integer> indices, boolean filtered) {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL); unclip(list);
        l.addView(list);
        List<View> cards = new ArrayList<>();
        int pos = 0;
        for (int idx : indices) {
            View card = lightCard(idx, list, cards, filtered ? indices : null);
            list.addView(card, lp(-1, -2, 12));
            enterItem(card, pos++);
        }
    }

    void showHome() {
        backAction = null;
        powerBindings.clear();
        ensureMemberIds();
        LinearLayout l = root();
        l.addView(homeHeader());
        boolean irReady = hasIr() || findDongle() != null;
        int smartTvCount = 0;
        for (JSONObject r : saved) if ("Smart TV".equals(r.optString("type"))) smartTvCount++;
        TextView sub = text(hasIr() ? "● IR blaster ready  •  " + String.format(java.util.Locale.US, "%,d", IrDb.remoteCount) + " remotes in database"
                : findDongle() != null ? "● USB IR dongle ready  •  " + String.format(java.util.Locale.US, "%,d", IrDb.remoteCount) + " remotes in database"
                : smartTvCount > 0 ? "● Smart TV control ready (no IR blaster needed)"
                : "○ No IR blaster — Smart TVs & lights still work", 14,
                (irReady || smartTvCount > 0) ? GREEN : RED, false);
        l.addView(sub, lp(-1, -2, 6));
        if (!saved.isEmpty() || !lights.isEmpty()) {
            TextView ptrHint = text("\u2193  Pull down to refresh power states", 12, SUB, false);
            ptrHint.setAlpha(0.85f);
            l.addView(ptrHint, lp(-1, -2, 6));
        }
        // Google Home entry: its own icon + name (v7.30), not a
        // plain text pill.
        LinearLayout googleHome = row();
        googleHome.setGravity(Gravity.CENTER_VERTICAL);
        googleHome.setBackground(round(CHIP, 99));
        googleHome.setPadding(dp(10), dp(8), dp(16), dp(8));
        googleHome.setClickable(true); googleHome.setFocusable(true);
        googleHome.setContentDescription(
                "Google Home devices on this Wi-Fi");
        IconView ghIcon = new IconView(this, "googlehome", INK,
                Color.TRANSPARENT, 99, null);
        ghIcon.setLayoutParams(new LinearLayout.LayoutParams(
                dp(38), dp(38)));
        ghIcon.setImportantForAccessibility(
                View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        googleHome.addView(ghIcon);
        LinearLayout ghText = new LinearLayout(this);
        ghText.setOrientation(LinearLayout.VERTICAL);
        ghText.setPadding(dp(10), 0, 0, 0);
        ghText.addView(text("Google Home", 16, INK, true));
        ghText.addView(text("Speakers, TVs & Matter on this Wi-Fi",
                12, SUB, false));
        googleHome.addView(ghText);
        googleHome.setOnClickListener(v -> showGoogleHome());
        ghIcon.setOnClickListener(v -> showGoogleHome());
        LinearLayout.LayoutParams ghp = new LinearLayout.LayoutParams(
                -2, -2);
        ghp.topMargin = dp(10); googleHome.setLayoutParams(ghp);
        l.addView(googleHome);
        addLinkSuggestion(l);
        if (!saved.isEmpty() || !lights.isEmpty() || !rooms.isEmpty())
            l.addView(roomSelector());
        if (!hasIr()) {
            LinearLayout warn = new LinearLayout(this); warn.setOrientation(LinearLayout.VERTICAL);
            warn.setBackground(round(CARD, 24)); warn.setPadding(dp(22), dp(22), dp(22), dp(22));
            warn.addView(text("No IR blaster detected", 19, INK, true));
            warn.addView(text("This device has no built-in IR blaster (common on Samsung/Pixel) — "
                    + "no problem. Add a Smart TV (Roku, LG webOS, Fire TV, Android TV, Samsung) "
                    + "or smart lights and control them over Wi-Fi, no blaster needed. For IR "
                    + "devices, plug in a supported USB-C IR dongle — Tiqiaa/ZaZaRemote "
                    + "(10C4:8468) or ElkSmart/Ocrustar. See Settings → IR output.",
                    15, SUB, false), lp(-1, -2, 8));
            LinearLayout warnBtns = row();
            Button addTv = btn("Add Smart TV", BLUE, onAccent(), 99);
            addTv.setOnClickListener(v -> showSmartTvSetup());
            warnBtns.addView(addTv, new LinearLayout.LayoutParams(0, dp(52), 1));
            Button addLight = btn("Smart lights", CHIP, INK, 99);
            LinearLayout.LayoutParams alb = new LinearLayout.LayoutParams(0, dp(52), 1);
            alb.leftMargin = dp(10); addLight.setLayoutParams(alb);
            addLight.setOnClickListener(v -> showSmartBrandPicker());
            warnBtns.addView(addLight);
            warn.addView(warnBtns, lp(-1, -2, 16));
            l.addView(warn, lp(-1, -2, 20));
        }
        JSONObject room = selectedRoom();
        if (saved.isEmpty() && lights.isEmpty()) {
            LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(CARD, 24)); card.setPadding(dp(22), dp(26), dp(22), dp(26));
            card.addView(text("No devices yet", 19, INK, true));
            card.addView(text("Add a Smart TV over Wi-Fi (Roku, LG, Fire TV, Android TV, Samsung — "
                    + "no IR blaster needed), smart lights, or anything with an IR remote "
                    + "(TV, soundbar, AC, fan). IR code sets are tested with you before saving.",
                    15, SUB, false), lp(-1, -2, 8));
            Button firstTv = btn("Add Smart TV — no blaster needed", BLUE, onAccent(), 99);
            firstTv.setOnClickListener(v -> showSmartTvSetup());
            card.addView(firstTv, lp(-1, dp(52), 16));
            LinearLayout firstRow = row();
            Button firstLight = btn("Smart lights", CHIP, INK, 99);
            firstLight.setOnClickListener(v -> showSmartBrandPicker());
            firstRow.addView(firstLight, new LinearLayout.LayoutParams(0, dp(50), 1));
            Button firstIr = btn("IR device", CHIP, INK, 99);
            LinearLayout.LayoutParams fib = new LinearLayout.LayoutParams(0, dp(50), 1);
            fib.leftMargin = dp(10); firstIr.setLayoutParams(fib);
            firstIr.setOnClickListener(v -> showTypes());
            firstRow.addView(firstIr);
            card.addView(firstRow, lp(-1, -2, 10));
            l.addView(card, lp(-1, -2, 20));
        } else if (room == null) {
            if (!saved.isEmpty()) {
                l.addView(text("My devices", 17, INK, true), lp(-1, -2, 22));
                l.addView(text("Hold and drag a device to reorder • hold and release for rename/rooms/delete", 13, SUB, false), lp(-1, -2, 4));
                addDeviceCards(l, allIndices(saved.size()), false);
            }
            addSmartLightsSection(l);
        } else {
            // Selected room only: just this room's devices/lights below.
            // (All chip shows everything.)
            List<Integer> rDevs = roomDeviceIndices(room);
            List<Integer> rLights = roomLightIndices(room);
            LinearLayout roomHead = row(); roomHead.setGravity(Gravity.CENTER_VERTICAL);
            TextView roomTitle = fitTitle(room.optString("name"), 20, INK);
            roomTitle.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
            roomHead.addView(roomTitle);
            Button powerAll = btn("Power", RED, Color.WHITE, 99);
            powerAll.setTextSize(14);
            powerAll.setSingleLine(true); powerAll.setPadding(dp(10), 0, dp(10), 0);
            powerAll.setLayoutParams(new LinearLayout.LayoutParams(dp(96), dp(46)));
            powerAll.setContentDescription("Power " + room.optString("name"));
            powerAll.setOnClickListener(v -> confirmRoomPower(room));
            roomHead.addView(powerAll);
            Button edit = btn("Edit", CHIP, INK, 99);
            edit.setTextSize(14);
            LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(dp(76), dp(46));
            ep.leftMargin = dp(8); edit.setLayoutParams(ep);
            edit.setOnClickListener(v -> showRoomEditor(rooms.indexOf(room), null));
            roomHead.addView(edit);
            l.addView(roomHead, lp(-1, -2, 22));
            l.addView(text("Only this room\u2019s devices, controls under each \u2022 chevron collapses \u2022 hold and drag to reorder",
                    13, SUB, false), lp(-1, -2, 4));
            if (rDevs.isEmpty() && rLights.isEmpty()) {
                LinearLayout empty = new LinearLayout(this);
                empty.setOrientation(LinearLayout.VERTICAL);
                empty.setBackground(round(CARD, 24));
                empty.setPadding(dp(22), dp(22), dp(22), dp(22));
                empty.addView(text("Nothing in " + room.optString("name") + " yet", 17, INK, true));
                empty.addView(text("Add this room's TV, soundbar, fan or lights so "
                        + "they're right here when you sit down.", 14, SUB, false), lp(-1, -2, 8));
                Button addToRoom = btn("Add devices to this room", BLUE, onAccent(), 99);
                addToRoom.setOnClickListener(v -> showRoomEditor(rooms.indexOf(room), null));
                empty.addView(addToRoom, lp(-1, dp(52), 16));
                l.addView(empty, lp(-1, -2, 12));
            } else {
                if (!rDevs.isEmpty()) addDeviceCards(l, rDevs, true);
                if (!rLights.isEmpty()) addLightCards(l, rLights, true);
            }
        }
        Button add = btn("+  Add device", BLUE, onAccent(), 99); add.setTextSize(18);
        add.setOnClickListener(v -> showTypes());
        l.addView(add, lp(-1, dp(58), 26));
        Button help = btn("How it works", CHIP, INK, 99);
        help.setOnClickListener(v -> showHelp());
        l.addView(help, lp(-1, dp(50), 12));
        ScrollView homeScroll = scroll(l);
        ptrRefreshing = false;
        setContentView(wrapPullToRefresh(homeScroll));
        applySystemBarAppearance();
        ui.post(this::applySystemBarAppearance);
        refreshPowerStates(false);
        ui.removeCallbacks(powerPeriodic);
        ui.postDelayed(powerPeriodic, 30000);
    }
    // ---------- Google Home tab (v7.29, local Cast + Matter) ----------
    // No Google-account sign-in: Google's Home APIs need a developer
    // project + OAuth + downloadable SDK + Play services + a supported
    // hub, and cloud-to-cloud is for device makers. Locally, Cast
    // devices (speakers/displays/TVs/groups in Google Home) answer
    // discovery + CastV2 control with no account, and Matter devices
    // can be seen (control needs commissioning into our own fabric or
    // the Home APIs -- never claimed here).
    void loadGoogleHomeDevices() {
        if (!googleHomeDevices.isEmpty()) return;
        try {
            JSONArray a = new JSONArray(
                    prefs.getString("google_home_devices", "[]"));
            for (int i = 0; i < a.length(); i++)
                googleHomeDevices.add(a.getJSONObject(i));
        } catch (Exception ignored) {}
    }
    void saveGoogleHomeDevices() {
        try {
            JSONArray a = new JSONArray();
            for (JSONObject o : googleHomeDevices) a.put(o);
            prefs.edit().putString("google_home_devices", a.toString())
                    .putLong("google_home_scan_at",
                            System.currentTimeMillis()).apply();
        } catch (Exception ignored) {}
    }
    // ---------- Google Home style mix (v7.34) ----------
    // Justin: "mix together the style and the look of Google home
    // within how our app looks too, just within the Google home
    // section." So only this section borrows Google Home's look --
    // four-colour house mark + accent bar, big soft rounded tiles,
    // tinted circular device icons, status pills, section titles
    // with count pills, Google-blue primary buttons -- while the
    // cards, outlines, accent-aware text and themes stay Couch
    // Commander's (whole outline always visible, OLED included).
    static final int GH_BLUE = 0xFF1A73E8, GH_RED = 0xFFEA4335,
            GH_YELLOW = 0xFFFBBC04, GH_GREEN = 0xFF34A853;
    GradientDrawable ghCardBg() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD); g.setCornerRadius(dp(28));
        g.setStroke(Math.max(1, dpRaw(1)),
                oledMode ? 0xFF2A2A2A : blend(SUB, BG, 0.35f));
        return g;
    }
    TextView ghPill(String label, int bg, int fg) {
        TextView t = text(label, 12, fg, true);
        t.setBackground(round(bg, 99));
        t.setPadding(dp(10), dp(4), dp(10), dp(4));
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setMaxWidth(dp(132));
        return t;
    }
    /** Four-colour Google accent bar (blue/red/yellow/green). */
    View ghColorBar() {
        LinearLayout bar = row();
        int[] cols = {GH_BLUE, GH_RED, GH_YELLOW, GH_GREEN};
        for (int i = 0; i < cols.length; i++) {
            View seg = new View(this);
            seg.setBackground(round(cols[i], 99));
            LinearLayout.LayoutParams sp =
                    new LinearLayout.LayoutParams(0, dp(5), 1);
            if (i > 0) sp.leftMargin = dp(3);
            seg.setLayoutParams(sp);
            bar.addView(seg);
        }
        return bar;
    }
    int ghCategoryColor(String cat) {
        if (cat.equals("light")) return 0xFFF9AB00;   // amber bulb
        if (cat.equals("tv")) return accentInk();
        if (cat.equals("speaker") || cat.equals("group"))
            return GH_GREEN;
        if (cat.equals("display")) return 0xFF9334E6; // purple
        if (cat.equals("humidifier")) return accentInk();
        return SUB;
    }
    int googleHomeTab = 0; // 0 = Devices, 1 = Accounts
    void showGoogleHome() {
        backAction = this::showHome;
        loadGoogleHomeDevices();
        LinearLayout l = root();
        l.addView(header("Google Home", this::showHome));
        // Hero tile, Google Home style inside a Couch card.
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setBackground(ghCardBg());
        hero.setPadding(dp(20), dp(16), dp(20), dp(18));
        LinearLayout heroHead = row();
        heroHead.setGravity(Gravity.CENTER_VERTICAL);
        IconView ghIcon = new IconView(this, "googlehome", INK,
                CHIP, 99, null);
        ghIcon.setLayoutParams(new LinearLayout.LayoutParams(
                dp(58), dp(58)));
        ghIcon.setImportantForAccessibility(
                View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        ghIcon.setClickable(false); ghIcon.setFocusable(false);
        heroHead.addView(ghIcon);
        LinearLayout heroText = new LinearLayout(this);
        heroText.setOrientation(LinearLayout.VERTICAL);
        heroText.setPadding(dp(14), 0, 0, 0);
        heroText.addView(text("Your home, locally", 22, INK, true));
        heroText.addView(text("Lights, speakers, TVs & Matter on "
                + "this Wi-Fi \u2014 no Google sign-in needed.",
                14, SUB, false));
        heroText.setLayoutParams(new LinearLayout.LayoutParams(
                0, -2, 1));
        heroHead.addView(heroText);
        hero.addView(heroHead, lp(-1, -2, 14));
        // Friendly scrollable status chips (no mid-word clipping).
        int lightsN = 0, tvsN = 0, spkN = 0, matterN = 0, humidN = 0;
        for (JSONObject d : googleHomeDevices) {
            String cat = GoogleHomeProtocol.castCategory(
                    d.optString("kind"), d.optString("name"),
                    d.optString("model"), d.optString("detail"));
            if (cat.equals("light")) lightsN++;
            else if (cat.equals("tv")) tvsN++;
            else if (cat.equals("speaker") || cat.equals("group")
                    || cat.equals("display")) spkN++;
            else if (cat.equals("matter")) matterN++;
            else if (cat.equals("humidifier")) humidN++;
        }
        android.widget.HorizontalScrollView pillScroll =
                new android.widget.HorizontalScrollView(this);
        pillScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout pills = row();
        String[][] pillData = {
                {lightsN + (lightsN == 1 ? " light" : " lights"), null},
                {tvsN + (tvsN == 1 ? " TV" : " TVs"), null},
                {spkN + (spkN == 1 ? " speaker" : " speakers"), null},
                {humidN + (humidN == 1 ? " humidifier" : " humidifiers"), null},
                {matterN + " Matter", null}};
        for (String[] pd : pillData) {
            TextView pill = ghPill(pd[0], CHIP, INK);
            pill.setSingleLine(true);
            LinearLayout.LayoutParams pp =
                    new LinearLayout.LayoutParams(-2, -2);
            if (pills.getChildCount() > 0) pp.leftMargin = dp(8);
            pill.setLayoutParams(pp);
            pills.addView(pill);
        }
        pillScroll.addView(pills);
        hero.addView(pillScroll, lp(-1, -2, 14));
        LinearLayout actions = row();
        Button scan = btn(googleHomeScanning ? "Scanning…"
                : "Scan Wi-Fi", BLUE, onAccent(), 99);
        scan.setSingleLine(true);
        scan.setEnabled(!googleHomeScanning);
        scan.setOnClickListener(v -> { googleHomeTab = 0; scanGoogleHome(); });
        actions.addView(scan, new LinearLayout.LayoutParams(0, dp(48), 1));
        Button openApp = btn("Google Home", CHIP, INK, 99);
        openApp.setSingleLine(true);
        LinearLayout.LayoutParams oap =
                new LinearLayout.LayoutParams(0, dp(48), 1);
        oap.leftMargin = dp(10); openApp.setLayoutParams(oap);
        openApp.setOnClickListener(v -> openGoogleHomeApp());
        actions.addView(openApp);
        hero.addView(actions, lp(-1, -2, 14));
        l.addView(hero, lp(-1, -2, 14));

        // Clean Google Home-style pill tab bar: Devices | Accounts
        LinearLayout ghTabs = row();
        ghTabs.setBackground(round(CHIP, 99));
        ghTabs.setPadding(dp(4), dp(4), dp(4), dp(4));
        String[] tabLabels = {"Devices", "Accounts"};
        for (int ti = 0; ti < tabLabels.length; ti++) {
            final int idx = ti;
            boolean active = (googleHomeTab == idx);
            Button tb = btn(tabLabels[ti],
                    active ? BLUE : Color.TRANSPARENT,
                    active ? onAccent() : SUB, 99);
            tb.setSingleLine(true);
            tb.setAllCaps(false);
            tb.setTextSize(14);
            tb.setOnClickListener(v -> {
                if (googleHomeTab != idx) {
                    googleHomeTab = idx;
                    showGoogleHome();
                }
            });
            LinearLayout.LayoutParams tp =
                    new LinearLayout.LayoutParams(0, dp(42), 1);
            if (ti > 0) tp.leftMargin = dp(4);
            ghTabs.addView(tb, tp);
        }
        l.addView(ghTabs, lp(-1, -2, 14));

        if (googleHomeTab == 1) {
            // All-in-one Accounts tab: Hubspace, Midea/MSmartHome, and every
            // supported bulb/device app sign-in or pairing flow in one place.
            LinearLayout accIntro = new LinearLayout(this);
            accIntro.setOrientation(LinearLayout.VERTICAL);
            accIntro.setBackground(ghCardBg());
            accIntro.setPadding(dp(20), dp(18), dp(20), dp(18));
            int[] sum = BulbAccountsProtocol.connectedSummary(bulbAccountFlags());
            LinearLayout accHead = row();
            accHead.setGravity(Gravity.CENTER_VERTICAL);
            TextView accTitle = text("All app accounts", 19, INK, true);
            accTitle.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
            accHead.addView(accTitle);
            TextView accBadge = ghPill(sum[0] + " of " + sum[1] + " linked",
                    TINT, accentInk());
            accBadge.setSingleLine(true);
            accHead.addView(accBadge);
            accIntro.addView(accHead);
            accIntro.addView(text("Sign in once to each app your devices need "
                    + "(Hubspace, MSmartHome, Govee, Hue, Tuya/Smart Life, and more). "
                    + "Passwords are never stored on this phone.",
                    13, SUB, false), lp(-1, -2, 8));
            l.addView(accIntro, lp(-1, -2, 14));
            l.addView(hubspaceCard(), lp(-1, -2, 14));
            l.addView(mideaCard(), lp(-1, -2, 14));
            l.addView(universalBulbCard(), lp(-1, -2, 14));
            // Collapsible Google Home note inside Accounts tab
            LinearLayout limits = new LinearLayout(this);
            limits.setOrientation(LinearLayout.VERTICAL);
            limits.setBackground(ghCardBg());
            limits.setPadding(dp(20), dp(16), dp(20), dp(16));
            limits.addView(text("About Google Home sign-in", 16, INK, true));
            final TextView limitsBody = text(
                    "Google does not offer a public sign-in API to pull every "
                    + "device from the Google Home app. Local Cast/Matter and "
                    + "LAN bulbs work here directly without a Google account, "
                    + "while cloud-only apps (like Hubspace and MSmartHome) "
                    + "connect right above using their own sign-in.",
                    13, SUB, false);
            limitsBody.setVisibility(View.GONE);
            Button limitsToggle = btn("Why no Google sign-in?", CHIP, INK, 99);
            limitsToggle.setSingleLine(true);
            limitsToggle.setOnClickListener(v -> {
                boolean show = limitsBody.getVisibility() != View.VISIBLE;
                limitsBody.setVisibility(show ? View.VISIBLE : View.GONE);
                limitsToggle.setText(show ? "Hide" : "Why no Google sign-in?");
            });
            limits.addView(limitsToggle, lp(-1, dp(46), 10));
            limits.addView(limitsBody, lp(-1, -2, 10));
            l.addView(limits, lp(-1, -2, 16));
            setContentView(scroll(l));
            return;
        }

        // Devices tab: clean search pill + discovered Wi-Fi devices.
        EditText ghSearch = setupInput("Search devices\u2026", false);
        ghSearch.setContentDescription("Search Google Home devices");
        ghSearch.setBackground(round(CHIP, 99));
        ghSearch.setPadding(dp(20), dp(14), dp(20), dp(14));
        l.addView(ghSearch, lp(-1, -2, 14));
        long scanAt = prefs.getLong("google_home_scan_at", 0);
        if (scanAt > 0 && !googleHomeDevices.isEmpty())
            l.addView(text("Last scan: "
                    + android.text.format.DateFormat.getTimeFormat(this)
                            .format(new Date(scanAt))
                    + " • " + googleHomeDevices.size() + " device(s)",
                    13, SUB, false), lp(-1, -2, 10));
        if (googleHomeDevices.isEmpty()) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(ghCardBg());
            card.setPadding(dp(22), dp(22), dp(22), dp(22));
            card.addView(text(googleHomeScanning
                    ? "Scanning your Wi-Fi…" : "Nothing found yet",
                    17, INK, true));
            card.addView(text("Tap Scan Wi-Fi while on the same network as "
                    + "your speakers, TVs, and smart lights. Cloud-only "
                    + "devices (Hubspace, MSmartHome, Tuya, etc.) can be "
                    + "connected in the Accounts tab.",
                    14, SUB, false), lp(-1, -2, 8));
            Button goAcc = btn("Open Accounts tab", CHIP, INK, 99);
            goAcc.setSingleLine(true);
            goAcc.setOnClickListener(v -> { googleHomeTab = 1; showGoogleHome(); });
            card.addView(goAcc, lp(-1, dp(46), 12));
            l.addView(card, lp(-1, -2, 16));
        } else {
            LinearLayout ghList = new LinearLayout(this);
            ghList.setOrientation(LinearLayout.VERTICAL);
            l.addView(ghList);
            Runnable renderGh = () -> {
            ghList.removeAllViews();
            String gq = ghSearch.getText().toString().trim()
                    .toLowerCase(java.util.Locale.US);
            int ghShown = 0;
            // Grouped by what they are (v7.30), Google Home
            // section titles with count pills (v7.34).
            String[][] sections = {
                    {"humidifier", "Humidifiers & dehumidifiers"},
                    {"light", "Lights & bulbs"},
                    {"tv", "TVs & streamers"},
                    {"speaker", "Speakers"},
                    {"group", "Speaker groups"},
                    {"display", "Smart displays"},
                    {"cast", "Cast devices"},
                    {"matter", "Matter devices"}};
            for (String[] sec : sections) {
                List<JSONObject> inSec = new ArrayList<>();
                for (JSONObject d : googleHomeDevices)
                    if ((gq.isEmpty() || (d.optString("name") + " "
                            + d.optString("model") + " "
                            + d.optString("detail") + " "
                            + d.optString("brand"))
                            .toLowerCase(java.util.Locale.US).contains(gq))
                            && sec[0].equals(GoogleHomeProtocol.castCategory(
                            d.optString("kind"), d.optString("name"),
                            d.optString("model"), d.optString("detail"))))
                        inSec.add(d);
                if (inSec.isEmpty()) continue;
                LinearLayout secHead = row();
                secHead.setGravity(Gravity.CENTER_VERTICAL);
                secHead.addView(text(sec[1], 17, INK, true));
                TextView count = ghPill(
                        Integer.toString(inSec.size()), TINT,
                        accentInk());
                LinearLayout.LayoutParams ctp =
                        new LinearLayout.LayoutParams(-2, -2);
                ctp.leftMargin = dp(8); count.setLayoutParams(ctp);
                secHead.addView(count);
                ghList.addView(secHead, lp(-1, -2, 20));
                for (JSONObject d : inSec) {
                    ghShown++;
                    ghList.addView(googleHomeCard(d), lp(-1, -2, 10));
                }
            }
            if (ghShown == 0) ghList.addView(text(
                    "No device matches that search.", 14, SUB, false),
                    lp(-1, -2, 16));
            };
            ghSearch.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
                public void onTextChanged(CharSequence c, int a, int b, int d) {}
                public void afterTextChanged(Editable e) { scheduleSearch(renderGh); }
            });
            renderGh.run();
        }
        // Honest limits, in the open -- not buried.
        LinearLayout limits = new LinearLayout(this);
        limits.setOrientation(LinearLayout.VERTICAL);
        limits.setBackground(ghCardBg());
        limits.setPadding(dp(22), dp(22), dp(22), dp(22));
        limits.addView(text("About signing in to Google Home", 17, INK, true));
        final TextView limitsBody = text("Google doesn't offer a general \"sign in and "
                + "control my whole Google Home\" API for apps like this. "
                + "The official Home APIs need a Google developer project, "
                + "OAuth approval, Google's downloadable SDK, Play "
                + "services, Android 10+ and a supported Nest hub — and "
                + "they only cover supported Matter/cloud devices, not "
                + "every device in the Google Home app. So this tab "
                + "works locally instead: Cast and bulb control are "
                + "real and account-free (WiZ/Yeelight/LIFX/Govee "
                + "need nothing; Tuya/Smart Life bulbs are found "
                + "locally but need their 16-character local key "
                + "pasted once — Tuya only shows it in a Tuya IoT "
                + "cloud project; Matter/HomeKit bulbs are visible "
                + "here and controllable in Google Home, since "
                + "local control needs them commissioned into a "
                + "fabric this app owns). EcoSmart/Hubspace is "
                + "the exception that proves it: Afero bulbs have "
                + "no local protocol whatsoever (device -> hub -> "
                + "cloud by design), so GameRoom-style bulbs sign "
                + "in to Hubspace above -- your password is never "
                + "stored, only an encrypted refresh token. Bulb "
                + "accounts above is the one place for every bulb "
                + "app's sign-in / key / pairing. The "
                + "Vita edition can't do "
                + "account sign-in at "
                + "all (no Play services) — local Cast/Matter viewing is "
                + "the route there too.",
                14, SUB, false);
        limitsBody.setVisibility(View.GONE);
        Button limitsToggle = btn("Why no Google sign-in?", CHIP, INK, 99);
        limitsToggle.setOnClickListener(v -> {
            boolean show = limitsBody.getVisibility() != View.VISIBLE;
            limitsBody.setVisibility(show ? View.VISIBLE : View.GONE);
            limitsToggle.setText(show ? "Hide" : "Why no Google sign-in?");
        });
        limits.addView(limitsToggle, lp(-1, dp(48), 10));
        limits.addView(limitsBody, lp(-1, -2, 10));
        l.addView(limits, lp(-1, -2, 20));
        setContentView(scroll(l));
    }
    View googleHomeCard(JSONObject d) {
        String kind = d.optString("kind");
        boolean cast = "cast".equals(kind);
        String cat = GoogleHomeProtocol.castCategory(kind,
                d.optString("name"), d.optString("model"),
                d.optString("detail"));
        boolean tv = "tv".equals(cat);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ghCardBg());
        card.setPadding(dp(20), dp(18), dp(20), dp(18));
        // Icon + name header: TV icon for TVs (janda is a TV, not a
        // speaker), speaker icon for speakers/groups, display, etc.
        // v7.34 Google Home mix: tinted circular icon + status pill.
        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        String iconKind = "humidifier".equals(cat) ? "drop" : tv ? "tv" : "display".equals(cat) ? "tv"
                : "matter".equals(cat) || "light".equals(cat)
                ? "light" : "speaker";
        int catColor = ghCategoryColor(cat);
        IconView icon = new IconView(this, iconKind, catColor,
                blend(catColor, CARD, darkMode ? 0.22f : 0.14f),
                99, null);
        icon.setLayoutParams(new LinearLayout.LayoutParams(
                dp(50), dp(50)));
        icon.setImportantForAccessibility(
                View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        head.addView(icon);
        LinearLayout headText = new LinearLayout(this);
        headText.setOrientation(LinearLayout.VERTICAL);
        headText.setPadding(dp(14), 0, 0, 0);
        String ghName = d.optString("name").trim();
        if (ghName.isEmpty()) ghName = "humidifier".equals(cat)
                ? "Midea Humidifier" : "Device";
        headText.addView(fitTitle(ghName, 17, INK));
        StringBuilder meta = new StringBuilder(tv
                ? "TV" : d.optString("detail"));
        if (!d.optString("model").isEmpty())
            meta.append(" • ").append(d.optString("model"));
        if (!d.optString("ip").isEmpty())
            meta.append(" • ").append(d.optString("ip"));
        TextView metaView = text(meta.toString(), 13, SUB, false);
        metaView.setSingleLine(true);
        metaView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        headText.addView(metaView);
        headText.setMinimumWidth(dp(120));
        headText.setLayoutParams(new LinearLayout.LayoutParams(
                0, -2, 1));
        head.addView(headText);
        // Status pill: real On/Off for lights that reported it,
        // route label otherwise -- never an assumed state.
        String pillLabel;
        int pillBg, pillFg;
        if ("light".equals(cat) && d.has("on")) {
            boolean on = d.optBoolean("on");
            pillLabel = on ? "On" : "Off";
            pillBg = on ? blend(GH_GREEN, CARD,
                    darkMode ? 0.30f : 0.16f) : CHIP;
            pillFg = on ? (darkMode ? 0xFF81C995 : 0xFF137333)
                    : SUB;
        } else if (cast) {
            pillLabel = "Cast"; pillBg = TINT; pillFg = accentInk();
        } else if ("matter".equals(cat)) {
            pillLabel = "Matter"; pillBg = CHIP; pillFg = SUB;
        } else if ("light".equals(cat)) {
            pillLabel = googleHomeLightBrand(d);
            pillBg = blend(0xFFF9AB00, CARD,
                    darkMode ? 0.25f : 0.15f);
            pillFg = darkMode ? 0xFFFDD663 : 0xFFB06000;
        } else if ("humidifier".equals(cat)) {
            // Short route pill only -- the full detail already sits
            // in the meta line under the name. Putting the long
            // detail here squeezed the name column to ~zero width
            // and the meta text wrapped into a huge blank card
            // (Justin Dec 24, 2026, Midea humidifier screenshot).
            pillLabel = "midea".equals(kind)
                    ? (mideaCanControl(d) ? "Local ready"
                            : "Midea LAN")
                    : "Wi-Fi";
            pillBg = TINT; pillFg = accentInk();
        } else {
            pillLabel = d.optString("detail", "Wi-Fi");
            if (pillLabel.length() > 18) pillLabel = "Wi-Fi";
            pillBg = CHIP; pillFg = SUB;
        }
        if (!pillLabel.isEmpty()) head.addView(
                ghPill(pillLabel, pillBg, pillFg));
        card.addView(head);
        boolean light = "light".equals(cat);
        TextView status = text("humidifier".equals(cat)
                ? humidifierHint(d)
                : cast ? (tv
                ? "Tap What's on to see what the TV is playing"
                : "Tap Status to ask it what's on")
                : light ? googleHomeLightHint(d)
                : "Visible on Wi-Fi — control in Google Home app",
                13, SUB, false);
        card.addView(status, lp(-1, -2, 10));
        if ("humidifier".equals(cat)) {
            addHumidifierControls(card, d, status);
        } else if (light) {
            addGoogleHomeLightControls(card, d, status);
        } else if (cast && tv) {
            // TV layout: Play/Pause is the big control, what's-on
            // and stop beside it, volume underneath, then the full
            // TV remote integration.
            LinearLayout r1 = row();
            Button playPause = btn("Play / Pause", BLUE,
                    onAccent(), 99);
            playPause.setTextSize(16);
            playPause.setOnClickListener(
                    v -> castCommand(d, "playpause", status));
            r1.addView(playPause,
                    new LinearLayout.LayoutParams(0, dp(54), 2));
            Button st = btn("What's on", CHIP, INK, 99);
            LinearLayout.LayoutParams stp =
                    new LinearLayout.LayoutParams(0, dp(54), 1);
            stp.leftMargin = dp(8); st.setLayoutParams(stp);
            st.setOnClickListener(v -> castCommand(d, "status",
                    status));
            r1.addView(st);
            card.addView(r1, lp(-1, -2, 12));
            LinearLayout r2 = row();
            Button volDown = btn("Vol −", CHIP, INK, 99);
            volDown.setOnClickListener(
                    v -> castCommand(d, "voldown", status));
            r2.addView(volDown,
                    new LinearLayout.LayoutParams(0, dp(48), 1));
            Button mute = btn("Mute", CHIP, INK, 99);
            LinearLayout.LayoutParams mp =
                    new LinearLayout.LayoutParams(0, dp(48), 1);
            mp.leftMargin = dp(8); mute.setLayoutParams(mp);
            mute.setOnClickListener(v -> castCommand(d, "mute",
                    status));
            r2.addView(mute);
            Button volUp = btn("Vol +", CHIP, INK, 99);
            LinearLayout.LayoutParams vp =
                    new LinearLayout.LayoutParams(0, dp(48), 1);
            vp.leftMargin = dp(8); volUp.setLayoutParams(vp);
            volUp.setOnClickListener(v -> castCommand(d, "volup",
                    status));
            r2.addView(volUp);
            Button stop = btn("Stop casting", CHIP, RED, 99);
            LinearLayout.LayoutParams sp =
                    new LinearLayout.LayoutParams(0, dp(48), 1);
            sp.leftMargin = dp(8); stop.setLayoutParams(sp);
            stop.setOnClickListener(v -> castCommand(d, "stop",
                    status));
            r2.addView(stop);
            card.addView(r2, lp(-1, -2, 8));
            // TV integration: open the saved Smart TV remote for
            // this set if there is one (same IP or name), else
            // jump into Smart TV setup to add it as a full TV
            // (D-pad, inputs, apps) -- Cast alone is play/pause/
            // volume for whatever is casting.
            int match = -1;
            for (int i = 0; i < saved.size(); i++) {
                JSONObject r = saved.get(i);
                JSONObject sm = r.optJSONObject("smart");
                String rip = sm != null ? sm.optString("ip")
                        : r.optString("ip");
                JSONObject nl = r.optJSONObject("netLink");
                if (nl != null && !nl.optString("ip").isEmpty())
                    rip = nl.optString("ip");
                if ((!d.optString("ip").isEmpty()
                        && d.optString("ip").equals(rip))
                        || d.optString("name").equalsIgnoreCase(
                                r.optString("name"))) {
                    match = i; break;
                }
            }
            final int fmatch = match;
            Button tvRemote = btn(match >= 0
                    ? "Open TV remote" : "Add as Smart TV (full remote)",
                    CHIP, INK, 99);
            tvRemote.setOnClickListener(v -> {
                if (fmatch >= 0) showPad(fmatch);
                else showSmartTvSetup("androidtv", d.optString("ip"),
                        d.optString("name"));
            });
            card.addView(tvRemote, lp(-1, dp(50), 10));
        } else if (cast) {
            // Speaker / group / display layout: volume first and
            // big, playback underneath.
            LinearLayout r1 = row();
            Button volDown = btn("Vol −", CHIP, INK, 99);
            volDown.setTextSize(16);
            volDown.setOnClickListener(
                    v -> castCommand(d, "voldown", status));
            r1.addView(volDown,
                    new LinearLayout.LayoutParams(0, dp(54), 1));
            Button mute = btn("Mute", CHIP, INK, 99);
            LinearLayout.LayoutParams mp =
                    new LinearLayout.LayoutParams(0, dp(54), 1);
            mp.leftMargin = dp(8); mute.setLayoutParams(mp);
            mute.setOnClickListener(v -> castCommand(d, "mute",
                    status));
            r1.addView(mute);
            Button volUp = btn("Vol +", CHIP, INK, 99);
            volUp.setTextSize(16);
            LinearLayout.LayoutParams vp =
                    new LinearLayout.LayoutParams(0, dp(54), 1);
            vp.leftMargin = dp(8); volUp.setLayoutParams(vp);
            volUp.setOnClickListener(v -> castCommand(d, "volup",
                    status));
            r1.addView(volUp);
            card.addView(r1, lp(-1, -2, 12));
            LinearLayout r2 = row();
            Button playPause = btn("Play / Pause", BLUE,
                    onAccent(), 99);
            playPause.setOnClickListener(
                    v -> castCommand(d, "playpause", status));
            r2.addView(playPause,
                    new LinearLayout.LayoutParams(0, dp(48), 2));
            Button st = btn("Status", CHIP, INK, 99);
            LinearLayout.LayoutParams stp =
                    new LinearLayout.LayoutParams(0, dp(48), 1);
            stp.leftMargin = dp(8); st.setLayoutParams(stp);
            st.setOnClickListener(v -> castCommand(d, "status",
                    status));
            r2.addView(st);
            Button stop = btn("Stop", CHIP, RED, 99);
            LinearLayout.LayoutParams sp =
                    new LinearLayout.LayoutParams(0, dp(48), 1);
            sp.leftMargin = dp(8); stop.setLayoutParams(sp);
            stop.setOnClickListener(v -> castCommand(d, "stop",
                    status));
            r2.addView(stop);
            card.addView(r2, lp(-1, -2, 8));
        } else {
            boolean hueBridge = "huebridge".equals(kind);
            Button openApp = btn(hueBridge
                    ? "Pair Hue bulbs (Smart lights)"
                    : "Control in Google Home app",
                    CHIP, INK, 99);
            openApp.setOnClickListener(v -> {
                if (hueBridge) showHueSetup();
                else openGoogleHomeApp();
            });
            card.addView(openApp, lp(-1, dp(48), 12));
        }
        return card;
    }
    // ---------- Google Home bulbs (v7.31) ----------
    // Game-room bulbs in Google Home, found + controlled every
    // local way: WiZ / Yeelight / LIFX / Govee LAN (no account),
    // Tuya/Smart Life discovery + local control with its local key,
    // Matter/HomeKit/Hue/Xiaomi shown honestly where local control
    // needs commissioning/pairing this app can't claim.
    String googleHomeLightBrand(JSONObject d) {
        String b = d.optString("brand");
        if (!b.isEmpty()) return b;
        return d.optString("model");
    }
    boolean googleHomeLightControllable(JSONObject d) {
        String b = googleHomeLightBrand(d);
        if (b.equals("Hubspace")) return hubspaceSignedIn();
        return b.equals("WiZ") || b.equals("Yeelight")
                || b.equals("LIFX") || b.equals("Govee")
                || b.equals("Kasa") || b.equals("Shelly")
                || b.equals("WLED") || b.equals("MagicHome")
                || b.equals("Elgato") || b.equals("Tasmota")
                || (b.equals("Tuya") && !loadSecret(
                        "tuya_key_" + d.optString("deviceId")).isEmpty());
    }
    String googleHomeLightHint(JSONObject d) {
        String b = googleHomeLightBrand(d);
        if (b.equals("Hubspace"))
            return hubspaceSignedIn()
                    ? "EcoSmart via Hubspace cloud — control it "
                            + "right here"
                    : "EcoSmart via Hubspace — sign in above to "
                            + "control it here";
        if (b.equals("Tuya") && !googleHomeLightControllable(d))
            return "Found locally — paste its Tuya local key once "
                    + "to control it here, or use Google Home";
        if (b.equals("Matter"))
            return "Matter bulb — visible here; control needs it "
                    + "commissioned into this app or Google Home";
        if (b.equals("HomeKit"))
            return "HomeKit bulb — visible here; control in "
                    + "Google Home / Apple Home";
        return "Local bulb — control it right here";
    }
    /** Temp saved-light JSON for a Google Home bulb row, so the
     *  existing smartSend dispatch drives it. */
    JSONObject googleHomeLightJson(JSONObject d) {
        JSONObject r = newLight(googleHomeLightBrand(d),
                d.optString("name", "Light"), d.optString("ip"),
                d.optString("sku"), d.optString("deviceId"));
        try {
            r.put("brightness", Math.max(10,
                    d.optInt("brightness", 100)));
            if (googleHomeLightBrand(d).equals("Tuya"))
                r.put("token", loadSecret(
                        "tuya_key_" + d.optString("deviceId")));
            if (googleHomeLightBrand(d).equals("Hubspace"))
                r.put("hubspace", d.optJSONObject("hubspace"));
        } catch (Exception ignored) {}
        return r;
    }
    void googleHomeLightSend(JSONObject d, String action, int v1,
                             int v2, int v3, TextView status) {
        JSONObject r = googleHomeLightJson(d);
        status.setText("Sending to " + d.optString("name") + "…");
        smartSend(r, action, v1, v2, v3, err -> {
            if (err == null) {
                status.setText(d.optString("name") + " — done");
                try {
                    if (action.equals("power"))
                        d.put("on", v1 == 1);
                    if (action.equals("brightness"))
                        d.put("brightness", v1);
                } catch (Exception ignored) {}
                saveGoogleHomeDevices();
            } else status.setText(googleHomeLightBrand(d)
                    .equals("Hubspace")
                    ? "Hubspace didn't answer (" + err + ")"
                    : "No reply — same Wi-Fi? "
                    + (googleHomeLightBrand(d).equals("Yeelight")
                    ? "Yeelight LAN Control on? " : "") + "(" + err + ")");
        });
    }
    void addGoogleHomeLightControls(LinearLayout card, JSONObject d,
                                    TextView status) {
        if (!googleHomeLightControllable(d)) {
            if (googleHomeLightBrand(d).equals("Hubspace")) {
                Button signIn = btn("Sign in to Hubspace", BLUE,
                        onAccent(), 99);
                signIn.setOnClickListener(
                        v -> showHubspaceSignIn());
                card.addView(signIn, lp(-1, dp(52), 12));
            }
            if (googleHomeLightBrand(d).equals("Tuya")) {
                Button key = btn("Enter Tuya local key", BLUE,
                        onAccent(), 99);
                key.setOnClickListener(v -> showTuyaKeyDialog(d));
                card.addView(key, lp(-1, dp(52), 12));
            }
            Button openApp = btn("Control in Google Home app",
                    CHIP, INK, 99);
            openApp.setOnClickListener(v -> openGoogleHomeApp());
            card.addView(openApp, lp(-1, dp(48), 8));
            return;
        }
        LinearLayout r1 = row();
        Button on = btn("On", BLUE, onAccent(), 99);
        on.setTextSize(16);
        on.setOnClickListener(v -> googleHomeLightSend(
                d, "power", 1, 0, 0, status));
        r1.addView(on, new LinearLayout.LayoutParams(0, dp(54), 1));
        Button off = btn("Off", CHIP, RED, 99);
        off.setTextSize(16);
        LinearLayout.LayoutParams offp =
                new LinearLayout.LayoutParams(0, dp(54), 1);
        offp.leftMargin = dp(8); off.setLayoutParams(offp);
        off.setOnClickListener(v -> googleHomeLightSend(
                d, "power", 0, 0, 0, status));
        r1.addView(off);
        Button dim = btn("Dim −", CHIP, INK, 99);
        dim.setSingleLine(true);
        LinearLayout.LayoutParams dimp =
                new LinearLayout.LayoutParams(0, dp(48), 1);
        dimp.leftMargin = dp(8); dim.setLayoutParams(dimp);
        dim.setOnClickListener(v -> googleHomeLightSend(d,
                "brightness",
                Math.max(10, d.optInt("brightness", 100) - 20),
                0, 0, status));
        r1.addView(dim);
        Button bright = btn("Bright +", CHIP, INK, 99);
        bright.setSingleLine(true);
        LinearLayout.LayoutParams brp =
                new LinearLayout.LayoutParams(0, dp(48), 1);
        brp.leftMargin = dp(8); bright.setLayoutParams(brp);
        bright.setOnClickListener(v -> googleHomeLightSend(d,
                "brightness",
                Math.min(100, d.optInt("brightness", 100) + 20),
                0, 0, status));
        r1.addView(bright);
        card.addView(r1, lp(-1, -2, 12));
        // 2 balanced rows of 3 roomy preset pills (no mid-word wrapping).
        String[][] presets = {{"Warm", "k:2700"}, {"Daylight", "k:5000"},
                {"Red", "255,40,40"}, {"Green", "40,255,90"},
                {"Blue", "60,90,255"}, {"Purple", "170,60,255"}};
        for (int rowStart = 0; rowStart < presets.length; rowStart += 3) {
            LinearLayout r2 = row();
            for (int pi = rowStart; pi < Math.min(rowStart + 3, presets.length); pi++) {
                final String[] preset = presets[pi];
                Button b = btn(preset[0], CHIP, INK, 99);
                b.setSingleLine(true);
                b.setTextSize(13);
                LinearLayout.LayoutParams bp =
                        new LinearLayout.LayoutParams(0, dp(44), 1);
                if (r2.getChildCount() > 0) bp.leftMargin = dp(8);
                b.setLayoutParams(bp);
                b.setOnClickListener(v -> {
                    if (preset[1].startsWith("k:"))
                        googleHomeLightSend(d, "kelvin",
                                Integer.parseInt(preset[1].substring(2)),
                                0, 0, status);
                    else {
                        String[] rgb = preset[1].split(",");
                        googleHomeLightSend(d, "color",
                                Integer.parseInt(rgb[0]),
                                Integer.parseInt(rgb[1]),
                                Integer.parseInt(rgb[2]), status);
                    }
                });
                r2.addView(b);
            }
            card.addView(r2, lp(-1, -2, 8));
        }
        // Keep it: save into Smart lights for the full pad/rooms/
        // widgets, or open the saved one.
        int match = -1;
        for (int i = 0; i < lights.size(); i++) {
            JSONObject e = lights.get(i);
            if (e.optString("brand").equals(googleHomeLightBrand(d))
                    && ((!d.optString("deviceId").isEmpty()
                    && d.optString("deviceId").equals(
                            e.optString("deviceId")))
                    || (!d.optString("ip").isEmpty()
                    && d.optString("ip").equals(e.optString("ip"))))) {
                match = i; break;
            }
        }
        final int fmatch = match;
        Button keep = btn(match >= 0 ? "Open in Smart lights"
                : "Add to Smart lights (full controls)",
                CHIP, INK, 99);
        keep.setOnClickListener(v -> {
            if (fmatch >= 0) showLight(fmatch);
            else {
                JSONObject savedLight =
                        addLight(googleHomeLightJson(d));
                toast("Added " + savedLight.optString("name"));
                showLight(lights.indexOf(savedLight));
            }
        });
        card.addView(keep, lp(-1, dp(50), 10));
    }
    void showTuyaKeyDialog(JSONObject d) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(14), dp(22), dp(4));
        box.addView(text("Tuya bulbs need their 16-character local "
                + "key for local control — Tuya only shows it in a "
                + "free Tuya IoT Platform project (iot.tuya.com: "
                + "Cloud > your project > Devices, after linking "
                + "your Smart Life account). Paste it once; it is "
                + "stored encrypted on this phone only, never "
                + "exported. No key? Google Home still controls it.",
                14, SUB, false));
        EditText et = setupInput("Local key (16 characters)", false);
        box.addView(et, lp(-1, -2, 12));
        AlertDialog dialog = themedDialog()
                .setTitle("Tuya local key — " + d.optString("name"))
                .setView(box)
                .setPositiveButton("Save key", null)
                .setNegativeButton("Cancel", null).create();
        dialog.setOnShowListener(dlg -> {
            styleOledDialog(dialog); styleDialogButtons(dialog, false);
            dialog.getButton(DialogInterface.BUTTON_POSITIVE)
                    .setOnClickListener(v -> {
                        String key = et.getText().toString().trim();
                        if (key.length() < 8) {
                            toast("That key looks too short");
                            return;
                        }
                        storeSecret("tuya_key_"
                                + d.optString("deviceId"), key);
                        dialog.dismiss();
                        toast("Key saved — try On");
                        rebuildKeepingScroll(this::showGoogleHome);
                    });
        });
        dialog.show();
    }
    // ---------- EcoSmart / Hubspace (v7.32) ----------
    // Justin's GameRoom bulbs are EcoSmart, connected through
    // Hubspace (Home Depot / Afero). Research: Afero has NO local
    // protocol -- device -> hub -> cloud by design, every public
    // integration is cloud_polling. So this signs in to Hubspace
    // itself (same Keycloak + semantics API the Hubspace app
    // uses). Password is used once and never stored; only the
    // OAuth refresh token is kept, encrypted in the secret store.
    boolean hubspaceSignedIn() {
        return !loadSecret("hubspace_refresh").isEmpty();
    }
    // ---------- Universal bulb sign-in (v7.34) ----------
    // Justin: "make a universal sign in for all of them maybe and
    // I'll try it out with HubSpace." One Bulb accounts screen for
    // every bulb app: Hubspace is the first real sign-in (tested
    // with his GameRoom EcoSmart bulbs), Govee is paste-key, Hue/
    // Nanoleaf/Razer pair once, Tuya family is local-key, local
    // brands need nothing, cloud-only apps are listed honestly
    // as Google-Home-route. Catalog/status wording:
    // BulbAccountsProtocol.
    boolean[] bulbAccountFlags() {
        boolean[] f = new boolean[
                BulbAccountsProtocol.SERVICES.length];
        for (int i = 0; i < f.length; i++)
            f[i] = bulbAccountConnected(
                    BulbAccountsProtocol.SERVICES[i][0]);
        return f;
    }
    boolean bulbAccountConnected(String id) {
        if (id.equals("hubspace")) return hubspaceSignedIn();
        if (id.equals("govee"))
            return !loadSecret("govee_api_key").isEmpty();
        if (id.equals("hue")) {
            String ip = prefs.getString("hue_bridge_ip", "");
            return !ip.isEmpty()
                    && !prefs.getString("hue_user_" + ip, "")
                            .isEmpty();
        }
        if (id.equals("nanoleaf") || id.equals("razer")) {
            String brand = id.equals("nanoleaf")
                    ? "Nanoleaf" : "Razer Chroma";
            for (JSONObject e : lights)
                if (brand.equals(e.optString("brand")))
                    return true;
            return false;
        }
        if (id.equals("tuya")) return tuyaKeyCount() > 0;
        return false;
    }
    int tuyaKeyCount() {
        int n = 0;
        for (String k : prefs.getAll().keySet())
            if (k.startsWith("tuya_key_")
                    && !loadSecret(k).isEmpty()) n++;
        return n;
    }
    String bulbAccountDetail(String id) {
        if (id.equals("hubspace"))
            return prefs.getString("hubspace_email", "");
        if (id.equals("hue"))
            return prefs.getString("hue_bridge_ip", "");
        if (id.equals("tuya"))
            return Integer.toString(tuyaKeyCount());
        return "";
    }
    /** Universal card on the Google Home tab: summary + entry. */
    View universalBulbCard() {
        int[] sum = BulbAccountsProtocol.connectedSummary(
                bulbAccountFlags());
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ghCardBg());
        card.setPadding(dp(22), dp(20), dp(22), dp(20));
        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        IconView icon = new IconView(this, "light", 0xFFF9AB00,
                blend(0xFFF9AB00, CARD, darkMode ? 0.25f : 0.15f),
                99, null);
        icon.setLayoutParams(new LinearLayout.LayoutParams(
                dp(50), dp(50)));
        icon.setClickable(false); icon.setFocusable(false);
        icon.setImportantForAccessibility(
                View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        head.addView(icon);
        LinearLayout headText = new LinearLayout(this);
        headText.setOrientation(LinearLayout.VERTICAL);
        headText.setPadding(dp(14), 0, 0, 0);
        LinearLayout titleRow = row();
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView ubTitle = text("All bulb & smart apps", 17, INK, true);
        ubTitle.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        titleRow.addView(ubTitle);
        TextView ubPill = ghPill(sum[0] + "/" + sum[1] + " linked",
                TINT, accentInk());
        ubPill.setSingleLine(true);
        titleRow.addView(ubPill);
        headText.addView(titleRow);
        headText.addView(text("Govee, Hue, Tuya/Smart Life, WiZ, Yeelight, "
                + "LIFX, Nanoleaf & cloud-only apps.", 13, SUB, false),
                lp(-1, -2, 4));
        headText.setLayoutParams(new LinearLayout.LayoutParams(
                0, -2, 1));
        head.addView(headText);
        card.addView(head, lp(-1, -2, 12));
        card.addView(text(hubspaceSignedIn()
                ? "Hubspace is signed in"
                        + (prefs.getString("hubspace_email", "")
                                .isEmpty() ? ""
                                : " as " + prefs.getString(
                                        "hubspace_email", ""))
                        + " — tap Test & refresh on its card below "
                        + "or in Bulb accounts to prove it."
                : "Start with Hubspace below (EcoSmart GameRoom "
                        + "bulbs), then connect any other bulb apps "
                        + "you own from the same screen.",
                14, SUB, false), lp(-1, -2, 10));
        Button open = btn("Open Bulb accounts", BLUE,
                onAccent(), 99);
        open.setOnClickListener(v -> showBulbAccounts());
        card.addView(open, lp(-1, dp(52), 12));
        return card;
    }
    void showBulbAccounts() {
        backAction = this::showGoogleHome;
        loadGoogleHomeDevices();
        LinearLayout l = root();
        l.addView(header("Bulb accounts", this::showGoogleHome));
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setBackground(ghCardBg());
        hero.setPadding(dp(20), dp(16), dp(20), dp(18));
        int[] sum = BulbAccountsProtocol.connectedSummary(
                bulbAccountFlags());
        hero.addView(text("Universal bulb sign-in", 20, INK, true),
                lp(-1, -2, 12));
        hero.addView(text("Every bulb app in one place. Some sign "
                + "in (Hubspace), some paste a key once (Govee, "
                + "Tuya), some pair on your Wi-Fi (Hue, Nanoleaf), "
                + "some need nothing at all — and cloud-only apps "
                + "are labelled honestly as Google-Home-route "
                + "instead of a fake password box. Passwords are "
                + "never stored; keys/tokens stay encrypted on "
                + "this phone.", 14, SUB, false), lp(-1, -2, 8));
        LinearLayout pills = row();
        TextView connectedPill = ghPill(sum[0] + " of " + sum[1]
                + " connected", TINT, accentInk());
        pills.addView(connectedPill);
        TextView hubPill = ghPill(hubspaceSignedIn()
                ? "Hubspace signed in" : "Hubspace not signed in",
                hubspaceSignedIn()
                        ? blend(GH_GREEN, CARD,
                                darkMode ? 0.30f : 0.16f) : CHIP,
                hubspaceSignedIn()
                        ? (darkMode ? 0xFF81C995 : 0xFF137333)
                        : SUB);
        LinearLayout.LayoutParams hpp2 =
                new LinearLayout.LayoutParams(-2, -2);
        hpp2.leftMargin = dp(6); hubPill.setLayoutParams(hpp2);
        pills.addView(hubPill);
        hero.addView(pills, lp(-1, -2, 12));
        l.addView(hero, lp(-1, -2, 14));
        String[][] groups = {
                {"signin", "Sign in once"},
                {"apikey", "Paste a key once"},
                {"pair", "Pair once on your Wi-Fi"},
                {"localkey", "Found locally, key once"},
                {"local", "No sign-in needed"},
                {"googlehome", "Via Google Home (honest route)"}};
        for (String[] group : groups) {
            boolean any = false;
            for (String[] svc : BulbAccountsProtocol.SERVICES)
                if (svc[2].equals(group[0])) any = true;
            if (!any) continue;
            l.addView(text(group[1], 17, INK, true),
                    lp(-1, -2, 20));
            for (String[] svc : BulbAccountsProtocol.SERVICES)
                if (svc[2].equals(group[0]))
                    l.addView(bulbAccountRow(svc), lp(-1, -2, 10));
        }
        setContentView(scroll(l));
    }
    View bulbAccountRow(String[] svc) {
        final String id = svc[0];
        boolean connected = bulbAccountConnected(id);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ghCardBg());
        card.setPadding(dp(20), dp(18), dp(20), dp(18));
        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        int dot = id.equals("hubspace") ? accentInk()
                : id.equals("govee") ? 0xFF00B4A2
                : id.equals("hue") ? 0xFFFF6D01
                : id.equals("tuya") ? 0xFFFF5A00
                : id.equals("googlehome") ? SUB : 0xFFF9AB00;
        IconView icon = new IconView(this,
                id.equals("googlehome") ? "googlehome" : "light",
                dot, blend(dot, CARD, darkMode ? 0.25f : 0.15f),
                99, null);
        icon.setLayoutParams(new LinearLayout.LayoutParams(
                dp(50), dp(50)));
        icon.setClickable(false); icon.setFocusable(false);
        icon.setImportantForAccessibility(
                View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        head.addView(icon);
        LinearLayout headText = new LinearLayout(this);
        headText.setOrientation(LinearLayout.VERTICAL);
        headText.setPadding(dp(14), 0, 0, 0);
        headText.addView(fitTitle(svc[1], 17, INK));
        headText.addView(text(svc[3], 13, SUB, false));
        headText.setLayoutParams(new LinearLayout.LayoutParams(
                0, -2, 1));
        head.addView(headText);
        boolean good = connected
                || svc[2].equals("local");
        head.addView(ghPill(BulbAccountsProtocol.statusLabel(id,
                connected, bulbAccountDetail(id)),
                good ? blend(GH_GREEN, CARD,
                        darkMode ? 0.30f : 0.16f) : CHIP,
                good ? (darkMode ? 0xFF81C995 : 0xFF137333)
                        : SUB));
        card.addView(head);
        card.addView(text(svc[4], 14, SUB, false), lp(-1, -2, 10));
        LinearLayout actions = row();
        Button primary = btn(BulbAccountsProtocol.actionLabel(id,
                connected), BLUE, onAccent(), 99);
        primary.setOnClickListener(v -> bulbAccountAction(id));
        actions.addView(primary,
                new LinearLayout.LayoutParams(0, dp(50), 1));
        // Secondary route where one honestly exists.
        String secondary = null;
        if (id.equals("hubspace") && connected)
            secondary = "Sign out";
        else if (id.equals("govee"))
            secondary = connected ? "Remove key" : "Govee setup";
        else if (id.equals("tuya") || id.equals("local"))
            secondary = "Google Home tab";
        if (secondary != null) {
            Button sec = btn(secondary, CHIP,
                    secondary.equals("Sign out")
                            || secondary.equals("Remove key")
                            ? RED : INK, 99);
            LinearLayout.LayoutParams sp =
                    new LinearLayout.LayoutParams(0, dp(50), 1);
            sp.leftMargin = dp(8); sec.setLayoutParams(sp);
            final String secLabel = secondary;
            sec.setOnClickListener(v -> {
                if (secLabel.equals("Sign out")) {
                    storeSecret("hubspace_refresh", "");
                    storeSecret("hubspace_account", "");
                    prefs.edit().remove("hubspace_email").apply();
                    hubspaceBearer = ""; hubspaceBearerAt = 0;
                    toast("Signed out of Hubspace");
                    rebuildKeepingScroll(this::showBulbAccounts);
                } else if (secLabel.equals("Remove key")) {
                    storeSecret("govee_api_key", "");
                    toast("Govee API key removed");
                    rebuildKeepingScroll(this::showBulbAccounts);
                } else if (secLabel.equals("Govee setup")) {
                    showGoveeSetup(this::showBulbAccounts);
                } else {
                    showGoogleHome();
                }
            });
            actions.addView(sec);
        }
        card.addView(actions, lp(-1, -2, 12));
        return card;
    }
    void bulbAccountAction(String id) {
        if (id.equals("hubspace")) {
            if (hubspaceSignedIn())
                refreshHubspace(this::showBulbAccounts);
            else showHubspaceSignIn(this::showBulbAccounts);
        } else if (id.equals("govee")) {
            if (bulbAccountConnected("govee")) testGoveeKey();
            else showGoveeKeyDialog();
        } else if (id.equals("hue")) {
            showHueSetup(this::showBulbAccounts);
        } else if (id.equals("nanoleaf")) {
            showNanoleafSetup(this::showBulbAccounts);
        } else if (id.equals("razer")) {
            showRazerSetup(this::showBulbAccounts);
        } else if (id.equals("tuya") || id.equals("local")) {
            showGoogleHome();
            scanGoogleHome();
        } else if (id.equals("googlehome")) {
            openGoogleHomeApp();
        }
    }
    void showGoveeKeyDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(14), dp(22), dp(4));
        box.addView(text("In Govee Home: profile > Settings > "
                + "Apply for API key; Govee emails the key. Paste "
                + "it here — stored encrypted on this phone only, "
                + "sent only to Govee. LAN Control bulbs need no "
                + "key at all (Scan this Wi-Fi).",
                14, SUB, false));
        EditText et = setupInput("Govee API key", true);
        box.addView(et, lp(-1, -2, 12));
        AlertDialog dialog = themedDialog()
                .setTitle("Govee Home API key")
                .setView(box)
                .setPositiveButton("Save & test", null)
                .setNegativeButton("Cancel", null).create();
        dialog.setOnShowListener(dlg -> {
            styleOledDialog(dialog); styleDialogButtons(dialog, false);
            dialog.getButton(DialogInterface.BUTTON_POSITIVE)
                    .setOnClickListener(v -> {
                        String key = et.getText().toString().trim();
                        if (key.isEmpty()) {
                            toast("Paste your API key first");
                            return;
                        }
                        storeSecret("govee_api_key", key);
                        dialog.dismiss();
                        testGoveeKey();
                    });
        });
        dialog.show();
    }
    /** Prove a saved Govee key against Govee's own device list. */
    void testGoveeKey() {
        toast("Asking Govee…");
        bg(() -> {
            String msg;
            try {
                Map<String, String> h = new HashMap<>();
                h.put("Govee-API-Key", loadSecret("govee_api_key"));
                HttpRes res = http("GET", GoveeProtocol.CLOUD_BASE
                        + "/router/api/v1/user/devices", null, h);
                if (res.code >= 400)
                    throw new Exception("Govee said " + res.code
                            + " — check the key");
                int n = GoveeProtocol.parseCloudDevices(res.body)
                        .size();
                msg = "Govee key works — " + n + " device(s) on "
                        + "the account";
            } catch (Exception e) {
                msg = e.getMessage() == null
                        ? "Govee didn't answer" : e.getMessage();
            }
            final String fm = msg;
            onUi(() -> {
                toast(fm);
                rebuildKeepingScroll(this::showBulbAccounts);
            });
        });
    }
    View hubspaceCard() {
        boolean in = hubspaceSignedIn();
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ghCardBg());
        card.setPadding(dp(22), dp(20), dp(22), dp(20));
        LinearLayout hsHead = row();
        hsHead.setGravity(Gravity.CENTER_VERTICAL);
        hsHead.addView(text("EcoSmart / Hubspace bulbs", 17, INK, true));
        TextView hsPill = ghPill(in ? "Signed in" : "Cloud sign-in",
                in ? blend(GH_GREEN, CARD, darkMode ? 0.30f : 0.16f)
                        : CHIP,
                in ? (darkMode ? 0xFF81C995 : 0xFF137333) : SUB);
        LinearLayout.LayoutParams hpp =
                new LinearLayout.LayoutParams(-2, -2);
        hpp.leftMargin = dp(8); hsPill.setLayoutParams(hpp);
        hsHead.addView(hsPill);
        card.addView(hsHead);
        card.addView(text(in
                ? "Signed in to Hubspace"
                        + (prefs.getString("hubspace_email", "")
                                .isEmpty() ? ""
                                : " as " + prefs.getString(
                                        "hubspace_email", ""))
                        + ". Your EcoSmart bulbs (GameRoom) show "
                        + "under Lights & bulbs and control right "
                        + "here through the Hubspace cloud — "
                        + "Afero bulbs have no local protocol, "
                        + "cloud is the only way they answer."
                : "GameRoom-style EcoSmart bulbs live in Hubspace "
                        + "(Home Depot / Afero) and have no local "
                        + "protocol at all — they only answer "
                        + "through the Hubspace cloud. Sign in "
                        + "once here and they appear under Lights "
                        + "& bulbs with On/Off, Dim/Bright and "
                        + "colour presets. Your password is never "
                        + "stored; only an encrypted sign-in token "
                        + "stays on this phone.",
                14, SUB, false), lp(-1, -2, 8));
        LinearLayout r = row();
        if (!in) {
            Button signIn = btn("Sign in to Hubspace", BLUE,
                    onAccent(), 99);
            signIn.setOnClickListener(v -> showHubspaceSignIn());
            r.addView(signIn,
                    new LinearLayout.LayoutParams(0, dp(52), 1));
        } else {
            Button refresh = btn("Test & refresh bulbs", BLUE,
                    onAccent(), 99);
            refresh.setOnClickListener(v -> refreshHubspace());
            r.addView(refresh,
                    new LinearLayout.LayoutParams(0, dp(52), 1));
            Button out = btn("Sign out", CHIP, RED, 99);
            LinearLayout.LayoutParams op =
                    new LinearLayout.LayoutParams(0, dp(52), 1);
            op.leftMargin = dp(8); out.setLayoutParams(op);
            out.setOnClickListener(v -> {
                storeSecret("hubspace_refresh", "");
                storeSecret("hubspace_account", "");
                prefs.edit().remove("hubspace_email").apply();
                hubspaceBearer = ""; hubspaceBearerAt = 0;
                toast("Signed out of Hubspace");
                rebuildKeepingScroll(this::showGoogleHome);
            });
            r.addView(out);
        }
        card.addView(r, lp(-1, -2, 12));
        return card;
    }
    void showHubspaceSignIn() { showHubspaceSignIn(this::showGoogleHome); }
    void showHubspaceSignIn(Runnable after) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(14), dp(22), dp(4));
        box.addView(text("Use the same email + password as the "
                + "Hubspace app. It goes straight to Hubspace's "
                + "sign-in (accounts.hubspaceconnect.com) and is "
                + "never stored — only an encrypted refresh token "
                + "stays on this phone so you sign in once.",
                14, SUB, false));
        EditText email = setupInput("Hubspace email", false);
        email.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        String savedEmail = prefs.getString("hubspace_email", "");
        if (!savedEmail.isEmpty()) email.setText(savedEmail);
        box.addView(email, lp(-1, -2, 12));
        EditText pass = setupInput("Hubspace password", true);
        box.addView(pass, lp(-1, -2, 8));
        AlertDialog dialog = themedDialog()
                .setTitle("Sign in to Hubspace")
                .setView(box)
                .setPositiveButton("Sign in", null)
                .setNegativeButton("Cancel", null).create();
        dialog.setOnShowListener(dlg -> {
            styleOledDialog(dialog); styleDialogButtons(dialog, false);
            dialog.getButton(DialogInterface.BUTTON_POSITIVE)
                    .setOnClickListener(v -> {
                        String user = email.getText().toString()
                                .trim();
                        String pw = pass.getText().toString();
                        if (user.isEmpty() || pw.isEmpty()) {
                            toast("Email + password first");
                            return;
                        }
                        dialog.dismiss();
                        toast("Signing in to Hubspace…");
                        bg(() -> {
                            try {
                                hubspaceLogin(user, pw);
                                List<JSONObject> found =
                                        hubspaceFetchLights();
                                onUi(() -> {
                                    mergeHubspaceIntoTab(found);
                                    toast(found.isEmpty()
                                            ? "Signed in — no "
                                                    + "Hubspace "
                                                    + "lights on "
                                                    + "the account"
                                            : "Hubspace: " + found
                                                    .size()
                                                    + " bulb(s) "
                                                    + "added");
                                    rebuildKeepingScroll(after);
                                });
                            } catch (Exception e) {
                                onUi(() -> toast(e.getMessage()
                                        == null ? "Hubspace sign-in "
                                                + "failed"
                                        : e.getMessage()));
                            }
                        });
                    });
        });
        dialog.show();
    }
    void refreshHubspace() { refreshHubspace(this::showGoogleHome); }
    void refreshHubspace(Runnable rebuild) {
        toast("Asking Hubspace…");
        bg(() -> {
            try {
                List<JSONObject> found = hubspaceFetchLights();
                onUi(() -> {
                    mergeHubspaceIntoTab(found);
                    toast(found.isEmpty()
                            ? "No Hubspace lights on the account"
                            : "Hubspace: " + found.size()
                                    + " bulb(s)");
                    rebuildKeepingScroll(rebuild);
                });
            } catch (Exception e) {
                onUi(() -> toast(e.getMessage() == null
                        ? "Hubspace didn't answer" : e.getMessage()));
            }
        });
    }
    /** Replace the tab's Hubspace rows with a fresh fetch. */
    void mergeHubspaceIntoTab(List<JSONObject> found) {
        loadGoogleHomeDevices();
        List<JSONObject> keep = new ArrayList<>();
        for (JSONObject d : googleHomeDevices)
            if (!"Hubspace".equals(d.optString("brand")))
                keep.add(d);
        keep.addAll(found);
        googleHomeDevices.clear();
        googleHomeDevices.addAll(keep);
        saveGoogleHomeDevices();
    }
    void mergeHubspaceLight(Map<String, JSONObject> found,
                            JSONObject o) {
        synchronized (found) {
            found.put("light|Hubspace||" + o.optString("deviceId"),
                    o);
        }
    }
    /** Form POST that does not follow redirects (Keycloak login
     *  answers 302 to hubspace-app:// with the code). Returns
     *  {code, body, location, cookies}. */
    String[] hubspaceForm(String url, String body,
                          String cookie) throws Exception {
        HttpURLConnection c = (HttpURLConnection)
                new URL(url).openConnection();
        Compat.enableTls12(c);
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(10000); c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "Dart/3.0 (dart:io)");
        if (cookie != null && !cookie.isEmpty())
            c.setRequestProperty("Cookie", cookie);
        if (body != null) {
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type",
                    "application/x-www-form-urlencoded");
            try (OutputStream os = c.getOutputStream()) {
                os.write(body.getBytes(StandardCharsets.UTF_8));
            }
        }
        int code = c.getResponseCode();
        StringBuilder cookies = new StringBuilder();
        for (Map.Entry<String, List<String>> e
                : c.getHeaderFields().entrySet()) {
            if (e.getKey() == null
                    || !e.getKey().equalsIgnoreCase("Set-Cookie"))
                continue;
            for (String v : e.getValue()) {
                String pair = v.split(";", 2)[0];
                if (cookies.length() > 0) cookies.append("; ");
                cookies.append(pair);
            }
        }
        String location = c.getHeaderField("Location");
        InputStream in = code >= 400 ? c.getErrorStream()
                : c.getInputStream();
        String respBody = "";
        if (in != null) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            respBody = new String(bos.toByteArray(),
                    StandardCharsets.UTF_8);
        }
        c.disconnect();
        return new String[]{Integer.toString(code), respBody,
                location == null ? "" : location,
                cookies.toString()};
    }
    void hubspaceStoreTokens(String tokenJson, String email)
            throws Exception {
        String refresh = HubspaceProtocol.jsonString(tokenJson,
                "refresh_token");
        String bearer = HubspaceProtocol.bearerToken(tokenJson);
        if (refresh.isEmpty() || bearer.isEmpty())
            throw new Exception("Hubspace sign-in failed — "
                    + "check email/password");
        storeSecret("hubspace_refresh", refresh);
        hubspaceBearer = bearer;
        hubspaceBearerAt = System.currentTimeMillis();
        if (email != null && !email.isEmpty())
            prefs.edit().putString("hubspace_email", email).apply();
        // Resolve + stash the account id.
        Map<String, String> h = new HashMap<>();
        h.put("Authorization", "Bearer " + bearer);
        HttpRes me = http("GET", HubspaceProtocol.meUrl(), null, h);
        String account = HubspaceProtocol.accountId(me.body);
        if (!account.isEmpty())
            storeSecret("hubspace_account", account);
    }
    /** Sign in: password grant first (works for many accounts),
     *  then the app's own authorization-code + PKCE login form. */
    void hubspaceLogin(String user, String pass) throws Exception {
        String[] direct = hubspaceForm(HubspaceProtocol.TOKEN_URL,
                HubspaceProtocol.passwordGrantBody(user, pass), "");
        if ("200".equals(direct[0])) {
            hubspaceStoreTokens(direct[1], user);
            return;
        }
        String verifier = HubspaceProtocol.codeVerifier();
        String challenge = HubspaceProtocol.codeChallenge(verifier);
        String[] page = hubspaceForm(
                HubspaceProtocol.authPageUrl(challenge), null, "");
        String action = HubspaceProtocol.loginActionUrl(page[1]);
        if (action.isEmpty())
            throw new Exception(HubspaceProtocol.authError(
                    direct[1], Integer.parseInt(direct[0])));
        String[] login = hubspaceForm(action,
                HubspaceProtocol.loginFormBody(user, pass), page[3]);
        String code = HubspaceProtocol.codeFromLocation(login[2]);
        if (code.isEmpty()) {
            if (HubspaceProtocol.looksLikeOtpPage(login[1]))
                throw new Exception("Hubspace wants a one-time "
                        + "code for this account — turn off "
                        + "two-factor in the Hubspace app, or "
                        + "control these bulbs in Google Home");
            throw new Exception("Hubspace sign-in failed — "
                    + "check email/password");
        }
        String[] tokens = hubspaceForm(HubspaceProtocol.TOKEN_URL,
                HubspaceProtocol.codeGrantBody(code, verifier), "");
        if (!"200".equals(tokens[0]))
            throw new Exception(HubspaceProtocol.authError(
                    tokens[1], Integer.parseInt(tokens[0])));
        hubspaceStoreTokens(tokens[1], user);
    }
    /** Fresh bearer from the stored refresh token (cached ~50m). */
    synchronized String hubspaceBearer() throws Exception {
        if (!hubspaceBearer.isEmpty()
                && System.currentTimeMillis() - hubspaceBearerAt
                        < 50 * 60 * 1000L)
            return hubspaceBearer;
        String refresh = loadSecret("hubspace_refresh");
        if (refresh.isEmpty())
            throw new Exception("Sign in to Hubspace first "
                    + "(Google Home tab)");
        String[] tokens = hubspaceForm(HubspaceProtocol.TOKEN_URL,
                HubspaceProtocol.refreshGrantBody(refresh), "");
        if (!"200".equals(tokens[0]))
            throw new Exception("Hubspace sign-in expired — "
                    + "sign in again (Google Home tab)");
        String newRefresh = HubspaceProtocol.jsonString(tokens[1],
                "refresh_token");
        if (!newRefresh.isEmpty())
            storeSecret("hubspace_refresh", newRefresh);
        hubspaceBearer = HubspaceProtocol.bearerToken(tokens[1]);
        hubspaceBearerAt = System.currentTimeMillis();
        if (hubspaceBearer.isEmpty())
            throw new Exception("Hubspace sign-in expired — "
                    + "sign in again (Google Home tab)");
        return hubspaceBearer;
    }
    String hubspaceAccount() throws Exception {
        String account = loadSecret("hubspace_account");
        if (!account.isEmpty()) return account;
        Map<String, String> h = new HashMap<>();
        h.put("Authorization", "Bearer " + hubspaceBearer());
        HttpRes me = http("GET", HubspaceProtocol.meUrl(), null, h);
        account = HubspaceProtocol.accountId(me.body);
        if (account.isEmpty())
            throw new Exception("Hubspace account not found");
        storeSecret("hubspace_account", account);
        return account;
    }
    /** All light metadevices on the account, as Google Home tab
     *  rows (kind=light, brand=Hubspace) with per-device function
     *  instances + current state where the API reports it. */
    List<JSONObject> hubspaceFetchLights() throws Exception {
        Map<String, String> h = new HashMap<>();
        h.put("Authorization", "Bearer " + hubspaceBearer());
        HttpRes res = http("GET", HubspaceProtocol
                .metadevicesUrl(hubspaceAccount()), null, h);
        if (res.code >= 400)
            throw new Exception("Hubspace didn't answer (HTTP "
                    + res.code + ")");
        List<JSONObject> out = new ArrayList<>();
        JSONArray all = new JSONArray(res.body);
        for (int i = 0; i < all.length(); i++) {
            JSONObject m = all.optJSONObject(i);
            if (m == null) continue;
            if (!"metadevice.device".equals(m.optString("typeId")))
                continue;
            JSONObject desc = m.optJSONObject("description");
            JSONObject dev = desc == null ? null
                    : desc.optJSONObject("device");
            String deviceClass = dev == null ? ""
                    : dev.optString("deviceClass");
            if (!"light".equals(deviceClass)) continue;
            String child = m.optString("id");
            if (child.isEmpty()) continue;
            JSONObject o = new JSONObject();
            o.put("kind", "light");
            o.put("brand", "Hubspace");
            String name = m.optString("friendlyName");
            o.put("name", name.isEmpty()
                    ? "EcoSmart bulb" : name);
            String maker = dev.optString("manufacturerName");
            String model = dev.optString("model");
            o.put("model", model.isEmpty() ? "EcoSmart" : model);
            o.put("detail", (maker.isEmpty() ? "EcoSmart" : maker)
                    + " • Hubspace cloud");
            o.put("ip", "");
            o.put("sku", model);
            o.put("deviceId", child);
            o.put("brightness", 100);
            // Per-device function instances (never hard-coded:
            // power may be instance "light-power", etc.).
            JSONObject inst = new JSONObject();
            JSONArray fns = desc.optJSONArray("functions");
            if (fns != null)
                for (int j = 0; j < fns.length(); j++) {
                    JSONObject fn = fns.optJSONObject(j);
                    if (fn == null) continue;
                    String fc = fn.optString("functionClass");
                    if (fc.equals("power")
                            || fc.equals("brightness")
                            || fc.equals("color-rgb")
                            || fc.equals("color-temperature")
                            || fc.equals("color-mode"))
                        inst.put(fc, fn.optString(
                                "functionInstance"));
                }
            o.put("hubspace", inst);
            // Current state when expansions=state carried it.
            JSONObject state = m.optJSONObject("state");
            JSONArray values = state == null ? null
                    : state.optJSONArray("values");
            if (values != null)
                for (int j = 0; j < values.length(); j++) {
                    JSONObject v = values.optJSONObject(j);
                    if (v == null) continue;
                    if ("power".equals(v.optString("functionClass")))
                        o.put("on", "on".equals(
                                v.optString("value")));
                    if ("brightness".equals(
                            v.optString("functionClass")))
                        o.put("brightness", Math.max(1,
                                v.optInt("value", 100)));
                }
            out.add(o);
        }
        Collections.sort(out, (a, b) -> a.optString("name")
                .compareToIgnoreCase(b.optString("name")));
        return out;
    }
    void hubspaceSend(JSONObject r, String action, int v1, int v2,
                      int v3) throws Exception {
        JSONObject inst = r.optJSONObject("hubspace");
        String modeInst = inst != null && inst.has("color-mode")
                ? inst.optString("color-mode") : null;
        String payload = HubspaceProtocol.actionPayload(
                r.optString("deviceId"), action, v1, v2, v3,
                System.currentTimeMillis(),
                inst == null ? "" : inst.optString("power"),
                inst == null ? "" : inst.optString("brightness"),
                inst == null ? "" : inst.optString("color-rgb"),
                inst == null ? ""
                        : inst.optString("color-temperature"),
                modeInst);
        Map<String, String> h = new HashMap<>();
        h.put("Authorization", "Bearer " + hubspaceBearer());
        HttpRes res = http("PUT", HubspaceProtocol.stateUrl(
                hubspaceAccount(), r.optString("deviceId")),
                payload, h);
        if (res.code >= 400)
            throw new Exception("Hubspace rejected it (HTTP "
                    + res.code + ")");
    }
    SmartLightProtocol.State hubspaceFetchState(JSONObject r)
            throws Exception {
        SmartLightProtocol.State st = new SmartLightProtocol.State();
        if (!hubspaceSignedIn()) return st;
        Map<String, String> h = new HashMap<>();
        h.put("Authorization", "Bearer " + hubspaceBearer());
        HttpRes res = http("GET", HubspaceProtocol.stateUrl(
                hubspaceAccount(), r.optString("deviceId")),
                null, h);
        if (res.code >= 400) return st;
        JSONArray values = new JSONObject(res.body)
                .optJSONArray("values");
        if (values == null) return st;
        for (int i = 0; i < values.length(); i++) {
            JSONObject v = values.optJSONObject(i);
            if (v == null) continue;
            String fc = v.optString("functionClass");
            if (fc.equals("power")) {
                st.known = true;
                st.on = "on".equals(v.optString("value"));
            } else if (fc.equals("brightness")) {
                st.brightness = Math.max(1,
                        v.optInt("value", 100));
            } else if (fc.equals("color-temperature")) {
                st.kelvin = v.optInt("value", 0);
            }
        }
        return st;
    }
    // ---------- Midea MSmartHome sign-in + local control (v7.50) ----------
    // Justin Dec 24, 2026: "Use whatever API token whatever app
    // would need to use the sign in to it to be able to utilize
    // local LAN connection." So: sign in to MSmartHome (SmartHome
    // cloud) once, fetch the humidifier's per-device token/key,
    // verify it against the humidifier on Wi-Fi, store it only in
    // the encrypted secret store, and control locally from then
    // on. The password is never stored or logged; token/key are
    // never logged, shown, or put in diagnostics. Power/humidity
    // shown always come from a device reply, never assumed.
    boolean mideaSignedIn() {
        return !prefs.getString("midea_email", "").isEmpty();
    }
    boolean mideaDeviceIdValid(JSONObject d) {
        String id = d.optString("deviceId");
        return !id.isEmpty() && !"0".equals(id);
    }
    boolean mideaCanControl(JSONObject d) {
        if (!"midea".equals(d.optString("kind"))
                || !mideaDeviceIdValid(d)) return false;
        if ("2".equals(d.optString("protocol"))) return true;
        return prefs.getBoolean(
                "midea_linked_" + d.optString("deviceId"), false);
    }
    int mideaTypeOf(JSONObject d) {
        int t = MideaProtocol.typeFromHex(d.optString("type"));
        if (t != 0) return t;
        return d.optString("detail").toLowerCase(Locale.US)
                .contains("dehumid")
                ? MideaProtocol.TYPE_DEHUMIDIFIER
                : MideaProtocol.TYPE_HUMIDIFIER;
    }
    JSONObject firstMideaDevice() {
        loadGoogleHomeDevices();
        for (JSONObject d : googleHomeDevices)
            if ("midea".equals(d.optString("kind"))
                    && mideaDeviceIdValid(d)) return d;
        return null;
    }
    View mideaCard() {
        boolean in = mideaSignedIn();
        loadGoogleHomeDevices();
        boolean anyLinked = false;
        for (JSONObject d : googleHomeDevices)
            if (mideaCanControl(d)) anyLinked = true;
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ghCardBg());
        card.setPadding(dp(22), dp(20), dp(22), dp(20));
        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(text("Midea / MSmartHome humidifier", 17, INK,
                true));
        TextView pill = ghPill(anyLinked ? "Local ready"
                : in ? "Signed in" : "Cloud sign-in",
                anyLinked || in
                        ? blend(GH_GREEN, CARD,
                                darkMode ? 0.30f : 0.16f)
                        : CHIP,
                anyLinked || in
                        ? (darkMode ? 0xFF81C995 : 0xFF137333)
                        : SUB);
        LinearLayout.LayoutParams pp =
                new LinearLayout.LayoutParams(-2, -2);
        pp.leftMargin = dp(8); pill.setLayoutParams(pp);
        head.addView(pill);
        card.addView(head);
        String summary = prefs.getString("midea_cloud_summary", "");
        card.addView(text(!in && anyLinked
                ? "Your humidifier already answers locally "
                        + "(protocol V2 needs no token), so its "
                        + "controls work without signing in. "
                        + "Sign in only if you want the account "
                        + "linked here too."
                : in
                ? "Signed in to MSmartHome as "
                        + prefs.getString("midea_email", "") + ". "
                        + (anyLinked
                                ? "Its token/key is stored encrypted "
                                        + "on this phone and control "
                                        + "is local on your Wi-Fi — "
                                        + "no cloud round-trip. "
                                : "Scan Wi-Fi, then Re-link on the "
                                        + "humidifier card to fetch "
                                        + "its token/key and unlock "
                                        + "local control. ")
                        + (summary.isEmpty() ? "" : summary + " ")
                        + "Re-linking asks for the password again "
                        + "because it is never stored. Signing out "
                        + "clears the account and the stored "
                        + "token/key."
                : "Your Midea humidifier/dehumidifier answers on "
                        + "Wi-Fi, but protocol V3 needs the "
                        + "per-device token/key Midea's cloud "
                        + "issues to the MSmartHome (SmartHome) "
                        + "account it was paired to — a Google "
                        + "Home link alone isn't enough. Sign in "
                        + "once here, Couch Commander fetches and "
                        + "verifies that token/key, stores it "
                        + "encrypted on this phone, and then "
                        + "controls it locally. Your password is "
                        + "never stored.",
                14, SUB, false), lp(-1, -2, 8));
        LinearLayout r = row();
        Button main = btn(in ? "Re-link humidifier"
                : "Sign in to MSmartHome", BLUE, onAccent(), 99);
        main.setOnClickListener(v ->
                showMideaSignIn(firstMideaDevice()));
        r.addView(main, new LinearLayout.LayoutParams(0, dp(52), 1));
        if (in) {
            Button out = btn("Sign out", CHIP, RED, 99);
            LinearLayout.LayoutParams op =
                    new LinearLayout.LayoutParams(0, dp(52), 1);
            op.leftMargin = dp(8); out.setLayoutParams(op);
            out.setOnClickListener(v -> mideaSignOut());
            r.addView(out);
        }
        card.addView(r, lp(-1, -2, 12));
        return card;
    }
    void mideaSignOut() {
        loadGoogleHomeDevices();
        java.util.Set<String> ids = new HashSet<>();
        for (String id : prefs.getString("midea_linked_ids", "")
                .split(","))
            if (!id.trim().isEmpty()) ids.add(id.trim());
        for (JSONObject d : googleHomeDevices)
            if ("midea".equals(d.optString("kind"))
                    && mideaDeviceIdValid(d))
                ids.add(d.optString("deviceId"));
        SharedPreferences.Editor ed = prefs.edit();
        for (String id : ids) {
            storeSecret("midea_token_" + id, "");
            storeSecret("midea_key_" + id, "");
            ed.remove("midea_linked_" + id);
        }
        ed.remove("midea_email").remove("midea_cloud_summary")
                .remove("midea_linked_ids").apply();
        for (JSONObject d : googleHomeDevices) d.remove("linked");
        saveGoogleHomeDevices();
        mideaStates.clear();
        toast("Signed out of MSmartHome — account and stored "
                + "token/key cleared");
        rebuildKeepingScroll(this::showGoogleHome);
    }
    void showMideaSignIn(JSONObject device) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(14), dp(22), dp(4));
        box.addView(text("Use the same email + password as the "
                + "MSmartHome / SmartHome app account that owns "
                + "the humidifier. It goes straight to Midea's "
                + "sign-in and is never stored — only the "
                + "humidifier's token/key stays on this phone, "
                + "encrypted, so control is local after this. "
                + "If the humidifier isn't in that app yet, "
                + "pair it there first; a Google Home link "
                + "alone isn't enough. Midea allows one "
                + "sign-in at a time, so close the SmartHome "
                + "app, or leave it alone, while this links — "
                + "it may say the account was logged in "
                + "elsewhere, and that's expected.", 14, SUB,
                false));
        EditText email = setupInput("MSmartHome email", false);
        email.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        String saved = prefs.getString("midea_email", "");
        if (!saved.isEmpty()) email.setText(saved);
        box.addView(email, lp(-1, -2, 12));
        EditText pass = setupInput("MSmartHome password", true);
        box.addView(pass, lp(-1, -2, 8));
        AlertDialog dialog = themedDialog()
                .setTitle("Sign in to MSmartHome")
                .setView(box)
                .setPositiveButton("Sign in & link", null)
                .setNegativeButton("Cancel", null).create();
        dialog.setOnShowListener(dlg -> {
            styleOledDialog(dialog); styleDialogButtons(dialog,
                    false);
            dialog.getButton(DialogInterface.BUTTON_POSITIVE)
                    .setOnClickListener(v -> {
                        String user = email.getText().toString()
                                .trim();
                        String pw = pass.getText().toString();
                        if (user.isEmpty() || pw.isEmpty()) {
                            toast("Email + password first");
                            return;
                        }
                        pass.setText("");
                        dialog.dismiss();
                        toast("Signing in to MSmartHome…");
                        bg(() -> {
                            try {
                                String result =
                                        mideaSignInAndLink(user, pw,
                                                device);
                                onUi(() -> {
                                    if (activityGone()) return;
                                    rebuildKeepingScroll(
                                            this::showGoogleHome);
                                    mideaResultDialog(
                                            result.contains("Linked")
                                                    ? "MSmartHome linked"
                                                    : "MSmartHome sign-in",
                                            result);
                                });
                            } catch (Exception e) {
                                String msg = e.getMessage() == null
                                        ? "MSmartHome sign-in failed"
                                        : e.getMessage();
                                onUi(() -> {
                                    if (activityGone()) return;
                                    rebuildKeepingScroll(
                                            this::showGoogleHome);
                                    mideaResultDialog(
                                            "MSmartHome sign-in "
                                                    + "didn't finish",
                                            msg);
                                });
                            }
                        });
                    });
        });
        dialog.show();
    }
    void mideaResultDialog(String title, String msg) {
        AlertDialog d = themedDialog().setTitle(title)
                .setMessage(msg)
                .setPositiveButton("OK", null).create();
        d.setOnShowListener(x -> {
            styleOledDialog(d); styleDialogButtons(d, false);
        });
        d.show();
    }

    // ----- MSmartHome cloud (token/key fetch only) -----
    static final class MideaCloud {
        String account = "";
        String apiBase = MideaProtocol.DEFAULT_API_BASE;
        String uid = "";
        String accessToken = "";
        byte[] aesKey;
        byte[] aesIv;
    }
    interface MideaCall { String run() throws Exception; }
    interface MideaStage<T> { T run() throws Exception; }
    /** Post-login cloud call answered 40002: our session was
     * replaced. Midea allows one sign-in at a time, so a
     * successful /mj/user/login kicks the SmartHome app -- and
     * the app signing itself back in (background refresh or
     * the user opening it) invalidates our accessToken before
     * the appliance list / getToken lands. The credentials
     * were right; the fix is a fresh login and an immediate
     * retry of just the failed stage. Stage-labelled so a
     * final failure says where it died. */
    static final class MideaSessionExpired extends Exception {
        final String stage;
        MideaSessionExpired(String stage, String msg) {
            super(MideaProtocol.cloudErrorMessage(40002, msg)
                    + " (Failed at: " + stage + ", after "
                    + MIDEA_SESSION_ATTEMPTS + " attempts.)");
            this.stage = stage;
        }
    }
    /** Total attempts per post-login stage (initial + fresh
     * re-logins), with short backoff before each re-login so
     * the SmartHome app can settle before we sign in again
     * and immediately re-run the stage. */
    static final int MIDEA_SESSION_ATTEMPTS = 3;
    void mideaRelogin(MideaCloud s, String account,
                      String password, int attempt, String stage)
            throws Exception {
        try {
            Thread.sleep(attempt <= 2 ? 600L : 1200L);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new Exception("MSmartHome linking was "
                    + "interrupted while recovering the session "
                    + "at: " + stage + ". Try again with the "
                    + "SmartHome app closed.");
        }
        MideaCloud fresh;
        try {
            fresh = mideaCloudLogin(account, password);
        } catch (Exception e) {
            String m = e.getMessage() == null
                    ? "re-sign-in failed" : e.getMessage();
            throw new Exception(m + " (While re-signing in to "
                    + "recover the session at: " + stage + ".)");
        }
        // Same session object, fresh loginId-derived token:
        // callers holding s (list/link loops, tried-token set,
        // collected errors) keep their place; nothing local
        // is re-linked or re-stored.
        s.account = fresh.account;
        s.apiBase = fresh.apiBase;
        s.uid = fresh.uid;
        s.accessToken = fresh.accessToken;
        s.aesKey = fresh.aesKey;
        s.aesIv = fresh.aesIv;
    }
    /** Run one post-login stage; on 40002, transparently
     * re-login (credentials held only in memory for this
     * linking attempt, never stored/logged) and retry only
     * that stage, up to MIDEA_SESSION_ATTEMPTS total. */
    <T> T mideaWithSessionRetry(MideaCloud s, String account,
            String password, String stage, MideaStage<T> call)
            throws Exception {
        for (int attempt = 1; ; attempt++) {
            try {
                return call.run();
            } catch (MideaSessionExpired e) {
                if (attempt >= MIDEA_SESSION_ATTEMPTS) throw e;
                mideaRelogin(s, account, password, attempt + 1,
                        stage);
            }
        }
    }

    Map<String, String> mideaHeaders(String body, MideaCloud s) {
        String random = Long.toString(
                System.currentTimeMillis() / 1000L);
        Map<String, String> h = new HashMap<>();
        h.put("x-recipe-app", MideaProtocol.APP_ID);
        h.put("authorization",
                MideaProtocol.authorizationHeader());
        h.put("content-type", "application/json; charset=utf-8");
        h.put("secretVersion", "1");
        h.put("sign", MideaProtocol.sign(body, random));
        h.put("random", random);
        if (s != null && !s.uid.isEmpty()) h.put("uid", s.uid);
        if (s != null && !s.accessToken.isEmpty())
            h.put("accessToken", s.accessToken);
        return h;
    }
    /** POST JSON, return the reply body. Never logs the body:
     * requests carry password hashes, replies carry token/key. */
    String mideaHttpPost(String url, String body,
                         Map<String, String> headers)
            throws Exception {
        HttpURLConnection c = (HttpURLConnection)
                new URL(url).openConnection();
        Compat.enableTls12(c);
        c.setRequestMethod("POST");
        c.setConnectTimeout(10000); c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "Dart/3.0 (dart:io)");
        for (Map.Entry<String, String> e : headers.entrySet())
            c.setRequestProperty(e.getKey(), e.getValue());
        c.setDoOutput(true);
        try (OutputStream os = c.getOutputStream()) {
            os.write(body.getBytes(StandardCharsets.UTF_8));
        }
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream()
                : c.getInputStream();
        String resp = "";
        if (in != null) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            resp = new String(bos.toByteArray(),
                    StandardCharsets.UTF_8);
        }
        c.disconnect();
        if (resp.isEmpty())
            throw new Exception("MSmartHome cloud answered HTTP "
                    + code + " with no reply — check the phone's "
                    + "internet connection and try again.");
        return resp;
    }
    String mideaRetry9999(MideaCall call) throws Exception {
        String body = "";
        for (int attempt = 0; attempt < 3; attempt++) {
            body = call.run();
            if (MideaProtocol.errorCode(body) != 9999) return body;
            if (attempt < 2) {
                try {
                    Thread.sleep(700L * (attempt + 1));
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return body;
                }
            }
        }
        return body;
    }
    String mideaCloudPost(MideaCloud s, String endpoint,
                          String extraJson, boolean includeUid,
                          String clientTypeJson) throws Exception {
        return mideaRetry9999(() -> {
            String stamp = MideaProtocol.stampUtc(
                    System.currentTimeMillis());
            String reqId = MideaProtocol.reqIdRandom();
            String uid = includeUid && !s.uid.isEmpty()
                    ? s.uid : null;
            String body = "{" + MideaProtocol.generalJson(
                    s.account, uid, stamp, reqId, clientTypeJson)
                    + (extraJson == null ? "" : extraJson) + "}";
            return mideaHttpPost(
                    MideaProtocol.apiUrl(s.apiBase, endpoint),
                    body, mideaHeaders(body, s));
        });
    }
    String mideaCloudPost(MideaCloud s, String endpoint,
                          String extraJson) throws Exception {
        return mideaCloudPost(s, endpoint, extraJson, true, "\"1\"");
    }
    /** Post-login check: 40002 becomes MideaSessionExpired so
     * the stage can re-login and retry; anything else is the
     * usual plain-language error. */
    JSONObject mideaCheck(String body, String stage)
            throws Exception {
        if (MideaProtocol.errorCode(body) == 40002)
            throw new MideaSessionExpired(stage,
                    MideaProtocol.errorMsg(body));
        return mideaCheck(body);
    }
    JSONObject mideaCheck(String body) throws Exception {
        int code = MideaProtocol.errorCode(body);
        if (code != 0)
            throw new Exception(MideaProtocol.cloudErrorMessage(
                    code, MideaProtocol.errorMsg(body)));
        try {
            return new JSONObject(body);
        } catch (Exception e) {
            throw new Exception("MSmartHome cloud sent a reply "
                    + "Couch Commander couldn't read. Try again; "
                    + "if it keeps happening, the cloud API may "
                    + "have changed.");
        }
    }
    /** Best-effort regional reroute; default base on any failure. */
    void mideaReroute(MideaCloud s) {
        try {
            String extra = ",\"clientSrc\":8,\"userType\":\"0\""
                    + ",\"userName\":\""
                    + MideaProtocol.encryptAccountForRoute(
                            s.account) + "\"";
            String body = mideaCloudPost(s,
                    "/v1/unitcenter/router/user/name", extra,
                    false, "8");
            if (MideaProtocol.errorCode(body) == 0) {
                String base = MideaProtocol.apiBaseFromMasUrl(
                        MideaProtocol.jsonStringField(body,
                                "masUrl"));
                if (!base.isEmpty()) { s.apiBase = base; return; }
            }
        } catch (Exception ignored) {}
        try {
            String extra = ",\"userType\":\"0\",\"userName\":\""
                    + MideaProtocol.jsonEscape(s.account) + "\"";
            String body = mideaCloudPost(s,
                    "/v1/multicloud/platform/user/route", extra,
                    false, "\"1\"");
            if (MideaProtocol.errorCode(body) == 0) {
                String base = MideaProtocol.apiBaseFromMasUrl(
                        MideaProtocol.jsonStringField(body,
                                "masUrl"));
                if (!base.isEmpty()) s.apiBase = base;
            }
        } catch (Exception ignored) {}
    }
    MideaCloud mideaCloudLogin(String account, String password)
            throws Exception {
        MideaCloud s = new MideaCloud();
        s.account = account;
        mideaReroute(s);
        String idBody = mideaCloudPost(s, "/v1/user/login/id/get",
                ",\"loginAccount\":\""
                        + MideaProtocol.jsonEscape(account) + "\"",
                false, "\"1\"");
        JSONObject idJson = mideaCheck(idBody);
        JSONObject idData = idJson.optJSONObject("data");
        String loginId = idData == null ? ""
                : idData.optString("loginId");
        if (loginId.isEmpty())
            loginId = idJson.optString("loginId");
        if (loginId.isEmpty())
            throw new Exception(MideaProtocol.cloudErrorMessage(
                    3102, ""));
        final String loginIdFinal = loginId;
        String loginBody = mideaRetry9999(() -> {
            String stamp = MideaProtocol.stampUtc(
                    System.currentTimeMillis());
            String body = MideaProtocol.loginBody(account,
                    password, loginIdFinal, stamp,
                    MideaProtocol.reqIdRandom());
            return mideaHttpPost(MideaProtocol.apiUrl(s.apiBase,
                    "/mj/user/login"), body, mideaHeaders(body, s));
        });
        JSONObject loginJson = mideaCheck(loginBody);
        JSONObject data = loginJson.optJSONObject("data");
        if (data == null) data = loginJson;
        s.uid = data.optString("uid");
        s.accessToken = data.optString("accessToken");
        String randomData = data.optString("randomData");
        if (s.uid.isEmpty() || s.accessToken.isEmpty())
            throw new Exception("MSmartHome sign-in failed — "
                    + "check the email/password are the ones "
                    + "from the MSmartHome / SmartHome app that "
                    + "owns the humidifier.");
        try {
            byte[][] keys = MideaProtocol.aesKeysFromLogin(
                    s.accessToken, randomData);
            s.aesKey = keys[0]; s.aesIv = keys[1];
        } catch (Exception ignored) {
            // SN matching unavailable; name/type matching remains.
            s.aesKey = null; s.aesIv = null;
        }
        return s;
    }
    List<JSONObject> mideaListAppliances(MideaCloud s)
            throws Exception {
        String body = mideaCloudPost(s,
                "/v1/appliance/user/list/get", "");
        JSONObject json = mideaCheck(body,
                "listing your MSmartHome appliances");
        JSONObject data = json.optJSONObject("data");
        JSONArray list = data == null ? null
                : data.optJSONArray("list");
        if (list == null) list = json.optJSONArray("list");
        List<JSONObject> out = new ArrayList<>();
        if (list == null) return out;
        for (int i = 0; i < list.length(); i++) {
            JSONObject a = list.optJSONObject(i);
            if (a == null) continue;
            JSONObject o = new JSONObject();
            String id = a.optString("id");
            if (id.isEmpty()) id = a.optString("applianceCode");
            o.put("id", id);
            o.put("name", a.optString("name"));
            String rawType = a.optString("type").trim();
            if (rawType.equals("253")) rawType = "FD";
            else if (rawType.equals("161")) rawType = "A1";
            else if (rawType.equals("252")) rawType = "FC";
            o.put("type", MideaProtocol.normalizeType(rawType));
            o.put("modelNumber", a.optString("modelNumber"));
            o.put("onlineStatus", a.optString("onlineStatus"));
            String sn = a.optString("sn");
            String plainSn = "";
            if (!sn.isEmpty() && MideaProtocol.isHex(sn)
                    && s.aesKey != null && s.aesIv != null) {
                try {
                    plainSn = MideaProtocol.decryptSn(sn, s.aesKey,
                            s.aesIv);
                } catch (Exception ignored) {}
            } else if (!sn.isEmpty()
                    && !MideaProtocol.isHex(sn)) {
                plainSn = sn;
            }
            o.put("sn", plainSn);
            out.add(o);
        }
        return out;
    }
    String mideaApplianceSummary(List<JSONObject> appliances) {
        if (appliances.isEmpty())
            return "No appliances on that MSmartHome account.";
        StringBuilder sb = new StringBuilder();
        sb.append(appliances.size()).append(" appliance(s) on "
                + "the account");
        List<String> humid = new ArrayList<>();
        for (JSONObject a : appliances) {
            int t = MideaProtocol.typeFromHex(a.optString("type"));
            if (MideaProtocol.isHumidifierType(t)) {
                String name = a.optString("name").trim();
                humid.add((name.isEmpty()
                        ? "Midea " + MideaProtocol.typeLabel(t)
                        : name) + " (" + a.optString("type")
                        + ")");
            }
        }
        if (!humid.isEmpty()) {
            sb.append(": ");
            for (int i = 0; i < humid.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(humid.get(i));
            }
            sb.append(".");
        } else {
            sb.append(", but no humidifier/dehumidifier (FD/A1) "
                    + "among them — pair it in MSmartHome first.");
        }
        return sb.toString();
    }
    /** getToken for one udpid + applianceCode. Returns
     * {token,key,udpId} rows, udpId matches first. Errors are
     * collected (code/message only, never token values) --
     * except 40002, which throws MideaSessionExpired so the
     * caller re-logs in and retries this exact call instead
     * of collecting a dead-session error and trying the
     * remaining codes against it. */
    List<String[]> mideaGetToken(MideaCloud s, String udpid,
                                 String applianceCode,
                                 List<String> errors)
            throws Exception {
        List<String[]> out = new ArrayList<>();
        try {
            String extra = ",\"udpid\":\"" + udpid + "\""
                    + ",\"applianceCodes\":\""
                    + MideaProtocol.jsonEscape(applianceCode)
                    + "\"";
            String body = mideaCloudPost(s,
                    "/v1/iot/secure/getToken", extra);
            int code = MideaProtocol.errorCode(body);
            if (code == 40002)
                throw new MideaSessionExpired(
                        "fetching the humidifier token "
                                + "(getToken)",
                        MideaProtocol.errorMsg(body));
            if (code != 0) {
                String m = MideaProtocol.cloudErrorMessage(code,
                        MideaProtocol.errorMsg(body));
                if (!errors.contains(m)) errors.add(m);
                return out;
            }
            JSONObject data = new JSONObject(body)
                    .optJSONObject("data");
            JSONArray tokens = data == null ? null
                    : data.optJSONArray("tokenlist");
            if (tokens == null && data != null)
                tokens = data.optJSONArray("tokenList");
            if (tokens == null || tokens.length() == 0) {
                errors.add("Midea returned no token for this "
                        + "humidifier.");
                return out;
            }
            for (int i = 0; i < tokens.length(); i++) {
                JSONObject t = tokens.optJSONObject(i);
                if (t == null) continue;
                String token = t.optString("token").trim();
                String key = t.optString("key").trim();
                String gotUdp = t.optString("udpId").trim();
                if (!MideaProtocol.isHex(token)
                        || !MideaProtocol.isHex(key)
                        || token.length() < 32
                        || key.length() < 32) continue;
                String[] row = {token, key, gotUdp};
                if (gotUdp.equalsIgnoreCase(udpid)) out.add(0, row);
                else out.add(row);
            }
            if (out.isEmpty())
                errors.add("Midea returned a token in a shape "
                        + "Couch Commander couldn't use.");
        } catch (MideaSessionExpired e) {
            throw e;
        } catch (Exception e) {
            errors.add(e.getMessage() == null
                    ? "getToken failed" : e.getMessage());
        }
        return out;
    }
    void mideaRememberLinked(String deviceId) {
        java.util.Set<String> ids = new HashSet<>();
        for (String id : prefs.getString("midea_linked_ids", "")
                .split(","))
            if (!id.trim().isEmpty()) ids.add(id.trim());
        ids.add(deviceId);
        StringBuilder sb = new StringBuilder();
        for (String id : ids) {
            if (sb.length() > 0) sb.append(",");
            sb.append(id);
        }
        prefs.edit().putBoolean("midea_linked_" + deviceId, true)
                .putString("midea_linked_ids", sb.toString())
                .apply();
    }
    /** Fetch token/key candidates and verify each against the
     * humidifier locally; first success wins and is stored. */
    MideaProtocol.State mideaLinkDevice(MideaCloud s,
            String account, String password,
            List<JSONObject> appliances, JSONObject d)
            throws Exception {
        int type = mideaTypeOf(d);
        String lanId = d.optString("deviceId");
        long deviceId = Long.parseLong(lanId);
        if ("2".equals(d.optString("protocol"))) {
            // V2 needs no token; prove local control directly.
            return mideaLocalQuery(d, null, null);
        }
        String lanSn = d.optString("sn").trim();
        List<JSONObject> candidates = new ArrayList<>();
        for (JSONObject a : appliances)
            if (MideaProtocol.typeFromHex(a.optString("type"))
                    == type && !a.optString("id").isEmpty())
                candidates.add(a);
        Collections.sort(candidates, (a, b) ->
                Integer.compare(mideaMatchScore(a, lanSn, type),
                        mideaMatchScore(b, lanSn, type)));
        List<String> codes = new ArrayList<>();
        boolean snMatch = !candidates.isEmpty()
                && mideaMatchScore(candidates.get(0), lanSn, type)
                        == 0;
        if (snMatch) {
            codes.add(candidates.get(0).optString("id"));
        } else {
            for (JSONObject a : candidates) {
                if (codes.size() >= 3) break;
                if (!codes.contains(a.optString("id")))
                    codes.add(a.optString("id"));
            }
        }
        if (!codes.contains(lanId)) codes.add(lanId);
        List<String> errors = new ArrayList<>();
        if (candidates.isEmpty())
            errors.add("That account's appliance list has no "
                    + MideaProtocol.typeLabel(type).toLowerCase(
                            Locale.US)
                    + " (type " + Integer.toHexString(type)
                            .toUpperCase(Locale.US) + ").");
        java.util.Set<String> tried = new HashSet<>();
        for (String code : codes) {
            for (int method = 1; method <= 2; method++) {
                String udpid = MideaProtocol.udpid(deviceId,
                        method);
                final String codeFinal = code;
                final String udpidFinal = udpid;
                // Cloud id first (proven); LAN id stays last
                // in codes -- it answered 3201 for some users,
                // so no LAN-first fast path. A 40002 here
                // re-logs in and retries this same getToken;
                // tried/errors/candidate order are preserved,
                // so no token is re-tried locally and nothing
                // is stored twice.
                List<String[]> rows = mideaWithSessionRetry(s,
                        account, password,
                        "fetching the humidifier token "
                                + "(getToken)",
                        () -> mideaGetToken(s, udpidFinal,
                                codeFinal, errors));
                for (String[] row : rows) {
                    if (!tried.add(row[0] + "|" + row[1]))
                        continue;
                    try {
                        MideaProtocol.State st =
                                mideaLocalQuery(d, row[0], row[1]);
                        storeSecret("midea_token_" + lanId, row[0]);
                        storeSecret("midea_key_" + lanId, row[1]);
                        mideaRememberLinked(lanId);
                        try { d.put("linked", true); }
                        catch (Exception ignored) {}
                        saveGoogleHomeDevices();
                        mideaStates.put(lanId, st);
                        return st;
                    } catch (Exception e) {
                        String m = e.getMessage() == null
                                ? "local check failed"
                                : e.getMessage();
                        if (!errors.contains(m)) errors.add(m);
                        try { Thread.sleep(300); }
                        catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                        }
                    }
                }
            }
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Signed in, but couldn't link ")
                .append(d.optString("name").isEmpty()
                        ? "the humidifier" : d.optString("name"))
                .append(" locally. ");
        int shown = 0;
        for (String e : errors) {
            if (shown++ >= 3) break;
            sb.append(e).append(" ");
        }
        sb.append("Check the humidifier is online on this Wi-Fi "
                + "and owned by this account in MSmartHome "
                + "(re-pair it there if needed), then Re-link. "
                + "No token was stored.");
        throw new Exception(sb.toString());
    }
    int mideaMatchScore(JSONObject cloud, String lanSn, int type) {
        String cloudSn = cloud.optString("sn").trim();
        if (!lanSn.isEmpty() && !cloudSn.isEmpty()
                && cloudSn.equalsIgnoreCase(lanSn)) return 0;
        String name = cloud.optString("name")
                .toLowerCase(Locale.US);
        if (type == MideaProtocol.TYPE_DEHUMIDIFIER
                ? name.contains("dehumid")
                : name.contains("humid")
                        && !name.contains("dehumid")) return 1;
        return 2;
    }
    String mideaSignInAndLink(String account, String password,
                              JSONObject device) throws Exception {
        // Everything local happens before sign-in: once
        // /mj/user/login succeeds the SmartHome app is kicked
        // and may sign itself back in at any moment (40002),
        // so the appliance list and getToken run immediately
        // after login with nothing in between. The password
        // lives only in this call's memory, for the possible
        // re-logins; it is never stored or logged.
        List<JSONObject> targets = new ArrayList<>();
        if (device != null) {
            targets.add(device);
        } else {
            loadGoogleHomeDevices();
            for (JSONObject d : googleHomeDevices)
                if ("midea".equals(d.optString("kind")))
                    targets.add(d);
        }
        MideaCloud s = mideaCloudLogin(account, password);
        prefs.edit().putString("midea_email", account).apply();
        List<JSONObject> appliances = mideaWithSessionRetry(s,
                account, password,
                "listing your MSmartHome appliances",
                () -> mideaListAppliances(s));
        String summary = mideaApplianceSummary(appliances);
        prefs.edit().putString("midea_cloud_summary", summary)
                .apply();
        if (targets.isEmpty())
            return "Signed in to MSmartHome as " + account + ". "
                    + summary + " No humidifier has been found "
                    + "on this Wi-Fi yet — tap Scan this Wi-Fi, "
                    + "then Sign in / Re-link on its card to "
                    + "fetch its token/key and link it. No token "
                    + "stored yet.";
        List<String> messages = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        for (JSONObject d : targets) {
            if (!mideaDeviceIdValid(d)) {
                messages.add("That humidifier card predates "
                        + "v7.50 and has no saved device id — "
                        + "tap Scan this Wi-Fi again, then "
                        + "Re-link.");
                continue;
            }
            try {
                MideaProtocol.State st = mideaLinkDevice(s,
                        account, password, appliances, d);
                String name = d.optString("name").isEmpty()
                        ? "Midea humidifier" : d.optString("name");
                messages.add("Linked " + name + " locally — "
                        + MideaProtocol.summary(st)
                        + ". Power, humidity and fan now talk "
                        + "straight to it on your Wi-Fi. Your "
                        + "password was not stored"
                        + ("2".equals(d.optString("protocol"))
                                ? "; protocol V2 needs no token."
                                : "; the token/key is encrypted "
                                        + "on this phone."));
            } catch (Exception e) {
                failures.add(e.getMessage() == null
                        ? "Linking failed" : e.getMessage());
            }
        }
        if (messages.isEmpty() && !failures.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (String f : failures) sb.append(f).append("\n\n");
            sb.append(summary);
            throw new Exception(sb.toString().trim());
        }
        StringBuilder sb = new StringBuilder();
        for (String m : messages) sb.append(m).append("\n\n");
        for (String f : failures) sb.append(f).append("\n\n");
        sb.append(summary);
        return sb.toString().trim();
    }

    // ----- local LAN session (one connection at a time) -----
    final class MideaSession {
        final JSONObject d;
        final long deviceId;
        final int type;
        final int protocol;
        java.net.Socket sock;
        InputStream in;
        OutputStream out;
        byte[] tcpKey;
        int counter = 0;
        int serial = 0;
        final ByteArrayOutputStream pending =
                new ByteArrayOutputStream();

        MideaSession(JSONObject d, String tokenHex, String keyHex)
                throws Exception {
            this.d = d;
            this.deviceId = Long.parseLong(
                    d.optString("deviceId"));
            this.type = mideaTypeOf(d);
            this.protocol = "2".equals(d.optString("protocol"))
                    ? 2 : 3;
            String ip = d.optString("ip");
            if (ip.isEmpty())
                throw new Exception("No Wi-Fi address saved for "
                        + "the humidifier — Scan Wi-Fi again.");
            int port = d.optInt("port",
                    MideaProtocol.DEFAULT_PORT);
            if (port <= 0 || port > 65535)
                port = MideaProtocol.DEFAULT_PORT;
            sock = new java.net.Socket();
            try {
                sock.connect(new InetSocketAddress(ip, port),
                        4000);
                sock.setTcpNoDelay(true);
                in = sock.getInputStream();
                out = sock.getOutputStream();
                if (protocol == 3) {
                    String token = tokenHex != null ? tokenHex
                            : loadSecret("midea_token_"
                                    + d.optString("deviceId"));
                    String key = keyHex != null ? keyHex
                            : loadSecret("midea_key_"
                                    + d.optString("deviceId"));
                    if (!MideaProtocol.isHex(token)
                            || !MideaProtocol.isHex(key)
                            || token.length() < 32
                            || !(key.length() == 32
                                    || key.length() == 48
                                    || key.length() == 64))
                        throw new Exception("No usable local "
                                + "token/key stored — Re-link "
                                + "MSmartHome from the account "
                                + "card above.");
                    byte[] tokenBytes = MideaProtocol.unhex(token);
                    byte[] keyBytes = MideaProtocol.unhex(key);
                    out.write(MideaProtocol.encode8370Handshake(
                            tokenBytes, counter));
                    out.flush();
                    counter++;
                    byte[] frame = read8370Frame(4000);
                    tcpKey = MideaProtocol.tcpKeyFromHandshake(
                            frame, keyBytes);
                }
            } catch (Exception e) {
                close();
                if (e instanceof java.net.SocketTimeoutException
                        || e instanceof java.net.ConnectException)
                    throw new Exception("Humidifier didn't answer "
                            + "at " + ip + ":" + port + " — check "
                            + "it's powered and on this Wi-Fi, "
                            + "then Scan Wi-Fi again if its "
                            + "address changed.");
                throw e;
            }
        }
        void close() {
            try { if (sock != null) sock.close(); }
            catch (Exception ignored) {}
        }
        void readMore(long deadline) throws Exception {
            long remain = deadline - System.currentTimeMillis();
            if (remain <= 0)
                throw new java.net.SocketTimeoutException(
                        "timeout");
            sock.setSoTimeout((int) Math.max(1,
                    Math.min(1000, remain)));
            byte[] buf = new byte[4096];
            int n = in.read(buf);
            if (n < 0)
                throw new Exception("Humidifier closed the local "
                        + "connection — it may be busy with the "
                        + "MSmartHome/Google Home app; wait a "
                        + "few seconds and tap Status.");
            pending.write(buf, 0, n);
        }
        byte[] consume(int n) {
            byte[] all = pending.toByteArray();
            byte[] frame = Arrays.copyOf(all, n);
            pending.reset();
            if (all.length > n)
                pending.write(all, n, all.length - n);
            return frame;
        }
        void drop(int n) {
            byte[] all = pending.toByteArray();
            pending.reset();
            if (all.length > n)
                pending.write(all, n, all.length - n);
        }
        byte[] read8370Frame(int timeoutMs) throws Exception {
            long deadline = System.currentTimeMillis() + timeoutMs;
            while (true) {
                byte[] all = pending.toByteArray();
                if (MideaProtocol.isErrorFrame(all, 0,
                        all.length))
                    throw new Exception("Humidifier rejected "
                            + "the local token (ERROR) — "
                            + "Re-link MSmartHome.");
                int total = MideaProtocol.frame8370Total(all, 0,
                        all.length);
                if (total > 0 && all.length >= total)
                    return consume(total);
                if (total == -2 && all.length >= 6) {
                    int at = indexOf8370(all);
                    if (at > 0) { drop(at); continue; }
                    if (at < 0 && all.length > 1) {
                        drop(all.length - 1);
                        continue;
                    }
                }
                if (System.currentTimeMillis() >= deadline)
                    throw new java.net.SocketTimeoutException(
                            "handshake timeout");
                try {
                    readMore(deadline);
                } catch (java.net.SocketTimeoutException te) {
                    if (System.currentTimeMillis() >= deadline)
                        throw te;
                }
            }
        }
        int indexOf8370(byte[] b) {
            for (int i = 1; i + 1 < b.length; i++)
                if ((b[i] & 0xFF) == 0x83
                        && (b[i + 1] & 0xFF) == 0x70) return i;
            return -1;
        }
        void writeCommand(byte[] aa) throws Exception {
            byte[] packet = MideaProtocol.packetBuilder(deviceId,
                    aa, System.currentTimeMillis());
            byte[] wire;
            if (protocol == 3) {
                byte[] pad = new byte[16];
                new java.security.SecureRandom().nextBytes(pad);
                wire = MideaProtocol.encode8370Encrypted(packet,
                        tcpKey, counter++, pad);
            } else {
                wire = packet;
            }
            out.write(wire);
            out.flush();
        }
        MideaProtocol.State readState(int timeoutMs)
                throws Exception {
            long deadline = System.currentTimeMillis() + timeoutMs;
            while (true) {
                byte[] all = pending.toByteArray();
                if (protocol == 3) {
                    if (MideaProtocol.isErrorFrame(all, 0,
                            all.length))
                        throw new Exception("Humidifier "
                                + "rejected the local token "
                                + "(ERROR) — Re-link MSmartHome.");
                    int total = MideaProtocol.frame8370Total(all,
                            0, all.length);
                    if (total > 0 && all.length >= total) {
                        byte[] frame = consume(total);
                        byte[] inner = MideaProtocol
                                .decode8370Encrypted(frame,
                                        tcpKey);
                        MideaProtocol.State st =
                                stateFromInner(inner);
                        if (st != null) return st;
                        continue;
                    }
                    if (total == -2 && all.length >= 6) {
                        int at = indexOf8370(all);
                        if (at > 0) { drop(at); continue; }
                        if (at < 0 && all.length > 1) {
                            drop(all.length - 1);
                            continue;
                        }
                    }
                } else {
                    int at = indexOf5a5a(all);
                    if (at > 0) { drop(at); continue; }
                    if (at < 0) {
                        if (all.length > 1)
                            drop(all.length
                                    - ((all[all.length - 1]
                                            & 0xFF) == 0x5A
                                            ? 1 : 0));
                        // fall through to read
                    } else {
                        int total = MideaProtocol.v2FrameTotal(
                                all, 0, all.length);
                        if (total > 0 && all.length >= total) {
                            MideaProtocol.State st =
                                    tryV2Frame(all, total);
                            if (st != null) {
                                consume(total);
                                return st;
                            }
                            int field = (all[4] & 0xFF)
                                    | ((all[5] & 0xFF) << 8);
                            if (total == field
                                    && all.length >= field + 16) {
                                st = tryV2Frame(all, field + 16);
                                if (st != null) {
                                    consume(field + 16);
                                    return st;
                                }
                            }
                            consume(total);
                            continue;
                        }
                        if (total == -2 && all.length >= 6) {
                            drop(2);
                            continue;
                        }
                    }
                }
                if (System.currentTimeMillis() >= deadline) {
                    MideaProtocol.State forced =
                            protocol == 2 ? tryForcedV2() : null;
                    if (forced != null) return forced;
                    throw new java.net.SocketTimeoutException(
                            "Humidifier didn't reply on Wi-Fi — "
                                    + "check it's powered and on "
                                    + "this network, then tap "
                                    + "Status.");
                }
                try {
                    readMore(deadline);
                } catch (java.net.SocketTimeoutException te) {
                    if (System.currentTimeMillis() >= deadline) {
                        MideaProtocol.State forced =
                                protocol == 2 ? tryForcedV2()
                                        : null;
                        if (forced != null) return forced;
                        throw new java.net.SocketTimeoutException(
                                "Humidifier didn't reply on "
                                        + "Wi-Fi — check it's "
                                        + "powered and on this "
                                        + "network, then tap "
                                        + "Status.");
                    }
                }
            }
        }
        int indexOf5a5a(byte[] b) {
            for (int i = 0; i + 1 < b.length; i++)
                if ((b[i] & 0xFF) == 0x5A
                        && (b[i + 1] & 0xFF) == 0x5A) return i;
            return -1;
        }
        MideaProtocol.State stateFromInner(byte[] inner)
                throws Exception {
            byte[] aa = MideaProtocol.extractAaFrame(inner);
            if (aa == null) return null; // heartbeat
            MideaProtocol.State st =
                    MideaProtocol.parseAaFrame(aa, type);
            return st != null
                    && MideaProtocol.isStatusBody(st.bodyType)
                    ? st : null;
        }
        MideaProtocol.State tryV2Frame(byte[] all, int total) {
            try {
                return stateFromInner(Arrays.copyOf(all, total));
            } catch (Exception e) {
                return null;
            }
        }
        MideaProtocol.State tryForcedV2() {
            byte[] all = pending.toByteArray();
            int at = indexOf5a5a(all);
            if (at > 0) { drop(at); all = pending.toByteArray(); }
            if (all.length < 56) return null;
            int field = (all[4] & 0xFF) | ((all[5] & 0xFF) << 8);
            if (field >= 56 && all.length >= field) {
                MideaProtocol.State st = tryV2Frame(all, field);
                if (st != null) { consume(field); return st; }
            }
            return null;
        }
        MideaProtocol.State query() throws Exception {
            writeCommand(MideaProtocol.queryCommand(type,
                    serial++ & 0xFF));
            return readState(4000);
        }
        MideaProtocol.State setFrom(MideaProtocol.State cur,
                                    boolean power, int fan,
                                    int target) throws Exception {
            writeCommand(MideaProtocol.setCommand(type, cur,
                    power, fan, target, serial++ & 0xFF));
            try {
                return readState(2500);
            } catch (java.net.SocketTimeoutException te) {
                // No set-confirmation frame: ask for status in
                // the same session before claiming anything.
                try {
                    return query();
                } catch (Exception e) {
                    throw new Exception("Sent to the humidifier, "
                            + "but it didn't confirm — tap "
                            + "Status to check what it did.");
                }
            }
        }
    }
    MideaProtocol.State mideaLocalQuery(JSONObject d,
                                        String tokenHex,
                                        String keyHex)
            throws Exception {
        synchronized (mideaLocalLock) {
            MideaSession session =
                    new MideaSession(d, tokenHex, keyHex);
            try {
                return session.query();
            } finally {
                session.close();
            }
        }
    }
    static final class MideaResult {
        MideaProtocol.State state;
        String note = "";
    }
    /** Query first, then set only the requested field, all in
     * one local session. No blind sets. */
    MideaResult mideaLocalCommand(JSONObject d, String action)
            throws Exception {
        synchronized (mideaLocalLock) {
            MideaSession session = new MideaSession(d, null, null);
            try {
                MideaProtocol.State cur = session.query();
                MideaResult result = new MideaResult();
                result.state = cur;
                if ("status".equals(action)) return result;
                boolean power = cur.power;
                int fan = cur.fan > 0 ? cur.fan : 60;
                int target = cur.target >= 30 && cur.target <= 80
                        ? cur.target : 50;
                if ("power".equals(action)) {
                    power = !cur.power;
                } else if ("humUp".equals(action)
                        || "humDown".equals(action)) {
                    int base = ((target + 2) / 5) * 5;
                    int next = MideaProtocol.clampTarget(base
                            + ("humUp".equals(action) ? 5 : -5));
                    if (next == cur.target) {
                        result.note = "Already at "
                                + (next <= 30 ? "minimum"
                                        : "maximum")
                                + " target " + next + "%.";
                        return result;
                    }
                    target = next;
                    if (cur.target < 30 || cur.target > 80)
                        result.note = "Target wasn't reported; "
                                + "set to " + next + "%.";
                } else if ("fan".equals(action)) {
                    fan = cur.fan > 0
                            ? MideaProtocol.nextFanSpeed(
                                    session.type, cur.fan)
                            : 60;
                }
                result.state = session.setFrom(cur, power, fan,
                        target);
                return result;
            } finally {
                session.close();
            }
        }
    }
    void mideaCommand(JSONObject d, TextView status,
                      Button powerBtn, Button fanBtn,
                      String action) {
        String key = d.optString("deviceId") + "@"
                + d.optString("ip");
        if (!mideaBusy.add(key)) {
            toast("Already asking the humidifier…");
            return;
        }
        status.setText("Asking the humidifier on Wi-Fi…");
        bg(() -> {
            try {
                MideaResult result = mideaLocalCommand(d, action);
                mideaStates.put(d.optString("deviceId"),
                        result.state);
                String line = MideaProtocol.summary(result.state)
                        + (result.note.isEmpty() ? ""
                                : " — " + result.note);
                mideaBusy.remove(key);
                onUi(() -> {
                    status.setText(line
                            + " — read from the humidifier. "
                            + "Tap Status to ask again.");
                    if (powerBtn != null)
                        powerBtn.setText(result.state.power
                                ? "Power: On" : "Power: Off");
                    if (fanBtn != null && result.state.fan > 0)
                        fanBtn.setText("Fan: "
                                + result.state.fan);
                });
            } catch (Exception e) {
                String msg = e.getMessage() == null
                        ? "Humidifier didn't answer"
                        : e.getMessage();
                mideaBusy.remove(key);
                onUi(() -> {
                    status.setText(msg);
                    toast(msg);
                });
            }
        });
    }

    void openGoogleHomeApp() {
        // v7.30: manifest <queries> declares the Google Home
        // package -- Android 11+ package visibility otherwise
        // hides the installed app and this falsely said
        // "isn't installed". Fallbacks: explicit MAIN/LAUNCHER
        // intent scoped to the package, then its app-info page.
        String pkg = GoogleHomeProtocol.GOOGLE_HOME_PACKAGE;
        try {
            Intent i = getPackageManager()
                    .getLaunchIntentForPackage(pkg);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i); return;
            }
        } catch (Exception ignored) {}
        try {
            Intent i = new Intent(Intent.ACTION_MAIN);
            i.addCategory(Intent.CATEGORY_LAUNCHER);
            i.setPackage(pkg);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i); return;
        } catch (Exception ignored) {}
        try {
            getPackageManager().getPackageInfo(pkg, 0);
            Intent i = new Intent(
                    android.provider.Settings
                            .ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:" + pkg));
            startActivity(i);
            toast("Google Home is installed — open it from there");
            return;
        } catch (Exception ignored) {}
        toast("Google Home app isn't installed on this phone");
    }
    void scanGoogleHome() {
        if (googleHomeScanning) return;
        googleHomeScanning = true;
        rebuildKeepingScroll(this::showGoogleHome);
        new Thread(() -> {
            Map<String, JSONObject> found =
                    new java.util.concurrent.ConcurrentHashMap<>();
            WifiManager.MulticastLock lock = multicastLock();
            try {
                // mDNS: Cast + Matter operational/commissionable.
                try (DatagramSocket sock = new DatagramSocket()) {
                    sock.setBroadcast(true); sock.setSoTimeout(400);
                    InetAddress group = InetAddress.getByName("224.0.0.251");
                    long deadline = System.currentTimeMillis() + 4500;
                    int sends = 0;
                    byte[] buf = new byte[8192];
                    java.util.Set<String> txtAsked = new HashSet<>();
                    while (System.currentTimeMillis() < deadline) {
                        if (sends < 2) {
                            for (String svc :
                                    GoogleHomeProtocol.MDNS_SERVICES) {
                                byte[] q = StreamingProtocol.mdnsQuery(svc);
                                sock.send(new DatagramPacket(q, q.length,
                                        group, 5353));
                            }
                            sends++;
                        }
                        try {
                            DatagramPacket p =
                                    new DatagramPacket(buf, buf.length);
                            sock.receive(p);
                            String[] hit = GoogleHomeProtocol.parseMdns(
                                    p.getData(), p.getLength());
                            if (hit == null) continue;
                            String ip = p.getAddress().getHostAddress();
                            mergeGoogleHome(found, hit, ip);
                            if (hit[1].isEmpty() || hit[2].isEmpty()) {
                                if (!hit[4].isEmpty()
                                        && txtAsked.add(hit[4])) {
                                    for (int qt : new int[]{16, 33}) {
                                        byte[] q = StreamingProtocol
                                                .mdnsQuery(hit[4], qt);
                                        sock.send(new DatagramPacket(q,
                                                q.length, group, 5353));
                                    }
                                }
                            }
                        } catch (Exception timeout) {}
                    }
                } catch (Exception ignored) {}
                // Subnet :8008 sweep catches Cast devices that missed
                // mDNS (AP multicast filtering is common).
                String ownIp = localIpv4();
                List<String> hosts = StreamingProtocol.subnetHosts(ownIp);
                java.util.concurrent.ExecutorService pool =
                        Executors.newFixedThreadPool(48);
                for (String ip : hosts) {
                    pool.submit(() -> {
                        if (!portOpen(ip, 8008, 220)) return;
                        String body = httpProbe(ip, 8008,
                                "/setup/eureka_info?options=detail", 700);
                        if (body.isEmpty()) return;
                        String name = jsonStringField(body, "name");
                        String model = jsonStringField(body, "model_name");
                        if (model.isEmpty())
                            model = jsonStringField(body, "modelName");
                        if (name.isEmpty() && model.isEmpty()) return;
                        mergeGoogleHome(found, new String[]{"cast",
                                name.isEmpty() ? model : name, model,
                                GoogleHomeProtocol.castKind(name, model, ""),
                                ""}, ip);
                    });
                }
                pool.shutdown();
                try {
                    pool.awaitTermination(10,
                            java.util.concurrent.TimeUnit.SECONDS);
                } catch (Exception ignored) {}
                pool.shutdownNow();
            } finally {
                if (lock != null)
                    try { lock.release(); } catch (Exception ignored) {}
            }
            // v7.31 bulbs, every local way, in parallel so the
            // scan stays snappy: WiZ/Yeelight/LIFX broadcast, Govee
            // LAN, Tuya discovery beacons (6666/6667 listen).
            // Matter/HomeKit/Hue/Xiaomi bulbs already arrived via
            // the mDNS pass above.
            List<Thread> bulbThreads = new ArrayList<>();
            for (String brand : new String[]{"WiZ", "Yeelight", "LIFX",
                    "Kasa", "MagicHome"}) {
                Thread t = new Thread(() -> {
                    try {
                        for (JSONObject o : discoverBroadcast(brand))
                            mergeGoogleHomeLight(found, o);
                    } catch (Exception ignored) {}
                });
                bulbThreads.add(t); t.start();
            }
            Thread goveeT = new Thread(() -> {
                try {
                    for (JSONObject o : discoverGovee())
                        mergeGoogleHomeLight(found, o);
                } catch (Exception ignored) {}
            });
            bulbThreads.add(goveeT); goveeT.start();
            Thread tuyaT = new Thread(() -> discoverTuya(found));
            bulbThreads.add(tuyaT); tuyaT.start();
            Thread mideaT = new Thread(() -> discoverMidea(found));
            bulbThreads.add(mideaT); mideaT.start();
            // v7.32: EcoSmart/Hubspace bulbs never answer locally
            // (Afero is cloud-only), so a scan also refreshes the
            // signed-in Hubspace account's bulbs into the list.
            if (hubspaceSignedIn()) {
                Thread hubT = new Thread(() -> {
                    try {
                        for (JSONObject o : hubspaceFetchLights())
                            mergeHubspaceLight(found, o);
                    } catch (Exception ignored) {}
                });
                bulbThreads.add(hubT); hubT.start();
            }
            for (Thread t : bulbThreads) {
                try { t.join(6000); } catch (Exception ignored) {}
            }
            List<JSONObject> out = new ArrayList<>(found.values());
            Collections.sort(out, (a, b) -> {
                int ka = "light".equals(a.optString("kind")) ? 0
                        : "cast".equals(a.optString("kind")) ? 1 : 2;
                int kb = "light".equals(b.optString("kind")) ? 0
                        : "cast".equals(b.optString("kind")) ? 1 : 2;
                if (ka != kb) return ka - kb;
                return a.optString("name")
                        .compareToIgnoreCase(b.optString("name"));
            });
            onUi(() -> {
                googleHomeScanning = false;
                googleHomeDevices.clear();
                googleHomeDevices.addAll(out);
                saveGoogleHomeDevices();
                toast(out.isEmpty()
                        ? "Nothing answered on this Wi-Fi"
                        : "Found " + out.size() + " device(s)");
                rebuildKeepingScroll(this::showGoogleHome);
            });
        }).start();
    }

    String humidifierHint(JSONObject d) {
        if ("midea".equals(d.optString("kind"))) {
            MideaProtocol.State st =
                    mideaStates.get(d.optString("deviceId"));
            if (st != null && st.known)
                return MideaProtocol.summary(st)
                        + " — read from the humidifier on your "
                        + "Wi-Fi. Tap Status to ask again.";
            if (d.optString("deviceId").isEmpty()
                    || "0".equals(d.optString("deviceId")))
                return "Found before v7.50, so its device id "
                        + "wasn't saved. Tap Scan Wi-Fi again, "
                        + "then sign in to MSmartHome to link it "
                        + "for local control.";
            if (mideaCanControl(d))
                return "Local control ready ("
                        + d.optString("detail") + "). Power and "
                        + "humidity are read from the humidifier "
                        + "itself — tap Status to ask it.";
            return "Found on your Wi-Fi (" + d.optString("detail")
                    + "). Protocol V3 needs the per-device "
                    + "token/key from your MSmartHome account "
                    + "before local control unlocks. Sign in "
                    + "below with the account the humidifier was "
                    + "paired to — a Google Home link alone "
                    + "isn't enough. Your password is never "
                    + "stored; control is then local.";
        }
        return "Smart humidifier/dehumidifier seen on Wi-Fi. "
                + "Brands with a real local route are controlled "
                + "here when found; cloud-only ones (many Levoit/"
                + "VeSync, Coway, Honeywell, Dreo, Govee humidifiers) "
                + "stay in Google Home / their own app — Google "
                + "gives no whole-home sign-in API.";
    }
    void addHumidifierControls(LinearLayout card, JSONObject d,
                               TextView status) {
        boolean midea = "midea".equals(d.optString("kind"));
        if (midea && mideaCanControl(d)) {
            // Real local controls. Labels come from the last
            // device reply; every tap queries first, then sets
            // only the requested field.
            MideaProtocol.State st =
                    mideaStates.get(d.optString("deviceId"));
            LinearLayout r1 = row();
            Button power = btn(st != null && st.known
                    ? (st.power ? "Power: On" : "Power: Off")
                    : "Power", BLUE, onAccent(), 99);
            power.setOnClickListener(v ->
                    mideaCommand(d, status, power, null, "power"));
            r1.addView(power,
                    new LinearLayout.LayoutParams(0, dp(50), 2));
            Button humDown = btn("Humidity −", CHIP, INK, 99);
            LinearLayout.LayoutParams hdp =
                    new LinearLayout.LayoutParams(0, dp(50), 1);
            hdp.leftMargin = dp(8); humDown.setLayoutParams(hdp);
            humDown.setOnClickListener(v ->
                    mideaCommand(d, status, power, null, "humDown"));
            r1.addView(humDown);
            Button humUp = btn("Humidity +", CHIP, INK, 99);
            LinearLayout.LayoutParams hup =
                    new LinearLayout.LayoutParams(0, dp(50), 1);
            hup.leftMargin = dp(8); humUp.setLayoutParams(hup);
            humUp.setOnClickListener(v ->
                    mideaCommand(d, status, power, null, "humUp"));
            r1.addView(humUp);
            card.addView(r1, lp(-1, -2, 12));
            LinearLayout r2 = row();
            Button fan = btn(st != null && st.fan > 0
                    ? "Fan: " + st.fan : "Fan cycle", CHIP, INK, 99);
            fan.setOnClickListener(v ->
                    mideaCommand(d, status, power, fan, "fan"));
            r2.addView(fan,
                    new LinearLayout.LayoutParams(0, dp(50), 1));
            Button refresh = btn("Status / Refresh", CHIP, INK, 99);
            LinearLayout.LayoutParams rfp =
                    new LinearLayout.LayoutParams(0, dp(50), 1);
            rfp.leftMargin = dp(8); refresh.setLayoutParams(rfp);
            refresh.setOnClickListener(v ->
                    mideaCommand(d, status, power, fan, "status"));
            r2.addView(refresh);
            card.addView(r2, lp(-1, -2, 8));
        } else if (midea
                && !d.optString("deviceId").isEmpty()
                && !"0".equals(d.optString("deviceId"))) {
            Button signIn = btn("Sign in to MSmartHome",
                    BLUE, onAccent(), 99);
            signIn.setOnClickListener(v -> showMideaSignIn(d));
            card.addView(signIn, lp(-1, dp(52), 12));
        } else if (midea) {
            Button scan = btn("Scan Wi-Fi again", BLUE,
                    onAccent(), 99);
            scan.setOnClickListener(v -> scanGoogleHome());
            card.addView(scan, lp(-1, dp(52), 12));
        }
        LinearLayout r = row();
        Button open = btn("Google Home app", CHIP, INK, 99);
        open.setOnClickListener(v -> openGoogleHomeApp());
        r.addView(open, new LinearLayout.LayoutParams(0, dp(50), 1));
        Button ir = btn("Add IR remote", CHIP, INK, 99);
        LinearLayout.LayoutParams ip =
                new LinearLayout.LayoutParams(0, dp(50), 1);
        ip.leftMargin = dp(8); ir.setLayoutParams(ip);
        ir.setOnClickListener(v -> showBrandSearch(
                d.optString("detail").toLowerCase(
                        java.util.Locale.US).contains("dehumid")
                        ? "Dehumidifier" : "Humidifier"));
        r.addView(ir);
        card.addView(r, lp(-1, -2, 8));
        if (!midea)
            card.addView(text("Also searched: Midea/Comfee LAN, "
                    + "HomeKit, Matter, Tuya/Smart Life, Xiaomi "
                    + "miio. If yours only lives in Google Home "
                    + "and never answers locally, it won't "
                    + "appear — that's the cloud-only limit, "
                    + "stated plainly.", 12, SUB, false),
                    lp(-1, -2, 8));
    }
    void discoverMidea(Map<String, JSONObject> found) {
        try (DatagramSocket sock = new DatagramSocket()) {
            sock.setBroadcast(true); sock.setSoTimeout(400);
            byte[] msg = MideaProtocol.broadcastMessage();
            String own = localIpv4();
            java.util.Set<String> targets = new HashSet<>();
            targets.add("255.255.255.255");
            if (own != null && own.contains("."))
                targets.add(own.substring(0,
                        own.lastIndexOf('.') + 1) + "255");
            long deadline = System.currentTimeMillis() + 4500;
            int sends = 0; byte[] buf = new byte[2048];
            while (System.currentTimeMillis() < deadline) {
                if (sends < 2) {
                    for (String t : targets)
                        for (int port : new int[]{6445, 20086})
                            try { sock.send(new DatagramPacket(
                                    msg, msg.length,
                                    InetAddress.getByName(t), port));
                            } catch (Exception ignored) {}
                    sends++;
                }
                try {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    sock.receive(p);
                    String[] hit = MideaProtocol.parseDiscovery(
                            p.getData(), p.getLength());
                    if (hit == null) continue;
                    int type = Integer.parseInt(hit[0], 16);
                    if (!MideaProtocol.isHumidifierType(type)
                            && type != 0xFC) continue;
                    JSONObject o = new JSONObject();
                    o.put("kind", "midea");
                    o.put("name", "Midea " + hit[1]);
                    o.put("model", hit[2]);
                    o.put("brand", "Midea");
                    o.put("detail", hit[1] + " • Midea LAN V"
                            + hit[3] + " • port " + hit[4]);
                    o.put("protocol", hit[3]);
                    o.put("ip", p.getAddress().getHostAddress());
                    // v7.50: real port (LE), device id + SN for
                    // MSmartHome token matching and local control.
                    o.put("type", hit[0]);
                    try {
                        o.put("port", Integer.parseInt(hit[4]));
                    } catch (Exception ignored) {
                        o.put("port", MideaProtocol.DEFAULT_PORT);
                    }
                    if (hit.length > 6) o.put("deviceId", hit[6]);
                    if (hit.length > 7) o.put("sn", hit[7]);
                    if (hit.length > 8 && !hit[8].isEmpty())
                        o.put("subtype", hit[8]);
                    synchronized (found) {
                        String key = hit.length > 6
                                && !hit[6].isEmpty()
                                && !"0".equals(hit[6])
                                ? "midea|" + hit[6]
                                : "midea|" + o.optString("ip")
                                        + "|" + hit[0];
                        found.put(key, o);
                    }
                } catch (Exception timeout) {}
            }
        } catch (Exception ignored) {}
    }
    void mergeGoogleHome(Map<String, JSONObject> found, String[] hit,
                         String ip) {
        try {
            String key = hit[0] + "|" + (ip == null ? "" : ip) + "|"
                    + hit[4];
            JSONObject old = found.get(key);
            JSONObject o = old != null ? old : new JSONObject();
            o.put("kind", hit[0]);
            if (!hit[1].isEmpty()) o.put("name", hit[1]);
            if (o.optString("name").isEmpty())
                o.put("name", "cast".equals(hit[0])
                        ? "Cast device" : "Matter device");
            if (!hit[2].isEmpty()) o.put("model", hit[2]);
            if (!hit[3].isEmpty()) o.put("detail", hit[3]);
            if (ip != null && !ip.isEmpty()) o.put("ip", ip);
            found.put(key, o);
        } catch (Exception ignored) {}
    }
    /** Merge a discovered bulb (saved-light JSON shape) into the
     *  Google Home results. Same IP + brand collapses; a real
     *  protocol row (WiZ/Yeelight/...) beats a bare mDNS hint row
     *  (Xiaomi miio) for the same IP. */
    void mergeGoogleHomeLight(Map<String, JSONObject> found,
                              JSONObject light) {
        try {
            String brand = light.optString("brand");
            String ip = light.optString("ip");
            String key = "light|" + brand + "|" + ip + "|"
                    + light.optString("deviceId");
            synchronized (found) {
                // Drop a miio hint for this IP now the real
                // Yeelight protocol answered.
                if (brand.equals("Yeelight")) {
                    List<String> drop = new ArrayList<>();
                    for (Map.Entry<String, JSONObject> e
                            : found.entrySet()) {
                        JSONObject o = e.getValue();
                        if ("light".equals(o.optString("kind"))
                                && ip.equals(o.optString("ip"))
                                && o.optString("detail")
                                        .contains("miio"))
                            drop.add(e.getKey());
                    }
                    for (String k : drop) found.remove(k);
                }
                JSONObject o = found.get(key);
                if (o == null) { o = new JSONObject(); found.put(key, o); }
                o.put("kind", "light");
                o.put("brand", brand);
                o.put("name", light.optString("name", brand + " light"));
                o.put("model", brand);
                o.put("detail", brand + " bulb"
                        + (light.optString("sku").isEmpty() ? ""
                        : " • " + light.optString("sku")));
                o.put("ip", ip);
                o.put("sku", light.optString("sku"));
                o.put("deviceId", light.optString("deviceId"));
                o.put("brightness", 100);
            }
        } catch (Exception ignored) {}
    }
    /** Tuya/Smart Life bulbs broadcast discovery beacons every few
     *  seconds on UDP 6666 (plain) and 6667 (encrypted). Listen on
     *  both; no account, no key needed just to FIND them. */
    void discoverTuya(Map<String, JSONObject> found) {
        WifiManager.MulticastLock lock = multicastLock();
        long deadline = System.currentTimeMillis() + 4500;
        List<Thread> listeners = new ArrayList<>();
        for (int port : new int[]{TuyaProtocol.UDP_PORT_PLAIN,
                TuyaProtocol.UDP_PORT_ENCRYPTED}) {
            Thread t = new Thread(() -> {
                try (DatagramSocket sock = new DatagramSocket(null)) {
                    sock.setReuseAddress(true);
                    sock.setBroadcast(true);
                    sock.bind(new InetSocketAddress(port));
                    sock.setSoTimeout(600);
                    byte[] buf = new byte[4096];
                    while (System.currentTimeMillis() < deadline) {
                        try {
                            DatagramPacket pkt = new DatagramPacket(
                                    buf, buf.length);
                            sock.receive(pkt);
                            String[] hit = TuyaProtocol.parseDiscovery(
                                    pkt.getData(), pkt.getLength());
                            if (hit == null) continue;
                            String ip = !hit[1].isEmpty() ? hit[1]
                                    : pkt.getAddress().getHostAddress();
                            JSONObject o = newLight("Tuya",
                                    "Tuya bulb " + hit[0].substring(
                                            Math.max(0,
                                                    hit[0].length() - 4)),
                                    ip, hit[2].isEmpty() ? ""
                                            : "v" + hit[2], hit[0]);
                            mergeGoogleHomeLight(found, o);
                        } catch (Exception timeout) {}
                    }
                } catch (Exception ignored) {}
            });
            listeners.add(t); t.start();
        }
        for (Thread t : listeners) {
            try { t.join(6000); } catch (Exception ignored) {}
        }
        if (lock != null)
            try { lock.release(); } catch (Exception ignored) {}
    }
    /** One CastV2 session: connect, read receiver status, optionally
     *  act, report the resulting status line. TLS with a permissive
     *  trust manager -- Cast receivers present self-signed certs and
     *  this is a LAN-only control channel (same as pychromecast). */
    void castCommand(JSONObject d, String action, TextView status) {
        String ip = d.optString("ip");
        if (ip.isEmpty()) { toast("No IP for this device — rescan"); return; }
        status.setText("Asking " + d.optString("name") + "…");
        new Thread(() -> {
            String result;
            try {
                result = castSession(ip, action);
            } catch (Exception e) {
                result = "No reply from " + ip
                        + " — same Wi-Fi? (" + e.getClass().getSimpleName()
                        + ")";
            }
            final String r = result;
            onUi(() -> status.setText(r));
        }).start();
    }
    String castSession(String ip, String action) throws Exception {
        javax.net.ssl.SSLSocketFactory sf;
        if (Compat.isLocalLanHost(ip)) {
            javax.net.ssl.SSLContext ctx =
                    javax.net.ssl.SSLContext.getInstance("TLS");
            ctx.init(null, new javax.net.ssl.TrustManager[]{
                    new javax.net.ssl.X509TrustManager() {
                        public void checkClientTrusted(
                                java.security.cert.X509Certificate[] c,
                                String a) {}
                        public void checkServerTrusted(
                                java.security.cert.X509Certificate[] c,
                                String a) {}
                        public java.security.cert.X509Certificate[]
                                getAcceptedIssuers() {
                            return new java.security.cert.X509Certificate[0];
                        }
                    }}, new java.security.SecureRandom());
            sf = Compat.tls12Factory(ctx.getSocketFactory());
        } else {
            sf = Compat.tls12DefaultFactory();
        }
        try (javax.net.ssl.SSLSocket sock =
                     (javax.net.ssl.SSLSocket) sf.createSocket()) {
            sock.connect(new InetSocketAddress(ip, 8009), 4000);
            sock.setSoTimeout(4000);
            sock.startHandshake();
            OutputStream out = sock.getOutputStream();
            InputStream in = sock.getInputStream();
            String sender = "sender-couchcommander";
            out.write(GoogleHomeProtocol.castFrame(sender, "receiver-0",
                    GoogleHomeProtocol.NS_CONNECTION,
                    GoogleHomeProtocol.connectPayload()));
            out.write(GoogleHomeProtocol.castFrame(sender, "receiver-0",
                    GoogleHomeProtocol.NS_RECEIVER,
                    GoogleHomeProtocol.getReceiverStatusPayload(1)));
            out.flush();
            String statusJson = readCastPayload(in,
                    GoogleHomeProtocol.NS_RECEIVER, "RECEIVER_STATUS");
            if (statusJson == null)
                return "Connected, but no status reply";
            double level = GoogleHomeProtocol.jsonDouble(
                    statusJson, "level", -1);
            boolean muted = GoogleHomeProtocol.jsonBool(
                    statusJson, "muted", false);
            String sessionId = GoogleHomeProtocol.jsonString(
                    statusJson, "sessionId");
            String transportId = GoogleHomeProtocol.jsonString(
                    statusJson, "transportId");
            int req = 2;
            switch (action) {
                case "volup":
                case "voldown": {
                    double next = (level < 0 ? 0.5 : level)
                            + ("volup".equals(action) ? 0.05 : -0.05);
                    out.write(GoogleHomeProtocol.castFrame(sender,
                            "receiver-0", GoogleHomeProtocol.NS_RECEIVER,
                            GoogleHomeProtocol.setVolumePayload(
                                    next, null, req++)));
                    break;
                }
                case "mute":
                    out.write(GoogleHomeProtocol.castFrame(sender,
                            "receiver-0", GoogleHomeProtocol.NS_RECEIVER,
                            GoogleHomeProtocol.setVolumePayload(
                                    -1, !muted, req++)));
                    break;
                case "stop":
                    if (sessionId.isEmpty())
                        return GoogleHomeProtocol
                                .receiverStatusLine(statusJson)
                                + " • nothing to stop";
                    out.write(GoogleHomeProtocol.castFrame(sender,
                            "receiver-0", GoogleHomeProtocol.NS_RECEIVER,
                            GoogleHomeProtocol.stopPayload(
                                    sessionId, req++)));
                    break;
                case "playpause": {
                    if (transportId.isEmpty())
                        return GoogleHomeProtocol
                                .receiverStatusLine(statusJson)
                                + " • nothing playing";
                    out.write(GoogleHomeProtocol.castFrame(sender,
                            transportId, GoogleHomeProtocol.NS_CONNECTION,
                            GoogleHomeProtocol.connectPayload()));
                    out.write(GoogleHomeProtocol.castFrame(sender,
                            transportId, GoogleHomeProtocol.NS_MEDIA,
                            GoogleHomeProtocol.mediaStatusPayload(req++)));
                    out.flush();
                    String media = readCastPayload(in,
                            GoogleHomeProtocol.NS_MEDIA, "MEDIA_STATUS");
                    if (media == null)
                        return "Playing app didn't report media status";
                    long mediaSessionId = (long) GoogleHomeProtocol
                            .jsonDouble(media, "mediaSessionId", -1);
                    String playerState = GoogleHomeProtocol.jsonString(
                            media, "playerState");
                    if (mediaSessionId < 0)
                        return "No media session to play/pause";
                    String cmd = "PLAYING".equals(playerState)
                            ? "PAUSE" : "PLAY";
                    out.write(GoogleHomeProtocol.castFrame(sender,
                            transportId, GoogleHomeProtocol.NS_MEDIA,
                            GoogleHomeProtocol.mediaCommandPayload(
                                    cmd, mediaSessionId, req++)));
                    out.flush();
                    String after = readCastPayload(in,
                            GoogleHomeProtocol.NS_MEDIA, "MEDIA_STATUS");
                    String nowState = after == null ? cmd
                            : GoogleHomeProtocol.jsonString(
                                    after, "playerState");
                    return ("PAUSE".equals(cmd) ? "Paused" : "Playing")
                            + " • " + nowState;
                }
                default:
                    return GoogleHomeProtocol
                            .receiverStatusLine(statusJson);
            }
            out.write(GoogleHomeProtocol.castFrame(sender, "receiver-0",
                    GoogleHomeProtocol.NS_RECEIVER,
                    GoogleHomeProtocol.getReceiverStatusPayload(req)));
            out.flush();
            String after = readCastPayload(in,
                    GoogleHomeProtocol.NS_RECEIVER, "RECEIVER_STATUS");
            return GoogleHomeProtocol.receiverStatusLine(
                    after != null ? after : statusJson);
        }
    }
    /** Read framed CastV2 messages until one matches namespace+type. */
    String readCastPayload(InputStream in, String namespace, String type)
            throws Exception {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            byte[] head = castReadFully(in, 4);
            if (head == null) return null;
            int len = ((head[0] & 0xFF) << 24) | ((head[1] & 0xFF) << 16)
                    | ((head[2] & 0xFF) << 8) | (head[3] & 0xFF);
            if (len <= 0 || len > 262144) return null;
            byte[] body = castReadFully(in, len);
            if (body == null) return null;
            String[] msg = GoogleHomeProtocol.parseCastMessage(body, len);
            if (msg != null && namespace.equals(msg[0])
                    && msg[1].contains("\"" + type + "\""))
                return msg[1];
        }
        return null;
    }
    byte[] castReadFully(InputStream in, int n) throws Exception {
        byte[] buf = new byte[n];
        int got = 0;
        while (got < n) {
            int r = in.read(buf, got, n - got);
            if (r < 0) return null;
            got += r;
        }
        return buf;
    }
    // ---------- Home power-state fetch (v7.3) ----------
    void registerPowerBinding(String key, JSONObject obj, boolean light,
            PowerButton btn, TextView meta, String baseMeta, IconView icon, int tint) {
        PowerBinding b = new PowerBinding();
        b.key = key; b.obj = obj; b.light = light; b.btn = btn;
        b.meta = meta; b.baseMeta = baseMeta; b.icon = icon; b.tint = tint;
        powerBindings.add(b);
        // Smart/network: start at Checking -- the network answer is
        // the only state ever shown, fetched immediately by
        // refreshPowerStates() right after home is built.
        // IR: plain On/Off from the last toggle, shown instantly.
        boolean smart = light || "Smart TV".equals(obj.optString("type"))
                || hasNetLink(obj);
        if (smart) {
            Integer cur = powerStateCache.get(key);
            if (cur == null) powerStateCache.put(key, -1);
        } else powerStateCache.put(key, irAssumedOn(key) ? 1 : 0);
        applyPowerBinding(b);
    }
    void applyPowerBinding(PowerBinding b) {
        Integer st = powerStateCache.get(b.key);
        b.btn.setPowerState(st == null ? -1 : st);
        String label = st == null || st == -1 ? "  \u2022  \u25cb Checking\u2026"
                : st == -2 ? " \u2022 \u25cc\u00a0No\u00a0reply"
                : st == 1 ? " \u2022 \u25cf\u00a0On" : " \u2022 \u25cb\u00a0Off";
        if (b.light) {
            b.meta.setText(lightSubtitle(b.obj));
            if (b.icon != null) b.icon.setFgColor(
                    st != null && st == 1 ? b.tint : SUB);
        } else if (b.baseMeta != null) {
            // IR and Smart TV both read plain On/Off; smart adds
            // Checking/No reply until the network answers.
            b.meta.setText(b.baseMeta + label);
        }
        b.btn.setContentDescription("Power — " + b.obj.optString("name")
                + (st == null || st == -1 ? ", checking"
                   : st == -2 ? ", no reply" : st == 1 ? ", on" : ", off"));
    }
    void setPowerState(String key, Integer st) {
        if (st == null) st = -2; // smart device didn't answer
        powerStateCache.put(key, st);
        // Only a definite on/off is persisted (widget/IR sync);
        // Checking/No reply never overwrite it.
        if (prefs != null && st >= 0) prefs.edit()
                .putBoolean("widget_state_" + key, st == 1).apply();
        for (PowerBinding b : new ArrayList<>(powerBindings))
            if (b.key.equals(key)) applyPowerBinding(b);
    }
    /** Probe every smart home card immediately, in parallel, fast
     *  timeouts; each card updates the moment its device answers.
     *  Smart cards go to Checking first and only ever show the
     *  network answer (On/Off/No reply, with retries). IR cards
     *  show plain On/Off from the last toggle (no readback). */
    void refreshPowerStates(boolean manual) {
        refreshPowerStates(manual, null);
    }
    void refreshPowerStates(boolean manual, Compat.StrCallback onDone) {
        final int gen = ++powerProbeGen;
        powerProbeAt = System.currentTimeMillis();
        final java.util.concurrent.atomic.AtomicInteger remaining =
                new java.util.concurrent.atomic.AtomicInteger(0);
        final java.util.concurrent.atomic.AtomicInteger onCount =
                new java.util.concurrent.atomic.AtomicInteger(0);
        final java.util.concurrent.atomic.AtomicInteger offCount =
                new java.util.concurrent.atomic.AtomicInteger(0);
        final java.util.concurrent.atomic.AtomicInteger noReply =
                new java.util.concurrent.atomic.AtomicInteger(0);
        List<PowerBinding> smart = new ArrayList<>();
        for (PowerBinding b : new ArrayList<>(powerBindings)) {
            if (!b.light && !"Smart TV".equals(b.obj.optString("type"))
                    && !hasNetLink(b.obj)) {
                // IR: last-toggle On/Off, applied instantly, no probe.
                setPowerState(b.key, irAssumedOn(b.key) ? 1 : 0);
                if (!powerProbeDebug.containsKey(b.key))
                    powerProbeDebug.put(b.key, "IR: "
                            + (irAssumedOn(b.key) ? "on" : "off")
                            + " (last Power toggle; no readback)");
                continue;
            }
            // v7.9: never retain a stale definite state while checking.
            // A retained "On" for a TV that had since turned off made
            // the next tap send PowerOff instead of waking it.
            setPowerState(b.key, -1);
            smart.add(b);
        }
        remaining.set(smart.size());
        // v7.41: Checking can never stick. ADB/Fire probes can
        // block far longer than a card should spin (Lucas's TV /
        // SkyWorth sat on Checking in Justin's video), so any card
        // still Checking after 7s flips to amber No reply; a late
        // real answer still overwrites it when it lands.
        for (PowerBinding b : smart) {
            final PowerBinding wb = b;
            ui.postDelayed(() -> {
                if (gen != powerProbeGen) return;
                Integer cur = powerStateCache.get(wb.key);
                if (cur != null && cur == -1) setPowerState(wb.key, -2);
            }, 7000);
        }
        if (smart.isEmpty()) {
            if (manual && onDone == null) toast("No smart devices to check");
            if (onDone != null) onDone.accept(saved.isEmpty() && lights.isEmpty() ? "Up to date" : "All IR devices updated");
        }
        for (PowerBinding b : smart) {
            final PowerBinding fb = b;
            powerProbePool.execute(() -> {
                Integer st = null;
                // Retry silent devices twice before calling No reply:
                // a sleeping TV / busy light often answers the 2nd ask.
                for (int attempt = 0; attempt < 3 && st == null; attempt++) {
                    if (attempt > 0) {
                        try { Thread.sleep(attempt == 1 ? 600 : 1200); }
                        catch (Exception ignored) {}
                        if (gen != powerProbeGen) return;
                    }
                    try {
                        st = probeBindingPower(fb);
                    } catch (Throwable e) {
                        powerProbeDebug.put(fb.key, "probe error: " + e);
                    }
                }
                final Integer fst = st;
                if (fst == null) noReply.incrementAndGet();
                else if (fst == 1) onCount.incrementAndGet();
                else offCount.incrementAndGet();
                onUi(() -> {
                  try {
                    if (gen != powerProbeGen) return;
                    setPowerState(fb.key, fst); // per-device, as it answers
                    String tk = fb.light ? null : linkTargetKey(fb.obj);
                    if (tk != null && !tk.equals(fb.key))
                        setPowerState(tk, fst); // linked pair stays in sync
                    if (remaining.decrementAndGet() == 0) {
                        String summary = onCount.get() + " on \u00b7 "
                                + offCount.get() + " off"
                                + (noReply.get() > 0 ? " \u00b7 " + noReply.get() + " no reply" : "");
                        if (onDone != null) onDone.accept(summary);
                        else if (manual) toast("Power check: " + summary + " — details in Settings");
                    }
                  } catch (Throwable ignored) {}
                });
            });
        }
    }
    String powerDebugLine(String key, String name) {
        String d = powerProbeDebug.get(key);
        return name + ": " + (d == null ? "not checked yet" : d);
    }
    /** Probe one home card: light, Smart TV, or IR device linked to a
     *  network counterpart (state from the network only). */
    Integer probeBindingPower(PowerBinding b) {
        if (b.light) return probeLightPower(b.obj, b.key);
        if ("Smart TV".equals(b.obj.optString("type")))
            return probeTvPower(b.obj.optJSONObject("smart"), b.key);
        JSONObject lt = linkTargetLight(b.obj);
        if (lt != null) {
            Integer st = probeLightPower(lt, b.key);
            powerProbeDebug.put(b.key, "linked light " + lt.optString("name")
                    + ": " + powerProbeDebug.get(b.key));
            return st;
        }
        JSONObject sm = linkedSmart(b.obj);
        Integer st = probeTvPower(sm, b.key);
        powerProbeDebug.put(b.key, "linked " + linkLabel(b.obj)
                + ": " + powerProbeDebug.get(b.key));
        return st;
    }
    Integer probeLightPower(JSONObject r, String key) {
        SmartLightProtocol.State s = null;
        try { s = smartFetchStateBlocking(r); }
        catch (Exception e) {
            powerProbeDebug.put(key, r.optString("brand") + " "
                    + r.optString("ip") + ": no reply (" + e + ")");
            return null;
        }
        if (s == null || !s.known) {
            powerProbeDebug.put(key, r.optString("brand") + " "
                    + r.optString("ip") + ": no state reply");
            return null;
        }
        powerProbeDebug.put(key, r.optString("brand") + " "
                + r.optString("ip") + ": " + (s.on ? "on" : "off"));
        try {
            r.put("on", s.on);
            if (s.brightness > 0) r.put("brightness", s.brightness);
        } catch (Exception ignored) {}
        persistLights();
        return s.on ? 1 : 0;
    }
    Integer probeTvPower(JSONObject smart, String key) {
        if (smart == null) { powerProbeDebug.put(key, "Smart TV: not linked"); return null; }
        String platform = smart.optString("platform"), ip = smart.optString("ip");
        if (ip.isEmpty()) { powerProbeDebug.put(key, platform + ": no IP saved"); return null; }
        try {
            switch (platform) {
                case "roku": {
                    HttpRes res = httpFast("GET", "http://" + ip + ":8060/query/device-info");
                    if (res.code != 200) {
                        powerProbeDebug.put(key, "Roku " + ip + ": HTTP " + res.code);
                        return null;
                    }
                    String pm = xmlTag(res.body, "power-mode");
                    String activeXml = rokuActiveAppXml(ip);
                    int mapped = SmartTvProtocol.rokuState(pm, activeXml);
                    try {
                        smart.put("lastPowerMode", pm);
                        smart.put("lastActiveApp", activeXml == null
                                ? "(query failed)"
                                : SmartTvProtocol.rokuActiveApp(activeXml));
                    } catch (Exception ignored) {}
                    if (mapped < 0) {
                        powerProbeDebug.put(key, "Roku " + ip
                                + ": reachable, no power-mode (unknown, not assumed on)"
                                + rokuDiagSuffix(smart));
                        return null;
                    }
                    boolean on = mapped == 1;
                    String wmac = xmlTag(res.body, "wifi-mac");
                    String emac = xmlTag(res.body, "ethernet-mac");
                    try {
                        if (!wmac.isEmpty()) smart.put("wifiMac", wmac);
                        if (!emac.isEmpty()) smart.put("ethMac", emac);
                        String mac = !wmac.isEmpty() ? wmac : emac;
                        if (!mac.isEmpty()) smart.put("mac", mac);
                    } catch (Exception ignored) {}
                    powerProbeDebug.put(key, "Roku " + ip + ": power-mode=" + pm
                            + rokuDiagSuffix(smart)
                            + (on ? " state=on"
                               : "PowerOn".equalsIgnoreCase(pm)
                                 ? " state=off (blank/power-saver panel, wakeable)"
                                 : " state=off"));
                    try { smart.put("on", on); } catch (Exception ignored) {}
                    persistSaved();
                    return on ? 1 : 0;
                }
                case "samsung": {
                    HttpRes res = httpFast("GET", "http://" + ip + ":8001/api/v2/");
                    if (res.code != 200) {
                        powerProbeDebug.put(key, "Samsung " + ip + ": HTTP " + res.code);
                        return null;
                    }
                    String ps = "";
                    try { ps = new JSONObject(res.body).optJSONObject("device")
                            .optString("PowerState"); } catch (Exception ignored) {}
                    boolean on = !ps.equalsIgnoreCase("standby");
                    powerProbeDebug.put(key, "Samsung " + ip + ": PowerState="
                            + (ps.isEmpty() ? "(none, reachable=on)" : ps));
                    try { smart.put("on", on); } catch (Exception ignored) {}
                    persistSaved();
                    return on ? 1 : 0;
                }
                case "lg": {
                    String lgKey = loadSecret("tv_" + smart.optString("id"));
                    if (lgKey.isEmpty()) { // never trigger pairing
                        powerProbeDebug.put(key, "LG " + ip + ": not paired");
                        return null;
                    }
                    if (!portOpen(ip, 3001, 700) && !portOpen(ip, 3000, 700)) {
                        powerProbeDebug.put(key, "LG " + ip + ": port closed");
                        return null;
                    }
                    String key2 = lgKey;
                    String resp = lgRequestBody(ip, key2,
                            "ssap://com.webos.service.tvpower/power/getPowerState", null);
                    String low = resp.toLowerCase(java.util.Locale.US);
                    if (low.contains("\"state\":\"active\"")
                            || low.contains("screen on")) {
                        try { smart.put("on", true); } catch (Exception ignored) {}
                        persistSaved();
                        powerProbeDebug.put(key, "LG " + ip + ": active/on");
                        return 1;
                    }
                    if (low.contains("suspend") || low.contains("standby")
                            || low.contains("screen off")) {
                        try { smart.put("on", false); } catch (Exception ignored) {}
                        persistSaved();
                        powerProbeDebug.put(key, "LG " + ip + ": standby/off");
                        return 0;
                    }
                    powerProbeDebug.put(key, "LG " + ip + ": unrecognised state reply");
                    return null;
                }
                default: { // Fire / Android
                    if (isRemoteTransport(smart)) {
                        byte[][] id = atvIdentity();
                        Integer st = AtvRemoteClient.probeStarted(ip, id[0], id[1]);
                        powerProbeDebug.put(key, platform + " " + ip
                                + ": remote 6466 " + (st == null ? "no reply"
                                        : st == 1 ? "started/on" : "standby/off"));
                        if (st != null) {
                            try { smart.put("on", st == 1); } catch (Exception ignored) {}
                            persistSaved();
                        }
                        return st;
                    }
                    // v7.59: only send quiet ADB probe if this TV already
                    // accepted our key once. Untrusted TVs never get probed
                    // on open/scan — wait until the user taps Power or a
                    // remote button that requires ADB.
                    if (!isAdbTrusted(ip)) {
                        powerProbeDebug.put(key, platform + " " + ip
                                + ": ADB not paired yet — skipped automatic probe (tap Power or a button to connect)");
                        return null;
                    }
                    String out = adbShellQuiet(ip,
                            "dumpsys power | grep -i mWakefulness");
                    if (out == null) {
                        powerProbeDebug.put(key, platform + " " + ip
                                + ": trusted TV didn't answer quiet ADB probe");
                        return null;
                    }
                    String low = out.toLowerCase(java.util.Locale.US);
                    if (low.contains("awake")) {
                        powerProbeDebug.put(key, platform + " " + ip + ": Awake");
                        return 1;
                    }
                    if (low.contains("asleep") || low.contains("dozing")) {
                        powerProbeDebug.put(key, platform + " " + ip + ": Asleep");
                        return 0;
                    }
                    powerProbeDebug.put(key, platform + " " + ip + ": dumpsys gave no wakefulness");
                    return null;
                }
            }
        } catch (Exception e) {
            powerProbeDebug.put(key, platform + " " + ip + ": no reply (" + e + ")");
            return null;
        }
    }
    // ---------- Settings ----------
    LinearLayout settingCard(LinearLayout parent, String title) {
        parent.addView(text(title, 15, SUB, true), lp(-1, -2, 24));
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(CARD, 24)); card.setPadding(dp(18), dp(16), dp(18), dp(16));
        parent.addView(card, lp(-1, -2, 10));
        return card;
    }
    void segmented(LinearLayout card, String[] labels, String[] values, String current, String key) {
        // Max 3 per row: 4-5 options wrap to two rows instead of cramming
        // (labels clipped/overlapped at large font scales in one row).
        int perRow = labels.length <= 3 ? labels.length : (labels.length + 1) / 2;
        for (int start = 0; start < labels.length; start += perRow) {
            LinearLayout r = row(); r.setBackground(round(CHIP, 99));
            r.setPadding(dp(4), dp(4), dp(4), dp(4));
            int end = Math.min(labels.length, start + perRow);
            for (int i = start; i < end; i++) {
                final String val = values[i]; boolean sel = val.equals(current);
                Button b = btn(labels[i], sel ? BLUE : Color.TRANSPARENT, sel ? onAccent() : INK, 99);
                b.setTextSize(15);
                b.setPadding(dp(4), dp(8), dp(4), dp(8));
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, dp(48), 1);
                if (i > start) bp.leftMargin = dp(4);
                b.setLayoutParams(bp);
                b.setOnClickListener(v -> setSetting(key, val));
                if (sel) accentRefreshers.add(() -> {
                    b.setBackground(round(BLUE, 99)); b.setTextColor(onAccent());
                });
                r.addView(b);
            }
            // pad short last row so buttons keep the same width as row 1
            for (int i = end - start; i < perRow; i++) {
                View spacer = new View(this);
                LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, dp(48), 1);
                sp.leftMargin = dp(4); spacer.setLayoutParams(sp); r.addView(spacer);
            }
            if (start > 0) card.addView(r, lp(-1, -2, 8)); else card.addView(r);
        }
    }
    void toggleRow(LinearLayout card, String label, String sub, boolean on, String key) {
        LinearLayout r = row(); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(0, dp(8), 0, dp(8));
        LinearLayout mid = new LinearLayout(this); mid.setOrientation(LinearLayout.VERTICAL);
        mid.addView(text(label, 17, INK, false));
        mid.addView(text(sub, 13, SUB, false));
        mid.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1)); r.addView(mid);
        Button sw = btn(on ? "●  " : "  ●", on ? GREEN : CHIP, Color.WHITE, 99);
        sw.setTextSize(14); sw.setLayoutParams(new LinearLayout.LayoutParams(dp(64), dp(38)));
        sw.setContentDescription(label + (on ? " on" : " off"));
        sw.setOnClickListener(v -> { prefs.edit().putBoolean(key, !on).apply(); applySettings(); rebuildKeepingScroll(this::showSettings); });
        r.addView(sw); card.addView(r);
    }
    /** Persist + apply accent everywhere, refreshing live settings views in place. */
    void applyAccent(int color) {
        prefs.edit().putInt("accent", color | 0xFF000000).apply();
        applySettings();
        for (Runnable r : new ArrayList<>(accentRefreshers)) r.run();
    }
    /** Pin a widget from inside the app (API 26+); setup opens after the
     *  launcher confirms placement. Falls back to instructions. */
    void requestPinWidget(Class<?> provider) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                android.appwidget.AppWidgetManager mgr =
                        android.appwidget.AppWidgetManager.getInstance(this);
                if (mgr.isRequestPinAppWidgetSupported()) {
                    // Success callback opens the device picker directly
                    // (configuration_optional widgets may not get a
                    // launcher-launched setup screen). Mutable so the
                    // system can fill in EXTRA_APPWIDGET_ID.
                    String kind = WidgetProtocol.kindFromProviderClass(
                            provider.getName());
                    Intent cb = new Intent(this, WidgetPinReceiver.class);
                    cb.setAction(WidgetPinReceiver.ACTION_PINNED);
                    cb.putExtra("widget_kind", kind);
                    PendingIntent callback = PendingIntent.getBroadcast(this,
                            WidgetProtocol.configRequestCode(0)
                                    + kind.hashCode(), cb,
                            PendingIntent.FLAG_UPDATE_CURRENT
                                    | (Build.VERSION.SDK_INT >= 31
                                            ? PendingIntent.FLAG_MUTABLE : 0));
                    boolean sent = mgr.requestPinAppWidget(
                            new android.content.ComponentName(this, provider),
                            null, callback);
                    toast(sent ? "Confirm on your home screen to place the widget"
                               : "Launcher didn't accept — long-press home screen → Widgets → Couch Commander");
                    return;
                }
            }
        } catch (Exception ignored) {}
        toast("Long-press your home screen → Widgets → Couch Commander");
    }
    void showSettings() {
        accentRefreshers.clear();
        backAction = this::showHome;
        LinearLayout l = root();
        l.addView(header("Settings", this::showHome));
        LinearLayout theme = settingCard(l, "APPEARANCE");
        theme.addView(text("Theme", 17, INK, false));
        theme.addView(text("OLED is true black — saves battery on OLED screens. System matches your phone.", 13, SUB, false), lp(-1, -2, 4));
        LinearLayout segWrap = new LinearLayout(this); segWrap.setOrientation(LinearLayout.VERTICAL);
        theme.addView(segWrap, lp(-1, -2, 14));
        segmented(segWrap, new String[]{"Light", "Dark", "OLED", "System"},
                new String[]{"light", "dark", "oled", "system"}, prefs.getString("theme", "light"), "theme");
        theme.addView(text("Accent color", 17, INK, false), lp(-1, -2, 20));
        theme.addView(text("Drag anywhere on the wheel — the color applies when you lift your finger", 13, SUB, false), lp(-1, -2, 4));
        // --- RGB color wheel + brightness + live preview ---
        final ColorWheelView wheel = new ColorWheelView(this);
        wheel.setColor(BLUE);
        wheel.setContentDescription("RGB accent color wheel");
        LinearLayout.LayoutParams wheelP = new LinearLayout.LayoutParams(dp(288), dp(288));
        wheelP.gravity = Gravity.CENTER_HORIZONTAL; wheelP.topMargin = dp(14);
        theme.addView(wheel, wheelP);
        // brightness: label + percent on their own row, full-width slider
        // below (the old single row crammed label/slider/percent together
        // and the thumb/track tints vanished against the card).
        LinearLayout brightLabelRow = row(); brightLabelRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView brightLabel = text("Brightness", 15, INK, false);
        brightLabel.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        brightLabelRow.addView(brightLabel);
        final TextView brightPct = text(Math.round(wheel.brightness() * 100) + "%", 15, INK, true);
        brightPct.setMinWidth(dp(52)); brightPct.setGravity(Gravity.END);
        brightPct.setSingleLine(true);
        brightLabelRow.addView(brightPct);
        theme.addView(brightLabelRow, lp(-1, -2, 12));
        final SeekBar bright = new SeekBar(this);
        bright.setMax(1000);
        bright.setProgress(Math.round(wheel.brightness() * 1000));
        bright.setPadding(dp(6), dp(10), dp(6), dp(10));
        // Big thumb in the accent color with a white ring — always visible.
        final GradientDrawable brightThumb = new GradientDrawable();
        brightThumb.setShape(GradientDrawable.OVAL);
        brightThumb.setColor(BLUE);
        brightThumb.setStroke(dp(3), Color.WHITE);
        brightThumb.setSize(dp(28), dp(28));
        bright.setThumb(brightThumb);
        if (Build.VERSION.SDK_INT >= 21) {
            bright.setSplitTrack(false);
            bright.setProgressBackgroundTintList(ColorStateList.valueOf(
                    darkMode ? 0xFF3A3A3A : 0xFFD8D8D8));
        }
        tintSeek(bright, BLUE, 0);
        // Don't let the settings ScrollView steal the slider drag.
        bright.setOnTouchListener((v, e) -> {
            if (v.getParent() != null)
                v.getParent().requestDisallowInterceptTouchEvent(
                        e.getActionMasked() != MotionEvent.ACTION_UP
                        && e.getActionMasked() != MotionEvent.ACTION_CANCEL);
            return false;
        });
        theme.addView(bright, lp(-1, -2, 2));
        // live preview: sample button + hex/RGB readout on separate lines;
        // the accent-link sample gets its OWN row below so nothing can
        // collide at large font scales (it used to overlap the RGB text).
        LinearLayout previewRow = row(); previewRow.setGravity(Gravity.CENTER_VERTICAL);
        final Button sample = btn("OK", BLUE, onAccent(), 99); sample.setTextSize(17);
        sample.setLayoutParams(new LinearLayout.LayoutParams(dp(88), dp(52)));
        sample.setContentDescription("Accent preview");
        previewRow.addView(sample);
        LinearLayout readout = new LinearLayout(this); readout.setOrientation(LinearLayout.VERTICAL);
        readout.setPadding(dp(16), 0, 0, 0);
        final TextView hexText = text(hexOf(BLUE), 19, INK, true);
        hexText.setSingleLine(true);
        final TextView rgbText = text("", 14, SUB, false);
        rgbText.setSingleLine(true);
        readout.addView(hexText);
        readout.addView(rgbText, lp(-1, -2, 3));
        readout.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        previewRow.addView(readout);
        theme.addView(previewRow, lp(-1, -2, 14));
        LinearLayout linkRow = row(); linkRow.setGravity(Gravity.CENTER_VERTICAL);
        final TextView linkSample = text("Accent link", 15, accentInk(), true);
        linkSample.setSingleLine(true);
        linkSample.setPaintFlags(linkSample.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        linkRow.addView(linkSample);
        TextView linkNote = text("  — links & highlights", 13, SUB, false);
        linkNote.setSingleLine(true);
        linkRow.addView(linkNote);
        theme.addView(linkRow, lp(-1, -2, 10));
        Runnable refreshPreview = () -> {
            sample.setBackground(round(BLUE, 99)); sample.setTextColor(onAccent());
            hexText.setText(hexOf(BLUE));
            rgbText.setText("R " + Color.red(BLUE) + "   G " + Color.green(BLUE) + "   B " + Color.blue(BLUE));
            linkSample.setTextColor(accentInk());
            brightThumb.setColor(BLUE);
            tintSeek(bright, BLUE, 0);
            // Keep slider + percent in sync with the wheel (quick picks,
            // reset, cancel). setProgress here is not fromUser, so the
            // change listener ignores it — no feedback loop.
            bright.setProgress(Math.round(wheel.brightness() * 1000));
            brightPct.setText(Math.round(wheel.brightness() * 100) + "%");
        };
        accentRefreshers.add(refreshPreview);
        refreshPreview.run();
        // Dragging only previews (sample/hex/link/slider tint). Persisting +
        // re-applying settings on every move event is what made the wheel
        // feel laggy; the color commits app-wide when the finger lifts.
        Compat.IntCallback previewAccent = color -> {
            BLUE = color | 0xFF000000;
            refreshPreview.run();
        };
        wheel.setListener(new ColorWheelView.Listener() {
            public void onPreview(int color) { previewAccent.accept(color); }
            public void onCommit(int color) {
                brightPct.setText(Math.round(wheel.brightness() * 100) + "%");
                applyAccent(color);
            }
            public void onCancel(int color) { previewAccent.accept(color); }
        });
        bright.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                wheel.setBrightness(progress / 1000f);
                brightPct.setText(Math.round(progress / 10f) + "%");
                previewAccent.accept(wheel.getColor());
            }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {
                wheel.markCommitted();
                applyAccent(wheel.getColor());
            }
        });
        // preset quick picks (ring shows when current color matches exactly)
        theme.addView(text("Quick picks", 14, SUB, true), lp(-1, -2, 18));
        // Weighted cells so all 6 quick picks always fit the card width
        // (fixed 48dp + margins overflowed and cut the last swatch off).
        LinearLayout swatches = row(); swatches.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < ACCENTS.length; i++) {
            final int col = ACCENTS[i];
            Button sw = btn("", col, Color.WHITE, 99);
            sw.setTextSize(18);
            sw.setLayoutParams(new LinearLayout.LayoutParams(dp(46), dp(46)));
            LinearLayout cell = new LinearLayout(this);
            cell.setGravity(Gravity.CENTER);
            cell.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
            cell.addView(sw);
            sw.setContentDescription(ACCENT_NAMES[i] + " accent");
            Runnable ring = () -> {
                GradientDrawable g = round(col, 99);
                if (col == BLUE) g.setStroke(dp(3), INK);
                sw.setBackground(g);
            };
            accentRefreshers.add(ring); ring.run();
            sw.setOnClickListener(v -> {
                wheel.setColor(col);
                bright.setProgress(Math.round(wheel.brightness() * 1000));
                brightPct.setText(Math.round(wheel.brightness() * 100) + "%");
                applyAccent(col);
            });
            swatches.addView(cell);
        }
        theme.addView(swatches, lp(-1, -2, 12));
        Button resetBlue = btn("Reset to default blue", Color.TRANSPARENT, accentInk(), 99);
        accentRefreshers.add(() -> resetBlue.setTextColor(accentInk()));
        resetBlue.setOnClickListener(v -> {
            wheel.setColor(ACCENTS[0]);
            bright.setProgress(Math.round(wheel.brightness() * 1000));
            brightPct.setText(Math.round(wheel.brightness() * 100) + "%");
            applyAccent(ACCENTS[0]);
            toast("Accent reset to default blue");
        });
        theme.addView(resetBlue, lp(-1, dp(48), 8));
        LinearLayout layout = settingCard(l, "LAYOUT");
        layout.addView(text("Button size", 17, INK, false));
        layout.addView(text("Compact fits more, Large is easier to tap", 13, SUB, false), lp(-1, -2, 4));
        LinearLayout densWrap = new LinearLayout(this); densWrap.setOrientation(LinearLayout.VERTICAL);
        layout.addView(densWrap, lp(-1, -2, 14));
        segmented(densWrap, new String[]{"Compact", "Comfortable", "Large"},
                new String[]{"compact", "comfortable", "large"}, prefs.getString("density", "comfortable"), "density");
        LinearLayout feedback = settingCard(l, "FEEDBACK");
        toggleRow(feedback, "Haptic feedback", "Vibrate briefly when a code is sent", haptics, "haptics");
        toggleRow(feedback, "Button sound", "Click sound when a code is sent", pressSound, "sound");
        toggleRow(feedback, "Animations", "Screen transitions and subtle motion. Off = instant, and your phone's reduced-motion setting is always respected", animations, "animations");
        LinearLayout irOut = settingCard(l, "IR OUTPUT");
        irOut.addView(text("Send IR through", 17, INK, false));
        irOut.addView(text("Auto always uses the built-in blaster when this phone has one "
                + "(USB is only a fallback with no built-in emitter). "
                + "Audio modes drive a 3.5mm/USB-audio IR LED adapter — set media volume to max.",
                13, SUB, false), lp(-1, -2, 4));
        irOut.addView(text(hasIr() ? "● Built-in IR blaster detected — Auto sends through it"
                : "○ No built-in IR blaster detected on this phone",
                14, hasIr() ? GREEN : SUB, true), lp(-1, -2, 8));
        LinearLayout irWrap = new LinearLayout(this); irWrap.setOrientation(LinearLayout.VERTICAL);
        irOut.addView(irWrap, lp(-1, -2, 14));
        segmented(irWrap, new String[]{"Auto", "Built-in", "USB", "Audio 1", "Audio 2"},
                new String[]{"auto", "builtin", "usb", "audio1", "audio2"},
                irOutputMode(), "ir_output");
        irOut.addView(text(dongleStatus(), 14, SUB, false), lp(-1, -2, 8));
        irOut.addView(text(irOutputDiagLine(), 13, SUB, false), lp(-1, -2, 4));
        if (!lastIrDiag.isEmpty())
            irOut.addView(text("Last send: " + lastIrDiag, 12, SUB, false),
                    lp(-1, -2, 8));
        Button selfTest = btn("Blaster self-test (Samsung Power)", CHIP, INK, 99);
        selfTest.setOnClickListener(v -> {
            blasterSelfTest(); rebuildKeepingScroll(this::showSettings);
        });
        irOut.addView(selfTest, lp(-1, dp(50), 10));
        Button dongleBtn = btn("Grant USB permission / re-check", CHIP, INK, 99);
        dongleBtn.setOnClickListener(v -> { requestDonglePermission(); rebuildKeepingScroll(this::showSettings); });
        irOut.addView(dongleBtn, lp(-1, dp(50), 10));
        // Backup / restore
        LinearLayout backup = settingCard(l, "BACKUP");
        backup.addView(text("Export or import your saved devices, smart lights, rooms, "
                + "custom themes and settings as a JSON file. API keys and pairing "
                + "tokens are never exported — re-pair lights/TVs after importing "
                + "on a new phone.", 13, SUB, false));
        Button exportBtn = btn("Export backup", BLUE, onAccent(), 99);
        exportBtn.setOnClickListener(v -> exportBackup());
        backup.addView(exportBtn, lp(-1, dp(52), 14));
        Button importBtn = btn("Import backup", CHIP, INK, 99);
        importBtn.setOnClickListener(v -> importBackup());
        backup.addView(importBtn, lp(-1, dp(52), 10));
        // Advanced diagnostics: hidden by default (release polish) — dongle
        // VID/PID details, ADB fingerprint/handshake log live in here.
        LinearLayout adv = settingCard(l, "ADVANCED");
        boolean showDiag = prefs.getBoolean("show_diagnostics", false);
        Button diagToggle = btn(showDiag ? "Hide diagnostics" : "Advanced diagnostics",
                CHIP, INK, 99);
        diagToggle.setOnClickListener(v -> {
            prefs.edit().putBoolean("show_diagnostics", !showDiag).apply();
            rebuildKeepingScroll(this::showSettings);
        });
        adv.addView(diagToggle, lp(-1, dp(52), 4));
        LinearLayout adbCard = adv;
        if (showDiag) {
        adbCard.addView(text("Supported dongles: Tiqiaa / ZaZaRemote / Tview USB-C IR "
                + "(VID 10C4 or 045E, PID 8468) and ElkSmart / Ocrustar D552/D226 (VID 045C). "
                + "Other dongles are locked to their vendor apps and won't work here. "
                + "Phone must support USB host/OTG.", 13, SUB, false), lp(-1, -2, 14));
        adbCard.addView(text("Android TV / Fire TV (ADB)", 17, INK, true), lp(-1, -2, 18));
        adbCard.addView(text("ADB key fingerprint (MD5)", 17, INK, false));
        adbCard.addView(text(adbFingerprintForSettings(), 14, SUB, false), lp(-1, -2, 4));
        adbCard.addView(text("This is the same fingerprint the TV shows in its "
                + "\u201cAllow USB debugging?\u201d prompt \u2014 they should match exactly, "
                + "and it should never change between launches. If the TV prompt shows a "
                + "different fingerprint each time, the stored key is being regenerated.",
                13, SUB, false), lp(-1, -2, 6));
        adbCard.addView(text("Last TV connection", 17, INK, false), lp(-1, -2, 16));
        adbCard.addView(text(prefs.getString("adb_last_auth",
                "No Android TV / Fire TV connection yet"), 14, SUB, false), lp(-1, -2, 4));
        String authSteps = prefs.getString("adb_auth_steps", "");
        if (!authSteps.isEmpty()) {
            adbCard.addView(text("Last handshake steps", 17, INK, false), lp(-1, -2, 16));
            adbCard.addView(text(authSteps, 13, SUB, false), lp(-1, -2, 4));
        }
        Button resetAdb = btn("Reset ADB identity", CHIP, RED, 99);
        resetAdb.setOnClickListener(v -> {
            AlertDialog dialog = themedDialog().setTitle("Reset ADB identity?")
                .setMessage("Couch Commander will forget its ADB key. The next Android TV / "
                    + "Fire TV launch will ask \u201cAllow USB debugging?\u201d once more. "
                    + "Only do this if the fingerprint above keeps changing.")
                .setPositiveButton("Reset", (d, w) -> {
                    prefs.edit().remove("adb_priv").remove("adb_pub").remove("adb_keypair")
                        .remove("adb_auth_steps")
                        .putString("adb_last_auth", "ADB identity reset \u2014 next TV launch will prompt once")
                        .commit();
                    adbKeyCache = null;
                    adbCloseCached();
                    toast("ADB identity reset");
                    rebuildKeepingScroll(this::showSettings);
                }).setNegativeButton("Cancel", null).create();
            dialog.setOnShowListener(d -> { styleOledDialog(dialog); styleDialogButtons(dialog, true); });
            dialog.show();
        });
        adbCard.addView(resetAdb, lp(-1, dp(50), 14));
        } // end diagnostics
        // Home-screen widgets: pin from inside the app (bypasses launcher
        // picker quirks). Zero battery use: widgets never poll.
        LinearLayout widgetsCard = settingCard(l, "HOME SCREEN WIDGETS");
        widgetsCard.addView(text("Add a widget without hunting through the launcher: "
                + "tap one, confirm on your home screen, then pick the device/room. "
                + "Widgets never poll or run in the background — they only act when tapped.",
                13, SUB, false));
        Button pinDevice = btn("Add device widget", BLUE, onAccent(), 99);
        pinDevice.setOnClickListener(v -> requestPinWidget(DeviceWidgetProvider.class));
        widgetsCard.addView(pinDevice, lp(-1, dp(52), 14));
        Button pinRoom = btn("Add room widget", CHIP, INK, 99);
        pinRoom.setOnClickListener(v -> requestPinWidget(RoomWidgetProvider.class));
        widgetsCard.addView(pinRoom, lp(-1, dp(52), 10));
        Button pinFav = btn("Add favorites widget", CHIP, INK, 99);
        pinFav.setOnClickListener(v -> requestPinWidget(FavoritesWidgetProvider.class));
        widgetsCard.addView(pinFav, lp(-1, dp(52), 10));
        // Updates from GitHub releases (UpdateProtocol.REPO_SLUG).
        LinearLayout updates = settingCard(l, "UPDATES");
        updates.addView(text("Current version: " + currentVersionName(), 17, INK, false));
        updates.addView(text("What's new in 7.64:\n\u2022 Roku Back button redrawn as a clean, balanced arrow, with tidier Home, replay, and options icons.\n\u2022 Roku pad is more compact, so Mute and Volume sit on screen without scrolling.", 14, SUB, false), lp(-1, -2, 10));
        updates.addView(text("New versions are published as GitHub releases ("
                + UpdateProtocol.REPO_SLUG + "). Downloading an update "
                + "installs it over this copy — your devices and settings stay.",
                13, SUB, false), lp(-1, -2, 4));
        toggleRow(updates, "Check automatically",
                "Once per launch, about 40 seconds after opening",
                prefs.getBoolean("update_auto", true), "update_auto");
        updateLastCheckedView = text(lastCheckedText(), 14, SUB, false);
        updates.addView(updateLastCheckedView, lp(-1, -2, 10));
        updateCheckButton = btn(updateCheckRunning
                ? "Checking\u2026" : "Check for updates", BLUE, onAccent(), 99);
        updateCheckButton.setEnabled(!updateCheckRunning);
        updateCheckButton.setMinHeight(dp(52));
        updateCheckButton.setOnClickListener(v -> checkForUpdates(true));
        updates.addView(updateCheckButton, lp(-1, -2, 14));
        LinearLayout powerCard = settingCard(l, "POWER STATE CHECK");
        powerCard.addView(text(powerProbeAt == 0
                ? "No check yet this launch."
                : "Last check: " + new java.text.SimpleDateFormat(
                        "h:mm:ss a", java.util.Locale.US)
                        .format(new java.util.Date(powerProbeAt))
                        + " — probes run immediately on open, in parallel.",
                14, SUB, false));
        for (JSONObject r : saved)
            if ("Smart TV".equals(r.optString("type")) || hasFunction(r, "Power"))
                powerCard.addView(text(powerDebugLine(devKey(r),
                        r.optString("name")), 13, SUB, false), lp(-1, -2, 6));
        for (JSONObject r : lights)
            powerCard.addView(text(powerDebugLine(lightKey(r),
                    r.optString("name")), 13, SUB, false), lp(-1, -2, 6));
        Button powerRefresh = btn("Refresh power states now", BLUE, onAccent(), 99);
        powerRefresh.setMinHeight(dp(52));
        powerRefresh.setOnClickListener(v -> {
            toast("Checking devices\u2026");
            refreshPowerStates(true);
            ui.postDelayed(() -> rebuildKeepingScroll(this::showSettings), 2500);
        });
        powerCard.addView(powerRefresh, lp(-1, -2, 14));
        Button shareDiag = btn("Share power diagnostics", CHIP, INK, 99);
        shareDiag.setMinHeight(dp(52));
        shareDiag.setOnClickListener(v -> {
            StringBuilder sb = new StringBuilder();
            sb.append("Couch Commander ").append(currentVersionName())
                    .append(" power diagnostics\n");
            for (JSONObject r : saved)
                sb.append(powerDebugLine(devKey(r), r.optString("name"))).append("\n");
            for (JSONObject r : lights)
                sb.append(powerDebugLine(lightKey(r), r.optString("name"))).append("\n");
            java.util.Set<String> wakeSeen = new java.util.HashSet<>();
            for (java.util.Map.Entry<String, String> e : wakeDebug.entrySet()) {
                wakeSeen.add(e.getKey());
                sb.append("\nPower log ").append(e.getKey()).append(":\n")
                        .append(e.getValue()).append("\n");
            }
            for (JSONObject r : saved) {
                JSONObject sm = "Smart TV".equals(r.optString("type"))
                        ? r.optJSONObject("smart") : linkedSmart(r);
                if (sm == null) continue;
                String k = sm.optString("id") + "@" + sm.optString("ip");
                if (wakeSeen.contains(k)) continue;
                String wl = storedWakeLog(sm);
                if (wl != null) sb.append("\nPower log ").append(k)
                        .append(":\n").append(wl).append("\n");
            }
            String atvLogText = prefs.getString("atv_remote_log", "");
            if (!atvLogText.isEmpty()) sb.append("\nAndroid TV Remote log:\n")
                    .append(atvLogText).append("\n");
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("text/plain");
            share.putExtra(Intent.EXTRA_SUBJECT, "Couch Commander power diagnostics");
            share.putExtra(Intent.EXTRA_TEXT, sb.toString());
            try { startActivity(Intent.createChooser(share, "Share diagnostics")); }
            catch (Exception e) { toast("No app to share with"); }
        });
        powerCard.addView(shareDiag, lp(-1, -2, 10));
        // Wake test (v7.8): run the aggressive wake sequence on demand
        // and show every stage, so a TV that won't wake from another
        // room is diagnosable instead of a mystery.
        for (JSONObject r : saved) {
            JSONObject sm = "Smart TV".equals(r.optString("type"))
                    ? r.optJSONObject("smart") : linkedSmart(r);
            if (sm == null || sm.optString("ip").isEmpty()) continue;
            Button wakeTest = btn("Wake test: " + r.optString("name"),
                    CHIP, INK, 99);
            wakeTest.setMinHeight(dp(52));
            wakeTest.setOnClickListener(v -> {
                toast("Wake test: " + r.optString("name") + "…");
                bg(() -> {
                    boolean ok = wakeTvAggressive(sm);
                    onUi(() -> {
                        toast(ok ? r.optString("name") + " woke up"
                                : r.optString("name")
                                        + " didn't confirm — log below");
                        refreshPowerStates(false);
                        rebuildKeepingScroll(this::showSettings);
                    });
                });
            });
            powerCard.addView(wakeTest, lp(-1, -2, 10));
            String wl = storedWakeLog(sm);
            if (wl != null) {
                // v7.41: collapsed by default -- the full log is
                // pages long and buried Report/About in Settings.
                final TextView logView = text("Power log \u2014 "
                        + r.optString("name") + ":\n" + wl,
                        12, SUB, false);
                logView.setVisibility(View.GONE);
                Button logToggle = btn("Show power log: "
                        + r.optString("name"), CHIP, SUB, 99);
                logToggle.setTextSize(13);
                logToggle.setOnClickListener(v -> {
                    boolean show = logView.getVisibility() != View.VISIBLE;
                    logView.setVisibility(show ? View.VISIBLE : View.GONE);
                    logToggle.setText((show ? "Hide" : "Show")
                            + " power log: " + r.optString("name"));
                });
                powerCard.addView(logToggle, lp(-1, dp(44), 6));
                powerCard.addView(logView, lp(-1, -2, 6));
            }
        }
        // v7.39 Report an issue: prominent, right before About.
        LinearLayout reportCard = settingCard(l, "REPORT AN ISSUE");
        reportCard.addView(text("Something not working? Tell us what happened "
                + "and Couch Commander fills in a GitHub issue with full "
                + "diagnostics attached \u2014 it opens GitHub with "
                + "everything filled in, you just tap Submit (sign in to "
                + "GitHub once if it asks). Nothing is sent until you do.",
                14, SUB, false));
        Button reportBtn = btn("Report an issue", BLUE, onAccent(), 99);
        reportBtn.setMinHeight(dp(54));
        reportBtn.setOnClickListener(v -> reportIssue("Settings"));
        reportCard.addView(reportBtn, lp(-1, -2, 14));
        LinearLayout about = settingCard(l, "ABOUT");
        about.addView(text("Couch Commander - Universal Remote "
                + currentVersionName(), 17, INK, false));
        about.addView(text(String.format(java.util.Locale.US, "%,d", IrDb.remoteCount) + " remotes in built-in database  •  " + saved.size() + " saved devices  •  " + lights.size() + " smart lights", 13, SUB, false), lp(-1, -2, 4));
        Button reset = btn("Reset appearance to defaults", CHIP, RED, 99);
        reset.setOnClickListener(v -> {
            prefs.edit().remove("theme").remove("accent").remove("density").remove("animations").apply();
            applySettings(); rebuildKeepingScroll(this::showSettings); toast("Appearance reset");
        });
        l.addView(reset, lp(-1, dp(52), 26));
        setContentView(scroll(l));
    }
    // ---------- updates (GitHub releases) ----------
    String currentVersionName() {
        try {
            String v = getPackageManager()
                    .getPackageInfo(getPackageName(), 0).versionName;
            if (v != null && !v.isEmpty()) return v;
        } catch (Exception ignored) {}
        return "7.61";
    }
    int currentVersionCode() {
        try {
            return getPackageManager()
                    .getPackageInfo(getPackageName(), 0).versionCode;
        } catch (Exception e) { return 0; }
    }
    String signingCertSha() {
        try {
            int flags = Build.VERSION.SDK_INT >= 28
                    ? android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
                    : android.content.pm.PackageManager.GET_SIGNATURES;
            android.content.pm.PackageInfo cur =
                    getPackageManager().getPackageInfo(getPackageName(), flags);
            byte[] cert = null;
            if (Build.VERSION.SDK_INT >= 28 && cur.signingInfo != null
                    && cur.signingInfo.getApkContentsSigners().length > 0)
                cert = cur.signingInfo.getApkContentsSigners()[0].toByteArray();
            else if (cur.signatures != null && cur.signatures.length > 0)
                cert = cur.signatures[0].toByteArray();
            if (cert == null) return "unknown";
            return UpdateProtocol.hex(java.security.MessageDigest
                    .getInstance("SHA-256").digest(cert));
        } catch (Exception e) { return "unknown"; }
    }
    String lastCheckedText() {
        long at = prefs.getLong("update_last_checked", 0);
        if (at <= 0) return "Last checked: never";
        Date d = new Date(at);
        return "Last checked: "
                + android.text.format.DateFormat.getDateFormat(this).format(d)
                + ", " + android.text.format.DateFormat.getTimeFormat(this).format(d);
    }
    boolean activityGone() {
        return isFinishing()
                || (Build.VERSION.SDK_INT >= 17 && isDestroyed());
    }
    /** Once per launch, ~40s in, only if the toggle is on (checked
     *  again when the delay fires, in case it was turned off). */
    void scheduleAutoUpdateCheck() {
        if (autoUpdateScheduled) return;
        autoUpdateScheduled = true;
        ui.postDelayed(() -> {
            if (!activityGone() && prefs.getBoolean("update_auto", true))
                checkForUpdates(false);
        }, UpdateProtocol.AUTO_CHECK_DELAY_MS);
    }
    void checkForUpdates(final boolean manual) {
        if (updateCheckRunning) {
            if (manual) toast("Already checking for updates\u2026");
            return;
        }
        updateCheckRunning = true;
        refreshUpdateSettingsRow();
        final AlertDialog[] progress = new AlertDialog[1];
        if (manual && !activityGone()) {
            progress[0] = themedDialog().setTitle("Check for updates")
                    .setMessage("Asking GitHub for the latest releases\u2026")
                    .setNegativeButton("Cancel", null).create();
            progress[0].setOnShowListener(d -> {
                styleOledDialog(progress[0]);
                styleDialogButtons(progress[0], false);
            });
            progress[0].show();
        }
        bg(() -> {
            JSONArray releases = null;
            String error = null;
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(
                        UpdateProtocol.RELEASES_URL).openConnection();
                Compat.enableTls12(conn); // TLS 1.2 on API 19
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(15000);
                conn.setRequestProperty("User-Agent",
                        "CouchCommander/" + currentVersionName() + " (Android)");
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
                int code = conn.getResponseCode();
                if (code == 404) {
                    // Repo/release not published yet: a completed check,
                    // not a crash. Auto stays quiet, manual explains.
                    error = "No update release found on GitHub yet \u2014 "
                            + "nothing to install.";
                } else if (code == 403 || code == 429) {
                    error = "GitHub rate-limited the update check \u2014 "
                            + "try again in a bit.";
                } else if (code < 200 || code >= 300) {
                    error = "GitHub answered HTTP " + code
                            + " \u2014 couldn't check for updates.";
                } else {
                    InputStream in = conn.getInputStream();
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192]; int n;
                    while ((n = in.read(buf)) > 0) {
                        bos.write(buf, 0, n);
                        if (bos.size() > 1024 * 1024) break; // sanity cap
                    }
                    in.close();
                    releases = new JSONArray(
                            new String(bos.toByteArray(), StandardCharsets.UTF_8));
                }
            } catch (Exception e) {
                error = "Couldn't check for updates \u2014 "
                        + "check your connection and try again.";
            } finally {
                if (conn != null) conn.disconnect();
            }
            final JSONArray rels = releases;
            final String err = error;
            onUi(() -> {
                updateCheckRunning = false;
                // Any completed check (found / up to date / failed)
                // counts as "last checked".
                prefs.edit().putLong("update_last_checked",
                        System.currentTimeMillis()).apply();
                refreshUpdateSettingsRow();
                if (progress[0] != null) progress[0].dismiss();
                if (activityGone()) return;
                if (err != null) {
                    if (manual) Toast.makeText(this, err,
                            Toast.LENGTH_LONG).show();
                    return; // auto-check failures are silent
                }
                // Latest + previous stable release (drafts and
                // prereleases skipped, like the old /latest call).
                int count = rels == null ? 0 : rels.length();
                boolean[] draft = new boolean[count];
                boolean[] prerelease = new boolean[count];
                for (int i = 0; i < count; i++) {
                    JSONObject r = rels.optJSONObject(i);
                    draft[i] = r == null || r.optBoolean("draft", false);
                    prerelease[i] = r != null
                            && r.optBoolean("prerelease", false);
                }
                int[] picked = UpdateProtocol
                        .selectReleaseIndexes(draft, prerelease);
                if (picked[0] < 0) {
                    if (manual) Toast.makeText(this,
                            "No update release found on GitHub yet \u2014 "
                            + "nothing to install.",
                            Toast.LENGTH_LONG).show();
                    return; // auto stays quiet
                }
                JSONObject rel = rels.optJSONObject(picked[0]);
                JSONObject prev = picked[1] >= 0
                        ? rels.optJSONObject(picked[1]) : null;
                String tag = rel.optString("tag_name", "");
                String latest = UpdateProtocol.normalizeVersion(tag);
                if (!UpdateProtocol.isNewer(tag, currentVersionName())) {
                    // Manual check: show what's in the current/latest
                    // release and the one before it. Auto: quiet.
                    if (manual) showUpToDate(rel, prev, latest);
                    return;
                }
                showUpdateAvailable(rel, prev, latest);
            });
        });
    }
    void refreshUpdateSettingsRow() {
        if (updateLastCheckedView != null)
            updateLastCheckedView.setText(lastCheckedText());
        if (updateCheckButton != null) {
            updateCheckButton.setEnabled(!updateCheckRunning);
            updateCheckButton.setText(updateCheckRunning
                    ? "Checking\u2026" : "Check for updates");
        }
    }
    void showUpdateAvailable(final JSONObject rel, final JSONObject prev,
            final String latest) {
        if (activityGone()) return;
        final String htmlUrl = safeGithubUrl(rel.optString("html_url", ""));
        JSONArray assets = rel.optJSONArray("assets");
        String[] names = new String[assets == null ? 0 : assets.length()];
        for (int i = 0; i < names.length; i++)
            names[i] = assets.optJSONObject(i) == null ? ""
                    : assets.optJSONObject(i).optString("name", "");
        int apkIdx = UpdateProtocol.pickApkIndex(names);
        final JSONObject apkAsset = apkIdx >= 0
                ? assets.optJSONObject(apkIdx) : null;
        final String apkUrl = apkAsset == null ? ""
                : apkAsset.optString("browser_download_url", "");
        final long apkSize = apkAsset == null ? 0
                : apkAsset.optLong("size", 0);
        final String apkDigest = apkAsset == null ? ""
                : apkAsset.optString("digest", "");
        String intro = "You're on " + currentVersionName()
                + ". Version " + latest + " is available \u2014 "
                + "update now?";
        AlertDialog.Builder b = themedDialog()
                .setTitle("Update available \u2014 v" + latest)
                .setView(releaseNotesView(intro, rel, prev,
                        "What's new in v" + latest))
                .setNegativeButton("Later", null);
        if (apkAsset != null && apkUrl.startsWith("https://")) {
            b.setPositiveButton("Download & install",
                    (d, w) -> downloadUpdate(apkUrl, latest, apkSize, htmlUrl, apkDigest));
            b.setNeutralButton("View release",
                    (d, w) -> openBrowser(htmlUrl));
        } else {
            // No APK attached to the release: hand off to the browser.
            b.setPositiveButton("View release",
                    (d, w) -> openBrowser(htmlUrl));
        }
        AlertDialog dialog = b.create();
        dialog.setOnShowListener(d -> {
            styleOledDialog(dialog);
            styleDialogButtons(dialog, false);
            Button neutral = dialog.getButton(DialogInterface.BUTTON_NEUTRAL);
            if (neutral != null) neutral.setTextColor(SUB);
        });
        dialog.show();
    }
    /** Manual check with nothing newer: current/latest release notes
     *  on top, previous release underneath, same scrollable layout. */
    void showUpToDate(final JSONObject rel, final JSONObject prev,
            final String latest) {
        if (activityGone()) return;
        final String htmlUrl = safeGithubUrl(rel.optString("html_url", ""));
        String intro = UpdateProtocol.compareVersions(
                        currentVersionName(), latest) > 0
                ? "You're on " + currentVersionName()
                        + ", newer than the latest published release (v"
                        + latest + ")."
                : "You're up to date \u2014 Couch Commander "
                        + currentVersionName() + " is the latest version.";
        AlertDialog dialog = themedDialog()
                .setTitle("Up to date \u2014 v" + latest)
                .setView(releaseNotesView(intro, rel, prev,
                        "What's in v" + latest))
                .setPositiveButton("OK", null)
                .setNeutralButton("View release",
                        (d, w) -> openBrowser(htmlUrl))
                .create();
        dialog.setOnShowListener(d -> {
            styleOledDialog(dialog);
            styleDialogButtons(dialog, false);
            Button neutral = dialog.getButton(DialogInterface.BUTTON_NEUTRAL);
            if (neutral != null) neutral.setTextColor(SUB);
        });
        dialog.show();
    }
    /** Scrollable dialog body: intro, latest release heading + its
     *  formatted notes, then the previous release's heading + notes
     *  underneath (when GitHub returned one). */
    View releaseNotesView(String intro, JSONObject rel, JSONObject prev,
            String latestHeading) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(8), dp(22), dp(4));
        box.addView(text(intro, 15, INK, false));
        addReleaseSection(box, latestHeading, rel, 16);
        if (prev != null) {
            String prevVersion = UpdateProtocol.normalizeVersion(
                    prev.optString("tag_name", ""));
            addReleaseSection(box,
                    "Previous release \u2014 v" + prevVersion, prev, 22);
        }
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(false);
        int maxH = (int) (getResources().getDisplayMetrics().heightPixels
                * 0.58f);
        sv.setLayoutParams(new LinearLayout.LayoutParams(-1,
                Math.min(dp(460), maxH)));
        sv.addView(box);
        return sv;
    }
    void addReleaseSection(LinearLayout box, String heading,
            JSONObject rel, int topMargin) {
        box.addView(text(heading, 16, accentInk(), true),
                lp(-1, -2, topMargin));
        String name = rel.optString("name", "").trim();
        String version = UpdateProtocol.normalizeVersion(
                rel.optString("tag_name", ""));
        String date = releaseDateText(rel.optString("published_at", ""));
        String sub = "";
        if (!name.isEmpty() && !name.contains(version)) sub = name;
        if (!date.isEmpty())
            sub = sub.isEmpty() ? date : sub + " \u2022 " + date;
        if (!sub.isEmpty())
            box.addView(text(sub, 13, SUB, false), lp(-1, -2, 2));
        String notes = UpdateProtocol.formatReleaseNotes(
                rel.optString("body", ""), 6000);
        if (notes.isEmpty()) notes = "No release notes were published "
                + "for this version.";
        TextView body = text(notes, 14, INK, false);
        body.setLineSpacing(0, 1.15f);
        body.setTextIsSelectable(true);
        box.addView(body, lp(-1, -2, 6));
    }
    /** "2026-12-23T..." -> locale date, "" when unparseable. */
    String releaseDateText(String publishedAt) {
        if (publishedAt == null || publishedAt.length() < 10) return "";
        try {
            java.text.SimpleDateFormat in =
                    new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US);
            Date d = in.parse(publishedAt.substring(0, 10));
            return d == null ? "" : android.text.format.DateFormat
                    .getDateFormat(this).format(d);
        } catch (Exception e) {
            return "";
        }
    }
    String safeGithubUrl(String url) {
        return url != null && url.startsWith("https://github.com/")
                ? url : UpdateProtocol.RELEASES_PAGE_URL;
    }
    void openBrowser(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "No browser available to open " + url,
                    Toast.LENGTH_LONG).show();
        }
    }
    void downloadUpdate(final String apkUrl, final String version,
            final long expectedSize, final String htmlUrl,
            final String expectedDigest) {
        updateDownloadCancelled = false;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(10), dp(22), dp(4));
        final TextView status = text("Starting download\u2026", 15, SUB, false);
        box.addView(status);
        final ProgressBar bar = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        if (Build.VERSION.SDK_INT >= 21)
            bar.setProgressTintList(ColorStateList.valueOf(accentInk()));
        box.addView(bar, lp(-1, -2, 14));
        AlertDialog dialog = themedDialog()
                .setTitle("Downloading v" + version)
                .setView(box)
                .setNegativeButton("Cancel", (d, w) -> {
                    updateDownloadCancelled = true;
                    HttpURLConnection c = updateDownloadConn;
                    if (c != null) c.disconnect();
                }).create();
        dialog.setCancelable(false);
        dialog.setOnShowListener(d -> {
            styleOledDialog(dialog); styleDialogButtons(dialog, false);
        });
        dialog.show();
        bg(() -> {
            File out = null;
            String error = null;
            HttpURLConnection conn = null;
            try {
                File dir = new File(getFilesDir(), "updates");
                if (!dir.isDirectory() && !dir.mkdirs()) {
                    dir = new File(getCacheDir(), "updates");
                    if (!dir.isDirectory() && !dir.mkdirs())
                        throw new Exception("no storage for the download");
                }
                out = new File(dir, UpdateProtocol.apkFileName(version));
                conn = (HttpURLConnection) new URL(apkUrl).openConnection();
                updateDownloadConn = conn;
                Compat.enableTls12(conn);
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setRequestProperty("User-Agent",
                        "CouchCommander/" + currentVersionName() + " (Android)");
                conn.setRequestProperty("Accept", "application/octet-stream");
                int code = conn.getResponseCode();
                if (code < 200 || code >= 300)
                    throw new Exception("download answered HTTP " + code);
                long total = conn.getContentLength();
                if (total <= 0) total = expectedSize;
                InputStream in = conn.getInputStream();
                FileOutputStream fos = new FileOutputStream(out);
                java.security.MessageDigest sha =
                        java.security.MessageDigest.getInstance("SHA-256");
                byte[] buf = new byte[16384];
                long done = 0; int n, lastPct = -1;
                while ((n = in.read(buf)) > 0) {
                    if (updateDownloadCancelled)
                        throw new Exception("cancelled");
                    fos.write(buf, 0, n);
                    sha.update(buf, 0, n);
                    done += n;
                    final int pct = total > 0
                            ? (int) Math.min(100, done * 100 / total) : -1;
                    if (pct != lastPct) {
                        lastPct = pct;
                        final long doneNow = done, totalNow = total;
                        onUi(() -> {
                            if (pct >= 0) bar.setProgress(pct);
                            status.setText(pct >= 0
                                    ? pct + "%  \u2022  " + mb(doneNow)
                                            + " of " + mb(totalNow)
                                    : mb(doneNow) + " downloaded");
                        });
                    }
                }
                fos.flush();
                try { fos.getFD().sync(); } catch (Exception ignored) {}
                fos.close(); in.close();
                String wantSha = UpdateProtocol
                        .sha256FromDigest(expectedDigest);
                if (!wantSha.isEmpty() && !wantSha.equals(
                        UpdateProtocol.hex(sha.digest())))
                    throw new Exception("download does not match "
                            + "GitHub's checksum \u2014 try again");
                if (out.length() <= 0)
                    throw new Exception("downloaded file is empty");
                if (expectedSize > 0 && out.length() != expectedSize)
                    throw new Exception("download looks incomplete ("
                            + out.length() + " of " + expectedSize + " bytes)");
            } catch (Exception e) {
                error = e.getMessage() == null ? "download failed"
                        : e.getMessage();
                if (out != null && !"cancelled".equals(error)) out.delete();
            } finally {
                updateDownloadConn = null;
                if (conn != null) conn.disconnect();
            }
            final File apk = out;
            final String err = error;
            onUi(() -> {
                dialog.dismiss();
                if (activityGone() || "cancelled".equals(err)) return;
                if (err != null) {
                    AlertDialog fail = themedDialog()
                        .setTitle("Download failed")
                        .setMessage("Couldn't download the update: " + err)
                        .setPositiveButton("Retry", (d, w) ->
                                downloadUpdate(apkUrl, version,
                                        expectedSize, htmlUrl,
                                        expectedDigest))
                        .setNeutralButton("View release",
                                (d, w) -> openBrowser(htmlUrl))
                        .setNegativeButton("Cancel", null).create();
                    fail.setOnShowListener(d -> {
                        styleOledDialog(fail);
                        styleDialogButtons(fail, false);
                        Button neutral = fail.getButton(
                                DialogInterface.BUTTON_NEUTRAL);
                        if (neutral != null) neutral.setTextColor(SUB);
                    });
                    fail.show();
                    return;
                }
                installApk(apk);
            });
        });
    }
    static String mb(long bytes) {
        return String.format(Locale.US, "%.1f MB", bytes / 1048576.0);
    }
    void installApk(final File apk) {
        // Verify the downloaded APK parses, is this app, is newer, and
        // is signed with the same certificate before handing it to the
        // installer -- otherwise Android only says "App not installed".
        if (apk != null && apk.isFile()) {
            try {
                android.content.pm.PackageManager pm = getPackageManager();
                int flags = Build.VERSION.SDK_INT >= 28
                        ? android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
                        : android.content.pm.PackageManager.GET_SIGNATURES;
                android.content.pm.PackageInfo arc =
                        pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
                android.content.pm.PackageInfo cur =
                        pm.getPackageInfo(getPackageName(), flags);
                String why = null;
                if (arc == null) why = "downloaded file is not a valid APK";
                else if (!getPackageName().equals(arc.packageName))
                    why = "wrong app in download (" + arc.packageName + ")";
                else if (arc.versionCode <= cur.versionCode)
                    why = "download is not newer (v" + arc.versionName + ")";
                else {
                    java.security.MessageDigest md =
                            java.security.MessageDigest.getInstance("SHA-256");
                    byte[] a = null, b = null;
                    if (Build.VERSION.SDK_INT >= 28
                            && arc.signingInfo != null
                            && cur.signingInfo != null) {
                        a = md.digest(arc.signingInfo
                                .getApkContentsSigners()[0].toByteArray());
                        b = md.digest(cur.signingInfo
                                .getApkContentsSigners()[0].toByteArray());
                    } else if (arc.signatures != null
                            && cur.signatures != null
                            && arc.signatures.length > 0
                            && cur.signatures.length > 0) {
                        a = md.digest(arc.signatures[0].toByteArray());
                        b = md.digest(cur.signatures[0].toByteArray());
                    }
                    if (a != null && b != null
                            && !java.util.Arrays.equals(a, b))
                        why = "signing certificate does not match";
                }
                if (why != null) {
                    apk.delete();
                    toast("Update not installed: " + why
                            + " \u2014 download it again");
                    return;
                }
            } catch (Exception ignored) {}
        }
        if (apk == null || !apk.isFile()) {
            toast("Update file is missing \u2014 download it again");
            return;
        }
        if (Build.VERSION.SDK_INT >= 26
                && !getPackageManager().canRequestPackageInstalls()) {
            // Per-app unknown-sources toggle (API 26+): explain, send
            // the user to the exact settings screen, and offer the
            // install again on return (see onResume).
            pendingInstallPath = apk.getAbsolutePath();
            pendingInstallAt = System.currentTimeMillis();
            AlertDialog dialog = themedDialog()
                .setTitle("Allow installs from Couch Commander?")
                .setMessage("Android needs your OK before Couch Commander "
                    + "can install its own update. On the next screen, "
                    + "turn on \u201cAllow from this source\u201d, then come "
                    + "back \u2014 the update is already downloaded.")
                .setPositiveButton("Open settings",
                        (d, w) -> openUnknownSourcesSettings())
                .setNegativeButton("Later", (d, w) ->
                        pendingInstallPath = null)
                .create();
            dialog.setOnShowListener(d -> {
                styleOledDialog(dialog); styleDialogButtons(dialog, false);
            });
            dialog.show();
            return;
        }
        // Install through a PackageInstaller session: we stream the
        // APK bytes to Android ourselves, so no OEM installer ever has
        // to read our content:// URI (the grant/provider handoff is
        // what MagicOS and friends report as a bare "App not
        // installed"), and the result broadcast carries the REAL
        // failure reason if Android refuses.
        if (Build.VERSION.SDK_INT >= 21) {
            toast("Preparing install\u2026");
            bg(() -> {
                String err = installViaSession(apk);
                if (err != null) onUi(() -> {
                    toast("Direct install failed (" + err
                            + ") \u2014 opening the installer instead");
                    installViaIntent(apk);
                });
            });
            return;
        }
        installViaIntent(apk);
    }
    /** Returns null once the session is committed (result arrives in
     *  InstallResultReceiver), or a short error to fall back from. */
    String installViaSession(File apk) {
        android.content.pm.PackageInstaller installer =
                getPackageManager().getPackageInstaller();
        int sessionId = -1;
        try {
            android.content.pm.PackageInstaller.SessionParams params =
                    new android.content.pm.PackageInstaller
                            .SessionParams(android.content.pm
                            .PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(getPackageName());
            params.setSize(apk.length());
            sessionId = installer.createSession(params);
            android.content.pm.PackageInstaller.Session session =
                    installer.openSession(sessionId);
            try {
                java.io.OutputStream out =
                        session.openWrite("couch-commander.apk", 0,
                                apk.length());
                InputStream in = new java.io.FileInputStream(apk);
                byte[] buf = new byte[65536]; int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                in.close();
                session.fsync(out);
                out.close();
                Intent result = new Intent(this,
                        InstallResultReceiver.class);
                result.setAction(InstallResultReceiver.ACTION);
                int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                if (Build.VERSION.SDK_INT >= 31)
                    flags |= PendingIntent.FLAG_MUTABLE;
                PendingIntent pi = PendingIntent.getBroadcast(this,
                        sessionId, result, flags);
                session.commit(pi.getIntentSender());
            } finally {
                session.close();
            }
            return null;
        } catch (Exception e) {
            if (sessionId >= 0) {
                try { installer.abandonSession(sessionId); }
                catch (Exception ignored) {}
            }
            return e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : ": " + e.getMessage());
        }
    }
    void installViaIntent(File apk) {
        try {
            Uri uri = UpdateFileProvider.uriForFile(apk);
            Intent i = new Intent(Intent.ACTION_INSTALL_PACKAGE);
            i.setDataAndType(uri, UpdateFileProvider.APK_MIME);
            i.setClipData(ClipData.newRawUri("Couch Commander update", uri));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_ACTIVITY_NEW_TASK);
            // Explicit grants too: some OEM installers run the actual
            // install in a second process that the intent flag alone
            // does not reach.
            try {
                for (android.content.pm.ResolveInfo ri
                        : getPackageManager().queryIntentActivities(i, 0))
                    grantUriPermission(ri.activityInfo.packageName, uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {}
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't open the installer: "
                    + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
    void openUnknownSourcesSettings() {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                Intent i = new Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName()));
                startActivity(i);
                return;
            } catch (Exception ignored) {}
        }
        try {
            startActivity(new Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            Toast.makeText(this, "Open Settings \u2192 Apps \u2192 "
                    + "Couch Commander \u2192 Install unknown apps",
                    Toast.LENGTH_LONG).show();
        }
    }
    // ---------- backup export / import (SAF, no storage permission) ----------
    static final int REQ_EXPORT = 7101, REQ_IMPORT = 7102;
    String backupJson() {
        try {
            JSONObject root = new JSONObject();
            root.put("couchCommanderBackup", 1);
            root.put("appVersion", currentVersionName());
            root.put("exportedAt", System.currentTimeMillis());
            JSONArray sv = new JSONArray(); for (JSONObject r : saved) sv.put(r);
            root.put("saved", sv);
            JSONArray li = new JSONArray(); for (JSONObject r : lights) li.put(r);
            root.put("lights", li);
            JSONArray rm = new JSONArray(); for (JSONObject r : rooms) rm.put(r);
            root.put("rooms", rm);
            root.put("custom_themes",
                    new JSONArray(prefs.getString("custom_themes", "[]")));
            JSONObject set = new JSONObject();
            set.put("theme", prefs.getString("theme", "light"));
            set.put("accent", prefs.getInt("accent", ACCENTS[0]));
            set.put("density", prefs.getString("density", "comfortable"));
            set.put("haptics", prefs.getBoolean("haptics", true));
            set.put("sound", prefs.getBoolean("sound", false));
            set.put("animations", prefs.getBoolean("animations", true));
            set.put("ir_output", irOutputMode());
            root.put("settings", set);
            // strip tokens/keys (Hue/Nanoleaf light tokens etc.) — never export secrets
            return BackupProtocol.stripSecrets(root.toString(2));
        } catch (Exception e) { return null; }
    }
    void exportBackup() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, "couch-commander-backup.json");
        try { startActivityForResult(i, REQ_EXPORT); }
        catch (Exception e) { toast("No file app available to save the backup"); }
    }
    void importBackup() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try { startActivityForResult(i, REQ_IMPORT); }
        catch (Exception e) { toast("No file app available to pick a backup"); }
    }
    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        android.net.Uri uri = data.getData();
        if (req == REQ_EXPORT) {
            String json = backupJson();
            if (json == null) { toast("Backup failed"); return; }
            bg(() -> {
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    out.write(json.getBytes(StandardCharsets.UTF_8));
                    onUi(() -> toast("Backup exported — " + saved.size()
                            + " devices, " + lights.size() + " lights"));
                } catch (Exception e) {
                    onUi(() -> toast("Export failed: " + e.getMessage()));
                }
            });
        } else if (req == REQ_IMPORT) {
            bg(() -> {
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] chunk = new byte[65536]; int n;
                    while ((n = in.read(chunk)) > 0) bos.write(chunk, 0, n);
                    String json = new String(bos.toByteArray(), StandardCharsets.UTF_8);
                    if (!BackupProtocol.isBackup(json)) {
                        onUi(() -> toast("That file isn't a Couch Commander backup"));
                        return;
                    }
                    JSONObject root = new JSONObject(json);
                    onUi(() -> confirmImport(root));
                } catch (Exception e) {
                    onUi(() -> toast("Import failed: " + e.getMessage()));
                }
            });
        }
    }
    void confirmImport(JSONObject root) {
        int devCount = root.optJSONArray("saved") != null
                ? root.optJSONArray("saved").length() : 0;
        int lightCount = root.optJSONArray("lights") != null
                ? root.optJSONArray("lights").length() : 0;
        int roomCount = root.optJSONArray("rooms") != null
                ? root.optJSONArray("rooms").length() : 0;
        AlertDialog dialog = themedDialog().setTitle("Import backup?")
            .setMessage("Backup contains " + devCount + " devices, " + lightCount
                + " smart lights and " + roomCount + " rooms, plus themes and settings.\n\n"
                + "Replace everything, or merge with what's already here?")
            .setPositiveButton("Replace all", (d, w) -> applyImport(root, false))
            .setNeutralButton("Merge", (d, w) -> applyImport(root, true))
            .setNegativeButton("Cancel", null).create();
        dialog.setOnShowListener(d -> { styleOledDialog(dialog);
            styleDialogButtons(dialog, false); });
        dialog.show();
    }
    void applyImport(JSONObject root, boolean merge) {
        try {
            JSONArray sv = root.optJSONArray("saved");
            JSONArray li = root.optJSONArray("lights");
            JSONArray rm = root.optJSONArray("rooms");
            if (!merge) { saved.clear(); lights.clear(); rooms.clear(); selectedRoomId = ""; }
            // Backup member key -> actual member key after dedupe/id fixes,
            // so imported rooms point at the right devices either way.
            Map<String, String> remap = new HashMap<>();
            java.util.Set<String> usedIds = new java.util.HashSet<>();
            for (JSONObject r : saved) usedIds.add(devKey(r));
            for (JSONObject r : lights) usedIds.add(lightKey(r));
            Map<String, JSONObject> devByDedupe = new HashMap<>();
            for (JSONObject r : saved) devByDedupe.put(BackupProtocol.dedupeKey(
                    r.optString("name"), r.optString("brand"), r.optString("type")), r);
            int addedDev = 0;
            if (sv != null) for (int i = 0; i < sv.length(); i++) {
                JSONObject r = sv.optJSONObject(i); if (r == null) continue;
                String k = BackupProtocol.dedupeKey(r.optString("name"),
                        r.optString("brand"), r.optString("type"));
                String backupKey = RoomsProtocol.memberKey("dev", r.optString("ccId"));
                if (merge && devByDedupe.containsKey(k)) {
                    remap.put(backupKey, devKey(devByDedupe.get(k)));
                    continue;
                }
                if (r.optString("ccId").isEmpty() || usedIds.contains(devKey(r)))
                    r.put("ccId", java.util.UUID.randomUUID().toString());
                usedIds.add(devKey(r));
                remap.put(backupKey, devKey(r));
                saved.add(r); devByDedupe.put(k, r); addedDev++;
            }
            Map<String, JSONObject> lightByDedupe = new HashMap<>();
            for (JSONObject r : lights) lightByDedupe.put(BackupProtocol.dedupeKey(
                    r.optString("name"), r.optString("brand"), r.optString("ip")), r);
            int addedLights = 0;
            if (li != null) for (int i = 0; i < li.length(); i++) {
                JSONObject r = li.optJSONObject(i); if (r == null) continue;
                r.remove("token"); // secrets never imported; re-pair if needed
                String k = BackupProtocol.dedupeKey(r.optString("name"),
                        r.optString("brand"), r.optString("ip"));
                String backupKey = RoomsProtocol.memberKey("light", r.optString("ccId"));
                if (merge && lightByDedupe.containsKey(k)) {
                    remap.put(backupKey, lightKey(lightByDedupe.get(k)));
                    continue;
                }
                if (r.optString("ccId").isEmpty() || usedIds.contains(lightKey(r)))
                    r.put("ccId", java.util.UUID.randomUUID().toString());
                usedIds.add(lightKey(r));
                remap.put(backupKey, lightKey(r));
                lights.add(r); lightByDedupe.put(k, r); addedLights++;
            }
            int addedRooms = 0;
            if (rm != null) for (int i = 0; i < rm.length(); i++) {
                JSONObject r = rm.optJSONObject(i); if (r == null) continue;
                String name = RoomsProtocol.cleanName(r.optString("name"));
                if (name.isEmpty()) continue;
                List<String> members = new ArrayList<>();
                JSONArray mem = r.optJSONArray("members");
                if (mem != null) for (int j = 0; j < mem.length(); j++) {
                    String mk = mem.optString(j);
                    members.add(remap.containsKey(mk) ? remap.get(mk) : mk);
                }
                members = RoomsProtocol.pruneMembers(members, existingMemberKeys());
                JSONObject target = null;
                if (merge) for (JSONObject e : rooms)
                    if (e.optString("name").equalsIgnoreCase(name)) { target = e; break; }
                if (target != null) {
                    List<String> merged = roomMembers(target);
                    for (String m : members) if (!merged.contains(m)) merged.add(m);
                    setRoomMembers(target, merged);
                } else {
                    JSONObject room = new JSONObject();
                    String id = r.optString("id");
                    if (id.isEmpty() || roomById(id) != null)
                        id = java.util.UUID.randomUUID().toString();
                    room.put("id", id);
                    room.put("name", name);
                    room.put("icon", RoomsProtocol.validIcon(r.optString("icon")));
                    setRoomMembers(room, members);
                    rooms.add(room); addedRooms++;
                }
            }
            JSONArray themes = root.optJSONArray("custom_themes");
            if (themes != null) {
                if (merge) {
                    JSONArray cur = new JSONArray(
                            prefs.getString("custom_themes", "[]"));
                    for (int i = 0; i < themes.length(); i++) cur.put(themes.opt(i));
                    prefs.edit().putString("custom_themes", cur.toString()).apply();
                } else prefs.edit().putString("custom_themes",
                        themes.toString()).apply();
            }
            JSONObject set = root.optJSONObject("settings");
            if (set != null) {
                SharedPreferences.Editor e = prefs.edit();
                if (set.has("theme")) e.putString("theme", set.optString("theme"));
                if (set.has("accent")) e.putInt("accent", set.optInt("accent"));
                if (set.has("density")) e.putString("density", set.optString("density"));
                if (set.has("haptics")) e.putBoolean("haptics", set.optBoolean("haptics"));
                if (set.has("sound")) e.putBoolean("sound", set.optBoolean("sound"));
                if (set.has("animations")) e.putBoolean("animations", set.optBoolean("animations", true));
                if (set.has("ir_output")) e.putString("ir_output",
                        DongleProtocol.normalizeIrOutput(set.optString("ir_output")));
                e.apply();
            }
            persistSaved(); persistLights(); persistRooms(); applySettings();
            toast("Imported " + addedDev + " devices, " + addedLights
                    + " lights, " + addedRooms + " rooms");
            showHome();
        } catch (Exception e) { toast("Import failed: " + e.getMessage()); }
    }
    /** Dialog builder that follows the in-app light/dark/OLED choice. */
    AlertDialog.Builder themedDialog() {
        int theme;
        if (animEnabled()) {
            // Same stock dialog look + fade/scale window animation.
            theme = getResources().getIdentifier(
                    darkMode ? "CcDialogDark" : "CcDialogLight",
                    "style", getPackageName());
            if (theme != 0) return new AlertDialog.Builder(this, theme);
        }
        if (Build.VERSION.SDK_INT >= 21)
            theme = darkMode ? android.R.style.Theme_Material_Dialog_Alert
                    : android.R.style.Theme_Material_Light_Dialog_Alert;
        else
            theme = darkMode ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                    : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
        return new AlertDialog.Builder(this, theme);
    }
    /** In OLED mode, force the dialog surface to true black with a hairline
     *  edge and white/grey text (the stock Material dark dialog is grey). */
    void styleOledDialog(AlertDialog d) {
        if (d.getWindow() != null) {
            int animStyle = animEnabled() ? getResources().getIdentifier(
                    "DialogAnim", "style", getPackageName()) : 0;
            d.getWindow().setWindowAnimations(animStyle);
        }
        if (!oledMode || d.getWindow() == null) return;
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF000000); bg.setCornerRadius(dp(24));
        bg.setStroke(Math.max(1, dpRaw(1)), 0xFF2A2A2A);
        d.getWindow().setBackgroundDrawable(bg);
        int titleId = getResources().getIdentifier("alertTitle", "id", "android");
        View title = titleId != 0 ? d.findViewById(titleId) : null;
        if (title instanceof TextView) ((TextView) title).setTextColor(INK);
        TextView msg = d.findViewById(android.R.id.message);
        if (msg != null) msg.setTextColor(SUB);
    }
    void styleDialogButtons(AlertDialog d, boolean destructivePositive) {
        Button pos = d.getButton(DialogInterface.BUTTON_POSITIVE);
        Button neg = d.getButton(DialogInterface.BUTTON_NEGATIVE);
        if (pos != null) pos.setTextColor(destructivePositive ? RED : accentInk());
        if (neg != null) neg.setTextColor(SUB);
    }
    /** Long-press / pad options for a saved device. afterChange refreshes the
     *  screen the user came from (home list or the pad header). */
    void deviceOptions(int idx, Runnable afterChange) {
        if (idx < 0 || idx >= saved.size()) return;
        JSONObject r = saved.get(idx);
        boolean irDev = !"Smart TV".equals(r.optString("type"));
        List<String> labelList = new ArrayList<>(Arrays.asList(
                "Rename", "Rooms…"));
        if (irDev) labelList.add(hasNetLink(r)
                ? "Network link: " + linkLabel(r) + "…"
                : "Link network device…");
        labelList.addAll(Arrays.asList("Move up", "Move down", "Delete"));
        String[] labels = labelList.toArray(new String[0]);
        ArrayAdapter<String> options = new ArrayAdapter<String>(this,
                android.R.layout.simple_list_item_1, labels) {
            @Override public View getView(int pos, View convert, ViewGroup parent) {
                TextView row = (TextView) super.getView(pos, convert, parent);
                row.setTextColor(pos == labels.length - 1 ? RED : INK);
                row.setTextSize(17);
                return row;
            }
        };
        AlertDialog dialog = themedDialog().setTitle(r.optString("name"))
            .setAdapter(options, (d, w) -> {
                String pick = labels[w];
                if (pick.equals("Rename")) renameDevice(idx, afterChange);
                else if (pick.equals("Rooms…"))
                    assignToRooms(devKey(r), r.optString("name"));
                else if (pick.startsWith("Link network")
                        || pick.startsWith("Network link"))
                    showLinkNetwork(idx);
                else if (pick.equals("Move up") || pick.equals("Move down")) {
                    if (!moveInView(saved, idx, pick.equals("Move up") ? -1 : 1, false))
                        toast(pick.equals("Move up") ? "Already at the top" : "Already at the bottom");
                    else { persistSaved(); toast("Moved " + r.optString("name")); }
                    if (afterChange != null) afterChange.run();
                }
                else confirmDeleteDevice(idx);
            }).create();
        dialog.setOnShowListener(d -> styleOledDialog(dialog));
        dialog.show();
    }
    void renameDevice(int idx, Runnable afterChange) {
        if (idx < 0 || idx >= saved.size()) return;
        JSONObject r = saved.get(idx);
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(14), dp(22), dp(4));
        EditText et = new EditText(this); styleInput(et);
        et.setText(r.optString("name"));
        et.setHint("Device name");
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        et.setTextSize(17);
        et.setBackground(round(CHIP, 14));
        et.setPadding(dp(16), dp(14), dp(16), dp(14));
        et.setSelectAllOnFocus(true);
        box.addView(et, new LinearLayout.LayoutParams(-1, -2));
        TextView error = text("Name can't be empty", 13, RED, false);
        error.setVisibility(View.GONE);
        box.addView(error, lp(-1, -2, 8));
        AlertDialog dialog = themedDialog().setTitle("Rename device").setView(box)
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)
            .create();
        dialog.setOnShowListener(d -> {
            styleOledDialog(dialog);
            styleDialogButtons(dialog, false);
            Button save = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
            Runnable validate = () -> {
                boolean empty = et.getText().toString().trim().isEmpty();
                save.setEnabled(!empty);
                save.setAlpha(empty ? 0.4f : 1f);
                error.setVisibility(empty ? View.VISIBLE : View.GONE);
            };
            et.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                public void onTextChanged(CharSequence s, int a, int b, int c) { validate.run(); }
                public void afterTextChanged(Editable s) {}
            });
            validate.run();
            save.setOnClickListener(v -> {
                String name = et.getText().toString().trim();
                if (name.isEmpty()) { validate.run(); return; } // keep dialog open
                try { r.put("name", name); } catch (Exception ignored) {}
                persistSaved();
                dialog.dismiss();
                toast("Renamed to " + name);
                if (afterChange != null) afterChange.run();
            });
            et.requestFocus();
            if (dialog.getWindow() != null)
                dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        });
        dialog.show();
    }
    void confirmDeleteDevice(int idx) {
        if (idx < 0 || idx >= saved.size()) return;
        JSONObject r = saved.get(idx);
        String name = r.optString("name");
        AlertDialog dialog = themedDialog().setTitle("Delete device?")
            .setMessage("Remove \"" + name + "\" from My devices? You can add it again later.")
            .setPositiveButton("Delete", (d, w) -> {
                if (idx < saved.size() && saved.get(idx) == r) {
                    saved.remove(idx); persistSaved(); pruneRoomMembers(); toast("Deleted " + name);
                }
                rebuildKeepingScroll(this::showHome);
            })
            .setNegativeButton("Cancel", null)
            .create();
        dialog.setOnShowListener(d -> { styleOledDialog(dialog); styleDialogButtons(dialog, true); });
        dialog.show();
    }
    void showHelp() {
        backAction = this::showHome;
        LinearLayout l = root(); l.addView(header("How it works", this::showHome));
        String body = "Smart TVs (no IR blaster needed): Add device → Smart TVs → pick Roku, "
            + "LG webOS, Fire TV, Android/Google TV or Samsung, find it on your Wi-Fi and pair. "
            + "You get a full network remote — D-pad, volume, channels, playback, keyboard — plus "
            + "streaming launch/search. This works on any Android, blaster or not.\n\n"
            + "IR devices: 1. Add device → pick the type (TV, soundbar, AC, fan, anything IR).\n\n"
            + "2. Search the brand. Codes come from a built-in database of " + String.format(java.util.Locale.US, "%,d", IrDb.remoteCount)
            + " remotes, plus online search for more.\n\n"
            + "3. Test wizard: point the top of your phone at the device. We send Power, "
            + "then volume/temp, mute and input from each code set and ask if it responded. "
            + "Nothing is saved until you confirm the name at the end.\n\n"
            + "Note: phones can send IR but can't receive it, so the phone can't learn by "
            + "pointing your old remote at it — that's why we search the database and test instead.\n\n"
            + "Rooms: tap Add room at the top of the home screen, name it anything "
            + "(Living Room, Kitchen, Game Room — your call), pick an icon and tick "
            + "the devices/lights in it. Tap a room chip to see only that room's "
            + "devices; tap All to see the full list. Hold a room chip "
            + "to edit, reorder or delete it, or hold a device and choose Rooms to "
            + "assign it (a device can be in more than one room). Power… in a room "
            + "turns its lights/Smart TVs on or off and toggles its IR devices — "
            + "nothing sends until you confirm.\n\n"
            + "Reordering: press and hold a device or light on the home screen until "
            + "it lifts, then drag it up or down and let go — the new order saves "
            + "itself. Hold and release without dragging for rename/delete options "
            + "(or tap the pencil next to a name inside its remote).\n\n"
            + "Smart lights: Add device → Smart light connects Govee lights over your "
            + "Wi-Fi (enable LAN Control for each light in the Govee Home app first), or "
            + "via your Govee developer API key for cloud control. They live on the home "
            + "screen next to your IR remotes.\n\n"
            + "No built-in blaster (Samsung/Pixel)? Plug in a supported USB-C IR dongle "
            + "(Tiqiaa/ZaZaRemote 10C4:8468 or ElkSmart/Ocrustar) — Settings → IR output.\n\n"
            + "Streaming: Smart TV pads (and IR TV pads via Link smart TV) launch Netflix, Disney+, "
            + "Hulu and more, or search a show/movie and play it on that TV.\n\n"
            + "Smart TV power-on uses Wake-on-LAN where the TV supports it (enable Wake on LAN / "
            + "network standby in TV settings; wired Ethernet wakes most reliably).\n\n"
            + "Widgets: Settings \u2192 Home screen widgets adds a device, room or "
            + "favorites widget straight from the app (or long-press your home screen "
            + "\u2192 Widgets \u2192 Couch Commander). Pick the device/room and quick buttons; "
            + "long-press a placed widget to change it. Widgets never poll — zero "
            + "background battery use.\n\n"
            + "Air conditioners send long state codes (temp + mode + fan in one blast), so AC "
            + "buttons work best with the exact model match.";
        TextView t = text(body, 16, INK, false); t.setLineSpacing(dp(4), 1f);
        l.addView(t, lp(-1, -2, 18));
        setContentView(scroll(l));
    }

    // ---------- Add: device types ----------
    void showTypes() {
        backAction = this::showHome;
        LinearLayout l = root(); l.addView(header("Add device", this::showHome));
        l.addView(text("What are you controlling?", 15, SUB, false), lp(-1, -2, 4));
        // v7.44: 52 categories -- filter tiles live by name.
        EditText typeSearch = new EditText(this); styleInput(typeSearch);
        typeSearch.setHint("Search categories, e.g. vacuum"); typeSearch.setTextSize(16);
        typeSearch.setBackground(round(CARD, 99));
        typeSearch.setPadding(dp(20), dp(12), dp(20), dp(12));
        l.addView(typeSearch, lp(-1, -2, 12));
        LinearLayout typeGrid = new LinearLayout(this);
        typeGrid.setOrientation(LinearLayout.VERTICAL);
        l.addView(typeGrid);
        // Fit all types on one screen: tile height adapts to display height
        // and row count, capped so tiles stay compact on tall phones.
        float hDp = getResources().getDisplayMetrics().heightPixels
                / getResources().getDisplayMetrics().density;
        int rows = (TYPES.length + 2) / 3;
        int reserve = (int) (150 * densityScale); // header + subtitle + root padding + gaps
        int cellH = Math.max(78, Math.min(112, (int) ((hDp - reserve) / rows)));
        int iconSize = Math.max(34, Math.min(44, (int) (cellH * 0.40f)));
        Runnable renderTypes = () -> {
        typeGrid.removeAllViews();
        String tq = typeSearch.getText().toString().trim().toLowerCase(Locale.US);
        List<String> shownTypes = new ArrayList<>();
        for (String t : TYPES) if (tq.isEmpty() || t.toLowerCase(Locale.US).contains(tq)
                || (t.equals("AC") && "air conditioner".contains(tq))) shownTypes.add(t);
        if (shownTypes.isEmpty())
            typeGrid.addView(text("No category matches \u201c" + tq + "\u201d -- try Other, every code set is in there.", 14, SUB, false), lp(-1, -2, 14));
        LinearLayout grid = null;
        for (int i = 0; i < shownTypes.size(); i++) {
            if (i % 3 == 0) {
                grid = row();
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, dpRaw(cellH));
                rp.topMargin = dpRaw(i == 0 ? 10 : 4);
                typeGrid.addView(grid, rp);
            }
            final String type = shownTypes.get(i);
            String label = type.equals("AC") ? "Air conditioner"
                    : type.equals("Smart TV") ? "Smart TVs\nno blaster needed" : type;
            // No card background: icon + label sit directly on the page,
            // separated by spacing, with only a ripple while pressed.
            LinearLayout cell = new LinearLayout(this); cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER); cell.setBackground(pressRipple());
            cell.setPadding(dpRaw(4), dpRaw(6), dpRaw(4), dpRaw(6));
            cell.setClickable(true); cell.setFocusable(true);
            cell.setContentDescription(label);
            IconView icon = new IconView(this, typeKind(type), accentInk(), Color.TRANSPARENT, 0, null);
            icon.setClickable(false); icon.setFocusable(false); // whole tile takes the tap
            icon.setLayoutParams(new LinearLayout.LayoutParams(dpRaw(iconSize), dpRaw(iconSize)));
            cell.addView(icon);
            TextView name = text(label, 14, INK, false);
            name.setTextSize(14); // fixed size so the grid always fits one screen
            name.setGravity(Gravity.CENTER);
            name.setMaxLines(2); name.setIncludeFontPadding(false);
            name.setLineSpacing(0, 1.05f);
            // Fixed two-line label area keeps icons aligned across every row.
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-1, dpRaw(34));
            np.topMargin = dpRaw(6);
            cell.addView(name, np);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
            if (i % 3 > 0) p.leftMargin = dpRaw(8);
            cell.setLayoutParams(p);
            cell.setOnClickListener(v -> {
                if (type.equals("Smart TV")) showSmartTvSetup();
                else if (type.equals("Smart light")) showSmartBrandPicker();
                else showBrandSearch(type);
            });
            grid.addView(cell);
            // Pad the final row with an invisible spacer so Speaker/Other stay
            // exactly the same size as every other tile instead of stretching.
            if (i == shownTypes.size() - 1 && shownTypes.size() % 3 != 0) {
                for (int s = shownTypes.size() % 3; s < 3; s++) {
                    View spacer = new View(this);
                    LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, -1, 1);
                    sp.leftMargin = dpRaw(8);
                    spacer.setLayoutParams(sp);
                    grid.addView(spacer);
                }
            }
        }
        };
        typeSearch.addTextChangedListener(new TextWatcher() {
            public void afterTextChanged(Editable e) { scheduleSearch(renderTypes); }
            public void beforeTextChanged(CharSequence s2, int a, int b, int c) {}
            public void onTextChanged(CharSequence s2, int a, int b, int c) {}
        });
        renderTypes.run();
        setContentView(scroll(l));
    }

    // ---------- Add: brand search ----------
    void showBrandSearch(String type) {
        backAction = this::showTypes;
        LinearLayout l = root(); l.addView(header(type.equals("AC") ? "Air conditioner" : type, this::showTypes));
        EditText search = new EditText(this); styleInput(search);
        search.setHint("Search brand, e.g. Hisense"); search.setTextSize(17);
        search.setBackground(round(CARD, 99)); search.setPadding(dp(20), dp(14), dp(20), dp(14));
        l.addView(search, lp(-1, -2, 16));
        LinearLayout results = new LinearLayout(this); results.setOrientation(LinearLayout.VERTICAL);
        l.addView(results);
        Runnable refresh = () -> {
            results.removeAllViews();
            String q = search.getText().toString().trim().toLowerCase(Locale.US);
            // v7.48: search the lightweight index, never the full
            // database. Full remotes materialize only for the wizard.
            List<IrDb.Entry> index = IrDb.indexOrNull();
            if (index == null) {
                results.addView(text(IrDb.loadError() == null
                        ? "Loading code database\u2026"
                        : "Code database failed to load (" + IrDb.loadError() + ")",
                        14, SUB, false), lp(-1, -2, 14));
                return;
            }
            List<IrDb.Entry> matches = new ArrayList<>();
            for (IrDb.Entry r : index) {
                if (!type.equals("Other") && !r.type.equals(type)) continue;
                if (q.isEmpty() || r.brand.toLowerCase(Locale.US).contains(q)
                        || r.model.toLowerCase(Locale.US).contains(q)) matches.add(r);
            }
            Collections.sort(matches, (a, b) -> a.brand.toLowerCase(Locale.US)
                .compareTo(b.brand.toLowerCase(Locale.US)));
            results.addView(text(matches.size() + " code sets" + (q.isEmpty() ? "" : " for \u201c" + q + "\u201d"), 14, SUB, false), lp(-1, -2, 14));
            // Group hint: test all sets for a brand in wizard
            if (!q.isEmpty() && !matches.isEmpty()) {
                Button testAll = btn("Test all " + matches.size() + " matching code sets", BLUE, onAccent(), 99);
                testAll.setOnClickListener(v -> startWizardFromEntries(type, matches));
                results.addView(testAll, lp(-1, dp(54), 10));
            }
            int shown = 0;
            for (IrDb.Entry r : matches) {
                if (++shown > 60) { results.addView(text("\u2026keep typing to narrow down", 14, SUB, false), lp(-1, -2, 10)); break; }
                LinearLayout card = row(); card.setGravity(Gravity.CENTER_VERTICAL);
                card.setBackground(round(CARD, 20)); card.setPadding(dp(18), dp(14), dp(14), dp(14));
                LinearLayout mid = new LinearLayout(this); mid.setOrientation(LinearLayout.VERTICAL);
                mid.addView(text(r.brand, 17, INK, true));
                mid.addView(text(r.model + "  \u2022  " + r.buttons + " buttons", 13, SUB, false));
                mid.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
                card.addView(mid);
                Button test = btn("Test", BLUE, onAccent(), 99);
                List<IrDb.Entry> single = new ArrayList<>(Collections.singletonList(r));
                // wizard can continue into other sets of same brand if this fails
                for (IrDb.Entry o : matches) if (o != r && o.brand.equalsIgnoreCase(r.brand)) single.add(o);
                test.setOnClickListener(v -> startWizardFromEntries(type, single));
                card.addView(test);
                results.addView(card, lp(-1, -2, 10));
            }
            if (!q.isEmpty()) {
                Button harmony = btn("Harmony archive: search \u201c" + q + "\u201d models (278k devices)", BLUE, onAccent(), 99);
                harmony.setOnClickListener(v -> onlineHarmony(type, q, results));
                results.addView(harmony, lp(-1, dp(56), 10));
                Button online = btn("Search online database for \u201c" + q + "\u201d", CHIP, accentInk(), 99);
                online.setOnClickListener(v -> onlineSearch(type, q, results));
                results.addView(online, lp(-1, dp(52), 16));
            }
        };
        search.addTextChangedListener(new TextWatcher() {
            public void afterTextChanged(Editable e) { scheduleSearch(refresh); }
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
        });
        refresh.run();
        setContentView(scroll(l));
        ensureDbIndex(refresh);
    }

    // Online: Flipper-IRDB on GitHub (contents API + raw .ir files)
    void onlineSearch(String type, String brandQuery, LinearLayout results) {
        toast("Searching online…");
        new Thread(() -> {
            List<JSONObject> found = new ArrayList<>();
            String cat = Compat.getOrDefault(ONLINE_CAT, type, "TVs");
            try {
                String brand = Character.toUpperCase(brandQuery.charAt(0)) + brandQuery.substring(1);
                String api = "https://api.github.com/repos/Lucaslhm/Flipper-IRDB/contents/"
                        + URLEncoder.encode(cat, "UTF-8") + "/" + URLEncoder.encode(brand, "UTF-8");
                JSONArray listing = new JSONArray(httpGet(api));
                for (int i = 0; i < listing.length() && found.size() < 25; i++) {
                    JSONObject f = listing.getJSONObject(i);
                    if (!f.optString("name").endsWith(".ir")) continue;
                    String raw = httpGet(f.optString("download_url"));
                    JSONObject remote = parseIrFile(raw, brand, f.optString("name").replace(".ir", "").replace("_", " "), type);
                    if (remote != null) found.add(remote);
                }
            } catch (Exception ignored) {}
            runOnUiThread(() -> {
                if (found.isEmpty()) { toast("No online results — check spelling or connection"); return; }
                results.addView(text("Online: " + found.size() + " code sets", 15, INK, true), lp(-1, -2, 18));
                Button testAll = btn("Test online code sets", BLUE, onAccent(), 99);
                testAll.setOnClickListener(v -> startWizard(type, found, 0));
                results.addView(testAll, lp(-1, dp(54), 10));
                for (JSONObject r : found)
                    results.addView(text("• " + r.optString("model"), 15, INK, false), lp(-1, -2, 8));
            });
        }).start();
    }
    // Online: Logitech Harmony IR archive (CC0, ~278k devices / 7,908 manufacturers)
    // github.com/pickysysadmin/logitech-harmony-ir-archive via jsDelivr CDN
    static final String HARMONY = "https://cdn.jsdelivr.net/gh/pickysysadmin/logitech-harmony-ir-archive@main/";
    JSONArray harmonyIndex = null;
    void onlineHarmony(String type, String brandQuery, LinearLayout results) {
        toast("Searching Harmony archive…");
        new Thread(() -> {
            try {
                if (harmonyIndex == null) harmonyIndex = new JSONArray(httpGet(HARMONY + "index.json"));
                String q = brandQuery.trim().toLowerCase(Locale.US);
                JSONObject best = null; int bestScore = -1;
                for (int i = 0; i < harmonyIndex.length(); i++) {
                    JSONObject m = harmonyIndex.getJSONObject(i);
                    String n = m.optString("n").toLowerCase(Locale.US);
                    int score = n.equals(q) ? 1000000 + m.optInt("c")
                            : n.startsWith(q) ? 500000 + m.optInt("c")
                            : n.contains(q) ? m.optInt("c") : -1;
                    if (score > bestScore) { bestScore = score; best = m; }
                }
                if (best == null || bestScore < 0) {
                    runOnUiThread(() -> toast("Brand not in Harmony archive"));
                    return;
                }
                final String brand = best.optString("n"), slug = best.optString("s");
                JSONArray models = new JSONArray(httpGet(HARMONY + "devices/"
                        + URLEncoder.encode(slug, "UTF-8").replace("+", "%20") + "/index.json"));
                runOnUiThread(() -> showHarmonyModels(type, brand, slug, models, results));
            } catch (Exception e) {
                runOnUiThread(() -> toast("Harmony search failed — check connection"));
            }
        }).start();
    }
    void showHarmonyModels(String type, String brand, String slug, JSONArray models, LinearLayout results) {
        results.addView(text("Harmony archive: " + brand + " — " + models.length()
                + " models. Type your model, tap it to test its exact codes.", 15, INK, true), lp(-1, -2, 18));
        EditText filter = new EditText(this); styleInput(filter);
        filter.setHint("Filter model, e.g. UN55"); filter.setTextSize(16);
        filter.setBackground(round(CARD, 99)); filter.setPadding(dp(20), dp(12), dp(20), dp(12));
        results.addView(filter, lp(-1, -2, 12));
        LinearLayout list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL);
        results.addView(list);
        Runnable refresh = () -> {
            list.removeAllViews();
            String q = filter.getText().toString().trim().toLowerCase(Locale.US);
            int shown = 0;
            for (int i = 0; i < models.length() && shown < 60; i++) {
                JSONObject m = models.optJSONObject(i); if (m == null) continue;
                String model = m.optString("m").trim();
                if (!q.isEmpty() && !model.toLowerCase(Locale.US).contains(q)) continue;
                shown++;
                Button b = btn(brand + " " + model, CARD, INK, 20);
                b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                b.setPadding(dp(18), dp(12), dp(18), dp(12));
                String file = m.optString("f");
                b.setOnClickListener(v -> loadHarmonyDevice(type, brand, slug, model, file));
                list.addView(b, lp(-1, -2, 8));
            }
            if (shown == 0) list.addView(text("No models match — clear the filter", 14, SUB, false), lp(-1, -2, 10));
            else if (models.length() > shown && q.isEmpty())
                list.addView(text("Showing first " + shown + " — filter by model to narrow down", 14, SUB, false), lp(-1, -2, 10));
        };
        filter.addTextChangedListener(new TextWatcher() {
            public void afterTextChanged(Editable e) { scheduleSearch(refresh); }
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
        });
        refresh.run();
    }
    void loadHarmonyDevice(String type, String brand, String slug, String model, String file) {
        toast("Loading " + brand + " " + model + " codes…");
        new Thread(() -> {
            try {
                JSONObject dev = new JSONObject(httpGet(HARMONY + "devices/"
                        + URLEncoder.encode(slug, "UTF-8").replace("+", "%20") + "/"
                        + URLEncoder.encode(file, "UTF-8").replace("+", "%20")));
                String codeset = dev.optString("codeset");
                if (codeset.isEmpty()) { runOnUiThread(() -> toast("No IR codes for that model")); return; }
                JSONObject cs = new JSONObject(httpGet(HARMONY + codeset));
                JSONArray cmds = cs.optJSONArray("commands");
                JSONObject buttons = new JSONObject();
                if (cmds != null) for (int i = 0; i < cmds.length(); i++) {
                    JSONObject c = cmds.getJSONObject(i);
                    String name = c.optString("name"), pronto = c.optString("pronto");
                    if (name.isEmpty() || pronto.isEmpty() || buttons.has(name)) continue;
                    JSONArray raw = prontoToRaw(pronto);
                    if (raw != null) buttons.put(name, raw);
                }
                if (buttons.length() < 2) { runOnUiThread(() -> toast("No usable IR codes for that model")); return; }
                JSONObject remote = new JSONObject();
                remote.put("brand", brand); remote.put("model", model);
                remote.put("type", type); remote.put("buttons", buttons);
                runOnUiThread(() -> startWizard(type, new ArrayList<>(Collections.singletonList(remote)), 0));
            } catch (Exception e) {
                runOnUiThread(() -> toast("Could not load that model — check connection"));
            }
        }).start();
    }
    /** Pronto Hex (0000 format) -> ["RAW", carrierHz, [mark,space,...] microseconds]. */
    JSONArray prontoToRaw(String pronto) {
        try {
            String[] parts = pronto.trim().split("\\s+");
            int[] w = new int[parts.length];
            for (int i = 0; i < parts.length; i++) w[i] = Integer.parseInt(parts[i], 16);
            if (w.length < 4 || w[0] != 0 || w[1] == 0) return null;
            double unitUs = w[1] * 0.241246;
            int carrier = (int) Math.round(4145146.0 / w[1]);
            int introPairs = w[2], repeatPairs = w[3];
            int totalPairs = Math.min(introPairs + repeatPairs, (w.length - 4) / 2);
            if (totalPairs <= 0) return null;
            JSONArray data = new JSONArray();
            long sum = 0;
            for (int i = 0; i < totalPairs * 2; i++) {
                int us = Math.max(1, (int) Math.round(w[4 + i] * unitUs));
                data.put(us); sum += us;
            }
            if (sum > 1900000) return null;
            JSONArray out = new JSONArray();
            out.put("RAW"); out.put(carrier); out.put(data);
            return out;
        } catch (Exception e) { return null; }
    }
    String httpGet(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        Compat.enableTls12(c);
        c.setConnectTimeout(10000); c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "CouchCommanderIRRemote");
        BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder(); String line;
        while ((line = br.readLine()) != null) sb.append(line).append("\n");
        return sb.toString();
    }
    JSONObject parseIrFile(String content, String brand, String model, String type) {
        try {
            JSONObject buttons = new JSONObject(); Map<String, String> cur = new LinkedHashMap<>();
            List<Map<String, String>> entries = new ArrayList<>();
            for (String line : content.split("\n")) {
                line = line.trim();
                if (line.equals("#")) { if (!cur.isEmpty()) entries.add(cur); cur = new LinkedHashMap<>(); }
                else if (line.contains(": ")) { int i = line.indexOf(": "); cur.put(line.substring(0, i).trim(), line.substring(i + 2).trim()); }
            }
            if (!cur.isEmpty()) entries.add(cur);
            for (Map<String, String> e : entries) {
                String name = e.get("name"); if (name == null) continue;
                if ("parsed".equals(e.get("type"))) {
                    long addr = 0, cmd = 0; String[] ap = Compat.getOrDefault(e, "address", "0").split(" ");
                    String[] cp = Compat.getOrDefault(e, "command", "0").split(" ");
                    for (int i = 0; i < ap.length; i++) addr |= (long) Integer.parseInt(ap[i], 16) << (8 * i);
                    for (int i = 0; i < cp.length; i++) cmd |= (long) Integer.parseInt(cp[i], 16) << (8 * i);
                    buttons.put(name, new JSONArray(Arrays.asList(e.get("protocol"), addr, cmd)));
                } else if ("raw".equals(e.get("type")) && e.containsKey("data")) {
                    JSONArray data = new JSONArray();
                    for (String d : e.get("data").split(" ")) data.put(Integer.parseInt(d));
                    buttons.put(name, new JSONArray(Arrays.asList("RAW",
                            Integer.parseInt(Compat.getOrDefault(e, "frequency", "38000")), data)));
                }
            }
            if (buttons.length() < 3) return null;
            JSONObject r = new JSONObject();
            r.put("brand", brand); r.put("model", model); r.put("type", type); r.put("buttons", buttons);
            return r;
        } catch (Exception e) { return null; }
    }

    // ---------- Test wizard ----------
    String[] wizardSteps(String type) {
        if (type.equals("AC")) return new String[]{"Power", "Temp+", "Temp-", "Mode", "Fan Speed"};
        if (type.equals("Fan")) return new String[]{"Power", "Speed", "Oscillate", "Timer"};
        if (type.equals("CD Player") || type.equals("VCR") || type.equals("Cassette")
                || type.equals("Turntable") || type.equals("Game Console"))
            return new String[]{"Power", "Play", "Stop", "Vol+"};
        if (type.equals("Camera")) return new String[]{"Power", "Zoom+", "Zoom-", "Menu"};
        if (isApplianceType(type)) return new String[]{"Power", "Speed", "Auto", "Timer"};
        if (type.equals("Light")) return new String[]{"Power", "Vol+", "Vol-"};
        return new String[]{"Power", "Vol+", "Vol-", "Mute", "Input"}; // v7.24: Power first, then Vol+/Vol- (Justin/tester order)
    }
    void startWizard(String type, List<JSONObject> candidates, int index) {
        List<JSONObject> testable = new ArrayList<>();
        for (JSONObject r : candidates) if (hasFunction(r, "Power")) testable.add(r);
        if (testable.isEmpty()) testable = candidates;
        if (testable.isEmpty()) { toast("No code sets to test"); return; }
        String[] steps = wizardSteps(type);
        boolean[][] hasFn = new boolean[testable.size()][steps.length];
        for (int i = 0; i < testable.size(); i++)
            for (int j = 0; j < steps.length; j++) hasFn[i][j] = hasFunction(testable.get(i), steps[j]);
        WizardLogic logic = new WizardLogic(hasFn);
        wizardHistory.clear();
        showWizardStep(type, testable, logic, logic.start(Math.min(index, testable.size() - 1)), false);
    }
    final java.util.Deque<WizardLogic.State> wizardHistory = new java.util.ArrayDeque<>();
    void showWizardStep(String type, List<JSONObject> cands, WizardLogic logic, WizardLogic.State st) {
        showWizardStep(type, cands, logic, st, true);
    }
    void showWizardStep(String type, List<JSONObject> cands, WizardLogic logic, WizardLogic.State st, boolean record) {
        backAction = () -> {
            if (!wizardHistory.isEmpty()) showWizardStep(type, cands, logic, wizardHistory.pop(), false);
            else showBrandSearch(type);
        };
        if (st.action == WizardLogic.Action.CONFIRM_SAVE) { confirmSave(type, cands.get(st.candidate)); return; }
        if (st.action == WizardLogic.Action.END_NO_MORE) { showWizardEnd(type, cands, logic, st); return; }
        JSONObject remote = cands.get(st.candidate);
        String[] steps = wizardSteps(type);
        String fn = steps[st.step];
        LinearLayout l = root();
        l.addView(header("Test remote", () -> showBrandSearch(type)));
        l.addView(text(remote.optString("brand") + "  •  " + remote.optString("model"), 15, SUB, false), lp(-1, -2, 6));
        l.addView(text("Code set " + (st.candidate + 1) + " of " + cands.size(), 14, accentInk(), true), lp(-1, -2, 4));
        // v7.28 diagnostics-first: always show the effective output so
        // "sent but TV ignored it" can be split from "never transmitted".
        boolean noOut = !hasIr() && findDongle() == null;
        l.addView(text(irOutputDiagLine(), 13, noOut ? RED : SUB, noOut),
                lp(-1, -2, 4));
        if (!lastIrDiag.isEmpty())
            l.addView(text("Last send: " + lastIrDiag, 12, SUB, false),
                    lp(-1, -2, 8));
        if (noOut)
            l.addView(text("No IR blaster detected on this phone -- sends will fail. Plug in a USB-C IR dongle or check Settings > IR output.", 14, RED, true), lp(-1, -2, 8));
        LinearLayout chips = row();
        for (int i = 0; i < steps.length; i++) {
            TextView c = text(steps[i], 13, i == st.step ? onAccent() : (i < st.step ? GREEN : SUB), i == st.step);
            c.setGravity(Gravity.CENTER);
            c.setBackground(round(i == st.step ? BLUE : CHIP, 99));
            c.setPadding(dp(10), dp(7), dp(10), dp(7));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.rightMargin = dp(8); c.setLayoutParams(p); chips.addView(c);
        }
        l.addView(chips, lp(-1, -2, 18));
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER); card.setBackground(round(CARD, 28));
        card.setPadding(dp(24), dp(34), dp(24), dp(34));
        IconView big = new IconView(this, fn.equals("Power") ? "power" : fn.equals("Mute") ? "mute"
                : fn.endsWith("+") ? "up" : fn.endsWith("-") ? "down" : "dot",
                fn.equals("Power") ? RED : accentInk(), Color.TRANSPARENT, 0, null);
        big.setLayoutParams(new LinearLayout.LayoutParams(dp(84), dp(84)));
        card.addView(big);
        TextView sending = text(st.sent ? "Sent " + fn : "Ready to send " + fn, 24, INK, true);
        sending.setGravity(Gravity.CENTER);
        card.addView(sending, lp(-1, -2, 12));
        TextView hint = text(st.sent
                ? "Did the " + type.toLowerCase(Locale.US) + " respond?"
                : "Point the top of your phone at the " + type.toLowerCase(Locale.US)
                        + ", then press Send " + fn + ".", 16, SUB, false);
        hint.setGravity(Gravity.CENTER); card.addView(hint, lp(-1, -2, 8));
        l.addView(card, lp(-1, -2, 20));
        if (!st.sent) {
            Button send = btn("Send " + fn, BLUE, onAccent(), 99); send.setTextSize(20);
            send.setOnClickListener(v -> { if (!send(remote, fn)) { toast("IR send failed -- check blaster / Settings > IR output"); return; } wizardHistory.push(st); showWizardStep(type, cands, logic, logic.onSend(st)); });
            l.addView(send, lp(-1, dp(64), 14));
        } else {
            LinearLayout yn = row();
            Button yes = btn("YES", GREEN, Color.WHITE, 99); yes.setTextSize(20);
            yes.setLayoutParams(new LinearLayout.LayoutParams(0, dp(64), 1));
            yes.setOnClickListener(v -> { wizardHistory.push(st); showWizardStep(type, cands, logic, logic.onYes(st)); });
            Button no = btn("NO", CARD, RED, 99); no.setTextSize(20);
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, dp(64), 1); np.leftMargin = dp(14);
            no.setLayoutParams(np);
            no.setOnClickListener(v -> { wizardHistory.push(st); showWizardStep(type, cands, logic, logic.onNo(st)); });
            yn.addView(yes); yn.addView(no);
            l.addView(yn, lp(-1, -2, 22));
            Button again = btn("Send again", CHIP, INK, 99);
            again.setOnClickListener(v -> { if (!send(remote, fn)) toast("IR send failed -- check blaster / Settings > IR output"); });
            l.addView(again, lp(-1, dp(54), 14));
        }
        if (st.candidate + 1 < cands.size()) {
            Button next = btn("Next code set", Color.TRANSPARENT, accentInk(), 99);
            next.setOnClickListener(v -> { wizardHistory.push(st); showWizardStep(type, cands, logic, logic.onNextCandidate(st)); });
            l.addView(next, lp(-1, dp(50), 6));
        }
        // v7.28: known-good Samsung Power proves the blaster path.
        Button selfTest = btn("Blaster self-test (Samsung Power)", CHIP, INK, 99);
        selfTest.setOnClickListener(v -> {
            blasterSelfTest();
            showWizardStep(type, cands, logic, st, false);
        });
        l.addView(selfTest, lp(-1, dp(50), 6));
        l.addView(text("Self-test sends a known-good Samsung TV Power code. "
                + "Point at any Samsung TV (it should toggle) or watch the "
                + "top of the phone through another phone's camera (LED "
                + "flash = blaster works, so keep walking code sets).",
                12, SUB, false), lp(-1, -2, 6));
        setContentView(scroll(l));
        // Deliberately no auto-send here: transmit only on Send press.
    }
    void showWizardEnd(String type, List<JSONObject> cands, WizardLogic logic, WizardLogic.State st) {
        backAction = () -> showBrandSearch(type);
        String[] steps = wizardSteps(type);
        String fn = st.step < steps.length ? steps[st.step] : "that function";
        LinearLayout l = root();
        l.addView(header("Test remote", () -> showBrandSearch(type)));
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER); card.setBackground(round(CARD, 28));
        card.setPadding(dp(24), dp(34), dp(24), dp(34));
        IconView big = new IconView(this, "cross", RED, Color.TRANSPARENT, 0, null);
        big.setLayoutParams(new LinearLayout.LayoutParams(dp(72), dp(72))); card.addView(big);
        TextView t = text("No more code sets", 24, INK, true); t.setGravity(Gravity.CENTER);
        card.addView(t, lp(-1, -2, 12));
        TextView hint = text("None of the " + cands.size() + " code sets tested responded to " + fn
                + ". Try the online database, a different brand spelling, or start over.", 16, SUB, false);
        hint.setGravity(Gravity.CENTER); card.addView(hint, lp(-1, -2, 8));
        l.addView(card, lp(-1, -2, 20));
        l.addView(text(irOutputDiagLine(), 13, SUB, false), lp(-1, -2, 4));
        if (!lastIrDiag.isEmpty())
            l.addView(text("Last send: " + lastIrDiag, 12, SUB, false),
                    lp(-1, -2, 12));
        Button selfTest = btn("Blaster self-test (Samsung Power)", CHIP, INK, 99);
        selfTest.setOnClickListener(v -> blasterSelfTest());
        l.addView(selfTest, lp(-1, dp(54), 12));
        Button network = btn("Try network control (Android TV code pairing)", BLUE, onAccent(), 99);
        network.setTextSize(16);
        network.setOnClickListener(v -> showSmartTvSetup());
        l.addView(network, lp(-1, dp(58), 12));
        final String wizCtx = "Wizard: " + type + ", " + cands.size()
                + " code sets tested, brand="
                + (cands.isEmpty() ? "?" : cands.get(0).optString("brand"))
                + ", none responded to " + fn;
        Button reportWiz = btn("Report this on GitHub", BLUE, onAccent(), 99);
        reportWiz.setOnClickListener(v -> reportIssue(wizCtx));
        l.addView(reportWiz, lp(-1, dp(54), 12));
        Button share = btn("Share diagnostics", CHIP, INK, 99);
        share.setOnClickListener(v -> shareDiagnostics(wizCtx));
        l.addView(share, lp(-1, dp(54), 12));
        Button online = btn("Search online database", CHIP, INK, 99); online.setTextSize(17);
        online.setOnClickListener(v -> showBrandSearch(type));
        l.addView(online, lp(-1, dp(58), 12));
        Button over = btn("Start over", CHIP, INK, 99);
        over.setOnClickListener(v -> { wizardHistory.clear(); showWizardStep(type, cands, logic, logic.start(0), false); });
        l.addView(over, lp(-1, dp(54), 12));
        if (st.step > 0) {
            Button keep = btn("Save last code set anyway", Color.TRANSPARENT, accentInk(), 99);
            keep.setOnClickListener(v -> confirmSave(type, cands.get(st.candidate)));
            l.addView(keep, lp(-1, dp(50), 6));
        }
        setContentView(scroll(l));
    }
    void confirmSave(String type, JSONObject remote) {
        backAction = this::showHome;
        LinearLayout l = root(); l.addView(header("It works!", this::showHome));
        l.addView(text("This code set responded. Name your device:", 16, SUB, false), lp(-1, -2, 10));
        EditText name = new EditText(this); styleInput(name);
        name.setText(remote.optString("brand") + " " + (type.equals("AC") ? "Air conditioner" : type));
        name.setTextSize(18); name.setBackground(round(CARD, 20));
        name.setPadding(dp(18), dp(16), dp(18), dp(16));
        l.addView(name, lp(-1, -2, 16));
        Button save = btn("Save device", BLUE, onAccent(), 99); save.setTextSize(18);
        save.setOnClickListener(v -> {
            try {
                JSONObject r = new JSONObject(remote.toString());
                r.put("name", name.getText().toString().trim().isEmpty()
                        ? remote.optString("brand") + " " + type : name.getText().toString().trim());
                r.put("type", type);
                saved.add(r); persistSaved();
                toast("Saved " + r.optString("name"));
                showPad(saved.size() - 1);
            } catch (Exception e) { toast("Save failed"); }
        });
        l.addView(save, lp(-1, dp(58), 22));
        setContentView(scroll(l));
    }

    // ---------- Remote pad ----------
    Button padBtn(JSONObject r, String fn, String label, int bg, int fg) {
        Button b = btn(label, bg, fg, 99); b.setTextSize(16);
        b.setOnClickListener(v -> send(r, fn));
        return b;
    }
    LinearLayout rocker(JSONObject r, String upFn, String downFn, String label) {
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER); col.setBackground(round(CARD, 99));
        col.setPadding(dp(6), dp(8), dp(6), dp(8));
        IconView up = new IconView(this, "up", INK, Color.TRANSPARENT, 99, null);
        up.iconScale = 0.20f;
        up.setOnClickListener(v -> send(r, upFn));
        TextView lab = text(label, 13, SUB, true); lab.setGravity(Gravity.CENTER);
        IconView down = new IconView(this, "down", INK, Color.TRANSPARENT, 99, null);
        down.iconScale = 0.20f;
        down.setOnClickListener(v -> send(r, downFn));
        col.addView(up, new LinearLayout.LayoutParams(dp(104), dp(42)));
        col.addView(lab);
        col.addView(down, new LinearLayout.LayoutParams(dp(104), dp(42)));
        return col;
    }
    void showPad(int idx) {
        JSONObject r0 = saved.get(idx);
        if ("Smart TV".equals(r0.optString("type"))) { showSmartTvPad(idx); return; }
        backAction = this::showHome;
        JSONObject r = saved.get(idx);
        String type = r.optString("type");
        LinearLayout l = root();
        LinearLayout padHead = row(); padHead.setGravity(Gravity.CENTER_VERTICAL);
        IconView padBack = new IconView(this, "back", INK, Color.TRANSPARENT, 99, null);
        padBack.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        padBack.setContentDescription("Back");
        padBack.setOnClickListener(v -> { pendingNavDir = AnimProtocol.DIR_BACK; showHome(); });
        padHead.addView(padBack);
        TextView padTitle = fitTitle(r.optString("name"), 26, INK);
        padTitle.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        padTitle.setContentDescription("Rename " + r.optString("name"));
        padTitle.setOnClickListener(v -> renameDevice(idx, keepingScroll(() -> showPad(idx))));
        padHead.addView(padTitle);
        IconView pencil = new IconView(this, "pencil", accentInk(), Color.TRANSPARENT, 99, null);
        pencil.iconScale = 0.27f;
        pencil.setLayoutParams(new LinearLayout.LayoutParams(dp(52), dp(52)));
        pencil.setContentDescription("Rename device");
        pencil.setOnClickListener(v -> renameDevice(idx, keepingScroll(() -> showPad(idx))));
        padHead.addView(pencil);
        l.addView(padHead);
        String _b = r.optString("brand").trim();
        String _m = r.optString("model").trim();
        String _bm = _b.isEmpty() ? _m
                : (_m.toLowerCase(java.util.Locale.US).startsWith(_b.toLowerCase(java.util.Locale.US))
                        ? _m : (_m.isEmpty() ? _b : _b + " " + _m));
        l.addView(text(type + "  •  " + _bm, 14, SUB, false), lp(-1, -2, 4));
        addLinkBanner(l, idx, r);
        // top row power / input / mute
        LinearLayout top = row();
        IconView power = iconPadBtn(r, "Power", "power", "Power", RED, Color.WHITE);
        power.setLayoutParams(new LinearLayout.LayoutParams(0, dp(48), 1)); top.addView(power);
        if (hasFunction(r, "Input")) {
            Button input = padBtn(r, "Input", "Input", CARD, INK);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(56), 1); p.leftMargin = dp(12);
            input.setLayoutParams(p); top.addView(input);
        }
        if (hasFunction(r, "Mute")) {
            IconView mute = iconPadBtn(r, "Mute", "mute", "Mute", CARD, INK);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(56), 1); p.leftMargin = dp(12);
            mute.setLayoutParams(p); top.addView(mute);
        }
        l.addView(top, lp(-1, -2, 20));

        if (type.equals("AC")) {
            LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER); card.setBackground(round(CARD, 28));
            card.setPadding(dp(20), dp(24), dp(20), dp(24));
            final TextView temp = text(acTempF + "°F", 56, INK, true); temp.setGravity(Gravity.CENTER);
            card.addView(temp);
            LinearLayout tr = row(); tr.setGravity(Gravity.CENTER);
            Button minus = btn("-", CHIP, INK, 99); minus.setTextSize(26);
            minus.setLayoutParams(new LinearLayout.LayoutParams(dp(72), dp(72)));
            minus.setOnClickListener(v -> { acTempF = Math.max(60, acTempF - 1); temp.setText(acTempF + "°F"); sendAcTemp(r, "Temp-"); });
            Button plus = btn("+", BLUE, onAccent(), 99); plus.setTextSize(26);
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(dp(72), dp(72)); pp.leftMargin = dp(24);
            plus.setLayoutParams(pp);
            plus.setOnClickListener(v -> { acTempF = Math.min(86, acTempF + 1); temp.setText(acTempF + "°F"); sendAcTemp(r, "Temp+"); });
            tr.addView(minus); tr.addView(plus); card.addView(tr, lp(-2, -2, 14));
            l.addView(card, lp(-1, -2, 18));
            addChipRow(l, r, new String[]{"Mode", "Fan Speed", "Swing", "Timer"});
        } else if (isApplianceType(type)) {
            View purSpacerTop = new View(this);
            l.addView(purSpacerTop, new LinearLayout.LayoutParams(-1, 0, 1));
            IconView purIcon = new IconView(this, typeKind(type), accentInk(), TINT, 99, null);
            LinearLayout.LayoutParams pip = new LinearLayout.LayoutParams(dp(96), dp(96));
            pip.gravity = Gravity.CENTER_HORIZONTAL; l.addView(purIcon, pip);
            addChipRow(l, r, new String[]{"Speed", "Auto", "Timer", "Turbo"});
            addChipRow(l, r, new String[]{"Purify", "Ion", "Plasma", "Sleep"});
            addChipRow(l, r, new String[]{"Night", "Mode", "Display", "Lock"});
            addChipRow(l, r, new String[]{"Filter", "Oscillate", "Light", "Info"});
            addChipRow(l, r, new String[]{"Temp+", "Temp-", "Humidity", "Mist"});
            addChipRow(l, r, new String[]{"Clean", "Dock", "Spot", "Heat"});
            addChipRow(l, r, new String[]{"Flame", "Open", "Close", "Stop"});
            addChipRow(l, r, new String[]{"Start", "Pause", "Wash", "Dry"});
            addChipRow(l, r, new String[]{"Fan Speed", "Swing", "Breeze", "Natural"});
            View purSpacerBottom = new View(this);
            l.addView(purSpacerBottom, new LinearLayout.LayoutParams(-1, 0, 1));
        } else if (type.equals("Fan")) {
            // Center the sparse fan controls vertically (spacers take the
            // slack; scroll() stretches root to viewport height) and surface
            // every extra fan function the code set actually has.
            View fanSpacerTop = new View(this);
            l.addView(fanSpacerTop, new LinearLayout.LayoutParams(-1, 0, 1));
            IconView fanIcon = new IconView(this, "fan", accentInk(), TINT, 99, null);
            LinearLayout.LayoutParams fip = new LinearLayout.LayoutParams(dp(96), dp(96));
            fip.gravity = Gravity.CENTER_HORIZONTAL; l.addView(fanIcon, fip);
            addChipRow(l, r, new String[]{"Speed", "Oscillate", "Timer", "Mode"});
            addChipRow(l, r, new String[]{"Light", "Breeze", "Sleep", "Natural"});
            addChipRow(l, r, new String[]{"Rotate", "Swing", "Direction", "Ion"});
            LinearLayout rock = row(); rock.setGravity(Gravity.CENTER);
            rock.addView(rocker(r, "Speed", "Speed", "SPEED"));
            l.addView(rock, lp(-1, -2, 20));
            View fanSpacerBottom = new View(this);
            l.addView(fanSpacerBottom, new LinearLayout.LayoutParams(-1, 0, 1));
        } else {
            // volume rocker (+ channel for TV/cable)
            LinearLayout rocks = row(); rocks.setGravity(Gravity.CENTER);
            rocks.addView(rocker(r, "Vol+", "Vol-", "VOL"));
            if (type.equals("TV") || type.equals("Cable Box") || type.equals("Streaming")) {
                LinearLayout ch = rocker(r, "Ch+", "Ch-", "CH");
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.leftMargin = dp(36);
                ch.setLayoutParams(p); rocks.addView(ch);
            }
            l.addView(rocks, lp(-1, -2, 20));
            // D-pad: circular Roku-style disc (v7.21, mockup option A) --
            // quadrant directions around an accent OK center, compact
            // height with big thumb targets instead of tall stacked arrows.
            l.addView(circularDpad(
                    () -> send(r, "Up"), () -> send(r, "Left"),
                    () -> send(r, "OK"), () -> send(r, "Right"),
                    () -> send(r, "Down")), dpadParams());
            addChipRow(l, r, new String[]{"Back", "Home", "Menu", "Info", "Guide"});
            addChipRow(l, r, new String[]{"Prev", "Play", "Pause", "Next", "Stop"});
            if (type.equals("Soundbar") || type.equals("Receiver") || type.equals("Speaker")) {
                IconView eq = new IconView(this, "sliders", accentInk(), CHIP, 99, "EQ — Bass & Treble");
                eq.setOnClickListener(v -> showEq(idx));
                l.addView(eq, lp(-1, dp(56), 18));
            }
            if (type.equals("TV") || type.equals("Cable Box")) addNumberPad(l, r);
        }
        if (type.equals("TV") || type.equals("Streaming")) addStreamingSection(l, idx, r);
        Button all = btn("All buttons", Color.TRANSPARENT, accentInk(), 99);
        all.setOnClickListener(v -> showAllButtons(idx));
        l.addView(all, lp(-1, dp(50), 18));
        // Linked smart TV: screen grab at the bottom of the IR pad
        // too (tap to grab, so opening the pad never triggers an
        // ADB prompt).
        if (hasNetLink(r) && linkTargetLight(r) == null)
            addScreenGrabCard(l, linkedSmart(r), false);
        setContentView(scroll(l));
    }
    void sendAcTemp(JSONObject r, String fn) {
        // AC state codes: try exact temp button names first
        JSONObject btns = r.optJSONObject("buttons");
        int c = Math.round((acTempF - 32) * 5f / 9f);
        String[] tries = {"Temp_" + c + "c", "Temp " + c, acTempF + "f", "Temp_" + acTempF,
                "Mode_cool_" + c, "Cool_" + c};
        for (String t : tries) {
            Iterator<String> it = btns.keys();
            while (it.hasNext()) { String k = it.next(); if (norm(k).equals(norm(t))) { sendCode(btns.optJSONArray(k)); return; } }
        }
        send(r, fn);
    }
    void addChipRow(LinearLayout l, JSONObject r, String[] fns) {
        LinearLayout row = row(); int added = 0;
        for (String fn : fns) {
            if (!hasFunction(r, fn)) continue;
            Button b = padBtn(r, fn, fn, CARD, INK); b.setTextSize(14);
            b.setPadding(dp(2), dp(6), dp(2), dp(6));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(54), 1);
            if (added > 0) p.leftMargin = dp(8);
            b.setLayoutParams(p); row.addView(b); added++;
        }
        if (added > 0) l.addView(row, lp(-1, -2, 14));
    }
    void addNumberPad(LinearLayout l, JSONObject r) {
        String[][] nums = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {"-", "0", "Enter"}};
        for (String[] rowNums : nums) {
            LinearLayout row = row();
            for (int i = 0; i < 3; i++) {
                final String n = rowNums[i];
                Button b = btn(n, CARD, INK, 99); b.setTextSize(19);
                b.setOnClickListener(v -> send(r,
                        n.equals("Enter") ? "OK" : n));
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(56), 1);
                if (i > 0) p.leftMargin = dp(12);
                b.setLayoutParams(p); row.addView(b);
            }
            l.addView(row, lp(-1, -2, 12));
        }
    }
    void showEq(int idx) {
        backAction = () -> showPad(idx);
        JSONObject r = saved.get(idx);
        LinearLayout l = root(); l.addView(header("EQ", () -> showPad(idx)));
        l.addView(text("Bass & treble for " + r.optString("name"), 15, SUB, false), lp(-1, -2, 6));
        eqStepper(l, r, "Bass", "Bass+", "Bass-");
        eqStepper(l, r, "Treble", "Treble+", "Treble-");
        l.addView(text("Presets", 17, INK, true), lp(-1, -2, 24));
        String[] presetFns = {"EQ", "Movie", "Music", "Night", "Voice", "Game"};
        boolean hasPresets = false;
        for (String fn : presetFns) if (hasFunction(r, fn)) hasPresets = true;
        boolean hasSteppers = hasFunction(r, "Bass+") || hasFunction(r, "Bass-")
                || hasFunction(r, "Treble+") || hasFunction(r, "Treble-");
        addChipRow(l, r, presetFns);
        if (!hasPresets && hasSteppers)
            l.addView(text("This code set has Bass/Treble steppers (above) but no "
                    + "one-tap presets like Movie/Music/Night — use the + / − buttons "
                    + "to dial it in.", 15, SUB, false), lp(-1, -2, 16));
        else if (!hasPresets && !hasSteppers)
            l.addView(text("This code set doesn't include bass/treble or preset buttons. "
                    + "Try “All buttons” — some sets name them differently.", 15, SUB, false), lp(-1, -2, 16));
        setContentView(scroll(l));
    }
    void eqStepper(LinearLayout l, JSONObject r, String label, String upFn, String downFn) {
        LinearLayout card = row(); card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(round(CARD, 24)); card.setPadding(dp(20), dp(16), dp(16), dp(16));
        TextView lab = text(label, 19, INK, true);
        lab.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1)); card.addView(lab);
        Button minus = btn("-", CHIP, INK, 99); minus.setTextSize(24);
        minus.setLayoutParams(new LinearLayout.LayoutParams(dp(60), dp(60)));
        if (!hasFunction(r, downFn)) minus.setAlpha(0.35f);
        minus.setOnClickListener(v -> { if (hasFunction(r, downFn)) send(r, downFn);
            else toast("No " + label + " − code in this set"); }); card.addView(minus);
        Button plus = btn("+", BLUE, onAccent(), 99); plus.setTextSize(24);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(60), dp(60)); p.leftMargin = dp(14);
        plus.setLayoutParams(p);
        if (!hasFunction(r, upFn)) plus.setAlpha(0.35f);
        plus.setOnClickListener(v -> { if (hasFunction(r, upFn)) send(r, upFn);
            else toast("No " + label + " + code in this set"); }); card.addView(plus);
        l.addView(card, lp(-1, -2, 16));
    }
    void showAllButtons(int idx) {
        backAction = () -> showPad(idx);
        JSONObject r = saved.get(idx);
        LinearLayout l = root(); l.addView(header("All buttons", () -> showPad(idx)));
        JSONObject btns = r.optJSONObject("buttons");
        List<String> names = new ArrayList<>();
        Iterator<String> it = btns.keys(); while (it.hasNext()) names.add(it.next());
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        LinearLayout grid = null;
        for (int i = 0; i < names.size(); i++) {
            if (i % 3 == 0) { grid = row(); l.addView(grid, lp(-1, -2, 10)); }
            final String name = names.get(i);
            Button b = btn(name.replace("_", " "), CARD, INK, 18); b.setTextSize(14);
            b.setOnClickListener(v -> {
                String fn = SmartTvProtocol.canonicalIrFunction(name);
                if (fn != null) send(r, fn);
                else sendCode(btns.optJSONArray(name));
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(54), 1);
            if (i % 3 > 0) p.leftMargin = dp(10);
            b.setLayoutParams(p); grid.addView(b);
        }
        setContentView(scroll(l));
    }

    // ================= Smart lights (Govee/Hue/WiZ/LIFX/Yeelight/Nanoleaf/Razer) =================
    // Unified saved-light model (JSON): brand, name, ip, sku, deviceId,
    // token (Hue username / Nanoleaf auth_token), hueId, on, brightness, r,g,b, kelvin.
    // Providers dispatch in smartSend()/smartFetchState(); protocol payloads
    // live in GoveeProtocol / SmartLightProtocol (unit-tested).
    static final String[] LIGHT_BRANDS = {"Govee", "Philips Hue", "WiZ", "LIFX",
            "Yeelight", "Nanoleaf", "Razer Chroma", "Tuya", "Hubspace",
            "Kasa", "Shelly", "WLED", "MagicHome", "Elgato", "Tasmota"};

    void loadLights() {
        lights.clear();
        try {
            JSONArray arr = new JSONArray(prefs.getString("lights", "[]"));
            for (int i = 0; i < arr.length(); i++) lights.add(arr.getJSONObject(i));
        } catch (Exception ignored) {}
    }
    void persistLights() {
        JSONArray arr = new JSONArray();
        for (JSONObject r : lights) arr.put(r);
        prefs.edit().putString("lights", arr.toString()).apply();
        CcWidgets.refreshAll(this);
    }
    /** Add or merge a light (same brand + deviceId, else brand+ip+hueId). */
    JSONObject addLight(JSONObject cand) {
        for (JSONObject e : lights) {
            if (!e.optString("brand").equals(cand.optString("brand"))) continue;
            boolean sameId = !cand.optString("deviceId").isEmpty()
                    && cand.optString("deviceId").equals(e.optString("deviceId"));
            boolean sameAddr = !cand.optString("ip").isEmpty()
                    && cand.optString("ip").equals(e.optString("ip"))
                    && cand.optString("hueId").equals(e.optString("hueId"));
            if (sameId || sameAddr) {
                Iterator<String> it = cand.keys();
                while (it.hasNext()) { String k = it.next();
                    if (k.equals("segCount") && cand.optInt(k, 0) == 0) continue;
                    if (k.equals("cloudSegCount") && cand.optInt(k, 0) == 0) continue;
                    if (!cand.optString(k).isEmpty() && !k.equals("name")
                            && !k.equals("segColors") && !k.equals("on"))
                        try { e.put(k, cand.get(k)); } catch (Exception ignored) {} }
                persistLights(); return e;
            }
        }
        lights.add(cand); persistLights(); return cand;
    }
    static JSONObject newLight(String brand, String name, String ip, String sku, String deviceId) {
        JSONObject o = new JSONObject();
        try {
            o.put("brand", brand); o.put("name", name); o.put("ip", ip);
            o.put("sku", sku); o.put("deviceId", deviceId);
            o.put("on", false); o.put("brightness", 100);
            o.put("r", 255); o.put("g", 180); o.put("b", 90); o.put("kelvin", 0);
        } catch (Exception ignored) {}
        return o;
    }
    String lightSubtitle(JSONObject r) {
        StringBuilder sb = new StringBuilder(r.optString("brand"));
        if (!r.optString("sku").isEmpty()) sb.append("  •  ").append(r.optString("sku"));
        sb.append(r.optString("ip").isEmpty() ? "  •  Cloud" : "  •  Wi-Fi");
        Integer st = powerStateCache.get(lightKey(r));
        sb.append(st == null || st == -1 ? "  \u2022  \u25cb Checking\u2026"
                : st == -2 ? " \u2022 \u25cc\u00a0No\u00a0reply"
                : st == 1 ? " \u2022 \u25cf\u00a0On" : " \u2022 \u25cb\u00a0Off");
        return sb.toString();
    }

    void addSmartLightsSection(LinearLayout l) {
        if (lights.isEmpty()) return;
        l.addView(text("Smart lights", 17, INK, true), lp(-1, -2, 24));
        l.addView(text("Hold and drag a light to reorder \u2022 hold and release for rename/rooms/delete", 13, SUB, false), lp(-1, -2, 4));
        addLightCards(l, allIndices(lights.size()), false);
    }
    void toggleLight(int idx, Runnable refresh) {
        JSONObject r = lights.get(idx);
        Integer cur = powerStateCache.get(lightKey(r));
        boolean target = cur != null && cur >= 0 ? cur == 0
                : !r.optBoolean("on");
        setPowerState(lightKey(r), -1); // Checking until network confirms
        smartSend(r, "power", target ? 1 : 0, 0, 0, err -> {
            if (err == null) {
                toast(r.optString("name") + (target ? " on" : " off"));
                ui.postDelayed(() -> refreshPowerStates(false), 800);
            } else {
                setPowerState(lightKey(r), -2);
                toast("Couldn't reach " + r.optString("name") + ": " + err);
            }
            if (refresh != null) refresh.run();
        });
    }
    void lightOptions(int idx, Runnable after) {
        JSONObject r = lights.get(idx);
        String[] labels = {"Rename", "Rooms…", "Move up", "Move down", "Delete"};
        ArrayAdapter<String> options = new ArrayAdapter<String>(this,
                android.R.layout.simple_list_item_1, labels) {
            @Override public View getView(int pos, View convert, ViewGroup parent) {
                TextView row = (TextView) super.getView(pos, convert, parent);
                row.setTextColor(pos == 4 ? RED : INK); row.setTextSize(17); return row;
            }
        };
        AlertDialog dialog = themedDialog().setTitle(r.optString("name"))
            .setAdapter(options, (d, w) -> {
                if (w == 0) renameLight(idx, after);
                else if (w == 1) assignToRooms(lightKey(r), r.optString("name"));
                else if (w == 2 || w == 3) {
                    if (!moveInView(lights, idx, w == 2 ? -1 : 1, true))
                        toast(w == 2 ? "Already at the top" : "Already at the bottom");
                    else { persistLights(); toast("Moved " + r.optString("name")); }
                    if (after != null) after.run();
                }
                else confirmDeleteLight(idx);
            }).create();
        dialog.setOnShowListener(d -> styleOledDialog(dialog));
        dialog.show();
    }
    void renameLight(int idx, Runnable after) {
        JSONObject r = lights.get(idx);
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(14), dp(22), dp(4));
        EditText et = new EditText(this); styleInput(et);
        et.setText(r.optString("name")); et.setHint("Light name"); et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        et.setTextSize(17); et.setBackground(round(CHIP, 14));
        et.setPadding(dp(16), dp(14), dp(16), dp(14)); et.setSelectAllOnFocus(true);
        box.addView(et, new LinearLayout.LayoutParams(-1, -2));
        AlertDialog dialog = themedDialog().setTitle("Rename light").setView(box)
            .setPositiveButton("Save", null).setNegativeButton("Cancel", null).create();
        dialog.setOnShowListener(d -> {
            styleOledDialog(dialog); styleDialogButtons(dialog, false);
            Button save = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
            save.setOnClickListener(v -> {
                String name = et.getText().toString().trim();
                if (name.isEmpty()) { toast("Name can't be empty"); return; }
                try { r.put("name", name); } catch (Exception ignored) {}
                persistLights(); dialog.dismiss(); toast("Renamed to " + name);
                if (after != null) after.run();
            });
            et.requestFocus();
            if (dialog.getWindow() != null)
                dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        });
        dialog.show();
    }
    void confirmDeleteLight(int idx) {
        JSONObject r = lights.get(idx); String name = r.optString("name");
        AlertDialog dialog = themedDialog().setTitle("Delete light?")
            .setMessage("Remove \"" + name + "\" from Smart lights? You can add it again later.")
            .setPositiveButton("Delete", (d, w) -> {
                if (idx < lights.size() && lights.get(idx) == r) {
                    lights.remove(idx); persistLights(); pruneRoomMembers(); toast("Deleted " + name);
                }
                rebuildKeepingScroll(this::showHome);
            }).setNegativeButton("Cancel", null).create();
        dialog.setOnShowListener(d -> { styleOledDialog(dialog); styleDialogButtons(dialog, true); });
        dialog.show();
    }

    // ---------- secret storage (Govee API key, ADB identity): AndroidKeyStore AES-GCM ----------
    // BUG FIXED v4.7: generateKey() on an existing alias REPLACES the key in
    // AndroidKeyStore, so every storeSecret() call destroyed all previously
    // stored secrets. Storing adb_pub orphaned adb_priv -> load failed ->
    // a fresh ADB RSA identity was generated per connection -> Fire TV asked
    // "Allow USB debugging?" on every launch despite "always allow".
    // Now: get-or-create — only generate when the alias is truly absent.
    synchronized javax.crypto.SecretKey secretKey() throws Exception {
        if (android.os.Build.VERSION.SDK_INT < 23)
            throw new Exception("AndroidKeyStore AES needs API 23");
        java.security.KeyStore ks = java.security.KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias("cc_secret")) {
            javax.crypto.SecretKey existing =
                    (javax.crypto.SecretKey) ks.getKey("cc_secret", null);
            if (existing != null) return existing;
        }
        javax.crypto.KeyGenerator kg = javax.crypto.KeyGenerator.getInstance(
                android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        kg.init(new android.security.keystore.KeyGenParameterSpec.Builder("cc_secret",
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT
                | android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .build());
        return kg.generateKey();
    }
    void storeSecret(String prefKey, String value) {
        // AndroidKeyStore AES-GCM needs API 23; before that secrets live
        // in private prefs only (still app-private, just not encrypted).
        if (Build.VERSION.SDK_INT < 23) {
            prefs.edit().putString(prefKey, "plain:" + value).commit();
            return;
        }
        try {
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            c.init(javax.crypto.Cipher.ENCRYPT_MODE, secretKey());
            byte[] iv = c.getIV();
            byte[] ct = c.doFinal(value.getBytes(StandardCharsets.UTF_8));
            // commit(), not apply(): the ADB identity must survive an immediate kill
            prefs.edit().putString(prefKey, "v1:" + Base64.encodeToString(iv, Base64.NO_WRAP)
                    + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)).commit();
        } catch (Exception e) {
            prefs.edit().putString(prefKey, "plain:" + value).commit(); // last-resort fallback
        }
    }
    String loadSecret(String prefKey) {
        String stored = prefs.getString(prefKey, "");
        if (stored.startsWith("plain:")) return stored.substring(6);
        if (!stored.startsWith("v1:") || Build.VERSION.SDK_INT < 23) return "";
        try {
            String[] parts = stored.split(":");
            java.security.KeyStore ks = java.security.KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            javax.crypto.SecretKey key = (javax.crypto.SecretKey) ks.getKey("cc_secret", null);
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            c.init(javax.crypto.Cipher.DECRYPT_MODE, key,
                    new javax.crypto.spec.GCMParameterSpec(128, Base64.decode(parts[1], Base64.NO_WRAP)));
            return new String(c.doFinal(Base64.decode(parts[2], Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (Exception e) { return ""; }
    }

    // ---------- low-level networking ----------
    static final class HttpRes { int code; String body = ""; }
    HttpRes http(String method, String url, String body, Map<String, String> headers) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        Compat.enableTls12(conn);
        conn.setRequestMethod(method);
        conn.setConnectTimeout(6000); conn.setReadTimeout(8000);
        conn.setRequestProperty("Content-Type", "application/json");
        if (headers != null) for (Map.Entry<String, String> e : headers.entrySet())
            conn.setRequestProperty(e.getKey(), e.getValue());
        if (body != null) {
            conn.setDoOutput(true);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.getBytes(StandardCharsets.UTF_8));
            }
        }
        HttpRes res = new HttpRes();
        res.code = conn.getResponseCode();
        InputStream in = res.code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        if (in != null) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            res.body = new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
        conn.disconnect();
        return res;
    }
    /** Fast-timeout GET for power probes: answer in ~1.5s or give up. */
    HttpRes httpFast(String method, String url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        Compat.enableTls12(conn);
        conn.setRequestMethod(method);
        conn.setConnectTimeout(1500); conn.setReadTimeout(2000);
        HttpRes res = new HttpRes();
        res.code = conn.getResponseCode();
        InputStream in = res.code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        if (in != null) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            res.body = new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
        conn.disconnect();
        return res;
    }
    /** Binary GET for TV screen grabs / app icons (v7.15), capped so a
     *  misbehaving TV can't OOM the phone. LG imageUri may be https
     *  with the TV's self-signed cert; the caller pins the host to the
     *  paired TV's IP before calling. */
    byte[] httpBytes(String url) throws Exception {
        URL parsed = new URL(url);
        HttpURLConnection conn = (HttpURLConnection) parsed.openConnection();
        Compat.enableTls12(conn);
        if (conn instanceof javax.net.ssl.HttpsURLConnection && Compat.isLocalLanHost(parsed.getHost())) {
            javax.net.ssl.SSLContext ctx =
                    javax.net.ssl.SSLContext.getInstance("TLS");
            ctx.init(null, new javax.net.ssl.TrustManager[]{
                    new javax.net.ssl.X509TrustManager() {
                public void checkClientTrusted(
                        java.security.cert.X509Certificate[] c, String a) {}
                public void checkServerTrusted(
                        java.security.cert.X509Certificate[] c, String a) {}
                public java.security.cert.X509Certificate[] getAcceptedIssuers() {
                    return new java.security.cert.X509Certificate[0];
                }
            }}, new java.security.SecureRandom());
            javax.net.ssl.HttpsURLConnection https =
                    (javax.net.ssl.HttpsURLConnection) conn;
            https.setSSLSocketFactory(
                    Compat.tls12Factory(ctx.getSocketFactory()));
            https.setHostnameVerifier((host, session) -> host != null && host.equals(parsed.getHost()));
        }
        conn.setConnectTimeout(6000); conn.setReadTimeout(15000);
        int code = conn.getResponseCode();
        if (code >= 400) { conn.disconnect(); throw new Exception(
                "TV image request failed (" + code + ")"); }
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (InputStream in = conn.getInputStream()) {
            byte[] buf = new byte[16384]; int n;
            while ((n = in.read(buf)) > 0) {
                bos.write(buf, 0, n);
                if (bos.size() > 16 * 1024 * 1024) throw new Exception(
                        "TV image too large");
            }
        } finally { conn.disconnect(); }
        return bos.toByteArray();
    }
    void udpSend(String ip, int port, byte[] data) throws Exception {
        try (DatagramSocket sock = new DatagramSocket()) {
            sock.setBroadcast(true);
            sock.send(new DatagramPacket(data, data.length, InetAddress.getByName(ip), port));
        }
    }
    WifiManager.MulticastLock multicastLock() {
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            if (wm == null) return null;
            WifiManager.MulticastLock lock = wm.createMulticastLock("couchcommander");
            lock.setReferenceCounted(false); lock.acquire(); return lock;
        } catch (Exception e) { return null; }
    }
    void bg(Runnable r) {
        // An uncaught exception on a background thread kills the
        // whole process; background work must never take the app
        // (or a cold launch) down with it.
        Executors.newSingleThreadExecutor().execute(() -> {
            try { r.run(); } catch (Throwable ignored) {}
        });
    }
    /** End any playing theme + its keepalive stream. */
    void stopTheme() {
        themeAnimToken++; themeAnimName = "";
        ThemeKeepAliveService.stop(this);
    }
    void onUi(Runnable r) { ui.post(r); }


    // ---------- provider dispatch ----------
    // action: power(v1=0/1) brightness(v1=pct) color(v1=r,v2=g,v3=b) kelvin(v1=K)
    // callback receives null on success or a short error string. UI thread.
    void smartSend(JSONObject r, String action, int v1, int v2, int v3,
                   Compat.StrCallback cb) {
        stopTheme(); // a direct command overrides any playing theme
        int bri = Math.max(1, r.optInt("brightness", 100));
        bg(() -> {
            String err = null;
            try { smartSendBlocking(r, action, v1, v2, v3, bri); }
            catch (Exception e) { err = e.getMessage() == null ? "unreachable" : e.getMessage(); }
            final String fe = err;
            onUi(() -> { if (cb != null) cb.accept(fe); });
        });
    }
    void smartSendBlocking(JSONObject r, String action, int v1, int v2, int v3, int bri) throws Exception {
        String brand = r.optString("brand"), ip = r.optString("ip");
        switch (brand) {
            case "Govee": goveeSend(r, action, v1, v2, v3); break;
            case "WiZ": {
                String msg = action.equals("power") ? SmartLightProtocol.wizPower(v1 == 1)
                        : action.equals("brightness") ? SmartLightProtocol.wizBrightness(v1)
                        : action.equals("color") ? SmartLightProtocol.wizColor(v1, v2, v3, bri)
                        : SmartLightProtocol.wizKelvin(v1, bri);
                udpSend(ip, SmartLightProtocol.WIZ_PORT, msg.getBytes(StandardCharsets.UTF_8));
                break; }
            case "Yeelight": {
                String msg = action.equals("power") ? SmartLightProtocol.yeelightPower(v1 == 1)
                        : action.equals("brightness") ? SmartLightProtocol.yeelightBrightness(v1)
                        : action.equals("color") ? SmartLightProtocol.yeelightColor(v1, v2, v3)
                        : SmartLightProtocol.yeelightKelvin(v1);
                yeelightTcp(ip, msg, false);
                break; }
            case "Philips Hue": {
                String body = action.equals("power") ? SmartLightProtocol.huePower(v1 == 1)
                        : action.equals("brightness") ? SmartLightProtocol.hueBrightness(v1)
                        : action.equals("color") ? SmartLightProtocol.hueColor(v1, v2, v3, bri)
                        : SmartLightProtocol.hueKelvin(v1, bri);
                HttpRes res = http("PUT", "http://" + ip + "/api/" + r.optString("token")
                        + "/lights/" + r.optString("hueId") + "/state", body, null);
                if (res.code >= 400 || res.body.contains("\"error\""))
                    throw new Exception("Hue bridge rejected command");
                break; }
            case "Nanoleaf": {
                String body = action.equals("power") ? SmartLightProtocol.nanoleafPower(v1 == 1)
                        : action.equals("brightness") ? SmartLightProtocol.nanoleafBrightness(v1)
                        : action.equals("color") ? SmartLightProtocol.nanoleafColor(v1, v2, v3)
                        : SmartLightProtocol.nanoleafKelvin(v1);
                HttpRes res = http("PUT", "http://" + ip + ":" + SmartLightProtocol.NANOLEAF_PORT
                        + "/api/v1/" + r.optString("token") + "/state", body, null);
                if (res.code >= 400) throw new Exception("Nanoleaf rejected command (" + res.code + ")");
                break; }
            case "LIFX": {
                byte[] target = SmartLightProtocol.hexToBytes(r.optString("deviceId"));
                byte[] pkt = action.equals("power") ? SmartLightProtocol.lifxPower(target, v1 == 1)
                        : action.equals("brightness") ? SmartLightProtocol.lifxBrightness(target, v1,
                                r.optInt("r", 255), r.optInt("g", 255), r.optInt("b", 255))
                        : action.equals("color") ? SmartLightProtocol.lifxColor(target, v1, v2, v3, bri)
                        : SmartLightProtocol.lifxKelvin(target, v1, bri);
                udpSend(ip, SmartLightProtocol.LIFX_PORT, pkt);
                break; }
            case "Razer Chroma": razerSend(r, action, v1, v2, v3, bri); break;
            case "Tuya": tuyaSend(r, action, v1, v2, v3, bri); break;
            case "Hubspace": hubspaceSend(r, action, v1, v2, v3); break;
            case "Kasa": case "Shelly": case "WLED":
            case "MagicHome": case "Elgato": case "Tasmota":
                bulbSendBlocking(r, action, v1, v2, v3, bri); break;
            default: throw new Exception("unknown brand");
        }
    }
    /** Tuya local control (TCP 6668, protocol 3.3). Needs the
     *  device local key in token (secret store via Google Home tab,
     *  or saved with the light). */
    void tuyaSend(JSONObject r, String action, int v1, int v2,
                  int v3, int bri) throws Exception {
        String key = r.optString("token");
        if (key.isEmpty()) key = loadSecret(
                "tuya_key_" + r.optString("deviceId"));
        if (key.isEmpty())
            throw new Exception("Tuya local key needed");
        byte[] pkt = TuyaProtocol.controlPacket(
                r.optString("deviceId"), key,
                TuyaProtocol.dpsJson(action, v1, v2, v3, bri),
                (int) (System.currentTimeMillis() / 1000));
        tuyaExchange(r.optString("ip"), pkt, key);
    }
    String tuyaExchange(String ip, byte[] pkt, String key)
            throws Exception {
        try (java.net.Socket sock = new java.net.Socket()) {
            sock.connect(new InetSocketAddress(ip,
                    TuyaProtocol.TCP_PORT), 4000);
            sock.setSoTimeout(3000);
            OutputStream os = sock.getOutputStream();
            os.write(pkt); os.flush();
            // Best-effort reply read: some bulbs ack, some just act.
            try {
                byte[] buf = new byte[4096];
                int n = sock.getInputStream().read(buf);
                if (n > 0) {
                    byte[] payload = TuyaProtocol.framePayload(
                            buf, n, null);
                    String json = TuyaProtocol.decodeReply(payload, key);
                    if (json != null) return json;
                }
            } catch (Exception ignored) {}
            return "";
        }
    }
    /** v7.33 every-bulb local engines: Kasa/Shelly/WLED/
     *  MagicHome/Elgato/Tasmota. Payloads in BulbProtocol. */
    void bulbSendBlocking(JSONObject r, String action, int v1,
                          int v2, int v3, int bri) throws Exception {
        String brand = r.optString("brand"), ip = r.optString("ip");
        if (ip.isEmpty()) throw new Exception(brand + " light has no IP");
        switch (brand) {
            case "Kasa":
                udpSend(ip, BulbProtocol.KASA_PORT,
                        BulbProtocol.kasaEncrypt(BulbProtocol
                                .kasaCommand(action, v1, v2, v3, bri)));
                break;
            case "Shelly": {
                // Gen2 RPC first, Gen1 REST fallback (older bulbs).
                HttpRes res = http("GET", "http://" + ip
                        + BulbProtocol.shellyGen2Path(action, v1, v2, v3, bri),
                        null, null);
                if (res.code >= 400) {
                    res = http("GET", "http://" + ip
                            + BulbProtocol.shellyGen1Path(action, v1, v2, v3, bri),
                            null, null);
                    if (res.code >= 400)
                        throw new Exception("Shelly rejected it (" + res.code + ")");
                }
                break; }
            case "WLED": {
                HttpRes res = http("POST", "http://" + ip + "/json/state",
                        BulbProtocol.wledBody(action, v1, v2, v3, bri), null);
                if (res.code >= 400)
                    throw new Exception("WLED rejected it (" + res.code + ")");
                break; }
            case "MagicHome": {
                byte[] frame = action.equals("power")
                        ? BulbProtocol.magicPower(v1 == 1)
                        : BulbProtocol.magicColor(action, v1, v2, v3, bri);
                try (java.net.Socket sock = new java.net.Socket()) {
                    sock.connect(new InetSocketAddress(ip,
                            BulbProtocol.MAGIC_TCP_PORT), 4000);
                    sock.setSoTimeout(3000);
                    OutputStream os = sock.getOutputStream();
                    os.write(frame); os.flush();
                }
                break; }
            case "Elgato": {
                HttpRes res = http("PUT", "http://" + ip + ":"
                        + BulbProtocol.ELGATO_PORT + "/elgato/lights",
                        BulbProtocol.elgatoBody(action, v1, v2, v3, bri), null);
                if (res.code >= 400)
                    throw new Exception("Elgato rejected it (" + res.code + ")");
                break; }
            case "Tasmota": {
                HttpRes res = http("GET", "http://" + ip
                        + BulbProtocol.tasmotaPath(action, v1, v2, v3, bri),
                        null, null);
                if (res.code >= 400)
                    throw new Exception("Tasmota rejected it (" + res.code + ")");
                break; }
            default: throw new Exception("unknown brand");
        }
    }
    String yeelightTcp(String ip, String msg, boolean readReply) throws Exception {
        try (java.net.Socket sock = new java.net.Socket()) {
            sock.connect(new InetSocketAddress(ip, SmartLightProtocol.YEELIGHT_PORT), 5000);
            sock.setSoTimeout(5000);
            OutputStream os = sock.getOutputStream();
            os.write(msg.getBytes(StandardCharsets.UTF_8)); os.flush();
            if (!readReply) return "";
            BufferedReader br = new BufferedReader(new InputStreamReader(
                    sock.getInputStream(), StandardCharsets.UTF_8));
            String line = br.readLine();
            return line == null ? "" : line;
        }
    }
    // Govee: LAN first when we have an IP, else cloud with API key.
    void goveeSend(JSONObject r, String action, int v1, int v2, int v3) throws Exception {
        String ip = r.optString("ip");
        if (!ip.isEmpty()) {
            if (GoveeProtocol.knownLanSegments(r.optString("sku")) > 0
                    && (action.equals("color") || action.equals("kelvin")))
                udpSend(ip, GoveeProtocol.LAN_CONTROL_PORT,
                        GoveeProtocol.lanRazerDisable().getBytes(StandardCharsets.UTF_8));
            String msg = action.equals("power") ? GoveeProtocol.lanTurn(v1 == 1)
                    : action.equals("brightness") ? GoveeProtocol.lanBrightness(v1)
                    : action.equals("color") ? GoveeProtocol.lanColor(v1, v2, v3)
                    : GoveeProtocol.lanKelvin(v1);
            udpSend(ip, GoveeProtocol.LAN_CONTROL_PORT, msg.getBytes(StandardCharsets.UTF_8));
            return;
        }
        String key = loadSecret("govee_api_key");
        if (key.isEmpty()) throw new Exception("no LAN IP and no Govee API key saved");
        String sku = r.optString("sku"), dev = r.optString("deviceId");
        String req = String.valueOf(System.currentTimeMillis());
        String body = action.equals("power") ? GoveeProtocol.cloudPower(sku, dev, v1 == 1, req)
                : action.equals("brightness") ? GoveeProtocol.cloudBrightness(sku, dev, v1, req)
                : action.equals("color") ? GoveeProtocol.cloudColor(sku, dev, v1, v2, v3, req)
                : GoveeProtocol.cloudKelvin(sku, dev, v1, req);
        // Throttle cloud: Govee rate-limits per device; coalesce by spacing.
        synchronized (cloudLastCmd) {
            long wait = 650 - (System.currentTimeMillis() - Compat.getOrDefault(cloudLastCmd, dev, 0L));
            if (wait > 0) Thread.sleep(wait);
            cloudLastCmd.put(dev, System.currentTimeMillis());
        }
        Map<String, String> h = new HashMap<>(); h.put("Govee-API-Key", key);
        HttpRes res = http("POST", GoveeProtocol.CLOUD_BASE + "/router/api/v1/device/control", body, h);
        if (res.code == 429) throw new Exception("Govee cloud rate limit — wait a moment");
        if (res.code >= 400) throw new Exception("Govee cloud error " + res.code);
    }
    // Razer: Chroma SDK REST server runs on the PC (Synapse). Session is
    // created on demand and cached in prefs; heartbeat before each command.
    void razerSend(JSONObject r, String action, int v1, int v2, int v3, int bri) throws Exception {
        String pcIp = r.optString("ip");
        String uri = prefs.getString("razer_uri_" + pcIp, "");
        if (uri.isEmpty() || !razerHeartbeat(uri)) {
            HttpRes res = http("POST", "http://" + pcIp + ":" + SmartLightProtocol.RAZER_PORT
                    + "/razer/chromasdk", SmartLightProtocol.razerRegisterBody(), null);
            uri = SmartLightProtocol.parseRazerSessionUri(res.body, pcIp);
            if (uri.isEmpty()) throw new Exception("Chroma SDK not reachable — is Synapse running on the PC?");
            prefs.edit().putString("razer_uri_" + pcIp, uri).apply();
        }
        String body;
        if (action.equals("power") && v1 == 0) body = SmartLightProtocol.razerNone();
        else if (action.equals("color")) body = SmartLightProtocol.razerStatic(v1, v2, v3);
        else if (action.equals("kelvin")) {
            int[] rgb = SmartLightProtocol.kelvinToRgb(v1);
            body = SmartLightProtocol.razerStatic(rgb[0], rgb[1], rgb[2]);
        } else { // power on / brightness: scale last color
            float f = (action.equals("brightness") ? v1 : bri) / 100f;
            body = SmartLightProtocol.razerStatic(
                    Math.round(r.optInt("r", 255) * f), Math.round(r.optInt("g", 180) * f),
                    Math.round(r.optInt("b", 90) * f));
        }
        Exception last = null;
        for (String dev : SmartLightProtocol.RAZER_DEVICES) {
            try {
                HttpRes res = http("PUT", uri + "/" + dev, body, null);
                if (res.code >= 400) last = new Exception("Chroma rejected " + dev);
            } catch (Exception e) { last = e; }
        }
        if (last != null && body.contains("STATIC")) { /* some device kinds absent is normal */ }
    }
    boolean razerHeartbeat(String uri) {
        try { return http("PUT", uri + "/heartbeat", "{}", null).code < 400; }
        catch (Exception e) { return false; }
    }

    // State fetch; callback on UI thread with State (known=false if unreachable).
    void smartFetchState(JSONObject r, Compat.StateCallback cb) {
        bg(() -> {
            SmartLightProtocol.State s = new SmartLightProtocol.State();
            try { s = smartFetchStateBlocking(r); } catch (Exception ignored) {}
            final SmartLightProtocol.State fs = s;
            onUi(() -> cb.accept(fs));
        });
    }
    SmartLightProtocol.State smartFetchStateBlocking(JSONObject r) throws Exception {
        String brand = r.optString("brand"), ip = r.optString("ip");
        switch (brand) {
            case "WiZ": {
                String resp = udpRequest(ip, SmartLightProtocol.WIZ_PORT,
                        SmartLightProtocol.wizGetPilot().getBytes(StandardCharsets.UTF_8), 1500);
                return SmartLightProtocol.parseWizState(resp); }
            case "Yeelight":
                return SmartLightProtocol.parseYeelightState(
                        yeelightTcp(ip, SmartLightProtocol.yeelightGetProp(), true));
            case "Philips Hue": {
                HttpRes res = http("GET", "http://" + ip + "/api/" + r.optString("token")
                        + "/lights/" + r.optString("hueId"), null, null);
                return SmartLightProtocol.parseHueState(res.body); }
            case "Nanoleaf": {
                HttpRes res = http("GET", "http://" + ip + ":" + SmartLightProtocol.NANOLEAF_PORT
                        + "/api/v1/" + r.optString("token") + "/state", null, null);
                return SmartLightProtocol.parseNanoleafState(res.body); }
            case "LIFX": {
                byte[] resp = udpRequestBytes(ip, SmartLightProtocol.LIFX_PORT,
                        SmartLightProtocol.lifxGetColor(
                                SmartLightProtocol.hexToBytes(r.optString("deviceId"))), 1500);
                return SmartLightProtocol.parseLifxState(resp); }
            case "Govee": {
                GoveeProtocol.LightState gs = goveeFetchState(r);
                SmartLightProtocol.State s = new SmartLightProtocol.State();
                s.known = gs.known; s.on = gs.on; s.brightness = gs.brightness;
                s.r = gs.r; s.g = gs.g; s.b = gs.b; s.kelvin = gs.kelvin;
                return s; }
            case "Tuya": {
                String key = r.optString("token");
                if (key.isEmpty()) key = loadSecret(
                        "tuya_key_" + r.optString("deviceId"));
                if (key.isEmpty())
                    return new SmartLightProtocol.State();
                String json = tuyaExchange(ip, TuyaProtocol
                        .queryPacket(r.optString("deviceId"), key, 1),
                        key);
                int[] dps = TuyaProtocol.parseDpsState(json);
                SmartLightProtocol.State st =
                        new SmartLightProtocol.State();
                st.known = dps[0] >= 0;
                st.on = dps[0] == 1;
                if (dps[1] >= 0) st.brightness = dps[1];
                return st; }
            case "Hubspace": return hubspaceFetchState(r);
            case "Kasa": {
                byte[] resp = udpRequestBytes(ip, BulbProtocol.KASA_PORT,
                        BulbProtocol.kasaEncrypt(
                                BulbProtocol.kasaSysinfo()), 1500);
                return BulbProtocol.parseKasaState(
                        BulbProtocol.kasaDecrypt(resp,
                                resp == null ? 0 : resp.length)); }
            case "Shelly": {
                HttpRes res = http("GET", "http://" + ip
                        + "/rpc/Light.GetStatus?id=0", null, null);
                if (res.code >= 400)
                    res = http("GET", "http://" + ip + "/light/0",
                            null, null);
                return BulbProtocol.parseShellyState(res.body); }
            case "WLED":
                return BulbProtocol.parseWledState(http("GET",
                        "http://" + ip + "/json/state", null, null).body);
            case "Elgato":
                return BulbProtocol.parseElgatoState(http("GET",
                        "http://" + ip + ":" + BulbProtocol.ELGATO_PORT
                        + "/elgato/lights", null, null).body);
            case "Tasmota":
                return BulbProtocol.parseTasmotaState(http("GET",
                        "http://" + ip + "/cm?cmnd=Status%200",
                        null, null).body);
            default: return new SmartLightProtocol.State(); // Razer/MagicHome: no state readback
        }
    }
    GoveeProtocol.LightState goveeFetchState(JSONObject r) throws Exception {
        String ip = r.optString("ip");
        if (!ip.isEmpty()) {
          try {
            synchronized (goveeLock) {
                WifiManager.MulticastLock lock = multicastLock();
                try (DatagramSocket sock = new DatagramSocket(null)) {
                    sock.setReuseAddress(true);
                    sock.bind(new InetSocketAddress(GoveeProtocol.LAN_REPLY_PORT));
                    sock.setSoTimeout(1500);
                    byte[] q = GoveeProtocol.lanStatus().getBytes(StandardCharsets.UTF_8);
                    sock.send(new DatagramPacket(q, q.length,
                            InetAddress.getByName(ip), GoveeProtocol.LAN_CONTROL_PORT));
                    byte[] buf = new byte[2048];
                    DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                    sock.receive(pkt);
                    GoveeProtocol.LightState lan = GoveeProtocol.parseStatus(
                            new String(pkt.getData(), 0, pkt.getLength(),
                                    StandardCharsets.UTF_8));
                    if (lan.known || loadSecret("govee_api_key").isEmpty())
                        return lan;
                    // unknown LAN reply: fall through to cloud below
                } finally { if (lock != null) lock.release(); }
            }
          } catch (Exception lanErr) {
                // LAN silent (DHCP moved / LAN Control off): fall
                // through to cloud state if an API key is saved.
                if (loadSecret("govee_api_key").isEmpty()) throw lanErr;
            }
        }
        String key = loadSecret("govee_api_key");
        if (key.isEmpty()) return new GoveeProtocol.LightState();
        Map<String, String> h = new HashMap<>(); h.put("Govee-API-Key", key);
        HttpRes res = http("POST", GoveeProtocol.CLOUD_BASE + "/router/api/v1/device/state",
                GoveeProtocol.cloudStateRequest(r.optString("sku"), r.optString("deviceId"),
                        String.valueOf(System.currentTimeMillis())), h);
        return GoveeProtocol.parseCloudState(res.body);
    }
    String udpRequest(String ip, int port, byte[] data, int timeoutMs) throws Exception {
        byte[] resp = udpRequestBytes(ip, port, data, timeoutMs);
        return resp == null ? "" : new String(resp, StandardCharsets.UTF_8);
    }
    byte[] udpRequestBytes(String ip, int port, byte[] data, int timeoutMs) throws Exception {
        try (DatagramSocket sock = new DatagramSocket()) {
            sock.setSoTimeout(timeoutMs);
            sock.send(new DatagramPacket(data, data.length, InetAddress.getByName(ip), port));
            byte[] buf = new byte[4096];
            DatagramPacket pkt = new DatagramPacket(buf, buf.length);
            sock.receive(pkt);
            byte[] out = new byte[pkt.getLength()];
            System.arraycopy(pkt.getData(), 0, out, 0, pkt.getLength());
            return out;
        }
    }


    // ---------- discovery (blocking; call from bg) ----------
    List<JSONObject> discoverGovee() throws Exception {
        Map<String, JSONObject> found = new LinkedHashMap<>();
        synchronized (goveeLock) {
            WifiManager.MulticastLock lock = multicastLock();
            try (DatagramSocket sock = new DatagramSocket(null)) {
                sock.setReuseAddress(true); sock.setBroadcast(true);
                sock.bind(new InetSocketAddress(GoveeProtocol.LAN_REPLY_PORT));
                byte[] q = GoveeProtocol.lanScan().getBytes(StandardCharsets.UTF_8);
                long deadline = System.currentTimeMillis() + 3500;
                int sends = 0;
                while (System.currentTimeMillis() < deadline) {
                    if (sends < 3) {
                        sock.send(new DatagramPacket(q, q.length,
                                InetAddress.getByName(GoveeProtocol.LAN_MULTICAST),
                                GoveeProtocol.LAN_SCAN_PORT));
                        sock.send(new DatagramPacket(q, q.length,
                                InetAddress.getByName("255.255.255.255"),
                                GoveeProtocol.LAN_SCAN_PORT));
                        sends++;
                    }
                    sock.setSoTimeout(700);
                    try {
                        byte[] buf = new byte[2048];
                        DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                        sock.receive(pkt);
                        GoveeProtocol.LanDevice d = GoveeProtocol.parseScan(
                                new String(pkt.getData(), 0, pkt.getLength(), StandardCharsets.UTF_8),
                                pkt.getAddress().getHostAddress());
                        if (d != null) found.put(d.ip, newLight("Govee",
                                "Govee " + (d.sku.isEmpty() ? "light" : d.sku), d.ip, d.sku, d.deviceId));
                    } catch (java.net.SocketTimeoutException ignored) {}
                }
            } finally { if (lock != null) lock.release(); }
        }
        return new ArrayList<>(found.values());
    }
    List<JSONObject> discoverBroadcast(String brand) throws Exception {
        Map<String, JSONObject> found = new LinkedHashMap<>();
        WifiManager.MulticastLock lock = multicastLock();
        try (DatagramSocket sock = new DatagramSocket()) {
            sock.setBroadcast(true);
            byte[] q; int port; String dest = "255.255.255.255";
            switch (brand) {
                case "Kasa": q = BulbProtocol.kasaEncrypt(
                        BulbProtocol.kasaSysinfo());
                    port = BulbProtocol.KASA_PORT; break;
                case "MagicHome": q = BulbProtocol.MAGIC_DISCOVERY
                        .getBytes(StandardCharsets.UTF_8);
                    port = BulbProtocol.MAGIC_UDP_PORT; break;
                case "WiZ": q = SmartLightProtocol.wizGetPilot().getBytes(StandardCharsets.UTF_8);
                    port = SmartLightProtocol.WIZ_PORT; break;
                case "LIFX": q = SmartLightProtocol.lifxGetService();
                    port = SmartLightProtocol.LIFX_PORT; break;
                default: q = SmartLightProtocol.yeelightDiscovery().getBytes(StandardCharsets.UTF_8);
                    port = 1982; dest = "239.255.255.250"; break;
            }
            long deadline = System.currentTimeMillis() + 3500;
            int sends = 0;
            while (System.currentTimeMillis() < deadline) {
                if (sends < 3) {
                    sock.send(new DatagramPacket(q, q.length, InetAddress.getByName(dest), port));
                    if (!dest.equals("255.255.255.255"))
                        sock.send(new DatagramPacket(q, q.length,
                                InetAddress.getByName("255.255.255.255"), port));
                    sends++;
                }
                sock.setSoTimeout(700);
                try {
                    byte[] buf = new byte[4096];
                    DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                    sock.receive(pkt);
                    String ip = pkt.getAddress().getHostAddress();
                    byte[] data = new byte[pkt.getLength()];
                    System.arraycopy(pkt.getData(), 0, data, 0, pkt.getLength());
                    String text = new String(data, StandardCharsets.UTF_8);
                    if (brand.equals("Kasa")) {
                        String[] d = BulbProtocol.parseKasaSysinfo(
                                BulbProtocol.kasaDecrypt(data, data.length));
                        if (d != null) found.put(ip, newLight("Kasa",
                                d[0], ip, d[1], d[2]));
                    } else if (brand.equals("MagicHome")) {
                        String[] d = BulbProtocol.parseMagicDiscovery(text);
                        if (d != null) found.put(d[0], newLight("MagicHome",
                                "MagicHome " + (d[2].isEmpty() ? "light" : d[2]),
                                d[0], d[2], d[1]));
                    } else if (brand.equals("WiZ") && text.contains("getPilot")) {
                        JSONObject o = newLight("WiZ", "WiZ light", ip, "",
                                SmartLightProtocol.wizMac(text));
                        found.put(ip, o);
                    } else if (brand.equals("LIFX") && SmartLightProtocol.lifxType(data) == 3) {
                        String serial = SmartLightProtocol.bytesToHex(SmartLightProtocol.lifxTarget(data));
                        found.put(ip, newLight("LIFX", "LIFX light", ip, "", serial));
                    } else if (brand.equals("Yeelight")) {
                        String[] d = SmartLightProtocol.parseYeelightDiscovery(text);
                        if (d != null) found.put(d[0], newLight("Yeelight",
                                d[3].isEmpty() ? "Yeelight " + d[1] : d[3], d[0], d[1], d[2]));
                    }
                } catch (java.net.SocketTimeoutException ignored) {}
            }
        } finally { if (lock != null) lock.release(); }
        // LIFX: fetch labels for nicer names.
        if (brand.equals("LIFX")) for (JSONObject o : found.values()) {
            try {
                byte[] resp = udpRequestBytes(o.optString("ip"), SmartLightProtocol.LIFX_PORT,
                        SmartLightProtocol.lifxGetColor(
                                SmartLightProtocol.hexToBytes(o.optString("deviceId"))), 1500);
                String label = SmartLightProtocol.lifxLabel(resp);
                if (!label.isEmpty()) o.put("name", label);
            } catch (Exception ignored) {}
        }
        return new ArrayList<>(found.values());
    }

    // ---------- Add smart light: brand picker ----------
    void showSmartBrandPicker() {
        backAction = this::showTypes;
        LinearLayout l = root();
        l.addView(header("Smart light", this::showTypes));
        l.addView(text("Which brand? Lights live on the home screen next to your IR remotes.",
                15, SUB, false), lp(-1, -2, 4));
        LinearLayout accounts = row();
        accounts.setGravity(Gravity.CENTER_VERTICAL);
        accounts.setBackground(ghCardBg());
        accounts.setPadding(dp(18), dp(16), dp(18), dp(16));
        IconView accIcon = new IconView(this, "googlehome", INK,
                CHIP, 99, null);
        accIcon.setLayoutParams(new LinearLayout.LayoutParams(
                dp(54), dp(54)));
        accIcon.setClickable(false); accIcon.setFocusable(false);
        accounts.addView(accIcon);
        LinearLayout accMid = new LinearLayout(this);
        accMid.setOrientation(LinearLayout.VERTICAL);
        accMid.setPadding(dp(14), 0, 0, 0);
        accMid.addView(text("Bulb accounts — universal sign-in",
                18, INK, true));
        accMid.addView(text("Hubspace, Govee, Hue, Tuya/Smart "
                + "Life and every other bulb app in one place",
                14, SUB, false));
        accMid.setLayoutParams(new LinearLayout.LayoutParams(
                0, -2, 1));
        accounts.addView(accMid);
        accounts.setOnClickListener(v -> showBulbAccounts());
        l.addView(accounts, lp(-1, -2, 12));
        // v7.41: search the 60+ brand list instead of scrolling it.
        EditText bulbSearch = setupInput("Search bulb brands\u2026", false);
        bulbSearch.setContentDescription("Search bulb brands");
        l.addView(bulbSearch, lp(-1, -2, 14));
        LinearLayout bulbList = new LinearLayout(this);
        bulbList.setOrientation(LinearLayout.VERTICAL);
        l.addView(text("Every bulb app there is: direct local brands, "
                + "the Tuya/Smart Life and Hubspace white-label apps, "
                + "Zigbee bulbs through a Hue Bridge, and cloud-only "
                + "apps via the Google Home tab (labelled honestly).",
                14, SUB, false), lp(-1, -2, 8));
        l.addView(bulbList);
        Runnable renderBulbs = () -> {
        bulbList.removeAllViews();
        String q = bulbSearch.getText().toString().trim()
                .toLowerCase(java.util.Locale.US);
        int shown = 0;
        for (String[] row : BulbProtocol.CATALOG) {
            if (!q.isEmpty() && !(row[0] + " " + row[1] + " " + row[2])
                    .toLowerCase(java.util.Locale.US).contains(q))
                continue;
            shown++;
            LinearLayout card = row(); card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(round(CARD, 22)); card.setPadding(dp(18), dp(16), dp(18), dp(16));
            IconView icon = new IconView(this, "light", accentInk(), TINT, 16, null);
            icon.setLayoutParams(new LinearLayout.LayoutParams(dp(54), dp(54)));
            card.addView(icon);
            LinearLayout mid = new LinearLayout(this); mid.setOrientation(LinearLayout.VERTICAL);
            mid.setPadding(dp(14), 0, 0, 0);
            mid.addView(text(row[0], 18, INK, true));
            mid.addView(text(row[2], 14, SUB, false));
            mid.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
            card.addView(mid);
            final String brand = row[0], engine = row[1];
            card.setOnClickListener(v -> {
                if (engine.equals("Govee")) showGoveeSetup();
                else if (engine.equals("Philips Hue")) showHueSetup();
                else if (engine.equals("Nanoleaf")) showNanoleafSetup();
                else if (engine.equals("Razer Chroma")) showRazerSetup();
                else if (engine.equals("Tuya") || engine.equals("Hubspace")) {
                    toast(brand + ": found / signed in in the Google Home tab");
                    showGoogleHome();
                } else if (engine.equals("GoogleHome")) {
                    toast(brand + " has no local protocol — Google Home tab "
                            + "shows it if it announces, Google Home controls it");
                    showGoogleHome();
                } else showGenericLanSetup(brand, engine);
            });
            bulbList.addView(card, lp(-1, -2, 12));
        }
        if (shown == 0) bulbList.addView(text(
                "No bulb brand matches \u2014 try Govee, Hue, WiZ, "
                + "Tuya or Hubspace.", 14, SUB, false), lp(-1, -2, 12));
        };
        bulbSearch.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            public void onTextChanged(CharSequence c, int a, int b, int d) {}
            public void afterTextChanged(Editable e) { scheduleSearch(renderBulbs); }
        });
        renderBulbs.run();
        setContentView(scroll(l));
    }
    LinearLayout setupCard(LinearLayout l, String title, String body) {
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(CARD, 24)); card.setPadding(dp(20), dp(18), dp(20), dp(18));
        card.addView(text(title, 17, INK, true));
        if (body != null) {
            TextView t = text(body, 15, SUB, false); t.setLineSpacing(dp(3), 1f);
            card.addView(t, lp(-1, -2, 8));
        }
        l.addView(card, lp(-1, -2, 16));
        return card;
    }
    EditText setupInput(String hint, boolean password) {
        EditText et = new EditText(this); styleInput(et);
        et.setHint(hint); et.setTextSize(16); et.setSingleLine(true);
        et.setBackground(round(CHIP, 14)); et.setPadding(dp(16), dp(13), dp(16), dp(13));
        if (password) et.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        return et;
    }
    void foundList(LinearLayout container, List<JSONObject> found, String emptyMsg) {
        container.removeAllViews();
        if (found.isEmpty()) {
            container.addView(text(emptyMsg, 15, SUB, false), lp(-1, -2, 10));
            return;
        }
        for (JSONObject cand : found) {
            LinearLayout card = row(); card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(round(CHIP, 18)); card.setPadding(dp(16), dp(12), dp(12), dp(12));
            LinearLayout mid = new LinearLayout(this); mid.setOrientation(LinearLayout.VERTICAL);
            mid.addView(text(cand.optString("name"), 16, INK, true));
            mid.addView(text(cand.optString("brand")
                    + (cand.optString("sku").isEmpty() ? "" : "  •  " + cand.optString("sku"))
                    + (cand.optString("ip").isEmpty() ? "  •  Cloud" : "  •  " + cand.optString("ip")),
                    13, SUB, false));
            mid.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
            card.addView(mid);
            Button add = btn("Add", BLUE, onAccent(), 99);
            add.setLayoutParams(new LinearLayout.LayoutParams(dp(84), dp(46)));
            add.setOnClickListener(v -> {
                JSONObject savedLight = addLight(cand);
                toast("Added " + savedLight.optString("name"));
                showLight(lights.indexOf(savedLight));
            });
            card.addView(add);
            container.addView(card, lp(-1, -2, 10));
        }
    }

    void showGoveeSetup() { showGoveeSetup(this::showSmartBrandPicker); }
    void showGoveeSetup(Runnable back) {
        backAction = back;
        LinearLayout l = root();
        l.addView(header("Govee lights", back));
        LinearLayout step1 = setupCard(l, "1. Turn on LAN Control (once per light)",
                "In the Govee Home app: open the light → settings (gear) → LAN Control → ON. "
                + "Not every model supports it; if the option is missing, use the cloud API key below instead. "
                + "Phone and lights must be on the same Wi-Fi.");
        Button scan = btn("2. Scan my Wi-Fi for Govee lights", BLUE, onAccent(), 99);
        step1.addView(scan, lp(-1, dp(54), 14));
        LinearLayout results = new LinearLayout(this); results.setOrientation(LinearLayout.VERTICAL);
        step1.addView(results);
        scan.setOnClickListener(v -> {
            scan.setEnabled(false); scan.setText("Scanning…");
            bg(() -> {
                List<JSONObject> found; String err = null;
                try { found = discoverGovee(); }
                catch (Exception e) { found = new ArrayList<>(); err = e.getMessage(); }
                final List<JSONObject> f = found; final String fe = err;
                onUi(() -> {
                    scan.setEnabled(true); scan.setText("Scan again");
                    foundList(results, f, fe != null ? "Scan failed: " + fe
                            : "No Govee lights answered. Check LAN Control is ON for each light, "
                            + "same Wi-Fi (not guest network), then scan again — or add by IP below.");
                });
            });
        });
        LinearLayout manual = setupCard(l, "Add by IP address",
                "If scanning can't see a light, type its IP (Govee Home → light → settings shows it, "
                + "or check your router).");
        EditText ipIn = setupInput("192.168.1.50", false);
        ipIn.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        manual.addView(ipIn, lp(-1, -2, 12));
        Button addIp = btn("Add this IP", CHIP, INK, 99);
        manual.addView(addIp, lp(-1, dp(50), 10));
        addIp.setOnClickListener(v -> {
            String ip = ipIn.getText().toString().trim();
            if (!GoveeProtocol.isIpv4(ip)) { toast("Enter a valid IP like 192.168.1.50"); return; }
            JSONObject o = addLight(newLight("Govee", "Govee light", ip, "", ""));
            toast("Added — tap power to test"); showLight(lights.indexOf(o));
        });
        LinearLayout cloud = setupCard(l, "Cloud control (optional API key)",
                "Works from anywhere and for models without LAN Control. In Govee Home: "
                + "profile → Settings → Apply for API key; Govee emails the key. Paste it here — "
                + "it's stored encrypted on this phone only and sent only to Govee. "
                + "Note: generating a new key invalidates the old one.");
        EditText keyIn = setupInput("Govee API key", true);
        if (!loadSecret("govee_api_key").isEmpty()) keyIn.setHint("API key saved — paste to replace");
        cloud.addView(keyIn, lp(-1, -2, 12));
        Button fetch = btn("Save key & fetch my Govee devices", BLUE, onAccent(), 99);
        cloud.addView(fetch, lp(-1, dp(54), 10));
        LinearLayout cloudResults = new LinearLayout(this);
        cloudResults.setOrientation(LinearLayout.VERTICAL);
        cloud.addView(cloudResults);
        fetch.setOnClickListener(v -> {
            String key = keyIn.getText().toString().trim();
            if (!key.isEmpty()) storeSecret("govee_api_key", key);
            if (loadSecret("govee_api_key").isEmpty()) { toast("Paste your API key first"); return; }
            fetch.setEnabled(false); fetch.setText("Fetching…");
            bg(() -> {
                List<JSONObject> found = new ArrayList<>(); String err = null;
                try {
                    Map<String, String> h = new HashMap<>();
                    h.put("Govee-API-Key", loadSecret("govee_api_key"));
                    HttpRes res = http("GET", GoveeProtocol.CLOUD_BASE
                            + "/router/api/v1/user/devices", null, h);
                    if (res.code >= 400) throw new Exception("Govee said " + res.code
                            + " — check the key");
                    for (GoveeProtocol.CloudDevice d : GoveeProtocol.parseCloudDevices(res.body)) {
                        JSONObject cand = newLight("Govee",
                                d.name.isEmpty() ? "Govee " + d.sku : d.name, "", d.sku, d.deviceId);
                        cand.put("cloudSku", d.sku);
                        cand.put("cloudDeviceId", d.deviceId);
                        cand.put("cloudSegCount", d.segmentCount);
                        cand.put("cloudGradient", d.gradient);
                        if (d.segmentCount > 0) cand.put("segCount", d.segmentCount);
                        found.add(cand);
                    }
                } catch (Exception e) { err = e.getMessage(); }
                final String fe = err;
                onUi(() -> {
                    fetch.setEnabled(true); fetch.setText("Fetch my Govee devices again");
                    foundList(cloudResults, found, fe != null ? "Fetch failed: " + fe
                            : "No devices on that Govee account.");
                });
            });
        });
        setContentView(scroll(l));
    }

    void showGenericLanSetup(String brand) {
        showGenericLanSetup(brand, brand);
    }
    void showGenericLanSetup(String display, String brand) {
        backAction = this::showSmartBrandPicker;
        LinearLayout l = root();
        l.addView(header(display + " lights", this::showSmartBrandPicker));
        String prep = brand.equals("Yeelight")
                ? "In the Yeelight (or Mi Home) app: open the light → settings → LAN Control → ON. "
                + "Without it the light won't answer. Phone and lights on the same Wi-Fi."
                : "No account or setup needed — " + brand + " lights answer on your Wi-Fi. "
                + "Phone and lights must be on the same network (not a guest network).";
        LinearLayout card = setupCard(l, "Scan my Wi-Fi", prep);
        Button scan = btn("Scan for " + brand + " lights", BLUE, onAccent(), 99);
        card.addView(scan, lp(-1, dp(54), 14));
        LinearLayout results = new LinearLayout(this); results.setOrientation(LinearLayout.VERTICAL);
        card.addView(results);
        scan.setOnClickListener(v -> {
            scan.setEnabled(false); scan.setText("Scanning…");
            bg(() -> {
                List<JSONObject> found; String err = null;
                try { found = discoverBroadcast(brand); }
                catch (Exception e) { found = new ArrayList<>(); err = e.getMessage(); }
                final List<JSONObject> f = found; final String fe = err;
                onUi(() -> {
                    scan.setEnabled(true); scan.setText("Scan again");
                    foundList(results, f, fe != null ? "Scan failed: " + fe
                            : "No " + brand + " lights answered. Same Wi-Fi? "
                            + (brand.equals("Yeelight") ? "LAN Control ON? " : "")
                            + "Try again or add by IP below.");
                });
            });
        });
        LinearLayout manual = setupCard(l, "Add by IP address",
                "Type the light's IP from your router or the " + brand + " app.");
        EditText ipIn = setupInput("192.168.1.50", false);
        ipIn.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        manual.addView(ipIn, lp(-1, -2, 12));
        Button addIp = btn("Add this IP", CHIP, INK, 99);
        manual.addView(addIp, lp(-1, dp(50), 10));
        addIp.setOnClickListener(v -> {
            String ip = ipIn.getText().toString().trim();
            if (!GoveeProtocol.isIpv4(ip)) { toast("Enter a valid IP like 192.168.1.50"); return; }
            JSONObject o = addLight(newLight(brand, display + " light", ip, "", ""));
            toast("Added — tap power to test"); showLight(lights.indexOf(o));
        });
        setContentView(scroll(l));
    }


    void showHueSetup() { showHueSetup(this::showSmartBrandPicker); }
    void showHueSetup(Runnable back) {
        backAction = back;
        LinearLayout l = root();
        l.addView(header("Philips Hue", back));
        LinearLayout card = setupCard(l, "Pair with your Hue Bridge",
                "1. Tap Find my Bridge (or type its IP).\n"
                + "2. Press the round link button on top of the Bridge.\n"
                + "3. Within 30 seconds tap Pair — your lights will list below.");
        EditText ipIn = setupInput("Bridge IP, e.g. 192.168.1.20", false);
        ipIn.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        String savedIp = prefs.getString("hue_bridge_ip", "");
        if (!savedIp.isEmpty()) ipIn.setText(savedIp);
        card.addView(ipIn, lp(-1, -2, 12));
        Button find = btn("Find my Bridge", CHIP, INK, 99);
        card.addView(find, lp(-1, dp(50), 10));
        Button pair = btn("I pressed the link button — Pair", BLUE, onAccent(), 99);
        card.addView(pair, lp(-1, dp(54), 10));
        LinearLayout results = new LinearLayout(this); results.setOrientation(LinearLayout.VERTICAL);
        card.addView(results);
        find.setOnClickListener(v -> {
            find.setEnabled(false); find.setText("Searching…");
            bg(() -> {
                String ip = "";
                try {
                    HttpRes res = http("GET", "https://discovery.meethue.com/", null, null);
                    ip = SmartLightProtocol.str(res.body, "internalipaddress");
                } catch (Exception ignored) {}
                final String fip = ip;
                onUi(() -> {
                    find.setEnabled(true); find.setText("Find my Bridge");
                    if (fip.isEmpty()) toast("Bridge not found online — type its IP (Hue app → Settings → Bridge)");
                    else { ipIn.setText(fip); toast("Bridge found at " + fip); }
                });
            });
        });
        pair.setOnClickListener(v -> {
            String ip = ipIn.getText().toString().trim();
            if (!GoveeProtocol.isIpv4(ip)) { toast("Enter the Bridge IP first"); return; }
            pair.setEnabled(false); pair.setText("Pairing…");
            bg(() -> {
                String err = null; List<JSONObject> found = new ArrayList<>();
                try {
                    String user = prefs.getString("hue_user_" + ip, "");
                    if (user.isEmpty()) {
                        HttpRes res = http("POST", "http://" + ip + "/api",
                                SmartLightProtocol.huePairBody(), null);
                        user = SmartLightProtocol.parseHueUsername(res.body);
                        if (user.isEmpty()) throw new Exception(
                                SmartLightProtocol.hueLinkButtonNeeded(res.body)
                                ? "link button not pressed — press it, then tap Pair within 30s"
                                : "Bridge refused pairing (" + res.code + ")");
                        prefs.edit().putString("hue_user_" + ip, user)
                                .putString("hue_bridge_ip", ip).apply();
                    }
                    HttpRes res = http("GET", "http://" + ip + "/api/" + user + "/lights", null, null);
                    JSONObject all = new JSONObject(res.body);
                    Iterator<String> it = all.keys();
                    while (it.hasNext()) {
                        String id = it.next();
                        JSONObject light = all.getJSONObject(id);
                        JSONObject o = newLight("Philips Hue",
                                light.optString("name", "Hue light " + id), ip,
                                light.optString("modelid"), "hue-" + ip + "-" + id);
                        o.put("token", user); o.put("hueId", id);
                        found.add(o);
                    }
                    Collections.sort(found, (a, b) -> a.optString("name").compareTo(b.optString("name")));
                } catch (Exception e) { err = e.getMessage(); }
                final String fe = err;
                onUi(() -> {
                    pair.setEnabled(true); pair.setText("Pair / refresh lights");
                    foundList(results, found, fe != null ? "Pairing failed: " + fe
                            : "Paired, but no lights on this Bridge yet.");
                });
            });
        });
        setContentView(scroll(l));
    }

    void showNanoleafSetup() { showNanoleafSetup(this::showSmartBrandPicker); }
    void showNanoleafSetup(Runnable back) {
        backAction = back;
        LinearLayout l = root();
        l.addView(header("Nanoleaf", back));
        LinearLayout card = setupCard(l, "Pair your Nanoleaf",
                "Works with Wi-Fi Nanoleaf panels/shapes/lines/bulbs (not Thread-only Essentials).\n"
                + "1. Type the controller's IP (Nanoleaf app → device settings, or your router).\n"
                + "2. Hold the controller's power button 5–7 seconds until the LED flashes.\n"
                + "3. Within 30 seconds tap Pair.");
        EditText ipIn = setupInput("Controller IP, e.g. 192.168.1.60", false);
        ipIn.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        card.addView(ipIn, lp(-1, -2, 12));
        Button pair = btn("LED is flashing — Pair", BLUE, onAccent(), 99);
        card.addView(pair, lp(-1, dp(54), 10));
        pair.setOnClickListener(v -> {
            String ip = ipIn.getText().toString().trim();
            if (!GoveeProtocol.isIpv4(ip)) { toast("Enter the controller IP first"); return; }
            pair.setEnabled(false); pair.setText("Pairing…");
            bg(() -> {
                String err = null; JSONObject cand = null;
                try {
                    HttpRes res = http("POST", "http://" + ip + ":"
                            + SmartLightProtocol.NANOLEAF_PORT + "/api/v1/new", "", null);
                    String token = SmartLightProtocol.parseNanoleafToken(res.body);
                    if (token.isEmpty()) throw new Exception(res.code == 403
                            ? "pairing window not open — hold power 5–7s until LED flashes, then tap Pair"
                            : "Nanoleaf refused (" + res.code + ")");
                    cand = newLight("Nanoleaf", "Nanoleaf", ip, "", "nanoleaf-" + ip);
                    cand.put("token", token);
                    // Friendly name from device info.
                    try {
                        HttpRes info = http("GET", "http://" + ip + ":"
                                + SmartLightProtocol.NANOLEAF_PORT + "/api/v1/" + token, null, null);
                        String name = SmartLightProtocol.str(info.body, "name");
                        if (!name.isEmpty()) cand.put("name", name);
                    } catch (Exception ignored) {}
                } catch (Exception e) { err = e.getMessage(); }
                final String fe = err; final JSONObject fc = cand;
                onUi(() -> {
                    pair.setEnabled(true); pair.setText("LED is flashing — Pair");
                    if (fe != null) toast("Pairing failed: " + fe);
                    else {
                        JSONObject o = addLight(fc);
                        toast("Paired " + o.optString("name"));
                        showLight(lights.indexOf(o));
                    }
                });
            });
        });
        setContentView(scroll(l));
    }

    void showRazerSetup() { showRazerSetup(this::showSmartBrandPicker); }
    void showRazerSetup(Runnable back) {
        backAction = back;
        LinearLayout l = root();
        l.addView(header("Razer Chroma", back));
        LinearLayout card = setupCard(l, "Razer lights go through your PC",
                "Razer doesn't offer a phone or cloud API for its lights (Aether lamps, "
                + "Chroma keyboards/mice/strips). The only door is the Chroma SDK REST server "
                + "that Razer Synapse runs on your Windows PC.\n\n"
                + "So Couch Commander talks to your PC on your Wi-Fi, and Synapse lights the gear. "
                + "The PC must be on, Synapse running, and your Razer gear connected to it "
                + "(Aether lamps added in Synapse via Chroma Connect).\n\n"
                + "Heads-up: Razer's server normally only listens on the PC itself. If connecting "
                + "fails, allow port 54235 through Windows Firewall; some setups also need a "
                + "portproxy rule forwarding 54235 to localhost. Without that, no phone app can reach it — "
                + "that's a Razer limitation, not a Couch Commander one.");
        EditText ipIn = setupInput("PC IP, e.g. 192.168.1.30", false);
        ipIn.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        card.addView(ipIn, lp(-1, -2, 12));
        Button connect = btn("Connect to my PC's Chroma SDK", BLUE, onAccent(), 99);
        card.addView(connect, lp(-1, dp(54), 10));
        connect.setOnClickListener(v -> {
            String ip = ipIn.getText().toString().trim();
            if (!GoveeProtocol.isIpv4(ip)) { toast("Enter your PC's IP first"); return; }
            connect.setEnabled(false); connect.setText("Connecting…");
            bg(() -> {
                String err = null;
                try {
                    HttpRes res = http("POST", "http://" + ip + ":"
                            + SmartLightProtocol.RAZER_PORT + "/razer/chromasdk",
                            SmartLightProtocol.razerRegisterBody(), null);
                    String uri = SmartLightProtocol.parseRazerSessionUri(res.body, ip);
                    if (uri.isEmpty()) throw new Exception("no Chroma session — Synapse running?");
                    prefs.edit().putString("razer_uri_" + ip, uri).apply();
                } catch (Exception e) {
                    err = "Couldn't reach Chroma SDK at " + ip + ":54235. PC on? Synapse running? "
                            + "Firewall/portproxy may be needed (see above).";
                }
                final String fe = err;
                onUi(() -> {
                    connect.setEnabled(true); connect.setText("Connect to my PC's Chroma SDK");
                    if (fe != null) toast(fe);
                    else {
                        JSONObject o = addLight(newLight("Razer Chroma",
                                "Razer Chroma (PC)", ip, "", "razer-" + ip));
                        toast("Connected — pick a color");
                        showLight(lights.indexOf(o));
                    }
                });
            });
        });
        setContentView(scroll(l));
    }


    // ---------- segmented / multi-section color ----------
    // Saved fields: segCount, segColors (JSONArray packed RGB), segPanelIds
    // (Nanoleaf), hueV2Id + hueGradientPoints, cloudSegCount/cloudGradient.
    int defaultSegCount(JSONObject r) {
        int stored = r.optInt("segCount", 0);
        if (stored > 0) return stored;
        switch (r.optString("brand")) {
            case "Govee": {
                int known = GoveeProtocol.knownLanSegments(r.optString("sku"));
                if (known > 0) return known;
                int cloud = r.optInt("cloudSegCount", 0);
                return cloud > 0 ? cloud : 15;
            }
            case "LIFX": return 16; // refined by zone query
            case "Nanoleaf": {
                JSONArray ids = r.optJSONArray("segPanelIds");
                return ids != null && ids.length() > 0 ? ids.length() : 9;
            }
            case "Philips Hue": {
                int pts = r.optInt("hueGradientPoints", 0);
                return pts >= 2 ? pts : 5;
            }
            case "WiZ": return 2;
            case "Razer Chroma": return 5;
            default: return 0;
        }
    }
    int[] loadSegColors(JSONObject r, int count) {
        int[] colors = new int[count];
        JSONArray arr = r.optJSONArray("segColors");
        int base = (r.optInt("r", 255) << 16) | (r.optInt("g", 180) << 8) | r.optInt("b", 90);
        for (int i = 0; i < count; i++)
            colors[i] = arr != null && i < arr.length() ? arr.optInt(i, base) & 0xFFFFFF : base;
        return colors;
    }
    void persistSegColors(JSONObject r, int count, int[] colors) {
        try {
            r.put("segCount", count);
            JSONArray arr = new JSONArray();
            for (int c : colors) arr.put(c & 0xFFFFFF);
            r.put("segColors", arr);
            r.put("on", true);
        } catch (Exception ignored) {}
        persistLights();
    }
    void persistSegCount(JSONObject r, int count, int[] colors) {
        try {
            r.put("segCount", count);
            JSONArray arr = new JSONArray();
            for (int c : colors) arr.put(c & 0xFFFFFF);
            r.put("segColors", arr);
        } catch (Exception ignored) {}
        persistLights();
    }
    String segmentNote(JSONObject r, int count) {
        String brand = r.optString("brand"), sku = r.optString("sku");
        switch (brand) {
            case "Govee":
                if (!r.optString("ip").isEmpty() && GoveeProtocol.knownLanSegments(sku) > 0)
                    return sku + " over Wi-Fi: " + count
                            + " sections, sent locally (no cloud key needed). "
                            + "Tap a section, then pick its color.";
                if (!r.optString("ip").isEmpty())
                    return "Sending " + count + " sections over Wi-Fi (LAN). "
                            + "If this model ignores them, "
                            + "add a Govee cloud API key in Add device → Smart light → Govee "
                            + "and sections will go through the cloud instead.";
                return count + " sections go through Govee cloud (segmentedColorRgb). "
                        + "Cloud rate limits apply, so changes take a moment.";
            case "LIFX": return count + " multizone strip/beam zones. Bulbs have one zone — "
                    + "the count updates from the light when it answers.";
            case "Nanoleaf": return count + " sections, one per panel, in layout order. "
                    + "Panel list loads from the controller.";
            case "Philips Hue": return count + " gradient points. Gradient lights only "
                    + "(Play Gradient strip, Signe…). "
                    + "Points are checked on your Bridge; regular bulbs have no sections.";
            case "WiZ": return count + " sections. Dual-zone models only "
                    + "(center + ring, e.g. HALO dual-zone). "
                    + "Regular WiZ bulbs/strips are single-zone and will ignore section picks.";
            case "Razer Chroma": return count + " ChromaLink zones via Synapse on your PC "
                    + "(Aether lamps added through Chroma Connect map to these zones).";
            default: return "";
        }
    }
    void addSegmentSection(LinearLayout l, int idx, TextView status) {
        JSONObject r = lights.get(idx);
        String brand = r.optString("brand");
        if (brand.equals("Yeelight")) {
            setupCard(l, "Sections",
                    "Yeelight lights are single-zone — no per-section colors. "
                    + "Use the color wheel above for the whole light.");
            return;
        }
        final int[] count = {defaultSegCount(r)};
        LinearLayout card = setupCard(l, "Sections", segmentNote(r, count[0]));
        final TextView noteView = (TextView) card.getChildAt(1);
        final int[][] colors = {loadSegColors(r, count[0])};
        final int[] selected = {0};
        LinearLayout bar = new LinearLayout(this); bar.setOrientation(LinearLayout.VERTICAL);
        card.addView(bar, lp(-1, -2, 14));
        TextView selLabel = text("", 14, SUB, false);
        card.addView(selLabel, lp(-1, -2, 8));
        final ColorWheelView segWheel = new ColorWheelView(this);
        segWheel.setContentDescription("Section color wheel");
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(dp(224), dp(224));
        wp.gravity = Gravity.CENTER_HORIZONTAL; wp.topMargin = dp(8);
        card.addView(segWheel, wp);
        LinearLayout presetRow = row(); presetRow.setGravity(Gravity.CENTER);
        int[][] presets = {{255,60,60},{255,140,0},{255,210,60},{60,220,90},
                {40,160,255},{140,80,255},{255,80,180},{255,255,255}};
        card.addView(presetRow, lp(-1, -2, 12));
        LinearLayout gradRow = row(); gradRow.setGravity(Gravity.CENTER);
        card.addView(gradRow, lp(-1, -2, 12));
        LinearLayout countRow = row(); countRow.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(countRow, lp(-1, -2, 12));

        final Runnable[] rebuild = new Runnable[1];
        final Runnable[] rebuildBody = new Runnable[1];
        Compat.StrCallback applySegments = what -> {
            stopTheme();
            final int[] snapshot = colors[0].clone();
            final int n = count[0];
            segmentSend(r, snapshot, err -> {
                if (err == null) {
                    persistSegColors(r, n, snapshot);
                    status.setText(lightSubtitle(r));
                    toast(what);
                } else toast("Sections failed: " + err);
            });
        };
        rebuildBody[0] = () -> {
            if (selected[0] >= count[0]) selected[0] = count[0] - 1;
            if (colors[0].length != count[0]) {
                int[] next = loadSegColors(r, count[0]);
                System.arraycopy(colors[0], 0, next, 0, Math.min(colors[0].length, count[0]));
                colors[0] = next;
            }
            noteView.setText(segmentNote(r, count[0]));
            bar.removeAllViews();
            // Uniform grid: at most five equal tiles per row. Pad a short
            // final row with invisible spacers so its tiles never stretch
            // wider than the rows above (e.g. 15 sections = 3 rows of 5).
            int perRow = Math.min(5, count[0]);
            for (int start = 0; start < count[0]; start += perRow) {
                LinearLayout rowL = row();
                for (int col = 0; col < perRow; col++) {
                    int i = start + col;
                    LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, dp(52), 1);
                    if (col > 0) bp.leftMargin = dp(8);
                    if (i >= count[0]) {
                        View spacer = new View(this);
                        spacer.setVisibility(View.INVISIBLE);
                        spacer.setLayoutParams(bp);
                        rowL.addView(spacer);
                        continue;
                    }
                    final int seg = i;
                    int c = colors[0][i];
                    int tileColor = Color.rgb((c >> 16) & 255, (c >> 8) & 255, c & 255);
                    Button b = btn("", tileColor, Color.WHITE, 14);
                    if (seg == selected[0]) {
                        GradientDrawable g = round(tileColor, 14);
                        g.setStroke(dp(3), INK);
                        b.setBackground(g);
                    }
                    b.setContentDescription("Section " + (i + 1) + " of " + count[0]
                            + (seg == selected[0] ? ", selected" : ""));
                    b.setLayoutParams(bp);
                    b.setOnClickListener(v -> { selected[0] = seg; rebuild[0].run(); });
                    rowL.addView(b);
                }
                bar.addView(rowL, lp(-1, -2, start == 0 ? 0 : 8));
            }
            String segName = brand.equals("WiZ")
                    ? (selected[0] == 0 ? "Center" : "Ring")
                    : brand.equals("Nanoleaf") ? "Panel " + (selected[0] + 1)
                    : "Section " + (selected[0] + 1) + " of " + count[0];
            selLabel.setText(segName + " selected — wheel/presets apply to it");
            int sc = colors[0][selected[0]];
            segWheel.setColor(Color.rgb((sc >> 16) & 255, (sc >> 8) & 255, sc & 255));
            segWheel.setBrightness(1f);
            // count adjust (manual models only)
            countRow.removeAllViews();
            boolean adjustable = brand.equals("Govee") || brand.equals("LIFX");
            if (adjustable) {
                countRow.addView(text("Sections: " + count[0], 15, INK, false));
                Button minus = btn("-", CHIP, INK, 99);
                Button plus = btn("+", CHIP, INK, 99);
                LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(dp(52), dp(44));
                mp.leftMargin = dp(14); minus.setLayoutParams(mp);
                LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(dp(52), dp(44));
                pp.leftMargin = dp(8); plus.setLayoutParams(pp);
                minus.setOnClickListener(v -> {
                    if (count[0] > 2) {
                        count[0]--; rebuild[0].run();
                        persistSegCount(r, count[0], colors[0]);
                    } });
                plus.setOnClickListener(v -> {
                    if (count[0] < 60) {
                        count[0]++; rebuild[0].run();
                        persistSegCount(r, count[0], colors[0]);
                    } });
                countRow.addView(minus); countRow.addView(plus);
                Button all = btn("Apply to all", CHIP, INK, 99);
                all.setTextSize(13);
                all.setSingleLine(true);
                LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(0, dp(44), 1);
                ap.leftMargin = dp(10); all.setLayoutParams(ap);
                all.setOnClickListener(v -> {
                    Arrays.fill(colors[0], colors[0][selected[0]]);
                    rebuild[0].run(); applySegments.accept("All sections set");
                });
                countRow.addView(all);
            } else {
                Button all = btn("Apply selected to all sections", CHIP, INK, 99);
                all.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(44)));
                all.setOnClickListener(v -> {
                    Arrays.fill(colors[0], colors[0][selected[0]]);
                    rebuild[0].run(); applySegments.accept("All sections set");
                });
                countRow.addView(all);
            }
        };
        rebuild[0] = () -> keepScrollDuring(rebuildBody[0]);
        segWheel.setListener(new ColorWheelView.Listener() {
            public void onPreview(int color) {}
            public void onCommit(int color) {
                colors[0][selected[0]] = color & 0xFFFFFF;
                rebuild[0].run();
                applySegments.accept("Section " + (selected[0] + 1) + " set");
            }
            public void onCancel(int color) {}
        });
        for (int[] p : presets) {
            Button sw = btn("", Color.rgb(p[0], p[1], p[2]), Color.WHITE, 99);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(40), dp(40));
            sp.rightMargin = dp(8); sw.setLayoutParams(sp);
            sw.setContentDescription("Preset section color");
            sw.setOnClickListener(v -> {
                colors[0][selected[0]] = (p[0] << 16) | (p[1] << 8) | p[2];
                rebuild[0].run();
                applySegments.accept("Section " + (selected[0] + 1) + " set");
            });
            presetRow.addView(sw);
        }
        for (String name : new String[]{"Rainbow", "Sunset", "Ocean", "Fire"}) {
            Button g = btn(name, CHIP, INK, 99); g.setTextSize(14); g.setPadding(dp(2), dp(6), dp(2), dp(6));
            LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(0, dp(44), 1);
            if (!name.equals("Rainbow")) gp.leftMargin = dp(8);
            g.setLayoutParams(gp);
            g.setOnClickListener(v -> {
                colors[0] = SmartLightProtocol.segmentGradient(name, count[0]);
                rebuild[0].run();
                applySegments.accept(name + " across " + count[0] + " sections");
            });
            gradRow.addView(g);
        }
        segCountRef = count; segColorsRef = colors;
        segRebuildRef = rebuild[0]; segApplyRef = applySegments;
        rebuild[0].run();
        probeSegmentInfo(r, count, colors, rebuild[0], selLabel);
    }
    /** Async capability probes: LIFX zones, Nanoleaf panels, Hue gradient, Govee cloud. */
    void probeSegmentInfo(JSONObject r, int[] count, int[][] colors,
                          Runnable rebuild, TextView selLabel) {
        String brand = r.optString("brand");
        bg(() -> {
            boolean changed = false;
            try {
                switch (brand) {
                    case "LIFX": {
                        byte[] target = SmartLightProtocol.hexToBytes(r.optString("deviceId"));
                        byte[] resp = udpRequestBytes(r.optString("ip"),
                                SmartLightProtocol.LIFX_PORT,
                                SmartLightProtocol.lifxExtendedGetColorZones(target), 2500);
                        int zones = SmartLightProtocol.lifxZoneCount(resp);
                        if (zones == 0) {
                            resp = udpRequestBytes(r.optString("ip"),
                                    SmartLightProtocol.LIFX_PORT,
                                    SmartLightProtocol.lifxGetColorZones(target, 0, 0), 2500);
                            zones = SmartLightProtocol.lifxZoneCount(resp);
                        }
                        if (zones > 0 && zones != count[0]) { count[0] = zones; changed = true; }
                        break; }
                    case "Nanoleaf": {
                        HttpRes res = http("GET", "http://" + r.optString("ip") + ":"
                                + SmartLightProtocol.NANOLEAF_PORT + "/api/v1/"
                                + r.optString("token") + "/layout", null, null);
                        List<Integer> ids = SmartLightProtocol.nanoleafPanelIds(res.body);
                        if (!ids.isEmpty()) {
                            JSONArray arr = new JSONArray();
                            for (int id : ids) arr.put(id);
                            r.put("segPanelIds", arr);
                            if (ids.size() != count[0]) { count[0] = ids.size(); changed = true; }
                            persistLights();
                        }
                        break; }
                    case "Philips Hue": {
                        HttpRes res = hueV2("GET", r, "/clip/v2/resource/light", null);
                        JSONObject root = new JSONObject(res.body);
                        JSONArray data = root.optJSONArray("data");
                        if (data != null) for (int i = 0; i < data.length(); i++) {
                            JSONObject light = data.getJSONObject(i);
                            String idV1 = light.optString("id_v1");
                            JSONObject meta = light.optJSONObject("metadata");
                            boolean match = idV1.equals("/lights/" + r.optString("hueId"))
                                    || (meta != null && meta.optString("name")
                                            .equals(r.optString("name")));
                            if (!match) continue;
                            r.put("hueV2Id", light.optString("id"));
                            JSONObject grad = light.optJSONObject("gradient");
                            int pts = grad != null ? grad.optInt("points_capable", 0) : 0;
                            r.put("hueGradientPoints", pts);
                            if (pts >= 2 && pts != count[0]) { count[0] = pts; changed = true; }
                            persistLights();
                            break;
                        }
                        break; }
                    case "Govee": {
                        String key = loadSecret("govee_api_key");
                        if (!key.isEmpty() && r.optInt("cloudSegCount", 0) == 0) {
                            Map<String, String> h = new HashMap<>();
                            h.put("Govee-API-Key", key);
                            HttpRes res = http("GET", GoveeProtocol.CLOUD_BASE
                                    + "/router/api/v1/user/devices", null, h);
                            for (GoveeProtocol.CloudDevice d
                                    : GoveeProtocol.parseCloudDevices(res.body)) {
                                boolean match = d.deviceId.equalsIgnoreCase(r.optString("deviceId"))
                                        || (d.sku.equals(r.optString("sku"))
                                                && d.name.equals(r.optString("name")));
                                if (!match) continue;
                                r.put("cloudSku", d.sku);
                                r.put("cloudDeviceId", d.deviceId);
                                r.put("cloudSegCount", d.segmentCount);
                                r.put("cloudGradient", d.gradient);
                                persistLights();
                                break;
                            }
                        }
                        break; }
                    default: break;
                }
            } catch (Exception ignored) {}
            final boolean fc = changed;
            if (fc) onUi(rebuild);
        });
    }
    void segmentSend(JSONObject r, int[] colors, Compat.StrCallback cb) {
        bg(() -> {
            String err = null;
            try { segmentSendBlocking(r, colors); }
            catch (Exception e) { err = e.getMessage() == null ? "unreachable" : e.getMessage(); }
            final String fe = err;
            onUi(() -> cb.accept(fe));
        });
    }
    void segmentSendBlocking(JSONObject r, int[] colors) throws Exception {
        String brand = r.optString("brand"), ip = r.optString("ip");
        int bri = Math.max(1, r.optInt("brightness", 100));
        switch (brand) {
            case "Govee": goveeSegmentSend(r, colors); break;
            case "WiZ":
                for (int i = 0; i < Math.min(2, colors.length); i++) {
                    int c = colors[i];
                    udpSend(ip, SmartLightProtocol.WIZ_PORT, SmartLightProtocol.wizZoneColor(
                            i + 1, (c >> 16) & 255, (c >> 8) & 255, c & 255, bri)
                            .getBytes(StandardCharsets.UTF_8));
                    Thread.sleep(60);
                }
                break;
            case "LIFX": {
                byte[] target = SmartLightProtocol.hexToBytes(r.optString("deviceId"));
                udpSend(ip, SmartLightProtocol.LIFX_PORT,
                        SmartLightProtocol.lifxPower(target, true));
                // Group contiguous same-color zones; buffer then apply on last.
                int start = 0;
                for (int i = 1; i <= colors.length; i++) {
                    if (i == colors.length || colors[i] != colors[start]) {
                        udpSend(ip, SmartLightProtocol.LIFX_PORT,
                                SmartLightProtocol.lifxSetColorZones(target, start, i - 1,
                                        colors[start], bri, i == colors.length));
                        start = i;
                        Thread.sleep(30);
                    }
                }
                break; }
            case "Nanoleaf": {
                JSONArray arr = r.optJSONArray("segPanelIds");
                if (arr == null || arr.length() == 0) {
                    HttpRes layout = http("GET", "http://" + ip + ":"
                            + SmartLightProtocol.NANOLEAF_PORT + "/api/v1/"
                            + r.optString("token") + "/layout", null, null);
                    List<Integer> ids = SmartLightProtocol.nanoleafPanelIds(layout.body);
                    if (ids.isEmpty()) throw new Exception("no panels found — check pairing/IP");
                    arr = new JSONArray();
                    for (int id : ids) arr.put(id);
                    r.put("segPanelIds", arr); persistLights();
                }
                List<Integer> ids = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) ids.add(arr.optInt(i));
                int[] full = new int[ids.size()];
                for (int i = 0; i < full.length; i++)
                    full[i] = colors[Math.min(i, colors.length - 1)];
                HttpRes res = http("PUT", "http://" + ip + ":"
                        + SmartLightProtocol.NANOLEAF_PORT + "/api/v1/"
                        + r.optString("token") + "/effects",
                        SmartLightProtocol.nanoleafStaticPanels(ids, full), null);
                if (res.code >= 400) throw new Exception("Nanoleaf rejected panels (" + res.code + ")");
                http("PUT", "http://" + ip + ":" + SmartLightProtocol.NANOLEAF_PORT
                        + "/api/v1/" + r.optString("token") + "/state",
                        SmartLightProtocol.nanoleafPower(true), null);
                break; }
            case "Philips Hue": {
                if (r.optString("hueV2Id").isEmpty())
                    throw new Exception("gradient check hasn't found this light on the Bridge yet — "
                            + "reopen this screen, or it's not a gradient model");
                if (r.optInt("hueGradientPoints", 0) < 2)
                    throw new Exception("this Hue light has no gradient sections");
                int pts = Math.min(colors.length, r.optInt("hueGradientPoints", colors.length));
                int[] points = Arrays.copyOf(colors, pts);
                HttpRes res = hueV2("PUT", r,
                        "/clip/v2/resource/light/" + r.optString("hueV2Id"),
                        SmartLightProtocol.hueGradientBody(points, bri));
                if (res.code >= 400 || res.body.contains("\"errors\":[{"))
                    throw new Exception("Hue Bridge rejected gradient (" + res.code + ")");
                break; }
            case "Razer Chroma": {
                String uri = razerSession(r);
                HttpRes res = http("PUT", uri + "/chromalink",
                        SmartLightProtocol.razerCustom(colors), null);
                if (res.code >= 400)
                    throw new Exception("Chroma rejected zones — Synapse running?");
                break; }
            default: throw new Exception(brand + " has no section control");
        }
    }
    void goveeSegmentSend(JSONObject r, int[] colors) throws Exception {
        String ip = r.optString("ip"), sku = r.optString("sku");
        boolean knownRazer = GoveeProtocol.knownLanSegments(sku) > 0;
        String key = loadSecret("govee_api_key");
        boolean cloudKnown = r.optInt("cloudSegCount", 0) > 0
                || !r.optString("cloudDeviceId").isEmpty();
        // Prefer LAN for known razer-streaming models (H619A) — no key needed.
        // Cloud when no IP, or cloud capability known and LAN model unknown.
        if (!ip.isEmpty() && (knownRazer || key.isEmpty() || !cloudKnown)) {
            udpSend(ip, GoveeProtocol.LAN_CONTROL_PORT,
                    GoveeProtocol.lanTurn(true).getBytes(StandardCharsets.UTF_8));
            Thread.sleep(120);
            if (knownRazer) {
                udpSend(ip, GoveeProtocol.LAN_CONTROL_PORT,
                        GoveeProtocol.lanRazerEnable().getBytes(StandardCharsets.UTF_8));
                Thread.sleep(80);
                // Send frame twice: UDP, no ack.
                for (int i = 0; i < 2; i++) {
                    udpSend(ip, GoveeProtocol.LAN_CONTROL_PORT,
                            GoveeProtocol.lanRazerFrame(colors).getBytes(StandardCharsets.UTF_8));
                    Thread.sleep(80);
                }
            } else {
                udpSend(ip, GoveeProtocol.LAN_CONTROL_PORT,
                        GoveeProtocol.lanPtRealSegments(colors).getBytes(StandardCharsets.UTF_8));
            }
            return;
        }
        if (key.isEmpty())
            throw new Exception("add a Govee cloud API key (Add device → Smart light → Govee) "
                    + "or reconnect this light over Wi-Fi");
        String cloudSku = r.optString("cloudSku").isEmpty() ? sku : r.optString("cloudSku");
        String cloudDev = r.optString("cloudDeviceId").isEmpty()
                ? r.optString("deviceId") : r.optString("cloudDeviceId");
        if (cloudSku.isEmpty() || cloudDev.isEmpty())
            throw new Exception("cloud device not matched yet — fetch devices in Govee setup");
        goveeCloudControl(r, GoveeProtocol.cloudPower(cloudSku, cloudDev, true,
                String.valueOf(System.currentTimeMillis())));
        if (r.optBoolean("cloudGradient"))
            goveeCloudControl(r, GoveeProtocol.cloudGradientToggle(cloudSku, cloudDev, true,
                    String.valueOf(System.currentTimeMillis())));
        // Group segments by color; cap group size at cloud segment count if known.
        Map<Integer, List<Integer>> byColor = new LinkedHashMap<>();
        for (int i = 0; i < colors.length; i++) {
            List<Integer> bucket = byColor.get(colors[i] & 0xFFFFFF);
            if (bucket == null) { bucket = new ArrayList<>(); byColor.put(colors[i] & 0xFFFFFF, bucket); }
            bucket.add(i);
        }
        for (Map.Entry<Integer, List<Integer>> e : byColor.entrySet()) {
            List<Integer> segs = e.getValue();
            for (int s = 0; s < segs.size(); s += 15) {
                List<Integer> chunk = segs.subList(s, Math.min(segs.size(), s + 15));
                int[] segArr = new int[chunk.size()];
                for (int i = 0; i < chunk.size(); i++) segArr[i] = chunk.get(i);
                goveeCloudControl(r, GoveeProtocol.cloudSegment(cloudSku, cloudDev, segArr,
                        e.getKey(), String.valueOf(System.currentTimeMillis())));
            }
        }
    }
    void goveeCloudControl(JSONObject r, String body) throws Exception {
        String key = loadSecret("govee_api_key");
        if (key.isEmpty()) throw new Exception("no Govee API key saved");
        String dev = r.optString("cloudDeviceId").isEmpty()
                ? r.optString("deviceId") : r.optString("cloudDeviceId");
        synchronized (cloudLastCmd) {
            long wait = 1100 - (System.currentTimeMillis() - Compat.getOrDefault(cloudLastCmd, dev, 0L));
            if (wait > 0) Thread.sleep(wait);
            cloudLastCmd.put(dev, System.currentTimeMillis());
        }
        Map<String, String> h = new HashMap<>(); h.put("Govee-API-Key", key);
        HttpRes res = http("POST", GoveeProtocol.CLOUD_BASE
                + "/router/api/v1/device/control", body, h);
        if (res.code == 429) throw new Exception("Govee cloud rate limit — wait a moment");
        if (res.code >= 400) throw new Exception("Govee cloud error " + res.code);
    }
    String razerSession(JSONObject r) throws Exception {
        String pcIp = r.optString("ip");
        String uri = prefs.getString("razer_uri_" + pcIp, "");
        if (uri.isEmpty() || !razerHeartbeat(uri)) {
            HttpRes res = http("POST", "http://" + pcIp + ":" + SmartLightProtocol.RAZER_PORT
                    + "/razer/chromasdk", SmartLightProtocol.razerRegisterBody(), null);
            uri = SmartLightProtocol.parseRazerSessionUri(res.body, pcIp);
            if (uri.isEmpty())
                throw new Exception("Chroma SDK not reachable — is Synapse running on the PC?");
            prefs.edit().putString("razer_uri_" + pcIp, uri).apply();
        }
        return uri;
    }
    /** Hue CLIP v2 is HTTPS with a Bridge cert (Signify CA / self-signed) for an
     *  IP host; trust it only for this local Bridge address. */
    HttpRes hueV2(String method, JSONObject r, String path, String body) throws Exception {
        javax.net.ssl.TrustManager[] trustAll = {new javax.net.ssl.X509TrustManager() {
            public void checkClientTrusted(java.security.cert.X509Certificate[] c, String a) {}
            public void checkServerTrusted(java.security.cert.X509Certificate[] c, String a) {}
            public java.security.cert.X509Certificate[] getAcceptedIssuers() {
                return new java.security.cert.X509Certificate[0];
            }
        }};
        javax.net.ssl.SSLContext ctx = javax.net.ssl.SSLContext.getInstance("TLS");
        ctx.init(null, trustAll, new java.security.SecureRandom());
        javax.net.ssl.HttpsURLConnection conn = (javax.net.ssl.HttpsURLConnection)
                new URL("https://" + r.optString("ip") + path).openConnection();
        if (Compat.isLocalLanHost(r.optString("ip"))) {
            conn.setSSLSocketFactory(Compat.tls12Factory(ctx.getSocketFactory()));
            conn.setHostnameVerifier((host, session) -> host != null && host.equals(r.optString("ip")));
        } else {
            conn.setSSLSocketFactory(Compat.tls12DefaultFactory());
        }
        conn.setRequestMethod(method);
        conn.setConnectTimeout(6000); conn.setReadTimeout(8000);
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("hue-application-key", r.optString("token"));
        if (body != null) {
            conn.setDoOutput(true);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.getBytes(StandardCharsets.UTF_8));
            }
        }
        HttpRes res = new HttpRes();
        res.code = conn.getResponseCode();
        InputStream in = res.code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        if (in != null) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            res.body = new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
        conn.disconnect();
        return res;
    }



    // ---------- scenes & themes ----------
    // Govee Share Space has no public API/feed: shared DIY effects can't be
    // browsed outside Govee Home, and favorited ones may not appear in the
    // developer API. Workarounds here: curated themes rendered as segment
    // colors (LAN-fast on H619A), locally saved custom themes, shareable
    // CC-THEME1 codes, plus real Govee cloud dynamic/DIY scenes when an
    // API key is saved (DIY = scenes created/saved in Govee Home).
    List<ThemeProtocol.Theme> loadCustomThemes() {
        List<ThemeProtocol.Theme> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString("custom_themes", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                JSONArray cols = o.optJSONArray("colors");
                if (cols == null || cols.length() == 0) continue;
                ThemeProtocol.Theme t = new ThemeProtocol.Theme();
                t.name = o.optString("name", "My theme");
                t.anim = o.optString("anim", "static");
                t.palette = new int[cols.length()];
                for (int k = 0; k < cols.length(); k++) t.palette[k] = cols.optInt(k) & 0xFFFFFF;
                out.add(t);
            }
        } catch (Exception ignored) {}
        return out;
    }
    void saveCustomThemes(List<ThemeProtocol.Theme> themes) {
        try {
            JSONArray arr = new JSONArray();
            for (ThemeProtocol.Theme t : themes) {
                JSONObject o = new JSONObject();
                o.put("name", t.name); o.put("anim", t.anim);
                JSONArray cols = new JSONArray();
                for (int c : t.palette) cols.put(c & 0xFFFFFF);
                o.put("colors", cols); arr.put(o);
            }
            prefs.edit().putString("custom_themes", arr.toString()).apply();
        } catch (Exception ignored) {}
    }
    void copyThemeCode(ThemeProtocol.Theme t) {
        android.content.ClipboardManager cm = (android.content.ClipboardManager)
                getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText(
                "Couch Commander theme", ThemeProtocol.encode(t)));
        toast("Theme code copied — paste it to anyone with Couch Commander");
    }
    /** Fast frame path for animation; falls back to full segment send. */
    void themeFrameSend(JSONObject r, int[] colors, boolean first) throws Exception {
        String ip = r.optString("ip");
        if (r.optString("brand").equals("Govee") && !ip.isEmpty()
                && GoveeProtocol.knownLanSegments(r.optString("sku")) > 0) {
            if (first) {
                udpSend(ip, GoveeProtocol.LAN_CONTROL_PORT,
                        GoveeProtocol.lanTurn(true).getBytes(StandardCharsets.UTF_8));
                Thread.sleep(100);
                udpSend(ip, GoveeProtocol.LAN_CONTROL_PORT,
                        GoveeProtocol.lanRazerEnable().getBytes(StandardCharsets.UTF_8));
                Thread.sleep(60);
            }
            udpSend(ip, GoveeProtocol.LAN_CONTROL_PORT,
                    GoveeProtocol.lanRazerFrame(colors).getBytes(StandardCharsets.UTF_8));
            return;
        }
        segmentSendBlocking(r, colors);
    }
    void applyTheme(JSONObject r, ThemeProtocol.Theme theme, TextView status,
                    TextView animLabel) {
        if (segCountRef == null || segColorsRef == null) return;
        int count = segCountRef[0];
        boolean animated = ThemeProtocol.isAnimated(theme);
        int[] first = ThemeProtocol.frame(theme, count, 0);
        segColorsRef[0] = first.clone();
        if (segRebuildRef != null) segRebuildRef.run();
        persistSegColors(r, count, first);
        stopTheme(); // replace whatever was playing, incl. its keepalive
        // Govee over LAN: the foreground keepalive service owns the
        // stream. Segment themes ride Razer/DreamView streaming, which
        // the light exits ~a minute after frames stop (reverting to
        // the old color) -- so frames must keep going out even when
        // the user leaves this screen or locks the phone. Static
        // themes re-send on the keepalive cadence; animated keep
        // ticking. Stop from the notification, the Stop button, or by
        // changing the light.
        if (r.optString("brand").equals("Govee") && !r.optString("ip").isEmpty()) {
            themeAnimName = theme.name;
            if (Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                            != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                try {
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1042);
                } catch (Throwable ignored) {}
            }
            boolean started = ThemeKeepAliveService.start(this,
                    r.optString("ip"), r.optString("sku"),
                    r.optString("name"), theme, count);
            if (started) {
                if (animLabel != null) animLabel.setText("Playing " + theme.name
                        + " — it stays on until you tap Stop, pick a color, "
                        + "or turn the light off. You can leave this screen.");
                toast(theme.name + (animated ? " playing" : " applied")
                        + " — stays on");
                status.setText(lightSubtitle(r));
                return;
            }
            // Android refused the foreground service: fall through to
            // the in-app theme thread below instead of crashing or
            // claiming it will stay on.
        }
        boolean cloudOnly = r.optString("brand").equals("Govee")
                && r.optString("ip").isEmpty();
        final int token = ++themeAnimToken;
        themeAnimName = theme.name;
        if (animLabel != null) animLabel.setText("Playing " + theme.name
                + (cloudOnly ? " (cloud — slow, rate-limited)" : "")
                + " — tap Stop or pick a color to end it. "
                + "You can leave this screen.");
        toast(theme.name + (animated ? " playing" : " applied") + " — stays on");
        bg(() -> {
            int tick = 0;
            try {
                while (token == themeAnimToken) {
                    int[] frame = ThemeProtocol.frame(theme, count, tick);
                    themeFrameSend(r, frame, tick == 0);
                    if (tick % 4 == 0) {
                        final int[] snap = frame.clone();
                        onUi(() -> {
                            if (token != themeAnimToken) return;
                            if (segColorsRef != null) segColorsRef[0] = snap;
                            if (segRebuildRef != null) segRebuildRef.run();
                        });
                    }
                    tick++;
                    // Static themes keep re-sending too: several
                    // segment modes time out and revert if frames stop.
                    Thread.sleep(ThemeProtocol.keepAliveIntervalMs(
                            animated, cloudOnly));
                }
            } catch (Exception e) {
                if (token == themeAnimToken) onUi(() ->
                        toast("Theme stopped: " + e.getMessage()));
            }
        });
        status.setText(lightSubtitle(r));
    }
    void addThemeSection(LinearLayout l, int idx, TextView status) {
        JSONObject r = lights.get(idx);
        String brand = r.optString("brand");
        if (brand.equals("Yeelight")) return; // single-zone, noted in Sections
        String note = brand.equals("Govee")
                ? "Govee's Share Space (user-shared effects) has no public API, so it "
                + "can't be browsed here — favorite a shared effect in Govee Home and it "
                + "may show under \"My Govee scenes\" below. Built-in themes run right "
                + "here over your Wi-Fi; save your own and share them as theme codes."
                : "Built-in themes run as section colors on this light. Save your own "
                + "and share them as theme codes.";
        LinearLayout card = setupCard(l, "Scenes & themes", note);
        TextView animLabel = text("", 14, SUB, false);
        card.addView(animLabel, lp(-1, -2, 10));
        Button stop = btn("Stop animation", CHIP, INK, 99);
        stop.setOnClickListener(v -> {
            stopTheme(); animLabel.setText("");
            toast("Theme stopped — sections stay as they are");
        });
        card.addView(stop, lp(-1, dp(46), 4));

        card.addView(text("Built-in themes (long-press to copy share code)",
                15, INK, true), lp(-1, -2, 16));
        List<ThemeProtocol.Theme> builtins = ThemeProtocol.builtins();
        for (int i = 0; i < builtins.size(); i += 2) {
            LinearLayout rowL = row();
            for (int j = i; j < Math.min(i + 2, builtins.size()); j++) {
                final ThemeProtocol.Theme t = builtins.get(j);
                Button b = btn(t.name, CHIP, INK, 16);
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, dp(52), 1);
                if (j > i) bp.leftMargin = dp(8);
                b.setLayoutParams(bp);
                b.setOnClickListener(v -> applyTheme(r, t, status, animLabel));
                b.setOnLongClickListener(v -> { copyThemeCode(t); return true; });
                rowL.addView(b);
            }
            card.addView(rowL, lp(-1, -2, 8));
        }

        card.addView(text("My themes", 15, INK, true), lp(-1, -2, 16));
        LinearLayout mine = new LinearLayout(this);
        mine.setOrientation(LinearLayout.VERTICAL);
        card.addView(mine, lp(-1, -2, 4));
        final Runnable[] rebuildMine = new Runnable[1];
        final Runnable[] rebuildMineBody = new Runnable[1];
        rebuildMineBody[0] = () -> {
            mine.removeAllViews();
            List<ThemeProtocol.Theme> custom = loadCustomThemes();
            if (custom.isEmpty()) {
                mine.addView(text("None yet — set section colors above, then save them "
                        + "as a theme, or import a code someone shared.",
                        14, SUB, false), lp(-1, -2, 6));
            }
            for (int i = 0; i < custom.size(); i += 2) {
                LinearLayout rowL = row();
                for (int j = i; j < Math.min(i + 2, custom.size()); j++) {
                    final ThemeProtocol.Theme t = custom.get(j);
                    final int ti = j;
                    Button b = btn(t.name, TINT, INK, 16);
                    LinearLayout.LayoutParams bp =
                            new LinearLayout.LayoutParams(0, dp(52), 1);
                    if (j > i) bp.leftMargin = dp(8);
                    b.setLayoutParams(bp);
                    b.setOnClickListener(v -> applyTheme(r, t, status, animLabel));
                    b.setOnLongClickListener(v -> {
                        themedDialog().setTitle(t.name)
                                .setItems(new String[]{"Copy share code", "Delete theme"},
                                        (d, which) -> {
                                            if (which == 0) copyThemeCode(t);
                                            else {
                                                List<ThemeProtocol.Theme> all =
                                                        loadCustomThemes();
                                                if (ti < all.size()) all.remove(ti);
                                                saveCustomThemes(all);
                                                rebuildMine[0].run();
                                                toast("Deleted " + t.name);
                                            }
                                        }).show();
                        return true;
                    });
                    rowL.addView(b);
                }
                mine.addView(rowL, lp(-1, -2, 8));
            }
        };
        rebuildMine[0] = () -> keepScrollDuring(rebuildMineBody[0]);
        rebuildMine[0].run();

        LinearLayout saveRow = row();
        Button save = btn("Save current sections as theme", CHIP, INK, 99);
        save.setLayoutParams(new LinearLayout.LayoutParams(0, dp(50), 1));
        save.setOnClickListener(v -> {
            if (segColorsRef == null) return;
            EditText nameIn = setupInput("Theme name", false);
            String[] anims = {"static", "flow", "chase", "pulse", "twinkle", "alternate"};
            final int[] pick = {0};
            LinearLayout wrap = new LinearLayout(this);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setPadding(dp(20), dp(8), dp(20), 0);
            wrap.addView(nameIn);
            wrap.addView(text("Animation (uses your section colors as the palette)",
                    14, SUB, false), lp(-1, -2, 12));
            themedDialog().setTitle("Save theme").setView(wrap)
                    .setSingleChoiceItems(
                            new String[]{"Static", "Flow", "Chase", "Pulse", "Twinkle",
                                    "Alternate"}, 0, (d, which) -> pick[0] = which)
                    .setPositiveButton("Save", (d, which) -> {
                        ThemeProtocol.Theme t = new ThemeProtocol.Theme();
                        String n = nameIn.getText().toString().trim();
                        t.name = n.isEmpty() ? "My theme" : n;
                        t.anim = anims[pick[0]];
                        t.palette = segColorsRef[0].clone();
                        List<ThemeProtocol.Theme> all = loadCustomThemes();
                        all.add(t); saveCustomThemes(all);
                        rebuildMine[0].run();
                        toast("Saved " + t.name + " — long-press it to copy a share code");
                    })
                    .setNegativeButton("Cancel", null).show();
        });
        saveRow.addView(save);
        Button imp = btn("Import code", CHIP, INK, 99);
        LinearLayout.LayoutParams ip2 = new LinearLayout.LayoutParams(0, dp(50), 1);
        ip2.leftMargin = dp(8); imp.setLayoutParams(ip2);
        imp.setOnClickListener(v -> {
            EditText codeIn = setupInput("Paste CC-THEME1:… code", false);
            codeIn.setSingleLine(false);
            LinearLayout wrap = new LinearLayout(this);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setPadding(dp(20), dp(8), dp(20), 0);
            wrap.addView(codeIn);
            themedDialog().setTitle("Import theme code").setView(wrap)
                    .setPositiveButton("Import", (d, which) -> {
                        ThemeProtocol.Theme t = ThemeProtocol.decode(
                                codeIn.getText().toString());
                        if (t == null) { toast("That doesn't look like a theme code"); return; }
                        List<ThemeProtocol.Theme> all = loadCustomThemes();
                        all.add(t); saveCustomThemes(all);
                        rebuildMine[0].run();
                        toast("Imported " + t.name);
                    })
                    .setNegativeButton("Cancel", null).show();
        });
        saveRow.addView(imp);
        card.addView(saveRow, lp(-1, -2, 12));

        if (!brand.equals("Govee")) return;
        card.addView(text("My Govee scenes (cloud)", 15, INK, true), lp(-1, -2, 18));
        boolean hasKey = !loadSecret("govee_api_key").isEmpty();
        TextView sceneNote = text(hasKey
                ? "Your Govee built-in dynamic scenes + DIY scenes saved in Govee Home. "
                + "Share Space favorites only appear if Govee exposes them as DIY."
                : "Add a Govee cloud API key (Add device → Smart light → Govee) to load "
                + "your Govee dynamic + DIY scenes here. Built-in themes above need no key.",
                14, SUB, false);
        card.addView(sceneNote, lp(-1, -2, 6));
        LinearLayout sceneList = new LinearLayout(this);
        sceneList.setOrientation(LinearLayout.VERTICAL);
        Button load = btn("Load my Govee scenes", BLUE, onAccent(), 99);
        load.setEnabled(hasKey);
        load.setOnClickListener(v -> {
            load.setEnabled(false); load.setText("Loading scenes…");
            bg(() -> {
                List<GoveeProtocol.CloudScene> scenes = new ArrayList<>();
                String err = null;
                try {
                    String key = loadSecret("govee_api_key");
                    String cloudSku = r.optString("cloudSku");
                    String cloudDev = r.optString("cloudDeviceId");
                    Map<String, String> h = new HashMap<>();
                    h.put("Govee-API-Key", key);
                    if (cloudDev.isEmpty()) {
                        HttpRes res = http("GET", GoveeProtocol.CLOUD_BASE
                                + "/router/api/v1/user/devices", null, h);
                        if (res.code >= 400) throw new Exception("Govee said " + res.code);
                        List<GoveeProtocol.CloudDevice> devs =
                                GoveeProtocol.parseCloudDevices(res.body);
                        GoveeProtocol.CloudDevice match = null;
                        int skuMatches = 0;
                        for (GoveeProtocol.CloudDevice d : devs) {
                            if (d.deviceId.equalsIgnoreCase(r.optString("deviceId"))
                                    || (d.sku.equals(r.optString("sku"))
                                            && d.name.equals(r.optString("name"))))
                                match = d;
                            if (d.sku.equals(r.optString("sku"))) skuMatches++;
                        }
                        if (match == null && skuMatches == 1)
                            for (GoveeProtocol.CloudDevice d : devs)
                                if (d.sku.equals(r.optString("sku"))) match = d;
                        if (match == null) throw new Exception(
                                "couldn't match this light on your Govee account");
                        cloudSku = match.sku; cloudDev = match.deviceId;
                        r.put("cloudSku", cloudSku); r.put("cloudDeviceId", cloudDev);
                        persistLights();
                    }
                    String req = String.valueOf(System.currentTimeMillis());
                    HttpRes dyn = http("POST", GoveeProtocol.CLOUD_BASE
                            + "/router/api/v1/device/scenes",
                            GoveeProtocol.cloudScenesRequest(cloudSku, cloudDev, req), h);
                    if (dyn.code >= 400) throw new Exception("scenes: Govee said " + dyn.code);
                    scenes.addAll(GoveeProtocol.parseCloudScenes(dyn.body, false));
                    HttpRes diy = http("POST", GoveeProtocol.CLOUD_BASE
                            + "/router/api/v1/device/diy-scenes",
                            GoveeProtocol.cloudScenesRequest(cloudSku, cloudDev, req), h);
                    if (diy.code < 400)
                        scenes.addAll(GoveeProtocol.parseCloudScenes(diy.body, true));
                } catch (Exception e) { err = e.getMessage(); }
                final String fe = err;
                onUi(() -> {
                    load.setEnabled(true); load.setText("Reload my Govee scenes");
                    sceneList.removeAllViews();
                    if (fe != null) {
                        sceneList.addView(text("Couldn't load scenes: " + fe,
                                14, SUB, false), lp(-1, -2, 8));
                        return;
                    }
                    if (scenes.isEmpty()) {
                        sceneList.addView(text("Govee returned no scenes for this light.",
                                14, SUB, false), lp(-1, -2, 8));
                        return;
                    }
                    String lastInstance = "";
                    for (int i = 0; i < scenes.size(); i++) {
                        GoveeProtocol.CloudScene sc = scenes.get(i);
                        if (!sc.instance.equals(lastInstance)) {
                            lastInstance = sc.instance;
                            sceneList.addView(text(sc.instance.equals("diyScene")
                                    ? "DIY scenes (yours, from Govee Home)"
                                    : "Govee dynamic scenes", 14, SUB, true),
                                    lp(-1, -2, 12));
                        }
                        Button b = btn(sc.name, CHIP, INK, 16);
                        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                        b.setOnClickListener(v2 -> {
                            stopTheme();
                            animLabel.setText("");
                            toast("Applying " + sc.name + "…");
                            bg(() -> {
                                String e2 = null;
                                try {
                                    String cs = r.optString("cloudSku").isEmpty()
                                            ? r.optString("sku") : r.optString("cloudSku");
                                    String cd = r.optString("cloudDeviceId").isEmpty()
                                            ? r.optString("deviceId")
                                            : r.optString("cloudDeviceId");
                                    goveeCloudControl(r, GoveeProtocol.cloudPower(cs, cd,
                                            true, String.valueOf(
                                                    System.currentTimeMillis())));
                                    goveeCloudControl(r, GoveeProtocol.cloudSceneControl(
                                            cs, cd, sc, String.valueOf(
                                                    System.currentTimeMillis())));
                                    r.put("on", true); persistLights();
                                } catch (Exception ex) { e2 = ex.getMessage(); }
                                final String fe2 = e2;
                                onUi(() -> toast(fe2 == null
                                        ? sc.name + " applied"
                                        : "Scene failed: " + fe2));
                            });
                        });
                        sceneList.addView(b, lp(-1, dp(50), 6));
                    }
                });
            });
        });
        card.addView(load, lp(-1, dp(52), 10));
        card.addView(sceneList, lp(-1, -2, 4));
    }

    // ---------- unified light control ----------
    void showLight(int idx) {
        if (idx < 0 || idx >= lights.size()) { showHome(); return; }
        final int token = ++screenToken;
        backAction = this::showHome;
        JSONObject r = lights.get(idx);
        LinearLayout l = root();
        LinearLayout head = row(); head.setGravity(Gravity.CENTER_VERTICAL);
        IconView back = new IconView(this, "back", INK, Color.TRANSPARENT, 99, null);
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        back.setContentDescription("Back");
        back.setOnClickListener(v -> { pendingNavDir = AnimProtocol.DIR_BACK; showHome(); });
        head.addView(back);
        TextView title = fitTitle(r.optString("name"), 26, INK);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        title.setOnClickListener(v -> renameLight(idx, keepingScroll(() -> showLight(idx))));
        head.addView(title);
        IconView pencil = new IconView(this, "pencil", accentInk(), Color.TRANSPARENT, 99, null);
        pencil.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        pencil.setContentDescription("Rename light");
        pencil.setOnClickListener(v -> renameLight(idx, keepingScroll(() -> showLight(idx))));
        head.addView(pencil);
        l.addView(head);
        TextView status = text(lightSubtitle(r), 14, SUB, false);
        l.addView(status, lp(-1, -2, 4));

        // Power + brightness
        LinearLayout card = setupCard(l, "Power & brightness", null);
        Button powerBtn = btn(r.optBoolean("on") ? "Turn off" : "Turn on",
                r.optBoolean("on") ? RED : BLUE, Color.WHITE, 99);
        powerBtn.setTextSize(18);
        card.addView(powerBtn, lp(-1, dp(58), 4));
        LinearLayout briRow = row(); briRow.setGravity(Gravity.CENTER_VERTICAL);
        briRow.addView(text("Brightness", 15, INK, false));
        SeekBar bri = new SeekBar(this); bri.setMax(100);
        bri.setProgress(Math.max(1, r.optInt("brightness", 100)));
tintSeek(bri, BLUE, BLUE);
        bri.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        briRow.addView(bri);
        TextView briPct = text(bri.getProgress() + "%", 14, SUB, false);
        briPct.setMinWidth(dp(46)); briPct.setGravity(Gravity.END);
        briRow.addView(briPct);
        card.addView(briRow, lp(-1, -2, 12));

        // Color wheel (same component as accent picker)
        LinearLayout colorCard = setupCard(l, "Color",
                "Drag on the wheel — color applies when you lift your finger.");
        final ColorWheelView wheel = new ColorWheelView(this);
        int cur = Color.rgb(r.optInt("r", 255), r.optInt("g", 180), r.optInt("b", 90));
        wheel.setColor(cur); wheel.setBrightness(1f);
        wheel.setContentDescription("Light color wheel");
        LinearLayout.LayoutParams wheelP = new LinearLayout.LayoutParams(dp(272), dp(272));
        wheelP.gravity = Gravity.CENTER_HORIZONTAL; wheelP.topMargin = dp(10);
        colorCard.addView(wheel, wheelP);
        LinearLayout presetRow = row(); presetRow.setGravity(Gravity.CENTER);
        int[][] presets = {{255,60,60},{255,140,0},{255,210,60},{60,220,90},
                {40,160,255},{140,80,255},{255,80,180},{255,255,255}};
        for (int[] p : presets) {
            Button sw = btn("", Color.rgb(p[0], p[1], p[2]), Color.WHITE, 99);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(40), dp(40));
            sp.rightMargin = dp(8); sw.setLayoutParams(sp);
            sw.setContentDescription("Preset color");
            sw.setOnClickListener(v -> applyLightColor(idx, p[0], p[1], p[2], status, wheel));
            presetRow.addView(sw);
        }
        colorCard.addView(presetRow, lp(-1, -2, 14));

        // Sections (RGBIC / multizone / panels / gradient / zones)
        addSegmentSection(l, idx, status);
        // Scenes & themes (built-in, custom/shareable, Govee cloud scenes)
        addThemeSection(l, idx, status);

        // Color temperature
        LinearLayout tempCard = setupCard(l, "White temperature", null);
        LinearLayout tempRow = row(); tempRow.setGravity(Gravity.CENTER_VERTICAL);
        tempRow.addView(text("Warm", 14, SUB, false));
        SeekBar temp = new SeekBar(this); temp.setMax(6500 - 2200);
        int curK = r.optInt("kelvin", 0);
        temp.setProgress((curK >= 2200 ? curK : 4000) - 2200);
tintSeek(temp, BLUE, BLUE);
        temp.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        tempRow.addView(temp);
        tempRow.addView(text("Cool", 14, SUB, false));
        tempCard.addView(tempRow, lp(-1, -2, 4));
        TextView tempLabel = text((temp.getProgress() + 2200) + "K", 14, SUB, false);
        tempLabel.setGravity(Gravity.CENTER);
        tempCard.addView(tempLabel, lp(-1, -2, 6));

        Runnable refreshUi = () -> {
            powerBtn.setText(r.optBoolean("on") ? "Turn off" : "Turn on");
            powerBtn.setBackground(round(r.optBoolean("on") ? RED : BLUE, 99));
            status.setText(lightSubtitle(r));
        };
        powerBtn.setOnClickListener(v -> toggleLight(idx, refreshUi));
        bri.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (fromUser) briPct.setText(Math.max(1, p) + "%");
            }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {
                int pct = Math.max(1, sb.getProgress());
                smartSend(r, "brightness", pct, 0, 0, err -> {
                    if (err == null) {
                        try { r.put("brightness", pct); r.put("on", true); }
                        catch (Exception ignored) {}
                        persistLights(); refreshUi.run();
                    } else toast("Couldn't reach light: " + err);
                });
            }
        });
        wheel.setListener(new ColorWheelView.Listener() {
            public void onPreview(int color) {}
            public void onCommit(int color) {
                applyLightColor(idx, Color.red(color), Color.green(color), Color.blue(color),
                        status, wheel);
            }
            public void onCancel(int color) {}
        });
        temp.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (fromUser) tempLabel.setText((p + 2200) + "K");
            }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {
                int kelvin = sb.getProgress() + 2200;
                smartSend(r, "kelvin", kelvin, 0, 0, err -> {
                    if (err == null) {
                        try { r.put("kelvin", kelvin); r.put("on", true); }
                        catch (Exception ignored) {}
                        persistLights(); refreshUi.run();
                        toast(kelvin + "K");
                    } else toast("Couldn't reach light: " + err);
                });
            }
        });
        Button refresh = btn("Refresh state", CHIP, INK, 99);
        refresh.setOnClickListener(v -> refreshLightState(idx, status, refreshUi, bri, briPct, wheel));
        l.addView(refresh, lp(-1, dp(50), 18));
        if (r.optString("brand").equals("Razer Chroma"))
            l.addView(text("Razer note: commands go through Synapse on your PC — "
                    + "no state readback, so this screen shows what you last sent.",
                    13, SUB, false), lp(-1, -2, 12));
        setContentView(scroll(l));
        // Initial state + gentle polling while this screen is open.
        refreshLightState(idx, status, refreshUi, bri, briPct, wheel);
        Runnable poll = new Runnable() {
            public void run() {
                if (token != screenToken) return;
                refreshLightState(idx, status, refreshUi, bri, briPct, wheel);
                ui.postDelayed(this, 15000);
            }
        };
        ui.postDelayed(poll, 15000);
    }
    void applyLightColor(int idx, int rr, int gg, int bb, TextView status, ColorWheelView wheel) {
        JSONObject r = lights.get(idx);
        smartSend(r, "color", rr, gg, bb, err -> {
            if (err == null) {
                try { r.put("r", rr); r.put("g", gg); r.put("b", bb);
                      r.put("kelvin", 0); r.put("on", true); }
                catch (Exception ignored) {}
                persistLights();
                wheel.setColor(Color.rgb(rr, gg, bb)); wheel.setBrightness(1f);
                status.setText(lightSubtitle(r));
            } else toast("Couldn't reach light: " + err);
        });
    }
    void refreshLightState(int idx, TextView status, Runnable refreshUi,
                           SeekBar bri, TextView briPct, ColorWheelView wheel) {
        if (idx >= lights.size()) return;
        JSONObject r = lights.get(idx);
        smartFetchState(r, s -> {
            if (!s.known) {
                if (!r.optString("brand").equals("Razer Chroma"))
                    status.setText(lightSubtitle(r) + "  •  not answering (check Wi-Fi / LAN Control)");
                return;
            }
            try {
                r.put("on", s.on);
                if (s.brightness >= 0) r.put("brightness", s.brightness);
                if (s.r >= 0) { r.put("r", s.r); r.put("g", s.g); r.put("b", s.b); }
                if (s.kelvin > 0) r.put("kelvin", s.kelvin);
            } catch (Exception ignored) {}
            persistLights();
            if (s.brightness >= 0) { bri.setProgress(Math.max(1, s.brightness));
                briPct.setText(s.brightness + "%"); }
            if (s.r >= 0) { wheel.setColor(Color.rgb(s.r, s.g, s.b)); wheel.setBrightness(1f); }
            refreshUi.run();
        });
    }


    static String typeKind(String type) {
        switch (type == null ? "" : type) {
            case "TV": case "Smart TV": return "tv"; case "Soundbar": return "soundbar"; case "AC": return "snow";
            case "Fan": return "fan"; case "Air Purifier": return "purifier"; case "Cable Box": return "cable"; case "DVD": case "Blu-ray": return "disc";
            case "Projector": return "projector"; case "Receiver": return "receiver";
            case "Streaming": return "stream"; case "Light": case "Smart light": return "light"; case "Heater": return "flame";
            case "Speaker": return "speaker";
            case "Humidifier": case "Dehumidifier": case "Pool & Spa": case "Aquarium": return "drop";
            case "Robot Vacuum": return "vacuum"; case "Fireplace": return "flame";
            case "Ceiling Fan": return "fan"; case "Air Cooler": return "snow";
            case "Diffuser": return "purifier"; case "Bidet": return "bath";
            case "Massage Chair": return "sofa"; case "Exercise": return "spark";
            case "Camera": return "projector"; case "Game Console": return "game";
            case "CD Player": case "Turntable": return "disc"; case "VCR": case "Cassette": return "cable";
            case "Radio": return "speaker"; case "Amplifier": return "receiver";
            case "Monitor": return "tv"; case "Range Hood": case "Kitchen": return "kitchen";
            case "Blinds & Curtains": return "sliders"; case "Clock": return "clock";
            case "Toy": return "kids"; case "Laundry": case "Refrigerator": return "purifier";
            case "Garage & Gate": return "home"; case "Car Stereo": return "receiver";
            case "HDMI Switch": case "Satellite Box": return "cable";
            case "Projector Screen": return "projector"; case "Pet": return "spark";
            case "Electric Blanket": return "bed";
            default: return "spark";
        }
    }
    IconView iconPadBtn(JSONObject r, String fn, String kind, String label, int bg, int fg) {
        IconView b = new IconView(this, kind, fg, bg, 99, label);
        b.setContentDescription(label != null ? label : fn);
        b.setOnClickListener(v -> send(r, fn));
        return b;
    }

    /** Layout params for the circular D-pad disc: fixed square, centered. */
    LinearLayout.LayoutParams dpadParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(236), dp(236));
        p.topMargin = dp(18); p.gravity = Gravity.CENTER_HORIZONTAL;
        return p;
    }
    CircularDpadView circularDpad(Runnable up, Runnable left, Runnable ok,
                                  Runnable right, Runnable down) {
        return new CircularDpadView(this, up, left, ok, right, down);
    }

    /** Circular Roku-style D-pad (v7.21, mockup option A): one disc with
     *  four quadrant direction zones (diagonal separators, drawn triangles
     *  -- never font glyphs) around an accent OK center. Touch is zoned by
     *  angle/distance from center; the pressed quadrant/center highlights.
     *  Used on both the IR pad and the Smart TV pad so every pad matches. */
    class CircularDpadView extends View {
        // zone ids: 0 up, 1 right, 2 down, 3 left, 4 OK, -1 none
        final Runnable[] actions; // indexed by zone id
        int pressedZone = -1;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        CircularDpadView(Context c, Runnable up, Runnable left, Runnable ok,
                         Runnable right, Runnable down) {
            super(c);
            actions = new Runnable[]{up, right, down, left, ok};
            setClickable(true); setFocusable(true);
            setContentDescription("D-pad: up, down, left, right, OK in the center");
            tp.setTypeface(Typeface.DEFAULT_BOLD);
            tp.setTextAlign(Paint.Align.CENTER);
        }
        int zoneAt(float x, float y) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float dx = x - cx, dy = y - cy;
            float r = Math.min(getWidth(), getHeight()) / 2f;
            double dist = Math.hypot(dx, dy);
            if (dist > r) return -1;
            if (dist <= r * 0.42f) return 4; // OK center
            if (Math.abs(dx) > Math.abs(dy)) return dx > 0 ? 1 : 3;
            return dy > 0 ? 2 : 0;
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pressedZone = zoneAt(e.getX(), e.getY());
                    if (pressedZone < 0) return false;
                    if (animEnabled())
                        animate().scaleX(0.97f).scaleY(0.97f)
                                .setDuration(AnimProtocol.PRESS_MS)
                                .setInterpolator(DECEL).start();
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (pressedZone >= 0 && zoneAt(e.getX(), e.getY()) != pressedZone) {
                        pressedZone = -1; releaseScale(); invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_UP: {
                    int z = pressedZone;
                    pressedZone = -1; releaseScale(); invalidate();
                    if (z >= 0 && zoneAt(e.getX(), e.getY()) == z) {
                        performClick();
                        actions[z].run();
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    pressedZone = -1; releaseScale(); invalidate();
                    return true;
                default:
                    return super.onTouchEvent(e);
            }
        }
        void releaseScale() {
            if (animEnabled())
                animate().scaleX(1f).scaleY(1f)
                        .setDuration(AnimProtocol.PRESS_MS)
                        .setInterpolator(DECEL).start();
        }
        @Override public boolean performClick() { return super.performClick(); }
        @Override public boolean onKeyDown(int keyCode, KeyEvent e) {
            int z;
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_UP: z = 0; break;
                case KeyEvent.KEYCODE_DPAD_RIGHT: z = 1; break;
                case KeyEvent.KEYCODE_DPAD_DOWN: z = 2; break;
                case KeyEvent.KEYCODE_DPAD_LEFT: z = 3; break;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER: z = 4; break;
                default: return super.onKeyDown(keyCode, e);
            }
            pressedZone = z; invalidate();
            actions[z].run();
            postDelayed(() -> { pressedZone = -1; invalidate(); }, 160);
            return true;
        }
        void tri(Canvas cv, float cx, float cy, float s, int dir) {
            Path path = new Path(); float a = s * 0.95f, b = s * 0.72f;
            if (dir == 0) { path.moveTo(cx, cy - a); path.lineTo(cx + b, cy + b * 0.8f); path.lineTo(cx - b, cy + b * 0.8f); }
            else if (dir == 1) { path.moveTo(cx + a, cy); path.lineTo(cx - b * 0.8f, cy - b); path.lineTo(cx - b * 0.8f, cy + b); }
            else if (dir == 2) { path.moveTo(cx, cy + a); path.lineTo(cx - b, cy - b * 0.8f); path.lineTo(cx + b, cy - b * 0.8f); }
            else { path.moveTo(cx - a, cy); path.lineTo(cx + b * 0.8f, cy - b); path.lineTo(cx + b * 0.8f, cy + b); }
            path.close();
            p.setStyle(Paint.Style.FILL); p.setColor(INK);
            cv.drawPath(path, p);
        }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            float r = Math.min(w, h) / 2f - Math.max(1, dpRaw(1));
            RectF disc = new RectF(cx - r, cy - r, cx + r, cy + r);
            // disc body
            p.setStyle(Paint.Style.FILL); p.setColor(CARD);
            cv.drawCircle(cx, cy, r, p);
            // pressed quadrant wedge (under the OK center)
            if (pressedZone >= 0 && pressedZone < 4) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(oledMode ? 0xFF232323
                        : blend(CARD, BLUE, darkMode ? 0.72f : 0.82f));
                float start = -135f + pressedZone * 90f; // up/right/down/left
                cv.drawArc(disc, start, 90f, true, p);
            }
            // diagonal quadrant separators, OK edge to disc edge
            float okR = r * 0.40f;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, dpRaw(1)));
            p.setColor(oledMode ? 0xFF2E2E2E
                    : (SUB & 0x00FFFFFF) | 0x66000000);
            for (int i = 0; i < 4; i++) {
                double a = Math.PI / 4 + i * Math.PI / 2;
                cv.drawLine(cx + (float) Math.cos(a) * okR,
                        cy + (float) Math.sin(a) * okR,
                        cx + (float) Math.cos(a) * r,
                        cy + (float) Math.sin(a) * r, p);
            }
            // whole outer outline, always visible
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, dpRaw(1)));
            p.setColor(oledMode ? 0xFF3A3A3A
                    : (SUB & 0x00FFFFFF) | 0x80000000);
            float inset = p.getStrokeWidth() / 2f;
            cv.drawCircle(cx, cy, r - inset, p);
            // direction triangles at quadrant centers
            float triR = r * 0.725f, triS = r * 0.13f;
            tri(cv, cx, cy - triR, triS, 0);
            tri(cv, cx + triR, cy, triS, 1);
            tri(cv, cx, cy + triR, triS, 2);
            tri(cv, cx - triR, cy, triS, 3);
            // OK center (accent), pressed = slightly darkened/brightened
            int okColor = BLUE;
            if (pressedZone == 4)
                okColor = Color.rgb((int) (Color.red(okColor) * 0.82f),
                        (int) (Color.green(okColor) * 0.82f),
                        (int) (Color.blue(okColor) * 0.82f));
            p.setStyle(Paint.Style.FILL); p.setColor(okColor);
            cv.drawCircle(cx, cy, okR, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, dpRaw(1)));
            p.setColor(oledMode ? 0xFF000000 : (SUB & 0x00FFFFFF) | 0x55000000);
            cv.drawCircle(cx, cy, okR - inset, p);
            tp.setColor(onAccent());
            tp.setTextSize(dp(20));
            Paint.FontMetrics fm = tp.getFontMetrics();
            cv.drawText("OK", cx, cy - (fm.ascent + fm.descent) / 2f, tp);
        }
    }

    /** Drawn vector-style icon (no emoji/font glyphs — consistent on every phone). */
    class IconView extends View {
        final String kind; int fg; final int bg, radius; final String label;
        float iconScale = 0.30f; // icon half-size as fraction of min(w,h); smaller for D-pad/rockers
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        IconView(Context c, String kind, int fg, int bg, int radius, String label) {
            super(c); this.kind = kind; this.fg = fg; this.bg = bg; this.radius = radius; this.label = label;
            setClickable(true); setFocusable(true);
            tp.setColor(fg); tp.setTextSize(dp(16)); tp.setTypeface(Typeface.DEFAULT_BOLD);
        }
        @Override public void setPressed(boolean pr) {
            super.setPressed(pr); invalidate();
            if (animEnabled())
                animate().scaleX(pr ? 0.94f : 1f).scaleY(pr ? 0.94f : 1f)
                        .setDuration(AnimProtocol.PRESS_MS)
                        .setInterpolator(DECEL).start();
        }
        void setFgColor(int c) { fg = c; tp.setColor(c); invalidate(); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            if (bg != Color.TRANSPARENT) {
                p.setStyle(Paint.Style.FILL);
                int c = bg;
                if (isPressed()) c = oledMode && (bg == CARD || bg == CHIP || bg == TINT)
                        ? 0xFF1E1E1E // brighten: darkening near-black is invisible
                        : Color.rgb((int)(Color.red(c)*0.88f),(int)(Color.green(c)*0.88f),(int)(Color.blue(c)*0.88f));
                p.setColor(c);
                float r = Math.min(dp(radius), Math.min(w, h) / 2f);
                RectF rect = new RectF(0, 0, w, h);
                cv.drawRoundRect(rect, r, r, p);
                if (oledMode && (bg == CARD || bg == CHIP || bg == TINT)) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(Math.max(1, dpRaw(1))); p.setColor(0xFF2A2A2A);
                    float inset = p.getStrokeWidth() / 2f;
                    cv.drawRoundRect(new RectF(inset, inset, w - inset, h - inset), r, r, p);
                }
            } else if (isPressed()) {
                p.setStyle(Paint.Style.FILL); p.setColor(darkMode ? 0x22FFFFFF : 0x14000000);
                cv.drawCircle(w/2f, h/2f, Math.min(w,h)/2f - dp(2), p);
            }
            float labelW = label != null ? tp.measureText(label) + dp(12) : 0;
            float cx = (w - labelW) / 2f, cy = h / 2f;
            float s = Math.min(w - labelW, h) * iconScale; // icon half-size
            if (label != null && w > h * 1.6f) cx = w/2f - labelW/2f;
            drawIcon(cv, cx, cy, s);
            if (label != null) {
                Paint.FontMetrics fm = tp.getFontMetrics();
                cv.drawText(label, cx + s + dp(14), cy - (fm.ascent + fm.descent)/2f, tp);
            }
        }
        void stroke(float width) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(width);
            p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); p.setColor(fg); }
        void fill() { p.setStyle(Paint.Style.FILL); p.setColor(fg); }
        void line(Canvas cv, float x1,float y1,float x2,float y2){ cv.drawLine(x1,y1,x2,y2,p); }
        void tri(Canvas cv, float cx, float cy, float s, int dir) { // 0 up 1 down 2 left 3 right
            Path path = new Path(); float a = s*0.95f, b = s*0.72f;
            if (dir==0){ path.moveTo(cx,cy-a); path.lineTo(cx+b,cy+b*0.8f); path.lineTo(cx-b,cy+b*0.8f); }
            else if (dir==1){ path.moveTo(cx,cy+a); path.lineTo(cx-b,cy-b*0.8f); path.lineTo(cx+b,cy-b*0.8f); }
            else if (dir==2){ path.moveTo(cx-a,cy); path.lineTo(cx+b*0.8f,cy-b); path.lineTo(cx+b*0.8f,cy+b); }
            else { path.moveTo(cx+a,cy); path.lineTo(cx-b*0.8f,cy+b); path.lineTo(cx-b*0.8f,cy-b); }
            path.close(); fill(); cv.drawPath(path,p);
        }
        void drawIcon(Canvas cv, float cx, float cy, float s) {
            float sw = Math.max(dp(2), s*0.20f);
            switch (kind) {
                case "up": tri(cv,cx,cy,s,0); break;
                case "down": tri(cv,cx,cy,s,1); break;
                case "left": tri(cv,cx,cy,s,2); break;
                case "right": tri(cv,cx,cy,s,3); break;
                case "back": stroke(sw*1.15f);
                    line(cv,cx+s*0.45f,cy-s*0.85f,cx-s*0.45f,cy); line(cv,cx-s*0.45f,cy,cx+s*0.45f,cy+s*0.85f); break;
                case "cross": stroke(sw*1.1f);
                    line(cv,cx-s*0.7f,cy-s*0.7f,cx+s*0.7f,cy+s*0.7f); line(cv,cx+s*0.7f,cy-s*0.7f,cx-s*0.7f,cy+s*0.7f); break;
                case "dot": fill(); cv.drawCircle(cx,cy,s*0.45f,p); break;
                case "power": stroke(sw*1.15f);
                    cv.drawArc(new RectF(cx-s*0.8f,cy-s*0.62f,cx+s*0.8f,cy+s*0.98f),-52,284,false,p);
                    line(cv,cx,cy-s*0.95f,cx,cy-s*0.05f); break;
                case "gear": {
                    // Proper filled settings gear: 8 trapezoidal teeth on a
                    // solid body with a punched centre hole (even-odd), tooth
                    // centred at top. The old circle + 8 spoke-lines read as
                    // a weird sun/asterisk, not a gear (Justin, Dec 24).
                    Path gear = new Path();
                    gear.setFillType(Path.FillType.EVEN_ODD);
                    double pitch = Math.PI / 4; // 8 teeth
                    float rOut = s * 0.96f, rRoot = s * 0.74f;
                    // per-tooth outline: root arc, flank up, tip, flank down
                    double[][] prof = {{0.00,0},{0.15,0},{0.30,0},{0.42,1},{0.62,1},{0.74,0},{0.87,0}};
                    for (int i = 0; i < 8; i++) {
                        double a0 = -Math.PI/2 - 0.52 * pitch + i * pitch;
                        for (double[] pt : prof) {
                            double a = a0 + pt[0] * pitch;
                            float r = pt[1] > 0 ? rOut : rRoot;
                            float x = cx + (float) Math.cos(a) * r;
                            float y = cy + (float) Math.sin(a) * r;
                            if (i == 0 && pt[0] == 0.00) gear.moveTo(x, y);
                            else gear.lineTo(x, y);
                        }
                    }
                    gear.close();
                    gear.addCircle(cx, cy, s * 0.33f, Path.Direction.CW);
                    fill(); cv.drawPath(gear, p);
                    // thin same-colour stroke rounds the tooth corners
                    stroke(Math.max(1f, s * 0.05f)); cv.drawPath(gear, p);
                    break; }
                case "mute": case "speaker": {
                    fill(); Path sp=new Path();
                    sp.moveTo(cx-s*0.85f,cy-s*0.32f); sp.lineTo(cx-s*0.35f,cy-s*0.32f);
                    sp.lineTo(cx+s*0.25f,cy-s*0.8f); sp.lineTo(cx+s*0.25f,cy+s*0.8f);
                    sp.lineTo(cx-s*0.35f,cy+s*0.32f); sp.lineTo(cx-s*0.85f,cy+s*0.32f); sp.close();
                    cv.drawPath(sp,p);
                    stroke(sw*0.95f);
                    if (kind.equals("mute")) {
                        line(cv,cx+s*0.48f,cy-s*0.42f,cx+s*0.95f,cy+s*0.42f);
                        line(cv,cx+s*0.95f,cy-s*0.42f,cx+s*0.48f,cy+s*0.42f);
                    } else {
                        cv.drawArc(new RectF(cx+s*0.1f,cy-s*0.55f,cx+s*1.0f,cy+s*0.55f),-55,110,false,p);
                    }
                    break; }
                case "pencil": {
                    // diagonal pencil: body, tip, end cap
                    stroke(sw*1.05f);
                    line(cv,cx-s*0.72f,cy+s*0.72f,cx+s*0.42f,cy-s*0.42f);
                    line(cv,cx-s*0.42f,cy+s*0.42f,cx+s*0.72f,cy-s*0.72f);
                    line(cv,cx+s*0.42f,cy-s*0.42f,cx+s*0.72f,cy-s*0.72f);
                    line(cv,cx+s*0.42f,cy-s*0.42f,cx+s*0.72f,cy-s*0.12f);
                    fill(); Path tip=new Path();
                    tip.moveTo(cx-s*0.88f,cy+s*0.88f);
                    tip.lineTo(cx-s*0.72f,cy+s*0.42f);
                    tip.lineTo(cx-s*0.42f,cy+s*0.72f); tip.close();
                    cv.drawPath(tip,p);
                    break; }
                case "sliders": stroke(sw);
                    for (int i=-1;i<=1;i++){ float x=cx+i*s*0.62f;
                        line(cv,x,cy-s*0.85f,x,cy+s*0.85f);
                        fill(); cv.drawCircle(x,cy+(i==0?-s*0.3f:s*0.3f),s*0.24f,p); stroke(sw); }
                    break;
                case "tv": stroke(sw);
                    cv.drawRoundRect(new RectF(cx-s,cy-s*0.68f,cx+s,cy+s*0.55f),s*0.16f,s*0.16f,p);
                    line(cv,cx-s*0.4f,cy+s*0.9f,cx+s*0.4f,cy+s*0.9f); break;
                case "soundbar": stroke(sw);
                    cv.drawRoundRect(new RectF(cx-s,cy-s*0.3f,cx+s,cy+s*0.3f),s*0.3f,s*0.3f,p);
                    fill(); cv.drawCircle(cx-s*0.62f,cy,s*0.13f,p); cv.drawCircle(cx+s*0.62f,cy,s*0.13f,p); break;
                case "snow": stroke(sw);
                    for (int i=0;i<3;i++){ double a=i*Math.PI/3;
                        line(cv,cx-(float)Math.cos(a)*s,cy-(float)Math.sin(a)*s,
                                cx+(float)Math.cos(a)*s,cy+(float)Math.sin(a)*s); } break;
                case "fan": fill();
                    for (int i=0;i<4;i++){ double a=i*Math.PI/2+0.6;
                        cv.drawCircle(cx+(float)Math.cos(a)*s*0.58f,cy+(float)Math.sin(a)*s*0.58f,s*0.34f,p); }
                    cv.drawCircle(cx,cy,s*0.2f,p); break;
                case "purifier": stroke(sw);
                    // tower purifier: rounded body, grille lines, clean-air swirl
                    cv.drawRoundRect(new RectF(cx-s*0.62f,cy-s*0.95f,cx+s*0.62f,cy+s*0.95f),s*0.3f,s*0.3f,p);
                    line(cv,cx-s*0.38f,cy-s*0.55f,cx+s*0.38f,cy-s*0.55f);
                    line(cv,cx-s*0.38f,cy-s*0.28f,cx+s*0.38f,cy-s*0.28f);
                    line(cv,cx-s*0.38f,cy-s*0.01f,cx+s*0.38f,cy-s*0.01f);
                    fill(); cv.drawCircle(cx,cy+s*0.48f,s*0.16f,p); break;
                case "cable": stroke(sw);
                    cv.drawRoundRect(new RectF(cx-s,cy-s*0.5f,cx+s,cy+s*0.5f),s*0.18f,s*0.18f,p);
                    fill(); cv.drawCircle(cx+s*0.62f,cy,s*0.14f,p); break;
                case "disc": stroke(sw); cv.drawCircle(cx,cy,s*0.92f,p); cv.drawCircle(cx,cy,s*0.3f,p); break;
                case "projector": stroke(sw);
                    cv.drawRoundRect(new RectF(cx-s,cy-s*0.55f,cx+s,cy+s*0.55f),s*0.2f,s*0.2f,p);
                    cv.drawCircle(cx,cy,s*0.34f,p); break;
                case "receiver": stroke(sw);
                    cv.drawRoundRect(new RectF(cx-s,cy-s*0.6f,cx+s,cy+s*0.6f),s*0.16f,s*0.16f,p);
                    cv.drawCircle(cx-s*0.45f,cy,s*0.26f,p); cv.drawCircle(cx+s*0.45f,cy,s*0.26f,p); break;
                case "stream": tri(cv,cx+s*0.12f,cy,s*0.95f,3); break;
                case "light": stroke(sw); cv.drawCircle(cx,cy-s*0.18f,s*0.62f,p);
                    line(cv,cx-s*0.3f,cy+s*0.72f,cx+s*0.3f,cy+s*0.72f);
                    line(cv,cx-s*0.3f,cy+s*0.98f,cx+s*0.3f,cy+s*0.98f); break;
                case "flame": stroke(sw);
                    Path f=new Path(); f.moveTo(cx,cy-s);
                    f.cubicTo(cx+s*0.75f,cy-s*0.25f,cx+s*0.65f,cy+s*0.55f,cx,cy+s*0.9f);
                    f.cubicTo(cx-s*0.65f,cy+s*0.55f,cx-s*0.75f,cy-s*0.25f,cx,cy-s);
                    cv.drawPath(f,p); break;
                case "check": stroke(sw*1.2f);
                    line(cv,cx-s*0.62f,cy+s*0.02f,cx-s*0.18f,cy+s*0.52f);
                    line(cv,cx-s*0.18f,cy+s*0.52f,cx+s*0.68f,cy-s*0.55f); break;
                case "home": stroke(sw*0.88f);
                    line(cv,cx-s*0.9f,cy-s*0.05f,cx,cy-s*0.9f);
                    line(cv,cx,cy-s*0.9f,cx+s*0.9f,cy-s*0.05f);
                    line(cv,cx-s*0.62f,cy-s*0.32f,cx-s*0.62f,cy+s*0.85f);
                    line(cv,cx+s*0.62f,cy-s*0.32f,cx+s*0.62f,cy+s*0.85f);
                    line(cv,cx-s*0.62f,cy+s*0.85f,cx+s*0.62f,cy+s*0.85f); break;
                case "sofa": stroke(sw);
                    cv.drawRoundRect(new RectF(cx-s*0.72f,cy-s*0.72f,cx+s*0.72f,cy+s*0.18f),s*0.24f,s*0.24f,p);
                    cv.drawRoundRect(new RectF(cx-s,cy-s*0.18f,cx-s*0.62f,cy+s*0.55f),s*0.2f,s*0.2f,p);
                    cv.drawRoundRect(new RectF(cx+s*0.62f,cy-s*0.18f,cx+s,cy+s*0.55f),s*0.2f,s*0.2f,p);
                    line(cv,cx-s*0.62f,cy+s*0.42f,cx+s*0.62f,cy+s*0.42f);
                    line(cv,cx-s*0.72f,cy+s*0.55f,cx-s*0.72f,cy+s*0.88f);
                    line(cv,cx+s*0.72f,cy+s*0.55f,cx+s*0.72f,cy+s*0.88f); break;
                case "kitchen": stroke(sw); // fork + knife
                    line(cv,cx-s*0.55f,cy-s*0.9f,cx-s*0.55f,cy-s*0.25f);
                    line(cv,cx-s*0.85f,cy-s*0.9f,cx-s*0.85f,cy-s*0.25f);
                    line(cv,cx-s*0.25f,cy-s*0.9f,cx-s*0.25f,cy-s*0.25f);
                    line(cv,cx-s*0.85f,cy-s*0.25f,cx-s*0.25f,cy-s*0.25f);
                    line(cv,cx-s*0.55f,cy-s*0.25f,cx-s*0.55f,cy+s*0.9f);
                    Path kn=new Path(); kn.moveTo(cx+s*0.35f,cy-s*0.9f);
                    kn.cubicTo(cx+s*0.85f,cy-s*0.55f,cx+s*0.8f,cy+s*0.05f,cx+s*0.45f,cy+s*0.2f);
                    kn.lineTo(cx+s*0.45f,cy+s*0.9f); cv.drawPath(kn,p); break;
                case "bed": stroke(sw);
                    line(cv,cx-s,cy+s*0.75f,cx-s,cy-s*0.55f);
                    line(cv,cx-s,cy+s*0.25f,cx+s,cy+s*0.25f);
                    line(cv,cx+s,cy+s*0.25f,cx+s,cy+s*0.75f);
                    line(cv,cx-s,cy+s*0.75f,cx+s,cy+s*0.75f);
                    cv.drawRoundRect(new RectF(cx-s*0.82f,cy-s*0.28f,cx-s*0.18f,cy+s*0.12f),s*0.16f,s*0.16f,p);
                    line(cv,cx+s*0.05f,cy-s*0.05f,cx+s*0.85f,cy-s*0.05f); break;
                case "game": stroke(sw); // controller
                    cv.drawRoundRect(new RectF(cx-s,cy-s*0.52f,cx+s,cy+s*0.62f),s*0.52f,s*0.52f,p);
                    line(cv,cx-s*0.62f,cy-s*0.08f,cx-s*0.62f,cy+s*0.34f);
                    line(cv,cx-s*0.83f,cy+s*0.13f,cx-s*0.41f,cy+s*0.13f);
                    fill(); cv.drawCircle(cx+s*0.42f,cy-s*0.08f,s*0.12f,p);
                    cv.drawCircle(cx+s*0.68f,cy+s*0.2f,s*0.12f,p); break;
                case "kids": stroke(sw); // blocks
                    cv.drawRoundRect(new RectF(cx-s*0.9f,cy+s*0.05f,cx-s*0.05f,cy+s*0.9f),s*0.14f,s*0.14f,p);
                    cv.drawRoundRect(new RectF(cx+s*0.05f,cy+s*0.05f,cx+s*0.9f,cy+s*0.9f),s*0.14f,s*0.14f,p);
                    cv.drawRoundRect(new RectF(cx-s*0.42f,cy-s*0.9f,cx+s*0.42f,cy-s*0.05f),s*0.14f,s*0.14f,p);
                    fill(); cv.drawCircle(cx,cy-s*0.48f,s*0.13f,p); break;
                case "bath": stroke(sw); // tub + shower head
                    line(cv,cx-s*0.55f,cy-s*0.9f,cx-s*0.55f,cy-s*0.35f);
                    line(cv,cx-s*0.55f,cy-s*0.9f,cx-s*0.05f,cy-s*0.9f);
                    line(cv,cx-s*0.05f,cy-s*0.9f,cx-s*0.05f,cy-s*0.62f);
                    line(cv,cx-s,cy+s*0.05f,cx+s,cy+s*0.05f);
                    Path tub=new Path(); tub.moveTo(cx-s*0.88f,cy+s*0.05f);
                    tub.lineTo(cx-s*0.62f,cy+s*0.68f); tub.lineTo(cx+s*0.62f,cy+s*0.68f);
                    tub.lineTo(cx+s*0.88f,cy+s*0.05f); cv.drawPath(tub,p);
                    line(cv,cx-s*0.55f,cy+s*0.68f,cx-s*0.55f,cy+s*0.9f);
                    line(cv,cx+s*0.55f,cy+s*0.68f,cx+s*0.55f,cy+s*0.9f); break;
                case "office": stroke(sw); // briefcase
                    cv.drawRoundRect(new RectF(cx-s,cy-s*0.42f,cx+s,cy+s*0.82f),s*0.18f,s*0.18f,p);
                    cv.drawRoundRect(new RectF(cx-s*0.38f,cy-s*0.85f,cx+s*0.38f,cy-s*0.42f),s*0.14f,s*0.14f,p);
                    line(cv,cx-s,cy+s*0.12f,cx+s,cy+s*0.12f);
                    fill(); cv.drawCircle(cx,cy+s*0.12f,s*0.13f,p); break;
                case "googlehome": {
                    // v7.58 seamless rounded-pentagon Google Home-style house mark:
                    // no overhanging eaves, uniform thick stroke, crisp clipped
                    // 4-color quadrants (red roof-left, blue roof-right + wall-right,
                    // green floor, yellow wall-left) matching the real silhouette.
                    float lw = Math.max(dp(2), s * 0.40f);
                    float w = getWidth(), h = getHeight();
                    float half = s * 0.72f;
                    float peakY = cy - s * 0.78f;
                    float shoulderY = cy - s * 0.10f;
                    float floorY = cy + s * 0.72f;
                    float cr = s * 0.20f;
                    float pr = s * 0.16f;
                    float sr = s * 0.16f;
                    Path house = new Path();
                    // Start on bottom center, trace clockwise: bottom-left -> left wall -> peak -> right wall -> bottom-right
                    house.moveTo(cx, floorY);
                    house.lineTo(cx - half + cr, floorY);
                    house.quadTo(cx - half, floorY, cx - half, floorY - cr);
                    house.lineTo(cx - half, shoulderY + sr);
                    house.quadTo(cx - half, shoulderY, cx - half + sr * 0.85f, shoulderY - sr * 0.75f);
                    house.lineTo(cx - pr * 0.85f, peakY + pr * 0.75f);
                    house.quadTo(cx, peakY, cx + pr * 0.85f, peakY + pr * 0.75f);
                    house.lineTo(cx + half - sr * 0.85f, shoulderY - sr * 0.75f);
                    house.quadTo(cx + half, shoulderY, cx + half, shoulderY + sr);
                    house.lineTo(cx + half, floorY - cr);
                    house.quadTo(cx + half, floorY, cx + half - cr, floorY);
                    house.close();
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(lw);
                    p.setStrokeCap(Paint.Cap.BUTT);
                    p.setStrokeJoin(Paint.Join.ROUND);
                    float floorSplitY = floorY - lw * 0.50f;
                    // 1. Left wall (yellow)
                    cv.save();
                    cv.clipRect(0, shoulderY, cx, floorY + lw);
                    p.setColor(0xFFFBBC04);
                    cv.drawPath(house, p);
                    cv.restore();
                    // 2. Top-left roof slope (red)
                    cv.save();
                    cv.clipRect(0, 0, cx, shoulderY);
                    p.setColor(0xFFEA4335);
                    cv.drawPath(house, p);
                    cv.restore();
                    // 3. Bottom floor bar (green)
                    cv.save();
                    cv.clipRect(0, floorSplitY, w, h);
                    p.setColor(0xFF34A853);
                    cv.drawPath(house, p);
                    cv.restore();
                    // 4. Right roof slope + right wall (blue)
                    cv.save();
                    cv.clipRect(cx, 0, w, floorSplitY + lw * 0.02f);
                    p.setColor(0xFF4285F4);
                    cv.drawPath(house, p);
                    cv.restore();
                    break; }
                case "drop": stroke(sw);
                    Path dr=new Path(); dr.moveTo(cx,cy-s);
                    dr.cubicTo(cx+s*0.7f,cy-s*0.1f,cx+s*0.62f,cy+s*0.55f,cx,cy+s*0.88f);
                    dr.cubicTo(cx-s*0.62f,cy+s*0.55f,cx-s*0.7f,cy-s*0.1f,cx,cy-s);
                    cv.drawPath(dr,p); break;
                case "clock": stroke(sw); cv.drawCircle(cx,cy,s*0.9f,p);
                    line(cv,cx,cy,cx,cy-s*0.55f); line(cv,cx,cy,cx+s*0.42f,cy+s*0.2f); break;
                case "vacuum": stroke(sw); cv.drawCircle(cx,cy,s*0.88f,p);
                    cv.drawCircle(cx,cy,s*0.42f,p); fill(); cv.drawCircle(cx,cy,s*0.14f,p); break;

                case "search": stroke(sw*1.05f); cv.drawCircle(cx-s*0.18f,cy-s*0.18f,s*0.62f,p);
                    line(cv,cx+s*0.28f,cy+s*0.28f,cx+s*0.88f,cy+s*0.88f); break;
                case "keyboard": { fill();
                    for (int rI=0;rI<2;rI++) for (int cI=0;cI<5;cI++)
                        cv.drawRoundRect(new RectF(cx-s*0.95f+cI*s*0.42f, cy-s*0.62f+rI*s*0.52f,
                            cx-s*0.68f+cI*s*0.42f, cy-s*0.28f+rI*s*0.52f), s*0.06f, s*0.06f, p);
                    cv.drawRoundRect(new RectF(cx-s*0.95f, cy+s*0.42f, cx+s*0.95f, cy+s*0.72f), s*0.08f, s*0.08f, p);
                    break; }
                case "apps": { fill();
                    for (int rI=0;rI<2;rI++) for (int cI=0;cI<2;cI++)
                        cv.drawRoundRect(new RectF(cx-s*0.82f+cI*s*0.92f, cy-s*0.82f+rI*s*0.92f,
                            cx-s*0.10f+cI*s*0.92f, cy-s*0.10f+rI*s*0.92f), s*0.16f, s*0.16f, p);
                    break; }
                case "backarrow": { // clean balanced Roku back arrow:
                    // thin shaft, symmetric head, one joined path so the
                    // tip doesn't blob (Justin Dec 26: odd shaped)
                    stroke(sw*0.82f);
                    Path ba=new Path();
                    ba.moveTo(cx+s*0.88f,cy); ba.lineTo(cx-s*0.88f,cy);
                    ba.lineTo(cx-s*0.28f,cy-s*0.56f);
                    ba.moveTo(cx-s*0.88f,cy); ba.lineTo(cx-s*0.28f,cy+s*0.56f);
                    cv.drawPath(ba,p); break; }
                case "replay": stroke(sw*0.92f);
                    cv.drawArc(new RectF(cx-s*0.72f,cy-s*0.72f,cx+s*0.72f,cy+s*0.72f),-38,292,false,p);
                    fill(); Path rp=new Path();
                    rp.moveTo(cx-s*0.92f,cy-s*0.34f); rp.lineTo(cx-s*0.34f,cy-s*0.50f);
                    rp.lineTo(cx-s*0.50f,cy+s*0.10f); rp.close(); cv.drawPath(rp,p); break;
                case "asterisk": stroke(sw*0.95f);
                    for (int i=0;i<3;i++){ double a=Math.PI/2+i*Math.PI/3;
                        line(cv,cx-(float)Math.cos(a)*s*0.78f,cy-(float)Math.sin(a)*s*0.78f,
                                cx+(float)Math.cos(a)*s*0.78f,cy+(float)Math.sin(a)*s*0.78f); } break;
                case "rew": tri(cv,cx-s*0.42f,cy,s*0.72f,2); tri(cv,cx+s*0.42f,cy,s*0.72f,2); break;
                case "ff": tri(cv,cx-s*0.42f,cy,s*0.72f,3); tri(cv,cx+s*0.42f,cy,s*0.72f,3); break;
                case "playpause": tri(cv,cx-s*0.48f,cy,s*0.78f,3); fill();
                    cv.drawRect(cx+s*0.18f,cy-s*0.62f,cx+s*0.44f,cy+s*0.62f,p);
                    cv.drawRect(cx+s*0.62f,cy-s*0.62f,cx+s*0.88f,cy+s*0.62f,p); break;
                case "voldown": case "volup": {
                    fill(); Path sp2=new Path();
                    sp2.moveTo(cx-s*0.92f,cy-s*0.32f); sp2.lineTo(cx-s*0.42f,cy-s*0.32f);
                    sp2.lineTo(cx+s*0.12f,cy-s*0.82f); sp2.lineTo(cx+s*0.12f,cy+s*0.82f);
                    sp2.lineTo(cx-s*0.42f,cy+s*0.32f); sp2.lineTo(cx-s*0.92f,cy+s*0.32f); sp2.close();
                    cv.drawPath(sp2,p); stroke(sw*0.95f);
                    cv.drawArc(new RectF(cx-s*0.05f,cy-s*0.48f,cx+s*0.72f,cy+s*0.48f),-52,104,false,p);
                    if (kind.equals("volup"))
                        cv.drawArc(new RectF(cx+s*0.12f,cy-s*0.82f,cx+s*1.05f,cy+s*0.82f),-52,104,false,p);
                    break; }
                default: fill(); // spark
                    Path st=new Path();
                    st.moveTo(cx,cy-s); st.lineTo(cx+s*0.24f,cy-s*0.24f); st.lineTo(cx+s,cy);
                    st.lineTo(cx+s*0.24f,cy+s*0.24f); st.lineTo(cx,cy+s); st.lineTo(cx-s*0.24f,cy+s*0.24f);
                    st.lineTo(cx-s,cy); st.lineTo(cx-s*0.24f,cy-s*0.24f); st.close(); cv.drawPath(st,p);
            }
        }
    }


    /** Full RGB hue/saturation wheel: tap or drag anywhere to pick; brightness via slider.
     *  Dragging previews only; the color commits when the finger lifts. */
    class ColorWheelView extends View {
        interface Listener {
            void onPreview(int color);
            void onCommit(int color);
            void onCancel(int color);
        }
        Listener listener;
        float hue = 218f, sat = 0.85f, val = 1f; // HSV of current color
        int committedColor = 0xFF256FFF; // last committed color (cancel reverts to it)
        boolean dragging = false;
        int lastPreviewColor = 0;
        Shader sweepShader, radialShader; // cached; recreated only when size changes
        float shaderCx = -1, shaderCy = -1, shaderR = -1;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        ColorWheelView(Context c) {
            super(c);
            setClickable(true); setFocusable(true);
            ringPaint.setStyle(Paint.Style.STROKE);
        }
        void setListener(Listener l) { listener = l; }
        void setColor(int color) {
            float[] hsv = new float[3];
            Color.colorToHSV(color, hsv);
            hue = hsv[0]; sat = hsv[1]; val = hsv[2];
            committedColor = color | 0xFF000000;
            lastPreviewColor = committedColor;
            invalidate();
        }
        void markCommitted() { committedColor = getColor(); lastPreviewColor = committedColor; }
        int getColor() { return Color.HSVToColor(new float[]{hue, sat, val}); }
        float brightness() { return val; }
        void setBrightness(float v) { val = Math.max(0f, Math.min(1f, v)); invalidate(); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            float r = Math.min(w, h) / 2f - dp(20); // room for the selector marker
            if (sweepShader == null || cx != shaderCx || cy != shaderCy || r != shaderR) {
                // hue sweep (red at top, clockwise), full saturation/value.
                // SweepGradient starts at 3 o'clock going clockwise; rotating
                // the hue stops by +90 puts red (0°) at the top.
                int[] hues = new int[13];
                for (int i = 0; i <= 12; i++)
                    hues[i] = Color.HSVToColor(new float[]{(i * 30f + 90f) % 360f, 1f, 1f});
                sweepShader = new SweepGradient(cx, cy, hues, null);
                radialShader = new RadialGradient(cx, cy, r,
                        new int[]{Color.WHITE, 0x00FFFFFF}, new float[]{0f, 1f}, Shader.TileMode.CLAMP);
                shaderCx = cx; shaderCy = cy; shaderR = r;
            }
            paint.setShader(sweepShader);
            paint.setStyle(Paint.Style.FILL);
            cv.drawCircle(cx, cy, r, paint);
            // saturation: white center fading out
            paint.setShader(radialShader);
            cv.drawCircle(cx, cy, r, paint);
            // brightness: black overlay
            paint.setShader(null);
            paint.setColor(Color.argb((int) ((1f - val) * 255), 0, 0, 0));
            cv.drawCircle(cx, cy, r, paint);
            // rim
            ringPaint.setColor(darkMode ? 0x33FFFFFF : 0x22000000);
            ringPaint.setStrokeWidth(dp(1));
            cv.drawCircle(cx, cy, r, ringPaint);
            // Clear selection marker at current hue/sat: exact picked
            // color inside a thick white ring with a contrasting center
            // dot. No guide line to the center (it read as a stray
            // artifact). Grows while dragging.
            float[] mp = WheelProtocol.markerXY(cx, cy, r, hue, sat);
            float sx = mp[0], sy = mp[1];
            int picked = getColor();
            float sr = dp(dragging ? 20 : 17);
            paint.setShader(null); paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x66000000);
            cv.drawCircle(sx, sy + dp(2), sr + dp(3), paint); // soft shadow
            paint.setColor(picked);
            cv.drawCircle(sx, sy, sr, paint);
            ringPaint.setColor(Color.WHITE); ringPaint.setStrokeWidth(dp(5));
            cv.drawCircle(sx, sy, sr, ringPaint);
            ringPaint.setColor(0x88000000); ringPaint.setStrokeWidth(dp(1));
            cv.drawCircle(sx, sy, sr + dp(3), ringPaint);
            paint.setColor(luminance(picked) > 0.20 ? 0xFF111318 : Color.WHITE);
            cv.drawCircle(sx, sy, dp(4), paint); // center dot
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    // Only start a drag on/near the wheel circle. Taps in
                    // the square view's corners used to jump the marker to
                    // the rim; those touches belong to the page scroll.
                    float cx = getWidth() / 2f, cy = getHeight() / 2f;
                    float r = Math.min(getWidth(), getHeight()) / 2f - dp(20);
                    if (!WheelProtocol.isDragStart(e.getX(), e.getY(), cx, cy, r, dp(28)))
                        return false;
                    // Claim the gesture immediately (no scroll fighting) and
                    // ask for unbuffered dispatch so moves arrive 1:1.
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    if (Build.VERSION.SDK_INT >= 21) requestUnbufferedDispatch(e);
                    dragging = true;
                    pick(e.getX(), e.getY());
                    return true;
                }
                case MotionEvent.ACTION_MOVE:
                    if (!dragging) return false;
                    pick(e.getX(), e.getY()); // latest point, no smoothing/lag
                    return true;
                case MotionEvent.ACTION_UP:
                    pick(e.getX(), e.getY()); // exact lift-off position
                    dragging = false;
                    markCommitted();
                    invalidate();
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    if (listener != null) listener.onCommit(getColor());
                    performClick();
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    setColor(committedColor); // revert preview, nothing saved
                    if (listener != null) listener.onCancel(committedColor);
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                    return true;
            }
            return super.onTouchEvent(e);
        }
        @Override public boolean performClick() { super.performClick(); return true; }
        void pick(float x, float y) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float r = Math.min(getWidth(), getHeight()) / 2f - dp(20);
            // Exact mapping (WheelProtocol, unit-tested): saturation is
            // distance/radius with NO scaling, so the marker sits exactly
            // under the finger; outside the rim it clamps to the rim at
            // the finger's angle. Hue holds steady through the center
            // dead zone instead of spinning. Brightness is preserved.
            float[] hsv = WheelProtocol.touchToHsv(x, y, cx, cy, r, hue, val, dp(10));
            hue = hsv[0]; sat = hsv[1];
            invalidate();
            int color = getColor();
            if (listener != null && color != lastPreviewColor) {
                lastPreviewColor = color;
                listener.onPreview(color);
            }
        }
    }

    // ================= IR output: built-in / USB dongle / audio adapter =================
    UsbDevice findDongle() {
        if (usbManager == null) return null;
        for (UsbDevice d : usbManager.getDeviceList().values())
            if (DongleProtocol.familyOf(d.getVendorId(), d.getProductId()) != DongleProtocol.FAMILY_NONE)
                return d;
        return null;
    }
    String dongleStatus() {
        UsbDevice d = findDongle();
        if (d == null) return "No supported USB IR dongle plugged in";
        int fam = DongleProtocol.familyOf(d.getVendorId(), d.getProductId());
        return DongleProtocol.familyName(fam) + " dongle detected ("
                + String.format(Locale.US, "%04X:%04X", d.getVendorId(), d.getProductId()) + ")"
                + (usbManager.hasPermission(d) ? " — ready" : " — tap to grant USB permission");
    }
    void requestDonglePermission() {
        UsbDevice d = findDongle();
        if (d == null) { toast("Plug in a supported USB-C IR dongle first"); return; }
        if (usbManager.hasPermission(d)) { toast("Dongle already has permission"); return; }
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
        PendingIntent pi = PendingIntent.getBroadcast(this, 0,
                new Intent(USB_PERM_ACTION).setPackage(getPackageName()), flags);
        usbManager.requestPermission(d, pi);
    }
    /** v7.27: heal a stale/invalid ir_output pref. Stored "usb" on a
     *  phone with a built-in blaster and no dongle plugged in (the
     *  Honor 400 Pro tester bug) resets to Auto so the built-in
     *  emitter is used; explicit USB with a dongle present is kept. */
    String irOutputMode() {
        String raw = prefs.getString("ir_output", "auto");
        boolean builtin = hasIr(), dongle = findDongle() != null;
        if (DongleProtocol.irOutputNeedsMigration(raw, builtin, dongle)) {
            prefs.edit().putString("ir_output", "auto").apply();
            return "auto";
        }
        return DongleProtocol.normalizeIrOutput(raw);
    }
    void transmitAny(IrEncoder.Signal sig) throws Exception {
        String mode = irOutputMode();
        String out = DongleProtocol.resolveIrOutput(mode, hasIr(),
                findDongle() != null, ir != null);
        if (out.equals("audio1") || out.equals("audio2")) {
            lastCarrierUsed = sig.carrierHz;
            transmitAudio(sig, out.equals("audio2")); return;
        }
        if (out.equals("usb")) {
            lastCarrierUsed = sig.carrierHz; transmitUsb(sig); return;
        }
        if (out.equals("builtin")) {
            try { lastCarrierUsed = transmitCompat(sig); return; }
            catch (Exception e) {
                // Auto + hasIrEmitter() false-negative: only now may a
                // plugged-in dongle take over. Never USB while the
                // built-in path works.
                if (mode.equals("auto") && !hasIr() && findDongle() != null) {
                    transmitUsb(sig); return;
                }
                if (!hasIr()) throw new Exception(
                        "No IR blaster found on this phone");
                throw e;
            }
        }
        throw new Exception("No IR blaster or USB dongle found — see Settings, IR output");
    }
    void transmitUsb(IrEncoder.Signal sig) throws Exception {
        final UsbDevice dev = findDongle();
        if (dev == null) throw new Exception("No supported USB IR dongle plugged in");
        if (!usbManager.hasPermission(dev)) {
            requestDonglePermission();
            throw new Exception("Grant USB permission, then try again");
        }
        bg(() -> {
            String err = null;
            try { transmitUsbBlocking(dev, sig); }
            catch (Exception e) { err = e.getMessage(); }
            if (err != null) { final String fe = err; onUi(() -> toast("Dongle send failed: " + fe)); }
        });
    }
    void transmitUsbBlocking(UsbDevice dev, IrEncoder.Signal sig) throws Exception {
        int family = DongleProtocol.familyOf(dev.getVendorId(), dev.getProductId());
        UsbInterface iface = null; UsbEndpoint epIn = null, epOut = null;
        for (int i = 0; i < dev.getInterfaceCount() && iface == null; i++) {
            UsbInterface cand = dev.getInterface(i);
            UsbEndpoint in = null, out = null;
            for (int e = 0; e < cand.getEndpointCount(); e++) {
                UsbEndpoint ep = cand.getEndpoint(e);
                if (ep.getType() != UsbConstants.USB_ENDPOINT_XFER_BULK) continue;
                if (ep.getDirection() == UsbConstants.USB_DIR_IN) in = ep; else out = ep;
            }
            if (in != null && out != null) { iface = cand; epIn = in; epOut = out; }
        }
        if (iface == null) throw new Exception("dongle has no bulk endpoints");
        UsbDeviceConnection conn = usbManager.openDevice(dev);
        if (conn == null) throw new Exception("could not open dongle");
        try {
            if (!conn.claimInterface(iface, true)) throw new Exception("could not claim dongle interface");
            byte[] tmp = new byte[Math.max(64, epIn.getMaxPacketSize())];
            while (conn.bulkTransfer(epIn, tmp, tmp.length, 10) > 0) { }
            List<byte[]> frames;
            if (family == DongleProtocol.FAMILY_TIQIAA) {
                byte[] hs = DongleProtocol.tiqiaaHandshake();
                if (conn.bulkTransfer(epOut, hs, hs.length, 250) <= 0)
                    throw new Exception("dongle handshake failed");
                while (conn.bulkTransfer(epIn, tmp, tmp.length, 20) > 0) { }
                frames = DongleProtocol.tiqiaaFrames(sig.pattern);
            } else {
                byte[] ident = DongleProtocol.elkIdentify();
                if (conn.bulkTransfer(epOut, ident, ident.length, 200) != ident.length)
                    throw new Exception("dongle identify failed");
                int subtype = DongleProtocol.ELK_UNKNOWN;
                long deadline = System.currentTimeMillis() + 600;
                while (System.currentTimeMillis() < deadline && subtype == DongleProtocol.ELK_UNKNOWN) {
                    int n = conn.bulkTransfer(epIn, tmp, tmp.length, 150);
                    if (n > 0) subtype = DongleProtocol.elkSubtype(tmp, n);
                }
                if (subtype == DongleProtocol.ELK_UNKNOWN)
                    throw new Exception("ElkSmart dongle didn't identify itself");
                frames = DongleProtocol.elkFrames(subtype,
                        sig.carrierHz > 0 ? sig.carrierHz : 38000, sig.pattern);
            }
            for (byte[] frame : frames) {
                if (conn.bulkTransfer(epOut, frame, frame.length, 400) <= 0)
                    throw new Exception("dongle write failed");
                if (family == DongleProtocol.FAMILY_ELKSMART) Thread.sleep(2);
            }
            long totalUs = 0; for (int v : sig.pattern) totalUs += Math.max(0, v);
            Thread.sleep(Math.min(2000, totalUs / 1000 + 30));
            while (conn.bulkTransfer(epIn, tmp, tmp.length, 20) > 0) { }
        } finally {
            try { conn.releaseInterface(iface); } catch (Exception ignored) {}
            conn.close();
        }
    }
    void transmitAudio(IrEncoder.Signal sig, boolean antiPhase) {
        bg(() -> {
            try {
                short[] pcm = DongleProtocol.audioPcm(
                        sig.carrierHz > 0 ? sig.carrierHz : 38000, sig.pattern, antiPhase);
                int bufSize = Math.max(AudioTrack.getMinBufferSize(DongleProtocol.AUDIO_SAMPLE_RATE,
                        AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT), pcm.length * 2);
                AudioTrack track;
                if (Build.VERSION.SDK_INT >= 21) {
                    track = new AudioTrack(
                            new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_MEDIA)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
                            new AudioFormat.Builder()
                                    .setSampleRate(DongleProtocol.AUDIO_SAMPLE_RATE)
                                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build(),
                            bufSize, AudioTrack.MODE_STATIC,
                            AudioManager.AUDIO_SESSION_ID_GENERATE);
                } else {
                    track = new AudioTrack(AudioManager.STREAM_MUSIC,
                            DongleProtocol.AUDIO_SAMPLE_RATE,
                            AudioFormat.CHANNEL_OUT_STEREO,
                            AudioFormat.ENCODING_PCM_16BIT, bufSize,
                            AudioTrack.MODE_STATIC);
                }
                track.write(pcm, 0, pcm.length);
                if (Build.VERSION.SDK_INT >= 21) track.setVolume(1.0f);
                else track.setStereoVolume(1.0f, 1.0f);
                track.play();
                Thread.sleep(pcm.length / 2 * 1000L / DongleProtocol.AUDIO_SAMPLE_RATE + 120);
                track.stop(); track.release();
            } catch (Exception e) {
                onUi(() -> toast("Audio IR failed: " + e.getMessage()));
            }
        });
    }

    // ================= Smart TVs: first-class network remotes =================
    // No IR blaster needed: Roku / LG webOS / Fire TV / Android TV /
    // Samsung controlled over Wi-Fi. Saved in `saved` as type "Smart TV"
    // with a "smart" {id, platform, ip, mac, on} object; rename/reorder/
    // delete/backup ride the existing device machinery. IR path unchanged.
    void showSmartTvSetup() { showSmartTvSetup(null, null, null); }
    void showSmartTvSetup(String prePlatform, String preIp,
                          String preName) {
        backAction = this::showTypes;
        LinearLayout l = root();
        l.addView(header("Smart TVs", this::showTypes));
        l.addView(text("No IR blaster needed — control a Roku, LG webOS, Fire TV, "
                + "Android/Google TV or Samsung over your Wi-Fi: full remote, "
                + "streaming launch and title search.", 14, SUB, false), lp(-1, -2, 6));
        // Most popular first: Roku, LG, Fire, Android, Samsung.
        final int[] order = {0, 4, 2, 1, 3};
        final String[] chosen = {prePlatform != null
                && !prePlatform.isEmpty() ? prePlatform : "roku"};
        LinearLayout platCard = new LinearLayout(this); platCard.setOrientation(LinearLayout.VERTICAL);
        platCard.setBackground(round(CARD, 24)); platCard.setPadding(dp(10), dp(10), dp(10), dp(10));
        final List<Button> platBtns = new ArrayList<>();
        final List<String> platKeys = new ArrayList<>();
        Runnable paintPlat = () -> {
            for (int j = 0; j < platBtns.size(); j++) {
                boolean sel = platKeys.get(j).equals(chosen[0]);
                platBtns.get(j).setBackground(round(sel ? BLUE : CHIP, 99));
                platBtns.get(j).setTextColor(sel ? onAccent() : INK);
            }
        };
        for (int oi = 0; oi < order.length; oi++) {
            final String key = StreamingProtocol.PLATFORM_KEYS[order[oi]];
            Button b = btn(StreamingProtocol.PLATFORMS[order[oi]], CHIP, INK, 99);
            b.setOnClickListener(v -> { chosen[0] = key; paintPlat.run(); });
            platBtns.add(b); platKeys.add(key);
            platCard.addView(b, lp(-1, dp(50), oi == 0 ? 0 : 8));
        }
        paintPlat.run();
        l.addView(platCard, lp(-1, -2, 16));
        final EditText nameField = new EditText(this); styleInput(nameField);
        nameField.setHint("Name, e.g. Living room TV");
        if (preName != null && !preName.isEmpty()) nameField.setText(preName);
        nameField.setSingleLine(true); nameField.setTextSize(17);
        nameField.setBackground(round(CARD, 18));
        nameField.setPadding(dp(18), dp(16), dp(18), dp(16));
        l.addView(nameField, lp(-1, -2, 14));
        final EditText ipField = new EditText(this); styleInput(ipField);
        ipField.setHint("TV IP address, e.g. 192.168.1.50");
        ipField.setSingleLine(true);
        ipField.setInputType(InputType.TYPE_CLASS_PHONE);
        ipField.setTextSize(17);
        ipField.setBackground(round(CARD, 18));
        ipField.setPadding(dp(18), dp(16), dp(18), dp(16));
        if (preIp != null && !preIp.isEmpty()) ipField.setText(preIp);
        l.addView(ipField, lp(-1, -2, 12));
        final TextView status = text(preIp != null && !preIp.isEmpty()
                ? "Picked from Google Home — tap Pair & save, or Trigger "
                  + "ADB Allow prompt below and tap Allow on the TV."
                : "", 14, SUB, false);
        Button discover = btn("Find TVs on my Wi-Fi", CHIP, INK, 99);
        discover.setOnClickListener(v -> {
            discover.setEnabled(false);
            status.setText("Scanning your Wi-Fi…");
            bg(() -> {
                List<String[]> found = discoverTvs(chosen[0],
                        msg -> onUi(() -> status.setText(msg)));
                onUi(() -> {
                    discover.setEnabled(true);
                    if (found.isEmpty()) {
                        status.setText("No TVs answered. Check the TV is on, on the same "
                                + "Wi-Fi (not a guest network / AP isolation off), and for "
                                + "Android TV that network debugging is on (Settings → System "
                                + "→ About → tap Build 7x → Developer options). Or type its IP "
                                + "above (TV Settings → Network; Fire TV: My Fire TV → About "
                                + "→ Network) and tap Pair & save.");
                        return;
                    }
                    String[] labels = new String[found.size()];
                    for (int i = 0; i < found.size(); i++)
                        labels[i] = found.get(i)[1] + "  •  " + found.get(i)[0];
                    AlertDialog d = themedDialog().setTitle("Found on your Wi-Fi")
                        .setItems(labels, (dd, w) -> {
                            ipField.setText(found.get(w)[0]);
                            if (!found.get(w)[2].isEmpty()) {
                                chosen[0] = found.get(w)[2]; paintPlat.run();
                            }
                            if (nameField.getText().toString().trim().isEmpty())
                                nameField.setText(found.get(w)[1].replaceAll("\\s*\\(.*\\)", ""));
                            status.setText("Picked " + labels[w] + " — now tap Pair & save.");
                        }).create();
                    d.setOnShowListener(dd -> styleOledDialog(d));
                    d.show();
                });
            });
        });
        l.addView(discover, lp(-1, dp(52), 14));
        l.addView(text("Pairing notes: Samsung/LG show an Allow prompt on the TV. "
                + "Android TV (incl. Hauser): same Wi-Fi, TV IP is in Settings → Network. Easiest: Pair with TV code below (no debugging). Or ADB: "
                + "Turn on network debugging: Settings → System → About, tap Build 7 times, "
                + "then Settings → System → Developer options → USB/Network debugging ON; "
                + "accept the Allow prompt on the TV. Fire TV: My Fire TV → Developer Options. "
                + "Roku needs Settings → System → Advanced → Control by mobile apps = Enabled. "
                + "For power-on, enable Wake on LAN / network standby in the TV's settings. "
                + "Note: many Android 13 TVs ship a Bluetooth voice remote and may ignore "
                + "IR except power -- network control is the reliable path for those.",
                13, SUB, false), lp(-1, -2, 12));
        Button save = btn("Pair & save", BLUE, onAccent(), 99);
        save.setOnClickListener(v -> {
            String ip = ipField.getText().toString().trim();
            if (!ip.matches("\\d+\\.\\d+\\.\\d+\\.\\d+")) {
                toast("Find your TV above or enter its IP address"); return;
            }
            String name = nameField.getText().toString().trim();
            if (name.isEmpty()) name = SmartTvProtocol.platformLabel(chosen[0]) + " TV";
            final String fname = name;
            status.setText("Pairing… watch the TV for an Allow prompt.");
            bg(() -> {
                String err = null; int newIdx = -1;
                try {
                    JSONObject s = new JSONObject();
                    s.put("id", java.util.UUID.randomUUID().toString());
                    s.put("platform", chosen[0]); s.put("ip", ip); s.put("on", true);
                    pairTv(s);
                    JSONObject dev = new JSONObject();
                    dev.put("name", fname); dev.put("type", "Smart TV");
                    dev.put("brand", SmartTvProtocol.platformLabel(chosen[0]));
                    dev.put("model", ""); dev.put("buttons", new JSONObject());
                    dev.put("smart", s);
                    saved.add(dev); persistSaved();
                    newIdx = saved.size() - 1;
                } catch (Exception e) { err = e.getMessage(); }
                final String fe = err; final int fi = newIdx;
                onUi(() -> {
                    if (fe == null) { toast("Smart TV added — no blaster needed"); showSmartTvPad(fi); }
                    else status.setText("Pairing failed: " + fe);
                });
            });
        });
        l.addView(save, lp(-1, dp(56), 16));
        Button codePair = btn("Pair Android TV with TV code (no debugging)", CHIP, INK, 99);
        codePair.setTextSize(15);
        codePair.setOnClickListener(v -> {
            String ip = ipField.getText().toString().trim();
            if (!ip.matches("\\d+\\.\\d+\\.\\d+\\.\\d+")) {
                toast("Find your TV above or enter its IP address"); return;
            }
            chosen[0] = "androidtv"; paintPlat.run();
            String name = nameField.getText().toString().trim();
            if (name.isEmpty()) name = "Android TV";
            final String fname = name;
            startAtvCodePairing(ip, status, () -> {
                JSONObject s = new JSONObject();
                try {
                    s.put("id", java.util.UUID.randomUUID().toString());
                    s.put("platform", "androidtv"); s.put("ip", ip);
                    s.put("transport", "remote"); s.put("on", true);
                    JSONObject dev = new JSONObject();
                    dev.put("name", fname); dev.put("type", "Smart TV");
                    dev.put("brand", "Android TV / Google TV");
                    dev.put("model", ""); dev.put("buttons", new JSONObject());
                    dev.put("smart", s);
                    saved.add(dev); persistSaved();
                } catch (Exception ignored) {}
                toast("Smart TV added — paired by TV code");
                showSmartTvPad(saved.size() - 1);
            });
        });
        l.addView(codePair, lp(-1, dp(56), 12));
        Button adbPrompt = btn("Trigger ADB Allow prompt (Google TV)",
                CHIP, INK, 99);
        adbPrompt.setTextSize(15);
        adbPrompt.setOnClickListener(v -> {
            String ip = ipField.getText().toString().trim();
            if (!ip.matches("\\d+\\.\\d+\\.\\d+\\.\\d+")) {
                toast("Find your TV above or enter its IP address"); return;
            }
            if (!"firetv".equals(chosen[0])) {
                chosen[0] = "androidtv"; paintPlat.run();
            }
            status.setText("Sending ADB public key to " + ip
                    + " — watch the TV and tap Allow / Always allow…");
            bg(() -> {
                String msg;
                try { msg = adbTriggerAllowPrompt(ip); }
                catch (Exception e) {
                    msg = "ADB prompt didn't complete: " + e.getMessage();
                }
                final String fm = msg;
                onUi(() -> status.setText(fm));
            });
        });
        l.addView(adbPrompt, lp(-1, dp(56), 12));
        Button reportSetup = btn("Report an issue on GitHub", BLUE, onAccent(), 99);
        reportSetup.setTextSize(15);
        reportSetup.setOnClickListener(v -> reportIssue("Smart TV setup screen"));
        l.addView(reportSetup, lp(-1, dp(50), 10));
        Button shareSetup = btn("Share diagnostics", Color.TRANSPARENT, accentInk(), 99);
        shareSetup.setTextSize(14);
        shareSetup.setOnClickListener(v -> shareDiagnostics("Smart TV setup screen"));
        l.addView(shareSetup, lp(-1, dp(44), 6));
        l.addView(status, lp(-1, -2, 12));
        setContentView(scroll(l));
    }

    Button netBtn(int idx, String action, String label, int bg, int fg) {
        Button b = btn(label, bg, fg, 99); b.setTextSize(16);
        b.setOnClickListener(v -> sendTvKey(idx, action));
        return b;
    }
    IconView netIconBtn(int idx, String action, String kind, String label, int bg, int fg) {
        IconView b = new IconView(this, kind, fg, bg, 99, label);
        b.setContentDescription(label != null ? label : action);
        b.setOnClickListener(v -> sendTvKey(idx, action));
        return b;
    }
    LinearLayout netRocker(int idx, String up, String down, String label) {
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER); col.setBackground(round(CARD, 99));
        col.setPadding(dp(6), dp(8), dp(6), dp(8));
        IconView upV = new IconView(this, "up", INK, Color.TRANSPARENT, 99, null);
        upV.iconScale = 0.20f;
        upV.setOnClickListener(v -> sendTvKey(idx, up));
        TextView lab = text(label, 13, SUB, true); lab.setGravity(Gravity.CENTER);
        IconView downV = new IconView(this, "down", INK, Color.TRANSPARENT, 99, null);
        downV.iconScale = 0.20f;
        downV.setOnClickListener(v -> sendTvKey(idx, down));
        col.addView(upV, new LinearLayout.LayoutParams(dp(104), dp(42)));
        col.addView(lab);
        col.addView(downV, new LinearLayout.LayoutParams(dp(104), dp(42)));
        return col;
    }
    void netChipRow(LinearLayout l, int idx, String[][] actions) {
        LinearLayout row = row();
        for (int i = 0; i < actions.length; i++) {
            Button b = netBtn(idx, actions[i][0], actions[i][1], CARD, INK);
            b.setTextSize(14); b.setPadding(dp(2), dp(6), dp(2), dp(6));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(54), 1);
            if (i > 0) p.leftMargin = dp(8);
            b.setLayoutParams(p); row.addView(b);
        }
        l.addView(row, lp(-1, -2, 14));
    }

    // ---------- TV screen grab / preview (v7.15, bottom v7.17) ----------
    /** Card at the bottom of a TV pad showing what's on the TV screen.
     *  Fire/Android: real ADB screencap PNG. LG: SSAP executeOneShot
     *  image. Roku: no retail screenshot API, so active app + playback
     *  state + app icon instead. Samsung: honest no-capture note.
     *  auto=true grabs once when the pad opens (Smart TV pad); the
     *  linked-IR pad waits for a tap so opening it never prompts. */
    void addScreenGrabCard(LinearLayout l, JSONObject smart, boolean auto) {
        if (smart == null) return;
        String platform = smart.optString("platform");
        int support = SmartTvProtocol.screenGrabSupport(platform);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(CARD, 24));
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        card.addView(text(support == 1 ? "What's on" : "TV screen",
                17, INK, true));
        final TextView status = text(
                support == 2 ? "See what's on the TV right now."
                : support == 1 ? "Roku doesn't allow screenshots, so this "
                        + "shows the open app and playback state."
                : "Samsung TVs don't offer a screen-capture API to "
                        + "remote apps, so there's no preview for this TV.",
                13, SUB, false);
        card.addView(status, lp(-1, -2, 4));
        if (support == 0) { l.addView(card, lp(-1, -2, 18)); return; }
        final ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        img.setBackground(round(CHIP, 16));
        img.setContentDescription("TV screen preview");
        card.addView(img, lp(-1, dp(190), 12));
        final Bitmap[] held = new Bitmap[1];
        img.setOnClickListener(v -> {
            if (held[0] == null) return;
            ImageView big = new ImageView(this);
            big.setImageBitmap(held[0]);
            big.setScaleType(ImageView.ScaleType.FIT_CENTER);
            big.setBackgroundColor(Color.BLACK);
            AlertDialog d = themedDialog().setView(big)
                    .setPositiveButton("Close", null).create();
            d.setOnShowListener(dd -> styleOledDialog(d));
            d.show();
        });
        final Button grab = btn(support == 1 ? "Check what's on"
                : "Grab screen", BLUE, onAccent(), 99);
        grab.setOnClickListener(v -> runScreenGrab(smart, img, status,
                grab, held));
        card.addView(grab, lp(-1, dp(50), 12));
        l.addView(card, lp(-1, -2, 18));
        if (auto) ui.postDelayed(() -> {
            if (!activityGone()) runScreenGrab(smart, img, status,
                    grab, held);
        }, 500);
    }
    void runScreenGrab(JSONObject smart, ImageView img, TextView status,
                       Button grab, Bitmap[] held) {
        if (!grab.isEnabled()) return;
        grab.setEnabled(false);
        String platform = smart.optString("platform");
        grab.setText(SmartTvProtocol.screenGrabSupport(platform) == 1
                ? "Checking…" : "Grabbing…");
        bg(() -> {
            Bitmap bmp = null; String note = null, err = null;
            try {
                Object[] res = screenGrabBlocking(smart);
                bmp = (Bitmap) res[0]; note = (String) res[1];
            } catch (Exception e) {
                err = e.getMessage() == null ? "TV didn't answer"
                        : e.getMessage();
            }
            final Bitmap fb = bmp; final String fn = note, fe = err;
            onUi(() -> {
                grab.setEnabled(true);
                grab.setText(SmartTvProtocol.screenGrabSupport(platform) == 1
                        ? "Check again" : "Refresh grab");
                if (fe != null) {
                    status.setText("Couldn't grab: " + fe);
                    return;
                }
                if (fb != null) { held[0] = fb; img.setImageBitmap(fb); }
                status.setText(fn == null ? "" : fn);
            });
        });
    }
    /** Returns {Bitmap or null, status note}. Blocking; bg thread. */
    Object[] screenGrabBlocking(JSONObject smart) throws Exception {
        String platform = smart.optString("platform");
        String ip = smart.optString("ip");
        switch (platform) {
            case "firetv": case "androidtv": {
                if (isRemoteTransport(smart)) throw new Exception(
                        "screen grab needs ADB debugging; this TV is paired "
                        + "by TV code (controls still work)");
                byte[] png = null;
                try {
                    png = SmartTvProtocol.extractPng(
                            adbExecBytes(ip, "screencap -p"));
                } catch (Exception ignored) {}
                if (png == null) png = SmartTvProtocol.extractPng(
                        adbShellBytes(ip, "screencap -p"));
                if (png == null) throw new Exception(
                        "TV returned no image — is it on? Protected "
                        + "video can also block capture");
                Bitmap bmp = decodePreview(png);
                if (bmp == null) throw new Exception(
                        "TV image couldn't be read");
                return new Object[]{bmp, "Grabbed just now — tap the "
                        + "image to enlarge. Protected video may show "
                        + "black."};
            }
            case "lg": {
                String key = loadSecret("tv_" + smart.optString("id"));
                String uri = null; Exception last = null;
                String[] payloads = {
                    "{\"method\":\"DISPLAY\",\"format\":\"JPG\","
                            + "\"width\":960,\"height\":540}",
                    "{}",
                    "{\"method\":\"SCREEN_WITH_SOURCE_VIDEO\","
                            + "\"format\":\"JPG\"}"};
                for (String p : payloads) {
                    try {
                        String resp = lgRequestBody(ip, key,
                                "ssap://tv/executeOneShot", p);
                        uri = SmartTvProtocol.parseLgImageUri(resp);
                        if (uri != null) break;
                    } catch (Exception e) { last = e; }
                }
                if (uri == null) throw new Exception(last != null
                        ? "this LG refused screen capture (some models "
                                + "do) — " + last.getMessage()
                        : "this LG refused screen capture (some models do)");
                // Pin the fetch to the paired TV, whatever host the
                // TV put in the URI.
                URL u = new URL(uri);
                String pinned = u.getProtocol() + "://" + ip
                        + (u.getPort() > 0 ? ":" + u.getPort() : "")
                        + u.getFile();
                Bitmap bmp = decodePreview(httpBytes(pinned));
                if (bmp == null) throw new Exception(
                        "TV image couldn't be read");
                return new Object[]{bmp, "Grabbed just now — tap the "
                        + "image to enlarge. Protected video may show "
                        + "black."};
            }
            case "roku": {
                HttpRes appRes = http("GET", "http://" + ip
                        + ":8060/query/active-app", null, null);
                if (appRes.code >= 400) throw new Exception(
                        "Roku rejected the query (" + appRes.code
                        + ") — enable Control by mobile apps");
                String parsed = SmartTvProtocol.rokuActiveApp(appRes.body);
                String[] parts = parsed.split("\\|", -1);
                String appId = parts.length > 0 ? parts[0].trim() : "";
                String appName = parts.length > 1 ? parts[1].trim() : "";
                boolean saver = SmartTvProtocol.rokuScreensaver(parsed);
                StringBuilder note = new StringBuilder();
                note.append(saver ? "Screensaver"
                        : appName.isEmpty() ? "Home screen" : appName);
                try {
                    HttpRes mp = http("GET", "http://" + ip
                            + ":8060/query/media-player", null, null);
                    String[] m = SmartTvProtocol.rokuMediaPlayer(mp.body)
                            .split("\\|", -1);
                    if (m.length >= 4 && !m[0].isEmpty()) {
                        String state = m[0].equals("play") ? "playing"
                                : m[0].equals("pause") ? "paused" : m[0];
                        note.append("  •  ").append(state);
                        String clk = SmartTvProtocol.mediaClock(m[1], m[2]);
                        if (!clk.isEmpty()) note.append("  •  ").append(clk);
                        if ("true".equals(m[3])) note.append("  •  live");
                    }
                } catch (Exception ignored) {}
                note.append("\nRoku doesn't allow screenshots — app and "
                        + "playback info only.");
                Bitmap bmp = null;
                if (!appId.isEmpty()) {
                    try {
                        bmp = decodePreview(httpBytes("http://" + ip
                                + ":8060/query/icon/"
                                + URLEncoder.encode(appId, "UTF-8")));
                    } catch (Exception ignored) {}
                }
                return new Object[]{bmp, note.toString()};
            }
            default:
                throw new Exception("no screen capture for this TV");
        }
    }
    /** Decode a TV image downsampled to preview size (a 4K PNG at
     *  full size can OOM older phones). */
    Bitmap decodePreview(byte[] data) {
        if (data == null || data.length == 0) return null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        if (bounds.outWidth <= 0) return null;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        int sample = 1;
        while (bounds.outWidth / (sample * 2) >= 1280) sample *= 2;
        opts.inSampleSize = sample;
        return BitmapFactory.decodeByteArray(data, 0, data.length, opts);
    }


    // ---------- Roku pad (v7.62): official-Roku layout, user accent ----------
    Button rokuBtn(int idx, String label, String action) {
        Button b = btn(label, CARD, INK, 18); b.setTextSize(16);
        b.setOnClickListener(v -> sendTvKey(idx, action));
        return b;
    }
    void rokuRow(LinearLayout l, int idx, String[][] pairs) {
        LinearLayout row = row();
        for (int i = 0; i < pairs.length; i++) {
            Button b = rokuBtn(idx, pairs[i][1], pairs[i][0]);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(58), 1);
            if (i > 0) p.leftMargin = dp(12);
            b.setLayoutParams(p); row.addView(b);
        }
        l.addView(row, lp(-1, -2, 12));
    }
    void rokuTextDialog(int idx, boolean search) {
        final EditText et = new EditText(this); styleInput(et);
        et.setHint(search ? "Search Roku…" : "Type for the TV…");
        et.setSingleLine(true);
        AlertDialog d = themedDialog()
            .setTitle(search ? "Search on Roku" : "Roku keyboard")
            .setView(et)
            .setPositiveButton(search ? "Search" : "Send", (dd, w) -> {
                String t = et.getText().toString().trim();
                if (t.isEmpty()) { toast("Type something first"); return; }
                if (!search) { sendTvText(idx, t); return; }
                JSONObject smart = saved.get(idx).optJSONObject("smart");
                String ip = smart != null ? smart.optString("ip") : "";
                bg(() -> {
                    String err = null;
                    try {
                        HttpRes res = http("POST",
                            StreamingProtocol.rokuSearchUrl(ip, t), "", null);
                        if (res.code >= 400) err = "Roku rejected search (" + res.code + ")";
                    } catch (Exception e) { err = e.getMessage(); }
                    final String fe = err;
                    onUi(() -> toast(fe == null ? "Searching Roku for \u201c" + t + "\u201d"
                            : "TV said no: " + fe));
                });
            })
            .setNegativeButton("Cancel", null).create();
        d.setOnShowListener(dd -> styleOledDialog(d));
        d.show();
    }
    /** My Roku: installed channels from ECP /query/apps, tap to launch. */
    void showRokuApps(int idx) {
        JSONObject smart = saved.get(idx).optJSONObject("smart");
        String ip = smart != null ? smart.optString("ip") : "";
        toast("Loading Roku channels…");
        bg(() -> {
            List<String[]> apps;
            try {
                HttpRes res = http("GET", "http://" + ip + ":8060/query/apps", null, null);
                apps = StreamingProtocol.parseRokuApps(res.body);
            } catch (Exception e) { apps = new ArrayList<>(); }
            final List<String[]> found = apps;
            onUi(() -> {
                if (found.isEmpty()) { toast("No channels answered — Roku on and same Wi-Fi?"); return; }
                String[] names = new String[found.size()];
                for (int i = 0; i < found.size(); i++) names[i] = found.get(i)[1];
                AlertDialog d = themedDialog().setTitle("My Roku — channels")
                    .setItems(names, (dd, w) -> bg(() -> {
                        try { http("POST", "http://" + ip + ":8060/launch/"
                                + found.get(w)[0], "", null); }
                        catch (Exception ignored) {}
                        onUi(() -> toast("Launching " + found.get(w)[1]));
                    })).create();
                d.setOnShowListener(dd -> styleOledDialog(d));
                d.show();
            });
        });
    }

    /** One pill button in a Roku row: vector icon (or text) on CARD. */
    View rokuPill(int idx, String icon, String label, String action, String desc) {
        if (icon != null) {
            IconView iv = new IconView(this, icon, INK, CARD, 14, null);
            iv.iconScale = 0.34f; iv.setContentDescription(desc);
            iv.setOnClickListener(v -> sendTvKey(idx, action));
            return iv;
        }
        Button b = btn(label, CARD, INK, 14); b.setTextSize(15);
        b.setSingleLine(true); b.setMaxLines(1);
        letterSpacing(b, 0.14f); b.setContentDescription(desc);
        b.setOnClickListener(v -> sendTvKey(idx, action));
        return b;
    }
    /** Row of equal pill buttons, official-Roku proportions. */
    void rokuPillRow(LinearLayout l, View[] cells, int topMargin) {
        LinearLayout row = row();
        for (int i = 0; i < cells.length; i++) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(50), 1);
            if (i > 0) p.leftMargin = dp(12);
            cells[i].setLayoutParams(p); row.addView(cells[i]);
        }
        l.addView(row, lp(-1, -2, topMargin));
    }
    /** Joined cross D-pad like the official Roku remote: one accent
     *  shape with concave corners, chevrons at the arm tips, and a
     *  circular outlined OK in the middle. Touch zones: OK circle,
     *  else nearest arm by angle. Colors follow the user's accent. */
    class RokuCrossView extends View {
        final int idx; final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        String pressed = null;
        RokuCrossView(Context c, int idx) { super(c); this.idx = idx;
            setClickable(true); setFocusable(true);
            setContentDescription("Direction pad with OK"); }
        float arm() { return Math.min(getWidth(), getHeight()) / 3f; }
        String zone(float x, float y) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, a = arm();
            float dx = x - cx, dy = y - cy;
            if (dx * dx + dy * dy <= (a * 0.52f) * (a * 0.52f)) return "ok";
            if (Math.abs(dx) > a * 0.5f && Math.abs(dy) > a * 0.5f) return null; // concave corner
            return Math.abs(dx) > Math.abs(dy) ? (dx < 0 ? "left" : "right")
                    : (dy < 0 ? "up" : "down");
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pressed = zone(e.getX(), e.getY()); invalidate();
                    return pressed != null;
                case MotionEvent.ACTION_MOVE:
                    if (pressed == null) return false;
                    String z = zone(e.getX(), e.getY());
                    if (z != null && !z.equals(pressed)) { pressed = z; invalidate(); }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (pressed != null) {
                        sendTvKey(idx, pressed);
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        performClick();
                    }
                    pressed = null; invalidate(); return true;
                case MotionEvent.ACTION_CANCEL:
                    pressed = null; invalidate(); return true;
                default: return super.onTouchEvent(e);
            }
        }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), a = arm();
            float cx = w / 2f, cy = h / 2f, x0 = cx - a * 1.5f, y0 = cy - a * 1.5f;
            float r = a * 0.22f, c = a * 0.16f; // outer radius, concave radius
            Path cross = new Path();
            // clockwise from top arm top-left, concave arcs at inner corners
            cross.moveTo(x0 + a + r, y0);
            cross.lineTo(x0 + 2 * a - r, y0); cross.quadTo(x0 + 2 * a, y0, x0 + 2 * a, y0 + r);
            cross.lineTo(x0 + 2 * a, y0 + a - c);
            cross.quadTo(x0 + 2 * a, y0 + a, x0 + 2 * a + c, y0 + a);
            cross.lineTo(x0 + 3 * a - r, y0 + a); cross.quadTo(x0 + 3 * a, y0 + a, x0 + 3 * a, y0 + a + r);
            cross.lineTo(x0 + 3 * a, y0 + 2 * a - r); cross.quadTo(x0 + 3 * a, y0 + 2 * a, x0 + 3 * a - r, y0 + 2 * a);
            cross.lineTo(x0 + 2 * a + c, y0 + 2 * a);
            cross.quadTo(x0 + 2 * a, y0 + 2 * a, x0 + 2 * a, y0 + 2 * a + c);
            cross.lineTo(x0 + 2 * a, y0 + 3 * a - r); cross.quadTo(x0 + 2 * a, y0 + 3 * a, x0 + 2 * a - r, y0 + 3 * a);
            cross.lineTo(x0 + a + r, y0 + 3 * a); cross.quadTo(x0 + a, y0 + 3 * a, x0 + a, y0 + 3 * a - r);
            cross.lineTo(x0 + a, y0 + 2 * a + c);
            cross.quadTo(x0 + a, y0 + 2 * a, x0 + a - c, y0 + 2 * a);
            cross.lineTo(x0 + r, y0 + 2 * a); cross.quadTo(x0, y0 + 2 * a, x0, y0 + 2 * a - r);
            cross.lineTo(x0, y0 + a + r); cross.quadTo(x0, y0 + a, x0 + r, y0 + a);
            cross.lineTo(x0 + a - c, y0 + a);
            cross.quadTo(x0 + a, y0 + a, x0 + a, y0 + a - c);
            cross.lineTo(x0 + a, y0 + r); cross.quadTo(x0 + a, y0, x0 + a + r, y0);
            cross.close();
            int accent = accentInk();
            p.setStyle(Paint.Style.FILL); p.setShader(new LinearGradient(0, y0, 0, y0 + 3 * a,
                    blend(accent, Color.WHITE, darkMode ? 0.88f : 0.92f),
                    blend(accent, Color.BLACK, darkMode ? 0.82f : 0.88f), Shader.TileMode.CLAMP));
            cv.drawPath(cross, p); p.setShader(null);
            // pressed arm highlight, clipped to the cross
            if (pressed != null) {
                cv.save(); cv.clipPath(cross);
                p.setColor(0x33000000);
                if (pressed.equals("ok")) cv.drawCircle(cx, cy, a * 0.52f, p);
                else if (pressed.equals("up")) cv.drawRect(cx - a / 2, y0, cx + a / 2, cy - a / 2, p);
                else if (pressed.equals("down")) cv.drawRect(cx - a / 2, cy + a / 2, cx + a / 2, y0 + 3 * a, p);
                else if (pressed.equals("left")) cv.drawRect(x0, cy - a / 2, cx - a / 2, cy + a / 2, p);
                else cv.drawRect(cx + a / 2, cy - a / 2, x0 + 3 * a, cy + a / 2, p);
                cv.restore();
            }
            int fg = onAccent();
            // chevrons near arm tips
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND); p.setStrokeWidth(a * 0.055f); p.setColor(fg);
            float t = a * 0.30f, g = a * 0.16f; // tip inset, chevron half-width
            Path ch = new Path();
            ch.moveTo(cx - g, y0 + t + g * 0.8f); ch.lineTo(cx, y0 + t); ch.lineTo(cx + g, y0 + t + g * 0.8f);
            ch.moveTo(cx - g, y0 + 3 * a - t - g * 0.8f); ch.lineTo(cx, y0 + 3 * a - t); ch.lineTo(cx + g, y0 + 3 * a - t - g * 0.8f);
            ch.moveTo(x0 + t + g * 0.8f, cy - g); ch.lineTo(x0 + t, cy); ch.lineTo(x0 + t + g * 0.8f, cy + g);
            ch.moveTo(x0 + 3 * a - t - g * 0.8f, cy - g); ch.lineTo(x0 + 3 * a - t, cy); ch.lineTo(x0 + 3 * a - t - g * 0.8f, cy + g);
            cv.drawPath(ch, p);
            // OK: outlined circle + label
            p.setStrokeWidth(Math.max(1.5f, a * 0.018f));
            p.setColor((fg & 0x00FFFFFF) | 0xB3000000);
            cv.drawCircle(cx, cy, a * 0.52f, p);
            p.setStyle(Paint.Style.FILL); p.setColor(fg);
            p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(a * 0.34f);
            Paint.FontMetrics fm = p.getFontMetrics();
            cv.drawText("OK", cx, cy - (fm.ascent + fm.descent) / 2f, p);
            p.setTextAlign(Paint.Align.LEFT);
        }
    }
    void addRokuControls(LinearLayout l, int idx, TextView connStatus) {
        int accent = accentInk();
        // icon row like the official Roku remote: search / keyboard /
        // apps / settings + power -- icons only, so nothing wraps at
        // large font scales; descriptions carry the labels.
        LinearLayout icons = row(); icons.setGravity(Gravity.CENTER_VERTICAL);
        String[] kinds = {"search", "keyboard", "apps", "gear"};
        String[] descs = {"Search Roku", "Roku keyboard", "My Roku channels", "Settings"};
        for (int i = 0; i < kinds.length; i++) {
            final int which = i;
            IconView iv = new IconView(this, kinds[i], INK, Color.TRANSPARENT, 99, null);
            iv.iconScale = 0.30f; iv.setContentDescription(descs[i]);
            iv.setOnClickListener(v -> {
                if (which == 0) rokuTextDialog(idx, true);
                else if (which == 1) rokuTextDialog(idx, false);
                else if (which == 2) showRokuApps(idx);
                else showSettings();
            });
            iv.setLayoutParams(new LinearLayout.LayoutParams(0, dp(48), 1));
            icons.addView(iv);
        }
        IconView power = new IconView(this, "power", RED, Color.TRANSPARENT, 99, null);
        power.iconScale = 0.30f; power.setContentDescription("Power");
        power.setLayoutParams(new LinearLayout.LayoutParams(0, dp(48), 1));
        power.setOnClickListener(v -> smartTvPower(idx, connStatus));
        icons.addView(power);
        l.addView(icons, lp(-1, -2, 4));
        rokuPillRow(l, new View[]{
                rokuPill(idx, "backarrow", null, "back", "Back"),
                rokuPill(idx, null, "GUIDE", "guide", "Guide"),
                rokuPill(idx, "home", null, "home", "Home")}, 8);
        // joined cross D-pad in the user's accent (not fixed purple)
        RokuCrossView cross = new RokuCrossView(this, idx);
        int crossDp = 214;
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(crossDp), dp(crossDp));
        cp.gravity = Gravity.CENTER_HORIZONTAL; cp.topMargin = dp(16);
        cross.setLayoutParams(cp);
        l.addView(cross);
        rokuPillRow(l, new View[]{
                rokuPill(idx, "replay", null, "replay", "Instant replay"),
                rokuPill(idx, "asterisk", null, "options", "Options"),
                rokuPill(idx, null, "Input", "input", "Input")}, 16);
        rokuPillRow(l, new View[]{
                rokuPill(idx, "rew", null, "rew", "Rewind"),
                rokuPill(idx, "playpause", null, "play", "Play or pause"),
                rokuPill(idx, "ff", null, "ff", "Fast forward")}, 10);
        rokuPillRow(l, new View[]{
                rokuPill(idx, "mute", null, "mute", "Mute"),
                rokuPill(idx, "voldown", null, "voldown", "Volume down"),
                rokuPill(idx, "volup", null, "volup", "Volume up")}, 10);
        rokuPillRow(l, new View[]{
                rokuPill(idx, null, "CH \u2212", "chdown", "Channel down"),
                rokuPill(idx, null, "CH +", "chup", "Channel up")}, 10);
        // My Roku sheet, like the official app's bottom card
        LinearLayout my = new LinearLayout(this); my.setOrientation(LinearLayout.VERTICAL);
        my.setBackground(round(CARD, 26)); my.setPadding(dp(20), dp(10), dp(20), dp(18));
        View handle = new View(this); handle.setBackground(round(SUB, 99));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(dp(52), dp(5));
        hp.gravity = Gravity.CENTER_HORIZONTAL; handle.setLayoutParams(hp);
        my.addView(handle);
        my.addView(text("My Roku", 28, INK, true), lp(-1, -2, 12));
        my.addView(text("Shortcuts, channels & search", 15, accent, true), lp(-1, -2, 2));
        my.addView(text("From your Roku itself. Voice search and private "
                + "listening aren't exposed by Roku's local control, so "
                + "those stay in the official Roku app.",
                13, SUB, false), lp(-1, -2, 6));
        Button apps = btn("Channels & shortcuts", accent, onAccent(), 18);
        apps.setOnClickListener(v -> showRokuApps(idx));
        my.addView(apps, lp(-1, dp(54), 14));
        Button search = btn("Search Roku", CHIP, INK, 18);
        search.setOnClickListener(v -> rokuTextDialog(idx, true));
        my.addView(search, lp(-1, dp(54), 10));
        l.addView(my, lp(-1, -2, 22));
    }

    void showSmartTvPad(int idx) {
        backAction = this::showHome;
        JSONObject r = saved.get(idx);
        JSONObject smart = r.optJSONObject("smart");
        String platform = smart != null ? smart.optString("platform") : "";
        LinearLayout l = root();
        LinearLayout padHead = row(); padHead.setGravity(Gravity.CENTER_VERTICAL);
        IconView padBack = new IconView(this, "back", INK, Color.TRANSPARENT, 99, null);
        padBack.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        padBack.setContentDescription("Back");
        padBack.setOnClickListener(v -> { pendingNavDir = AnimProtocol.DIR_BACK; showHome(); });
        padHead.addView(padBack);
        TextView padTitle = fitTitle(r.optString("name"), 26, INK);
        padTitle.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        padTitle.setContentDescription("Rename " + r.optString("name"));
        padTitle.setOnClickListener(v -> renameDevice(idx, keepingScroll(() -> showSmartTvPad(idx))));
        padHead.addView(padTitle);
        IconView pencil = new IconView(this, "pencil", accentInk(), Color.TRANSPARENT, 99, null);
        pencil.iconScale = 0.27f;
        pencil.setLayoutParams(new LinearLayout.LayoutParams(dp(52), dp(52)));
        pencil.setContentDescription("Rename device");
        pencil.setOnClickListener(v -> renameDevice(idx, keepingScroll(() -> showSmartTvPad(idx))));
        padHead.addView(pencil);
        l.addView(padHead);
        final TextView connStatus = text("Smart TV  •  "
                + SmartTvProtocol.platformLabel(platform) + "  •  "
                + (smart != null ? smart.optString("ip") : "") + "  •  checking…",
                14, SUB, false);
        l.addView(connStatus, lp(-1, -2, 4));
        if ("roku".equals(platform)) {
            addRokuControls(l, idx, connStatus);
        } else {
        // top row power / input / mute
        LinearLayout top = row();
        IconView power = new IconView(this, "power", Color.WHITE, RED, 99, "Power");
        power.setContentDescription("Power");
        power.setOnClickListener(v -> smartTvPower(idx, connStatus));
        power.setLayoutParams(new LinearLayout.LayoutParams(0, dp(48), 1)); top.addView(power);
        Button input = netBtn(idx, "input", "Input", CARD, INK);
        LinearLayout.LayoutParams ip2 = new LinearLayout.LayoutParams(0, dp(56), 1);
        ip2.leftMargin = dp(12); input.setLayoutParams(ip2); top.addView(input);
        IconView mute = netIconBtn(idx, "mute", "mute", "Mute", CARD, INK);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(0, dp(56), 1);
        mp.leftMargin = dp(12); mute.setLayoutParams(mp); top.addView(mute);
        l.addView(top, lp(-1, -2, 20));
        // VOL + CH rockers
        LinearLayout rocks = row(); rocks.setGravity(Gravity.CENTER);
        rocks.addView(netRocker(idx, "volup", "voldown", "VOL"));
        LinearLayout ch = netRocker(idx, "chup", "chdown", "CH");
        LinearLayout.LayoutParams chp = new LinearLayout.LayoutParams(-2, -2);
        chp.leftMargin = dp(36); ch.setLayoutParams(chp); rocks.addView(ch);
        l.addView(rocks, lp(-1, -2, 20));
        // D-pad: circular Roku-style disc (same as IR pad, v7.21)
        l.addView(circularDpad(
                () -> sendTvKey(idx, "up"), () -> sendTvKey(idx, "left"),
                () -> sendTvKey(idx, "ok"), () -> sendTvKey(idx, "right"),
                () -> sendTvKey(idx, "down")), dpadParams());
        netChipRow(l, idx, new String[][]{{"back", "Back"}, {"home", "Home"},
                {"menu", "Menu"}, {"info", "Info"}, {"guide", "Guide"}});
        netChipRow(l, idx, new String[][]{{"rew", "Rew"}, {"play", "Play"},
                {"pause", "Pause"}, {"ff", "FF"}, {"stop", "Stop"}});
        // number pad
        String[][] nums = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {"-", "0", "Enter"}};
        for (String[] rowNums : nums) {
            LinearLayout nrow = row();
            for (int i = 0; i < 3; i++) {
                final String n = rowNums[i];
                Button b = btn(n, CARD, INK, 99); b.setTextSize(19);
                b.setOnClickListener(v -> sendTvKey(idx,
                        n.equals("Enter") ? "enter" : n.equals("-") ? "back" : "digit" + n));
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(56), 1);
                if (i > 0) p.leftMargin = dp(12);
                b.setLayoutParams(p); nrow.addView(b);
            }
            l.addView(nrow, lp(-1, -2, 12));
        }
        }
        // keyboard text entry where the platform supports it
        if (SmartTvProtocol.supportsTextEntry(platform)) {
            LinearLayout kbCard = new LinearLayout(this); kbCard.setOrientation(LinearLayout.VERTICAL);
            kbCard.setBackground(round(CARD, 24)); kbCard.setPadding(dp(18), dp(16), dp(18), dp(16));
            kbCard.addView(text("Keyboard", 17, INK, true));
            kbCard.addView(text("Type here, send it to the TV's search/text field.",
                    13, SUB, false), lp(-1, -2, 4));
            LinearLayout kbRow = row(); kbRow.setGravity(Gravity.CENTER_VERTICAL);
            final EditText kb = new EditText(this); styleInput(kb);
            kb.setHint("Text for the TV…"); kb.setSingleLine(true); kb.setTextSize(15);
            kb.setBackground(round(CHIP, 99)); kb.setPadding(dp(14), dp(10), dp(10), dp(10));
            kb.setLayoutParams(new LinearLayout.LayoutParams(0, dp(52), 1));
            kbRow.addView(kb);
            Button sendText = btn("Send", BLUE, onAccent(), 99);
            LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(dp(92), dp(52));
            stp.leftMargin = dp(10); sendText.setLayoutParams(stp);
            sendText.setOnClickListener(v -> {
                String t = kb.getText().toString().trim();
                if (t.isEmpty()) { toast("Type something first"); return; }
                sendTvText(idx, t);
            });
            kbRow.addView(sendText);
            kbCard.addView(kbRow, lp(-1, -2, 12));
            l.addView(kbCard, lp(-1, -2, 18));
        }
        // streaming launch + search (shared with IR TV pads)
        addStreamingSection(l, idx, r);
        // connection / rediscovery
        LinearLayout conn = new LinearLayout(this); conn.setOrientation(LinearLayout.VERTICAL);
        conn.setBackground(round(CARD, 24)); conn.setPadding(dp(18), dp(16), dp(18), dp(16));
        conn.addView(text("Connection", 17, INK, true));
        conn.addView(text("TV not responding? It may have a new IP address (routers "
                + "reassign them), be asleep, or be on another Wi-Fi. Rediscover it, "
                + "or re-pair. Power-on needs Wake on LAN / network standby enabled "
                + "in TV settings — wired Ethernet wakes most reliably.",
                13, SUB, false), lp(-1, -2, 4));
        Button rediscover = btn("Find TV again (IP changed)", CHIP, INK, 99);
        rediscover.setOnClickListener(v -> rediscoverSmartTv(idx, connStatus));
        conn.addView(rediscover, lp(-1, dp(50), 14));
        if ("androidtv".equals(platform) || "firetv".equals(platform)) {
            Button adbPrompt = btn("Trigger ADB Allow prompt", CHIP, INK, 99);
            adbPrompt.setOnClickListener(v -> {
                toast("Watch the TV — tap Allow / Always allow");
                bg(() -> {
                    String msg;
                    try { msg = adbTriggerAllowPrompt(smart.optString("ip")); }
                    catch (Exception e) {
                        msg = "ADB prompt didn't complete: " + e.getMessage();
                    }
                    final String fm = msg;
                    onUi(() -> { toast(fm); connStatus.setText(fm); });
                });
            });
            conn.addView(adbPrompt, lp(-1, dp(50), 10));
        }
        Button repair = btn("Re-pair / change TV", Color.TRANSPARENT, accentInk(), 99);
        repair.setTextSize(14);
        repair.setOnClickListener(v -> showLinkTv(idx));
        conn.addView(repair, lp(-1, dp(44), 6));
        l.addView(conn, lp(-1, -2, 18));
        // What's on / screen grab at the bottom, below controls,
        // streaming and connection (auto-grabs once on open).
        boolean autoGrab = smart != null && (
                "roku".equals(platform) || isRemoteTransport(smart)
                        || isAdbTrusted(smart.optString("ip")));
        addScreenGrabCard(l, smart, autoGrab);
        setContentView(scroll(l));
        // live connection probe
        if (smart != null) bg(() -> {
            String st = probeSmartTv(smart);
            onUi(() -> connStatus.setText("Smart TV  •  "
                    + SmartTvProtocol.platformLabel(platform) + "  •  "
                    + smart.optString("ip") + "  •  " + st));
        });
    }

    String probeSmartTv(JSONObject smart) {
        String platform = smart.optString("platform"), ip = smart.optString("ip");
        try {
            switch (platform) {
                case "roku": {
                    HttpRes res = http("GET", "http://" + ip + ":8060/query/device-info", null, null);
                    if (res.code == 200 && res.body.contains("device-info")) {
                        String pm = xmlTag(res.body, "power-mode");
                        boolean on = SmartTvProtocol.rokuState(pm,
                                rokuActiveAppXml(ip)) == 1;
                        try { smart.put("on", on); } catch (Exception ignored) {}
                        persistSaved();
                        return on ? "● connected" : "○ standby (power button wakes it)";
                    }
                    return "○ not answering — check Wi-Fi / Control by mobile apps";
                }
                case "samsung": {
                    HttpRes res = http("GET", "http://" + ip + ":8001/api/v2/", null, null);
                    return res.code == 200 ? "● connected"
                            : "○ not answering — TV may be off or on another Wi-Fi";
                }
                case "lg":
                    return (portOpen(ip, 3001, 900) || portOpen(ip, 3000, 900))
                            ? "● connected" : "○ not answering — TV may be off (Wake on LAN to wake)";
                default: {
                    if (isRemoteTransport(smart)) {
                        byte[][] id = atvIdentity();
                        Integer st = AtvRemoteClient.probeStarted(ip, id[0], id[1]);
                        String vol = AtvRemoteClient.volumeLine();
                        return st == null ? "○ not answering — same Wi-Fi? TV on?"
                                : st == 1 ? "● connected (TV code pairing)"
                                        + (vol.isEmpty() ? "" : "  •  " + vol)
                                : "○ standby (power button wakes it)";
                    }
                    // v7.59: never trigger an ADB Allow prompt just from
                    // opening the pad. Untrusted TVs wait for Power or a
                    // remote button press; trusted TVs check quietly.
                    if (!isAdbTrusted(ip)) {
                        return "○ ADB not paired yet — tap Power or a remote button to connect";
                    }
                    String out = adbShellQuiet(ip, "echo couchcommander");
                    return (out != null && out.contains("couchcommander"))
                            ? "● connected"
                            : "○ standby or unreachable — tap Power to wake";
                }
            }
        } catch (Exception e) {
            return "○ unreachable — same Wi-Fi? TV on? Try Find TV again below";
        }
    }

    void rediscoverSmartTv(int idx, TextView status) {
        JSONObject r = saved.get(idx);
        JSONObject smart = r.optJSONObject("smart");
        if (smart == null) { showLinkTv(idx); return; }
        toast("Scanning your Wi-Fi…");
        bg(() -> {
            List<String[]> found = discoverTvs(smart.optString("platform"),
                    msg -> { });
            onUi(() -> {
                if (found.isEmpty()) {
                    toast("No TVs answered — check TV power and Wi-Fi");
                    return;
                }
                String[] labels = new String[found.size()];
                for (int i = 0; i < found.size(); i++)
                    labels[i] = found.get(i)[1] + "  •  " + found.get(i)[0]
                            + (found.get(i)[0].equals(smart.optString("ip")) ? "  (current)" : "");
                AlertDialog d = themedDialog().setTitle("Found on your Wi-Fi")
                    .setItems(labels, (dd, w) -> {
                        try {
                            smart.put("ip", found.get(w)[0]);
                            if (!found.get(w)[2].isEmpty())
                                smart.put("platform", found.get(w)[2]);
                        } catch (Exception ignored) {}
                        persistSaved();
                        toast("TV address updated — " + found.get(w)[0]);
                        rebuildKeepingScroll(() -> showSmartTvPad(idx));
                    }).create();
                d.setOnShowListener(dd -> styleOledDialog(d));
                d.show();
            });
        });
    }

    /** IR remote linked TO this Smart TV device (reverse link), for
     *  network->IR fallback (v7.14). Matches by link target, then by
     *  embedded smart id/IP+platform. */
    JSONObject irRemoteForSmartTv(JSONObject smartDev) {
        if (smartDev == null) return null;
        JSONObject smart = smartDev.optJSONObject("smart");
        for (JSONObject d : saved) {
            if ("Smart TV".equals(d.optString("type"))) continue;
            if (linkTargetDev(d) == smartDev) return d;
            JSONObject ls = linkedSmart(d);
            if (ls != null && smart != null
                    && !ls.optString("ip").isEmpty()
                    && ls.optString("ip").equals(smart.optString("ip"))
                    && ls.optString("platform")
                            .equals(smart.optString("platform")))
                return d;
        }
        return null;
    }
    /** Network command failed: blast the IR equivalent if a linked
     *  IR remote has the code. Returns true if IR went out. */
    boolean irFallbackForNetwork(JSONObject smartDev, String action) {
        String fn = SmartTvProtocol.networkActionToIrFunction(action);
        JSONObject ir = fn == null ? null : irRemoteForSmartTv(smartDev);
        if (ir == null) return false;
        JSONArray code = findButton(ir, fn);
        if (code == null && "Play".equals(fn))
            code = findButton(ir, "Pause");
        return code != null && sendCode(code, true,
                ir.optInt("carrierHz", 0));
    }

    void sendTvKey(int idx, String action) {
        JSONObject r = saved.get(idx);
        JSONObject smart = r.optJSONObject("smart");
        if (smart == null) { showLinkTv(idx); return; }
        // Smart TV pad/rooms are LAN by definition; IR only if the
        // LAN key fails (v7.14). Serial queue keeps tap order.
        lanKeyPool.execute(() -> {
            String err = null;
            try { smartTvKeyBlocking(smart, action); }
            catch (Exception e) { err = e.getMessage(); }
            final String fe = err;
            onUi(() -> {
                if (fe == null) {
                    pressFeedback();
                    String fn = SmartTvProtocol
                            .networkActionToIrFunction(action);
                    toastRoute(r, fn != null ? fn : action, "LAN", false);
                } else {
                    toast(irFallbackForNetwork(r, action)
                            ? "LAN didn't answer — "
                                    + SmartTvProtocol
                                            .networkActionToIrFunction(action)
                                    + " via IR to " + r.optString("name")
                            : "TV said no: " + fe);
                }
            });
        });
    }
    void sendTvText(int idx, String text) {
        JSONObject r = saved.get(idx);
        JSONObject smart = r.optJSONObject("smart");
        if (smart == null) { showLinkTv(idx); return; }
        bg(() -> {
            String err = null;
            try { smartTvTextBlocking(smart, text); }
            catch (Exception e) { err = e.getMessage(); }
            final String fe = err;
            onUi(() -> toast(fe == null ? "Text sent to TV" : "TV said no: " + fe));
        });
    }
    void smartTvTextBlocking(JSONObject smart, String text) throws Exception {
        String platform = smart.optString("platform"), ip = smart.optString("ip");
        switch (platform) {
            case "roku":
                for (char c : text.toCharArray())
                    http("POST", StreamingProtocol.rokuKeyUrl(ip,
                            "Lit_" + StreamingProtocol.enc(String.valueOf(c))), "", null);
                break;
            case "lg":
                lgRequest(ip, loadSecret("tv_" + smart.optString("id")),
                        "ssap://com.webos.service.ime/insertText",
                        "{\"text\":\"" + StreamingProtocol.jsonEscape(text)
                                + "\",\"replace\":0}");
                break;
            case "samsung":
                throw new Exception("Samsung doesn't let apps type — use the D-pad");
            default: {
                if (isRemoteTransport(smart)) {
                    byte[][] id = atvIdentity();
                    AtvRemoteClient.sendText(ip, id[0], id[1], text);
                    break;
                }
                String cmd = SmartTvProtocol.adbTextCommand(text);
                if (cmd == null) throw new Exception("nothing typeable in that text");
                adbShell(ip, cmd);
            }
        }
    }

    void smartTvKeyBlocking(JSONObject smart, String action) throws Exception {
        String platform = smart.optString("platform"), ip = smart.optString("ip");
        switch (platform) {
            case "roku": {
                String key = SmartTvProtocol.rokuKey(action);
                if (key == null) throw new Exception("Roku has no " + action + " key");
                HttpRes res = http("POST", StreamingProtocol.rokuKeyUrl(ip, key), "", null);
                if (res.code >= 400)
                    throw new Exception("Roku rejected it (" + res.code
                            + ") — enable Control by mobile apps");
                break;
            }
            case "samsung": {
                String key = SmartTvProtocol.samsungKey(action);
                if (key == null) throw new Exception("Samsung has no " + action + " key");
                samsungKey(ip, loadSecret("tv_" + smart.optString("id")), key);
                break;
            }
            case "lg": {
                String key = loadSecret("tv_" + smart.optString("id"));
                String uri = SmartTvProtocol.lgSsapUri(action);
                if (uri != null) { lgRequest(ip, key, uri, null); break; }
                String button = SmartTvProtocol.lgPointerButton(action);
                if (button == null) throw new Exception("LG has no " + action + " key");
                lgPointerKey(ip, key, button);
                break;
            }
            default: {
                int code = SmartTvProtocol.adbKeyCode(action);
                if (code < 0) throw new Exception("no keyevent for " + action);
                if (isRemoteTransport(smart)) {
                    byte[][] id = atvIdentity();
                    AtvRemoteClient.sendKey(ip, id[0], id[1], code);
                } else {
                    adbShell(ip, SmartTvProtocol.adbKeyCommand(action));
                }
            }
        }
    }

    /** LG navigation keys ride the pointer-input socket. */
    void lgPointerKey(String ip, String key, String button) throws Exception {
        String resp = lgRequestBody(ip, key,
                "ssap://com.webos.service.networkinput/getPointerInputSocket", null);
        String path = SmartTvProtocol.parseLgPointerPath(resp);
        if (path == null)
            throw new Exception("LG didn't offer a pointer socket — re-pair the TV");
        // socketPath is a full ws:// or wss:// URL on the TV.
        boolean tls = path.startsWith("wss://");
        String rest = path.replaceFirst("^wss?://", "");
        int slash = rest.indexOf('/');
        String hostPort = slash >= 0 ? rest.substring(0, slash) : rest;
        String wsPath = slash >= 0 ? rest.substring(slash) : "/";
        int colon = hostPort.lastIndexOf(':');
        String host = colon > 0 ? hostPort.substring(0, colon) : ip;
        int port = colon > 0 ? Integer.parseInt(hostPort.substring(colon + 1))
                : (tls ? 3001 : 3000);
        try (java.net.Socket sock = wsConnect(host, port, wsPath, tls)) {
            wsSend(sock, SmartTvProtocol.lgPointerMessage(button));
            Thread.sleep(250);
        }
    }

    void smartTvPower(int idx, TextView status) {
        smartTvPower(idx, status, null);
    }
    /** target null = toggle from a fresh probe (home/pad); explicit
     *  target (room on/off) never flips: room OFF on a screensaver
     *  Roku (visible = On since v7.19) runs the off path. */
    void smartTvPower(int idx, TextView status, Boolean target) {
        JSONObject r = saved.get(idx);
        JSONObject smart = r.optJSONObject("smart");
        if (smart == null) { showLinkTv(idx); return; }
        bg(() -> {
            // Fresh probe decides toggles (v7.9): persisted "on" goes stale.
            Integer fst = probeSmartOn(smart);
            boolean assumedOn = target != null ? !target
                    : fst != null && fst == 1;
            onUi(() -> toast((assumedOn ? "Turning off " : "Waking ")
                    + r.optString("name") + " via LAN…"));
            String err = null;
            try {
                smartTvPowerBlocking(smart, assumedOn);
                onUi(() -> {
                    // Display only what the network confirms next.
                    setPowerState(devKey(r), -1);
                    ui.postDelayed(() -> refreshPowerStates(false), 2500);
                });
            } catch (Exception e) { err = e.getMessage(); }
            final String fe = err;
            onUi(() -> {
                if (fe != null) {
                    // v7.14: network power failed -> IR Power blast
                    // via the reverse-linked IR remote, if any.
                    if (irFallbackForNetwork(r, "power")) {
                        toast("LAN didn't answer — Power via IR to "
                                + r.optString("name"));
                        ui.postDelayed(() -> refreshPowerStates(false), 2500);
                    } else {
                        setPowerState(devKey(r), -2);
                        toast("Power: " + fe);
                    }
                }
                else if (status != null)
                    status.setText("Smart TV  •  "
                            + SmartTvProtocol.platformLabel(smart.optString("platform"))
                            + "  •  " + smart.optString("ip") + "  •  "
                            + (assumedOn ? "○ standby" : "● waking…"));
            });
        });
    }
    void smartTvPowerBlocking(JSONObject smart, boolean assumedOn) throws Exception {
        String platform = smart.optString("platform"), ip = smart.optString("ip");
        String mac = smart.optString("mac");
        String plan = SmartTvProtocol.powerTogglePlan(platform, assumedOn,
                SmartTvProtocol.parseMac(mac) != null);
        if (plan.equals("off")) {
            switch (platform) {
                case "roku": rokuPowerOffBlocking(smart); break;
                case "samsung":
                    try { smartTvKeyBlocking(smart, "poweroff"); }
                    catch (Exception e) { smartTvKeyBlocking(smart, "power"); }
                    break;
                case "lg": smartTvKeyBlocking(smart, "poweroff"); break;
                default: smartTvKeyBlocking(smart, "poweroff"); break; // ADB SLEEP
            }
            return;
        }
        // Wake: aggressive sequence (v7.8). A single WoL burst + one
        // PowerOn keypress was NOT waking Justin's Bedroom Hisense
        // Roku (Fast TV start confirmed ON): likely stale IP, MAC
        // never persisted into the link, or the TV needing repeated
        // nudges while its network stack comes up. Rediscover, burst
        // WoL repeatedly, ECP PowerOn/Home/launch, probe 15s, and
        // only claim success when the network confirms PowerOn --
        // otherwise throw so linkedPower falls back to IR.
        if (!wakeTvAggressive(smart))
            throw new Exception("TV didn't confirm wake in 15s — see "
                    + "Settings > Power state check > wake log");
    }

    /** Stage log sink for wake: diagnostics map + milestone toasts. */
    void wakeLog(JSONObject smart, List<String> log, String stage) {
        log.add(stage);
        String joined = String.join("\n", log);
        wakeDebug.put(smart.optString("id") + "@" + smart.optString("ip"),
                joined);
        // Persist so Share diagnostics includes the wake log even
        // after relaunch (v7.10 paste had none: wake never ran that
        // launch / log was memory-only).
        try {
            if (prefs != null) prefs.edit().putString(
                    "wake_log_" + smart.optString("id") + "@"
                            + smart.optString("ip"), joined).apply();
        } catch (Exception ignored) {}
    }
    /** Append one line to the persisted power (wake/off) log. */
    void appendPowerLog(JSONObject smart, String line) {
        String k = smart.optString("id") + "@" + smart.optString("ip");
        String prev = storedWakeLog(smart);
        String joined = (prev == null || prev.isEmpty() ? "" : prev + "\n")
                + line;
        wakeDebug.put(k, joined);
        try {
            if (prefs != null)
                prefs.edit().putString("wake_log_" + k, joined).apply();
        } catch (Exception ignored) {}
    }
    String storedWakeLog(JSONObject sm) {
        String k = sm.optString("id") + "@" + sm.optString("ip");
        String wl = wakeDebug.get(k);
        if (wl == null && prefs != null)
            wl = prefs.getString("wake_log_" + k, null);
        return wl;
    }

    /** Parsed active-app for off classification; null = query failed. */
    String rokuActiveParsed(JSONObject smart) {
        String a = smart.optString("lastActiveApp");
        return "(query failed)".equals(a) ? null : a;
    }
    String rokuStateLine(JSONObject smart, Integer st) {
        return (st == null ? "no reply"
                : st == 1 ? "ON (app/screensaver)" : "off/standby/blank")
                + " power-mode=" + smart.optString("lastPowerMode")
                + " active-app=" + (smart.optString("lastActiveApp").isEmpty()
                        ? "(blank/none)" : smart.optString("lastActiveApp"));
    }
    /** Poll after an off key: confirmed when power-mode leaves PowerOn
     *  (Ready/DisplayOff/...) or active-app goes blank/power-saver.
     *  A visible screensaver is still On (v7.19), not off.
     *  Two straight no-replies after a reachable baseline also count
     *  (set dropped off the network); no-reply from an unreachable
     *  baseline proves nothing. */
    boolean verifyRokuOff(JSONObject smart, List<String> log,
                          boolean baseReachable, String label) {
        int noReply = 0, stillOn = 0;
        for (int i = 0; i < 3; i++) {
            try { Thread.sleep(900); } catch (Exception ignored) {}
            Integer st = probeSmartOn(smart);
            wakeLog(smart, log, "Verify " + label + " #" + (i + 1) + ": "
                    + rokuStateLine(smart, st));
            if (st == null) {
                if (baseReachable && ++noReply >= 2) {
                    wakeLog(smart, log, "Off CONFIRMED: TV stopped "
                            + "answering after a reachable baseline");
                    return true;
                }
                continue;
            }
            noReply = 0;
            int cls = SmartTvProtocol.rokuOffState(
                    smart.optString("lastPowerMode"), rokuActiveParsed(smart));
            if (cls == 0) return true;
            if (cls == 1 && ++stillOn >= 2) return false; // retry sooner
        }
        return false;
    }
    /** Verified Roku power OFF (v7.12; ON/wake already worked in
     *  v7.11, OFF was one unverified PowerOff that Hisense sets could
     *  ignore). Fresh probe -> ECP keypress/PowerOff -> verify
     *  power-mode/active-app change -> retry PowerOff -> verify ->
     *  keypress/Power toggle ONLY if still confirmed on (PowerOn +
     *  real app/screensaver; toggling Ready/unknown wakes) -> verify.
     *  Throws when unconfirmed so linked/widget callers fall back to
     *  IR, after every network attempt is in the diagnostics log. */
    void rokuPowerOffBlocking(JSONObject smart) throws Exception {
        List<String> log = new ArrayList<>();
        wakeLog(smart, log, "Power OFF start: roku ip="
                + smart.optString("ip"));
        Integer st = probeSmartOn(smart);
        boolean baseReachable = st != null;
        wakeLog(smart, log, "Fresh probe: " + rokuStateLine(smart, st));
        if (st == null) {
            rediscoverForWake(smart, log);
            st = probeSmartOn(smart);
            baseReachable = st != null;
            wakeLog(smart, log, "Probe after rediscover: "
                    + rokuStateLine(smart, st));
        }
        persistSaved();
        String ip = smart.optString("ip");
        for (int attempt = 1; attempt <= 2; attempt++) {
            rokuEcp(smart, log, "keypress/PowerOff (attempt " + attempt + ")",
                    StreamingProtocol.rokuKeyUrl(ip, "PowerOff"));
            if (verifyRokuOff(smart, log, baseReachable,
                    "after PowerOff #" + attempt)) {
                wakeLog(smart, log, "Power OFF CONFIRMED after PowerOff #"
                        + attempt + ": " + rokuStateLine(smart,
                                probeSmartOn(smart)));
                try { smart.put("on", false); } catch (Exception ignored) {}
                persistSaved();
                return;
            }
        }
        st = probeSmartOn(smart);
        wakeLog(smart, log, "Pre-toggle probe: " + rokuStateLine(smart, st));
        if (st != null && SmartTvProtocol.rokuStillOn(
                smart.optString("lastPowerMode"), rokuActiveParsed(smart))) {
            rokuEcp(smart, log, "keypress/Power (toggle fallback, "
                    + "confirmed still on)",
                    StreamingProtocol.rokuKeyUrl(ip, "Power"));
            if (verifyRokuOff(smart, log, true, "after Power toggle")) {
                wakeLog(smart, log, "Power OFF CONFIRMED after Power "
                        + "toggle: " + rokuStateLine(smart,
                                probeSmartOn(smart)));
                try { smart.put("on", false); } catch (Exception ignored) {}
                persistSaved();
                return;
            }
        } else {
            wakeLog(smart, log, "Power toggle SKIPPED: not confirmed "
                    + "still on (toggling Ready/unknown could wake it)");
        }
        wakeLog(smart, log, "Power OFF FAILED: no Ready/DisplayOff/"
                + "blank-panel confirmation. Last: "
                + rokuStateLine(smart, st)
                + ". Check Control by mobile apps = Permissive.");
        throw new Exception("Roku didn't confirm off — see Settings > "
                + "Power state check > power log");
    }

    /** Repeated magic packets: global + subnet broadcast + unicast,
     *  ports 9 and 7 (some TV NICs only listen on one). */
    void wolBurst(JSONObject smart, List<String> log, String when) {
        String ip = smart.optString("ip");
        // WoL to BOTH interfaces: a TV on Wi-Fi ignores magic packets
        // for its ethernet MAC and vice versa.
        java.util.LinkedHashSet<String> macs = new java.util.LinkedHashSet<>();
        for (String k : new String[]{"mac", "wifiMac", "ethMac"}) {
            String m = smart.optString(k);
            if (!m.isEmpty()) macs.add(m.toUpperCase(Locale.US));
        }
        List<byte[]> pkts = new ArrayList<>();
        for (String m : macs) {
            byte[] pkt = SmartTvProtocol.wolPacket(m);
            if (pkt != null) pkts.add(pkt);
        }
        String mac = String.join("+", macs);
        if (pkts.isEmpty()) {
            wakeLog(smart, log, when + " WoL skipped: no MAC saved "
                    + "(open the TV pad once while it's on to learn it)");
            return;
        }
        WifiManager.MulticastLock lock = multicastLock();
        int sent = 0;
        try {
            List<String> targets = new ArrayList<>();
            targets.add("255.255.255.255");
            String own = localIpv4();
            if (!own.isEmpty())
                targets.add(own.substring(0, own.lastIndexOf('.')) + ".255");
            if (!ip.isEmpty()) targets.add(ip);
            for (int round = 0; round < 3; round++) {
                for (String t : targets)
                    for (int port : new int[]{9, 7})
                        for (byte[] pkt : pkts)
                            try { udpSend(t, port, pkt); sent++; }
                            catch (Exception ignored) {}
                if (round < 2) Thread.sleep(350);
            }
        } catch (Exception ignored) {
        } finally {
            if (lock != null) try { lock.release(); } catch (Exception ignored) {}
        }
        wakeLog(smart, log, when + " WoL x" + sent + " to broadcast/subnet/"
                + ip + " ports 9+7, MAC " + mac);
    }

    /** Fast POST (1.5s connect) for ECP wake keys -- the normal http()
     *  6s timeout made a sleeping TV stall the whole wake. */
    int httpFastPost(String url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        Compat.enableTls12(conn);
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(1500); conn.setReadTimeout(2000);
        conn.setDoOutput(true);
        try (OutputStream os = conn.getOutputStream()) { os.write(new byte[0]); }
        int code = conn.getResponseCode();
        conn.disconnect();
        return code;
    }

    void rokuEcp(JSONObject smart, List<String> log, String what, String url) {
        try {
            int code = httpFastPost(url);
            wakeLog(smart, log, "ECP " + what + " -> HTTP " + code
                    + (code >= 400 ? " (rejected: check Control by mobile "
                            + "apps = Permissive on the TV)" : ""));
        } catch (Exception e) {
            wakeLog(smart, log, "ECP " + what + " -> no answer (" + e + ")");
        }
    }


    /** Roku /query/active-app body, or null if unavailable (v7.19:
     *  PowerOn + screensaver = On visible; blank = dark/wakeable). Stores
     *  lastPowerMode/lastActiveApp on smart for diagnostics/wake. */
    String rokuActiveAppXml(String ip) {
        try {
            HttpRes r = httpFast("GET",
                    "http://" + ip + ":8060/query/active-app");
            if (r.code == 200) return r.body;
        } catch (Exception ignored) {}
        return null;
    }
    String rokuDiagSuffix(JSONObject smart) {
        String app = smart.optString("lastActiveApp");
        return " active-app=" + (app.isEmpty() ? "(blank/none)" : app);
    }
    /** One quick state probe for wake confirmation. 1 on, 0 off/standby,
     *  null no reply. Also refreshes MAC/serial from Roku device-info. */
    Integer probeSmartOn(JSONObject smart) {
        String platform = smart.optString("platform"), ip = smart.optString("ip");
        if (ip.isEmpty()) return null;
        try {
            switch (platform) {
                case "roku": {
                    HttpRes res = httpFast("GET",
                            "http://" + ip + ":8060/query/device-info");
                    if (res.code != 200) return null;
                    String wmac = xmlTag(res.body, "wifi-mac");
                    String emac = xmlTag(res.body, "ethernet-mac");
                    String mac = !wmac.isEmpty() ? wmac : emac;
                    try {
                        if (!wmac.isEmpty()) smart.put("wifiMac", wmac);
                        if (!emac.isEmpty()) smart.put("ethMac", emac);
                        if (!mac.isEmpty()) smart.put("mac", mac);
                        String serial = xmlTag(res.body, "serial-number");
                        if (!serial.isEmpty()) smart.put("serial", serial);
                        String nm = xmlTag(res.body, "user-device-name");
                        if (!nm.isEmpty()) smart.put("tvName", nm);
                    } catch (Exception ignored) {}
                    String pm = xmlTag(res.body, "power-mode");
                    String activeXml = rokuActiveAppXml(ip);
                    try {
                        smart.put("lastPowerMode", pm);
                        smart.put("lastActiveApp", activeXml == null
                                ? "(query failed)"
                                : SmartTvProtocol.rokuActiveApp(activeXml));
                    } catch (Exception ignored) {}
                    int mapped = SmartTvProtocol.rokuState(pm, activeXml);
                    return mapped < 0 ? null : mapped;
                }
                case "samsung": {
                    HttpRes res = httpFast("GET", "http://" + ip + ":8001/api/v2/");
                    if (res.code != 200) return null;
                    String ps = "";
                    try { ps = new JSONObject(res.body).optJSONObject("device")
                            .optString("PowerState"); } catch (Exception ignored) {}
                    return ps.equalsIgnoreCase("standby") ? 0 : 1;
                }
                case "lg":
                    return portOpen(ip, 3001, 700) || portOpen(ip, 3000, 700)
                            ? 1 : null;
                default: {
                    if (isRemoteTransport(smart)) {
                        byte[][] id = atvIdentity();
                        return AtvRemoteClient.probeStarted(ip, id[0], id[1]);
                    }
                    String out = adbShellQuiet(ip,
                            "dumpsys power | grep -i mWakefulness");
                    if (out == null) return null;
                    String low = out.toLowerCase(Locale.US);
                    if (low.contains("awake")) return 1;
                    if (low.contains("asleep") || low.contains("dozing")) return 0;
                    return null;
                }
            }
        } catch (Exception e) { return null; }
    }

    /** SSDP rediscovery before wake: refresh a stale IP/MAC. Matches
     *  Roku candidates by serial, then MAC, then TV name; a single
     *  candidate of the right platform is taken as-is. */
    void rediscoverForWake(JSONObject smart, List<String> log) {
        String platform = smart.optString("platform");
        Map<String, String[]> found = new java.util.concurrent.ConcurrentHashMap<>();
        WifiManager.MulticastLock lock = multicastLock();
        try { discoverSsdp(found); }
        finally { if (lock != null) try { lock.release(); } catch (Exception ignored) {} }
        List<String[]> cands = new ArrayList<>();
        for (String[] row : found.values())
            if (platform.equals(row[2])) cands.add(row);
        wakeLog(smart, log, "SSDP rediscover: " + cands.size() + " "
                + platform + " candidate(s)"
                + (cands.isEmpty() ? " (TV asleep/off Wi-Fi, or AP isolation)"
                        : ""));
        if (cands.isEmpty()) return;
        String wantSerial = smart.optString("serial");
        String wantMac = smart.optString("mac");
        String wantName = smart.optString("tvName");
        String[] best = null; String bestWhy = "";
        for (String[] row : cands) {
            if ("roku".equals(platform)) {
                try {
                    HttpRes res = httpFast("GET", "http://" + row[0]
                            + ":8060/query/device-info");
                    if (res.code != 200) continue;
                    String serial = xmlTag(res.body, "serial-number");
                    String mac = xmlTag(res.body, "wifi-mac");
                    if (mac.isEmpty()) mac = xmlTag(res.body, "ethernet-mac");
                    String nm = xmlTag(res.body, "user-device-name");
                    if (!wantSerial.isEmpty() && wantSerial.equals(serial)) {
                        best = row; bestWhy = "serial match"; 
                        try { if (!mac.isEmpty()) smart.put("mac", mac); }
                        catch (Exception ignored) {}
                        break;
                    }
                    if (!wantMac.isEmpty() && wantMac.equalsIgnoreCase(mac)) {
                        best = row; bestWhy = "MAC match"; break;
                    }
                    if (!wantName.isEmpty() && wantName.equals(nm)
                            && best == null) { best = row; bestWhy = "name match"; }
                } catch (Exception ignored) {}
            }
        }
        if (best == null && cands.size() == 1) {
            best = cands.get(0); bestWhy = "only candidate";
        }
        if (best == null) {
            wakeLog(smart, log, "SSDP: no confident match, keeping saved IP "
                    + smart.optString("ip"));
            return;
        }
        String oldIp = smart.optString("ip");
        if (!best[0].equals(oldIp)) {
            try { smart.put("ip", best[0]); } catch (Exception ignored) {}
            wakeLog(smart, log, "SSDP: IP refreshed " + oldIp + " -> "
                    + best[0] + " (" + bestWhy + ")");
            persistSaved();
        } else {
            wakeLog(smart, log, "SSDP: IP confirmed " + oldIp
                    + " (" + bestWhy + ")");
        }
        // Learn MAC/serial/name from the (possibly new) address.
        probeSmartOn(smart);
        persistSaved();
    }

    /** Aggressive wake with per-stage diagnostics (v7.11). Roku:
     *  NEVER early-return on power-mode=PowerOn -- Bedroom diag showed
     *  PowerOn with a dark/blank panel, and the old
     *  early return / toggle-to-off path meant wake keys never ran.
     *  Always send WoL + Home + PowerOn only -- NEVER launch an input
     *  (launch/tvinput.hdmi1 switched the TV to HDMI 1 on every wake,
     *  v7.13) -- and confirm via active-app reporting a real app.
     *  Other platforms:
     *  confirm via network state probe. ~15s budget. */
    boolean wakeTvAggressive(JSONObject smart) {
        List<String> log = new ArrayList<>();
        String platform = smart.optString("platform");
        boolean roku = "roku".equals(platform);
        wakeLog(smart, log, "Wake start: " + platform + " ip="
                + smart.optString("ip") + " mac="
                + (smart.optString("mac").isEmpty() ? "(none saved)"
                        : smart.optString("mac")));
        Integer st = probeSmartOn(smart);
        String baseApp = smart.optString("lastActiveApp");
        String basePm = smart.optString("lastPowerMode");
        wakeLog(smart, log, "Probe saved IP: "
                + (st == null ? "no reply"
                   : st == 1 ? "ON (app/screensaver)" : "off/standby/blank")
                + (roku ? " power-mode=" + basePm
                        + " active-app=" + (baseApp.isEmpty()
                                ? "(blank/none)" : baseApp) : ""));
        if (st == null) rediscoverForWake(smart, log);
        else persistSaved(); // MAC/serial/active-app just learned
        long deadline = System.currentTimeMillis() + 15000;
        int round = 0;
        while (System.currentTimeMillis() < deadline) {
            round++;
            wolBurst(smart, log, "Round " + round);
            if (roku) {
                String ip = smart.optString("ip");
                // Home first: exits screensaver/blank even when the
                // set already reports PowerOn.
                rokuEcp(smart, log, "keypress/Home",
                        StreamingProtocol.rokuKeyUrl(ip, "Home"));
                try { Thread.sleep(600); } catch (Exception ignored) {}
                st = probeSmartOn(smart);
                wakeLog(smart, log, "After Home: power-mode="
                        + smart.optString("lastPowerMode") + " active-app="
                        + smart.optString("lastActiveApp"));
                if (wakeConfirmed(smart, st, baseApp)) {
                    wakeLog(smart, log, "Wake CONFIRMED via active-app change: "
                            + baseApp + " -> "
                            + smart.optString("lastActiveApp"));
                    return finishWake(smart);
                }
                rokuEcp(smart, log, "keypress/PowerOn",
                        StreamingProtocol.rokuKeyUrl(ip, "PowerOn"));
                try { Thread.sleep(600); } catch (Exception ignored) {}
                // No launch/<input> here: waking must not change inputs.
                // Power toggle ONLY when confirmed not PowerOn:
                // toggling a PowerOn/screensaver set turns it fully off.
                if (round >= 2
                        && !"PowerOn".equalsIgnoreCase(
                                smart.optString("lastPowerMode"))) {
                    Integer chk = probeSmartOn(smart);
                    if (chk == null || chk == 0)
                        rokuEcp(smart, log,
                                "keypress/Power (toggle, confirmed not PowerOn)",
                                StreamingProtocol.rokuKeyUrl(ip, "Power"));
                }
            } else if (!"lg".equals(platform)) {
                try {
                    smartTvKeyBlocking(smart, "poweron");
                    wakeLog(smart, log, "Round " + round + " poweron key sent");
                } catch (Exception e) {
                    wakeLog(smart, log, "Round " + round + " poweron key: " + e);
                    if ("samsung".equals(platform)) {
                        try { smartTvKeyBlocking(smart, "power"); }
                        catch (Exception ignored) {}
                    }
                }
            }
            // Probe loop: check every ~1s until next round (~5s).
            long roundEnd = Math.min(deadline,
                    System.currentTimeMillis() + 5000);
            while (System.currentTimeMillis() < roundEnd) {
                try { Thread.sleep(1000); } catch (Exception ignored) {}
                st = probeSmartOn(smart);
                wakeLog(smart, log, "Probe: "
                        + (st == null ? "no reply"
                           : st == 1 ? "ON (app/screensaver)" : "off/standby/blank")
                        + (roku ? " power-mode="
                                + smart.optString("lastPowerMode")
                                + " active-app="
                                + smart.optString("lastActiveApp") : ""));
                if (wakeConfirmed(smart, st, baseApp)) {
                    wakeLog(smart, log, "Wake CONFIRMED"
                            + (roku ? " via active-app change: " + baseApp
                                    + " -> " + smart.optString("lastActiveApp")
                                    : " via network probe"));
                    return finishWake(smart);
                }
            }
        }
        wakeLog(smart, log, "Wake FAILED after 15s. Last power-mode="
                + smart.optString("lastPowerMode") + " active-app="
                + smart.optString("lastActiveApp")
                + ". If Fast TV start is ON, check: Control by mobile "
                + "apps = Permissive (Roku Settings > System > Advanced "
                + "system settings), TV and phone on same Wi-Fi band/SSID, "
                + "router AP/client isolation off.");
        return false;
    }
    /** Roku wake is confirmed when the probe says truly on:
     *  power-mode=PowerOn AND active-app is a real (non-screensaver)
     *  app -- wake-to-Home confirmation, stricter than display On
     *  (screensaver = On for display, v7.19). v7.13: no active-app CHANGE is required -- that change
     *  used to be forced by launch/tvinput.hdmi1, which also switched
     *  the TV to HDMI 1 on every wake. Home/PowerOn alone wake the
     *  panel; if the set was already on a real app, st==1 is proof.
     *  Non-Roku: network state on. */
    boolean wakeConfirmed(JSONObject smart, Integer st, String baseApp) {
        if (st == null || st != 1) return false;
        if (!"roku".equals(smart.optString("platform"))) return true;
        String now = smart.optString("lastActiveApp");
        return !now.isEmpty() && !"(query failed)".equals(now)
                && !SmartTvProtocol.rokuScreensaver(now);
    }
    boolean finishWake(JSONObject smart) {
        try { smart.put("on", true); } catch (Exception ignored) {}
        persistSaved();
        onUi(() -> toast("TV is on"));
        return true;
    }

    // ================= Streaming: launch + search on smart TVs =================
    void addStreamingSection(LinearLayout l, int idx, JSONObject r) {
        JSONObject smart = linkedSmart(r);
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(CARD, 24)); card.setPadding(dp(18), dp(16), dp(18), dp(16));
        card.addView(text("Streaming", 17, INK, true));
        if (smart == null || smart.optString("ip").isEmpty()) {
            card.addView(text("Link this TV over Wi-Fi to launch Netflix, Disney+, Hulu and more, "
                    + "and search for a show or movie right from here.", 14, SUB, false), lp(-1, -2, 6));
            Button link = btn("Link smart TV", BLUE, onAccent(), 99);
            link.setOnClickListener(v -> showLinkNetwork(idx));
            card.addView(link, lp(-1, dp(52), 14));
            l.addView(card, lp(-1, -2, 18));
            return;
        }
        String platformName = smart.optString("platform");
        for (int i = 0; i < StreamingProtocol.PLATFORM_KEYS.length; i++)
            if (StreamingProtocol.PLATFORM_KEYS[i].equals(platformName))
                platformName = StreamingProtocol.PLATFORMS[i];
        card.addView(text("Linked: " + platformName, 13, SUB, false), lp(-1, -2, 4));
        LinearLayout searchRow = row(); searchRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText query = new EditText(this); styleInput(query);
        query.setHint("Search show or movie…");
        query.setSingleLine(true); query.setTextSize(15);
        if (Build.VERSION.SDK_INT >= 26)
            query.setAutoSizeTextTypeUniformWithConfiguration(11, 15, 1,
                    TypedValue.COMPLEX_UNIT_SP);
        query.setBackground(round(CHIP, 99));
        query.setPadding(dp(14), dp(10), dp(10), dp(10));
        query.setLayoutParams(new LinearLayout.LayoutParams(0, dp(52), 1));
        searchRow.addView(query);
        Button go = btn("Search", BLUE, onAccent(), 99);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(dp(92), dp(52));
        gp.leftMargin = dp(10); go.setLayoutParams(gp);
        go.setOnClickListener(v -> {
            String title = query.getText().toString().trim();
            if (title.isEmpty()) { toast("Type a show or movie first"); return; }
            showServicePicker(idx, r, title);
        });
        searchRow.addView(go);
        card.addView(searchRow, lp(-1, -2, 14));
        // 2 columns at large font scales so names like Paramount+ /
        // Prime Video never clip; 3 columns at normal scale.
        int cols = fontScale() > 1.15f ? 2 : 3;
        LinearLayout grid = null;
        for (int i = 0; i < StreamingProtocol.SERVICES.length; i++) {
            if (i % cols == 0) { grid = row(); card.addView(grid, lp(-1, -2, 10)); }
            final StreamingProtocol.Service svc = StreamingProtocol.SERVICES[i];
            Button b = btn(svc.name, CHIP, INK, 99); b.setTextSize(14);
            b.setOnClickListener(v -> launchService(idx, r, svc, null));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(52), 1);
            if (i % cols > 0) p.leftMargin = dp(10);
            b.setLayoutParams(p); grid.addView(b);
            if (i == StreamingProtocol.SERVICES.length - 1)
                for (int k = (i % cols) + 1; k < cols; k++) {
                    View sp = new View(this);
                    LinearLayout.LayoutParams spp = new LinearLayout.LayoutParams(0, dp(52), 1);
                    spp.leftMargin = dp(10); sp.setLayoutParams(spp); grid.addView(sp);
                }
        }
        Button relink = btn("Change linked TV", Color.TRANSPARENT, accentInk(), 99);
        relink.setTextSize(14);
        relink.setOnClickListener(v -> showLinkNetwork(idx));
        card.addView(relink, lp(-1, dp(44), 8));
        l.addView(card, lp(-1, -2, 18));
    }
    void showServicePicker(int idx, JSONObject r, String title) {
        String[] names = new String[StreamingProtocol.SERVICES.length + 1];
        names[0] = "Search on TV (all apps)";
        for (int i = 0; i < StreamingProtocol.SERVICES.length; i++)
            names[i + 1] = "Play on " + StreamingProtocol.SERVICES[i].name;
        AlertDialog dialog = themedDialog().setTitle("\"" + title + "\"")
            .setItems(names, (d, w) -> {
                if (w == 0) launchService(idx, r, null, title);
                else launchService(idx, r, StreamingProtocol.SERVICES[w - 1], title);
            }).create();
        dialog.setOnShowListener(d -> styleOledDialog(dialog));
        dialog.show();
    }
    /** Pad banner: linked state + open network pad / change link;
     *  unlinked TVs get the link offer (real power state). */
    void addLinkBanner(LinearLayout l, int idx, JSONObject r) {
        if ("Smart TV".equals(r.optString("type"))) return;
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(CARD, 20));
        card.setPadding(dp(16), dp(12), dp(16), dp(12));
        if (hasNetLink(r)) {
            card.addView(text("Linked: " + linkLabel(r)
                    + " — power state from network, controls stay IR",
                    14, INK, false));
            LinearLayout rowB = row();
            JSONObject td = linkTargetDev(r);
            JSONObject tl = linkTargetLight(r);
            Button open = btn("Open network pad", BLUE, onAccent(), 99);
            open.setTextSize(14);
            open.setOnClickListener(v -> {
                if (td != null) showSmartTvPad(saved.indexOf(td));
                else if (tl != null) showLight(lights.indexOf(tl));
                else showSmartTvPad(idx); // embedded smart object
            });
            rowB.addView(open, new LinearLayout.LayoutParams(0, dp(46), 1));
            Button change = btn("Change link", CHIP, INK, 99);
            change.setTextSize(14);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, dp(46), 1);
            cp.leftMargin = dp(10); change.setLayoutParams(cp);
            change.setOnClickListener(v -> showLinkNetwork(idx));
            rowB.addView(change);
            card.addView(rowB, lp(-1, -2, 10));
        } else if ("TV".equals(r.optString("type"))
                || "Streaming".equals(r.optString("type"))) {
            card.addView(text("This is a smart TV? Link it over Wi-Fi and "
                    + "the home card shows real on/off from the network.",
                    14, SUB, false));
            Button link = btn("Link network device", BLUE, onAccent(), 99);
            link.setTextSize(15);
            link.setOnClickListener(v -> showLinkNetwork(idx));
            card.addView(link, lp(-1, dp(48), 10));
        } else return;
        l.addView(card, lp(-1, -2, 14));
    }

    /** Home banner: one confident unlinked IR<->smart match, with
     *  Link / Not now (dismissal persisted per pair). */
    void addLinkSuggestion(LinearLayout l) {
        JSONObject bestIr = null; Object[] best = null;
        for (JSONObject r : saved) {
            if ("Smart TV".equals(r.optString("type")) || hasNetLink(r))
                continue;
            if (!"TV".equals(r.optString("type"))
                    && !"Streaming".equals(r.optString("type"))) continue;
            for (Object[] c : linkCandidates(r)) {
                if (!LinkProtocol.confident((Integer) c[0])) continue;
                JSONObject target = "dev".equals(c[1])
                        ? saved.get((Integer) c[2]) : lights.get((Integer) c[2]);
                String dismissKey = "link_dismiss_" + r.optString("ccId")
                        + "_" + target.optString("ccId");
                if (prefs.getBoolean(dismissKey, false)) continue;
                if (best == null || (Integer) c[0] > (Integer) best[0]) {
                    best = c; bestIr = r;
                }
            }
        }
        if (bestIr == null) return;
        final JSONObject irDev = bestIr;
        final Object[] pick = best;
        final JSONObject target = "dev".equals(pick[1])
                ? saved.get((Integer) pick[2]) : lights.get((Integer) pick[2]);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(TINT, 20));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.addView(text("Link " + irDev.optString("name") + " to "
                + target.optString("name") + "?", 16, INK, true));
        card.addView(text("Looks like the same TV (" + pick[3] + "). "
                + "Linking shows real on/off on the home card, fetched "
                + "from your network. IR controls stay as they are.",
                14, SUB, false), lp(-1, -2, 6));
        LinearLayout rowB = row();
        Button link = btn("Link them", BLUE, onAccent(), 99);
        link.setOnClickListener(v -> {
            setNetLink(irDev, (String) pick[1], target);
            toast(irDev.optString("name") + " linked to "
                    + target.optString("name"));
            rebuildKeepingScroll(this::showHome);
        });
        rowB.addView(link, new LinearLayout.LayoutParams(0, dp(48), 1));
        Button no = btn("Not now", CHIP, INK, 99);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, dp(48), 1);
        np.leftMargin = dp(10); no.setLayoutParams(np);
        no.setOnClickListener(v -> {
            prefs.edit().putBoolean("link_dismiss_"
                    + irDev.optString("ccId") + "_"
                    + target.optString("ccId"), true).apply();
            rebuildKeepingScroll(this::showHome);
        });
        rowB.addView(no);
        card.addView(rowB, lp(-1, -2, 12));
        l.addView(card, lp(-1, -2, 16));
    }

    /** Link picker: suggested existing Smart TVs/lights first, then
     *  discovery scan (auto-runs on open) and manual IP/platform. */
    void showLinkNetwork(int idx) {
        if (idx < 0 || idx >= saved.size()) return;
        backAction = () -> showPad(idx);
        JSONObject r = saved.get(idx);
        LinearLayout l = root();
        l.addView(header("Link network device", () -> showPad(idx)));
        l.addView(text("Link " + r.optString("name") + " to the same TV "
                + "on your Wi-Fi. Controls stay IR; the home card's "
                + "on/off is then fetched from the network only.",
                14, SUB, false), lp(-1, -2, 6));
        if (hasNetLink(r)) {
            LinearLayout cur = new LinearLayout(this);
            cur.setOrientation(LinearLayout.VERTICAL);
            cur.setBackground(round(TINT, 20));
            cur.setPadding(dp(16), dp(14), dp(16), dp(14));
            cur.addView(text("Currently linked: " + linkLabel(r), 16, INK, true));
            Button unlink = btn("Unlink", CHIP, RED, 99);
            unlink.setOnClickListener(v -> {
                clearNetLink(r);
                toast("Unlinked " + r.optString("name"));
                showPad(idx);
            });
            cur.addView(unlink, lp(-1, dp(48), 12));
            l.addView(cur, lp(-1, -2, 16));
        }
        List<Object[]> cands = linkCandidates(r);
        if (!cands.isEmpty()) {
            l.addView(text("Your smart devices", 17, INK, true), lp(-1, -2, 20));
            l.addView(text("Best matches first — tap to link.", 13, SUB, false),
                    lp(-1, -2, 4));
            for (Object[] c : cands) {
                boolean isDev = "dev".equals(c[1]);
                JSONObject target = isDev ? saved.get((Integer) c[2])
                        : lights.get((Integer) c[2]);
                JSONObject sm = target.optJSONObject("smart");
                String sub = (isDev ? "Smart TV" : "Smart light") + "  •  "
                        + target.optString("brand")
                        + (sm != null && !sm.optString("ip").isEmpty()
                                ? "  •  " + sm.optString("ip")
                                : !target.optString("ip").isEmpty()
                                        ? "  •  " + target.optString("ip") : "")
                        + (((String) c[3]).isEmpty() ? "" : "\n" + c[3]);
                LinearLayout card = row(); card.setGravity(Gravity.CENTER_VERTICAL);
                card.setBackground(round(CARD, 20));
                card.setPadding(dp(16), dp(14), dp(16), dp(14));
                IconView icon = new IconView(this, isDev ? "tv" : "light",
                        accentInk(), TINT, 14, null);
                icon.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
                card.addView(icon);
                LinearLayout mid = new LinearLayout(this);
                mid.setOrientation(LinearLayout.VERTICAL);
                mid.setPadding(dp(14), 0, 0, 0);
                mid.addView(fitTitle(target.optString("name"), 17, INK));
                mid.addView(text(sub, 13, SUB, false));
                mid.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
                card.addView(mid);
                if (LinkProtocol.confident((Integer) c[0]))
                    card.addView(text("Likely match", 13, GREEN, true));
                card.setContentDescription("Link to " + target.optString("name"));
                card.setOnClickListener(v -> {
                    setNetLink(r, (String) c[1], target);
                    toast(r.optString("name") + " linked to "
                            + target.optString("name"));
                    showPad(idx);
                });
                l.addView(card, lp(-1, -2, 10));
            }
        }
        l.addView(text("Not saved yet?", 17, INK, true), lp(-1, -2, 22));
        final TextView status = text("Scanning your Wi-Fi for TVs…",
                14, SUB, false);
        final LinearLayout foundBox = new LinearLayout(this);
        foundBox.setOrientation(LinearLayout.VERTICAL);
        Button discover = btn("Find TVs on my Wi-Fi", CHIP, INK, 99);
        Runnable scan = () -> {
            discover.setEnabled(false);
            status.setText("Scanning your Wi-Fi for TVs…");
            foundBox.removeAllViews();
            bg(() -> {
                List<String[]> found = discoverTvs(guessPlatform(r),
                        msg -> onUi(() -> status.setText(msg)));
                // Rank discovered TVs by brand/platform fit for this IR TV.
                List<String> plats = LinkProtocol.brandPlatforms(
                        r.optString("brand"), r.optString("model"));
                Collections.sort(found, (x, y) -> {
                    int sx = plats.contains(x[2]) ? 1 : 0;
                    int sy = plats.contains(y[2]) ? 1 : 0;
                    return sy - sx;
                });
                onUi(() -> {
                    discover.setEnabled(true);
                    if (found.isEmpty()) {
                        status.setText("No TVs answered. Check the TV is on "
                                + "and on the same Wi-Fi, or enter its IP "
                                + "manually below.");
                        return;
                    }
                    status.setText("Found on your Wi-Fi — tap yours to pair & link:");
                    for (String[] f : found) {
                        Button b = btn(f[1] + "  •  " + f[0]
                                + (plats.contains(f[2]) ? "  •  likely match" : ""),
                                CARD, INK, 99);
                        b.setTextSize(15);
                        b.setOnClickListener(v -> pairDiscoveredLink(idx, r, f, status));
                        foundBox.addView(b, lp(-1, dp(52), 10));
                    }
                });
            });
        };
        discover.setOnClickListener(v -> scan.run());
        l.addView(discover, lp(-1, dp(52), 12));
        l.addView(status, lp(-1, -2, 12));
        l.addView(foundBox);
        Button manual = btn("Enter IP / platform manually", CHIP, INK, 99);
        manual.setOnClickListener(v -> showLinkTv(idx));
        l.addView(manual, lp(-1, dp(52), 16));
        setContentView(scroll(l));
        scan.run(); // discovery on open, matches ranked for this TV
    }
    void pairDiscoveredLink(int idx, JSONObject r, String[] found,
                            TextView status) {
        String platform = found[2].isEmpty() ? guessPlatform(r) : found[2];
        status.setText("Pairing… watch the TV for an Allow prompt.");
        bg(() -> {
            String err = null;
            try {
                JSONObject s = new JSONObject();
                JSONObject old = r.optJSONObject("smart");
                s.put("id", old != null && !old.optString("id").isEmpty()
                        ? old.optString("id")
                        : java.util.UUID.randomUUID().toString());
                s.put("platform", platform); s.put("ip", found[0]);
                pairTv(s);
                r.remove("netLink");
                r.put("smart", s);
                persistSaved();
            } catch (Exception e) { err = e.getMessage(); }
            final String fe = err;
            onUi(() -> {
                if (fe == null) {
                    toast(r.optString("name") + " linked — power state "
                            + "now comes from the network");
                    showPad(idx);
                } else status.setText("Pairing failed: " + fe);
            });
        });
    }
    void showLinkTv(int idx) {
        backAction = () -> showPad(idx);
        JSONObject r = saved.get(idx);
        JSONObject smart = r.optJSONObject("smart");
        LinearLayout l = root();
        l.addView(header("Link smart TV", () -> showPad(idx)));
        l.addView(text("Pick what this TV runs, then enter its IP address "
                + "(TV Settings → Network shows it). Same Wi-Fi required.", 14, SUB, false), lp(-1, -2, 6));
        final String[] chosen = {smart != null ? smart.optString("platform", "roku") : guessPlatform(r)};
        LinearLayout platCard = new LinearLayout(this); platCard.setOrientation(LinearLayout.VERTICAL);
        platCard.setBackground(round(CARD, 24)); platCard.setPadding(dp(10), dp(10), dp(10), dp(10));
        final List<Button> platBtns = new ArrayList<>();
        Runnable paintPlat = () -> {
            for (int j = 0; j < platBtns.size(); j++) {
                boolean sel = StreamingProtocol.PLATFORM_KEYS[j].equals(chosen[0]);
                platBtns.get(j).setBackground(round(sel ? BLUE : CHIP, 99));
                platBtns.get(j).setTextColor(sel ? onAccent() : INK);
            }
        };
        for (int i = 0; i < StreamingProtocol.PLATFORMS.length; i++) {
            final String key = StreamingProtocol.PLATFORM_KEYS[i];
            Button b = btn(StreamingProtocol.PLATFORMS[i], CHIP, INK, 99);
            b.setOnClickListener(v -> { chosen[0] = key; paintPlat.run(); });
            platBtns.add(b);
            platCard.addView(b, lp(-1, dp(50), i == 0 ? 0 : 8));
        }
        paintPlat.run();
        l.addView(platCard, lp(-1, -2, 16));
        final EditText ipField = new EditText(this); styleInput(ipField);
        ipField.setHint("TV IP address, e.g. 192.168.1.50");
        ipField.setSingleLine(true);
        ipField.setInputType(InputType.TYPE_CLASS_PHONE);
        ipField.setTextSize(17);
        ipField.setBackground(round(CARD, 18));
        ipField.setPadding(dp(18), dp(16), dp(18), dp(16));
        if (smart != null) ipField.setText(smart.optString("ip"));
        l.addView(ipField, lp(-1, -2, 16));
        final TextView status = text("", 14, SUB, false);
        Button discover = btn("Find TVs on my Wi-Fi", CHIP, INK, 99);
        discover.setOnClickListener(v -> {
            discover.setEnabled(false);
            status.setText("Scanning your Wi-Fi…");
            bg(() -> {
                List<String[]> found = discoverTvs(chosen[0],
                        msg -> onUi(() -> status.setText(msg)));
                onUi(() -> {
                    discover.setEnabled(true);
                    if (found.isEmpty()) {
                        status.setText("No TVs answered. Check the TV is on, on the same "
                                + "Wi-Fi (not a guest network / AP isolation off), and for "
                                + "Android TV that network debugging is on (Settings → System "
                                + "→ About → tap Build 7x → Developer options). Or type its IP "
                                + "above (TV Settings → Network; Fire TV: My Fire TV → About "
                                + "→ Network) and tap Pair & save.");
                        return;
                    }
                    String[] labels = new String[found.size()];
                    for (int i = 0; i < found.size(); i++)
                        labels[i] = found.get(i)[1] + "  •  " + found.get(i)[0];
                    AlertDialog d = themedDialog().setTitle("Found on your Wi-Fi")
                        .setItems(labels, (dd, w) -> {
                            ipField.setText(found.get(w)[0]);
                            if (!found.get(w)[2].isEmpty()) { chosen[0] = found.get(w)[2]; paintPlat.run(); }
                            status.setText("Picked " + labels[w] + " — now tap Pair & save.");
                        }).create();
                    d.setOnShowListener(dd -> styleOledDialog(d));
                    d.show();
                });
            });
        });
        l.addView(discover, lp(-1, dp(52), 14));
        l.addView(text("Pairing notes: Samsung/LG show an Allow prompt on the TV. "
                + "Android TV (incl. Hauser): Settings → System → About, tap Build 7 times, "
                + "then Developer options → USB/Network debugging ON; accept Allow on the TV. "
                + "Fire TV: My Fire TV → Developer Options. "
                + "Roku needs Settings → System → Advanced → Control by mobile apps = Enabled. "
                + "Bluetooth-remote Android TVs may ignore IR -- network is the reliable path.",
                13, SUB, false), lp(-1, -2, 12));
        Button save = btn("Pair & save", BLUE, onAccent(), 99);
        save.setOnClickListener(v -> {
            String ip = ipField.getText().toString().trim();
            if (!ip.matches("\\d+\\.\\d+\\.\\d+\\.\\d+")) { toast("Enter the TV's IP address"); return; }
            status.setText("Pairing… watch the TV for an Allow prompt.");
            bg(() -> {
                String err = null;
                try {
                    JSONObject s = new JSONObject();
                    s.put("id", smart != null && !smart.optString("id").isEmpty()
                            ? smart.optString("id") : java.util.UUID.randomUUID().toString());
                    s.put("platform", chosen[0]); s.put("ip", ip);
                    pairTv(s);
                    r.put("smart", s);
                    persistSaved();
                } catch (Exception e) { err = e.getMessage(); }
                final String fe = err;
                onUi(() -> {
                    if (fe == null) { toast("TV linked"); showPad(idx); }
                    else status.setText("Pairing failed: " + fe);
                });
            });
        });
        l.addView(save, lp(-1, dp(56), 16));
        Button codePair = btn("Pair Android TV with TV code (no debugging)", CHIP, INK, 99);
        codePair.setTextSize(15);
        codePair.setOnClickListener(v -> {
            String ip = ipField.getText().toString().trim();
            if (!ip.matches("\\d+\\.\\d+\\.\\d+\\.\\d+")) {
                toast("Enter the TV's IP address"); return;
            }
            chosen[0] = "androidtv"; paintPlat.run();
            startAtvCodePairing(ip, status, () -> {
                try {
                    JSONObject s = new JSONObject();
                    s.put("id", smart != null && !smart.optString("id").isEmpty()
                            ? smart.optString("id")
                            : java.util.UUID.randomUUID().toString());
                    s.put("platform", "androidtv"); s.put("ip", ip);
                    s.put("transport", "remote");
                    r.put("smart", s); persistSaved();
                } catch (Exception ignored) {}
                toast("TV linked — paired by TV code");
                showPad(idx);
            });
        });
        l.addView(codePair, lp(-1, dp(56), 12));
        Button adbPrompt = btn("Trigger ADB Allow prompt (Google TV)",
                CHIP, INK, 99);
        adbPrompt.setTextSize(15);
        adbPrompt.setOnClickListener(v -> {
            String ip = ipField.getText().toString().trim();
            if (!ip.matches("\\d+\\.\\d+\\.\\d+\\.\\d+")) {
                toast("Enter the TV's IP address"); return;
            }
            if (!"firetv".equals(chosen[0])) {
                chosen[0] = "androidtv"; paintPlat.run();
            }
            status.setText("Sending ADB public key to " + ip
                    + " — watch the TV and tap Allow / Always allow…");
            bg(() -> {
                String msg;
                try { msg = adbTriggerAllowPrompt(ip); }
                catch (Exception e) {
                    msg = "ADB prompt didn't complete: " + e.getMessage();
                }
                final String fm = msg;
                onUi(() -> status.setText(fm));
            });
        });
        l.addView(adbPrompt, lp(-1, dp(56), 12));
        l.addView(status, lp(-1, -2, 12));
        setContentView(scroll(l));
    }
    String guessPlatform(JSONObject r) {
        String brand = r.optString("brand").toLowerCase(Locale.US);
        String model = r.optString("model").toLowerCase(Locale.US);
        if (brand.contains("samsung")) return "samsung";
        if (brand.contains("lg")) return "lg";
        if (brand.contains("amazon") || brand.contains("insignia") || model.contains("fire")) return "firetv";
        if (model.contains("roku")) return "roku";
        return "androidtv";
    }
    /**
     * Find TVs three ways in parallel, because no single method covers all:
     *  1. SSDP M-SEARCH (Roku answers reliably; Samsung/LG usually do;
     *     Fire TV generally does NOT -- that was Justin's miss).
     *  2. mDNS/Bonjour PTR queries: _amzn-wplay._tcp (Fire TV),
     *     _androidtvremote2._tcp (Android/Google TV), _googlecast._tcp.
     *  3. Subnet port scan of the phone's /24: ADB 5555 (Fire/Android TV
     *     with ADB debugging on), Roku ECP 8060, Samsung 8001, LG 3000,
     *     with HTTP identity probes where the platform offers one.
     * Results merge by IP, specific platform beating generic ADB.
     * Returns rows {ip, label, platformKey}. Manual IP entry remains.
     */
    List<String[]> discoverTvs(String preferredPlatform,
                               Compat.StrCallback progress) {
        final Map<String, String[]> found = new java.util.concurrent.ConcurrentHashMap<>();
        final String ownIp = localIpv4();
        WifiManager.MulticastLock lock = multicastLock();
        java.util.concurrent.ExecutorService pool =
                java.util.concurrent.Executors.newFixedThreadPool(3);
        try {
            progress.accept("Scanning your Wi-Fi — asking TVs to identify themselves…");
            java.util.concurrent.Future<?> ssdp = pool.submit(() -> discoverSsdp(found));
            java.util.concurrent.Future<?> mdns = pool.submit(() -> discoverMdns(found));
            java.util.concurrent.Future<?> subnet = pool.submit(() -> {
                progress.accept("Scanning your Wi-Fi — checking TV ports"
                        + (ownIp.isEmpty() ? "" : " on " + ownIp.substring(0,
                                ownIp.lastIndexOf('.')) + ".0/24") + "…");
                discoverSubnet(found, ownIp, preferredPlatform);
            });
            for (java.util.concurrent.Future<?> f :
                    new java.util.concurrent.Future<?>[]{ssdp, mdns, subnet}) {
                try { f.get(14, java.util.concurrent.TimeUnit.SECONDS); }
                catch (Exception ignored) { f.cancel(true); }
            }
        } finally {
            pool.shutdownNow();
            if (lock != null) try { lock.release(); } catch (Exception ignored) {}
        }
        List<String[]> out = new ArrayList<>(found.values());
        Collections.sort(out, (a, b) -> a[1].compareToIgnoreCase(b[1]));
        progress.accept(out.isEmpty() ? "Scan finished — no TVs answered."
                : "Scan finished — found " + out.size() + " TV(s).");
        return out;
    }
    /** Merge a discovery hit; a specific platform/label wins over the
     *  generic "ADB open" guess for the same IP. */
    void mergeTv(Map<String, String[]> found, String ip, String label, String platform) {
        if (ip == null || ip.isEmpty()) return;
        String[] row = new String[]{ip, label, platform};
        String[] oldRow = found.get(ip);
        if (oldRow == null) { found.put(ip, row); return; }
        boolean oldGeneric = oldRow[1].contains("(ADB)");
        boolean newGeneric = row[1].contains("(ADB)");
        if (oldGeneric && !newGeneric) found.put(ip, row);
        else if (oldGeneric == newGeneric
                && row[1].length() > oldRow[1].length()) found.put(ip, row);
    }
    void discoverSsdp(Map<String, String[]> found) {
        try (DatagramSocket sock = new DatagramSocket()) {
            sock.setBroadcast(true); sock.setSoTimeout(400);
            for (String st : new String[]{"roku:ecp",
                    "urn:dial-multiscreen-org:service:dial:1",
                    "urn:schemas-upnp-org:device:MediaRenderer:1", "ssdp:all"}) {
                String msg = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n"
                        + "MAN: \"ssdp:discover\"\r\nMX: 2\r\nST: " + st + "\r\n\r\n";
                byte[] data = msg.getBytes(StandardCharsets.UTF_8);
                sock.send(new DatagramPacket(data, data.length,
                        InetAddress.getByName("239.255.255.250"), 1900));
                sock.send(new DatagramPacket(data, data.length,
                        InetAddress.getByName("255.255.255.255"), 1900));
            }
            long deadline = System.currentTimeMillis() + 3500;
            byte[] buf = new byte[4096];
            while (System.currentTimeMillis() < deadline) {
                try {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    sock.receive(p);
                    String resp = new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8);
                    String ip = p.getAddress().getHostAddress();
                    String low = resp.toLowerCase(Locale.US);
                    String plat = low.contains("roku") ? "roku"
                            : low.contains("samsung") ? "samsung"
                            : (low.contains("webos") || low.contains("lge")) ? "lg"
                            : (low.contains("fire tv") || low.contains("amazon")) ? "firetv"
                            : (low.contains("android") || low.contains("google")) ? "androidtv"
                            : null;
                    if (plat != null) {
                        String generic = "roku".equals(plat) ? "Roku TV"
                                : "samsung".equals(plat) ? "Samsung TV"
                                : "lg".equals(plat) ? "LG TV"
                                : "firetv".equals(plat) ? "Fire TV" : "Android TV";
                        mergeTv(found, ip, generic, plat);
                        // Description XML carries friendlyName + model.
                        String loc = ssdpLocation(resp);
                        if (!loc.isEmpty()) {
                            String label = upnpLabel(loc, generic);
                            if (!label.isEmpty()) mergeTv(found, ip, label, plat);
                        }
                    }
                } catch (Exception timeout) { }
            }
        } catch (Exception ignored) { }
    }
    void discoverMdns(Map<String, String[]> found) {
        String[] services = {"_amzn-wplay._tcp.local", "_androidtvremote2._tcp.local",
                "_androidtvremote._tcp.local", "_googlecast._tcp.local", "_roku._tcp.local"};
        java.util.Set<String> txtAsked = new java.util.HashSet<>();
        try (DatagramSocket sock = new DatagramSocket()) {
            sock.setBroadcast(true); sock.setSoTimeout(400);
            InetAddress group = InetAddress.getByName("224.0.0.251");
            long deadline = System.currentTimeMillis() + 4500;
            int sends = 0;
            byte[] buf = new byte[8192];
            while (System.currentTimeMillis() < deadline) {
                if (sends < 2) {
                    for (String svc : services) {
                        byte[] q = StreamingProtocol.mdnsQuery(svc);
                        sock.send(new DatagramPacket(q, q.length, group, 5353));
                    }
                    sends++;
                }
                try {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    sock.receive(p);
                    // Proper DNS parse: Cast TXT fn=/md= gives the real
                    // device name + model; instance names cover the rest.
                    String[] hit = StreamingProtocol.parseMdnsTv(
                            p.getData(), p.getLength());
                    if (hit == null) {
                        String text = new String(p.getData(), 0, p.getLength(),
                                StandardCharsets.ISO_8859_1);
                        String[] guess = StreamingProtocol.tvPlatformForMdns(text);
                        if (guess != null)
                            mergeTv(found, p.getAddress().getHostAddress(),
                                    guess[0], guess[1]);
                        continue;
                    }
                    mergeTv(found, p.getAddress().getHostAddress(), hit[0], hit[1]);
                    // PTR-only answer (no friendly name yet): ask for the
                    // instance's TXT record so fn=/md= can name it.
                    if (hit[2].isEmpty() && !hit[4].isEmpty()
                            && txtAsked.add(hit[4])) {
                        for (int qt : new int[]{16, 33}) {
                            byte[] q = StreamingProtocol.mdnsQuery(hit[4], qt);
                            sock.send(new DatagramPacket(q, q.length, group, 5353));
                        }
                    }
                } catch (Exception timeout) { }
            }
        } catch (Exception ignored) { }
    }
    void discoverSubnet(Map<String, String[]> found, String ownIp, String preferred) {
        List<String> hosts = StreamingProtocol.subnetHosts(ownIp);
        if (hosts.isEmpty()) return;
        java.util.concurrent.ExecutorService pool =
                java.util.concurrent.Executors.newFixedThreadPool(64);
        List<java.util.concurrent.Future<?>> futures = new ArrayList<>();
        for (String ip : hosts) {
            futures.add(pool.submit(() -> probeTvHost(found, ip, preferred)));
        }
        pool.shutdown();
        try { pool.awaitTermination(12, java.util.concurrent.TimeUnit.SECONDS); }
        catch (Exception ignored) { }
        pool.shutdownNow();
    }
    void probeTvHost(Map<String, String[]> found, String ip, String preferred) {
        // Roku ECP: identity probe confirms + names it.
        if (portOpen(ip, 8060, 250)) {
            String body = httpProbe(ip, 8060, "/query/device-info", 700);
            if (body.contains("device-info") || body.toLowerCase(Locale.US).contains("roku")) {
                String name = xmlTag(body, "user-device-name");
                if (name.isEmpty()) name = xmlTag(body, "friendly-device-name");
                String model = xmlTag(body, "model-name");
                mergeTv(found, ip, name.isEmpty()
                        ? StreamingProtocol.tvDisplayLabel("", model, "Roku TV")
                        : "Roku TV (" + name + ")", "roku");
                return;
            }
        }
        // Samsung Tizen REST.
        if (portOpen(ip, 8001, 250)) {
            String body = httpProbe(ip, 8001, "/api/v2/", 700);
            String low = body.toLowerCase(Locale.US);
            if (low.contains("samsung") || low.contains("tizen") || body.contains("\"device\"")) {
                String name = jsonStringField(body, "name");
                String model = jsonStringField(body, "modelName");
                mergeTv(found, ip, name.isEmpty()
                        ? StreamingProtocol.tvDisplayLabel("", model, "Samsung TV")
                        : "Samsung TV (" + name + ")", "samsung");
                return;
            }
        }
        // LG webOS (3000 plain / 3001 secure): port + HTTP banner check.
        if (portOpen(ip, 3000, 250)) {
            String body = httpProbe(ip, 3000, "/", 700).toLowerCase(Locale.US);
            if (body.contains("webos") || body.contains("lg") || body.isEmpty()) {
                mergeTv(found, ip, "LG TV", "lg");
                return;
            }
        }
        // Chromecast / Google TV Cast info: real name + model.
        if (portOpen(ip, 8008, 250)) {
            String label = castLabel(ip);
            if (!label.isEmpty()) {
                mergeTv(found, ip, label, "androidtv");
                // Still note ADB below if open (merge keeps longer label).
            }
        }
        // Android TV Remote service (v2 pairing 6467 / control 6466):
        // present on Android/Google TV even when ADB debugging is off,
        // so a Hauser-type set still shows up in discovery. Control
        // itself rides ADB once network debugging is enabled.
        if (portOpen(ip, 6466, 250) || portOpen(ip, 6467, 250)) {
            mergeTv(found, ip, "Android TV (remote service)", "androidtv");
        }
        // ADB: Fire TV / Android TV with ADB debugging on. Platform is a
        // guess -- prefer what the user already picked for this TV.
        if (portOpen(ip, 5555, 250)) {
            boolean fire = "firetv".equals(preferred);
            mergeTv(found, ip, fire ? "Fire TV (ADB)" : "Android / Fire TV (ADB)",
                    fire ? "firetv" : "androidtv");
        }
    }
    /** Chromecast/Google TV name+model via Cast setup info, then the
     *  UPnP device description. "" if neither answers. */
    String castLabel(String ip) {
        String body = httpProbe(ip, 8008,
                "/setup/eureka_info?options=detail", 800);
        if (!body.isEmpty()) {
            String name = jsonStringField(body, "name");
            String model = jsonStringField(body, "model_name");
            if (model.isEmpty()) model = jsonStringField(body, "modelName");
            String maker = jsonStringField(body, "manufacturer");
            if (!model.isEmpty() && !maker.isEmpty()
                    && !model.toLowerCase(Locale.US)
                            .contains(maker.toLowerCase(Locale.US)))
                model = maker + " " + model;
            if (!name.isEmpty() || !model.isEmpty())
                return StreamingProtocol.tvDisplayLabel(name, model,
                        "Chromecast / Google TV");
        }
        String label = upnpLabel("http://" + ip + ":8008/ssdp/device-desc.xml",
                "Chromecast / Google TV");
        return label.equals("Chromecast / Google TV") ? "" : label;
    }
    String xmlTag(String body, String tag) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("<" + tag + ">([^<]+)</" + tag + ">").matcher(body);
        return m.find() ? m.group(1).trim() : "";
    }
    String jsonStringField(String body, String field) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\"" + field + "\"\\s*:\\s*\"([^\"]+)\"").matcher(body);
        return m.find() ? m.group(1).trim() : "";
    }
    String ssdpLocation(String resp) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?im)^LOCATION:\\s*(\\S+)").matcher(resp);
        return m.find() ? m.group(1).trim() : "";
    }
    /** Friendly name / brand+model from a UPnP description URL. */
    String upnpLabel(String url, String generic) {
        try {
            java.net.URL u = new java.net.URL(url);
            int port = u.getPort() > 0 ? u.getPort() : 80;
            String path = u.getPath().isEmpty() ? "/" : u.getPath();
            String body = httpProbe(u.getHost(), port, path, 900);
            if (body.isEmpty()) return "";
            String name = xmlTag(body, "friendlyName");
            String model = xmlTag(body, "modelName");
            String maker = xmlTag(body, "manufacturer");
            if (!model.isEmpty() && !maker.isEmpty()
                    && !model.toLowerCase(Locale.US)
                            .contains(maker.toLowerCase(Locale.US)))
                model = maker + " " + model;
            return StreamingProtocol.tvDisplayLabel(name, model, generic);
        } catch (Exception e) { return ""; }
    }
    /** Short-timeout HTTP GET returning a body snippet ("" on failure). */
    String httpProbe(String ip, int port, String path, int timeoutMs) {
        try (java.net.Socket s = new java.net.Socket()) {
            s.connect(new InetSocketAddress(ip, port), timeoutMs);
            s.setSoTimeout(timeoutMs);
            OutputStream out = s.getOutputStream();
            out.write(("GET " + path + " HTTP/1.0\r\nHost: " + ip + "\r\n\r\n")
                    .getBytes(StandardCharsets.UTF_8));
            out.flush();
            InputStream in = s.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096]; int n;
            while (bos.size() < 16384 && (n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) { return ""; }
    }
    String localIpv4() {
        try {
            WifiManager wm = (WifiManager) getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            if (wm != null && wm.getConnectionInfo() != null) {
                int ip = wm.getConnectionInfo().getIpAddress();
                if (ip != 0) return (ip & 0xFF) + "." + ((ip >> 8) & 0xFF) + "."
                        + ((ip >> 16) & 0xFF) + "." + ((ip >> 24) & 0xFF);
            }
        } catch (Exception ignored) { }
        try {
            java.util.Enumeration<java.net.NetworkInterface> ifs =
                    java.net.NetworkInterface.getNetworkInterfaces();
            while (ifs.hasMoreElements()) {
                java.util.Enumeration<InetAddress> addrs = ifs.nextElement().getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress a = addrs.nextElement();
                    if (!a.isLoopbackAddress() && a.isSiteLocalAddress()
                            && a.getHostAddress().contains("."))
                        return a.getHostAddress();
                }
            }
        } catch (Exception ignored) { }
        return "";
    }
    boolean portOpen(String ip, int port) { return portOpen(ip, port, 600); }
    boolean portOpen(String ip, int port, int timeoutMs) {
        try (java.net.Socket s = new java.net.Socket()) {
            s.connect(new InetSocketAddress(ip, port), timeoutMs);
            return true;
        } catch (Exception e) { return false; }
    }

    // ---------- Android TV Remote v2 (6467 pairing / 6466 control) ----------
    // Real alternative when IR gets no answer and ADB debugging is off
    // (Hauser): pair with the 6-character code the TV shows, then the
    // pad rides the paired TLS session. Identity cert is stable.
    synchronized byte[][] atvIdentity() throws Exception {
        String combined = loadSecret("atv_remote_identity");
        if (combined.contains(".")) {
            String[] parts = combined.split("\\.", 2);
            try {
                byte[] priv = Base64.decode(parts[0], Base64.NO_WRAP);
                byte[] cert = Base64.decode(parts[1], Base64.NO_WRAP);
                AtvRemoteClient.parseCert(cert);
                AtvRemoteClient.parseKey(priv);
                return new byte[][]{priv, cert};
            } catch (Exception corrupt) {
                atvLog("stored remote identity unreadable -- regenerating");
            }
        }
        byte[][] id = AtvRemoteProtocol.generateIdentity();
        storeSecret("atv_remote_identity",
                Base64.encodeToString(id[0], Base64.NO_WRAP) + "."
                + Base64.encodeToString(id[1], Base64.NO_WRAP));
        atvLog("new Android TV Remote identity generated");
        return id;
    }
    synchronized void atvLog(String line) {
        AtvRemoteClient.log = this::atvLog;
        String when = new java.text.SimpleDateFormat("MMM d h:mm:ss a",
                java.util.Locale.US).format(new java.util.Date());
        String prev = prefs.getString("atv_remote_log", "");
        String next = (prev.isEmpty() ? "" : prev + "\n") + when + "  " + line;
        String[] lines = next.split("\n");
        if (lines.length > 40) {
            StringBuilder sb = new StringBuilder();
            for (int i = lines.length - 40; i < lines.length; i++) {
                if (sb.length() > 0) sb.append("\n");
                sb.append(lines[i]);
            }
            next = sb.toString();
        }
        prefs.edit().putString("atv_remote_log", next).apply();
    }
    boolean isRemoteTransport(JSONObject smart) {
        return smart != null && "remote".equals(smart.optString("transport"));
    }
    /** Code-pairing flow: handshake in bg, dialog for the TV code,
     *  onDone (UI thread) saves the device/link. */
    void startAtvCodePairing(String ip, TextView status, Runnable onDone) {
        status.setText("Connecting to TV code pairing (6467)… watch the TV "
                + "for a 6-character code.");
        atvLog("code pairing start " + ip + ":6467");
        bg(() -> {
            AtvRemoteClient.Pairing pairing = null;
            String err = null;
            try {
                byte[][] id = atvIdentity();
                pairing = AtvRemoteClient.beginPairing(ip, id[0], id[1]);
            } catch (Exception e) { err = e.getMessage(); }
            final AtvRemoteClient.Pairing fp = pairing;
            final String fe = err;
            onUi(() -> {
                if (fe != null || fp == null) {
                    atvLog("code pairing failed: " + fe);
                    status.setText("Code pairing failed: " + fe
                            + " Check the TV is on, same Wi-Fi (not guest), "
                            + "and the IP in TV Settings → Network. Some "
                            + "sets need Settings → Apps → Android TV Remote "
                            + "Service enabled.");
                    return;
                }
                status.setText("Code should be on the TV now.");
                EditText codeIn = new EditText(this); styleInput(codeIn);
                codeIn.setHint("6-character code, e.g. A1B2C3");
                codeIn.setSingleLine(true); codeIn.setTextSize(20);
                codeIn.setAllCaps(true);
                codeIn.setPadding(dp(18), dp(14), dp(18), dp(14));
                AlertDialog d = themedDialog()
                        .setTitle("Enter the code on your TV")
                        .setMessage("Type the 6 characters shown on the TV. "
                                + "No developer options needed.")
                        .setView(codeIn)
                        .setPositiveButton("Pair", (dd, w) -> {
                            String code = codeIn.getText().toString();
                            status.setText("Pairing…");
                            bg(() -> {
                                String e2 = null;
                                try { AtvRemoteClient.finishPairing(fp, code); }
                                catch (Exception e) { e2 = e.getMessage(); fp.close(); }
                                final String fe2 = e2;
                                onUi(() -> {
                                    if (fe2 == null) {
                                        atvLog("code pairing success " + ip);
                                        onDone.run();
                                    } else {
                                        atvLog("code pairing submit failed: " + fe2);
                                        status.setText("Pairing failed: " + fe2
                                                + " Tap Pair with TV code to "
                                                + "get a fresh code.");
                                    }
                                });
                            });
                        })
                        .setNegativeButton("Cancel", (dd, w) -> fp.close())
                        .create();
                d.setOnShowListener(dd -> styleOledDialog(d));
                d.show();
            });
        });
    }
    /** Shareable diagnostics: blaster, phone, saved TVs, pairing log.
     *  No secrets, no pairing codes. Shared by Share diagnostics and
     *  Report an issue (v7.39) so both attach the exact same text. */
    String diagnosticsText(String context) {
        StringBuilder sb = new StringBuilder();
        sb.append("Couch Commander ").append(currentVersionName())
                .append(" diagnostics\n");
        sb.append("Context: ").append(context).append("\n");
        sb.append("Phone: ").append(android.os.Build.MANUFACTURER).append(" ")
                .append(android.os.Build.MODEL).append(" (Android ")
                .append(android.os.Build.VERSION.RELEASE).append(")\n");
        sb.append("IR blaster: ").append(hasIr() ? "detected"
                : findDongle() != null ? "USB dongle" : "NOT detected")
                .append("\n");
        sb.append("IR output: setting=").append(irOutputMode())
                .append(" effective=").append(DongleProtocol.resolveIrOutput(
                        irOutputMode(), hasIr(), findDongle() != null, ir != null))
                .append(" dongle=").append(findDongle() != null)
                .append("\n");
        sb.append(irOutputDiagLine()).append("\n");
        if (!lastIrDiag.isEmpty())
            sb.append("Last IR send: ").append(lastIrDiag).append("\n");
        sb.append("Phone IP: ").append(localIpv4()).append("\n");
        sb.append("App versionCode: ").append(currentVersionCode())
                .append(" signing cert SHA-256: ")
                .append(signingCertSha()).append("\n");
        String lastInstall = prefs.getString("install_last_result", "");
        if (!lastInstall.isEmpty())
            sb.append("Last update install: ").append(lastInstall)
                    .append("\n");
        sb.append(lastExitLine());
        for (JSONObject r : saved) {
            JSONObject sm = "Smart TV".equals(r.optString("type"))
                    ? r.optJSONObject("smart") : linkedSmart(r);
            sb.append("Device: ").append(r.optString("name"))
                    .append(" [").append(r.optString("type")).append("] ")
                    .append(r.optString("brand")).append(" ")
                    .append(r.optString("model"));
            if (sm != null) sb.append(" smart=").append(sm.optString("platform"))
                    .append("@").append(sm.optString("ip"))
                    .append(" transport=").append(sm.optString("transport", "adb"));
            sb.append("\n");
            sb.append(powerDebugLine(devKey(r), r.optString("name"))).append("\n");
        }
        String log = prefs.getString("atv_remote_log", "");
        if (!log.isEmpty()) sb.append("\nAndroid TV Remote log:\n")
                .append(log).append("\n");
        String adbSteps = prefs.getString("adb_auth_steps", "");
        if (!adbSteps.isEmpty()) sb.append("\nADB log:\n")
                .append(adbSteps).append("\n");
        return sb.toString();
    }
    /** Why the previous process died (Android 11+), so a cold-start
     *  crash that left no stack trace still leaves evidence. */
    String lastExitLine() {
        if (Build.VERSION.SDK_INT < 30) return "";
        try {
            android.app.ActivityManager am = (android.app.ActivityManager)
                    getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return "";
            java.util.List<android.app.ApplicationExitInfo> exits =
                    am.getHistoricalProcessExitReasons(getPackageName(), 0, 1);
            if (exits == null || exits.isEmpty()) return "";
            android.app.ApplicationExitInfo e = exits.get(0);
            String desc = e.getDescription();
            return "Last exit: reason=" + e.getReason()
                    + " status=" + e.getStatus()
                    + (desc == null || desc.isEmpty() ? "" : " " + desc)
                    + " at " + new Date(e.getTimestamp()) + "\n";
        } catch (Throwable t) {
            return "";
        }
    }
    void shareDiagnostics(String context) {
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_SUBJECT, "Couch Commander diagnostics");
        share.putExtra(Intent.EXTRA_TEXT, diagnosticsText(context));
        try { startActivity(Intent.createChooser(share, "Share diagnostics")); }
        catch (Exception e) { toast("No app to share with"); }
    }

    // ---------- Report an issue (v7.39) ----------
    // One tap to a prefilled GitHub issue. Deliberately NOT filed via
    // the GitHub API: that needs a token, and a token baked into the
    // APK could be extracted by anyone (spam/abuse, then revocation).
    // The app fills in title + description + full diagnostics and
    // opens GitHub; the user reviews and taps Submit there.
    void reportIssue(String context) { reportIssue(context, ""); }
    void reportIssue(final String context, String prefill) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(14), dp(22), dp(4));
        final EditText et = new EditText(this); styleInput(et);
        et.setHint("What happened? (e.g. Hauser TV still doesn't respond, try 12)");
        et.setText(prefill == null ? "" : prefill);
        et.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        et.setMinLines(4); et.setGravity(Gravity.TOP);
        et.setTextSize(16); et.setBackground(round(CHIP, 14));
        et.setPadding(dp(16), dp(14), dp(16), dp(14));
        box.addView(et, new LinearLayout.LayoutParams(-1, -2));
        TextView note = text("Diagnostics are auto-attached (app version, "
                + "phone, blaster, saved device names + LAN IPs, recent "
                + "logs). Review before submitting \u2014 nothing is sent "
                + "until you tap Submit on GitHub, and you'll need to be "
                + "signed in to GitHub (once).", 13, SUB, false);
        box.addView(note, lp(-1, -2, 12));
        final AlertDialog[] holder = new AlertDialog[1];
        Button open = btn("Open GitHub issue", BLUE, onAccent(), 99);
        open.setMinHeight(dp(52));
        open.setOnClickListener(v -> {
            String url = ReportProtocol.issueUrl(
                    et.getText().toString(), diagnosticsText(context),
                    currentVersionName());
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                toast("GitHub opened with everything filled in \u2014 tap Submit");
                if (holder[0] != null) holder[0].dismiss();
            } catch (Exception e) {
                copyReport(et.getText().toString(), context);
                toast("No browser found \u2014 report copied instead");
            }
        });
        box.addView(open, lp(-1, -2, 14));
        LinearLayout rowBtns = row();
        Button copy = btn("Copy report", CHIP, INK, 99);
        copy.setLayoutParams(new LinearLayout.LayoutParams(0, dp(50), 1));
        copy.setOnClickListener(v -> {
            copyReport(et.getText().toString(), context);
            toast("Report copied \u2014 paste it into a GitHub issue");
        });
        Button shareBtn = btn("Share instead", CHIP, INK, 99);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, dp(50), 1);
        sp.leftMargin = dp(12); shareBtn.setLayoutParams(sp);
        shareBtn.setOnClickListener(v -> {
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("text/plain");
            share.putExtra(Intent.EXTRA_SUBJECT, ReportProtocol.titleFor(
                    et.getText().toString(), currentVersionName()));
            share.putExtra(Intent.EXTRA_TEXT, ReportProtocol.reportText(
                    et.getText().toString(), diagnosticsText(context),
                    currentVersionName()));
            try {
                startActivity(Intent.createChooser(share, "Share issue report"));
                if (holder[0] != null) holder[0].dismiss();
            } catch (Exception e) { toast("No app to share with"); }
        });
        rowBtns.addView(copy); rowBtns.addView(shareBtn);
        box.addView(rowBtns, lp(-1, -2, 10));
        AlertDialog dialog = themedDialog().setTitle("Report an issue")
            .setView(box).setNegativeButton("Cancel", null).create();
        holder[0] = dialog;
        dialog.setOnShowListener(d -> {
            styleOledDialog(dialog); styleDialogButtons(dialog, false);
        });
        dialog.show();
    }
    void copyReport(String description, String context) {
        try {
            ClipboardManager cm = (ClipboardManager)
                    getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(
                    "Couch Commander issue report",
                    ReportProtocol.reportText(description,
                            diagnosticsText(context), currentVersionName())));
        } catch (Exception ignored) {}
    }

    // ---------- Crash capture (v7.39, hardened v7.40) ----------
    void installCrashCapture() {
        // Installed in CcApplication before any component runs; this
        // call is just a belt-and-braces no-op if already installed.
        CcApplication.installCrashCapture(this);
    }
    void checkPendingCrashReport() {
        if (prefs == null || activityGone()) return;
        final String trace = prefs.getString("pending_crash_report", "");
        if (trace.isEmpty()) return;
        final String crashedVersion =
                prefs.getString("pending_crash_version", currentVersionName());
        // Clear BEFORE showing anything (commit, not apply): if the
        // dialog itself or the process dies here, the next launch
        // must not loop on the same crash report forever. The trace
        // lives in memory for the Report button.
        try {
            prefs.edit().remove("pending_crash_report")
                    .remove("pending_crash_version")
                    .remove("pending_crash_at").commit();
        } catch (Throwable ignored) {}
        try {
            AlertDialog dialog = themedDialog()
                .setTitle("Couch Commander crashed last time")
                .setMessage("Send the report? It opens GitHub with the crash "
                        + "and diagnostics filled in \u2014 review it, then tap "
                        + "Submit. Nothing is sent until you do.")
                .setPositiveButton("Report", (d, w) -> {
                    reportIssue("Crash report (v" + crashedVersion + ")",
                            "Couch Commander crashed last time (v"
                            + crashedVersion + ").\n\nWhat I was doing: "
                            + "\n\nCrash:\n" + trace);
                })
                .setNegativeButton("Dismiss", null)
                .create();
            dialog.setOnShowListener(d -> {
                try {
                    styleOledDialog(dialog); styleDialogButtons(dialog, false);
                } catch (Throwable ignored) {}
            });
            if (!activityGone()) dialog.show();
        } catch (Throwable ignored) {}
    }
    void pairTv(JSONObject smart) throws Exception {
        String platform = smart.optString("platform"), ip = smart.optString("ip");
        switch (platform) {
            case "roku": {
                HttpRes res = http("GET", "http://" + ip + ":8060/query/device-info", null, null);
                if (res.code != 200 || !res.body.contains("device-info"))
                    throw new Exception("no Roku answered at " + ip + " (check Control by mobile apps is Enabled)");
                break;
            }
            case "samsung": {
                HttpRes res = http("GET", "http://" + ip + ":8001/api/v2/", null, null);
                if (res.code != 200) throw new Exception("no Samsung TV answered at " + ip);
                String token = samsungPair(ip);
                if (token != null) storeSecret("tv_" + smart.optString("id"), token);
                break;
            }
            case "lg": {
                String key = lgPair(ip, loadSecret("tv_" + smart.optString("id")));
                if (key != null) storeSecret("tv_" + smart.optString("id"), key);
                break;
            }
            default: {
                if (isRemoteTransport(smart)) {
                    byte[][] id = atvIdentity();
                    Integer st = AtvRemoteClient.probeStarted(ip, id[0], id[1]);
                    if (st == null) throw new Exception("paired TV not answering "
                            + "on 6466 -- same Wi-Fi? TV on? Re-pair with TV code.");
                    break;
                }
                String out = adbShell(ip, "echo couchcommander");
                if (!out.contains("couchcommander")) {
                    boolean remoteSvc = portOpen(ip, 6466, 400)
                            || portOpen(ip, 6467, 400);
                    boolean cast = portOpen(ip, 8008, 400)
                            || portOpen(ip, 8009, 400);
                    throw new Exception(remoteSvc || cast
                        ? "TV found at " + ip + " (Android TV service answering) but "
                          + "ADB debugging is off. On the TV: Settings → System → "
                          + "About → tap Build 7 times → Developer options → "
                          + "USB/Network debugging ON, then pair again and accept Allow. "
                          + "Or use Pair with TV code (no debugging)."
                        : "Nothing answered at " + ip + ". Check the TV is on, on the "
                          + "same Wi-Fi (not guest), the IP in TV Settings → Network, "
                          + "and enable network debugging (Developer options).");
                }
            }
        }
        captureTvMac(smart); // best effort; enables Wake-on-LAN power-on
    }
    /** Learn the TV's MAC while it's awake so power-on can Wake-on-LAN. */
    void captureTvMac(JSONObject smart) {
        try {
            String platform = smart.optString("platform"), ip = smart.optString("ip");
            String mac = "";
            switch (platform) {
                case "roku": {
                    HttpRes res = http("GET", "http://" + ip + ":8060/query/device-info", null, null);
                    mac = SmartTvProtocol.findMacField(res.body,
                            "wifi-mac", "ethernet-mac", "mac-address");
                    break;
                }
                case "samsung": {
                    HttpRes res = http("GET", "http://" + ip + ":8001/api/v2/", null, null);
                    mac = SmartTvProtocol.findMacField(res.body,
                            "macAddress", "mac", "wifiMac");
                    break;
                }
                case "lg": {
                    String key = loadSecret("tv_" + smart.optString("id"));
                    try {
                        String body = lgRequestBody(ip, key,
                                "ssap://system/getSystemInfo", null);
                        mac = SmartTvProtocol.findMacField(body,
                                "macAddress", "mac", "wifiMac");
                    } catch (Exception ignored) {}
                    break;
                }
                default: {
                    if (isRemoteTransport(smart)) break;
                    String out = adbShell(ip, "cat /sys/class/net/wlan0/address; "
                            + "cat /sys/class/net/eth0/address; ip link show wlan0; "
                            + "ip link show eth0");
                    mac = SmartTvProtocol.findMac(out);
                }
            }
            if (!mac.isEmpty()) smart.put("mac", mac);
        } catch (Exception ignored) { }
    }
    void launchService(int idx, JSONObject r, StreamingProtocol.Service svc, String title) {
        JSONObject smart = linkedSmart(r);
        if (smart == null) { showLinkNetwork(idx); return; }
        toast(title == null ? "Opening " + svc.name + "…"
                : svc == null ? "Searching \"" + title + "\" on TV…"
                : "Searching \"" + title + "\" on " + svc.name + "…");
        bg(() -> {
            String err = null;
            try { launchServiceBlocking(smart, svc, title); }
            catch (Exception e) { err = e.getMessage(); }
            if (err != null) { final String fe = err; onUi(() -> toast("TV said no: " + fe)); }
        });
    }
    void launchServiceBlocking(JSONObject smart, StreamingProtocol.Service svc, String title) throws Exception {
        String platform = smart.optString("platform"), ip = smart.optString("ip");
        switch (platform) {
            case "roku": {
                if (svc == null) {
                    HttpRes res = http("POST", StreamingProtocol.rokuSearchUrl(ip, title), "", null);
                    if (res.code >= 400) throw new Exception("Roku search rejected (" + res.code + ") — enable Control by mobile apps");
                    break;
                }
                int appId = svc.rokuId;
                try {
                    HttpRes apps = http("GET", "http://" + ip + ":8060/query/apps", null, null);
                    appId = StreamingProtocol.rokuAppId(svc, StreamingProtocol.parseRokuApps(apps.body));
                } catch (Exception ignored) {}
                if (appId == 0) throw new Exception(svc.name + " isn't installed on this Roku");
                HttpRes res = http("POST", StreamingProtocol.rokuLaunchUrl(ip, appId), "", null);
                if (res.code >= 400) throw new Exception("Roku launch rejected (" + res.code + ")");
                if (title != null) {
                    Thread.sleep(3500);
                    for (char c : title.toCharArray())
                        http("POST", StreamingProtocol.rokuKeyUrl(ip,
                                "Lit_" + StreamingProtocol.enc(String.valueOf(c))), "", null);
                }
                break;
            }
            case "samsung": {
                if (svc == null) {
                    samsungKey(ip, loadSecret("tv_" + smart.optString("id")), "KEY_SEARCH");
                    onUi(() -> toast("TV search is open — pick a result with the D-pad"));
                    break;
                }
                boolean ok = false;
                for (String id : new String[]{svc.samsungAppId, svc.name}) {
                    if (id == null || id.isEmpty()) continue;
                    try {
                        HttpRes res = http("POST", StreamingProtocol.samsungLaunchUrl(ip, id), "", null);
                        if (res.code < 400) { ok = true; break; }
                    } catch (Exception ignored) {}
                }
                if (!ok) throw new Exception(svc.name + " launch failed (app id varies by region/model)");
                if (title != null)
                    onUi(() -> toast(svc.name + " is open — Samsung doesn't let apps type searches, use its search with the D-pad"));
                break;
            }
            case "lg": {
                String key = loadSecret("tv_" + smart.optString("id"));
                if (svc == null) {
                    lgRequest(ip, key, "ssap://system.launcher/launch",
                            "{\"id\":\"com.webos.app.discovery\"}");
                    break;
                }
                lgRequest(ip, key, "ssap://system.launcher/launch",
                        "{\"id\":\"" + svc.lgAppId + "\"}");
                if (title != null) {
                    Thread.sleep(3000);
                    try { lgRequest(ip, key, "ssap://com.webos.service.ime/insertText",
                            "{\"text\":\"" + StreamingProtocol.jsonEscape(title) + "\",\"replace\":0}"); }
                    catch (Exception ignored) { }
                }
                break;
            }
            default: {
                if (isRemoteTransport(smart)) {
                    byte[][] id = atvIdentity();
                    String link = svc != null && title != null
                            && svc.searchUrl != null
                            ? String.format(svc.searchUrl,
                                    StreamingProtocol.enc(title))
                            : svc != null ? "market://launch?id="
                                    + svc.androidPackage
                            : "https://www.google.com/search?q="
                                    + StreamingProtocol.enc(title == null ? "" : title);
                    AtvRemoteClient.sendAppLink(ip, id[0], id[1], link);
                    break;
                }
                String cmd = svc == null
                        ? StreamingProtocol.adbGlobalSearchCommand(title)
                        : title == null ? StreamingProtocol.adbLaunchCommand(svc)
                        : StreamingProtocol.adbSearchCommand(svc, title);
                String out = adbShell(ip, cmd);
                if (out.contains("Error") && out.contains("not exist"))
                    throw new Exception(svc != null ? svc.name + " isn't installed on this TV" : "search failed");
            }
        }
    }

    // ---------- Samsung / LG WebSocket clients (hand-rolled) ----------
    java.net.Socket wsConnect(String ip, int port, String path, boolean tls) throws Exception {
        java.net.Socket sock;
        if (tls && Compat.isLocalLanHost(ip)) {
            javax.net.ssl.SSLContext ctx = javax.net.ssl.SSLContext.getInstance("TLS");
            ctx.init(null, new javax.net.ssl.TrustManager[]{new javax.net.ssl.X509TrustManager() {
                public void checkClientTrusted(java.security.cert.X509Certificate[] c, String a) {}
                public void checkServerTrusted(java.security.cert.X509Certificate[] c, String a) {}
                public java.security.cert.X509Certificate[] getAcceptedIssuers() { return new java.security.cert.X509Certificate[0]; }
            }}, new java.security.SecureRandom());
            sock = Compat.tls12Factory(ctx.getSocketFactory()).createSocket();
        } else if (tls) {
            sock = Compat.tls12DefaultFactory().createSocket();
        } else sock = new java.net.Socket();
        sock.connect(new InetSocketAddress(ip, port), 6000);
        sock.setSoTimeout(15000);
        OutputStream out = sock.getOutputStream();
        out.write(StreamingProtocol.wsHandshakeRequest(ip, port, path)
                .getBytes(StandardCharsets.UTF_8));
        out.flush();
        InputStream in = sock.getInputStream();
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        int matched = 0;
        while (matched < 4) {
            int b = in.read();
            if (b < 0) throw new Exception("TV closed the connection");
            head.write(b);
            matched = (b == "\r\n\r\n".charAt(matched)) ? matched + 1 : (b == '\r' ? 1 : 0);
        }
        String resp = head.toString("UTF-8");
        if (!resp.contains("101")) throw new Exception("WebSocket upgrade refused");
        return sock;
    }
    void wsSend(java.net.Socket sock, String text) throws Exception {
        OutputStream out = sock.getOutputStream();
        out.write(StreamingProtocol.wsTextFrame(text));
        out.flush();
    }
    String wsReadUntil(java.net.Socket sock, String needle, long timeoutMs) throws Exception {
        InputStream in = sock.getInputStream();
        sock.setSoTimeout(1000);
        byte[] buf = new byte[65536];
        int len = 0;
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            String[] frame = StreamingProtocol.wsDecodeFrame(buf, len);
            if (frame != null) {
                int consumed = Integer.parseInt(frame[1]);
                System.arraycopy(buf, consumed, buf, 0, len - consumed);
                len -= consumed;
                if (frame[0] != null && (needle == null || frame[0].contains(needle)))
                    return frame[0];
                continue;
            }
            try {
                int n = in.read(buf, len, buf.length - len);
                if (n < 0) break;
                len += n;
            } catch (java.net.SocketTimeoutException ignored) {}
        }
        return null;
    }
    String samsungPair(String ip) throws Exception {
        String name = Base64.encodeToString("Couch Commander".getBytes(StandardCharsets.UTF_8),
                Base64.NO_WRAP);
        try (java.net.Socket sock = wsConnect(ip, 8002,
                StreamingProtocol.samsungWsPath(name, null), true)) {
            String msg = wsReadUntil(sock, "ms.channel.connect", 45000);
            if (msg == null) throw new Exception("no answer — accept the Allow prompt on the TV");
            return StreamingProtocol.parseSamsungToken(msg);
        }
    }
    void samsungKey(String ip, String token, String key) throws Exception {
        String name = Base64.encodeToString("Couch Commander".getBytes(StandardCharsets.UTF_8),
                Base64.NO_WRAP);
        try (java.net.Socket sock = wsConnect(ip, 8002,
                StreamingProtocol.samsungWsPath(name, token), true)) {
            wsReadUntil(sock, "ms.channel.connect", 10000);
            wsSend(sock, StreamingProtocol.samsungKeyJson(key));
            Thread.sleep(300);
        }
    }
    String lgPair(String ip, String existingKey) throws Exception {
        Exception last = null;
        for (int[] cfg : new int[][]{{3001, 1}, {3000, 0}}) {
            try (java.net.Socket sock = wsConnect(ip, cfg[0], "/", cfg[1] == 1)) {
                wsSend(sock, StreamingProtocol.lgRegisterJson(existingKey));
                String msg = wsReadUntil(sock, "registered", 60000);
                String key = StreamingProtocol.parseLgClientKey(msg);
                if (key != null) return key;
                if (msg != null) return existingKey;
                last = new Exception("no answer — accept the pairing prompt on the TV");
            } catch (Exception e) { last = e; }
        }
        throw last != null ? last : new Exception("LG pairing failed");
    }
    void lgRequest(String ip, String key, String uri, String payload) throws Exception {
        lgRequestBody(ip, key, uri, payload);
    }
    String lgRequestBody(String ip, String key, String uri, String payload) throws Exception {
        Exception last = null;
        for (int[] cfg : new int[][]{{3001, 1}, {3000, 0}}) {
            try (java.net.Socket sock = wsConnect(ip, cfg[0], "/", cfg[1] == 1)) {
                wsSend(sock, StreamingProtocol.lgRegisterJson(key));
                String reg = wsReadUntil(sock, "registered", 20000);
                if (reg == null) throw new Exception("LG didn't accept the pairing key — re-link the TV");
                wsSend(sock, StreamingProtocol.lgRequestJson("req1", uri, payload));
                String resp = wsReadUntil(sock, "req1", 8000);
                if (resp != null && resp.contains("\"error\""))
                    throw new Exception("LG refused the request");
                return resp == null ? "" : resp;
            } catch (Exception e) { last = e; }
        }
        throw last != null ? last : new Exception("LG request failed");
    }

    // ---------- ADB client (Android TV / Fire TV) ----------
    java.security.KeyPair adbKeyCache;
    // Combined single-secret storage ("adb_keypair" = privB64 + "." + pubB64)
    // so the pair can never be half-written / mismatched by interleaved
    // stores; legacy adb_priv/adb_pub are read as fallback and migrated.
    // synchronized: parallel launches must never race into generating two
    // identities and storing priv from one with pub from the other.
    synchronized java.security.KeyPair adbKeyPair() throws Exception {
        if (adbKeyCache != null) return adbKeyCache;
        java.security.KeyFactory kf = java.security.KeyFactory.getInstance("RSA");
        String priv = "", pub = "";
        String combined = loadSecret("adb_keypair");
        if (combined.contains(".")) {
            String[] parts = combined.split("\\.", 2);
            priv = parts[0]; pub = parts[1];
        }
        if (priv.isEmpty() || pub.isEmpty()) {
            priv = loadSecret("adb_priv"); pub = loadSecret("adb_pub");
        }
        if (!priv.isEmpty() && !pub.isEmpty()) {
            try {
                java.security.KeyPair kp = new java.security.KeyPair(
                        kf.generatePublic(new java.security.spec.X509EncodedKeySpec(
                                Base64.decode(pub, Base64.NO_WRAP))),
                        kf.generatePrivate(new java.security.spec.PKCS8EncodedKeySpec(
                                Base64.decode(priv, Base64.NO_WRAP))));
                // Verify the pair matches using the real ADB AUTH signing
                // construction (token-as-SHA1-digest), not SHA1withRSA.
                byte[] probe = new byte[20];
                new java.security.SecureRandom().nextBytes(probe);
                java.security.interfaces.RSAPrivateKey privKey =
                        (java.security.interfaces.RSAPrivateKey) kp.getPrivate();
                java.security.interfaces.RSAPublicKey pubKey =
                        (java.security.interfaces.RSAPublicKey) kp.getPublic();
                byte[] sig = StreamingProtocol.adbSignToken(
                        privKey.getPrivateExponent(), privKey.getModulus(), probe);
                if (StreamingProtocol.adbVerifyToken(
                        pubKey.getPublicExponent(), pubKey.getModulus(), probe, sig)) {
                    if (combined.isEmpty()) // migrate legacy pair to combined secret
                        storeSecret("adb_keypair", priv + "." + pub);
                    adbKeyCache = kp; return kp;
                }
                adbAuthStep("stored ADB key pair failed self-check — regenerating");
            } catch (Exception corrupt) {
                adbAuthStep("stored ADB key unreadable (" + corrupt.getClass().getSimpleName()
                        + ") — regenerating");
            }
        }
        java.security.KeyPairGenerator gen = java.security.KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        java.security.KeyPair kp = gen.generateKeyPair();
        String privB64 = Base64.encodeToString(kp.getPrivate().getEncoded(), Base64.NO_WRAP);
        String pubB64 = Base64.encodeToString(kp.getPublic().getEncoded(), Base64.NO_WRAP);
        storeSecret("adb_keypair", privB64 + "." + pubB64);
        storeSecret("adb_priv", privB64);
        storeSecret("adb_pub", pubB64);
        adbKeyCache = kp;
        adbAuthStep("new ADB identity generated, MD5 "
                + StreamingProtocol.adbMd5Fingerprint(
                        ((java.security.interfaces.RSAPublicKey) kp.getPublic()).getModulus(),
                        ((java.security.interfaces.RSAPublicKey) kp.getPublic()).getPublicExponent()));
        return kp;
    }
    void adbAuthLog(String result) {
        String when = new java.text.SimpleDateFormat("MMM d, h:mm a",
                java.util.Locale.US).format(new java.util.Date());
        prefs.edit().putString("adb_last_auth", when + " \u2014 " + result).commit();
    }
    /** Timestamped handshake step log shown in Settings (last connection). */
    synchronized void adbAuthStep(String step) {
        String when = new java.text.SimpleDateFormat("h:mm:ss a",
                java.util.Locale.US).format(new java.util.Date());
        String prev = prefs.getString("adb_auth_steps", "");
        String next = (prev.isEmpty() ? "" : prev + "\n") + when + "  " + step;
        String[] lines = next.split("\n");
        if (lines.length > 14) {
            StringBuilder sb = new StringBuilder();
            for (int i = lines.length - 14; i < lines.length; i++) {
                if (sb.length() > 0) sb.append("\n");
                sb.append(lines[i]);
            }
            next = sb.toString();
        }
        prefs.edit().putString("adb_auth_steps", next).commit();
    }
    void adbAuthStepsClear(String ip) {
        prefs.edit().putString("adb_auth_steps", "").commit();
        adbAuthStep("connecting to " + ip + ":5555");
    }
    /** MD5 fingerprint of the stored ADB identity (same format/value as the
     *  TV prompt), without generating a key just because Settings opened. */
    String adbFingerprintForSettings() {
        try {
            java.security.interfaces.RSAPublicKey rsa = null;
            if (adbKeyCache != null) {
                rsa = (java.security.interfaces.RSAPublicKey) adbKeyCache.getPublic();
            } else {
                String pub = "";
                String combined = loadSecret("adb_keypair");
                if (combined.contains(".")) pub = combined.split("\\.", 2)[1];
                if (pub.isEmpty()) pub = loadSecret("adb_pub");
                if (pub.isEmpty())
                    return "Not created yet \u2014 created on first Android TV / Fire TV launch";
                rsa = (java.security.interfaces.RSAPublicKey)
                        java.security.KeyFactory.getInstance("RSA").generatePublic(
                                new java.security.spec.X509EncodedKeySpec(
                                        Base64.decode(pub, Base64.NO_WRAP)));
            }
            return StreamingProtocol.adbMd5Fingerprint(
                    rsa.getModulus(), rsa.getPublicExponent());
        } catch (Exception e) {
            return "Stored key unreadable \u2014 reset the ADB identity below";
        }
    }
    // One kept-alive ADB connection per TV: repeated launches reuse the
    // authenticated session instead of re-running AUTH every time (also a
    // mitigation if a TV is slow to trust). Dropped + reconnected once on
    // any failure.
    java.net.Socket adbSock;
    InputStream adbIn;
    OutputStream adbOut;
    String adbSockIp;
    int adbLocalId = 1;
    boolean lastAdbPublicKeySent;
    /** Signature sent but TV never re-challenged / closed before the
     *  public key went out (Google TV adbd): reconnect pubkey-first,
     *  which is what actually triggers the Allow prompt. */
    static class AdbAuthRetry extends Exception {
        AdbAuthRetry(String m) { super(m); }
    }
    /** Explicit pairing trigger: fresh handshake (a cached session
     *  can never prompt), public key goes to the TV, Allow prompt
     *  shows there. Already-trusted TVs connect by signature with
     *  no prompt and say so. */
    synchronized String adbTriggerAllowPrompt(String ip) throws Exception {
        adbCloseCached();
        lastAdbPublicKeySent = false;
        adbAuthStep("ADB Allow prompt trigger requested for " + ip);
        String out = adbShell(ip, "echo couchcommander");
        if (!out.contains("couchcommander"))
            throw new Exception("TV didn't answer ADB at " + ip);
        return lastAdbPublicKeySent
                ? "ADB allowed on the TV — paired. Tap Pair & save to finish."
                : "ADB already trusted by this TV — no Allow prompt "
                  + "needed. Tap Pair & save to finish.";
    }
    synchronized void adbCloseCached() {
        try { if (adbSock != null) adbSock.close(); } catch (Exception ignored) {}
        adbSock = null; adbIn = null; adbOut = null; adbSockIp = null;
    }
    synchronized String adbShell(String ip, String command) throws Exception {
        boolean reused = adbSock != null && ip.equals(adbSockIp)
                && adbSock.isConnected() && !adbSock.isClosed();
        try {
            return adbShellOnce(ip, command, reused);
        } catch (AdbAuthRetry e) {
            adbCloseCached();
            adbAuthStep("TV didn't re-challenge after signature ("
                    + e.getMessage() + ") — reconnecting and sending "
                    + "public key first to trigger the Allow prompt");
            return adbShellOnceMode(ip, command, false, true);
        } catch (Exception e) {
            adbCloseCached();
            if (reused) {
                adbAuthStep("kept-alive connection failed (" + e.getMessage()
                        + ") — reconnecting fresh");
                return adbShellOnce(ip, command, false);
            }
            throw e;
        }
    }
    /** Binary ADB shell (v7.15 screen grab): same session/auth as
     *  adbShell, but payload bytes are kept raw. */
    synchronized byte[] adbShellBytes(String ip, String command)
            throws Exception {
        return adbBytesWithRetry(ip, "shell:" + command);
    }
    /** ADB exec service: raw stdout with no shell in between, the
     *  binary-safe path for screencap (adb exec-out equivalent). */
    synchronized byte[] adbExecBytes(String ip, String command)
            throws Exception {
        return adbBytesWithRetry(ip, "exec:" + command);
    }
    byte[] adbBytesWithRetry(String ip, String openTarget)
            throws Exception {
        boolean reused = adbSock != null && ip.equals(adbSockIp)
                && adbSock.isConnected() && !adbSock.isClosed();
        try {
            return adbExecOnce(ip, openTarget, reused);
        } catch (AdbAuthRetry e) {
            adbCloseCached();
            adbAuthStep("TV didn't re-challenge after signature ("
                    + e.getMessage() + ") — reconnecting and sending "
                    + "public key first to trigger the Allow prompt");
            return adbExecOnceMode(ip, openTarget, false, true);
        } catch (Exception e) {
            adbCloseCached();
            if (reused) return adbExecOnce(ip, openTarget, false);
            throw e;
        }
    }
    String adbShellOnce(String ip, String command, boolean reused)
            throws Exception {
        return adbShellOnceMode(ip, command, reused, false);
    }
    String adbShellOnceMode(String ip, String command, boolean reused,
                            boolean pubkeyFirst) throws Exception {
        return new String(adbExecOnceMode(ip, "shell:" + command,
                reused, pubkeyFirst), StandardCharsets.UTF_8);
    }
    byte[] adbExecOnce(String ip, String openTarget, boolean reused)
            throws Exception {
        return adbExecOnceMode(ip, openTarget, reused, false);
    }
    byte[] adbExecOnceMode(String ip, String openTarget, boolean reused,
                           boolean pubkeyFirst) throws Exception {
        if (!reused) {
            adbAuthStepsClear(ip);
            java.security.KeyPair kp = adbKeyPair();
            java.net.Socket sock = new java.net.Socket();
            sock.connect(new InetSocketAddress(ip, 5555), 6000);
            sock.setSoTimeout(60000); // Allow prompt may need a human
            adbSock = sock; adbSockIp = ip;
            adbIn = sock.getInputStream(); adbOut = sock.getOutputStream();
            adbOut.write(StreamingProtocol.adbPacket(StreamingProtocol.ADB_CNXN,
                    0x01000000, 256 * 1024, "host::couchcommander\0".getBytes(StandardCharsets.UTF_8)));
            adbOut.flush();
            adbAuthStep("CNXN sent (version 0x01000000, maxdata 256K)");
            boolean sentSignature = false;
            boolean sentPublicKey = false;
            lastAdbPublicKeySent = false;
            int authRounds = 0;
            try {
            while (true) {
                Object[] msg = adbRead(adbIn);
                int cmd = (Integer) msg[0], arg0 = (Integer) msg[1];
                byte[] payload = (byte[]) msg[3];
                if (cmd == StreamingProtocol.ADB_CNXN) {
                    setAdbTrusted(ip, true);
                    adbAuthStep("CNXN received from TV — authenticated"
                            + (sentPublicKey ? " after Allow prompt"
                               : sentSignature ? " by signature, no prompt" : " with no auth"));
                    adbAuthLog(sentPublicKey
                            ? "public key sent, prompt shown and allowed \u2014 next launch should connect with no prompt"
                            : sentSignature
                            ? "signature accepted \u2014 connected with no prompt"
                            : "connected without an auth prompt");
                    break;
                }
                if (cmd == StreamingProtocol.ADB_AUTH && arg0 == 1) {
                    if (++authRounds > 4) {
                        adbAuthStep("too many AUTH rounds — giving up");
                        throw new Exception("ADB auth loop — revoke USB debugging "
                                + "authorizations on the TV and try again");
                    }
                    adbAuthStep("AUTH token received (" + payload.length + " bytes)");
                    if (StreamingProtocol.adbAuthAction(sentSignature,
                            sentPublicKey, pubkeyFirst) == 3) {
                        java.security.interfaces.RSAPublicKey rsa =
                                (java.security.interfaces.RSAPublicKey) kp.getPublic();
                        adbOut.write(StreamingProtocol.adbPacket(StreamingProtocol.ADB_AUTH, 3, 0,
                                StreamingProtocol.adbPublicKeyPayload(
                                        rsa.getModulus(), rsa.getPublicExponent(),
                                        StreamingProtocol.ADB_KEY_NAME)));
                        sentPublicKey = true;
                        lastAdbPublicKeySent = true;
                        sentSignature = false; // sign again if adbd re-challenges
                        sock.setSoTimeout(60000); // human taps Allow
                        adbAuthStep((pubkeyFirst
                                ? "public key sent first (AUTH type 3) to trigger Allow prompt"
                                : "signature not recognized — public key sent (AUTH type 3)")
                                + ", 722-byte key " + StreamingProtocol.ADB_KEY_NAME
                                        + ", MD5 " + StreamingProtocol.adbMd5Fingerprint(
                                        rsa.getModulus(), rsa.getPublicExponent())
                                + ", Allow prompt expected on the TV");
                        adbAuthLog("public key sent \u2014 Allow prompt "
                                + "expected on the TV");
                    } else if (!sentSignature) {
                        // adbd treats the 20-byte token as the SHA-1 digest
                        // itself (RSA_verify NID_sha1, DigestInfo prefix
                        // ending 04 14). Only sign here; the public key is
                        // sent ONLY if adbd answers with a second AUTH
                        // token (signature not recognized), never on a
                        // timer -- a premature pubkey triggers the prompt.
                        java.security.interfaces.RSAPrivateKey privKey =
                                (java.security.interfaces.RSAPrivateKey) kp.getPrivate();
                        byte[] signature = StreamingProtocol.adbSignToken(
                                privKey.getPrivateExponent(), privKey.getModulus(), payload);
                        adbOut.write(StreamingProtocol.adbPacket(StreamingProtocol.ADB_AUTH,
                                2, 0, signature));
                        sentSignature = true;
                        // Trusted: CNXN is instant. Untrusted: second
                        // AUTH is instant -- or Google TV stalls/closes
                        // and we retry pubkey-first. No human needed
                        // yet, so don't sit 60s with no prompt showing.
                        sock.setSoTimeout(12000);
                        adbAuthStep("signature sent (AUTH type 2)");
                    } else {
                        adbAuthStep("AUTH token after public key — signing fresh token");
                        java.security.interfaces.RSAPrivateKey privKey =
                                (java.security.interfaces.RSAPrivateKey) kp.getPrivate();
                        adbOut.write(StreamingProtocol.adbPacket(StreamingProtocol.ADB_AUTH, 2, 0,
                                StreamingProtocol.adbSignToken(privKey.getPrivateExponent(),
                                        privKey.getModulus(), payload)));
                        sentSignature = true;
                    }
                    adbOut.flush();
                    continue;
                }
                adbAuthStep("handshake failed (unexpected ADB message 0x"
                        + Integer.toHexString(cmd) + " arg0=" + arg0 + ")");
                adbAuthLog("handshake failed (unexpected ADB message)");
                throw new Exception("ADB handshake failed — is ADB debugging on?");
            }
            } catch (Exception e) {
                // Google TV adbd can stall/close after an untrusted
                // signature instead of sending the second AUTH token
                // that normally prompts us for the public key -- so
                // the Allow prompt never appears. Signal a reconnect
                // that sends the public key first.
                if (sentSignature && !sentPublicKey && !pubkeyFirst)
                    throw new AdbAuthRetry(String.valueOf(e.getMessage()));
                if (sentPublicKey) {
                    // Key went out, TV never answered: prompt not
                    // shown/answered on the TV (debugging is on -- it
                    // answered AUTH). Say that, not "turn debugging on".
                    boolean timedOut = e instanceof java.net.SocketTimeoutException;
                    String md5 = StreamingProtocol.adbMd5Fingerprint(
                            ((java.security.interfaces.RSAPublicKey) kp.getPublic())
                                    .getModulus(),
                            ((java.security.interfaces.RSAPublicKey) kp.getPublic())
                                    .getPublicExponent());
                    adbAuthStep("public key sent but TV "
                            + (timedOut ? "never answered (60s)"
                                        : "closed the connection")
                            + " -- Allow prompt not shown/answered on TV");
                    adbAuthLog("public key sent, Allow prompt not "
                            + "shown/answered on the TV");
                    throw new Exception(StreamingProtocol
                            .adbPromptNotAnswered(timedOut, md5));
                }
                throw e;
            }
            adbSock.setSoTimeout(20000);
        } else {
            adbAuthStep("reusing authenticated connection to " + ip);
        }
        int localId = adbLocalId++;
        adbOut.write(StreamingProtocol.adbPacket(StreamingProtocol.ADB_OPEN, localId, 0,
                (openTarget + "\0").getBytes(StandardCharsets.UTF_8)));
        adbOut.flush();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        int remoteId = 0;
        while (true) {
            Object[] msg = adbRead(adbIn);
            int cmd = (Integer) msg[0], arg0 = (Integer) msg[1];
            byte[] payload = (byte[]) msg[3];
            if (cmd == StreamingProtocol.ADB_OKAY) remoteId = arg0;
            else if (cmd == StreamingProtocol.ADB_WRTE) {
                output.write(payload, 0, payload.length);
                if (output.size() > 16 * 1024 * 1024)
                    throw new Exception("ADB reply too large");
                adbOut.write(StreamingProtocol.adbPacket(
                        StreamingProtocol.ADB_OKAY, localId, remoteId, null));
                adbOut.flush();
            } else if (cmd == StreamingProtocol.ADB_CLSE) break;
        }
        return output.toByteArray();
    }
    /** Signature-only ADB shell for power probes: reuses the live
     *  session, else connects and signs ONCE. A second AUTH token
     *  means the TV wants the Allow prompt -- abort instead of
     *  sending the public key, so probes never prompt. Null = no
     *  trusted session. Short timeouts; keeps the socket on success. */
    boolean isAdbTrusted(String ip) {
        return prefs != null && ip != null && !ip.isEmpty()
                && prefs.getBoolean("adb_trusted_" + ip, false);
    }
    void setAdbTrusted(String ip, boolean trusted) {
        if (prefs == null || ip == null || ip.isEmpty()) return;
        prefs.edit().putBoolean("adb_trusted_" + ip, trusted).apply();
    }
    synchronized String adbShellQuiet(String ip, String command) {
        try {
            boolean reused = adbSock != null && ip.equals(adbSockIp)
                    && adbSock.isConnected() && !adbSock.isClosed();
            if (reused) {
                try { return adbShellOnce(ip, command, true); }
                catch (Exception e) { adbCloseCached(); }
            }
            java.security.KeyPair kp = adbKeyPair();
            java.net.Socket sock = new java.net.Socket();
            sock.connect(new InetSocketAddress(ip, 5555), 2500);
            sock.setSoTimeout(4000);
            adbSock = sock; adbSockIp = ip;
            adbIn = sock.getInputStream(); adbOut = sock.getOutputStream();
            adbOut.write(StreamingProtocol.adbPacket(StreamingProtocol.ADB_CNXN,
                    0x01000000, 256 * 1024,
                    "host::couchcommander\0".getBytes(StandardCharsets.UTF_8)));
            adbOut.flush();
            boolean signed = false;
            while (true) {
                Object[] msg = adbRead(adbIn);
                int cmd = (Integer) msg[0], arg0 = (Integer) msg[1];
                byte[] payload = (byte[]) msg[3];
                if (cmd == StreamingProtocol.ADB_CNXN) {
                    setAdbTrusted(ip, true);
                    break;
                }
                if (cmd == StreamingProtocol.ADB_AUTH && arg0 == 1 && !signed) {
                    java.security.interfaces.RSAPrivateKey priv =
                            (java.security.interfaces.RSAPrivateKey) kp.getPrivate();
                    adbOut.write(StreamingProtocol.adbPacket(
                            StreamingProtocol.ADB_AUTH, 2, 0,
                            StreamingProtocol.adbSignToken(
                                    priv.getPrivateExponent(), priv.getModulus(), payload)));
                    adbOut.flush();
                    signed = true;
                    continue;
                }
                if (cmd == StreamingProtocol.ADB_AUTH) setAdbTrusted(ip, false);
                adbCloseCached(); // would prompt / unexpected: bail quietly
                return null;
            }
            adbSock.setSoTimeout(8000);
            return adbShellOnce(ip, command, true);
        } catch (Exception e) {
            adbCloseCached();
            return null;
        }
    }
    Object[] adbRead(InputStream in) throws Exception {
        byte[] head = castReadFully(in, 24);
        int cmd = StreamingProtocol.readLe(head, 0);
        int arg0 = StreamingProtocol.readLe(head, 4);
        int arg1 = StreamingProtocol.readLe(head, 8);
        int len = StreamingProtocol.readLe(head, 12);
        byte[] payload = len > 0 ? castReadFully(in, len) : new byte[0];
        return new Object[]{cmd, arg0, arg1, payload};
    }
    byte[] readFully(InputStream in, int n) throws Exception {
        byte[] buf = new byte[n];
        int off = 0;
        while (off < n) {
            int r = in.read(buf, off, n - off);
            if (r < 0) throw new Exception("connection closed");
            off += r;
        }
        return buf;
    }

    /** Solid red circle with a drawn white power glyph (font glyphs for ⏻ are unreliable). */
    class PowerButton extends View {
        int powerState = -1; // -2 no reply amber, -1 checking grey, 0 off red, 1 on green
        void setPowerState(int st) { powerState = st; invalidate(); }
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
        PowerButton(Context c) {
            super(c);
            setClickable(true); setFocusable(false);
            glyph.setColor(Color.WHITE); glyph.setStyle(Paint.Style.STROKE);
            glyph.setStrokeCap(Paint.Cap.ROUND);
        }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f;
            float r = Math.min(w, h) / 2f - dp(3);
            boolean pressed = isPressed();
            int disc = powerState == 1 ? GREEN
                    : powerState == 0 ? RED
                    : powerState == -2 ? 0xFFF59E0B : 0xFF8A8F98;
            // soft shadow
            fill.setColor((disc & 0x00FFFFFF) | 0x33000000);
            cv.drawCircle(cx, cy + dp(2), r, fill);
            // state disc (darker + slightly smaller while pressed)
            fill.setColor(pressed ? (disc & 0x00FFFFFF) | 0xCC000000 : disc);
            cv.drawCircle(cx, cy, pressed ? r - dp(2) : r, fill);
            // power glyph: arc open at top + vertical stem
            float gr = r * 0.46f;
            glyph.setStrokeWidth(Math.max(dp(3), r * 0.13f));
            cv.drawArc(new RectF(cx - gr, cy - gr + dp(2), cx + gr, cy + gr + dp(2)),
                    -52, 284, false, glyph);
            cv.drawLine(cx, cy - gr - dp(3), cx, cy - dp(1), glyph);
        }
        @Override public void setPressed(boolean p) {
            super.setPressed(p); invalidate();
            if (animEnabled())
                animate().scaleX(p ? 0.92f : 1f).scaleY(p ? 0.92f : 1f)
                        .setDuration(AnimProtocol.PRESS_MS)
                        .setInterpolator(DECEL).start();
        }
    }
}
