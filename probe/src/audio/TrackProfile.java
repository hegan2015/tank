package audio;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 只读探针：给 NSF 的每个 track 打特征标签。
 *
 * <p>四个 APU 通道全部采集（pulse1/pulse2/triangle/noise），
 * 因为只盯 pulse1 会把「用 pulse2 发声的 track」误判成静音。
 */
public final class TrackProfile {

    static final double CPU = 1789772.727;

    public static void main(String[] args) throws Exception {
        Path p = Path.of(args.length > 0 ? args[0]
                : "nsf/Battle City (1985-09-09)(Namco).nsf");
        int frames = args.length > 1 ? Integer.parseInt(args[1]) : 600;

        NsfPlayer nsf = new NsfPlayer(p);
        System.out.printf("%-3s %-22s %-6s %-7s %-14s %-6s %s%n",
                "曲", "各通道音符数", "发声帧", "静音帧", "音高Hz", "duty", "初判");
        System.out.println("-".repeat(92));

        for (int song = 0; song < nsf.totalSongs; song++) {
            nsf.reset();
            nsf.call(nsf.initAddr, song);

            int[] notes = new int[4];
            List<Double> pitch = new ArrayList<>();
            List<Integer> duties = new ArrayList<>();
            int[] period = new int[2];
            int sounding = 0, silent = 0;
            boolean noiseUsed = false;

            for (int f = 0; f < frames; f++) {
                nsf.frame = f;
                nsf.call(nsf.playAddr, 0);
                boolean anyAudible = false;

                for (int[] w : nsf.writes) {
                    int reg = w[0], v = w[1];
                    switch (reg) {
                        case 0x4000, 0x4004 -> {
                            int ch = (reg == 0x4000) ? 0 : 1;
                            int d = (v >> 6) & 3;
                            if (!duties.contains(d)) duties.add(d);
                            if ((v & 0x0F) != 0) anyAudible = true;
                        }
                        case 0x4001, 0x4005 -> { if ((v & 0x80) != 0) { } }
                        case 0x4002 -> { period[0] = (period[0] & 0x700) | v; notes[0]++; pitch.add(CPU / (16.0 * (period[0] + 1))); }
                        case 0x4003 -> { period[0] = (period[0] & 0xFF) | ((v & 7) << 8); }
                        case 0x4006 -> { period[1] = (period[1] & 0x700) | v; notes[1]++; pitch.add(CPU / (16.0 * (period[1] + 1))); }
                        case 0x4007 -> { period[1] = (period[1] & 0xFF) | ((v & 7) << 8); }
                        case 0x4008 -> {
                            if ((v & 0x7F) != 0 && v != 0xFF) { anyAudible = true; notes[2]++; }
                        }
                        case 0x400A, 0x400B -> { if (v != 0) notes[2]++; }
                        case 0x400C -> { if ((v & 0x0F) != 0) { anyAudible = true; noiseUsed = true; } }
                        case 0x400E, 0x400F -> { if (v != 0) { notes[3]++; noiseUsed = true; } }
                        default -> { }
                    }
                }
                nsf.writes.clear();
                if (anyAudible) sounding++; else silent++;
            }

            double lo = pitch.stream().mapToDouble(Double::doubleValue).min().orElse(0);
            double hi = pitch.stream().mapToDouble(Double::doubleValue).max().orElse(0);
            String trend = "平";
            if (pitch.size() >= 3) {
                double first = pitch.get(0), last = pitch.get(pitch.size() - 1);
                if (last < first * 0.85) trend = "降";
                else if (last > first * 1.15) trend = "升";
                else {
                    boolean alt = true;
                    for (int i = 2; i < pitch.size(); i++) {
                        if (Math.abs(pitch.get(i) - pitch.get(i - 2)) > 1) { alt = false; break; }
                    }
                    trend = alt ? "交替" : "平";
                }
            }

            int totalNotes = notes[0] + notes[1] + notes[2] + notes[3];
            String guess;
            if (sounding == 0) guess = "空/静音";
            else if (trend.equals("交替")) guess = "警报";
            else if (sounding > 200 && totalNotes > 25) guess = "音乐";
            else if (noiseUsed && pitch.isEmpty()) guess = "噪声音效";
            else if (totalNotes <= 12) guess = "短音效(" + trend + ")";
            else guess = "音乐/jingle";

            System.out.printf("%-3d p1=%-3d p2=%-3d t=%-3d n=%-3d %-6d %-7d %5.0f-%-7.0f %-6s %s%n",
                    song, notes[0], notes[1], notes[2], notes[3],
                    sounding, silent, lo, hi, duties.toString(), guess);
        }
    }
}
