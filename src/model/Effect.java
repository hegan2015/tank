package model;

/**
 * 视觉效果实体（爆炸、碎块、火花）。
 *
 * <p>纯表现层数据，不参与任何碰撞判定。放在 model 包是因为它<b>随时间衰减</b>，
 * 需要与逻辑同步推进；但它不引用任何 awt 类型（颜色用 RGB 整数表达），
 * 以免破坏"model 零 GUI 依赖"的架构约束。
 */
public final class Effect {

    public enum Kind { EXPLOSION, DEBRIS, SPARK, PICKUP }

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

    /** 坦克爆炸：向外飞的碎片。 */
    public static Effect explosion(double x, double y, java.util.Random rng, int rgb) {
        double a = rng.nextDouble() * Math.PI * 2;
        double sp = 40 + rng.nextDouble() * 80;
        return new Effect(Kind.EXPLOSION, x, y,
                Math.cos(a) * sp, Math.sin(a) * sp, 0.35, rgb);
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
