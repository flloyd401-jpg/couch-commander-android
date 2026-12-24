package com.tookus.irremote;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Encodes parsed IR protocols into ConsumerIrManager patterns.
 *
 * Two input conventions share this entry point:
 *  - Flipper-IRDB names (NEC, NECext, Samsung32, SIRC*, RC5*, RC6, Kaseikyo,
 *    NEC42, RCA, Pioneer): address/command are plain little-endian values.
 *  - JP1/irdb names (NEC1, JVC, Denon, ...): address = device | (subdevice<<16)
 *    with subdevice=-1 encoded as 0xFFFF in the high half, command = function.
 *    Encoders below unpack that and apply each protocol's subdevice default.
 *
 * Protocol names are matched case-insensitively, ignoring spaces, '_', '-'
 * and '.', and a trailing "{n}" decode-variant suffix (JVC{2}, Denon{1}...).
 * Unknown protocols return null rather than emitting a wrong pattern.
 *
 * Repeat policy: one intro frame plus one repeat (ditto or full frame) as the
 * protocol specifies, keeping every pattern well under 300 ms.
 */
public final class IrEncoder {
    public static final class Signal {
        public final int carrierHz;
        public final int[] pattern; // alternating mark/space microseconds, starts with mark
        Signal(int hz, List<Integer> p) {
            carrierHz = hz;
            pattern = new int[p.size()];
            for (int i = 0; i < p.size(); i++) pattern[i] = p.get(i);
        }
        Signal(int hz, int[] p) { carrierHz = hz; pattern = p; }
    }

    /** Same timings, different carrier (v7.28 carrier-variant code sets:
     *  e.g. an NEC set retried at 36/40 kHz, an RC5 set at 38 kHz). */
    public static Signal withCarrier(Signal sig, int carrierHz) {
        if (sig == null || carrierHz <= 0 || carrierHz == sig.carrierHz)
            return sig;
        return new Signal(carrierHz, sig.pattern);
    }

