package audio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import model.GameEvent;

/**
 * 音效播放器：预合成每个事件的波形，<b>软件混音</b>后由一条线程写入音频线。
 *
 * <p>为什么必须是混音，而不是「一个事件一个新线程直接 write」：
 * {@code SourceDataLine.write} 不是混音器，多个线程同时写同一根线只会把两段 PCM
 * <b>交错</b>塞进同一条流。实测（22050Hz 单声道，8KB 线缓冲）：一线程写 7.675s 的
 * 通关 jingle 时，另一线程写 0.128s 的射击音，{@code write} 只阻塞 0.707s 就返回
 * ——它没有等 jingle 放完，说明两段字节在设备缓冲里是交错排列的，听感就是破音、
 * 断续、音符被拦腰截断。而关卡切换恰好是 jingle 与音效最密集交叠的时刻
 * （{@code CLEAR_DURATION} 2s 到点就进下一关，而通关 jingle 有 7.7s、
 * 开场 jingle 有 4.1s），所以这个缺陷只在切换前后听得出。
 *
 * <p>三条设计约束：
 * <ul>
 *   <li><b>设备失败必须静默</b>：无声卡/被独占/容器环境里 {@code getLine} 会抛异常，
 *       此时只打印一行提示，游戏照常进行（需求 A14 的精神：非核心功能不阻断）；</li>
 *   <li><b>播放不能阻塞渲染</b>：{@link SourceDataLine#write} 会阻塞到写完，
 *       所以混音与写线都在独立的守护线程里，{@link #play} 只入队立即返回；</li>
 *   <li><b>同名音效不叠加</b>：同一个音效正在播就跳过这一次，否则连发子弹时
 *       会糊成一片噪音。</li>
 * </ul>
 */
public final class SoundPlayer {

    /** 一次混音的帧数（22050Hz 下约 10ms）：块短则音效起播延迟小。 */
    private static final int BLOCK_FRAMES = 220;

    /** 被 jingle 抢断时的淡出帧数（约 15ms）。硬切会「啪」一声。 */
    private static final int FADE_FRAMES = Math.max(1, (int) (0.015f * SoundSynth.SAMPLE_RATE));

    /**
     * 独占型 jingle：关卡开始 / 通关 / 终局。
     *
     * <p>起播时淡出正在响的<b>其它 jingle</b>——它们都是几秒长的曲子，同时又播
     * 只会叠成一团。短音效不受影响：原版驱动是 4 个通道并行，GameOver 三声部
     * 加 PlayerExplode 正好占满，本该同响。
     */
    private static final Set<GameEvent> JINGLES = EnumSet.of(
            GameEvent.STAGE_START, GameEvent.STAGE_CLEAR, GameEvent.GAME_OVER);

    private final Map<GameEvent, SoundSynth.Clip> clips = new EnumMap<>(GameEvent.class);

    /** 正在响的声部与混音缓冲都由它保护：play() 来自 EDT，混音在 sfx-mixer 线程。 */
    private final Object lock = new Object();
    private final List<Voice> voices = new ArrayList<>();
    private final int[] mix = new int[BLOCK_FRAMES];
    private final byte[] buf = new byte[BLOCK_FRAMES * 2];

    private SourceDataLine line;
    private AudioFormat format;
    private final Sink sink;
    private volatile boolean available;
    private volatile boolean muted;
    private volatile boolean running;
    private Thread mixer;

    /**
     * 混音块出口。抽成接口只有一个用途：自测在无头环境里拿到混音结果，
     * 断言「多个声部是叠加而不是交错」。生产路径固定写 {@link SourceDataLine}。
     */
    public interface Sink {
        void write(byte[] pcm, int len) throws Exception;
    }

    /** 生产用：打开真实音频线，失败则静默降级。 */
    public SoundPlayer(boolean startMuted) {
        this(startMuted, null);
    }

    /** 仅自测用：{@code sink} 非 null 时不打开设备，混音块直接交给它。 */
    public SoundPlayer(boolean startMuted, Sink sink) {
        this.muted = startMuted;
        this.sink = sink;
        for (GameEvent e : GameEvent.values()) {
            SoundSynth.Clip c = clipFor(e);
            if (c != null) clips.put(e, c);
        }
        open();
    }

