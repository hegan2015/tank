package audio;

/**
 * 2A03 APU 的寄存器级实现：只认 $4000-$400F 的写入，不认"音效语义"。
 *
 * <p>为什么需要它：原版音效驱动（见 {@link SoundRom}）每帧把 4 个通道的寄存器
 * 原样写一遍，音色完全由这些字节决定——占空比、4 位包络、扫频、15 位 LFSR 噪声、
 * 三角波线性计数器。要"移植原版而不是模仿原版"，就必须把这些硬件行为跑起来，
 * 而不是对每个事件手调一条包络曲线（{@link SoundSynth} 走的是后者）。
 *
 * <h2>实现范围</h2>
 * <ul>
 *   <li>pulse1/pulse2：占空比、11 位定时器、四分帧包络（恒定音量/硬件衰减）、
 *       半帧扫频（含 pulse1 的补码减法差异）、长度计数器；</li>
 *   <li>triangle：32 步波形、11 位定时器、四分帧线性计数器、长度计数器；</li>
 *   <li>noise：4 位 LFSR、长短两种抽头、16 档周期、包络、长度计数器；</li>
 *   <li>$4015 的通道使能位。</li>
 * </ul>
 *
 * <h2>三处与原版硬件的已知偏差</h2>
 * <ol>
 *   <li><b>不模拟 $4015 的"重启包络"副作用</b>：原版只在 {@code Sound_Stop} 里写一次
 *       $4015=$0F（{@code bc.asm:7317}），逐帧驱动里从不写。若严格按硬件语义，
 *       包络自那次写入后只衰减一次、永不重启，多数包络型音效会只响一小段就静音。
 *       原版实际可闻，说明重启另有来源（不在本反汇编片段内）。这里的做法是：
 *       包络重启由驱动在解析到音符时显式触发（{@link #retrigger()}），保留
 *       "逐音符衰减"的听感。</li>
 *   <li><b>长度计数器只用于收尾</b>：驱动每帧都重写 $4003/$400B/$400F，长度计数器
 *       因此被反复重载；音效结束时驱动停止写入，长度计数器自然数完，这就是原版
 *       音尾的"余音"来源（NSF 渲染的时长普遍长于字节码时长，正是这个原因）。</li>
 *   <li><b>混音是线性的</b>：真实 2A03 用非线性 DAC 混音。这里改为按通道加权线性
 *       求和 + 一阶高通（模拟输出耦合电容，同时消掉窄占空比带来的直流偏移），
 *       音高/节奏/包络/噪声纹理不受影响，只影响几路齐奏时的相对响度。</li>
 * </ol>
 */
final class Apu2A03 {

    /** 帧序列器四分帧节拍：包络与三角波线性计数器。 */
    static final double QUARTER_HZ = 240.0;

    /** 半帧节拍：长度计数器与扫频单元。 */
    static final double HALF_HZ = 120.0;

    /** 2A03 长度计数器装载表（32 档）。 */
    private static final int[] LENGTH = {10, 254, 20, 2, 40, 4, 80, 6, 160, 8, 60, 10,
            14, 12, 26, 14, 12, 16, 24, 18, 16, 20, 30, 22, 16, 24, 32, 26, 16, 22, 26, 30};

    /** 三角波 32 步序列（15..0, 0..15）。 */
    private static final int[] TRIANGLE = {15, 14, 13, 12, 11, 10, 9, 8, 7, 6, 5, 4, 3, 2, 1, 0,
            0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15};

    /**
     * 各通道混音权重：取自 NESdev 对 2A03 非线性 DAC 的线性近似
     * （pulse1/pulse2 0.00752、triangle 0.00894、noise 0.00494，归一化到 pulse=1）。
     *
     * <p>三角波权重<b>高于</b>脉冲波：它在硬件上没有音量控制、恒为满幅，
     * 所以原版里三角波声部（例如打砖的三音）听感并不比枪声弱。
     */
    private static final double[] WEIGHT = {1.0, 1.0, 1.19, 0.657};

    /** 总增益：四路满幅齐奏（1+1+1.19+0.657=3.85）叠加输出电容瞬态也不削波。 */
    private static final double MASTER = 0.24;

    /** 输出高通系数（约 50Hz，等效 NES 输出耦合电容）。 */
    private static final double HP = 0.985;

    private final Chan[] chan = {new Chan(0), new Chan(1), new Chan(2), new Chan(3)};
    private int enables = 0x0F;
    private double quarterAcc;
    private double halfAcc;
    private double hpIn;
    private double hpOut;

