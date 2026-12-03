package audio;

/** 一次性核查：逐 4ms 打印 Shoot 的瞬时音高，确认扫频方向与幅度符合 ROM 数据。 */
public class TmpSweep {
    public static void main(String[] args) {
        SoundSynth.Clip c = SoundRom.forEvent(model.GameEvent.FIRE);
        int win = (int) (SoundSynth.SAMPLE_RATE * 0.004);
        double prev = 0;
        for (int start = 0; start + win <= c.frames(); start += win) {
            double hz = zc(c, start, start + win);
            System.out.printf("t=%5.1fms  %6.0fHz  过零/窗=%d%n",
                    start * 1000.0 / SoundSynth.SAMPLE_RATE, hz, (int) Math.round(hz * 0.004 * 2));
            prev = hz;
        }
        System.out.printf("末窗 %.0fHz%n", prev);
    }

    static double zc(SoundSynth.Clip c, int from, int to) {
        int cross = 0, prev = 0;
        byte[] p = c.pcm();
        for (int i = from; i < to; i++) {
            int v = (short) ((p[i * 2] & 0xFF) | (p[i * 2 + 1] << 8));
            if ((v >= 0) != (prev >= 0)) cross++;
            prev = v;
        }
        return cross / 2.0 / ((to - from) / (double) c.sampleRate());
    }
}
