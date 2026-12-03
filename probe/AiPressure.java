import model.Dir;
import model.GameEvent;
import model.Input;
import model.Player;
import model.Tank;
import model.Tuning;
import model.World;

/**
 * 压力探针：AI 决策模型改过之后，敌人还得真的会进攻。
 *
 * <p>动机：原版的「重选目标」很罕见（8px 格点对齐 + 1/16）。照抄后最怕的退化是
 * 敌人一直沿初始方向走到墙、然后随机乱转，既不追玩家也不打基地——测试全绿但游戏变成空场。
 *
 * <p>玩家全程不动、不开火，只看敌人单方面的压力：
 * 损命、敌弹数、敌人与玩家/基地的最近距离。
 */
public final class AiPressure {

    public static void main(String[] args) {
        for (int stage : new int[] {1, 5, 12}) {
            for (long seed : new long[] {1L, 2L, 3L}) {
                run(stage, seed);
            }
        }
    }

    private static void run(int stage, long seed) {
        World w = new World(seed);
        w.debugJumpToStage(stage);

        Tank p = w.player(0);
        // 玩家固定在左下角附近：既不挡路，也不可能"顺手"替玩家清场
        p.x = 1 * Tuning.TILE;
        p.y = 17 * Tuning.TILE;

        Input idle = new Input();

        int frames = 120 * 60;
        int shots = 0;
        int deaths = 0;
        boolean baseLost = false;
        double minToPlayer = Double.MAX_VALUE;
        double minToBase = Double.MAX_VALUE;
        double bx = model.Grid.baseRect().centerX();
        double by = model.Grid.baseRect().centerY();

        int lives0 = w.lives(0);

        java.util.Map<Tank, Dir> lastDir = new java.util.IdentityHashMap<>();
        java.util.Map<Tank, Integer> changes = new java.util.IdentityHashMap<>();
        java.util.Map<Tank, Integer> age = new java.util.IdentityHashMap<>();

        for (int i = 0; i < frames; i++) {
            p.x = 1 * Tuning.TILE;   // 钉住玩家，抵消 AI 造成的推动
            p.y = 17 * Tuning.TILE;
            w.step(idle);

            for (GameEvent e : w.drainEvents()) {
                if (e == GameEvent.FIRE) shots++;              // 玩家不开火，这里的 FIRE 全是敌弹
                if (e == GameEvent.PLAYER_DIED) deaths++;
                if (e == GameEvent.BASE_DESTROYED) baseLost = true;
            }

            for (Tank t : w.tanks()) {
                if (t.isPlayer || !t.alive) continue;
                minToPlayer = Math.min(minToPlayer, dist(t, p));
                minToBase = Math.min(minToBase, Math.hypot(t.centerX() - bx, t.centerY() - by));

                Dir prev = lastDir.get(t);
                if (prev == null) {
                    lastDir.put(t, t.dir);
                    changes.put(t, 0);
                    age.put(t, 0);
                } else {
                    age.merge(t, 1, Integer::sum);
                    if (prev != t.dir) {
                        changes.merge(t, 1, Integer::sum);
                        lastDir.put(t, t.dir);
                    }
                }
            }
            if (w.lives(0) < 0) break;
        }

        int totalChanges = 0, totalAge = 0;
        for (Tank t : age.keySet()) {
            totalChanges += changes.getOrDefault(t, 0);
            totalAge += age.getOrDefault(t, 0);
        }
        double avgTurnGap = totalChanges == 0 ? -1 : (totalAge / 60.0) / totalChanges;

        int lostLives = lives0 - w.lives(0);
        System.out.printf(
                "第%2d关 种子%d：敌弹 %3d 发/分  损命 %d  改向间隔 %.1fs  逼近玩家 %.0fpx  逼近基地 %.0fpx%s%n",
                stage, seed, shots, lostLives, avgTurnGap, minToPlayer, minToBase,
                baseLost ? "  基地被毁" : "");
    }

    private static double dist(Tank a, Tank b) {
        return Math.hypot(a.centerX() - b.centerX(), a.centerY() - b.centerY());
    }
}
