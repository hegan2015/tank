package audio;

/** 一次性核查：直接给 Apu2A03 写寄存器，验证定时器 → 频率的换算是否正确。 */
public class TmpApu {

    public static void main(String[] args) {
        // 脉冲：duty 50% / 恒定音量 15 / 定时器 253 → 1789772.727/(16*254) = 440.4Hz
        Apu2A03 apu = new Apu2A03();
        apu.write(0x4000, 0xBF);
        apu.write(0x4002, 0xFD);
        apu.write(0x4003, 0x08);
        byte[] pcm = new byte[22050 * 2];
        apu.render(pcm, 0, 22050, SoundSynth.SAMPLE_RATE);
        System.out.printf("pulse timer=253  %.0fHz（期望 440Hz，实测过零）%n", zc(pcm, 500, 8000));

        // 三角：定时器 213 → 1789772.727/(32*214) = 261.4Hz
        Apu2A03 tri = new Apu2A03();
        tri.write(0x4008, 0xFF);
        tri.write(0x400A, 0xD5);
        tri.write(0x400B, 0x08);
        byte[] p2 = new byte[22050 * 2];
        tri.render(p2, 0, 22050, SoundSynth.SAMPLE_RATE);
        System.out.printf("triangle timer=213 %.0fHz（期望 261Hz）%n", zc(p2, 500, 8000));

        // 噪声：只要求有信号、不削波
        Apu2A03 ns = new Apu2A03();
        ns.write(0x400C, 0x3F);
        ns.write(0x400E, 0x04);
        ns.write(0x400F, 0x08);
        byte[] p3 = new byte[22050 * 2];
        ns.render(p3, 0, 22050, SoundSynth.SAMPLE_RATE);
        System.out.printf("noise period=4 peak=%d%n", peak(p3));

        // 复现 sound_BrickRicochet 第一帧的寄存器状态：三角波 timer=339 → 164.5Hz
        Apu2A03 b = new Apu2A03();
        b.write(0x4008, 0x07);
        b.write(0x4009, 0x7F);
        b.write(0x400A, 0x53);          // timer 低
        b.write(0x400B, 0x09);          // timer 高=1 → 339
        b.write(0x400B, 0x09);          // 驱动每帧都会重写，模拟线性计数器重载
        byte[] p4 = new byte[22050 * 4];
        b.render(p4, 0, 22050 * 2, SoundSynth.SAMPLE_RATE);
        System.out.printf("triangle timer=339 %.0fHz（期望 164Hz）%n", zc(p4, 200, 4000));

        // 复现 sound_Shoot 首帧：脉冲 timer=95（占空比 50%，音量 15）
        Apu2A03 s = new Apu2A03();
        s.write(0x4000, 0x8F);
        s.write(0x4002, 0x5F);          // timer 低=95
        s.write(0x4003, 0x10);          // 高=0
        s.write(0x4001, 0x82);
        byte[] p5 = new byte[22050 * 2];
        s.render(p5, 0, 22050, SoundSynth.SAMPLE_RATE);
        System.out.printf("pulse timer=95   %.0fHz（期望 1165Hz，前 6ms）%n",
                zc(p5, 100, (int) (SoundSynth.SAMPLE_RATE * 0.006)));
    }

    static double zc(byte[] pcm, int from, int to) {
        int cross = 0, prev = 0;
        for (int i = from; i < to; i++) {
            int v = (short) ((pcm[i * 2] & 0xFF) | (pcm[i * 2 + 1] << 8));
            if ((v >= 0) != (prev >= 0)) cross++;
            prev = v;
        }
        return cross / 2.0 / ((to - from) / (double) SoundSynth.SAMPLE_RATE);
    }

    static int peak(byte[] pcm) {
        int p = 0;
        for (int i = 0; i < pcm.length / 2; i++) {
            p = Math.max(p, Math.abs((short) ((pcm[i * 2] & 0xFF) | (pcm[i * 2 + 1] << 8))));
        }
        return p;
    }
}
