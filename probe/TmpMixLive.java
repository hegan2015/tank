import audio.SoundPlayer;
import model.GameEvent;

/**
 * 一次性核查：真实音频设备上跑新混音链路，确认
 * 1) play() 立即返回；2) jingle 期间插入短音不被阻塞；3) 混音线程按时停止。
 */
public class TmpMixLive {
    public static void main(String[] a) throws Exception {
        SoundPlayer p = new SoundPlayer(false);
        System.out.println("设备可用 = " + p.isAvailable());
        if (!p.isAvailable()) return;

        long t0 = System.nanoTime();
        p.play(GameEvent.STAGE_START);
        System.out.printf("play(STAGE_START) 返回耗时 %.2f ms%n", (System.nanoTime() - t0) / 1e6);

        Thread.sleep(300);
        long t1 = System.nanoTime();
        p.play(GameEvent.FIRE);
        System.out.printf("jingle 播放中 play(FIRE) 返回耗时 %.2f ms（旧实现会阻塞到 jingle 写完）%n",
                (System.nanoTime() - t1) / 1e6);

        long waitStart = System.nanoTime();
        while (!p.isIdle() && System.nanoTime() - waitStart < 8_000_000_000L) Thread.sleep(20);
        System.out.printf("从起播到静音共 %.2fs（开场 jingle 4.12s + 混音块粒度）%n",
                (System.nanoTime() - t0) / 1e9);
        p.close();
    }
}
