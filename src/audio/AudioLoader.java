package audio;

import java.io.File;
import java.util.EnumMap;
import java.util.Map;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;

import model.GameEvent;

/**
 * 音频素材加载：把 {@code assets/audio} 下的 mp3 解码成 PCM。
 *
 * <p>为什么换成加载文件而不是运行时合成：合成音效是「嘀嘀」的方波，
 * 听感离商业游戏差得远。换成真实采样后立刻有质感。
 *
 * <p>三条硬约束：
 * <ul>
 *   <li><b>素材缺失必须静音降级</b>，不能抛异常——调用方会回退到
 *       {@link SoundSynth} 的合成音，保证没下载素材也能玩；</li>
 *   <li><b>只解码一次</b>：解码一首 106 秒的 BGM 要几百毫秒，
 *       放进游戏循环会卡顿，因此结果缓存；</li>
 *   <li><b>音效要裁剪</b>：下载来的素材普遍 1~3 秒，连续射击时
 *       会互相盖住，按每个事件的 {@code maxMillis} 截断并淡出。</li>
 * </ul>
 *
 * <p>mp3 不是 JDK 原生支持的格式，需要 {@code lib/} 下的
 * mp3spi / jlayer / tritonus-share；缺失时解码会失败并静音降级。
 */
public final class AudioLoader {

    /** 音效统一输出格式，与 {@link SoundSynth#SAMPLE_RATE} 保持一致，共用一条音频线。 */
    public static final float SAMPLE_RATE = SoundSynth.SAMPLE_RATE;

    public static final String SFX_DIR = "assets/audio/sfx";

    /**
     * 一个事件对应的素材：文件名、裁剪上限、增益。
     *
     * <p>{@code maxMillis} 是该音效「最多响多久」——射击 150ms、
     * 爆炸 420ms，越大的事件允许越长，这样连发时不会糊成一片。
     */
    private record Spec(String file, int maxMillis, double gain) {}

    private static final Map<GameEvent, Spec> SPECS = new EnumMap<>(GameEvent.class);

    static {
        SPECS.put(GameEvent.FIRE,           new Spec("fire",           150, 0.55));
        SPECS.put(GameEvent.HIT_BRICK,      new Spec("hit_brick",      120, 0.60));
        SPECS.put(GameEvent.HIT_STEEL,      new Spec("hit_steel",      130, 0.60));
        SPECS.put(GameEvent.EXPLODE,        new Spec("explode",        420, 1.40));
        SPECS.put(GameEvent.PICKUP,         new Spec("pickup",         380, 0.60));
        SPECS.put(GameEvent.STAGE_START,    new Spec("stage_start",   1700, 0.60));
        SPECS.put(GameEvent.STAGE_CLEAR,    new Spec("stage_clear",   1500, 0.70));
        SPECS.put(GameEvent.BASE_DESTROYED, new Spec("base_destroyed",1100, 0.80));
        SPECS.put(GameEvent.PLAYER_DIED,    new Spec("player_died",    700, 0.65));
        SPECS.put(GameEvent.EXTRA_LIFE,     new Spec("extra_life",     600, 0.60));
        SPECS.put(GameEvent.GAME_OVER,      new Spec("game_over",     1600, 0.80));
        SPECS.put(GameEvent.PAUSE,          new Spec("pause",          600, 0.80));
        SPECS.put(GameEvent.POWERUP_APPEAR, new Spec("powerup_appear", 600, 0.80));
        SPECS.put(GameEvent.ICE_SLIDE,      new Spec("ice_slide",      200, 1.00));
        SPECS.put(GameEvent.ARMOUR_RICOCHET,new Spec("armour_ricochet",150, 1.00));
    }

    /** 解码结果缓存；值为 null 表示「确认不可用」，避免反复重试和刷日志。 */
    private static final Map<GameEvent, byte[]> SFX_CACHE = new EnumMap<>(GameEvent.class);

    private AudioLoader() {}

    /** 项目根目录，由 {@code -Dtank.home} 指定（run.sh 会传），缺省为当前目录。 */
    public static File home() {
        return new File(System.getProperty("tank.home", "."));
    }

    /**
     * 素材文件。优先 {@code .mp3}（历史素材是 mp3），缺失时回退 {@code .wav}。
     *
     * <p>新增的 5 个事件没有 mp3 素材：本机没有 mp3 编码器，直接由
     * {@link SoundRom} 的 ROM 渲染结果导出 wav（无损、JDK 原生可解），
     * 听感与原版同源。返回「存在的那个」，都不存在时给 mp3 路径供日志报错。
     */
    public static File sfxFile(GameEvent e) {
        Spec s = SPECS.get(e);
        if (s == null) return null;
        File dir = new File(home(), SFX_DIR);
        File mp3 = new File(dir, s.file() + ".mp3");
        if (mp3.isFile()) return mp3;
        File wav = new File(dir, s.file() + ".wav");
        if (wav.isFile()) return wav;
        return mp3;
    }