    Apu2A03() {}

    // ================================================================ 寄存器

    /** 写一个 APU 寄存器：{@code $4000-$400F} 或 {@code $4015}。 */
    void write(int addr, int value) {
        int v = value & 0xFF;
        if (addr == 0x4015) {
            enables = v & 0x0F;
            for (int i = 0; i < 4; i++) {
                if ((enables & (1 << i)) == 0) chan[i].length = 0;
            }
            return;
        }
        if (addr < 0x4000 || addr > 0x400F) return;
        Chan c = chan[(addr - 0x4000) >> 2];
        switch (addr & 3) {
            case 0 -> control(c, v);
            case 1 -> second(c, v);
            case 2 -> low(c, v);
            default -> high(c, v);
        }
    }

    /** 音符触发：包络重新从 15 起步，周期相位归零。 */
    void retrigger(int channel) {
        Chan c = chan[channel];
        if (c.kind == 3) c.envStart = true;
        else if (c.kind == 2) c.linReloadFlag = true;
        else {
            c.envStart = true;
            c.phase = 0;
        }
    }

    private static void control(Chan c, int v) {
        switch (c.kind) {
            case 2 -> {                        // $4008 三角波线性计数器
                c.linCtl = v;
                c.linReload = v & 0x7F;
            }
            default -> {                       // $4000/$4004/$400C
                c.duty = (v >> 6) & 3;
                c.halt = (v & 0x20) != 0;
                c.constant = (v & 0x10) != 0;
                c.vol = v & 0x0F;
                c.volPeriod = v & 0x0F;
            }
        }
    }

    private static void second(Chan c, int v) {
        if (c.kind == 0 || c.kind == 1) {       // $4001/$4005 扫频单元
            c.sweepOn = (v & 0x80) != 0;
            c.sweepPeriod = (v >> 4) & 7;
            c.sweepNegate = (v & 0x08) != 0;
            c.sweepShift = v & 7;
            c.sweepDiv = c.sweepPeriod;
        } else if (c.kind == 3) {               // $400D 噪声模式
            c.noiseMode = (v >> 7) & 1;
        }
    }

    private static void low(Chan c, int v) {
        if (c.kind == 3) c.noisePeriod = v & 0x0F;      // $400E 噪声周期档
        else c.timer = (c.timer & 0x700) | v;           // $4002/$4006/$400A
    }

    private static void high(Chan c, int v) {
        c.length = LENGTH[(v >> 3) & 0x1F];
        if (c.kind != 3) c.timer = (c.timer & 0xFF) | ((v & 0x07) << 8);
        if (c.kind == 2) c.linReloadFlag = true;
        // 注意：这里不重启包络。真机上只有写 $4015 才会重启包络，写 $4003 只重置
        // 占空比序列器；驱动每帧都重写 $4003，若在此重启包络，音量会永远停在 15，
        // 原版那种"一次衰减到底"的尾音就没了。包络重启交给 retrigger()（解析到音符
        // 时触发），见类注释里关于 $4015 的已知偏差说明。
        if (c.kind < 2) c.phase = 0;
    }

    private static int volume(Chan c) {
        if (c.kind == 2) return c.linCounter > 0 ? 15 : 0;
        return c.constant ? c.vol : c.envVol;
    }

    // ================================================================ 时钟

    private void quarter() {
        for (Chan c : chan) {
            if (c.kind == 2) {
                if (c.linReloadFlag) c.linCounter = c.linReload;
                else if (c.linCounter > 0) c.linCounter--;
                if ((c.linCtl & 0x80) == 0) c.linReloadFlag = false;
            } else {
                envelope(c);
            }
        }
    }

    private void half() {
        for (Chan c : chan) {
            if (!c.halt && c.length > 0) c.length--;
            if (c.kind < 2) sweep(c);
        }
    }

    private static void envelope(Chan c) {
        if (c.envStart) {
            c.envStart = false;
            c.envVol = 15;
            c.envDiv = c.volPeriod;
        } else if (c.envDiv == 0) {
            c.envDiv = c.volPeriod;
            if (c.envVol > 0) c.envVol--;
            else if (c.halt) c.envVol = 15;
        } else {
            c.envDiv--;
        }
    }

