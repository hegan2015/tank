package audio;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import model.GameEvent;

/**
 * 原版音效驱动的 Java 移植：28 条字节流 + {@code Play_Sound} 的解释器 + 2A03 渲染。
 *
 * <p>依据全是 ROM 反汇编（{@code probe/disasm/sound_engine_and_data.asm}、
 * {@code probe/decoded_sounds.txt}、取证结论见 {@code probe/SOUND_ROM_FINDINGS.md}）：
 *
 * <ul>
 *   <li>每帧调用一次 {@code Play_Sound}（NTSC 60.0988Hz），28 个"槽"并行跑各自的
 *       字节码；槽的 8 字节状态块里 [0]=通道（1..4，被占用后记成 idx+5）、
 *       [1]=$400x、[2]=$400x+1、[3]=$400x+2、[4]=$400x+3、[5]=流内偏移、
 *       [6]=音符时值、[7]=剩余帧数；</li>
 *   <li>{@code LoopCounter0/1/2} 是<b>全局</b>三个计数器（不是每槽一份），
 *       原版靠这点让同一段 jingle 的三个声部互不干扰（Battle1 用 0、Battle2 用 1、
 *       Battle3 用 2）——这里照抄全局语义；</li>
 *   <li>通道按槽序号仲裁：序号小的先占，后来的同通道槽这一帧不写寄存器，
 *       但字节码照常推进；没被任何槽占用的通道写入静音值。</li>
 * </ul>
 *
 * <p>渲染产物是"一个事件 = 一段 PCM"，多声部事件（关卡开始、通关、奖命、基地爆炸）
 * 在同一个驱动实例里跑，因此它们的通道混合关系与原版一致。
 */
public final class SoundRom {

    /** 原版槽数（{@code Sound_NumberOfSlots} 正常值）。 */
    public static final int SLOTS = 28;

    /** 驱动节拍：NTSC 帧率。 */
    static final double FRAME_HZ = 60.0988;

    /** 渲染上限（通关 jingle 约 7.7s，留余量）。 */
    private static final double MAX_SECONDS = 12.0;

    /** 所有槽停播后再录这么多帧，等长度计数器把余音放完。 */
    private static final int TAIL_FRAMES = 14;

    /** 音符周期表（{@code Frequency_LUT}，11 位值）。 */
    private static final int[] FREQ = {2034, 1920, 1812, 1710, 1603, 1524,
            1438, 1358, 1282, 1210, 1142, 1078};

    /** 原版 28 条音效流，逐字节照抄 ROM。 */
    private static final String[] HEX = {
            "02827F40641B2B3B1C2C3C6C53E8",                                     //  0 Pause
            "01817F40EF681B2B33F00206334353F0020C435304F002125B0C1CF0"           //  1 Battle1
                    + "0218781C681C1C1C781CE8",
            "03107F08781A681AF1030778326832F1030E78426842F103155AF10319"       //  2 Battle2
                    + "0BF1031D78526852F103247852E8",
            "02817F4078516851F20307780A680AF2030E781A681AF2031532F20319"       //  3 Battle3
                    + "42F2031D783A683AF20324783AE8",
            "01A07F40661C3C1C531C3C057254E8",                                   //  4 Life1
            "02907F40623866EA203B533B1B3B531C6A14E8",                           //  5 Life2
            "02807F4063521B3B534A13334B1B3B531C3CE8",                           //  6 BonusTaken
            "041F7F300A624949EA1E4949EA1D4949EA1C4949EA1B4949EA1A49EA1949EA"   //  7 PlayerExplode
                    + "1849E8",
            "021F7F3062000100EA1E0100EA1D01000100EA1C01EA1B00EA1A01EA1900E8", //  8 Unknown1
            "02607F4064523A52035203131BE8",                                     //  9 BonusAppears
            "041F7F400A6251EA1E51EA086A51E8",                                   // 10 EnemyExplode
            "02207F30631A1251311911503018E8",                                   // 11 HQExplode
            "03077F08613A1322E8",                                               // 12 BrickRicochet
            "02D57F00621C1DE8",                                                 // 13 ArmourRicochetWall
            "02407F00613D6245EA1028E8",                                         // 14 ArmourRicochetTank
            "018F82106F2CE8",                                                   // 15 Shoot
            "011F7F286122425A1BE8",                                             // 16 Ice
            "02809448624048F905",                                               // 17 Move（循环）
            "028C944061106418F905",                                             // 18 Engine（循环）
            "02807F186139E8",                                                   // 19 PtsCount1
            "04007F280A6128E8",                                                 // 20 PtsCount2
            "01B87F40EF650C53F00C050C53F00C0B3424F00810EA30B050EA209C54E8",   // 21 RecordPts1
            "02B87F40654333F10C044333F10C0A144BF1080FEA3A3050092931510A2A"     // 22 RecordPts2
                    + "32520B2B33530C2C9CEA202CE8",
            "03007F08A10101EE156A0B0B0BEE226F3365437EEE33536AEE154333536FEE221365237EEE33336AEE1523134A9CEEFF32E8", // 23 RecordPts3
            "01427F40661B0B781B685242321A1A1A781AE8",                           // 24 GameOver1
            "02827F40665252785268322A121A1A1A781AE8",                           // 25 GameOver2
            "03107F08663B33783B681B0B525252527852E8",                           // 26 GameOver3
            "02827F4063531B1C3B3C536A54E8",                                      // 27 BonusPts
    };

