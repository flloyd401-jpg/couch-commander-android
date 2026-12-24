package com.tookus.irremote;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Wire formats for USB IR dongles + audio-jack IR adapters. Pure Java,
 * unit-tested (tools/TestDongleStreaming.java).
 *
 * Supported USB families (the only ones with a reverse-engineered /
 * documented bulk protocol; everything else on the market is locked to its
 * vendor app):
 *  - Tiqiaa / ZaZaRemote / Tview: VID 0x10C4 or 0x045E, PID 0x8468.
 *    Bulk endpoints, "ST...EN" payload in 0x02-headed frames; timings are
 *    16us units, high bit = mark, chunked at 0x7F units.
 *  - ElkSmart / Ocrustar D552 & D226: VID 0x045C, several PIDs.
 *    Identify with 4x0xFC, header 4x0xFF + bit-mangled carrier/length,
 *    pulse-pair dictionary compression (D226 adds a Huffman layer).
 * Protocol facts cross-checked against the open-source android-ir-blaster
 * project (GPL-3.0) and the Tiqiaa Linux driver; this is an independent
 * implementation.
 */
public final class DongleProtocol {
    private DongleProtocol() {}

    public static final int FAMILY_NONE = 0, FAMILY_TIQIAA = 1, FAMILY_ELKSMART = 2;

    private static final int[] ELK_PIDS =
            {0x0130, 0x0131, 0x0132, 0x0133, 0x0134, 0x014A, 0x0184, 0x0189, 0x018F, 0x0195, 0x02AA};

    public static int familyOf(int vid, int pid) {
        if (pid == 0x8468 && (vid == 0x10C4 || vid == 0x045E)) return FAMILY_TIQIAA;
        if (vid == 0x045C) for (int p : ELK_PIDS) if (p == pid) return FAMILY_ELKSMART;
        return FAMILY_NONE;
    }
    public static String familyName(int family) {
        return family == FAMILY_TIQIAA ? "Tiqiaa / ZaZaRemote"
                : family == FAMILY_ELKSMART ? "ElkSmart / Ocrustar" : "Unknown";
    }

    // ---------- IR output selection (v7.27) ----------
    // A tester with a built-in blaster (Honor 400 Pro) got
    // "No supported USB IR dongle plugged in": that error is only
    // reachable when the stored mode is "usb", so a stale/explicit USB
    // setting (or a backup imported from a dongle phone) was overriding
    // the phone's own emitter. Rules, in order:
    //  - unknown/blank/case-mangled values normalize to "auto";
    //  - Auto ALWAYS prefers the built-in blaster and never touches USB
    //    while a built-in emitter is present;
    //  - stored "usb" with no dongle plugged in but a built-in emitter
    //    present migrates back to "auto" and sends built-in (explicit USB
    //    is still respected when a dongle is actually plugged in);
    //  - if hasIrEmitter() false-negatives but the ConsumerIrManager
    //    service exists, Auto still tries built-in first and only falls
    //    back to a dongle if that transmit throws.
    public static String normalizeIrOutput(String mode) {
        if (mode == null) return "auto";
        String m = mode.trim().toLowerCase(java.util.Locale.US);
        return (m.equals("auto") || m.equals("builtin") || m.equals("usb")
                || m.equals("audio1") || m.equals("audio2")) ? m : "auto";
    }
    /** True when the stored pref must be rewritten to "auto" on sight. */
    public static boolean irOutputNeedsMigration(String mode,
            boolean hasBuiltin, boolean hasDongle) {
        String m = normalizeIrOutput(mode);
        if (!m.equals(mode)) return true; // invalid/blank/case -> auto
        return m.equals("usb") && hasBuiltin && !hasDongle;
    }
    /** Effective output: builtin / usb / audio1 / audio2 / none. */
    public static String resolveIrOutput(String mode, boolean hasBuiltin,
            boolean hasDongle, boolean hasIrManager) {
        String m = normalizeIrOutput(mode);
        if (m.equals("audio1") || m.equals("audio2")) return m;
        if (m.equals("usb")) {
            if (hasDongle) return "usb";
            if (hasBuiltin || hasIrManager) return "builtin";
            return "usb"; // surfaces the honest dongle-missing error
        }
        if (m.equals("builtin")) return "builtin";
        // auto: built-in first, always; USB only with no built-in path
        if (hasBuiltin || hasIrManager) return "builtin";
        if (hasDongle) return "usb";
        return "none";
    }

