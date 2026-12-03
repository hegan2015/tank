package model;

/**
 * 战场上的道具实体。
 *
 * <p>道具占 16×16（与坦克同尺寸），玩家坦克碰到即生效——<b>不做磁吸</b>。
 * 忠于原版：玩家必须冒风险开过去吃，这构成了道具设计的取舍感。
 */
public final class PowerUp {

    public final PowerUpType type;
    public double x, y;
    /** 剩余存在时间（秒）。到 0 消失（需求：20s）。 */
    public double life;
    public boolean alive = true;

    public PowerUp(PowerUpType type, double x, double y) {
        this.type = type;
        this.x = x;
        this.y = y;
        this.life = Tuning.POWERUP_LIFETIME;
    }

    public Rect rect() {
        return new Rect(x, y, Tuning.TANK_SIZE, Tuning.TANK_SIZE);
    }

    /**
     * 闪烁相位。用于渲染的 2Hz 闪烁（需求 C13）。
     *
     * <p>放在模型层是因为"什么时候闪"是规则不是样式：道具兵与道具共用同一频率，
     * 渲染只要读这个布尔值，不必自己算时间。
     *
     * @param globalTime 世界已运行的总时间
     */
    public boolean blinkOn(double globalTime) {
        return ((int) (globalTime * Tuning.POWERUP_BLINK_HZ * 2)) % 2 == 0;
    }
}
