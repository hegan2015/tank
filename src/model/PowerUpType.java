package model;

/**
 * 六种道具（需求 C13）。
 *
 * <p>效果分两类，处理方式不同：
 * <ul>
 *   <li><b>即时</b>：{@link #GRENADE} 立刻全屏清敌；{@link #TANK} 立刻加命；
 *       {@link #STAR} 立刻升星。应用后道具消失，无计时。</li>
 *   <li><b>限时</b>：{@link #HELMET}、{@link #CLOCK}、{@link #SHOVEL} 需要
 *       一个持续时间，由 {@link World} 持有计时器。</li>
 * </ul>
 */
public enum PowerUpType {

    /** 星：玩家星级 +1，上限 3。 */
    STAR("星", false),
    /** 手雷：全屏敌人立即消灭（计入击杀数，<b>不计击杀分</b>）。 */
    GRENADE("手雷", false),
    /** 头盔：玩家无敌 5s。 */
    HELMET("头盔", true),
    /** 时钟：所有敌人与敌弹冻结 5s。 */
    CLOCK("时钟", true),
    /** 铁锹：基地护墙变钢 20s，最后 3s 闪烁。 */
    SHOVEL("铁锹", true),
    /** 坦克：生命 +1。 */
    TANK("坦克", false);

    public final String label;
    /** 是否为限时效果（需要计时器）。 */
    public final boolean timed;

    PowerUpType(String label, boolean timed) {
        this.label = label;
        this.timed = timed;
    }

    /** 供自测遍历全部道具，避免新增道具时漏测。 */
    public static PowerUpType[] all() {
        return values();
    }
}