    // ---------- Tiqiaa / ZaZaRemote ----------
    // Rolling counters the firmware expects in frame headers.
    private static int tiqE = 1, tiqF = 0;
    private static synchronized int nextE() { tiqE = tiqE < 0x0F ? tiqE + 1 : 1; return tiqE; }
    private static synchronized int nextF() { tiqF = tiqF < 0x7F ? tiqF + 1 : 1; return tiqF; }

    public static byte[] tiqiaaHandshake() {
        return new byte[]{0x02, 0x09, (byte) nextE(), 0x01, 0x01,
                0x53, 0x54, (byte) nextF(), 0x53, 0x45, 0x4E}; // ..ST.SEN
    }

    public static List<byte[]> tiqiaaFrames(int[] patternUs) {
        int[] p = patternUs.clone();
        // Even-length patterns end in a space; shave the tail so the dongle
        // does not sit in a long final gap.
        if (p.length > 0 && p.length % 2 == 0) {
            int last = p[p.length - 1];
            p[p.length - 1] = last > 3000 ? last - 3000 : 10;
        }
        ByteArrayOutputStream payload = new ByteArrayOutputStream();
        payload.write(0x53); payload.write(0x54);           // "ST"
        payload.write(nextF());
        payload.write(0x44); payload.write(0x00);           // 'D', 0
        for (int i = 0; i < p.length; i++) {
            int units = Math.max(1, p[i] / 16);
            boolean mark = (i % 2 == 0);
            while (units > 0) {
                int chunk = Math.min(units, 0x7F);
                units -= chunk;
                payload.write(mark ? chunk | 0x80 : chunk);
            }
        }
        payload.write(0x45); payload.write(0x4E);           // "EN"
        byte[] body = payload.toByteArray();
        int maxChunk = 0x38;
        int total = Math.max(1, (body.length + maxChunk - 1) / maxChunk);
        int e = nextE();
        List<byte[]> frames = new ArrayList<>();
        for (int off = 0, idx = 1; off < body.length; off += maxChunk, idx++) {
            int take = Math.min(maxChunk, body.length - off);
            byte[] frame = new byte[5 + take];
            frame[0] = 0x02;
            frame[1] = (byte) (take + 3);
            frame[2] = (byte) e;
            frame[3] = (byte) total;
            frame[4] = (byte) idx;
            System.arraycopy(body, off, frame, 5, take);
            frames.add(frame);
        }
        return frames;
    }

    // ---------- ElkSmart / Ocrustar ----------
    public static final int ELK_UNKNOWN = 0, ELK_D552 = 1, ELK_D226 = 2;
    public static byte[] elkIdentify() { return new byte[]{(byte) 0xFC, (byte) 0xFC, (byte) 0xFC, (byte) 0xFC}; }
    public static int elkSubtype(byte[] resp, int len) {
        if (len < 6) return ELK_UNKNOWN;
        for (int i = 0; i < 4; i++) if ((resp[i] & 0xFF) != 0xFC) return ELK_UNKNOWN;
        int hi = resp[4] & 0xFF, lo = resp[5] & 0xFF;
        if (hi == 0x70 && lo == 0x01) return ELK_D552;
        if (hi == 0x02 && lo == 0xAA) return ELK_D226;
        return ELK_UNKNOWN;
    }

    /** Bit-reverse + invert: the header obfuscation these dongles use. */
    static int mangle(int v) {
        int value = v & 0xFF, reversed = 0;
        for (int i = 0; i < 8; i++) { reversed = (reversed << 1) | (value & 1); value >>>= 1; }
        return (~reversed) & 0xFF;
    }

