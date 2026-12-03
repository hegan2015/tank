package audio;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 只读探针：把原版 NSF 的 pulse1 通道按帧展开成时间线，
 * 打印每一帧的 duty / 音量 / period / 对应频率(Hz)。
 *
 * <p>用于回答「本项目音效参数离原版有多远」：能直接和 SoundSynth 的
 * forEvent 参量表逐项对照。
 */
public final class NsfTimeline {

    static final double CPU = 1789772.727;

    public static void main(String[] args) throws Exception {
        Path p = Path.of(args.length > 0 ? args[0]
                : "nsf/Battle City (1985-09-09)(Namco).nsf");
        int song = args.length > 1 ? Integer.parseInt(args[1]) : 0;
        int frames = args.length > 2 ? Integer.parseInt(args[2]) : 120;

        NsfPlayer nsf = new NsfPlayer(p);
        nsf.reset();
        nsf.call(nsf.initAddr, song);

        int duty = 0, vol = 0, period = 0;
        boolean constVol = false;
        System.out.println("帧   $4000  duty   恒定  音量  period  频率Hz");
        System.out.println("-".repeat(56));

        for (int f = 0; f < frames; f++) {
            nsf.frame = f;
            nsf.call(nsf.playAddr, 0);
            if (nsf.writes.isEmpty()) continue;

            boolean changed = false;
            for (int[] w : nsf.writes) {
                int reg = w[0], v = w[1];
                if (reg == 0x4000) { duty = (v >> 6) & 3; constVol = (v & 0x10) != 0; vol = v & 0x0F; changed = true; }
                else if (reg == 0x4002) { period = (period & 0x700) | v; changed = true; }
                else if (reg == 0x4003) { period = (period & 0xFF) | ((v & 7) << 8); changed = true; }
            }
            nsf.writes.clear();
            if (!changed) continue;

            double hz = CPU / (16.0 * (period + 1));
            System.out.printf("%-4d $%02X    %d(%-4s) %s   %2d    %-5d  %8.1f%n",
                    f,
                    (duty << 6) | (constVol ? 0x10 : 0) | vol,
                    duty,
                    switch (duty) { case 0 -> "12.5"; case 1 -> "25"; case 2 -> "50"; default -> "75"; },
                    constVol ? "是" : "否",
                    vol, period, hz);
        }
    }
}
