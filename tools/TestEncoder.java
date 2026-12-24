import com.tookus.irremote.IrEncoder;
import java.util.Arrays;
public class TestEncoder {
    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) System.exit(1);
    }
    static int[] necDecode(IrEncoder.Signal s) { // returns 4 bytes
        int[] bytes = new int[4]; int idx = 2;
        for (int b = 0; b < 4; b++) for (int i = 0; i < 8; i++) {
            int space = s.pattern[idx + 1]; idx += 2;
            if (space > 1000) bytes[b] |= (1 << i);
        }
        return bytes;
    }
    // Read n pulse-distance bits (space > thr = 1) starting at pattern index idx.
    static long bits(IrEncoder.Signal s, int idx, int n, int thr, boolean msb) {
        long v = 0;
        for (int i = 0; i < n; i++) {
            int bit = s.pattern[idx + 2 * i + 1] > thr ? 1 : 0;
            if (msb) v = (v << 1) | bit; else v |= (long) bit << i;
        }
        return v;
    }
    static int[] bytesLsb(IrEncoder.Signal s, int idx, int count, int thr) {
        int[] out = new int[count];
        for (int i = 0; i < count; i++) out[i] = (int) bits(s, idx + 16 * i, 8, thr, false);
        return out;
    }
    // Manchester (RC6 polarity: mark,space = 1) decode after skipping slots.
    static long manchDecode(IrEncoder.Signal s, int half, int skipSlots, int nBits) {
        java.util.List<Integer> slots = new java.util.ArrayList<>();
        for (int i = 0; i < s.pattern.length; i++) {
            int n = Math.round((float) s.pattern[i] / half);
            for (int k = 0; k < n; k++) slots.add(i % 2 == 0 ? 1 : 0);
        }
        long v = 0;
        for (int i = 0; i < nBits; i++) {
            int a = slots.get(skipSlots + 2 * i), b = slots.get(skipSlots + 2 * i + 1);
            v = (v << 1) | ((a == 1 && b == 0) ? 1 : 0);
        }
        return v;
    }
    static long duration(IrEncoder.Signal s) {
        long t = 0; for (int v : s.pattern) t += v; return t;
    }
    // JP1 packing: device | subdevice<<16, subdevice -1 = 0xFFFF
    static long jp1(int dev, int sub) { return dev | ((long) (sub & 0xFFFF) << 16); }

    public static void main(String[] a) {
        // Hisense HS215 Power NEC addr 0x04 cmd 0x20
        IrEncoder.Signal s = IrEncoder.encode("NEC", 0x04, 0x20);
        check("NEC carrier 38k", s.carrierHz == 38000);
        check("NEC leader", s.pattern[0] == 9000 && s.pattern[1] == 4500);
        check("NEC len 67", s.pattern.length == 67);
        check("NEC bytes 04 FB 20 DF", Arrays.equals(necDecode(s), new int[]{0x04, 0xFB, 0x20, 0xDF}));
        // NECext Hisense TV EN3Y39H style addr 0xBF00
        s = IrEncoder.encode("NECext", 0xBF00, 0x12);
        check("NECext bytes 00 BF 12 ED", Arrays.equals(necDecode(s), new int[]{0x00, 0xBF, 0x12, 0xED}));
        // Samsung32 addr 0x07 cmd 0x02, leader 4500/4500
        s = IrEncoder.encode("Samsung32", 0x07, 0x02);
        check("Samsung leader", s.pattern[0] == 4500 && s.pattern[1] == 4500);
        check("Samsung bytes 07 07 02 FD", Arrays.equals(necDecode(s), new int[]{0x07, 0x07, 0x02, 0xFD}));
        // v7.28 carrier variants: same timings, carrier swapped
        IrEncoder.Signal nec = IrEncoder.encode("NEC", 64, 18);
        IrEncoder.Signal v36 = IrEncoder.withCarrier(nec, 36000);
        check("withCarrier NEC 36k", v36.carrierHz == 36000
                && Arrays.equals(v36.pattern, nec.pattern));
        check("withCarrier NEC 40k",
                IrEncoder.withCarrier(nec, 40000).carrierHz == 40000);
        check("withCarrier 0 = unchanged", IrEncoder.withCarrier(nec, 0) == nec);
        check("withCarrier same = unchanged",
                IrEncoder.withCarrier(nec, 38000) == nec);
        check("withCarrier null", IrEncoder.withCarrier(null, 36000) == null);
        IrEncoder.Signal rc5 = IrEncoder.encode("RC5", 16, 76);
        check("withCarrier RC5 38k", IrEncoder.withCarrier(rc5, 38000).carrierHz == 38000
                && Arrays.equals(IrEncoder.withCarrier(rc5, 38000).pattern, rc5.pattern));
        // SIRC12 Sony TV power addr 1 cmd 0x15
        s = IrEncoder.encode("SIRC", 1, 0x15);
        check("SIRC carrier 40k leader", s.carrierHz == 40000 && s.pattern[0] == 2400);
        // first cmd bit of 0x15 = 1 -> 1200 mark
        check("SIRC bit0", s.pattern[2] == 1200);
        // Sony12 JP1 alias must equal SIRC for dev1/fn0x15
        IrEncoder.Signal s2 = IrEncoder.encode("Sony12", jp1(1, -1), 0x15);
        check("Sony12 == SIRC", Arrays.equals(s.pattern, s2.pattern) && s.carrierHz == s2.carrierHz);
        // RC5 addr 0 cmd 12 (power Philips) total duration ~ 14 bits*1778 minus leading half
        s = IrEncoder.encode("RC5", 0, 12);
        long total = duration(s);
        check("RC5 carrier 36k", s.carrierHz == 36000);
        check("RC5 duration sane " + total, total > 20000 && total < 26000);
        check("RC5 starts mark", s.pattern.length % 2 == 1);
        // RC6 addr 0 cmd 12: leader 2666/889, data after leader+start+mode+trailer
        s = IrEncoder.encode("RC6", 0, 12);
        check("RC6 leader", s.pattern[0] == 2666 && s.pattern[1] == 889);
        check("RC6 data 0x000C", manchDecode(s, 444, 20, 16) == 0x000C);
        // Kaseikyo Panasonic power addr 0x00200280 cmd 0x3D0
        s = IrEncoder.encode("Kaseikyo", 0x00200280L, 0x3D0);
        check("Kaseikyo carrier 37k leader", s.carrierHz == 37000 && s.pattern[0] == 3456);
        check("Kaseikyo len 99", s.pattern.length == 99);
        // decode first byte = vendor lo 0x02
        int b0 = 0; for (int i = 0; i < 8; i++) if (s.pattern[3 + i * 2] > 800) b0 |= (1 << i);
        check("Kaseikyo vendor lo 0x02 got " + b0, b0 == 0x02);
        // RAW passthrough
        s = IrEncoder.raw(38000, new int[]{9000, 4500, 560, 560, 560});
        check("RAW", s.pattern.length == 5 && s.pattern[0] == 9000);

        // ---------------- JP1 protocols, vectors derived from .irp math ----
        // NEC1 dev4, no subdevice -> S=~D; frame + ditto
        s = IrEncoder.encode("NEC1", jp1(4, -1), 0x20);
        check("NEC1 leader", s.pattern[0] == 9024 && s.pattern[1] == 4512);
        check("NEC1 bytes 04 FB 20 DF", Arrays.equals(necDecode(s), new int[]{0x04, 0xFB, 0x20, 0xDF}));
        check("NEC1 ditto", s.pattern.length == 71 && s.pattern[68] == 9024
                && s.pattern[69] == 2256 && s.pattern[70] == 564);
        // NECx2 Samsung TV dev7 sub7 power fn2: 8/-8 leader, full-frame repeat
        s = IrEncoder.encode("NECx2", jp1(7, 7), 2);
        check("NECx2 leader 4512/4512", s.pattern[0] == 4512 && s.pattern[1] == 4512);
        check("NECx2 bytes 07 07 02 FD", Arrays.equals(necDecode(s), new int[]{7, 7, 2, 0xFD}));
        check("NECx2 full repeat len 135", s.pattern.length == 135);
        // JVC dev83 fn10: header once, two data frames
        s = IrEncoder.encode("JVC", jp1(83, -1), 10);
        check("JVC carrier/leader", s.carrierHz == 37900 && s.pattern[0] == 8432 && s.pattern[1] == 4216);
        check("JVC bytes 83,10", Arrays.equals(bytesLsb(s, 2, 2, 1000), new int[]{83, 10}));
        check("JVC len 69", s.pattern.length == 69);
        // Denon dev8 fn0x55: D:5,F:8,0:2 / D:5,~F:8,3:2
        s = IrEncoder.encode("Denon", jp1(8, -1), 0x55);
        check("Denon carrier", s.carrierHz == 37917);
        check("Denon half1", bits(s, 0, 15, 1200, false) == (8 | (0x55 << 5)));
        check("Denon half2", bits(s, 32, 15, 1200, false) == (8 | (0xAA << 5) | (3 << 13)));
        // Sharp dev13 fn0x55: control bits 1 then 2
        s = IrEncoder.encode("Sharp", jp1(13, -1), 0x55);
        check("Sharp half1", bits(s, 0, 15, 1200, false) == (13 | (0x55 << 5) | (1 << 13)));
        check("Sharp half2", bits(s, 32, 15, 1200, false) == (13 | (0xAA << 5) | (2 << 13)));
        // Pioneer dev162 fn0x1C (JP1, S=~D) and Flipper plain addr/cmd agree
        s = IrEncoder.encode("Pioneer", jp1(162, -1), 0x1C);
        check("Pioneer carrier 40k", s.carrierHz == 40000);
        check("Pioneer bytes A2 5D 1C E3",
                Arrays.equals(necDecode(s), new int[]{0xA2, 0x5D, 0x1C, 0xE3}));
        s2 = IrEncoder.encode("Pioneer", 162, 0x1C);
        check("Pioneer Flipper==JP1 frame", Arrays.equals(s.pattern, s2.pattern));
        // RCA dev13 fn42 MSB: 1101 00101010 0010 11010101 = 0xD2A2D5
        s = IrEncoder.encode("RCA", jp1(13, -1), 42);
        check("RCA carrier/leader", s.carrierHz == 58000 && s.pattern[0] == 3680 && s.pattern[1] == 3680);
        check("RCA bits 0xD2A2D5", bits(s, 2, 24, 1300, true) == 0xD2A2D5);
        // Mitsubishi dev71 fn0x3C, no leader, 32.6k
        s = IrEncoder.encode("Mitsubishi", jp1(71, -1), 0x3C);
        check("Mitsubishi carrier/first mark", s.carrierHz == 32600 && s.pattern[0] == 300);
        check("Mitsubishi bytes 71,60", Arrays.equals(bytesLsb(s, 0, 2, 1500), new int[]{71, 60}));
        // Aiwa dev102 sub0 fn0x2A: D:8,S:5,~D:8,~S:5,F:8,~F:8
        s = IrEncoder.encode("Aiwa", jp1(102, 0), 0x2A);
        long aiwaExp = 102L | (153L << 13) | (31L << 21) | (42L << 26) | (213L << 34);
        check("Aiwa leader", s.pattern[0] == 8800 && s.pattern[1] == 4400);
        check("Aiwa fields", bits(s, 2, 42, 1100, false) == aiwaExp);
        // RECS80 dev5 fn0x15: bits 1,0,101,010101 MSB, spaces 7425/4900
        s = IrEncoder.encode("RECS80", jp1(5, -1), 0x15);
        check("RECS80 carrier/mark", s.carrierHz == 38000 && s.pattern[0] == 170);
        boolean recsOk = true;
        for (int i = 0; i < 11; i++) recsOk &= s.pattern[2 * i + 1] == (i % 2 == 0 ? 7425 : 4900);
        check("RECS80 bit spaces", recsOk);
        // Dish_Network dev0 unit0 fn0x15: intro, F MSB first (0,1,0,1,0,1)
        s = IrEncoder.encode("Dish_Network", jp1(0, 0), 0x15);
        check("Dish carrier/intro", s.carrierHz == 57600 && s.pattern[0] == 400 && s.pattern[1] == 6000);
        check("Dish F spaces", s.pattern[3] == 2800 && s.pattern[5] == 1600
                && s.pattern[7] == 2800 && s.pattern[9] == 1600
                && s.pattern[11] == 2800 && s.pattern[13] == 1600);
        // XMP-1 dev62 sub16 fn0x32: nibbles 170F443E / 1A003200
        s = IrEncoder.encode("XMP-1", jp1(62, 16), 0x32);
        int[] nib1 = {1, 7, 0, 15, 4, 4, 3, 14}, nib2 = {1, 10, 0, 0, 3, 2, 0, 0};
        boolean xmpOk = s.carrierHz == 38000;
        for (int i = 0; i < 8; i++) xmpOk &= (s.pattern[2 * i + 1] - 760) / 136 == nib1[i];
        xmpOk &= s.pattern[16] == 210 && s.pattern[17] == 13800;
        for (int i = 0; i < 8; i++) xmpOk &= (s.pattern[19 + 2 * i] - 760) / 136 == nib2[i];
        check("XMP-1 nibbles", xmpOk);
        // Panasonic dev128 sub0 fn0x3D: 2,32,D,S,F,D^S^F=0xBD
        s = IrEncoder.encode("Panasonic", jp1(128, 0), 0x3D);
        check("Panasonic carrier/leader", s.carrierHz == 37000 && s.pattern[0] == 3456 && s.pattern[1] == 1728);
        check("Panasonic bytes", Arrays.equals(bytesLsb(s, 2, 6, 800),
                new int[]{2, 32, 128, 0, 0x3D, 0xBD}));
        // MCE dev17 sub20 fn0x0D: 0x80,20,T=0,17:7,0x0D
        s = IrEncoder.encode("MCE", jp1(17, 20), 0x0D);
        check("MCE carrier/leader", s.carrierHz == 36000 && s.pattern[0] == 2664 && s.pattern[1] == 888);
        check("MCE data 0x8014110D", manchDecode(s, 444, 20, 32) == 0x8014110DL);
        // NEC42 (Flipper) addr 0x1234 cmd 0x56: addr13,~addr13,cmd8,~cmd8
        s = IrEncoder.encode("NEC42", 0x1234, 0x56);
        long nec42Exp = 0x1234L | ((~0x1234L & 0x1FFF) << 13) | (0x56L << 26) | ((~0x56L & 0xFF) << 34);
        check("NEC42 leader/len", s.pattern[0] == 9000 && s.pattern[1] == 4500 && s.pattern.length == 87);
        check("NEC42 fields", bits(s, 2, 42, 1000, false) == nec42Exp);
        // Apple dev238 sub135 fn0x0B: PairID 0, parity C=0 -> bytes EE 87 16 00
        s = IrEncoder.encode("Apple", jp1(238, 135), 0x0B);
        check("Apple bytes EE 87 16 00",
                Arrays.equals(necDecode(s), new int[]{238, 135, 22, 0}));
        // Apple with PairID in subdevice slot
        s = IrEncoder.encode("Apple", jp1(238, 0x42), 0x0B);
        check("Apple PairID bytes", Arrays.equals(necDecode(s), new int[]{238, 135, 22, 0x42}));
        // Tivo unit=3 dev133 sub48 fn54: 4th byte = U:4 | ~F:4:4 = 3 | 12<<4
        s = IrEncoder.encode("Tivo unit=3", jp1(133, 48), 54);
        check("Tivo bytes", Arrays.equals(necDecode(s), new int[]{133, 48, 54, 195}));
        // G.I.Cable dev0 fn0x35: C=-(0+5+3)&0xF=8
        s = IrEncoder.encode("G.I.Cable", jp1(0, -1), 0x35);
        check("GI Cable fields", bits(s, 2, 16, 3300, false) == 0x8035);
        // DirecTV dev12 fn0x35: C=3, data 0xC353 in 2-bit symbols
        s = IrEncoder.encode("DirecTV", jp1(12, -1), 0x35);
        long dtv = 0;
        for (int i = 0; i < 8; i++) {
            int sym = (s.pattern[2 + 2 * i] > 900 ? 2 : 0) | (s.pattern[3 + 2 * i] > 900 ? 1 : 0);
            dtv = (dtv << 2) | sym;
        }
        check("DirecTV leader/data", s.pattern[0] == 6000 && dtv == 0xC353);
        // Denon-K dev4 sub3 fn0x123: 84,50,0:4,4:4,3:4,F:12,C=97
        s = IrEncoder.encode("Denon-K", jp1(4, 3), 0x123);
        long dkExp = 84L | (50L << 8) | (4L << 20) | (3L << 24) | (0x123L << 28) | (97L << 40);
        check("Denon-K fields", bits(s, 2, 48, 800, false) == dkExp);
        // SharpDVD dev143(=8 with parity nibble) sub48 fn65
        s = IrEncoder.encode("SharpDVD", jp1(143, 48), 65);
        check("SharpDVD bytes", Arrays.equals(bytesLsb(s, 2, 6, 800),
                new int[]{170, 90, 143, 48, 65, 241}));
        // Nokia32 dev33 sub160 fn0: first nibble 2 -> space 276+2*169
        s = IrEncoder.encode("Nokia32", jp1(33, 160), 0);
        check("Nokia32 carrier/leader/nibble", s.carrierHz == 36000
                && s.pattern[0] == 412 && s.pattern[3] == 614);
        // Case-insensitive + variant suffixes
        check("case-insensitive nec1", Arrays.equals(
                IrEncoder.encode("nec1", jp1(4, -1), 0x20).pattern,
                IrEncoder.encode("NEC1", jp1(4, -1), 0x20).pattern));
        check("JVC{2} non-null", IrEncoder.encode("JVC{2}", jp1(83, -1), 10) != null);
        check("Denon{1} non-null", IrEncoder.encode("Denon{1}", jp1(8, -1), 10) != null);
        // Unsupported / unknown must be null, never a guessed pattern
        check("NRC16 null", IrEncoder.encode("NRC16", jp1(5, 3), 0x2A) == null);
        check("unknown null", IrEncoder.encode("BogusProtocol", 1, 2) == null);
        check("null name null", IrEncoder.encode(null, 1, 2) == null);

        // Sweep: every requested protocol name produces a sane pattern
        String[] names = {
            "NEC1","NEC2","NECx1","NECx2","NEC1-y1","NEC1-y2","NEC1-y3","NEC1-f16",
            "NEC2-f16","48-NEC1","48-NEC2","JVC","JVC{2}","Mitsubishi","Aiwa","MCE",
            "Panasonic","Panasonic_Old","Panasonic2","Denon","Denon-K","Denon{1}",
            "Denon{2}","Pioneer","RECS80","G.I.Cable","G.I.4DTV","Dish_Network",
            "Dishplayer","Proton","DirecTV","Tivo","RCA","RCA-38","RCA(Old)",
            "RCA-38(Old)","Sharp","Sharp{1}","SharpDVD","Akai","Nokia32","Nokia",
            "Nokia12","Fujitsu","XMP-1","XMP-2","XMP","Dgtec","Emerson","Blaupunkt",
            "Zenith","Thomson","Kathrein","Barco","RC5-7F","Replay","RC6-6-20",
            "StreamZap","JVC-48","Apple","CanalSat","Konka","ScAtl-6","NRC17",
            "PaceMSS","Jerrold","Logitech","Samsung36","Samsung20","Teac-K","F12",
            "GXB","Bose","Lumagen","Grundig16-30","Sejin-1-56","Sejin-1-38",
            "Zaptor-56","Velleman","NEC42"
        };
        long maxDur = 0; String maxName = "";
        for (String name : names) {
            IrEncoder.Signal sig = IrEncoder.encode(name, jp1(5, 3), 0x2A);
            boolean ok = sig != null && sig.carrierHz > 0 && sig.pattern.length % 2 == 1;
            if (ok) for (int v : sig.pattern) ok &= v > 0;
            long d = sig == null ? 0 : duration(sig);
            ok &= d > 0 && d < 400000;
            if (d > maxDur) { maxDur = d; maxName = name; }
            check("sweep " + name + " dur=" + d, ok);
        }
        System.out.println("Longest pattern: " + maxName + " " + maxDur + " us");
        System.out.println("ALL ENCODER TESTS PASSED");
    }
}
