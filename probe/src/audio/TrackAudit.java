package audio;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 只读探针（修正版）：按 APU 寄存器持久状态审计每个 track。
 *
 * <p>上一版把「CTRL 写入且 vol!=0」当作发声，导致用 pulse2 发声、
 * 或音量由硬件包络（CTRL bit4=0）控制的 track 被判成静音。
 * 这里改为维护四通道的完整状态机：
 * <ul>
 *   <li>vol：bit4=0 时是硬件包络（视为发声），bit4=1 时取低四位；</li>
 *   <li>period：由 $4002/$4003 合成 11 位；</li>
 *   <li>length：由 $4003 高五位装入的计数器（不精确模拟时钟递减，
 *       仅用于判断「是否曾启动」）。</li>
 * </ul>
 * 判定发声 = vol>0 且该通道曾被 $4015 使能。
 */
public final class TrackAudit {

    static final double CPU = 1789772.727;
    static final String[] CH = {"pulse1", "pulse2", "triangle", "noise"};
    static final int[] BASE = {0x4000, 0x4004, 0x4008, 0x400C};

    /** 单通道的可观测状态。 */
    static final class Chan {
        int ctrl = 0;
        int period = 0;
        boolean enabled = false;
        int lastOnsetFrame = -1;
        final List<int[]> onsets = new ArrayList<>();   // {frame, period}
        int soundingFrames = 0;

        boolean volumeNow() {
            if ((ctrl & 0x10) != 0) return (ctrl & 0x0F) > 0;   // 恒定音量
            return true;                                        // 硬件包络：只要启动就在响
        }
        double hz() { return CPU / (16.0 * (period + 1)); }
    }

    public static void main(String[] args) throws Exception {
        Path p = Path.of(args.length > 0 ? args[0]
                : "nsf/Battle City (1985-09-09)(Namco).nsf");
        int frames = args.length > 1 ? Integer.parseInt(args[1]) : 1800;

        NsfPlayer nsf = new NsfPlayer(p);
        System.out.println("NSF: " + nsf.name() + " / " + nsf.copyright()
                + " / tracks=" + nsf.totalSongs + " / 审计帧数=" + frames);
        System.out.println();

        for (int song = 0; song < nsf.totalSongs; song++) {
            nsf.reset();
            nsf.call(nsf.initAddr, song);
            Chan[] ch = {new Chan(), new Chan(), new Chan(), new Chan()};

            for (int f = 0; f < frames; f++) {
                nsf.frame = f;
                nsf.call(nsf.playAddr, 0);

                for (int[] w : nsf.writes) {
                    int reg = w[0], v = w[1];
                    if (reg == 0x4015) {
                        for (int c = 0; c < 4; c++) ch[c].enabled = ((v >> c) & 1) != 0;
                        continue;
                    }
                    for (int c = 0; c < 4; c++) {
                        int off = reg - BASE[c];
                        if (off < 0 || off > 3) continue;
                        Chan s = ch[c];
                        switch (off) {
                            case 0 -> s.ctrl = v;
                            case 2 -> {
                                int oldP = s.period;
                                s.period = (s.period & 0x700) | v;
                                if (c < 2 && s.period != oldP) s.lastOnsetFrame = f;
                            }
                            case 3 -> {
                                if (c < 2) s.period = (s.period & 0xFF) | ((v & 7) << 8);
                                if (c == 2) s.period = (s.period & 0xFF) | ((v & 7) << 8);
                                // 高 5 位是 length counter 装载值，非零即重启音符
                                if ((v >> 3) != 0) {
                                    s.lastOnsetFrame = f;
                                    s.onsets.add(new int[]{f, s.period});
                                }
                            }
                            default -> { }
                        }
                    }
                }
                nsf.writes.clear();

                for (Chan s : ch) if (s.enabled && s.volumeNow()) s.soundingFrames++;
            }

            // 汇总：哪些通道真正发过声、起了多少音
            StringBuilder used = new StringBuilder();
            int totalOnsets = 0;
            double lo = 1e9, hi = 0;
            int soundingTotal = 0;
            for (int c = 0; c < 4; c++) {
                Chan s = ch[c];
                if (s.soundingFrames > 0) {
                    used.append(CH[c]).append("(").append(s.soundingFrames).append("帧,")
                        .append(s.onsets.size()).append("音) ");
                    totalOnsets += s.onsets.size();
                    soundingTotal = Math.max(soundingTotal, s.soundingFrames);
                    if (c < 2) {
                        for (int[] o : s.onsets) {
                            double hz = CPU / (16.0 * (o[1] + 1));
                            lo = Math.min(lo, hz); hi = Math.max(hi, hz);
                        }
                    }
                }
            }
            if (used.length() == 0) used.append("（全静音）");

            // 时长 = 最后一个音符起点之后的发声帧数估算
            int lastOnset = 0;
            for (Chan s : ch) for (int[] o : s.onsets) lastOnset = Math.max(lastOnset, o[0]);

            System.out.printf("track %-2d 发声帧=%-4d 尾音起点f=%-4d 音符=%-3d %-46s %s%n",
                    song, soundingTotal, lastOnset, totalOnsets, used.toString(),
                    (lo <= hi ? String.format("%.0f-%.0fHz", lo, hi) : ""));
        }
    }
}
