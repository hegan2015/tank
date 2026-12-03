package audio;

import model.GameEvent;

/**
 * 音效合成：按 NES 2A03 APU 的<b>硬件行为</b>合成 PCM，不依赖任何音频素材。
 *
 * <p>为什么改成按硬件规格合成：原先是 {@code sin>0} 的 50% 方波 + 平滑指数衰减 +
 * {@link java.util.Random} 白噪，听感偏"电子琴"，与原版 FC 音色差距大。2A03 的
 * 特征恰恰在它的<b>限制</b>上——下面三项是听感差距的主要来源：
 * <ul>
 *   <li><b>占空比</b>：pulse 通道只有 12.5/25/50/75% 四档，窄占空比带来原版那种
 *       "尖细"的枪声（旧代码恒为 50%）；</li>
 *   <li><b>4 位音量包络</b>：音量只有 0~15 共 16 级，且在帧序列器上<b>阶梯式</b>
 *       衰减（240Hz 四分帧）。所以 FC 音效的尾巴是"咯噔咯噔"掉音量，不是丝滑的
 *       {@code exp()} 曲线；</li>
 *   <li><b>15 位 LFSR 噪声</b>：噪声不是白噪，是线性反馈移位寄存器，长/短两种抽头。
 *       短模式（tap 6）有明显金属感，正适合"打钢"。</li>
 * </ul>
 *
 * <p><b>关于"复刻"的边界</b>：本类的<b>合成引擎</b>遵循 2A03 公开硬件规格
 * （CPU 时钟 1789772.727Hz、{@code f = CPU/(16*(period+1))}、占空比表、LFSR
 * 抽头、噪声周期表），但<b>每个事件的参量表是"风格重建"</b>——没有从原版 ROM/NSF
 * 提取的周期序列。经取证，NESdev 与 ROM 反汇编数据在当前网络条件下不可达，
 * 故不宣称比特级一致，只保证"用对了硬件机制、参数落在原版同类的取值区间"。
 *
 * <p>本类<b>只做计算</b>，不碰音频设备——设备在 {@link SoundPlayer} 里开，
 * 这样 UiSelfTest 能在无声卡环境断言波形本身。
 */
public final class SoundSynth {

    /** 输出采样率，与 {@link AudioLoader} 音效线共用。 */
    public static final float SAMPLE_RATE = 22050f;

    /** NTSC 2A03 CPU 时钟。pulse 与噪声的定时器都由它分频。 */
    public static final double CPU_HZ = 1789772.7272727;

    /** 硬件音量包络的步进率：帧序列器四分帧 = 240Hz。 */
    public static final double ENVELOPE_HZ = 240.0;

    /** 4 位音量上限。 */
    public static final int MAX_VOLUME = 15;

    /** 占空比档位（对应 {@link #DUTY} 下标）。 */
    public static final int DUTY_12 = 0;
    public static final int DUTY_25 = 1;
    public static final int DUTY_50 = 2;
    public static final int DUTY_75 = 3;

    /** 四种占空比的 8 步波形表（2A03 硬件序列）。包内共享给 {@link Apu2A03}。 */
    static final int[][] DUTY = {
            {0, 1, 0, 0, 0, 0, 0, 0}, // 12.5%
            {0, 1, 1, 0, 0, 0, 0, 0}, // 25%
            {0, 1, 1, 1, 1, 0, 0, 0}, // 50%
            {1, 0, 0, 1, 1, 1, 1, 1}, // 75%
    };

    /** NTSC 噪声通道 16 档定时器周期（单位：CPU 周期）。 */
    static final int[] NOISE_PERIOD = {4, 8, 16, 32, 64, 96, 128, 160,
            202, 254, 380, 508, 762, 1016, 2034, 4068};

    private SoundSynth() {}

    /** 一段音效的波形描述。 */
    public record Clip(byte[] pcm, float sampleRate) {
        public int frames() { return pcm.length / 2; }
        public double seconds() { return frames() / (double) sampleRate; }
    }