    private static void sweep(Chan c) {
        if (c.sweepDiv == 0) {
            if (c.sweepOn && c.sweepShift > 0 && c.timer >= 8) {
                int delta = c.timer >> c.sweepShift;
                int target = c.sweepNegate
                        ? c.timer - delta - (c.kind == 0 ? 1 : 0)   // pulse1 用补码减法
                        : c.timer + delta;
                if (target >= 0 && target <= 0x7FF) c.timer = target;
            }
            c.sweepDiv = c.sweepPeriod;
        } else {
            c.sweepDiv--;
        }
    }

    // ================================================================ 渲染

    /** 生成 {@code samples} 个 16 位小端单声道采样，追加写到 {@code out[off..]}。 */
    void render(byte[] out, int off, int samples, float sampleRate) {
        double quarterStep = QUARTER_HZ / sampleRate;
        double halfStep = HALF_HZ / sampleRate;
        for (int i = 0; i < samples; i++) {
            quarterAcc += quarterStep;
            if (quarterAcc >= 1.0) {
                quarterAcc -= 1.0;
                quarter();
            }
            halfAcc += halfStep;
            if (halfAcc >= 1.0) {
                halfAcc -= 1.0;
                half();
            }
            for (Chan c : chan) advance(c, sampleRate);
            double mix = 0;
            for (int k = 0; k < 4; k++) mix += WEIGHT[k] * level(chan[k]);
            double y = mix - hpIn + HP * hpOut;   // 一阶高通
            hpIn = mix;
            hpOut = y;
            double v = y * MASTER;
            if (v > 1.0) v = 1.0;
            else if (v < -1.0) v = -1.0;
            short s = (short) Math.round(v * 32767);
            int p = off + i * 2;
            out[p] = (byte) (s & 0xFF);
            out[p + 1] = (byte) ((s >> 8) & 0xFF);
        }
    }

    private static void advance(Chan c, float sr) {
        switch (c.kind) {
            case 0, 1 -> {
                c.phase += SoundSynth.CPU_HZ / (16.0 * (c.timer + 1)) / sr;
                c.phase -= Math.floor(c.phase);
            }
            case 2 -> {
                c.phase += SoundSynth.CPU_HZ / (32.0 * (c.timer + 1)) / sr;
                c.phase -= Math.floor(c.phase);
            }
            default -> {
                c.acc += SoundSynth.CPU_HZ / SoundSynth.NOISE_PERIOD[c.noisePeriod] / sr;
                if (c.acc >= 1.0) {
                    c.acc -= Math.floor(c.acc);
                    stepLfsr(c);
                }
            }
        }
    }

    private static void stepLfsr(Chan c) {
        int feedback = (c.lfsr & 1) ^ ((c.lfsr >> (c.noiseMode != 0 ? 6 : 1)) & 1);
        c.lfsr = (c.lfsr >> 1) | (feedback << 14);
    }

    /** 该通道此刻的输出电平，范围约 -1..1。 */
    private static double level(Chan c) {
        if (c.length <= 0) return 0;
        int vol = volume(c);
        if (vol <= 0) return 0;
        switch (c.kind) {
            case 0, 1 -> {
                if (c.timer < 8 || sweepMuted(c)) return 0;
                int step = (int) (c.phase * 8) & 7;
                double bit = SoundSynth.DUTY[c.duty][step] != 0 ? 1.0 : -1.0;
                return bit * vol / 15.0;
            }
            case 2 -> {
                if (c.timer < 2) return 0;
                int step = (int) (c.phase * 32) & 31;
                return (TRIANGLE[step] - 7.5) / 7.5;
            }
            default -> {
                double bit = (c.lfsr & 1) != 0 ? -1.0 : 1.0;
                return bit * vol / 15.0;
            }
        }
    }

    private static boolean sweepMuted(Chan c) {
        int delta = c.timer >> c.sweepShift;
        int target = c.sweepNegate ? c.timer - delta : c.timer + delta;
        return target > 0x7FF;
    }

    /** 单通道寄存器状态 + 发生器状态。 */
    private static final class Chan {
        final int kind;          // 0/1 pulse，2 triangle，3 noise
        int duty;
        int timer;
        int length;
        int vol;
        int volPeriod;
        int envVol = 15;
        int envDiv;
        boolean envStart;
        boolean halt;
        boolean constant;
        boolean sweepOn;
        boolean sweepNegate;
        int sweepPeriod;
        int sweepShift;
        int sweepDiv;
        int linCtl;
        int linReload;
        int linCounter;
        boolean linReloadFlag;
        int noisePeriod;
        int noiseMode;
        int lfsr = 1;
        double phase;
        double acc;

        Chan(int kind) {
            this.kind = kind;
        }
    }
}
