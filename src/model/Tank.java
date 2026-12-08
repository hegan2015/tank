package model;

/**
 * 坦克实体。玩家与敌人共用这一个类。
 *
 * <p>为什么不合一而不拆两个类：移动、碰撞、炮口逻辑完全一致，拆开只会产生
 * 两份几乎相同的代码。差异用字段表达（{@link #isPlayer}、{@link #type}、
 * {@link #maxBullets}）。
 */
public final class Tank {

    public final boolean isPlayer;
    /** 敌人类型；玩家为 {@code null}。 */
    public final EnemyType type;
    /** 当前星级（玩家专用，敌人恒为 0）。 */
    public int starLevel;

    /**
     * 玩家序号（0 = 玩家1，1 = 玩家2）；敌人恒为 0。
     *
     * <p>渲染层靠它区分两台玩家坦克的配色——不能靠 {@code tanks} 里的次序猜，
     * 那个顺序会随生成与清理变化。
     */
    public int playerIndex;

    public double x, y;
    public Dir dir;

    /** 当前生效速度（已乘倍率）。碰撞与移动只读这个。 */
    public double speed;
    public double bulletSpeed;

    /**
     * 设计基线速度（未乘倍率）。
     *
     * <p>必须单独记住：若每帧拿 {@code speed} 直接乘倍率会累乘放大。
     * 存基线后 {@link #applySpeedScale} 才是幂等的，运行中反复调也不漂移。
     */
    public double baseSpeed;
    public double baseBulletSpeed;
    /** 当前速度倍率，1.0 = 设计原速。 */
    public double speedScale = 1.0;
    public int hp;
    public int maxBullets;

    /** 剩余枪口冷却（秒）。 */
    public boolean alive = true;

    /** 无敌剩余时间（秒）；>0 时免疫子弹。 */
    public double invulnTimer;

    /** 道具兵：渲染为白闪，击毁必掉道具（需求 C15）。 */
    public boolean powerUpCarrier;

    /** 是否处于冻结状态（时钟道具）。冻结时不动也不开火，但仍是实体。 */
    public boolean frozen;

    // ---------------------------------------------------------- AI 字段（仅敌人）
    /**
     * 稳定的 AI 槽位（0 起），敌人生成时分配、死亡后回收。
     *
     * <p>原版用坦克槽序号 2..7 的<b>奇偶</b>分流追击目标（bc.asm:5196-5207）：
     * 偶数槽盯玩家1、奇数槽盯玩家2。这里必须用"稳定槽位"而不是 {@code tanks}
     * 列表下标——那个下标会随生成与清理变化，敌人会中途换目标。
     */
    public int aiSlot = -1;

    /** 目标坐标快照（原版 {@code AI_X_Aim} / {@code AI_Y_Aim}）。 */
    public double aimX, aimY;
    /** 是否已锁定坐标目标；{@code false} 表示当前处于随机游走段。 */
    public boolean hasAim;

    /** 距上次重选目标的时间（秒），仅用于 {@link Tuning#AI_RETARGET_TIMEOUT} 兜底。 */
    public double retargetTimer;

    /**
     * 锁死朝向：置 true 后 AI 不再重选目标、也不因撞墙换向。
     *
     * <p>生产逻辑不用它，供自测/探针构造可复现局面（否则 1/16 的重选概率
     * 会让「朝某方向直行」这类断言随机失败）。
     */
    public boolean aiHold;

    public Dir wantDir;
    /** 连续被阻挡计数，达到 {@link Tuning#AI_STUCK_LIMIT} 强制换向。 */
    public int stuckCount;

    // ---------------------------------------------------------- 冰面滑行
    public double slideDx, slideDy;

    /**
     * 履带相位（0 或 4），对应原版 {@code Track_Pos}（bc.asm:160-163）。
     *
     * <p>为什么放在模型层而不是渲染层自己数时间：原版只在**真的移动**时才翻转
     * （{@code TrackHandle_CheckObj}，bc.asm:4895-4897），撞墙卡住时履带静止——
     * 这条规则渲染层无法自行推断，必须由移动逻辑告知。它同时是图块号的一部分：
     * {@code Spr_TileIndex = (Tank_Type AND $F0) + Track_Pos}（bc.asm:5474-5477），
     * 每辆坦克占 4 块 16×16，两帧即 +0 / +4。
     */
    public int trackPos;

