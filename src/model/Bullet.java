package model;

/**
 * 子弹实体。
 *
 * <p>{@link #fromPlayer} 从 owner 复制而非每次查 owner：owner 可能在子弹飞行
 * 途中被移除（玩家死亡时玩家坦克对象被丢弃），复制一份避免空指针。
 */
public final class Bullet {

    public double x, y;
    public Dir dir;
    public double speed;
    public final Tank owner;
    public final boolean fromPlayer;
    /**
     * 开火瞬间开火者的星级。
     *
     * <p>必须<b>随子弹冻结</b>，不能在命中时去查"当前场上某人的星级"：双人模式下
     * 两人星级独立，查错人会让 1 星玩家的子弹意外破钢（或反之）。敌方子弹为 0。
     */
    public int ownerStar;
    public boolean alive = true;

    public Bullet(Tank owner, double x, double y, Dir dir, double speed) {
        this.owner = owner;
        this.fromPlayer = owner.isPlayer;
        this.ownerStar = owner.isPlayer ? owner.starLevel() : 0;
        this.x = x;
        this.y = y;
        this.dir = dir;
        this.speed = speed;
    }

    public Rect rect() {
        return new Rect(x, y, Tuning.BULLET_SIZE, Tuning.BULLET_SIZE);
    }

    /** 敌方子弹（用于对撞判定与配色）。 */
    public boolean fromEnemy() { return !fromPlayer; }

    @Override public String toString() {
        return String.format("Bullet[%.1f,%.1f %s %s]", x, y, dir,
                fromPlayer ? "玩家" : "敌方");
    }
}