    public static List<byte[]> elkFrames(int subtype, int carrierHz, int[] patternUs) {
        byte[] compressed = elkCompress(patternUs);
        byte[] payload = subtype == ELK_D226 ? elkHuffman(compressed) : compressed;
        int f = carrierHz + 0x7FFFF;
        ByteArrayOutputStream msg = new ByteArrayOutputStream();
        msg.write(0xFF); msg.write(0xFF); msg.write(0xFF); msg.write(0xFF);
        msg.write(mangle(f >>> 8)); msg.write(mangle(f >>> 16)); msg.write(mangle(f));
        msg.write(mangle(payload.length >>> 8)); msg.write(mangle(payload.length));
        msg.write(payload, 0, payload.length);
        byte[] message = msg.toByteArray();
        List<byte[]> frames = new ArrayList<>();
        for (int off = 0; off < message.length; off += 62) {
            int chunk = Math.min(62, message.length - off);
            if (chunk == 62) {
                byte[] buf = new byte[63];
                System.arraycopy(message, off, buf, 0, 62);
                int sum = 0; for (int i = 0; i < 62; i++) sum += buf[i] & 0xFF;
                buf[62] = (byte) mangle((sum & 0xF0) | ((sum >>> 8) & 0x0F));
                frames.add(buf);
            } else {
                byte[] buf = new byte[chunk];
                System.arraycopy(message, off, buf, 0, chunk);
                frames.add(buf);
            }
        }
        return frames;
    }

    private static void elkValue(int us, ByteArrayOutputStream out) {
        if (us <= 2032) {
            int q = (us == 0 || us == 1) ? us : (int) Math.round(us / 16.0);
            out.write(q & 0xFF);
            return;
        }
        int v = us;
        while (true) {
            int b = v & 0x7F;
            v >>>= 7;
            if (v != 0) b |= 0x80;
            if ((b & 0xFF) == 0xFF) b = 0xFE;
            out.write(b & 0xFF);
            if (v == 0) break;
        }
    }

    /** Dictionary compression: two most common (mark,space) pairs become
     *  single bytes 0x00 / 0x01 after a small header. */
    static byte[] elkCompress(int[] patternUs) {
        List<int[]> pulses = new ArrayList<>();
        for (int i = 0; i < patternUs.length; i += 2) {
            int on = Math.max(0, patternUs[i]);
            int off = i + 1 < patternUs.length ? Math.max(0, patternUs[i + 1]) : 10000;
            pulses.add(new int[]{on, off});
        }
        if (pulses.isEmpty()) return new byte[0];
        Map<Long, Integer> freq = new HashMap<>();
        for (int[] p : pulses) {
            long k = ((long) p[0] << 32) | (p[1] & 0xFFFFFFFFL);
            Integer n = freq.get(k);
            freq.put(k, n == null ? 1 : n + 1);
        }
        List<Map.Entry<Long, Integer>> sorted = new ArrayList<>(freq.entrySet());
        java.util.Collections.sort(sorted, (a, b) -> b.getValue() - a.getValue());
        long k1 = sorted.get(0).getKey();
        long k2 = sorted.size() > 1 ? sorted.get(1).getKey() : k1;
        int[] p1 = {(int) (k1 >>> 32), (int) k1}, p2 = {(int) (k2 >>> 32), (int) k2};
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        elkValue(p2[0], out); elkValue(p2[1], out);
        elkValue(p1[0], out); elkValue(p1[1], out);
        out.write(0xFF); out.write(0xFF); out.write(0xFF);
        for (int[] p : pulses) {
            long k = ((long) p[0] << 32) | (p[1] & 0xFFFFFFFFL);
            if (k == k1) out.write(0x00);
            else if (k == k2) out.write(0x01);
            else { elkValue(p[0], out); elkValue(p[1], out); }
        }
        return out.toByteArray();
    }

