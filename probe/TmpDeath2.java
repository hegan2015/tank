import audio.SoundPlayer;
import model.GameEvent;

import java.lang.reflect.Field;
import java.util.List;

/**
 * 一次性核查：玩家阵亡音是否被同帧的 GAME_OVER jingle 掐断。
 *
 * <p>World 在玩家最后一条命阵亡时同帧 emit PLAYER_DIED 与 GAME_OVER，
 * GamePanel 顺序 play。这里直接反射读 SoundPlayer 的声部表，看 PLAYER_DIED
 * 的声部在 GAME_OVER 起播后是否还活着（fade < 0 = 未淡出）。
 */
public class TmpDeath2 {

    static List<?> voices(SoundPlayer sp) throws Exception {
        Field f = SoundPlayer.class.getDeclaredField("voices");
        f.setAccessible(true);
        return (List<?>) f.get(sp);
    }

    static String dump(SoundPlayer sp, String label) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (Object v : voices(sp)) {
            Field fe = v.getClass().getDeclaredField("event");
            Field ff = v.getClass().getDeclaredField("fade");
            fe.setAccessible(true);
            ff.setAccessible(true);
            sb.append(fe.get(v)).append(ff.getInt(v) < 0 ? "(响)" : "(淡出)").append(' ');
        }
        System.out.printf("%-34s %s%n", label, sb.length() == 0 ? "（无声部）" : sb.toString());
        return sb.toString();
    }

    static boolean alive(List<?> vs, GameEvent e) throws Exception {
        for (Object v : vs) {
            Field fe = v.getClass().getDeclaredField("event");
            Field ff = v.getClass().getDeclaredField("fade");
            fe.setAccessible(true);
            ff.setAccessible(true);
            if (fe.get(v) == e && ff.getInt(v) < 0) return true;
        }
        return false;
    }

    public static void main(String[] a) throws Exception {
        // Sink 必须按实时速率阻塞：一块 220 帧 ≈ 10ms（22050Hz）。
        // 若不阻塞，混音线程会用 CPU 速度把整段 0.539s 跑完，声部表瞬间空掉。
        audio.SoundPlayer.Sink realtime = (pcm, len) -> Thread.sleep(10);
        SoundPlayer sp = new SoundPlayer(false, realtime);
        System.out.println("════ 玩家阵亡音 vs GAME_OVER 抢断实测 ════");

        sp.play(GameEvent.PLAYER_DIED);
        Thread.sleep(40);                     // 让它真的开始响
        dump(sp, "只 PLAYER_DIED 40ms 后");
        boolean before = alive(voices(sp), GameEvent.PLAYER_DIED);

        // 模拟 World：最后一命阵亡同帧 emit GAME_OVER
        sp.play(GameEvent.GAME_OVER);
        Thread.sleep(60);
        List<?> after = voices(sp);
        dump(sp, "再 play(GAME_OVER) 60ms 后");
        boolean afterAlive = alive(after, GameEvent.PLAYER_DIED);

        System.out.println();
        System.out.println("GAME_OVER 起播前 PLAYER_DIED 在响: " + before);
        System.out.println("GAME_OVER 起播后 PLAYER_DIED 仍在响: " + afterAlive);
        System.out.println(afterAlive
                ? "结论：阵亡音未被掐断，0.539s 会完整响完"
                : "结论：阵亡音被 GAME_OVER 淡出掐断了（15ms 内消失）");

        // 对照：STAGE_CLEAR 抢断 STAGE_START 必须仍然生效（两个都是 jingle）
        SoundPlayer sp2 = new SoundPlayer(false, realtime);
        sp2.play(GameEvent.STAGE_START);
        Thread.sleep(40);
        sp2.play(GameEvent.STAGE_CLEAR);
        Thread.sleep(60);
        boolean startAlive = alive(voices(sp2), GameEvent.STAGE_START);
        System.out.println();
        System.out.println("对照：通关 jingle 抢断开场 jingle 生效 = " + (!startAlive));
        // 反证：旧实现是无条件 stop 所有声部。这里直接对声部调用 stop()，
        // 复现旧行为，确认探针能检测出"被淡出掐断"，而非检测失灵。
        SoundPlayer sp3 = new SoundPlayer(false, realtime);
        sp3.play(GameEvent.PLAYER_DIED);
        Thread.sleep(40);
        for (Object v : voices(sp3)) {
            java.lang.reflect.Method m = v.getClass().getDeclaredMethod("stop");
            m.setAccessible(true);
            m.invoke(v);                       // 旧代码：for (Voice v : voices) v.stop();
        }
        Thread.sleep(30);
        boolean oldKilled = !alive(voices(sp3), GameEvent.PLAYER_DIED);
        System.out.println("反证：复现旧的无条件 stop → 阵亡音被掐断 = " + oldKilled);

        sp.close();
        sp2.close();
        sp3.close();
    }
}
