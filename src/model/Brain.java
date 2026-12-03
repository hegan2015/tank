package model;

import java.util.List;
import java.util.Random;

/**
 * 敌人 AI 的决策规则。
 *
 * <p>刻意写成<b>静态纯函数</b>：给定场景与随机源就得出「往哪走」，自身不持有状态。
 * 需要跨帧记住的东西（目标坐标快照、方向）挂在 {@link Tank} 上，所以用固定种子的
 * {@link Random} 就能做确定性测试——这是 AI 能被断言的前提。
 *
 * <h2>决策模型（对齐原版，不要改回"定时重算"）</h2>
 * 原版敌人<b>没有思考计时器</b>。它只在走到像素格点对齐时，以 1/16 的概率重选目标
 * （{@code Check_TileReach}，probe/bc.asm:4794-4806）：
 * <pre>
 *   Tank_X &amp; 7 == 0 且 Tank_Y &amp; 7 == 0   → 格点对齐
 *   Get_Random_A &amp; $F == 0              → 1/16 概率通过
 *   两者同时满足才 JSR Get_RandomAim      → 重选目标
 * </pre>
 * 结果是敌人<b>一条直线走到底</b>，走到格点才偶尔改主意。本项目 1.0 版用的是
 * 「每 0.4~1.1 秒无条件重选」，敌人频繁改主意，原版那种闷头冲的压迫感就没了。
 *
 * <p>目标一旦选定就<b>存成坐标快照</b>（原版 {@code AI_X_Aim} / {@code AI_Y_Aim}，
 * bc.asm:4971-4990），之后玩家跑开，敌人仍朝旧点走，直到下次重选。不是实时追尾。
 *
 * <p>双人模式下按<b>槽位奇偶</b>分流目标（bc.asm:5196-5207）：偶数槽盯玩家1、
 * 奇数槽盯玩家2，目标玩家已死才退化到另一个。原版靠这个让两批敌人天然分头包抄，
 * 而不是一起追最近的那个。
 */
public final class Brain {

    private Brain() {}

    /** 敌人当前的目标阶段，由本关经过秒数与关卡号共同决定。 */
    public enum Phase {
        /** 随机游走：原版此段不设坐标目标，只取一个随机方向并一直走。 */
        WANDER,
        /** 追击玩家。 */
        CHASE_PLAYER,
        /** 攻基地。 */
        ATTACK_BASE
    }

    /**
     * 原版的 {@code Respawn_Delay}：随关卡递减的秒数分母。
     *
     * <p>名字容易误会——它跟"重生延迟"无关，实际只用于 AI 目标切换阈值。
     */
    public static double respawnDelay(int stage) {
        double d = Tuning.AI_RESPAWN_DELAY_BASE
                - Tuning.AI_RESPAWN_DELAY_PER_STAGE * (double) stage;
        // 原版不钳制，但 D<=0 会让阈值全部落在过去，AI 一开局就锁攻基地。
        // 这里保底 8 秒，使第 4 段仍存在，行为不出现跳变。
        return Math.max(d, 8.0);
    }

    /**
     * 按本关经过秒数判定阶段，对齐 {@code Get_RandomAim} 的两处 {@code CMP Seconds_Counter}。
     *
     * @param stage       关卡号（从 1 起）
     * @param stageTime   本关已过秒数
     */
    public static Phase phase(int stage, double stageTime) {
        double d = respawnDelay(stage);
        if (stageTime < d / 8.0) return Phase.WANDER;
        if (stageTime < d / 4.0) return Phase.CHASE_PLAYER;
        return Phase.ATTACK_BASE;
    }

    /**
     * 是否已走到像素格点（原版 {@code Tank_X & 7 == 0 && Tank_Y & 7 == 0}）。
     *
     * <p>本作坦克按 0.5px 步进，坐标是 double，所以要给浮点留容差；否则一旦
     * 速度倍率让坐标落成 7.9999999，重选目标就<b>永远不会发生</b>，敌人会
     * 一路撞墙走到死。
     */
    public static boolean aligned(Tank e) {
        return onEightPixelGrid(e.x) && onEightPixelGrid(e.y);
    }