    public static Signal encode(String protocol, long address, long command) {
        if (protocol == null) return null;
        String rawName = protocol.trim().toLowerCase(Locale.ROOT);
        // TiVo unit code is kludged into the DecodeIR protocol name.
        int tivoUnit = 0;
        int ui = rawName.indexOf("unit=");
        if (ui >= 0) {
            int j = ui + 5, v = 0;
            while (j < rawName.length() && Character.isDigit(rawName.charAt(j))) {
                v = v * 10 + (rawName.charAt(j++) - '0');
            }
            tivoUnit = v & 0xF;
        }
        String key = rawName.replaceAll("\\{\\d+\\}$", "").replaceAll("[\\s_\\-.]", "");

        // JP1 unpacking (Flipper-only protocols below use address directly).
        int dev = (int) (address & 0xFFFF);
        int subRaw = (int) ((address >>> 16) & 0xFFFF);
        boolean hasSub = subRaw != 0xFFFF;
        int sub = hasSub ? subRaw : 0;
        int f = (int) command;
        int f8 = f & 0xFF;

        switch (key) {
            // ---- existing Flipper protocols (unchanged behaviour) ----
            case "nec": return nec((int) address & 0xFF, ~(int) address & 0xFF,
                    f8, ~f8 & 0xFF, 38000, 9000, 4500);
            case "necext": {
                int a = (int) address;
                if (f > 0xFF) return nec(a & 0xFF, (a >> 8) & 0xFF, f8, (f >> 8) & 0xFF, 38000, 9000, 4500);
                return nec(a & 0xFF, (a >> 8) & 0xFF, f8, ~f8 & 0xFF, 38000, 9000, 4500);
            }
            case "samsung32": {
                int a = (int) address;
                int a2 = a > 0xFF ? (a >> 8) & 0xFF : a & 0xFF;
                if (f > 0xFF) return nec(a & 0xFF, a2, f8, (f >> 8) & 0xFF, 38000, 4500, 4500);
                return nec(a & 0xFF, a2, f8, ~f8 & 0xFF, 38000, 4500, 4500);
            }
            case "sirc": return sirc((int) address, f, 12);
            case "sirc15": return sirc((int) address, f, 15);
            case "sirc20": return sirc((int) address, f, 20);
            case "sony12": return sirc(dev & 0x1F, f, 12);
            case "sony15": return sirc(dev & 0xFF, f, 15);
            case "sony20": return sirc((dev & 0x1F) | ((sub & 0xFF) << 5), f, 20);
            case "rc5": return rc5((int) address, f, false);
            case "rc5x": return rc5((int) address, f, true);
            case "rc6": return rc6((int) address, f);
            case "kaseikyo": return kaseikyo(address, f);
            case "nec42": return nec42((int) address & 0x1FFF, f8);
            case "nec42ext": return nec42ext((int) address & 0x3FFFFFF, f & 0xFFFF);

            // ---- NEC family (JP1) ----
            case "nec1": return necJp1(dev, hasSub ? sub : ~dev, f8, ~f8, 9024, 4512, REPEAT_DITTO);
            case "nec2": return necJp1(dev, hasSub ? sub : ~dev, f8, ~f8, 9024, 4512, REPEAT_FULL);
            case "necx1": return necJp1(dev, hasSub ? sub : dev, f8, ~f8, 4512, 4512, REPEAT_NECX_DITTO);
            case "necx2": return necJp1(dev, hasSub ? sub : dev, f8, ~f8, 4512, 4512, REPEAT_FULL);
            case "nec1y1": return necJp1(dev, hasSub ? sub : ~dev, f8, (~f8 & 0x7F) | (f8 & 0x80), 9024, 4512, REPEAT_DITTO);
            case "nec1y2": return necJp1(dev, hasSub ? sub : ~dev, f8, (f8 & 1) | (~f8 & 0xFE), 9024, 4512, REPEAT_DITTO);
            case "nec1y3": return necJp1(dev, hasSub ? sub : ~dev, f8, (f8 & 0x81) | (~f8 & 0x7E), 9024, 4512, REPEAT_DITTO);
            case "nec1f16": return necJp1(dev, hasSub ? sub : ~dev, f8, (f >> 8) & 0xFF, 9024, 4512, REPEAT_DITTO);
            case "nec2f16": return necJp1(dev, hasSub ? sub : ~dev, f8, (f >> 8) & 0xFF, 9024, 4512, REPEAT_FULL);
            case "necx1f16": return necJp1(dev, hasSub ? sub : dev, f8, (f >> 8) & 0xFF, 4512, 4512, REPEAT_NECX_DITTO);
            case "necx2f16": return necJp1(dev, hasSub ? sub : dev, f8, (f >> 8) & 0xFF, 4512, 4512, REPEAT_FULL);
            case "48nec": case "48nec1": return nec48(dev, hasSub ? sub : ~dev, f, false);
            case "48nec2": return nec48(dev, hasSub ? sub : ~dev, f, true);
            case "apple": return apple(dev, hasSub, sub, f);
            case "dgtec": return dgtec(dev, f8);
            case "kathrein": return kathrein(dev, f8);
            case "logitech": return logitech(dev, f8);

            // ---- other JP1 protocols ----
            case "jvc": return jvc(dev, f8);
            case "mitsubishi": return mitsubishi(dev, f8);
            case "aiwa": return aiwa(dev, sub & 0x1F, f8);
            case "mce": return mce(dev & 0x7F, sub & 0xFF, f8);
            case "replay": return rc6Mode6(dev & 0xFF, sub & 0xFF, 8, f8);
            case "rc6620": return rc6Mode6(dev & 0xFF, sub & 0xF, 4, f8);
            case "panasonic": return kaseikyoFamily(37000, 432, new int[]{2, 32, dev & 0xFF, sub & 0xFF, f8,
                    (dev ^ sub ^ f8) & 0xFF}, 173 * 432);
            case "panasonic2": return kaseikyoFamily(37000, 432, new int[]{2, 32, dev & 0xFF, sub & 0xFF, 0, f8,
                    (dev ^ sub ^ f8) & 0xFF}, 173 * 432);
            case "panasonicold": return panasonicOld(dev, f);
            case "denon": return denonSharp(dev, f8, 0, 3);
            case "sharp": return denonSharp(dev, f8, 1, 2);
            case "denonk": return denonK(dev, sub, f);
            case "pioneer": return pioneer(dev, hasSub, sub, f8);
            case "pioneer2": return pioneer2(dev, hasSub ? sub : dev, f8);
            case "recs80": case "recs8045": return recs80(dev, f, 38000, 170, 4900, 7425, 121000);
            case "recs8068": return recs80(dev, f, 36400, 170, 5580, 8440, 138000);
            case "velleman": return recs80(dev, f, 38000, 700, 5060, 7590, -55000);
            case "gicable": return giCable(dev, f8);
            case "gi4dtv": return gi4dtv(dev, f);
            case "dishnetwork": return dishNetwork(dev, sub, f);
            case "dishplayer": case "dish": return dishPlayer(dev, sub, f);
            case "proton": return proton(dev, f8);
            case "directv": return direcTv(dev, f8);
            case "rca": return rca(dev, f8, 58000, false);
            case "rca38": return rca(dev, f8, 38700, false);
            case "rca(old)": return rca(dev, f8, 58000, true);
            case "rca38(old)": return rca(dev, f8, 38700, true);
            case "sharpdvd": return sharpDvd(dev, hasSub, sub, f8);
            case "akai": return akai(dev, f);
            case "nokia32": return nokia(new int[]{dev & 0xFF, sub & 0xFF, 38, f8});
            case "nokia": return nokia(new int[]{dev & 0xFF, sub & 0xFF, f8});
            case "nokia12": return nokia12(dev, f8);
            case "fujitsu": return fujitsu(dev, sub, f8);
            case "xmp1": return xmp(dev, sub, f8);
            case "xmp2": return xmp(dev, sub, f8 << 8);
            case "xmp": return xmp(dev, sub, f & 0xFFFF);
            case "emerson": return emersonLike(dev, f, 36700, 872, 39 * 872);
            case "scatl6": return emersonLike(dev, f, 57600, 846, 40 * 846);
            case "blaupunkt": return blaupunkt(dev, f);
            case "zenith": return zenith(dev, hasSub ? sub & 1 : 0, f);
            case "thomson": return thomson(dev, f);
            case "barco": return barco(dev, f);
            case "rc57f": return rc57f(dev, f, 36000);
            case "rc57f57": return rc57f(dev, f, 57000);
            case "streamzap": return streamZap(dev, f, 36000);
            case "streamzap57": return streamZap(dev, f, 57000);
            case "jvc48": return kaseikyoFamily(37000, 432, new int[]{3, 1, dev & 0xFF, sub & 0xFF, f8,
                    (dev ^ sub ^ f8) & 0xFF}, 173 * 432);
            case "canalsat": return canalSat(dev, sub, f);
            case "konka": return konka(dev, f8);
            case "nrc17": return nrc17(dev, hasSub, sub, f8);
            case "pacemss": case "pace": return pace(dev, f8);
            case "jerrold": return jerrold(f);
            case "samsung36": return samsung36(dev, sub, f8);
            case "samsung20": return samsung20(dev, sub, f8);
            case "teack": return teacK(dev, sub, f8);
            case "f12": return f12(dev, sub, f8);
            case "gxb": return gxb(dev, f8);
            case "bose": return bose(f8);
            case "lumagen": return lumagen(dev, f);
            case "grundig1630": return grundig(dev, f8, 30300);
            case "grundig16": return grundig(dev, f8, 35700);
            case "sejin156": return sejin(dev, sub, f8, 56300);
            case "sejin138": return sejin(dev, sub, f8, 38800);
            case "zaptor56": return zaptor(dev, sub, f8, 56000);
            case "zaptor36": return zaptor(dev, sub, f8, 36000);
            default:
                if (key.startsWith("tivo")) return tivo(dev, hasSub, sub, f8, tivoUnit);
                return null; // includes NRC16 (undocumented) and anything unknown
        }
    }

    public static Signal raw(int freq, int[] data) {
        List<Integer> p = new ArrayList<>();
        for (int d : data) p.add(Math.max(1, d));
        if (p.size() % 2 == 0 && !p.isEmpty()) p.remove(p.size() - 1); // end on mark
        return new Signal(freq > 0 ? freq : 38000, p);
    }