    private static final class HNode {
        int weight, symbol = -1; HNode left, right;
        HNode(int w, int s) { weight = w; symbol = s; }
        HNode(HNode l, HNode r) { weight = l.weight + r.weight; left = l; right = r; }
    }
    /** D226 layer: Huffman-code the compressed bytes, header = symbol table. */
    static byte[] elkHuffman(byte[] raw) {
        if (raw.length == 0) return raw;
        int[] freq = new int[256];
        for (byte b : raw) freq[b & 0xFF]++;
        PriorityQueue<HNode> pq = new PriorityQueue<>(256, (a, b) -> a.weight - b.weight);
        for (int s = 0; s < 256; s++) if (freq[s] > 0) pq.offer(new HNode(freq[s], s));
        if (pq.isEmpty()) return raw;
        while (pq.size() > 1) pq.offer(new HNode(pq.poll(), pq.poll()));
        Map<Integer, String> codes = new HashMap<>();
        buildCodes(pq.poll(), "", codes);
        List<Integer> symbols = new ArrayList<>(codes.keySet());
        java.util.Collections.sort(symbols);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write((symbols.size() >>> 8) & 0xFF); out.write(symbols.size() & 0xFF);
        for (int s : symbols) {
            out.write(s);
            out.write((freq[s] >>> 8) & 0xFF); out.write(freq[s] & 0xFF);
        }
        StringBuilder bits = new StringBuilder();
        for (byte b : raw) bits.append(codes.get(b & 0xFF));
        int padding = (8 - bits.length() % 8) % 8;
        for (int i = 0; i < padding; i++) bits.append('0');
        out.write(padding);
        for (int i = 0; i < bits.length(); i += 8)
            out.write(Integer.parseInt(bits.substring(i, i + 8), 2));
        return out.toByteArray();
    }
    private static void buildCodes(HNode n, String prefix, Map<Integer, String> codes) {
        if (n.symbol >= 0) { codes.put(n.symbol, prefix.isEmpty() ? "0" : prefix); return; }
        buildCodes(n.left, prefix + "0", codes);
        buildCodes(n.right, prefix + "1", codes);
    }

    // ---------- Audio-jack IR ----------
    /**
     * PCM for a 3.5mm / USB-audio IR LED adapter. A 48kHz output cannot
     * synthesize a 38kHz carrier directly, so (the classic LIRC trick) we
     * emit a sine at carrier/2 during marks; the anti-parallel LED pair
     * rectifies it back to the full carrier. Stereo anti-phase doubles the
     * voltage across a 2-LED adapter; mono mode drives both channels in
     * phase for a 1-LED adapter. Returns interleaved 16-bit stereo samples.
     */
    public static final int AUDIO_SAMPLE_RATE = 48000;
    public static short[] audioPcm(int carrierHz, int[] patternUs, boolean antiPhase) {
        double toneHz = Math.max(8000, Math.min(24000, carrierHz / 2.0));
        long totalUs = 0; for (int v : patternUs) totalUs += Math.max(0, v);
        int frames = (int) Math.ceil(totalUs * AUDIO_SAMPLE_RATE / 1_000_000.0) + 480;
        short[] pcm = new short[frames * 2];
        double phase = 0, step = 2 * Math.PI * toneHz / AUDIO_SAMPLE_RATE;
        int frame = 0;
        for (int i = 0; i < patternUs.length; i++) {
            boolean mark = (i % 2 == 0);
            int count = (int) Math.round(Math.max(0, patternUs[i]) * AUDIO_SAMPLE_RATE / 1_000_000.0);
            for (int s = 0; s < count && frame < frames; s++, frame++) {
                short v = mark ? (short) (Math.sin(phase) * 32767) : 0;
                pcm[frame * 2] = v;
                pcm[frame * 2 + 1] = antiPhase ? (short) -v : v;
                phase += step;
                if (phase > 2 * Math.PI) phase -= 2 * Math.PI;
            }
        }
        return pcm;
    }
}