    private static boolean onEightPixelGrid(double v) {
        double r = Math.rint(v);
        if (Math.abs(v - r) > 1e-6) return false;
        return (((long) r) & 7L) == 0L;
    }

    /** 1/16 重选掷骰（原版 {@code Get_Random_A & $F}，bc.asm:4803-4805）。 */
    public static boolean retargetRoll(Random rng) {
        return rng.nextInt(Tuning.AI_RETARGET_ONE_IN) == 0;
    }

    /**
     * 重选目标，对齐 {@code Get_RandomAim}（bc.asm:5172-5207）。
     *
     * <p>坐标目标会写进 {@code e.aimX/aimY} 作为快照；WANDER 段没有坐标目标，
     * 直接返回一个随机方向（调用方让它一直走到下次重选，这就是原版的方向持久性）。
     *
     * @return WANDER 段的持久方向；其余阶段返回 {@code null}，表示改用坐标快照
     */
    public static Dir pickTarget(Tank e, Phase phase, List<Player> players, Random rng) {
        switch (phase) {
            case WANDER -> {
                // 原版此段 ORA #$A0 + 随机方向：不设坐标，只记方向
                e.hasAim = false;
                return randomDir(rng);
            }
            case CHASE_PLAYER -> {
                Tank target = pickPlayerBySlot(e, players);
                if (target != null) {
                    setAim(e, target.centerX(), target.centerY());
                } else {
                    aimBase(e);   // 玩家全灭：原版退化为攻基地
                }
                return null;
            }
            case ATTACK_BASE -> {
                aimBase(e);
                return null;
            }
            default -> {
                aimBase(e);
                return null;
            }
        }
    }

    /**
     * 按槽位奇偶挑目标玩家，对齐 {@code Get_RandomAim} 的 {@code TXA / AND #1}
     * （bc.asm:5196-5207）。
     *
     * <p>偶数槽盯玩家1、奇数槽盯玩家2；选中的那个已出局才换另一个。
     * 两人都出局返回 {@code null}。
     */
    public static Tank pickPlayerBySlot(Tank e, List<Player> players) {
        if (players == null || players.isEmpty()) return null;
        int preferred = (e.aiSlot & 1) == 0 ? 0 : 1;
        Tank a = aliveTank(players, preferred);
        if (a != null) return a;
        return aliveTank(players, 1 - preferred);
    }

    private static Tank aliveTank(List<Player> players, int idx) {
        if (idx < 0 || idx >= players.size()) {
            // 单人模式下"另一个玩家"不存在，退化到 0 号
            if (idx != 0 && !players.isEmpty()) {
                Player p0 = players.get(0);
                return (p0.tank != null && p0.tank.alive) ? p0.tank : null;
            }
            return null;
        }
        Player p = players.get(idx);
        return (p.tank != null && p.tank.alive) ? p.tank : null;
    }

    private static void aimBase(Tank e) {
        Rect b = Grid.baseRect();
        setAim(e, b.centerX(), b.centerY());
    }

    /** 写入目标坐标快照（原版 {@code STA AI_X_Aim / AI_Y_Aim}）。 */
    public static void setAim(Tank e, double x, double y) {
        e.aimX = x;
        e.aimY = y;
        e.hasAim = true;
    }

    /** 按已存的坐标快照选方向；没有快照时原地不动（返回 {@code null}）。 */
    public static Dir steerToAim(Tank e, Random rng, Grid g, List<Tank> tanks) {
        if (!e.hasAim) return null;
        return steerTo(e, e.aimX, e.aimY, rng, g, tanks);
    }

