package audio;

import java.util.LinkedHashSet;
import java.util.Set;

import model.GameEvent;

/**
 * 只读探针：验证合成音是否真的具备 2A03 硬件特征，而不是"名字叫 2A03"。
 *
 * <p>三项要验的东西：
 * <ul>
 *   <li><b>占空比</b>：pulse 输出里高电平样本占比应贴近 12.5/25/50/75%，偏差大
 *       说明占空比表没生效；</li>
 *   <li><b>音量台阶</b>：包络应只有有限个离散幅度级（≤16），若出现大量不同幅度
 *       说明用了连续曲线（旧的 Math.exp 就是这样）；</li>
 *   <li><b>LFSR 周期</b>：15 位 LFSR 长模式周期 32767、短模式 93，实测应吻合。</li>
 * </ul>
 */
public final class ApuProbe {

    public static void main(String[] args) {
        System.out.println("== 占空比实测（pulse 通道）=");
        int[] duties = {SoundSynth.DUTY_12, SoundSynth.DUTY_25,
                SoundSynth.DUTY_50, SoundSynth.DUTY_75};
        double[] expect = {12.5, 25, 50, 75};
        for (int i = 0; i < duties.length; i++) {
            // 用固定频率、满音量、时长取整周期数，避免包络与淡入淡出干扰
            SoundSynth.Clip c = SoundSynth.pulseByPeriod(0.1, duties[i], 253, 253, 15);
            double high = highRatio(c.pcm(), 2);
            System.out.printf("  duty=%5.1f%%  实测高电平占比=%5.1f%%  偏差=%4.1f%%%n",
                    expect[i], high, Math.abs(high - expect[i]));
        }

        System.out.println();
        System.out.println("== 音量台阶数（应为有限离散级，而非连续曲线）=");
        System.out.println("   全段含首尾淡入淡出；中段跳过 3ms 边缘，只看包络主体");
        for (GameEvent e : GameEvent.values()) {
            SoundSynth.Clip c = SoundSynth.forEvent(e);
            Set<Integer> all = new LinkedHashSet<>();
            Set<Integer> mid = new LinkedHashSet<>();
            int skip = (int) (0.003 * SoundSynth.SAMPLE_RATE);
            for (int i = 0; i < c.frames(); i++) {
                int lv = Math.abs(sampleAt(c.pcm(), i)) * 100 / 32768;
                all.add(lv);
                if (i >= skip && i < c.frames() - skip) mid.add(lv);
            }
            System.out.printf("  %-15s 全段=%3d  中段=%3d%n", e, all.size(), mid.size());
        }

        System.out.println();
        System.out.println("== LFSR 周期实测 ==");
        for (boolean shortMode : new boolean[]{false, true}) {
            int lfsr = 1;
            int start = lfsr;
            int steps = 0;
            do {
                lfsr = SoundSynth.stepLfsr(lfsr, shortMode);
                steps++;
                if (steps > 100000) break;
            } while (lfsr != start);
            System.out.printf("  %s模式 周期=%d  (理论 %d)%n",
                    shortMode ? "短" : "长", steps, shortMode ? 93 : 32767);
        }

        System.out.println();
        System.out.println("== 音高量化（11 位定时器）=");
        for (double hz : new double[]{110, 440, 880, 1760}) {
            int p = SoundSynth.periodOf(hz);
            System.out.printf("  目标 %7.1fHz → period=%4d → 实际 %7.2fHz (误差 %+.2f%%)%n",
                    hz, p, SoundSynth.hzOf(p), (SoundSynth.hzOf(p) - hz) / hz * 100);
        }
    }

    /** 统计 pcm 中高于静默阈值的样本占比。 */
    private static double highRatio(byte[] pcm, double skipEdgeMs) {
        int frames = pcm.length / 2;
        int skip = (int) (skipEdgeMs / 1000 * SoundSynth.SAMPLE_RATE);
        int high = 0, total = 0;
        for (int i = skip; i < frames - skip; i++) {
            if (sampleAt(pcm, i) > 0) high++;
            total++;
        }
        return total == 0 ? 0 : high * 100.0 / total;
    }

    private static short sampleAt(byte[] pcm, int frame) {
        int i = frame * 2;
        return (short) ((pcm[i] & 0xFF) | (pcm[i + 1] << 8));
    }
}