    /**
     * 按事件合成波形。返回 {@code null} 表示该事件不发声。
     *
     * <p>时长分两档：短音效（射击/命中/爆炸）压到 0.5s 以内，避免连发时互相盖住；
     * 关卡开始/通关是 jingle（原版本来就长），放到 1s 左右。
     */
    public static Clip forEvent(GameEvent e) {
        return switch (e) {
            // 射击：窄脉冲急下滑。12.5% 占空比是 FC 枪声"尖细"的来源。
            case FIRE -> pulse(0.06, DUTY_12, 880, 520, 11);
            // 打砖：短噪声，中低档，闷响
            case HIT_BRICK -> noise(0.045, 5, 9, 9, false);
            // 打钢：短模式 LFSR 的高频，金属脆响
            case HIT_STEEL -> noise(0.05, 2, 5, 8, true);
            // 爆炸：噪声周期由高到低（频率下坠），音量满档长衰减
            case EXPLODE -> noise(0.32, 6, 13, 15, false);
            // 拾取：三音上行短琶音
            case PICKUP -> arpeggio(new double[]{660, 880, 1100}, 0.055, DUTY_25, 9);
            // 关卡开始：上行号角（原版 jingle 的形态）
            case STAGE_START -> arpeggio(new double[]{392, 523, 659, 784, 659, 784},
                    0.12, DUTY_25, 12);
            // 通关：上行六音胜利曲
            case STAGE_CLEAR -> arpeggio(new double[]{523, 659, 784, 1047, 784, 1047},
                    0.16, DUTY_25, 12);
            // 基地被毁：最长、最低的噪声，强调"完了"
            case BASE_DESTROYED -> noise(0.55, 7, 14, 15, false);
            // 玩家阵亡：方波大幅下滑，经典"掉下去"的听感
            case PLAYER_DIED -> pulse(0.42, DUTY_50, 620, 90, 13);
            // 奖命：快速上行琶音，比拾取更高更亮
            case EXTRA_LIFE -> arpeggio(new double[]{880, 1109, 1319, 1760},
                    0.06, DUTY_25, 10);
            // 游戏结束：下行三音，比掉命更沉更慢
            case GAME_OVER -> arpeggio(new double[]{392, 311, 262, 196},
                    0.18, DUTY_50, 12);
            // 暂停：两声短促低脉冲
            case PAUSE -> arpeggio(new double[]{660, 660}, 0.07, DUTY_50, 8);
            // 道具出现：明亮上行三音，和 PICKUP 区分（更高更快）
            case POWERUP_APPEAR -> arpeggio(new double[]{1047, 1319, 1568},
                    0.05, DUTY_12, 10);
            // 冰面打滑：短噪声下滑，模拟摩擦
            case ICE_SLIDE -> noise(0.12, 8, 12, 6, false);
            // 装甲弹开：极短高频金属点，比 HIT_STEEL 更细
            case ARMOUR_RICOCHET -> noise(0.035, 1, 3, 6, true);
        };
    }

    // ------------------------------------------------------------ 硬件原语

    /** 把频率换算成 2A03 的 11 位 pulse 定时器周期。 */
    static int periodOf(double hz) {
        if (hz <= 0) return 2047;
        long p = Math.round(CPU_HZ / (16.0 * hz)) - 1;
        return (int) Math.max(0, Math.min(2047, p));
    }

    /** 定时器周期换算回输出频率，供自测校验音高。 */
    static double hzOf(int period) {
        return CPU_HZ / (16.0 * (period + 1));
    }

    /**
     * 合成一段 2A03 pulse 通道波形。
     *
     * @param seconds   时长
     * @param duty      占空比档位（{@link #DUTY_12} 等）
     * @param hzFrom    起始频率，按 11 位定时器量化
     * @param hzTo      结束频率（线性扫频）
     * @param volume    起始音量（0~15，硬件 4 位）
     */
    static Clip pulse(double seconds, int duty, double hzFrom, double hzTo, int volume) {
        return pulseByPeriod(seconds, duty, periodOf(hzFrom), periodOf(hzTo), volume);
    }

    /** 同上，但直接给定时器周期，便于按硬件数值微调。 */
    static Clip pulseByPeriod(double seconds, int duty, int periodFrom, int periodTo,
                              int volume) {
        int frames = Math.max(1, (int) Math.round(seconds * SAMPLE_RATE));
        int[] table = DUTY[duty & 3];
        int vol = clampVolume(volume);
        byte[] pcm = new byte[frames * 2];
        double phase = 0;

        for (int i = 0; i < frames; i++) {
            double u = frames == 1 ? 0 : i / (double) (frames - 1);
            int period = (int) Math.round(periodFrom + (periodTo - periodFrom) * u);
            period = Math.max(0, Math.min(2047, period));

            int idx = ((int) (phase * 8)) & 7;
            double level = table[idx] != 0 ? 1.0 : -1.0;
            double env = envelopeAt(i, seconds, vol) * clickFade(i, frames, seconds);
            writeSample(pcm, i, level * env);
            phase += hzOf(period) / SAMPLE_RATE;
            phase -= Math.floor(phase);
        }
        return new Clip(pcm, SAMPLE_RATE);
    }