    /**
     * 取某个事件的音效 PCM（22050Hz / 16bit / 单声道）。
     *
     * @return 空数组表示素材不可用，调用方应回退到合成音；永不返回 null
     */
    public static byte[] loadSfx(GameEvent e) {
        if (SFX_CACHE.containsKey(e)) {
            byte[] cached = SFX_CACHE.get(e);
            return cached == null ? new byte[0] : cached;
        }
        Spec spec = SPECS.get(e);
        byte[] result = null;
        File f = sfxFile(e);
        if (spec != null && f != null && f.isFile()) {
            Pcm pcm = decode(f);
            if (pcm != null && pcm.samples().length > 0) {
                short[] resampled = resample(pcm.samples(), pcm.rate(), (int) SAMPLE_RATE);
                result = toBytes(trim(resampled, spec.maxMillis(), spec.gain()));
            }
        }
        if (result == null) {
            System.err.println("[audio] 音效素材不可用，回退合成音: " + (f == null ? "?" : f.getName()));
        }
        SFX_CACHE.put(e, result);
        return result == null ? new byte[0] : result;
    }

    /** 素材文件是否齐全（供自测/设置面板提示用）。 */
    public static boolean hasSfx(GameEvent e) {
        File f = sfxFile(e);
        return f != null && f.isFile();
    }

    // ------------------------------------------------------------ 解码

    /** 一段解码后的单声道 PCM。 */
    public record Pcm(short[] samples, float rate) {}

    /** 解码成单声道；任何失败都返回 null（调用方降级）。 */
    static Pcm decode(File f) {
        try (AudioInputStream in = AudioSystem.getAudioInputStream(f)) {
            AudioFormat src = in.getFormat();
            int channels = Math.max(1, src.getChannels());
            float rate = src.getSampleRate();
            // 明确要求 16bit 有符号小端，其余交给 SPI 转换
            AudioFormat target = new AudioFormat(
                    AudioFormat.Encoding.PCM_SIGNED, rate, 16, channels, channels * 2, rate, false);
            try (AudioInputStream pcmStream = AudioSystem.getAudioInputStream(target, in)) {
                byte[] data = pcmStream.readAllBytes();
                int frames = data.length / (channels * 2);
                if (frames <= 0) return null;
                short[] mono = new short[frames];
                for (int i = 0; i < frames; i++) {
                    int sum = 0;
                    for (int c = 0; c < channels; c++) {
                        int idx = (i * channels + c) * 2;
                        sum += (short) ((data[idx] & 0xFF) | (data[idx + 1] << 8));
                    }
                    mono[i] = (short) (sum / channels);
                }
                return new Pcm(mono, rate);
            }
        } catch (Exception | LinkageError ex) {
            return null;
        }
    }

    /** 线性插值重采样。素材多为 44.1k，音效线是 22.05k。 */
    static short[] resample(short[] in, float from, int to) {
        if (in.length == 0) return in;
        if (Math.abs(from - to) < 1e-3) return in;
        double ratio = from / to;
        int outLen = (int) (in.length / ratio);
        short[] out = new short[outLen];
        for (int i = 0; i < outLen; i++) {
            double src = i * ratio;
            int i0 = (int) src;
            int i1 = Math.min(in.length - 1, i0 + 1);
            double frac = src - i0;
            out[i] = (short) Math.round(in[i0] * (1 - frac) + in[i1] * frac);
        }
        return out;
    }

    /**
     * 跳过前导静音 → 截断到 {@code maxMillis} → 施加增益 → 末尾淡出。
     *
     * <p>跳过前导静音是必须的：下载的素材常带几百毫秒空白，
     * 不裁的话「射击」听起来会有延迟，甚至整段落在空白里听不到。
     */
    static short[] trim(short[] in, int maxMillis, double gain) {
        int start = firstAudible(in);
        if (start >= in.length) return new short[0];
        int maxFrames = (int) (maxMillis / 1000.0 * SAMPLE_RATE);
        int len = Math.min(in.length - start, Math.max(1, maxFrames));
        short[] out = new short[len];
        int fadeFrames = Math.min(len / 4, (int) (0.008 * SAMPLE_RATE)); // 8ms 淡出
        for (int i = 0; i < len; i++) {
            double v = in[start + i] * gain;
            if (i >= len - fadeFrames) {
                v *= (len - i) / (double) Math.max(1, fadeFrames);
            }
            out[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(v)));
        }
        return out;
    }

    /** 判定"静音"的幅度阈值：满量程的 1%。 */
    private static final int SILENCE_THRESHOLD = (int) (Short.MAX_VALUE * 0.01);

    /** 第一个可闻样本的位置（阈值取满量程的 1%）。 */
    static int firstAudible(short[] in) {
        for (int i = 0; i < in.length; i++) {
            if (Math.abs(in[i]) > SILENCE_THRESHOLD) return i;
        }
        return in.length;
    }

    /** short[] → 16bit 小端字节流（AudioFormat 要求）。 */
    static byte[] toBytes(short[] samples) {
        byte[] out = new byte[samples.length * 2];
        for (int i = 0; i < samples.length; i++) {
            out[i * 2] = (byte) (samples[i] & 0xFF);
            out[i * 2 + 1] = (byte) ((samples[i] >> 8) & 0xFF);
        }
        return out;
    }
}