    /** 音效名（与 ROM 标签一致，便于对照）。 */
    public static final String[] NAMES = {
            "Pause", "Battle1", "Battle2", "Battle3", "AncillaryLife1", "AncillaryLife2",
            "BonusTaken", "PlayerExplode", "Unknown1", "BonusAppears", "EnemyExplode",
            "HQExplode", "BrickRicochet", "ArmourRicochetWall", "ArmourRicochetTank",
            "Shoot", "Ice", "Move", "Engine", "PtsCount1", "PtsCount2",
            "RecordPts1", "RecordPts2", "RecordPts3", "GameOver1", "GameOver2",
            "GameOver3", "BonusPts"
    };

    private static final byte[][] STREAMS = new byte[SLOTS][];

    static {
        for (int i = 0; i < SLOTS; i++) STREAMS[i] = parse(HEX[i]);
    }

    /** 事件 → 音效槽。多声部事件按原版同时起播多个槽。 */
    private static final Map<GameEvent, int[]> EVENTS = new EnumMap<>(GameEvent.class);

    static {
        EVENTS.put(GameEvent.FIRE, new int[]{15});
        EVENTS.put(GameEvent.HIT_BRICK, new int[]{12});
        EVENTS.put(GameEvent.HIT_STEEL, new int[]{13});
        EVENTS.put(GameEvent.EXPLODE, new int[]{10});
        EVENTS.put(GameEvent.PICKUP, new int[]{6});
        EVENTS.put(GameEvent.STAGE_START, new int[]{1, 2, 3});
        EVENTS.put(GameEvent.BASE_DESTROYED, new int[]{11, 7});
        EVENTS.put(GameEvent.STAGE_CLEAR, new int[]{21, 22, 23});
        EVENTS.put(GameEvent.PLAYER_DIED, new int[]{7});
        EVENTS.put(GameEvent.EXTRA_LIFE, new int[]{4, 5});
        // 原版 Game Over 是三声部 jingle（槽 24/25/26），与开战/通关同样同时起播。
        EVENTS.put(GameEvent.GAME_OVER, new int[]{24, 25, 26});
        EVENTS.put(GameEvent.PAUSE, new int[]{0});              // Pause
        EVENTS.put(GameEvent.POWERUP_APPEAR, new int[]{9});     // BonusAppears
        EVENTS.put(GameEvent.ICE_SLIDE, new int[]{16});         // Ice
        // 打在装甲坦克上没打穿是 ArmourRicochetTank（槽 14）；打在钢墙上是槽 13。
        EVENTS.put(GameEvent.ARMOUR_RICOCHET, new int[]{14});
    }

    private static final Map<GameEvent, SoundSynth.Clip> CACHE = new EnumMap<>(GameEvent.class);

    private SoundRom() {}

    /** 该事件对应的音效槽序号。 */
    public static int[] soundsFor(GameEvent e) {
        int[] ids = EVENTS.get(e);
        return ids == null ? new int[0] : ids.clone();
    }

    /** 按事件渲染波形；{@code null} 表示该事件不发声。渲染结果缓存复用。 */
    public static SoundSynth.Clip forEvent(GameEvent e) {
        int[] ids = EVENTS.get(e);
        if (ids == null) return null;
        synchronized (CACHE) {
            SoundSynth.Clip clip = CACHE.get(e);
            if (clip == null) {
                clip = new Driver(ids).render(MAX_SECONDS);
                CACHE.put(e, clip);
            }
            return clip;
        }
    }

    /**
     * 只跑驱动、不合成音频，返回该音效播完需要的帧数。
     *
     * <p>用来对照取证阶段用同一套语义算出的帧数（{@code probe/sndsim.py}），
     * 是"移植有没有跑偏"最直接的断言点。
     */
    public static int frameCount(int id) {
        Driver d = new Driver(new int[]{id});
        int limit = (int) (MAX_SECONDS * FRAME_HZ);
        for (int f = 0; f < limit; f++) {
            d.frame();
            if (!d.playing()) return f + 1;
        }
        return -1;   // 循环音（Move/Engine）或数据有问题
    }