    /**
     * 合成一段 2A03 噪声通道波形。
     *
     * @param periodFrom 起始噪声周期档位（0~15，越大越低沉）
     * @param periodTo   结束档位（线性过渡，做出"下坠"感）
     * @param shortMode  {@code true} 用短模式（LFSR 抽头 6），金属感更强
     */
    static Clip noise(double seconds, int periodFrom, int periodTo, int volume,
                      boolean shortMode) {
        int frames = Math.max(1, (int) Math.round(seconds * SAMPLE_RATE));
        int vol = clampVolume(volume);
        byte[] pcm = new byte[frames * 2];
        int lfsr = 1; // 15 位，上电值；不能取 0
        double acc = 0;

        // 预热：让 LFSR 先跑若干步，避免起始几十个样本全是同一电平
        for (int i = 0; i < 64; i++) lfsr = stepLfsr(lfsr, shortMode);

        for (int i = 0; i < frames; i++) {
            double u = frames == 1 ? 0 : i / (double) (frames - 1);
            int idx = (int) Math.round(periodFrom + (periodTo - periodFrom) * u);
            idx = Math.max(0, Math.min(15, idx));
            double clockHz = CPU_HZ / NOISE_PERIOD[idx];

            acc += clockHz / SAMPLE_RATE;
            while (acc >= 1.0) {
                lfsr = stepLfsr(lfsr, shortMode);
                acc -= 1.0;
            }
            double level = (lfsr & 1) != 0 ? 1.0 : -1.0;
            double env = envelopeAt(i, seconds, vol) * clickFade(i, frames, seconds);
            writeSample(pcm, i, level * env);
        }
        return new Clip(pcm, SAMPLE_RATE);
    }

    /** 依次拼接若干音高，构成琶音/jingle。 */
    static Clip arpeggio(double[] hz, double noteSeconds, int duty, int volume) {
        Clip[] parts = new Clip[hz.length];
        for (int i = 0; i < hz.length; i++) {
            int p = periodOf(hz[i]);
            parts[i] = pulseByPeriod(noteSeconds, duty, p, p, volume);
        }
        return concat(parts);
    }

    /** 按样本拼接多段波形。 */
    static Clip concat(Clip... parts) {
        int total = 0;
        for (Clip c : parts) total += c.pcm().length;
        byte[] pcm = new byte[total];
        int off = 0;
        for (Clip c : parts) {
            System.arraycopy(c.pcm(), 0, pcm, off, c.pcm().length);
            off += c.pcm().length;
        }
        return new Clip(pcm, SAMPLE_RATE);
    }

    /**
     * 供自测调用：合成一段方波。
     *
     * <p>公开它而不是让测试反射访问私有原语，是为了让"首尾淡入淡出
     * 不产生爆音"这条断言能直接用真实波形验证。
     */
    public static Clip square(double seconds, double f0, double f1, double gain) {
        int vol = (int) Math.round(Math.max(0, Math.min(1, gain)) * MAX_VOLUME);
        return pulseByPeriod(seconds, DUTY_50, periodOf(f0), periodOf(f1), vol);
    }

    // ------------------------------------------------------------ 内部工具

    /**
     * 2A03 的 15 位 LFSR 移位一步。
     *
     * <p>长模式抽头 bit0^bit1，短模式抽头 bit0^bit6——后者周期短得多，
     * 听感偏"金属哨音"，这是打钢音效的关键。
     */
    static int stepLfsr(int lfsr, boolean shortMode) {
        int tap = shortMode ? 6 : 1;
        int feedback = (lfsr ^ (lfsr >> tap)) & 1;
        return ((lfsr >> 1) | (feedback << 14)) & 0x7FFF;
    }

    /**
     * 4 位硬件音量包络：音量按四分帧（240Hz）阶梯递减，不是连续曲线。
     *
     * <p>每一级持续 {@code seconds*240/volume} 个步进，音量越少衰减越快，
     * 与原版"尾巴掉得干脆"的听感一致。
     *
     * @return 归一化到 0~1 的幅度系数
     */
    static double envelopeAt(int sampleIndex, double seconds, int volume) {
        if (volume <= 0) return 0;
        double t = sampleIndex / (double) SAMPLE_RATE;
        double steps = t * ENVELOPE_HZ;
        double perLevel = Math.max(1.0, seconds * ENVELOPE_HZ / volume);
        int level = volume - (int) (steps / perLevel);
        if (level < 0) level = 0;
        return level / (double) volume;
    }

    /** 首尾 2ms 淡入淡出，压掉缓冲区边界的直流跳变（否则有"咔哒"声）。 */
    private static double clickFade(int i, int frames, double seconds) {
        double edge = Math.min(0.5, 0.002 / Math.max(1e-6, seconds));
        double u = frames == 1 ? 0 : i / (double) (frames - 1);
        if (u < edge) return u / edge;
        if (u > 1 - edge) return (1 - u) / edge;
        return 1;
    }

    private static int clampVolume(int v) {
        return Math.max(0, Math.min(MAX_VOLUME, v));
    }

    /** 写 16bit 小端样本；0.42 系数给合成音留出余量，避免叠加时削波。 */
    private static void writeSample(byte[] pcm, int i, double normalized) {
        short v = (short) Math.round(normalized * 0.42 * Short.MAX_VALUE);
        pcm[i * 2] = (byte) (v & 0xFF);
        pcm[i * 2 + 1] = (byte) ((v >> 8) & 0xFF);
    }
}
