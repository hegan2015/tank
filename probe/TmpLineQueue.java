import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;

/**
 * 一次性核查：单条 SourceDataLine 上并发 write 是否被串行化。
 * 用等长静音数据代替真实波形（阻塞时长与内容无关，但不会出声）。
 */
public class TmpLineQueue {
    public static void main(String[] a) throws Exception {
        AudioFormat f = new AudioFormat(22050f, 16, 1, true, false);
        SourceDataLine line;
        try {
            line = AudioSystem.getSourceDataLine(f);
            line.open(f, 8192);
            line.start();
        } catch (Exception e) {
            System.out.println("设备不可用: " + e);
            return;
        }
        byte[] jingle = new byte[(int) (7.675 * 22050) * 2];
        byte[] shot = new byte[(int) (0.128 * 22050) * 2];

        Thread jingleThread = new Thread(() -> {
            long t = System.nanoTime();
            line.write(jingle, 0, jingle.length);
            System.out.printf("jingle(7.675s) write 返回耗时 %.3fs%n", (System.nanoTime() - t) / 1e9);
        }, "jingle");
        jingleThread.start();

        Thread.sleep(200);
        long t = System.nanoTime();
        line.write(shot, 0, shot.length);
        System.out.printf("并发 shot(0.128s) write 被阻塞 %.3fs%n", (System.nanoTime() - t) / 1e9);

        jingleThread.join();
        line.stop();
        line.close();
    }
}
