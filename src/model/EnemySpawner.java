package model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * 敌人生成器：按配额出场、闪烁预警、同屏上限控制。
 *
 * <p>三个职责分开看：
 * <ul>
 *   <li><b>配额</b>：本关 20 辆按 {@link StageData#composition} 的顺序出场；</li>
 *   <li><b>节奏</b>：生成点先闪烁 {@link Tuning#SPAWN_BLINK} 秒再落地，
 *       给玩家反应时间（原版同款）；</li>
 *   <li><b>上限</b>：同屏最多 {@link Tuning#ENEMY_MAX_ON_FIELD} 辆。</li>
 * </ul>
 *
 * <p>「道具兵」在开局就定好是哪几个下标（{@link #carrierIndices}），而不是
 * 生成时随机：随机会导致有时一关只掉 1 个道具，违背"每关 3 个"的需求。
 */
public final class EnemySpawner {

    /** 生成点：左上角 tile 坐标。 */
    public record Spot(int tx, int ty) {
        public double x() { return tx * Tuning.TILE; }
        public double y() { return ty * Tuning.TILE; }
        public Rect rect() {
            return new Rect(x(), y(), Tuning.SPAWN_TILES * Tuning.TILE,
                    Tuning.SPAWN_TILES * Tuning.TILE);
        }
    }

    public static final Spot SPOT_LEFT = new Spot(Tuning.SPAWN_LEFT_TX, Tuning.SPAWN_TY);
    public static final Spot SPOT_MID = new Spot(Tuning.SPAWN_MID_TX, Tuning.SPAWN_TY);
    public static final Spot SPOT_RIGHT = new Spot(Tuning.SPAWN_RIGHT_TX, Tuning.SPAWN_TY);
    public static final Spot[] SPOTS = {SPOT_LEFT, SPOT_MID, SPOT_RIGHT};

    private final List<EnemyType> queue = new ArrayList<>();
    private final Set<Integer> carrierIndices = new HashSet<>();

    /** 下一个待生成项在 queue 中的下标。 */
    private int cursor;
    /** 已击毁数，供 HUD 显示。 */
    private int killed;

    /** 当前正在闪烁的生成点；null 表示无。 */
    private Spot activeSpot;
    private double blinkTimer;
    private double retryTimer;
    private double intervalTimer;

    public EnemySpawner(int stage, Random rng) {
        EnemyType[] comp = StageData.composition(stage);
        for (EnemyType t : comp) queue.add(t);
        pickCarriers(rng);
    }

    /**
     * 从队列前 {@link Tuning#CARRIER_POOL} 项里随机挑 {@link Tuning#POWERUP_CARRIER_COUNT} 个当道具兵。
     *
     * <p>限定在前段：若允许挑末尾几个，玩家往往打到第 18 辆才见到第一个道具，
     * 整关的道具体验就废了。
     */
    private void pickCarriers(Random rng) {
        int pool = Math.min(Tuning.CARRIER_POOL, queue.size());
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < pool; i++) idx.add(i);
        java.util.Collections.shuffle(idx, rng);
        for (int i = 0; i < Math.min(Tuning.POWERUP_CARRIER_COUNT, idx.size()); i++) {
            carrierIndices.add(idx.get(i));
        }
    }

    public int remainingToSpawn() { return queue.size() - cursor; }
    public int killed() { return killed; }
    public int total() { return queue.size(); }
    /** 本关道具兵总数（供 HUD/自测取证）。 */
    public int carrierCount() { return carrierIndices.size(); }
    public Spot activeSpot() { return activeSpot; }
    public double blinkTimer() { return blinkTimer; }
    /** HUD 上「剩余敌人」= 未出场 + 场上存活，由 World 计算后展示。 */
    public int spawnedOrKilled() { return cursor; }

    public void onKill() { killed++; }

    /**
     * 推进生成流程。
     *
     * @param enemiesOnField 当前场上存活敌人数
     * @return 本帧应当落地的敌人类型；null 表示本帧不生成
     */
    public EnemyType update(double dt, int enemiesOnField, World w) {
        intervalTimer -= dt;
        retryTimer -= dt;

        // 有闪烁中的生成点：走完闪烁就落地
        if (activeSpot != null) {
            blinkTimer -= dt;
            if (blinkTimer <= 0) {
                Spot spot = activeSpot;
                activeSpot = null;
                EnemyType t = placeEnemy(spot, w);
                if (t == null) {
                    // 生成点被占：稍后重试，不消耗队列
                    retryTimer = Tuning.SPAWN_RETRY;
                } else {
                    intervalTimer = Tuning.SPAWN_INTERVAL;
                }
                return t;
            }
            return null;
        }

        if (retryTimer > 0 || intervalTimer > 0) return null;
        if (cursor >= queue.size()) return null;
        if (enemiesOnField >= Tuning.ENEMY_MAX_ON_FIELD) return null;

        Spot spot = pickSpot(w);
        if (spot == null) {
            retryTimer = Tuning.SPAWN_RETRY;
            return null;
        }
        activeSpot = spot;
        blinkTimer = Tuning.SPAWN_BLINK;
        return null;
    }

    /**
     * 选生成点：优先选周围最空的。
     *
     * <p>「周围」按 2 个 tile 半径统计坦克数。若三点全被占，返回 null，
     * 下一帧重试——宁可晚点出，也不让敌人凭空叠在玩家身上。
     */
    private Spot pickSpot(World w) {
        Spot best = null;
        int bestScore = Integer.MAX_VALUE;
        for (Spot s : SPOTS) {
            if (!spotFree(s, w)) continue;
            int score = crowdAround(s, w);
            if (score < bestScore) {
                bestScore = score;
                best = s;
            }
        }
        return best;
    }

    /** 生成区（与坦克同尺寸的 1 tile）内是否已被地形/坦克/子弹占据。 */
    private boolean spotFree(Spot s, World w) {
        Rect r = s.rect();
        if (!Collision.tankCanOccupy(w.grid(), w.tanks(), r, null)) return false;
        for (Bullet b : w.bullets()) {
            if (b.alive && r.overlaps(b.rect())) return false;
        }
        return true;
    }

    /** 统计生成点周围 2 tile 内的坦克数。 */
    private int crowdAround(Spot s, World w) {
        double cx = s.x() + s.rect().w / 2.0;
        double cy = s.y() + s.rect().h / 2.0;
        double radius = Tuning.TILE * 2.0;
        int n = 0;
        for (Tank t : w.tanks()) {
            if (!t.alive) continue;
            if (Math.abs(t.centerX() - cx) <= radius && Math.abs(t.centerY() - cy) <= radius) n++;
        }
        return n;
    }

    /** 在生成点落地一辆敌人。返回实际类型；无法落地返回 null。 */
    private EnemyType placeEnemy(Spot s, World w) {
        if (cursor >= queue.size()) return null;
        Rect r = s.rect();
        if (!Collision.tankCanOccupy(w.grid(), w.tanks(), r, null)) return null;

        EnemyType type = queue.get(cursor);
        Tank e = Tank.enemy(type, s.x(), s.y(), Dir.DOWN);
        e.powerUpCarrier = carrierIndices.contains(cursor);
        w.addEnemy(e);
        cursor++;
        return type;
    }

    /**
     * 跳过剩余队列（不落地任何敌人）。仅供测试构造"本关已打完"的场景。
     *
     * <p>生产代码不得调用：它会凭空吞掉敌人，等于作弊。
     */
    void forceAdvanceCursor() {
        cursor = queue.size();
        activeSpot = null;
        blinkTimer = 0;
        retryTimer = 0;
        intervalTimer = 0;
    }

    /** 本关是否已全部出场（用于判定过关）。 */
    public boolean allSpawned() { return cursor >= queue.size(); }

    /** 是否还有闪烁中的生成点（过关判定要等它落地）。 */
    public boolean hasPendingBlink() { return activeSpot != null; }
}