    /**
     * 朝目标点选方向，复刻原版 {@code AI_Status} 查表（{@code probe/bc.asm:6423}）。
     *
     * <p>原版表是<b>硬编码的 Y 轴优先</b>：索引 = {@code 3*dySign + dxSign}，
     * 只要 dy≠0 就选上/下，只有 dy==0 时才选左/右。不是「差距大的轴优先」——
     * 那是我一开始想当然的写法，会让敌人在横向拉锯时朝侧面飘，偏离原版手感。
     *
     * <p>两个轴都堵死时给随机方向：若硬顶墙，敌人会永远卡死在墙角。
     */
    public static Dir steerTo(Tank e, double tx, double ty, Random rng,
                              Grid g, List<Tank> tanks) {
        double dx = tx - e.centerX();
        double dy = ty - e.centerY();

        // 主方向：原版查表（Y 优先）
        Dir primary;
        if (dy != 0) {
            primary = dy < 0 ? Dir.UP : Dir.DOWN;
        } else if (dx != 0) {
            primary = dx < 0 ? Dir.LEFT : Dir.RIGHT;
        } else {
            primary = Dir.UP;   // 已在目标点上，原版表项 $A0 = UP
        }

        // 备用方向：主方向走不通时换另一轴（原版没有这一层，是本项目防卡死的容错）
        Dir secondary;
        if (dy != 0) {
            secondary = dx < 0 ? Dir.LEFT : Dir.RIGHT;   // 主方向纵向 → 备用横向
        } else {
            secondary = Dir.DOWN;                        // 主方向横向 → 备用纵向
        }

        if (canStartMove(e, primary, g, tanks)) return primary;
        if (canStartMove(e, secondary, g, tanks)) return secondary;
        return randomDir(rng);
    }

    /**
     * 试探「朝该方向能否起步」。
     *
     * <p>用很小的步长（1px）而非一整格：坦克常常紧贴墙面，按格子探会误判为
     * 可通行，选出的方向立刻撞墙，敌人就会原地抖动。
     */
    private static boolean canStartMove(Tank e, Dir d, Grid g, List<Tank> tanks) {
        double probe = Tuning.TANK_MOVE_STEP * 2;
        double nx = e.x + d.dx() * probe;
        double ny = e.y + d.dy() * probe;
        return Collision.tankCanOccupy(g, tanks, e.rect().at(nx, ny), e);
    }

    /**
     * 把当前方向转 ±1 格（原版 {@code Get_RandomStatus} 的 {@code ADC #1} / {@code SEC SBC #1}，
     * bc.asm:4941-4967）：只是"稍微拐一下"，不重新瞄准。
     */
    public static Dir turnByOne(Dir d, Random rng) {
        int n = Dir.values().length;
        int step = rng.nextBoolean() ? 1 : -1;
        return Dir.values()[((d.ordinal() + step) % n + n) % n];
    }

    /**
     * 撞墙后是否走「随机换向」分支（原版 {@code AND #3 / BEQ CheckTile_Check_Obj}，
     * bc.asm:4890-4896：1/4 走格点分支，3/4 走随机改向）。
     */
    public static boolean randomTurnOnBlock(Random rng) {
        return rng.nextInt(Tuning.AI_BLOCKED_ONE_IN) != 0;
    }

    /** 四个方向等概率。 */
    public static Dir randomDir(Random rng) {
        return Dir.values()[rng.nextInt(Dir.values().length)];
    }

    /**
     * 是否开火。对齐原版 {@code Make_Enemy_Shot}（probe/bc.asm:5785-5799）：
     * 每帧 {@code Get_Random_A & $1F}，即 1/32 概率，与是否瞄准玩家无关。
     *
     * <p>原版没有开火冷却计时器，射速完全由「每帧 1/32 + 每辆同屏 1 发」两个
     * 约束共同决定。把 1/32 直接写在这里而不是做成常量，是因为它就是原版的
     * 立即数，改它等于改原版行为。
     */
    public static boolean shouldFire(Random rng) {
        return rng.nextInt(32) == 0;
    }
}