    /**
     * 单个事件的波形来源，按优先级三选一：
     * <ol>
     *   <li><b>原版驱动</b>（默认）：{@link SoundRom} 跑 ROM 字节流 + 寄存器级 2A03，
     *       多声部事件（开战/过关/奖命/基地爆炸）在同一驱动实例内齐奏，通道混合
     *       关系与原版一致；</li>
     *   <li><b>手调参量合成</b>（{@code -Dtank.sfx.synth=true}）：{@link SoundSynth}
     *       的"风格重建"版本，留作 A/B 对比；</li>
     *   <li><b>采样素材</b>（{@code -Dtank.sfx.sampled=true}）：mp3 截段，
     *       后两者都只为试听对比存在，默认不走。</li>
     * </ol>
     */
    private static SoundSynth.Clip clipFor(GameEvent e) {
        /*
         * 两个开关是「强制指定音源」的 A/B 调试入口，不参与默认优先级；默认路径
         * 只认 ROM 原版驱动——SoundRom 逐字节照抄 ROM 的 28 条音效流并跑寄存器级
         * 2A03（取证见 probe/SOUND_ROM_FINDINGS.md），是复刻里最接近原版的音源。
         * 外部 mp3 因此被降为 fallback：它只可能在 ROM 也给不出样本时才用得上。
         * 末行的兜底不是冗余——ROM 若缺某事件映射，原先 clips.put 直接跳过，
         * 该事件就彻底静音；改成退回合成音，缺映射不再表现为"没声音"。
         */
        if (synthPreferred()) return SoundSynth.forEvent(e);
        if (sampledPreferred()) {
            byte[] sampled = AudioLoader.loadSfx(e);
            if (sampled.length > 0) return new SoundSynth.Clip(sampled, AudioLoader.SAMPLE_RATE);
        }
        SoundSynth.Clip rom = SoundRom.forEvent(e);
        return rom != null ? rom : SoundSynth.forEvent(e);
    }

    /** 是否启用旧的采样音效路径（默认否，仅用于 A/B 试听对比）。 */
    public static boolean sampledPreferred() {
        return Boolean.getBoolean("tank.sfx.sampled");
    }

    /** 是否退回 {@link SoundSynth} 的手调参量版本（默认否，仅用于 A/B 试听对比）。 */
    public static boolean synthPreferred() {
        return Boolean.getBoolean("tank.sfx.synth");
    }

    /** 有多少事件成功用上真实采样（供自测/诊断）。 */
    public int sampledCount() {
        int n = 0;
        for (GameEvent e : GameEvent.values()) {
            if (AudioLoader.loadSfx(e).length > 0) n++;
        }
        return n;
    }

    private void open() {
        if (sink != null) {
            // 自测路径：不碰设备，可直接用 CPU 速度跑完整个混音
            available = true;
        } else {
            try {
                format = new AudioFormat(SoundSynth.SAMPLE_RATE, 16, 1, true, false);
                line = AudioSystem.getSourceDataLine(format);
                // 线缓冲只留 2048 字节（约 46ms）：混音线程会持续把缓冲填满，
                // 缓冲有多大，音效就比画面晚多久——射击延迟一半来自这里，
                // 不能像旧的"一次性写整段"那样开 8192。
                line.open(format, 2048);
                line.start();
                available = true;
            } catch (Exception | LinkageError ex) {
                // 容器/CI/无声卡环境：退化为静音，不抛给调用方
                available = false;
                line = null;
                System.err.println("提示: 音频设备不可用，已静音运行 (" + ex.getClass().getSimpleName() + ")");
            }
        }
        if (!available) return;
        running = true;
        mixer = new Thread(this::mixLoop, "sfx-mixer");
        mixer.setDaemon(true);
        mixer.start();
    }

    public boolean isAvailable() { return available; }
    public boolean isMuted() { return muted; }

    /** 当前没有正在响的声部（自测/诊断用）。 */
    public boolean isIdle() {
        synchronized (lock) {
            return voices.isEmpty();
        }
    }

    public void setMuted(boolean m) {
        this.muted = m;
        // 静音要立刻生效：正在响的 jingle 不能继续放完。
        if (m) {
            synchronized (lock) {
                voices.clear();
            }
        }
    }

    public void toggleMuted() { setMuted(!muted); }