    public static String name(int id) {
        return NAMES[id];
    }

    private static byte[] parse(String hex) {
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    // ================================================================ 驱动

    /** {@code Play_Sound} 的逐帧解释器 + 2A03。 */
    static final class Driver {
        private final byte[][] block = new byte[SLOTS][8];
        private final byte[][] stream = new byte[SLOTS][];
        private final int[] state = new int[SLOTS];     // 0=停 1=待初始化 2=播放中
        private final boolean[] claimed = new boolean[4];
        private final int[] loop = new int[3];
        private final Apu2A03 apu = new Apu2A03();

        Driver(int... ids) {
            for (int id : ids) {
                stream[id] = STREAMS[id];
                state[id] = 1;
            }
        }

        boolean playing() {
            for (int s : state) if (s != 0) return true;
            return false;
        }

        /** 一帧 = 原版 NMI 里的一次 {@code Play_Sound}。 */
        void frame() {
            writeRegisters();
            readBytecode();
        }

        /** {@code playLoop}：占用通道并写寄存器，未占用的通道静音。 */
        private void writeRegisters() {
            Arrays.fill(claimed, false);
            for (int s = 0; s < SLOTS; s++) {
                if (state[s] == 0) continue;
                byte[] b = block[s];
                int ch = b[0] & 0xFF;
                if (ch == 0) continue;
                if (ch >= 5) {                      // 已转换过：只登记占用，不重写
                    claimed[ch - 5] = true;
                    continue;
                }
                int idx = ch - 1;
                if (claimed[idx]) continue;         // 通道被序号更小的槽占了
                claimed[idx] = true;
                b[0] = (byte) (idx + 5);
                int base = 0x4000 + idx * 4;
                for (int i = 0; i < 4; i++) apu.write(base + i, b[1 + i] & 0xFF);
            }
            for (int i = 0; i < 4; i++) {
                if (claimed[i]) continue;
                // 原版：((i*8) & $10) ^ $10 —— 脉冲/噪声写 $10（恒定音量 0），
                // 三角波写 $00（线性计数器 0），两种写法都能让通道安静。
                apu.write(0x4000 + i * 4, ((i * 8) & 0x10) ^ 0x10);
            }
        }

        /** {@code mainProcessingLoop}：推进每个槽的字节码。 */
        private void readBytecode() {
            for (int s = 0; s < SLOTS; s++) {
                if (state[s] == 0) continue;
                if (state[s] == 1) {
                    state[s] = 2;
                    initSound(s);
                    continue;
                }
                byte[] b = block[s];
                int left = (b[7] & 0xFF) - 1;
                b[7] = (byte) left;
                if (left == 0) commands(s);
            }
        }

        /** {@code initializeNewSound}：读 4（噪声 5）字节头，再进字节码。 */
        private void initSound(int s) {
            byte[] b = block[s];
            b[5] = 0;
            b[0] = next(s);
            b[1] = next(s);
            b[2] = next(s);
            b[4] = next(s);
            if ((b[0] & 0xFF) == 4) b[3] = next(s);
            commands(s);
        }

        /**
         * {@code readNextCommandByte}：读到音符/时值就结束本帧，读到命令就继续。
         * 返回 false 表示本槽停播。
         */
        private void commands(int s) {
            byte[] b = block[s];
            int guard = 0;
            while (guard++ < 512) {
                int v = next(s) & 0xFF;
                if (v >= 0xE8) {
                    if (!command(s, v - 0xE8)) return;
                    continue;
                }
                if (v == 0x60) {            // 同音重触发：不动音高
                    b[7] = b[6];
                    return;
                }
                if (v > 0x60) {             // 时值：只记下来；音符紧跟其后，同帧继续读
                    b[6] = (byte) (v - 0x60);
                    continue;
                }
                note(s, v);
                return;
            }
        }

        /** 音符：查表得 11 位周期，并按原版写法回写 [3][4] 与"通道待重写"标记。 */
        private void note(int s, int pitch) {
            byte[] b = block[s];
            int idx = (pitch & 0xF8) >> 3;
            int period = FREQ[Math.min(idx, FREQ.length - 1)] >> (pitch & 7);
            b[4] = (byte) ((b[4] & 0xF8) | ((period >> 8) & 0x07));
            b[3] = (byte) (period & 0xFF);
            int ch = b[0] & 0xFF;
            if (ch >= 5) b[0] = (byte) (ch - 4);   // 下一帧重新占通道 → 重写寄存器
            b[7] = b[6];
            if (ch >= 5) apu.retrigger(ch - 5);
        }

        /** 命令处理；返回 false 表示 StopReset，结束本槽。 */
        private boolean command(int s, int idx) {
            byte[] b = block[s];
            switch (idx) {
                case 0 -> {                                    // StopReset
                    state[s] = 0;
                    b[0] = 0;
                    b[5] = (byte) ((b[5] & 0xFF) - 1);
                    return false;
                }
                case 1 -> b[1] = (byte) ((b[1] & 0x3F) | (next(s) & 0x3F));  // SetDutyCycle
                case 2 -> b[1] = (byte) ((b[1] & 0xC0) | (next(s) & 0xFF));  // SetVolume
                case 3 -> b[1] = next(s);                                    // SetVolumeAlt（原版未使用）
                case 4 -> b[2] = next(s);                                    // SetSweep
                case 5 -> b[4] = next(s);                                    // SetTimerHigh
                case 6 -> b[1] = next(s);                                    // SetDutyVolume
                case 7 -> {                                                  // ClearCounters
                    loop[0] = 0;
                    loop[1] = 0;
                    loop[2] = 0;
                }
                case 8, 9, 10 -> {                                           // LoopCount0/1/2
                    int k = idx - 8;
                    int count = next(s) & 0xFF;
                    loop[k]++;
                    if (loop[k] != count) b[5] = next(s);
                    else {
                        loop[k] = 0;
                        b[5] = (byte) ((b[5] & 0xFF) + 1);
                    }
                }
                case 11, 12, 13, 14, 15, 16 -> b[5] = (byte) ((b[5] & 0xFF) + 1);
                default -> b[5] = next(s);                                   // JumpToOffset
            }
            return true;
        }

        /** 从流里取一字节并把偏移 +1；越界时按 StopReset 处理，避免死循环。 */
        private byte next(int s) {
            byte[] b = block[s];
            int p = b[5] & 0xFF;
            if (p >= stream[s].length) {
                b[5] = (byte) (p + 1);
                return (byte) 0xE8;
            }
            b[5] = (byte) (p + 1);
            return stream[s][p];
        }

        /** 逐帧跑驱动并合成 PCM。 */
        SoundSynth.Clip render(double maxSeconds) {
            float sr = SoundSynth.SAMPLE_RATE;
            int cap = (int) (maxSeconds * sr);
            byte[] pcm = new byte[cap * 2];
            int written = 0;
            double carry = 0;
            int tail = 0;
            int maxFrames = (int) (maxSeconds * FRAME_HZ) + 2;
            for (int f = 0; f < maxFrames && written < cap; f++) {
                frame();
                carry += sr / FRAME_HZ;
                int n = (int) carry;
                carry -= n;
                if (written + n > cap) n = cap - written;
                apu.render(pcm, written * 2, n, sr);
                written += n;
                if (playing()) {
                    tail = 0;
                } else if (++tail > TAIL_FRAMES) {
                    break;
                }
            }
            return finish(pcm, written);
        }
    }

    // ================================================================ 收尾

    /** 裁掉尾部静音并做首尾淡入淡出，避免截断处的爆音。 */
    private static SoundSynth.Clip finish(byte[] pcm, int frames) {
        int last = frames - 1;
        while (last > 0 && Math.abs(sample(pcm, last)) < 200) last--;
        int total = Math.min(frames, last + 1 + (int) (0.004 * SoundSynth.SAMPLE_RATE));
        byte[] out = new byte[total * 2];
        System.arraycopy(pcm, 0, out, 0, total * 2);
        int fadeIn = (int) (0.003 * SoundSynth.SAMPLE_RATE);
        int fadeOut = Math.min(total / 2, (int) (0.010 * SoundSynth.SAMPLE_RATE));
        for (int i = 0; i < fadeIn && i < total; i++) scale(out, i, i / (double) fadeIn);
        for (int i = 0; i < fadeOut; i++) scale(out, total - 1 - i, i / (double) fadeOut);
        return new SoundSynth.Clip(out, SoundSynth.SAMPLE_RATE);
    }

    private static int sample(byte[] pcm, int index) {
        return (short) ((pcm[index * 2] & 0xFF) | (pcm[index * 2 + 1] << 8));
    }

    private static void scale(byte[] pcm, int index, double gain) {
        int s = (int) Math.round(sample(pcm, index) * gain);
        pcm[index * 2] = (byte) (s & 0xFF);
        pcm[index * 2 + 1] = (byte) ((s >> 8) & 0xFF);
    }
}
