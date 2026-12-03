import audio.SoundRom;
import audio.SoundSynth;
import model.GameEvent;

/** 一次性核查：把每个事件的波形换算成"可量化特征"，人工核对音高/响度是否合乎 ROM 数据。 */
public class TmpAudio {
    public static void main(String[] a) {
        for (GameEvent e : GameEvent.values()) {
            SoundSynth.Clip c = SoundRom.forEvent(e);
            if (c == null) { System.out.println(e + " 无声"); continue; }
            System.out.printf("%-16s %6.3fs peak=%5d rms=%5d zc=%6.0fHz%n",
                    e, c.seconds(), peak(c), rms(c), zeroCrossHz(c, 0, Math.min(c.frames(),
                            (int) (SoundSynth.SAMPLE_RATE * 0.03))));
        }
        // 单条流：Shoot 的定时器周期 95 → 1789772.727/(16*96) = 1165Hz
        SoundSynth.Clip shoot = SoundRom.forEvent(GameEvent.FIRE);
        System.out.printf("%nShoot 前 30ms 过零率 %.0f Hz（期望 1165Hz）%n",
                zeroCrossHz(shoot, 0, (int) (SoundSynth.SAMPLE_RATE * 0.03)));
    }

    static int peak(SoundSynth.Clip c) {
        int p = 0;
        for (int i = 0; i < c.frames(); i++) p = Math.max(p, Math.abs(s(c, i)));
        return p;
    }

    static int rms(SoundSynth.Clip c) {
        double s = 0;
        for (int i = 0; i < c.frames(); i++) s += Math.pow(s(c, i), 2);
        return (int) Math.sqrt(s / Math.max(1, c.frames()));
    }

    static double zeroCrossHz(SoundSynth.Clip c, int from, int to) {
        int cross = 0, prev = 0;
        for (int i = from; i < to; i++) {
            int v = s(c, i);
            if ((v >= 0) != (prev >= 0)) cross++;
            prev = v;
        }
        return cross / 2.0 / ((to - from) / (double) c.sampleRate());
    }

    static int s(SoundSynth.Clip c, int i) {
        byte[] p = c.pcm();
        return (short) ((p[i * 2] & 0xFF) | (p[i * 2 + 1] << 8));
    }
}
