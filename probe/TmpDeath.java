import audio.SoundPlayer;
import model.GameEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * 一次性核查：玩家阵亡音效是否被同帧的 GAME_OVER jingle 抢断。
 *
 * <p>World.killTank 在玩家死亡时同帧 emit EXPLODE 和 PLAYER_DIED，若这是最后
 * 一条命，onPlayerDied 紧接着 emit GAME_OVER。GamePanel 按事件顺序逐个 play，
 * 而 GAME_OVER 属于 JINGLES，会 stop 掉所有正在响的声部。
 */
public class TmpDeath {

    /** 采集一段时间内 Sink 收到的全部 PCM。 */
    static int[] capture(GameEvent... events) throws Exception {
        List<byte[]> blocks = new ArrayList<>();
        SoundPlayer sp = new SoundPlayer(false, (pcm, len) -> {
            synchronized (blocks) { blocks.add(java.util.Arrays.copyOf(pcm, len)); }
        });
        for (GameEvent e : events) sp.play(e);
        Thread.sleep(700);            // 覆盖 0.537s 的 PlayerExplode
        sp.close();
        Thread.sleep(50);

        List<int[]> samples = new ArrayList<>();
        synchronized (blocks) {
            for (byte[] b : blocks) {
                for (int i = 0; i + 1 < b.length; i += 2) {
                    samples.add(new int[]{(short) ((b[i] & 0xFF) | (b[i + 1] << 8))});
                }
            }
        }
        int[] out = new int[samples.size()];
        for (int i = 0; i < out.length; i++) out[i] = samples.get(i)[0];
        return out;
    }

    static double rms(int[] pcm, int fromMs, int toMs) {
        int rate = (int) audio.SoundSynth.SAMPLE_RATE;
        int a = Math.max(0, fromMs * rate / 1000);
        int b = Math.min(pcm.length, toMs * rate / 1000);
        if (b <= a) return 0;
        double s = 0;
        for (int i = a; i < b; i++) s += (double) pcm[i] * pcm[i];
        return Math.sqrt(s / (b - a));
    }

    public static void main(String[] a) throws Exception {
        int[] solo = capture(GameEvent.PLAYER_DIED);
        int[] withExplode = capture(GameEvent.EXPLODE, GameEvent.PLAYER_DIED);
        int[] full = capture(GameEvent.EXPLODE, GameEvent.PLAYER_DIED, GameEvent.GAME_OVER);

        System.out.println("════ 玩家阵亡音效实测（22050Hz 单声道）════");
        report("仅 PLAYER_DIED", solo);
        report("EXPLODE + PLAYER_DIED", withExplode);
        report("EXPLODE + PLAYER_DIED + GAME_OVER", full);
        System.out.println();
        System.out.printf("阵亡音效残留比例: 仅自身 %.2f / 带 EXPLODE %.2f / 带 GAME_OVER %.2f%n",
                rms(solo, 0, 500) / Math.max(1, rms(solo, 0, 500)),
                rms(withExplode, 0, 500) / Math.max(1, rms(solo, 0, 500)),
                rms(full, 0, 500) / Math.max(1, rms(solo, 0, 500)));
    }

    static void report(String label, int[] pcm) {
        System.out.printf("%-36s 前100ms rms=%7.0f  前500ms rms=%7.0f  总长=%.3fs%n",
                label, rms(pcm, 0, 100), rms(pcm, 0, 500), pcm.length / (double) audio.SoundSynth.SAMPLE_RATE);
    }
}