    // ---------------------------------------------------------------- builder
    /** Signed-duration builder: +mark / -space microseconds, merged on finish. */
    private static final class B {
        final List<Integer> lv = new ArrayList<>();
        long total = 0;
        long frameStart = 0;
        B add(int signed) { lv.add(signed); total += Math.abs(signed); return this; }
        B mark(int us) { return add(us); }
        B space(int us) { return add(-us); }
        B startFrame() { frameStart = total; return this; }
        /** Pad with space so this frame occupies cycleUs from its start. */
        B padCycle(long cycleUs) {
            long target = frameStart + cycleUs;
            if (total < target) space((int) (target - total));
            return this;
        }
        /** Pulse-distance bits: fixed mark, space encodes the bit. */
        B bits(long val, int n, boolean msb, int mark, int space0, int space1) {
            for (int i = 0; i < n; i++) {
                int bit = (int) ((val >> (msb ? n - 1 - i : i)) & 1);
                mark(mark); space(bit == 1 ? space1 : space0);
            }
            return this;
        }
        /** Manchester bits, MSB first. rc5Pol: 1=space,mark (RC5); else 1=mark,space (RC6). */
        B manch(long val, int n, int half, boolean rc5Pol) {
            for (int i = n - 1; i >= 0; i--) manchBit((int) ((val >> i) & 1), half, rc5Pol);
            return this;
        }
        B manchLsb(long val, int n, int half, boolean rc5Pol) {
            for (int i = 0; i < n; i++) manchBit((int) ((val >> i) & 1), half, rc5Pol);
            return this;
        }
        B manchBit(int bit, int half, boolean rc5Pol) {
            boolean markFirst = rc5Pol ? bit == 0 : bit == 1;
            if (markFirst) { mark(half); space(half); } else { space(half); mark(half); }
            return this;
        }
        Signal done(int hz) {
            List<Integer> p = new ArrayList<>();
            for (int v : lv) {
                if (v == 0) continue;
                if (p.isEmpty() && v < 0) continue; // drop leading space
                if (!p.isEmpty() && ((p.get(p.size() - 1) > 0) == (v > 0)))
                    p.set(p.size() - 1, p.get(p.size() - 1) + v);
                else p.add(v);
            }
            List<Integer> out = new ArrayList<>();
            for (int v : p) out.add(Math.abs(v));
            if (out.size() % 2 == 0 && !out.isEmpty()) out.remove(out.size() - 1); // end on mark
            return new Signal(hz, out);
        }
    }

    // ------------------------------------------------------- existing helpers
    private static Signal nec(int b0, int b1, int b2, int b3, int hz, int leadMark, int leadSpace) {
        List<Integer> p = new ArrayList<>();
        p.add(leadMark); p.add(leadSpace);
        int[] bytes = {b0, b1, b2, b3};
        for (int b : bytes) for (int i = 0; i < 8; i++) {
            p.add(560); p.add(((b >> i) & 1) == 1 ? 1690 : 560);
        }
        p.add(560);
        return new Signal(hz, p);
    }

    private static Signal sirc(int address, int command, int bits) {
        List<Integer> frame = new ArrayList<>();
        frame.add(2400); frame.add(600);
        int addrBits = bits - 7;
        for (int i = 0; i < 7; i++) { frame.add(((command >> i) & 1) == 1 ? 1200 : 600); frame.add(600); }
        for (int i = 0; i < addrBits; i++) { frame.add(((address >> i) & 1) == 1 ? 1200 : 600); frame.add(600); }
        // Sony repeats frame; pad each to 45ms, send 3 frames
        List<Integer> p = new ArrayList<>();
        for (int r = 0; r < 3; r++) {
            int sum = 0; for (int v : frame) sum += v;
            p.addAll(frame);
            if (r < 2) p.set(p.size() - 1, p.get(p.size() - 1) + Math.max(0, 45000 - sum));
        }
        if (p.size() % 2 == 0) p.remove(p.size() - 1);
        return new Signal(40000, p);
    }

    private static void manchester(List<Integer> levels, int bit, int half) {
        if (bit == 1) { levels.add(-half); levels.add(half); }
        else { levels.add(half); levels.add(-half); }
    }
    private static Signal fromLevels(int hz, List<Integer> levels) {
        B b = new B();
        for (int v : levels) b.add(v);
        return b.done(hz);
    }

    private static Signal rc5(int address, int command, boolean x) {
        List<Integer> lv = new ArrayList<>();
        int cmd = command & 0x3F;
        int start2 = x ? (((command >> 6) & 1) ^ 1) : 1;
        manchester(lv, 1, 889); manchester(lv, start2, 889); manchester(lv, 0, 889); // toggle 0
        for (int i = 4; i >= 0; i--) manchester(lv, (address >> i) & 1, 889);
        for (int i = 5; i >= 0; i--) manchester(lv, (cmd >> i) & 1, 889);
        return fromLevels(36000, lv);
    }

    private static Signal rc6(int address, int command) {
        // RC6 Manchester polarity is opposite RC5: bit 1 = mark,space.
        B b = new B();
        b.mark(2666).space(889);
        b.manchBit(1, 444, false);                    // start
        b.manch(0, 3, 444, false);                    // mode 000
        b.space(888).mark(888);                       // trailer (toggle 0), double width
        b.manch(address & 0xFF, 8, 444, false);
        b.manch(command & 0xFF, 8, 444, false);
        return b.done(36000);
    }

    private static Signal kaseikyo(long address, int command) {
        int id = (int) (address >> 24) & 3;
        int vendor = (int) (address >> 8) & 0xFFFF;
        int genre1 = (int) (address >> 4) & 0xF;
        int genre2 = (int) address & 0xF;
        int[] data = new int[6];
        data[0] = vendor & 0xFF; data[1] = (vendor >> 8) & 0xFF;
        int vp = data[0] ^ data[1]; vp = (vp & 0xF) ^ (vp >> 4);
        data[2] = (vp & 0xF) | (genre1 << 4);
        data[3] = (genre2 & 0xF) | ((command & 0xF) << 4);
        data[4] = (id << 6) | ((command >> 4) & 0x3F);
        data[5] = data[2] ^ data[3] ^ data[4];
        List<Integer> p = new ArrayList<>();
        p.add(3456); p.add(1728);
        for (int b : data) for (int i = 0; i < 8; i++) {
            p.add(432); p.add(((b >> i) & 1) == 1 ? 1296 : 432);
        }
        p.add(432);
        return new Signal(37000, p);
    }

    // ------------------------------------------------------------ NEC family
    private static final int REPEAT_DITTO = 1, REPEAT_FULL = 2, REPEAT_NECX_DITTO = 3;

    private static void necFrame(B b, int leadMark, int leadSpace, int... bytes) {
        b.mark(leadMark).space(leadSpace);
        for (int by : bytes) b.bits(by & 0xFF, 8, false, 564, 564, 1692);
        b.mark(564);
    }

