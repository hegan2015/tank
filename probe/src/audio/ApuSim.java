package audio;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 只读探针（严格版）：带 length counter 与包络衰减的 APU 模拟。
 *
 * <p>前两版都有硬伤：
 * <ul>
 *   <li>v1 只数 CTRL 写入，漏掉用 pulse2 发声与硬件包络的 track；</li>
 *   <li>v2 让 triangle 的线性计数器永不递减，导致「发声帧」恒等于总帧数，
 *       指标失效。</li>
 * </ul>
 * 本版按 NES 规格实现 length counter（半帧 120Hz 递减）与包络
 * （四分帧 240Hz 递减），发声判定 = length>0 且音量>0。
 */
public final class ApuSim {

    static final double CPU = 1789772.727;

    /** NES 标准 length counter 查表（$4003 高五位即索引）。 */
    static final int[] LENGTH_TABLE = {
            10, 254, 20, 2, 40, 4, 80, 6, 160, 8, 60, 10, 14, 12, 26, 14,
            12, 16, 24, 18, 48, 20, 96, 22, 192, 24, 72, 26, 16, 28, 32, 30
    };

    static final class Chan {
        int ctrl;
        int period;
        boolean enabled;
        int length;
        int envVol = 15;
        int envDiv;
        boolean envStart = true;
        boolean halt;
        boolean constant;
        int sweep;
        boolean sweepEnabled;

        // 统计
        int audibleFrames;
        int onsets;
        final List<Integer> pitchSeq = new ArrayList<>();
        double hzLo = 1e9, hzHi = 0;

        boolean envActive() {
            return constant ? ((ctrl & 0x0F) > 0) : envVol > 0;
        }
        boolean audible() { return enabled && length > 0 && envActive(); }
    }

    public static void main(String[] args) throws Exception {
        Path p = Path.of(args.length > 0 ? args[0]
                : "nsf/Battle City (1985-09-09)(Namco).nsf");
        int frames = args.length > 1 ? Integer.parseInt(args[1]) : 3600;

        NsfPlayer nsf = new NsfPlayer(p);
        System.out.println("NSF " + nsf.name() + " (" + nsf.copyright() + ") tracks="
                + nsf.totalSongs + " 扫描 " + frames + " 帧 (" + (frames / 60.0) + "s)");
        System.out.printf("%-6s %-7s %-8s %-26s %-14s %s%n",
                "track", "可听帧", "音符数", "通道(帧/音)", "音高Hz", "性质");
        System.out.println("-".repeat(96));

        for (int song = 0; song < nsf.totalSongs; song++) {
            nsf.reset();
            nsf.call(nsf.initAddr, song);
            Chan[] ch = {new Chan(), new Chan(), new Chan(), new Chan()};

            int lastAudible = -1;
            for (int f = 0; f < frames; f++) {
                nsf.frame = f;
                nsf.call(nsf.playAddr, 0);
                applyWrites(nsf.writes, ch, f);
                nsf.writes.clear();

                // 每帧推进计数器：length 半帧 120Hz → 每 1/60s 减 2
                boolean any = false;
                for (Chan s : ch) {
                    if (s.length > 0 && !s.halt) s.length = Math.max(0, s.length - 2);
                    if (!s.constant && s.length > 0) {
                        s.envDiv++;
                        int rate = (s.ctrl & 0x0F) + 1;
                        if (s.envDiv >= rate * 4) { s.envDiv = 0; if (s.envVol > 0) s.envVol--; }
                    }
                    if (s.audible()) { s.audibleFrames++; any = true; }
                }
                if (any) lastAudible = f;
            }

            StringBuilder detail = new StringBuilder();
            int totalOnsets = 0;
            double lo = 1e9, hi = 0;
            String[] names = {"pulse1", "pulse2", "tri", "noise"};
            for (int c = 0; c < 4; c++) {
                Chan s = ch[c];
                if (s.audibleFrames > 0) {
                    detail.append(names[c]).append("(").append(s.audibleFrames).append("/")
                          .append(s.onsets).append(") ");
                    totalOnsets += s.onsets;
                    if (c < 2) { lo = Math.min(lo, s.hzLo); hi = Math.max(hi, s.hzHi); }
                }
            }
            if (detail.length() == 0) detail.append("全静音");

            String kind;
            if (lastAudible < 0) kind = "空";
            else if (lastAudible > frames * 0.9) kind = "持续/循环";
            else kind = "一次性(" + lastAudible + "帧=" + String.format("%.2f", lastAudible / 60.0) + "s)";

            System.out.printf("%-6d %-7d %-8d %-26s %-14s %s%n",
                    song, lastAudible + 1, totalOnsets, detail.toString(),
                    (lo <= hi ? String.format("%.0f-%.0f", lo, hi) : "-"), kind);
        }
    }

    private static void applyWrites(List<int[]> writes, Chan[] ch, int frame) {
        int[] base = {0x4000, 0x4004, 0x4008, 0x400C};
        for (int[] w : writes) {
            int reg = w[0], v = w[1];
            if (reg == 0x4015) {
                for (int c = 0; c < 4; c++) ch[c].enabled = ((v >> c) & 1) != 0;
                continue;
            }
            if (reg == 0x4017) continue;
            for (int c = 0; c < 4; c++) {
                int off = reg - base[c];
                if (off < 0 || off > 3) continue;
                Chan s = ch[c];
                switch (off) {
                    case 0 -> {
                        s.ctrl = v;
                        s.halt = (v & 0x20) != 0;
                        s.constant = (v & 0x10) != 0;
                        if (!s.constant) { s.envStart = true; s.envVol = 15; s.envDiv = 0; }
                    }
                    case 1 -> { s.sweep = v; s.sweepEnabled = (v & 0x80) != 0; }
                    case 2 -> s.period = (s.period & 0x700) | v;
                    case 3 -> {
                        s.period = (s.period & 0xFF) | ((v & 7) << 8);
                        int idx = (v >> 3) & 0x1F;
                        if (s.enabled) s.length = LENGTH_TABLE[idx];
                        s.envStart = true;
                        if (c < 2) {
                            s.onsets++;
                            double hz = CPU / (16.0 * (s.period + 1));
                            s.hzLo = Math.min(s.hzLo, hz);
                            s.hzHi = Math.max(s.hzHi, hz);
                            s.pitchSeq.add(s.period);
                        } else if (c == 3) {
                            s.onsets++;
                        }
                    }
                }
            }
        }
    }
}
