package audio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;

/**
 * 一次性启动测试：真实打开声卡，把 SoundRom 渲染的 10 个事件波形依次写进去。
 *
 * <p>关键指标是 {@link SourceDataLine#getLongFramePosition()}——它由声卡时钟推进，
 * 写进去多少帧它就走多少帧。这样"出不出声"是可量化的，而不是"没抛异常"。
 */
public class TmpLaunchAudible {

    public static void main(String[] args) throws Exception {
        AudioFormat fmt = new AudioFormat(SoundSynth.SAMPLE_RATE, 16, 1, true, false);
        SourceDataLine line;
        try {
            line = AudioSystem.getSourceDataLine(fmt);
            line.open(fmt, 8192);
            line.start();
        } catch (Exception | LinkageError ex) {
            System.out.println("音频设备不可用 -> 降级为静音: " + ex);
            return;
        }
        System.out.printf("设备已打开: %.0fHz 16bit mono, buffer=%d%n",
                fmt.getSampleRate(), line.getBufferSize());

        long total = 0;
        for (model.GameEvent e : model.GameEvent.values()) {
            SoundSynth.Clip c = SoundRom.forEvent(e);
            if (c == null) { System.out.println(e + " 无声"); continue; }
            long before = line.getLongFramePosition();
            int peak = peakOf(c.pcm());
            line.write(c.pcm(), 0, c.pcm().length);
            // 等声卡把它播完（写缓冲 + 设备队列）
            long deadline = System.currentTimeMillis() + 150;
            while (line.getLongFramePosition() - before < c.frames()
                    && System.currentTimeMillis() < deadline) {
                Thread.sleep(5);
            }
            long played = line.getLongFramePosition() - before;
            total += played;
            System.out.printf("%-16s %6.3fs 写入%6d帧 设备已播%6d帧 峰值%6d %s%n",
                    e, c.seconds(), c.frames(), played, peak,
                    played >= c.frames() * 0.9 ? "OK" : "注意:设备未消费");
            Thread.sleep(60);
        }
        System.out.println("设备累计播放帧数 = " + total
                + "（" + String.format("%.2f", total / SoundSynth.SAMPLE_RATE) + "s）");
        line.stop();
        line.close();
    }

    private static int peakOf(byte[] pcm) {
        int p = 0;
        for (int i = 0; i < pcm.length - 1; i += 2) {
            p = Math.max(p, Math.abs((short) ((pcm[i] & 0xFF) | (pcm[i + 1] << 8))));
        }
        return p;
    }
}