    private static Signal necJp1(int d, int s, int f, int f4, int leadMark, int leadSpace, int repeat) {
        B b = new B();
        b.startFrame();
        necFrame(b, leadMark, leadSpace, d, s, f, f4);
        b.padCycle(108000);
        if (repeat == REPEAT_FULL) necFrame(b, leadMark, leadSpace, d, s, f, f4);
        else if (repeat == REPEAT_NECX_DITTO) {
            b.mark(4512).space(4512);
            b.bits(~d & 1, 1, false, 564, 564, 1692); // ditto carries ~D bit 0
            b.mark(564);
        } else b.mark(9024).space(2256).mark(564);   // NEC ditto
        return b.done(38000);
    }

    private static Signal nec48(int d, int s, int f, boolean fullRepeat) {
        int e = (f >> 8) & 0xFF; // E byte is not in irdb rows; 0 unless function is 16-bit
        B b = new B();
        b.startFrame();
        necFrame(b, 9024, 4512, d, s, f, ~f, e, ~e);
        b.padCycle(108000);
        if (fullRepeat) necFrame(b, 9024, 4512, d, s, f, ~f, e, ~e);
        else b.mark(9024).space(2256).mark(564);
        return b.done(38000);
    }

    private static Signal nec42(int address13, int command8) {
        B b = new B();
        b.mark(9000).space(4500);
        b.bits(address13, 13, false, 560, 560, 1690);
        b.bits(~address13 & 0x1FFF, 13, false, 560, 560, 1690);
        b.bits(command8, 8, false, 560, 560, 1690);
        b.bits(~command8 & 0xFF, 8, false, 560, 560, 1690);
        b.mark(560);
        return b.done(38000);
    }

    private static Signal nec42ext(int address26, int command16) {
        B b = new B();
        b.mark(9000).space(4500);
        b.bits(address26, 26, false, 560, 560, 1690);
        b.bits(command16, 16, false, 560, 560, 1690);
        b.mark(560);
        return b.done(38000);
    }

    private static Signal apple(int dev, boolean hasSub, int sub, int f) {
        int d = dev == 0 ? 238 : dev & 0xFF;
        // S is fixed 135; a subdevice other than 135 is taken as the PairID,
        // which irdb has nowhere else to put. PairID 0 = unpaired/any remote.
        int pairId = (hasSub && sub != 135) ? sub & 0xFF : 0;
        int fn = f & 0x7F;
        int c = 1 - ((Integer.bitCount(fn) + Integer.bitCount(pairId)) & 1);
        return necJp1(d, 135, c | (fn << 1), pairId, 9024, 4512, REPEAT_DITTO);
    }

    private static Signal dgtec(int dev, int f8) {
        B b = new B();
        b.startFrame();
        b.mark(8960).space(4480);
        b.bits(dev & 0xFF, 8, false, 560, 560, 1680);
        b.bits(f8, 8, false, 560, 560, 1680);
        b.bits(~f8 & 0xFF, 8, false, 560, 560, 1680);
        b.mark(560);
        b.padCycle(108000);
        b.mark(8960).space(2240).mark(560);
        return b.done(38000);
    }

    private static Signal kathrein(int dev, int f8) {
        B b = new B();
        b.startFrame();
        b.mark(8640).space(4320);
        b.bits(dev & 0xF, 4, false, 540, 540, 1620);
        b.bits(~dev & 0xF, 4, false, 540, 540, 1620);
        b.bits(f8, 8, false, 540, 540, 1620);
        b.bits(~f8 & 0xFF, 8, false, 540, 540, 1620);
        b.mark(540);
        b.padCycle(105000);
        b.mark(8640).space(4320); // ditto carries F only
        b.bits(f8, 8, false, 540, 540, 1620);
        b.mark(540);
        return b.done(38000);
    }

