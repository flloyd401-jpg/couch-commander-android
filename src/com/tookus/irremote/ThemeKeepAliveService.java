package com.tookus.irremote;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;

/**
 * Keeps a Govee LAN theme alive. Segment themes ride the Razer/DreamView
 * streaming mode: the light drops out of it roughly a minute after the
 * frames stop and reverts to whatever color it had before, which is
 * exactly what Justin saw ("only lasts about a minute"). The old code
 * streamed from the light screen only, so leaving the screen (or the
 * phone sleeping / the process being reaped) stopped the frames.
 *
 * This foreground service owns the stream instead: animated themes keep
 * ticking, static themes re-send their frame on a keepalive cadence, and
 * Razer mode is re-enabled periodically in case the light dropped it.
 * It runs until the user taps Stop (notification or in-app), picks a
 * color / paints segments / powers the light, or starts another theme.
 */
public class ThemeKeepAliveService extends Service {
    public static final String ACTION_STOP = "com.tookus.irremote.THEME_STOP";
    private static final String CHANNEL = "theme_keepalive";
    private static final int NOTIF_ID = 7401;

    private volatile int token = 0;
    private PowerManager.WakeLock wakeLock;
    private WifiManager.WifiLock wifiLock;

    public static void start(Context ctx, String ip, String sku, String lightName,
                             ThemeProtocol.Theme theme, int count) {
        Intent i = new Intent(ctx, ThemeKeepAliveService.class);
        i.putExtra("ip", ip);
        i.putExtra("sku", sku);
        i.putExtra("light", lightName);
        i.putExtra("name", theme.name);
        i.putExtra("anim", theme.anim == null ? "static" : theme.anim);
        i.putExtra("palette", theme.palette);
        i.putExtra("count", count);
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
        else ctx.startService(i);
    }

    public static void stop(Context ctx) {
        ctx.stopService(new Intent(ctx, ThemeKeepAliveService.class));
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            token++;
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent == null) { stopSelf(); return START_NOT_STICKY; }
        final String ip = intent.getStringExtra("ip");
        final String sku = intent.getStringExtra("sku");
        final String light = intent.getStringExtra("light");
        final ThemeProtocol.Theme theme = new ThemeProtocol.Theme();
        theme.name = intent.getStringExtra("name");
        theme.anim = intent.getStringExtra("anim");
        theme.palette = intent.getIntArrayExtra("palette");
        if (theme.palette == null) theme.palette = new int[0];
        final int count = Math.max(1, intent.getIntExtra("count", 1));
        if (ip == null || ip.isEmpty() || theme.palette.length == 0) {
            stopSelf(); return START_NOT_STICKY;
        }
        // Android 14+ wants the foreground type at start time too.
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, buildNotification(theme.name, light),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        } else {
            startForeground(NOTIF_ID, buildNotification(theme.name, light));
        }
        acquireLocks();
        final int my = ++token;
        new Thread(() -> stream(my, ip, sku, theme, count),
                "cc-theme-keepalive").start();
        return START_REDELIVER_INTENT;
    }

    private void stream(int my, String ip, String sku,
                        ThemeProtocol.Theme theme, int count) {
        boolean razer = GoveeProtocol.knownLanSegments(sku) > 0;
        boolean animated = ThemeProtocol.isAnimated(theme);
        long interval = ThemeProtocol.keepAliveIntervalMs(animated, false);
        int tick = 0;
        long lastEnable = 0;
        try {
            udp(ip, GoveeProtocol.lanTurn(true));
            Thread.sleep(120);
            while (my == token) {
                long now = System.currentTimeMillis();
                if (razer && now - lastEnable >= ThemeProtocol.RAZER_REENABLE_MS) {
                    udp(ip, GoveeProtocol.lanRazerEnable());
                    lastEnable = now;
                    Thread.sleep(60);
                    if (my != token) return;
                }
                int[] frame = ThemeProtocol.frame(theme, count, tick);
                if (razer) udp(ip, GoveeProtocol.lanRazerFrame(frame));
                else udp(ip, GoveeProtocol.lanPtRealSegments(frame));
                tick++;
                // Sleep in slices so Stop reacts promptly even on the
                // static keepalive cadence.
                long slept = 0;
                while (slept < interval && my == token) {
                    long slice = Math.min(250, interval - slept);
                    Thread.sleep(slice);
                    slept += slice;
                }
            }
        } catch (Exception ignored) {
            // Light unreachable / interrupted: end quietly rather than
            // spin. The in-app toast already told the user it started;
            // a dead stream reverting is the pre-fix behavior, no worse.
            if (my == token) {
                stopForeground(true);
                stopSelf();
            }
        }
    }

    private void udp(String ip, String msg) throws Exception {
        try (DatagramSocket sock = new DatagramSocket()) {
            byte[] data = msg.getBytes(StandardCharsets.UTF_8);
            sock.send(new DatagramPacket(data, data.length,
                    InetAddress.getByName(ip), GoveeProtocol.LAN_CONTROL_PORT));
        }
    }

    private Notification buildNotification(String themeName, String light) {
        NotificationManager nm = (NotificationManager)
                getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null
                && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,
                    "Light themes", NotificationManager.IMPORTANCE_LOW));
        }
        Intent open = new Intent(this, MainActivity.class);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, open, piFlags);
        Intent stop = new Intent(this, ThemeKeepAliveService.class)
                .setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stop, piFlags);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        return b.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle((themeName == null ? "Theme" : themeName)
                        + " playing"
                        + (light == null || light.isEmpty() ? "" : " on " + light))
                .setContentText("Keeping the theme on — tap Stop to end it")
                .setContentIntent(openPi)
                .setOngoing(true)
                .addAction(android.R.drawable.ic_media_pause, "Stop", stopPi)
                .build();
    }

    @Override public void onDestroy() {
        token++;
        releaseLocks();
        super.onDestroy();
    }

    private void acquireLocks() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null && (wakeLock == null || !wakeLock.isHeld())) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                        "couchcommander:theme");
                wakeLock.setReferenceCounted(false);
                wakeLock.acquire();
            }
        } catch (Exception ignored) {}
        try {
            WifiManager wm = (WifiManager) getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            if (wm != null && (wifiLock == null || !wifiLock.isHeld())) {
                wifiLock = wm.createWifiLock(
                        WifiManager.WIFI_MODE_FULL_HIGH_PERF, "couchcommander:theme");
                wifiLock.setReferenceCounted(false);
                wifiLock.acquire();
            }
        } catch (Exception ignored) {}
    }

    private void releaseLocks() {
        try { if (wakeLock != null && wakeLock.isHeld()) wakeLock.release(); }
        catch (Exception ignored) {}
        try { if (wifiLock != null && wifiLock.isHeld()) wifiLock.release(); }
        catch (Exception ignored) {}
    }

}
