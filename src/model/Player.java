package model;

/**
 * 一个玩家的全部私有状态：坦克实体、剩余命数、星级、复活倒计时。
 *
 * <p>为什么要把这四样打包成一个槽位，而不是在 {@link World} 里开两套平行字段：
 * 双人模式下每一项都是<b>按玩家独立</b>的（各自掉星、各自扣命、各自复活），
 * 平行字段一旦漏改一处，就会出现"玩家2 掉星把玩家1 的星清了"这类串味 bug。
 * 收进槽位后，遍历 {@code players} 一次就把所有玩家的状态按同一套规则处理了。
 *
 * <p>{@link #tank} 可以为 {@code null}：玩家阵亡后坦克对象被移除，但命还在，
 * 等 {@link #respawnTimer} 归零再重新生成。这个"实体与存活分离"的设计沿用自
 * 单人版本，双人只是把它复制到槽位里。
 */
public final class Player {

    /** 玩家序号：0 = 玩家1，1 = 玩家2。渲染配色与键位都按它区分。 */
    public final int index;

    /** 出生点 tile（左上角）。玩家1 在基地左侧，玩家2 在右侧，关于基地对称。 */
    public final int spawnTx;
    public final int spawnTy;

    /** 当前在场的坦克；阵亡待复活期间为 {@code null}。 */
    public Tank tank;

    /** 剩余命数（不含在场这一条）。 */
    public int lives;

    /** 当前星级，死亡归零（除非设置项 retainStar）。 */
    public int star;

    /** 复活倒计时（秒）；{@code > 0} 表示正在等复活。 */
    public double respawnTimer;

    /**
     * 开火冷却剩余时间（秒），由 {@link Tuning#PLAYER_FIRE_CD} 重置。
     *
     * <p>本项目<b>有意偏离原版</b>：原版读 {@code Joypad1_Differ}
     * （bc.asm:3588-3591），只认按键刚按下那一帧，按住不出第二发。
     * 这里改成「按住即连发、由冷却限速」，更符合本作的按键手感预期；
     * 真正的密度上限仍由坦克的 {@code maxBullets}（同屏弹数）把关。
     */
    public double fireCooldown;

    public Player(int index, int spawnTx, int spawnTy) {
        this.index = index;
        this.spawnTx = spawnTx;
        this.spawnTy = spawnTy;
    }

    /** 是否已彻底出局（命尽且不在场）。双人模式下另一名玩家仍可继续。 */
    public boolean isOut() {
        return lives <= 0 && tank == null;
    }

    @Override public String toString() {
        return "Player" + (index + 1) + "[lives=" + lives + " star=" + star
                + (tank == null ? " 待复活" : " 在场") + "]";
    }
}