    private static Signal logitech(int dev, int f8) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(50000);
            b.mark(3937).space(4572);
            b.bits(dev & 0xF, 4, false, 381, 508, 1016);
            b.bits(~dev & 0xF, 4, false, 381, 508, 1016);
            b.bits(f8, 8, false, 381, 508, 1016);
            b.bits(~f8 & 0xFF, 8, false, 381, 508, 1016);
            b.mark(381);
        }
        return b.done(38000);
    }

    private static Signal tivo(int dev, boolean hasSub, int sub, int f8, int unit) {
        int d = dev == 0 ? 133 : dev & 0xFF;
        int s = hasSub ? sub & 0xFF : 48;
        B b = new B();
        b.startFrame();
        b.mark(9024).space(4512);
        b.bits(d, 8, false, 564, 564, 1692);
        b.bits(s, 8, false, 564, 564, 1692);
        b.bits(f8, 8, false, 564, 564, 1692);
        b.bits(unit & 0xF, 4, false, 564, 564, 1692);
        b.bits(~(f8 >> 4) & 0xF, 4, false, 564, 564, 1692);
        b.mark(564);
        b.padCycle(108000);
        b.mark(9024).space(2256).mark(564);
        return b.done(38000);
    }

    // ------------------------------------------------------------- protocols
    private static Signal jvc(int dev, int f8) {
        B b = new B();
        b.mark(8432).space(4216); // header only before first frame
        for (int r = 0; r < 2; r++) {
            b.startFrame();
            b.bits(dev & 0xFF, 8, false, 527, 527, 1581);
            b.bits(f8, 8, false, 527, 527, 1581);
            b.mark(527);
            if (r == 0) b.padCycle(88L * 527);
        }
        return b.done(37900);
    }

    private static Signal mitsubishi(int dev, int f8) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(80 * 300);
            b.bits(dev & 0xFF, 8, false, 300, 900, 2100);
            b.bits(f8, 8, false, 300, 900, 2100);
            b.mark(300);
        }
        return b.done(32600);
    }

    private static Signal aiwa(int dev, int s5, int f8) {
        B b = new B();
        b.mark(8800).space(4400);
        b.bits(dev & 0xFF, 8, false, 550, 550, 1650);
        b.bits(s5, 5, false, 550, 550, 1650);
        b.bits(~dev & 0xFF, 8, false, 550, 550, 1650);
        b.bits(~s5 & 0x1F, 5, false, 550, 550, 1650);
        b.bits(f8, 8, false, 550, 550, 1650);
        b.bits(~f8 & 0xFF, 8, false, 550, 550, 1650);
        b.mark(550).space(42 * 550);
        b.mark(8800).space(4400).mark(550); // ditto
        return b.done(38000);
    }

    private static void rc6Mode6Header(B b) {
        b.mark(2664).space(888);
        b.manchBit(1, 444, false);       // start
        b.manch(6, 3, 444, false);       // mode 6
        b.space(888).mark(888);          // trailer, double width
    }

    /** MCE is RC6-6-32: customer byte 0x80, sub, toggle, dev:7, fn. */
    private static Signal mce(int dev, int sub, int f8) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            b.startFrame();
            rc6Mode6Header(b);
            b.manch(128, 8, 444, false);
            b.manch(sub, 8, 444, false);
            b.manchBit(0, 444, false);   // toggle
            b.manch(dev, 7, 444, false);
            b.manch(f8, 8, 444, false);
            if (r == 0) b.padCycle(106000);
        }
        return b.done(36000);
    }

    /** Replay (RC6-6-24) / RC6-6-20: dev:8, sub, fn after the trailer. */
    private static Signal rc6Mode6(int dev, int sub, int subBits, int f8) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            b.startFrame();
            rc6Mode6Header(b);
            b.manch(dev, 8, 444, false);
            b.manch(sub, subBits, 444, false);
            b.manch(f8, 8, 444, false);
            if (r == 0) b.padCycle(106000);
        }
        return b.done(36000);
    }

    /** Kaseikyo-family byte frame: leader 8/-4 TB, bytes LSB, stop, gap, repeat. */
    private static Signal kaseikyoFamily(int hz, int tb, int[] bytes, int gapUs) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(gapUs);
            b.mark(8 * tb).space(4 * tb);
            for (int by : bytes) b.bits(by & 0xFF, 8, false, tb, tb, 3 * tb);
            b.mark(tb);
        }
        return b.done(hz);
    }

    private static Signal panasonicOld(int dev, int f) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            b.startFrame();
            b.mark(3332).space(3332);
            b.bits(dev & 0x1F, 5, false, 833, 833, 2499);
            b.bits(f & 0x3F, 6, false, 833, 833, 2499);
            b.bits(~dev & 0x1F, 5, false, 833, 833, 2499);
            b.bits(~f & 0x3F, 6, false, 833, 833, 2499);
            b.mark(833);
            if (r == 0) b.padCycle(100000);
        }
        return b.done(57600);
    }

    private static Signal denonSharp(int dev, int f8, int ctrl1, int ctrl2) {
        B b = new B();
        b.bits(dev & 0x1F, 5, false, 264, 792, 1848);
        b.bits(f8, 8, false, 264, 792, 1848);
        b.bits(ctrl1, 2, false, 264, 792, 1848);
        b.mark(264).space(165 * 264);
        b.bits(dev & 0x1F, 5, false, 264, 792, 1848);
        b.bits(~f8 & 0xFF, 8, false, 264, 792, 1848);
        b.bits(ctrl2, 2, false, 264, 792, 1848);
        b.mark(264);
        return b.done(37917);
    }

    private static Signal denonK(int dev, int sub, int f) {
        int d = dev & 0xF, s = sub & 0xF, fn = f & 0xFFF;
        int c = ((d << 4) ^ s ^ ((fn & 0xF) << 4) ^ ((fn >> 4) & 0xFF)) & 0xFF;
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(173 * 432);
            b.mark(3456).space(1728);
            b.bits(84, 8, false, 432, 432, 1296);
            b.bits(50, 8, false, 432, 432, 1296);
            b.bits(0, 4, false, 432, 432, 1296);
            b.bits(d, 4, false, 432, 432, 1296);
            b.bits(s, 4, false, 432, 432, 1296);
            b.bits(fn, 12, false, 432, 432, 1296);
            b.bits(c, 8, false, 432, 432, 1296);
            b.mark(432);
        }
        return b.done(37000);
    }

    private static Signal pioneer(int dev, boolean hasSub, int sub, int f8) {
        // JP1 Pioneer has no subdevice (S=~D); Flipper Pioneer is plain addr/cmd,
        // which lands here with high half 0. A real subdevice is used as S.
        int s = (hasSub && sub != 0) ? sub & 0xFF : ~dev & 0xFF;
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(26000);
            necFrame(b, 9024, 4512, dev & 0xFF, s, f8, ~f8);
        }
        return b.done(40000);
    }

    private static Signal pioneer2(int dev, int sub, int f8) {
        B b = new B();
        necFrame(b, 9024, 4512, dev & 0xFF, ~dev, 86, ~86);
        b.space(78 * 564);
        necFrame(b, 9024, 4512, sub & 0xFF, ~sub, f8, ~f8);
        return b.done(40000);
    }

    /** RECS80 family; cycleUs negative means fixed gap of -cycleUs instead. */
    private static Signal recs80(int dev, int f, int hz, int mark, int sp0, int sp1, long cycleUs) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            b.startFrame();
            b.bits(1, 1, true, mark, sp0, sp1);
            b.bits(0, 1, true, mark, sp0, sp1); // toggle
            b.bits(dev & 7, 3, true, mark, sp0, sp1);
            b.bits(f & 0x3F, 6, true, mark, sp0, sp1);
            b.mark(mark);
            if (r == 0) {
                if (cycleUs > 0) b.padCycle(cycleUs); else b.space((int) -cycleUs);
            }
        }
        return b.done(hz);
    }

    private static Signal giCable(int dev, int f8) {
        int c = (-((dev & 0xF) + (f8 & 0xF) + (f8 >> 4))) & 0xF;
        B b = new B();
        b.mark(8820).space(4410);
        b.bits(f8, 8, false, 490, 2205, 4410);
        b.bits(dev & 0xF, 4, false, 490, 2205, 4410);
        b.bits(c, 4, false, 490, 2205, 4410);
        b.mark(490).space(29400);
        b.mark(8820).space(2205).mark(490); // ditto
        return b.done(38400);
    }

    private static Signal gi4dtv(int dev, int f) {
        int bv = ((dev & 3) << 6 | (f & 0x3F)) & 0xFF;
        int c = bv ^ (bv << 1) ^ (bv << 2) ^ (bv << 4) ^ (bv << 6) ^ (bv << 7) ^ (bv << 10);
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(60 * 992);
            b.mark(4960).space(1984);
            b.bits(bv, 8, false, 992, 992, 2976);
            b.bits((c >> 10) & 1, 1, false, 992, 992, 2976);
            b.bits((c >> 7) & 7, 3, false, 992, 992, 2976);
            b.mark(992);
        }
        return b.done(37700);
    }

    private static Signal dishNetwork(int dev, int sub, int f) {
        B b = new B();
        b.mark(400).space(6000);
        for (int r = 0; r < 2; r++) {
            b.bits(f & 0x3F, 6, true, 400, 2800, 1600);   // F MSB first
            b.bits(sub & 0x1F, 5, false, 400, 2800, 1600); // unit = subdevice
            b.bits(dev & 0x1F, 5, false, 400, 2800, 1600);
            b.mark(400).space(6000);
        }
        return b.done(57600);
    }

    private static Signal dishPlayer(int dev, int sub, int f) {
        B b = new B();
        b.mark(535).space(5885);
        for (int r = 0; r < 2; r++) {
            b.bits(f & 0x3F, 6, true, 535, 2675, 1605);
            b.bits(sub & 0x1F, 5, true, 535, 2675, 1605);
            b.bits(dev & 3, 2, true, 535, 2675, 1605);
            b.mark(535).space(5885);
        }
        return b.done(38400);
    }

    private static Signal proton(int dev, int f8) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(45 * 500);
            b.mark(8000).space(4000);
            b.bits(dev & 0xFF, 8, false, 500, 500, 1500);
            b.mark(500).space(4000);
            b.bits(f8, 8, false, 500, 500, 1500);
            b.mark(500);
        }
        return b.done(38000);
    }

    private static Signal direcTv(int dev, int f8) {
        int c = (7 * ((f8 >> 6) & 3) + 5 * ((f8 >> 4) & 3) + 3 * ((f8 >> 2) & 3) + (f8 & 3)) & 0xF;
        int data = ((dev & 0xF) << 12) | (f8 << 4) | c;
        B b = new B();
        for (int r = 0; r < 2; r++) {
            b.mark(r == 0 ? 6000 : 3000).space(1200);
            for (int i = 7; i >= 0; i--) {
                int sym = (data >> (2 * i)) & 3; // 2-bit symbols, MSB first
                b.mark((sym & 2) != 0 ? 1200 : 600).space((sym & 1) != 0 ? 1200 : 600);
            }
            b.mark(600);
            if (r == 0) b.space(50 * 600);
        }
        return b.done(38000);
    }

    private static Signal rca(int dev, int f8, int hz, boolean old) {
        B b = new B();
        if (old) b.mark(32 * 460); // long initial burst, merges with first leader
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space((old ? 16 : 15) * 460);
            b.mark(3680).space(3680);
            b.bits(dev & 0xF, 4, true, 460, 920, 1840);
            b.bits(f8, 8, true, 460, 920, 1840);
            b.bits(~dev & 0xF, 4, true, 460, 920, 1840);
            b.bits(~f8 & 0xFF, 8, true, 460, 920, 1840);
            b.mark(old ? 920 : 460);
        }
        return b.done(hz);
    }

    private static Signal sharpDvd(int dev, boolean hasSub, int sub, int f8) {
        // Old decodes put the 0xF parity nibble in the device low nibble
        // (e.g. 143 = 0x8F for device 8); strip it when present.
        int d = dev > 15 ? (dev >> 4) & 0xF : dev & 0xF;
        int s = hasSub ? sub & 0xFF : 48;
        int e = 1;
        int c = (d ^ (s & 0xF) ^ (s >> 4) ^ (f8 & 0xF) ^ (f8 >> 4) ^ e) & 0xF;
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(48 * 400);
            b.mark(3200).space(1600);
            b.bits(170, 8, false, 400, 400, 1200);
            b.bits(90, 8, false, 400, 400, 1200);
            b.bits(15, 4, false, 400, 400, 1200);
            b.bits(d, 4, false, 400, 400, 1200);
            b.bits(s, 8, false, 400, 400, 1200);
            b.bits(f8, 8, false, 400, 400, 1200);
            b.bits(e, 4, false, 400, 400, 1200);
            b.bits(c, 4, false, 400, 400, 1200);
            b.mark(400);
        }
        return b.done(38000);
    }

    private static Signal akai(int dev, int f) {
        B b = new B();
        for (int r = 0; r < 3; r++) {
            b.startFrame();
            b.bits(dev & 7, 3, false, 289, 751, 1821);
            b.bits(f & 0x7F, 7, false, 289, 751, 1821);
            b.mark(289);
            if (r < 2) b.padCycle(25300);
        }
        return b.done(38000);
    }

    /** Nokia quad-symbol: each nibble = 164 mark + (276 + 169*n) space, MSB first. */
    private static void nokiaFrame(B b, int[] bytes) {
        b.mark(412).space(276);
        for (int by : bytes) {
            for (int shift = 4; shift >= 0; shift -= 4) {
                int n = (by >> shift) & 0xF;
                b.mark(164).space(276 + 169 * n);
            }
        }
        b.mark(164);
    }

    private static Signal nokia(int[] bytes) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            b.startFrame();
            nokiaFrame(b, bytes);
            if (r == 0) b.padCycle(100000);
        }
        return b.done(36000);
    }

    private static Signal nokia12(int dev, int f8) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            b.startFrame();
            b.mark(412).space(276);
            int[] nibbles = {dev & 0xF, (f8 >> 4) & 0xF, f8 & 0xF};
            for (int n : nibbles) b.mark(164).space(276 + 169 * n);
            b.mark(164);
            if (r == 0) b.padCycle(100000);
        }
        return b.done(36000);
    }

    private static Signal fujitsu(int dev, int sub, int f8) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(110 * 400);
            b.mark(3200).space(1600);
            b.bits(20, 8, false, 400, 400, 1200);
            b.bits(99, 8, false, 400, 400, 1200);
            b.bits(0, 4, false, 400, 400, 1200); // X
            b.bits(0, 4, false, 400, 400, 1200); // E
            b.bits(dev & 0xFF, 8, false, 400, 400, 1200);
            b.bits(sub & 0xFF, 8, false, 400, 400, 1200);
            b.bits(f8, 8, false, 400, 400, 1200);
            b.mark(400);
        }
        return b.done(38000);
    }

    private static void xmpNibbles(B b, int... nibbles) {
        for (int n : nibbles) b.mark(210).space(760 + 136 * (n & 0xF));
    }

    private static Signal xmp(int dev, int sub, int f16) {
        int d = dev & 0xFF, s = sub & 0xFF;
        int a = (s >> 4) & 0xF, j = s, oem = 3908; // 0xF44
        int c = (0 - a - s - oem - ((oem >> 4) & 0xF) - ((oem >> 8) & 0xF) - d - ((d >> 4) & 0xF)) & 0xF;
        int x = (0 - a - j - f16 - ((f16 >> 4) & 0xF) - ((f16 >> 8) & 0xF) - ((f16 >> 12) & 0xF)) & 0xF;
        B b = new B();
        for (int r = 0; r < 2; r++) {
            int g = r == 0 ? 0 : 8;              // toggle nibble
            int chk = r == 0 ? x : (x - 8) & 0xF;
            xmpNibbles(b, a, c, s & 0xF, (oem >> 8) & 0xF, (oem >> 4) & 0xF, oem & 0xF,
                    (d >> 4) & 0xF, d & 0xF);
            b.mark(210).space(13800);
            xmpNibbles(b, a, chk, g, j & 0xF,
                    (f16 >> 4) & 0xF, f16 & 0xF, (f16 >> 12) & 0xF, (f16 >> 8) & 0xF);
            b.mark(210);
            if (r == 0) b.space(80400);
        }
        return b.done(38000);
    }

    private static Signal emersonLike(int dev, int f, int hz, int tb, int gapUs) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(gapUs);
            b.mark(4 * tb).space(4 * tb);
            b.bits(dev & 0x3F, 6, false, tb, tb, 3 * tb);
            b.bits(f & 0x3F, 6, false, tb, tb, 3 * tb);
            b.bits(~dev & 0x3F, 6, false, tb, tb, 3 * tb);
            b.bits(~f & 0x3F, 6, false, tb, tb, 3 * tb);
            b.mark(tb);
        }
        return b.done(hz);
    }

    private static Signal blaupunkt(int dev, int f) {
        B b = new B();
        b.mark(500).space(2500);
        b.manchLsb(1023, 10, 500, false); // intro frame
        b.space(27 * 500);
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(27 * 500);
            b.mark(500).space(2500);
            b.manchBit(1, 500, false);
            b.manchLsb(f & 0x7F, 7, 500, false);
            b.manchLsb(dev & 3, 2, 500, false);
        }
        return b.done(30500);
    }

    private static Signal zenith(int dev, int style, int f) {
        if (dev < 1 || dev > 16) return null; // device code is the function bit length
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(90000);
            zenithBit(b, style);
            for (int i = dev - 1; i >= 0; i--) zenithBit(b, (f >> i) & 1);
        }
        return b.done(40000);
    }
    private static void zenithBit(B b, int bit) {
        if (bit == 1) b.mark(520).space(520).mark(520).space(4160);
        else b.mark(520).space(5200);
    }

    private static Signal thomson(int dev, int f) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            b.startFrame();
            b.bits(dev & 0xF, 4, false, 500, 2000, 4500);
            b.bits(0, 1, false, 500, 2000, 4500); // toggle
            b.bits((dev >> 5) & 1, 1, false, 500, 2000, 4500);
            b.bits(f & 0x3F, 6, false, 500, 2000, 4500);
            b.mark(500);
            if (r == 0) b.padCycle(80000);
        }
        return b.done(33000);
    }

    private static Signal barco(int dev, int f) {
        // Spec is unmodulated baseband (0 kHz); 38 kHz carrier is the closest
        // ConsumerIrManager can emit. Timings are the spec's (10 us marks).
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(120000);
            b.mark(10).space(250);
            b.bits(dev & 0x1F, 5, false, 10, 50, 150);
            b.bits(f & 0x3F, 6, false, 10, 50, 150);
            b.mark(10).space(250).mark(10);
        }
        return b.done(38000);
    }

    private static Signal rc57f(int dev, int f, int hz) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            b.startFrame();
            b.manchBit(1, 889, true);
            b.manchBit((dev >> 5) & 1, 889, true);
            b.manchBit(0, 889, true); // toggle
            b.manch(dev & 0x1F, 5, 889, true);
            b.manch(f & 0x7F, 7, 889, true);
            if (r == 0) b.padCycle(114000);
        }
        return b.done(hz);
    }

    private static Signal streamZap(int dev, int f, int hz) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            b.startFrame();
            b.manchBit(1, 889, true);
            b.manchBit(~(f >> 6) & 1, 889, true);
            b.manchBit(0, 889, true); // toggle
            b.manch(dev & 0x3F, 6, 889, true);
            b.manch(f & 0x3F, 6, 889, true);
            if (r == 0) b.padCycle(114000);
        }
        return b.done(hz);
    }

    private static Signal canalSat(int dev, int sub, int f) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(89000);
            b.manchBit(1, 250, false);
            b.manch(dev & 0x7F, 7, 250, false);
            b.manch(sub & 0x3F, 6, 250, false);
            b.manchBit(r, 250, false); // toggle 0 then 1
            b.manchBit(0, 250, false);
            b.manch(f & 0x7F, 7, 250, false);
        }
        return b.done(55500);
    }

    private static Signal konka(int dev, int f8) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(46 * 500);
            b.mark(3000).space(3000);
            b.bits(dev & 0xFF, 8, false, 500, 1500, 2500);
            b.bits(f8, 8, false, 500, 1500, 2500);
            b.mark(500).space(4000).mark(500);
        }
        return b.done(38000);
    }

    private static Signal nrc17(int dev, boolean hasSub, int sub, int f8) {
        int dByte = hasSub ? (dev & 0xF) | ((sub & 0xF) << 4) : dev & 0xFF;
        B b = new B();
        nrc17Frame(b, 0xFE, 0xFF); b.space(28 * 500);   // start frame
        nrc17Frame(b, f8, dByte); b.space(220 * 500);   // data frame
        nrc17Frame(b, 0xFE, 0xFF);                      // stop frame
        return b.done(38000);
    }
    private static void nrc17Frame(B b, int first, int second) {
        b.mark(500).space(2500);
        b.manchBit(1, 500, false);
        b.manchLsb(first & 0xFF, 8, 500, false);
        b.manchLsb(second & 0xFF, 8, 500, false);
    }

    private static Signal pace(int dev, int f8) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            b.startFrame();
            b.mark(630).space(3150).mark(630).space(3150);
            b.bits(0, 1, true, 630, 4410, 6930); // toggle
            b.bits(dev & 1, 1, true, 630, 4410, 6930);
            b.bits(f8, 8, true, 630, 4410, 6930);
            b.mark(630);
            if (r == 0) b.padCycle(120000);
        }
        return b.done(38000);
    }

    private static Signal jerrold(int f) {
        // Spec is unmodulated (0 kHz); see barco() note.
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(22500);
            b.bits(f & 0x1F, 5, false, 44, 7500, 11000);
            b.mark(44);
        }
        return b.done(38000);
    }

    private static Signal samsung36(int dev, int sub, int f8) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(59154);
            b.mark(4488).space(4492);
            b.bits(dev & 0xFF, 8, false, 498, 498, 1498);
            b.bits(sub & 0xFF, 8, false, 498, 498, 1498);
            b.mark(498).space(4498);
            b.bits(1, 4, false, 498, 498, 1498); // E
            b.bits(f8, 8, false, 498, 498, 1498);
            b.space(68);
            b.bits(~f8 & 0xFF, 8, false, 498, 498, 1498);
            b.mark(498);
        }
        return b.done(38000);
    }

    private static Signal samsung20(int dev, int sub, int f8) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(44 * 564);
            b.mark(4512).space(4512);
            b.bits(dev & 0x3F, 6, false, 564, 564, 1692);
            b.bits(sub & 0x3F, 6, false, 564, 564, 1692);
            b.bits(f8, 8, false, 564, 564, 1692);
            b.mark(564);
        }
        return b.done(38400);
    }

    private static Signal teacK(int dev, int sub, int f8) {
        int m = 67, n = 83;
        int x = (m ^ n ^ (m >> 4) ^ (n >> 4)) & 0xF;
        int s = sub & 0xFF;
        int t = ((dev & 0xF) + (s & 0xF) + (s >> 4) + (f8 & 0xF) + (f8 >> 4)) & 0xFF;
        B b = new B();
        b.mark(3456).space(1728);
        b.bits(m, 8, false, 432, 432, 1296);
        b.bits(n, 8, false, 432, 432, 1296);
        b.bits(x, 4, false, 432, 432, 1296);
        b.bits(dev & 0xF, 4, false, 432, 432, 1296);
        b.bits(s, 8, false, 432, 432, 1296);
        b.bits(f8, 8, false, 432, 432, 1296);
        b.bits(t, 8, false, 432, 432, 1296);
        b.mark(432).space(100 * 432);
        b.mark(3456).space(3456).mark(432); // ditto
        return b.done(37900);
    }

    private static Signal f12(int dev, int sub, int f8) {
        int frames = (sub & 1) == 1 ? 4 : 2;
        B b = new B();
        for (int r = 0; r < frames; r++) {
            if (r > 0) b.space(80 * 425);
            // 0 = 425/-1275, 1 = 1275/-425
            for (int i = 0; i < 3; i++) f12Bit(b, (dev >> i) & 1);
            f12Bit(b, sub & 1);
            for (int i = 0; i < 8; i++) f12Bit(b, (f8 >> i) & 1);
        }
        return b.done(38000);
    }
    private static void f12Bit(B b, int bit) {
        if (bit == 1) b.mark(1275).space(425); else b.mark(425).space(1275);
    }

    private static Signal gxb(int dev, int f8) {
        int p = Integer.bitCount(f8 & 0xF) & 1; // parity over low nibble only
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(7000);
            b.mark(520).space(520);
            // 0 = 520/-1560, 1 = 1560/-520, MSB first
            int data = ((dev & 0xF) << 9) | (f8 << 1) | p;
            for (int i = 12; i >= 0; i--) {
                if (((data >> i) & 1) == 1) b.mark(1560).space(520);
                else b.mark(520).space(1560);
            }
            b.mark(520);
        }
        return b.done(38300);
    }

    private static Signal bose(int f8) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(100000);
            b.mark(1000).space(1500);
            b.bits(f8, 8, true, 500, 500, 1500);
            b.bits(~f8 & 0xFF, 8, true, 500, 500, 1500);
            b.mark(500);
        }
        return b.done(38000);
    }

    private static Signal lumagen(int dev, int f) {
        int fn = f & 0x7F;
        int x = fn ^ (fn >> 4);
        int c = x ^ (x >> 1) ^ (x >> 2) ^ (x >> 3);
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(26 * 416);
            b.bits(dev & 0xF, 4, true, 416, 2496, 4992);
            b.bits(~c & 1, 1, true, 416, 2496, 4992);
            b.bits(fn, 7, true, 416, 2496, 4992);
            b.mark(416);
        }
        return b.done(38000);
    }

    private static Signal grundig(int dev, int f8, int hz) {
        // 2-bit symbols, MSB first, 6 units each: 00,01,10,11 ->
        // (-4,2) (-3,1,-1,1) (-2,1,-2,1) (-1,1,-3,1) in 578 us units.
        int data = (f8 << 7) | (dev & 0x7F); // T=0 is the bit above F
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(100 * 578);
            b.mark(806).space(2960).mark(1346);
            for (int i = 7; i >= 0; i--) {
                int sym = (data >> (2 * i)) & 3;
                b.space((4 - sym) * 578).mark(578).space(sym * 578).mark(578);
            }
        }
        return b.done(hz);
    }

    private static Signal sejin(int dev, int sub, int f8, int hz) {
        // Sejin-1: Dx=D(7), Fx=T:1|S(7), Fy=F, E=0, nibble-sum checksum.
        // Data goes out as 2-bit pulse-position symbols (see grundig()).
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(77000);
            int dx = dev & 0x7F;
            int fx = (r << 7) | (sub & 0x7F); // T=0, then T=1 on final frame
            int fy = f8;
            int c = ((dx & 0xF) + (dx >> 4) + (fx & 0xF) + (fx >> 4)
                    + (fy & 0xF) + (fy >> 4)) & 0xF;
            b.mark(3 * 310);
            long bits = (3L << 32) | ((long) dx << 24) | ((long) fx << 16)
                    | ((long) fy << 8) | (c & 0xF); // 3:2, Dx, Fx, Fy, E=0:4, C:4
            for (int i = 16; i >= 0; i--) {
                int sym = (int) ((bits >> (2 * i)) & 3);
                // 00->(1,-3) 01->(-1,1,-2) 10->(-2,1,-1) 11->(-3,1)
                b.space(sym * 310).mark(310).space((3 - sym) * 310);
            }
        }
        return b.done(hz);
    }

    private static Signal zaptor(int dev, int sub, int f8, int hz) {
        B b = new B();
        for (int r = 0; r < 2; r++) {
            if (r > 0) b.space(74000);
            int s = sub & 0x7F, e = 5;
            int c = ((dev & 0xF) + ((dev >> 4) & 0xF) + (s & 0xF) + ((s >> 4) & 7)
                    + 8 * r + (f8 & 0xF) + (f8 >> 4) + e) & 0xF;
            b.mark(8 * 330).space(6 * 330).mark(2 * 330);
            b.manch(dev & 0xFF, 8, 330, false);
            b.manchBit(r, 330, false); // T=0, then T=1 on final frame
            b.manch(s, 7, 330, false);
            b.manch(f8, 8, 330, false);
            b.manch(e, 4, 330, false);
            b.manch(c, 4, 330, false);
        }
        return b.done(hz);
    }
}
