package model;

/**
 * 视觉效果实体（爆炸、碎块、火花）。
 *
 * <p>纯表现层数据，不参与任何碰撞判定。放在 model 包是因为它<b>随时间衰减</b>，
 * 需要与逻辑同步推进；但它不引用任何 awt 类型（颜色用 RGB 整数表达），
 * 以免破坏"model 零 GUI 依赖"的架构约束。
 */
public final class Effect {

    public enum Kind { EXPLOSION, HQ_EXPLOSION, DEBRIS, SPARK, PICKUP }

    public final Kind kind;
    public double x, y;
    public double vx, vy;
    public double life;
    public final double maxLife;
    /** 颜色，0xRRGGBB。 */
    public final int rgb;

    private Effect(Kind kind, double x, double y, double vx, double vy,
                   double life, int rgb) {
        this.kind = kind;
        this.x = x;
        this.y = y;
        this.vx = vx;
        this.vy = vy;
        this.life = life;
        this.maxLife = life;
        this.rgb = rgb;
    }

    /**
     * 坦克/基地爆炸：<b>原地一颗 16×16 精灵、三帧</b>（$F1/$F5/$F9）。
     *
     * <p>参数是爆炸<b>中心</b>，与原版同构：{@code Draw_WholeSpr} 收到的 X/Y
     * 就是中心，内部先 {@code SEC SBC #8} 再写精灵缓冲（bc.asm:4427-4429），
     * 而 {@code Draw_Small_Explode2} 直接把 {@code Tank_X/Y} 传进去
     * （bc.asm:5249-5263）。渲染层据此换算左上角，别在这里预减尺寸。
     *
     * <p>为什么不做成向外飞的粒子：原版位置全程不变、只换帧（帧号由
     * {@code Tank_Status} 递减驱动，bc.asm:148「1-7 - 8 explosion animation
     * frames」）。早先这里一次生成 6 颗带随机速度的粒子，观感是一片散开的
     * 火球，与原版「原地炸开收拢」不同 —— 接 CHR 时必须对齐，否则真图块
     * 会被摆成一串漂移的小火苗，比矢量还假。
     */
    public static Effect explosion(double cx, double cy, int rgb) {
        return new Effect(Kind.EXPLOSION, cx, cy, 0, 0, 0.30, rgb);
    }

    /**
     * 基地（HQ）被毁：<b>五帧</b>，前三帧 16×16（$F1/$F5/$F9），
     * 后两帧 32×32（{@code Draw_BigExplode} 摆四颗，bc.asm:6163-6189）。
     *
     * <p>与普通爆炸分开，是因为 {@code HQExplode_JumpTable}（bc.asm:6096-6102）
     * 明确列了五档、且第 4/5 档注释为 "32x32 explosion"。原版这段每帧持续
     * 4 帧（bc.asm:6066「4 frames each explosion animation frame holds」），
     * 共 20 帧 ≈ 0.33s。
     */
    public static Effect hqExplosion(double cx, double cy, int rgb) {
        return new Effect(Kind.HQ_EXPLOSION, cx, cy, 0, 0, 0.34, rgb);
    }

    /** 砖块碎屑。 */
    public static Effect debris(double x, double y, java.util.Random rng) {
        double a = rng.nextDouble() * Math.PI * 2;
        double sp = 20 + rng.nextDouble() * 50;
        return new Effect(Kind.DEBRIS, x, y,
                Math.cos(a) * sp, Math.sin(a) * sp, 0.18, 0xD2691E);
    }

    /** 装甲坦被击中但未死的火花。 */
    public static Effect spark(double x, double y) {
        return new Effect(Kind.SPARK, x, y, 0, 0, 0.12, 0xFFE080);
    }

    /** 拾取道具的放大光圈。 */
    public static Effect pickup(double x, double y) {
        return new Effect(Kind.PICKUP, x, y, 0, 0, 0.30, 0xFFFFFF);
    }

    public boolean alive() { return life > 0; }

    /** 推进一帧。返回自身是否仍存活。 */
    public boolean update(double dt) {
        life -= dt;
        if (kind != Kind.SPARK && kind != Kind.PICKUP) {
            x += vx * dt;
            y += vy * dt;
            vx *= 0.94;
            vy *= 0.94;
        }
        return life > 0;
    }

    /** 剩余寿命比例 0..1，渲染用做淡出。 */
    public double alpha() {
        return maxLife <= 0 ? 0 : Math.max(0, Math.min(1, life / maxLife));
    }
}