    /** {@link #trackPos} 的亚像素累加器，见 {@code Collision.advanceTrack}。 */
    double trackAccum;

    private Tank(boolean isPlayer, EnemyType type, double x, double y, Dir dir) {
        this.isPlayer = isPlayer;
        this.type = type;
        this.x = x;
        this.y = y;
        this.dir = dir;
        this.wantDir = dir;
        this.hp = isPlayer ? 1 : type.hp;
    }

    /** 创建玩家坦克。星级影响子弹速度与同屏弹数，由 {@link World} 在开火时查询。 */
    public static Tank player(double x, double y) {
        Tank t = new Tank(true, null, x, y, Dir.UP);
        t.baseSpeed = Tuning.PLAYER_SPEED;
        t.baseBulletSpeed = Tuning.PLAYER_BULLET_SLOW;
        t.speed = t.baseSpeed;
        t.bulletSpeed = t.baseBulletSpeed;
        t.maxBullets = Tuning.PLAYER_MAX_BULLETS_LOW;
        return t;
    }

    /** 在指定像素位置创建敌人。 */
    public static Tank enemy(EnemyType type, double x, double y, Dir dir) {
        Tank t = new Tank(false, type, x, y, dir);
        t.baseSpeed = type.speed;
        t.baseBulletSpeed = type.bulletSpeed;
        t.speed = t.baseSpeed;
        t.bulletSpeed = t.baseBulletSpeed;
        t.maxBullets = 1;
        return t;
    }

    /**
     * 按倍率重算移动速度与子弹速度。
     *
     * <p>始终从 {@link #baseSpeed} 起算，因此幂等：反复调用不会累乘。
     * 运行时改设置后对所有现存坦克调用即可立即生效。
     */
    public void applySpeedScale(double scale) {
        this.speedScale = scale;
        this.speed = baseSpeed * scale;
        this.bulletSpeed = baseBulletSpeed * scale;
    }

    /** 坦克矩形（16×16）。 */
    public Rect rect() {
        return new Rect(x, y, Tuning.TANK_SIZE, Tuning.TANK_SIZE);
    }

    /** 中心点，炮口与爆炸效果用。 */
    public double centerX() { return x + Tuning.TANK_SIZE / 2.0; }
    public double centerY() { return y + Tuning.TANK_SIZE / 2.0; }

    public boolean isInvulnerable() { return invulnTimer > 0; }

    /** 当前星级（玩家专用；敌人恒为 0）。由 {@link #applyStar} 维护。 */
    public int starLevel() { return starLevel; }

    /**
     * 按当前星级套用玩家能力。星级变化后必须调用，否则吃了星也不会变强。
     *
     * <p>这是"星级影响能力"的唯一实现位置，避免在开火/渲染处各写一遍。
     */
    public void applyStar(int star) {
        if (!isPlayer) return;
        int s = Math.max(0, Math.min(Tuning.STAR_MAX, star));
        this.starLevel = s;
        baseBulletSpeed = (s >= 1) ? Tuning.PLAYER_BULLET_FAST : Tuning.PLAYER_BULLET_SLOW;
        // 从基线重算，保留当前速度倍率；否则吃星会把倍率覆盖掉。
        bulletSpeed = baseBulletSpeed * speedScale;
        maxBullets = (s >= 2) ? Tuning.PLAYER_MAX_BULLETS_HIGH : Tuning.PLAYER_MAX_BULLETS_LOW;
    }

    /** 星级 ≥3 的玩家子弹可破钢（需求 A3）。 */
    public boolean canBreakSteel(int star) {
        return isPlayer && star >= Tuning.STAR_STEEL_LEVEL;
    }

    @Override public String toString() {
        return (isPlayer ? "Player" : type.name())
                + String.format("[%.1f,%.1f %s hp=%d]", x, y, dir, hp);
    }
}