    /** 入队播放一个事件对应的音效。立即返回，不阻塞调用方。 */
    public void play(GameEvent e) {
        if (muted || !available) return;
        SoundSynth.Clip c = clips.get(e);
        if (c == null) return;
        synchronized (lock) {
            for (Voice v : voices) {
                if (v.event == e && v.fade < 0) return;   // 同名不叠加（正在淡出的不算）
            }
            if (JINGLES.contains(e)) {
                // 只掐断同样是长曲子的声部，短音效（爆炸、射击等）继续响完。
                // 原版驱动是 4 个通道并行（GameOver 三声部 + PlayerExplode 正好占满），
                // 无条件全掐会让「玩家阵亡 → GAME_OVER」这一帧的阵亡音只响 15ms 淡出，
                // 听感上就是"最后一命死时没声音"。
                for (Voice v : voices) if (JINGLES.contains(v.event)) v.stop();
            }
            voices.add(new Voice(e, c.pcm()));
            lock.notifyAll();
        }
    }

    // ---------------------------------------------------------------- 混音线程

    /** 唯一写音频线的线程：混一块 → 阻塞写完 → 再混下一块。 */
    private void mixLoop() {
        while (running) {
            int frames = fillBlock();
            if (frames == 0) {
                waitForVoice();
                continue;
            }
            try {
                if (sink != null) sink.write(buf, frames * 2);
                else line.write(buf, 0, frames * 2);
            } catch (Exception ignored) {
                // 写入失败（设备被拔掉等）不影响游戏
            }
        }
    }

    private void waitForVoice() {
        synchronized (lock) {
            if (!running || !voices.isEmpty()) return;
            try {
                lock.wait(100);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * 把当前所有声部混一小块进 {@link #buf}，返回写入的帧数。
     * 返回 0 表示此刻不该写线（静音或无任何声部），调用方转去等待。
     */
    private int fillBlock() {
        synchronized (lock) {
            if (muted) {
                voices.clear();
                return 0;
            }
            if (voices.isEmpty()) return 0;

            java.util.Arrays.fill(mix, 0);
            for (Voice v : voices) v.mixInto(mix, BLOCK_FRAMES);
            voices.removeIf(Voice::finished);

            for (int i = 0; i < BLOCK_FRAMES; i++) {
                // 相加后削顶：同时响的声部多时宁可轻微削波，也不要溢出成反相爆音
                int s = Math.max(-32768, Math.min(32767, mix[i]));
                buf[i * 2] = (byte) (s & 0xFF);
                buf[i * 2 + 1] = (byte) ((s >> 8) & 0xFF);
            }
            return BLOCK_FRAMES;
        }
    }

    /** 一个正在响的声部：它自己记住播到第几帧，混音时只追加自己那一段。 */
    private static final class Voice {
        final GameEvent event;
        final byte[] pcm;
        int frame;
        /** -1 表示正常播放；>=0 表示正在淡出，剩余帧数。 */
        int fade = -1;

        Voice(GameEvent e, byte[] pcm) {
            this.event = e;
            this.pcm = pcm;
        }

        int remaining() {
            return pcm.length / 2 - frame;
        }

        boolean finished() {
            return remaining() <= 0 || fade == 0;
        }

        /** 被新 jingle 抢断：淡出而不是硬切。 */
        void stop() {
            if (fade < 0) fade = FADE_FRAMES;
        }

        void mixInto(int[] out, int frames) {
            int n = Math.min(frames, remaining());
            for (int i = 0; i < n; i++) {
                int p = (frame + i) * 2;
                int s = (short) ((pcm[p] & 0xFF) | (pcm[p + 1] << 8));
                if (fade >= 0) s = s * Math.max(0, fade - i) / FADE_FRAMES;
                out[i] += s;
            }
            frame += n;
            if (fade >= 0) {
                fade -= n;
                if (fade < 0) fade = 0;
            }
        }
    }

    /** 关闭音频线。退出时调用；重复调用安全。 */
    public void close() {
        running = false;
        synchronized (lock) {
            voices.clear();
            lock.notifyAll();
        }
        Thread t = mixer;
        mixer = null;
        if (t != null) {
            t.interrupt();
            try {
                t.join(300);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
        if (line != null) {
            try {
                line.stop();
                line.flush();
                line.close();
            } catch (Exception ignored) {
                // 关闭失败无所谓，进程即将退出
            }
            line = null;
            available = false;
        }
    }
}
