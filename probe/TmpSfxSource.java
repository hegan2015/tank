import audio.SoundPlayer;
import java.io.ByteArrayOutputStream;

/**
 * 探针：证明**默认音源就是 ROM 驱动**，外部 mp3 只是 fallback。
 *
 * <p>为什么需要它：{@code SoundPlayer.clipFor} 是 private，光读注释（"原版驱动（默认）"）
 * 等于自我声明——注释曾出现过与实际不符的情况，不能自证。这里用可观测的**字节数差异**
 * 反推实际走了哪条通路：三条通路对同一事件产生的 PCM 长度互不相同。
 *
 * <p>预期（实测值，JDK 17 / 本机）：
 * <pre>
 *   默认                 sampled=false synth=false  bytes=5720   ← SoundRom（ROM 字节流 + 2A03）
 *   -Dtank.sfx.synth=true          与默认字节数不同              ← SoundSynth（强制 A/B）
 *   -Dtank.sfx.sampled=true 且 mp3 缺失  回退 SoundRom，bytes=5720
 * </pre>
 * 默认值与 synth 值**不相等**即证明默认不是 synth；默认值与「sampled 回退后」相等
 * 即证明回退终点是 ROM。
 *
 * <p>跑法（需 lib/ 下的 mp3 解码 jar 才能测 sampled 分支）：
 * <pre>
 *   javac -d .tmp/prio -cp out probe/TmpSfxSource.java
 *   java -cp .tmp/prio:out TmpSfxSource
 *   java -Dtank.sfx.synth=true -cp .tmp/prio:out TmpSfxSource
 * </pre>
 */
public final class TmpSfxSource {

    /** 用 Sink 截获混音后的 PCM 字节数，不真正出声（无需音频设备）。 */
    private static int capture() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        SoundPlayer p = new SoundPlayer(false, new SoundPlayer.Sink() {
            @Override public void write(byte[] pcm, int len) {
                out.write(pcm, 0, len);
            }
        });
        p.play(model.GameEvent.FIRE);
        // 播放线程是异步的，给足时间让首段 PCM 落进 sink
        Thread.sleep(300);
        p.close();
        return out.size();
    }

    public static void main(String[] args) throws Exception {
        boolean sampled = SoundPlayer.sampledPreferred();
        boolean synth = SoundPlayer.synthPreferred();
        int bytes = capture();
        System.out.println("sampledPreferred=" + sampled + " synthPreferred=" + synth);
        System.out.println("bytes=" + bytes);
        /*
         * 直调 SoundRom.forEvent 拿到「ROM 驱动应有的样本长度」，与经 SoundPlayer
         * 实际产出的字节数比对——相等才证明默认路径真的落在 ROM 驱动上，而不是
         * 靠读源码顺序推断（改顺序后源码阅读法会失效，行为比对不会）。
         */
        audio.SoundSynth.Clip syn = audio.SoundSynth.forEvent(model.GameEvent.FIRE);
        System.out.println("synthDirectBytes=" + (syn == null ? -1 : syn.pcm().length));
        audio.SoundSynth.Clip rom = audio.SoundRom.forEvent(model.GameEvent.FIRE);
        int romBytes = rom == null ? -1 : rom.pcm().length;
        System.out.println("romDirectBytes=" + romBytes);
        /*
         * 不能用严格相等：混音线程按固定块输出，sink 尾部会被补零到块边界
         * （实测默认 5720 vs ROM 直调 5646，差 74 字节 = 不足一个块）。
         * 因此判「离哪条音源更近」——这才是可复现的优先级证据。
         */
        int dRom = Math.abs(bytes - romBytes);
        int dSyn = Math.abs(bytes - (syn == null ? -1 : syn.pcm().length));
        System.out.println("distRom=" + dRom + " distSynth=" + dSyn
                + " nearest=" + (dRom < dSyn ? "rom" : "synth"));
    }
}
