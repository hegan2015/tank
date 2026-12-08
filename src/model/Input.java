package model;

/**
 * 每帧的输入快照。
 *
 * <p>UI 层把键盘状态翻译成这个值对象，{@link World#step} 内部消费。好处是
 * 「输入→逻辑」这条链路可被测试：给定 Input 序列，断言世界变化，不必模拟键盘。
 *
 * <p>同时按多个方向时取<b>最后按下的</b>（原版手感）。这个"栈"语义由 UI 维护，
 * {@link #dir} 只放最终结果，模型层不关心按了几个键。
 */
public final class Input {

    /** 本帧要移动的方向；{@code null} 表示不移动。 */
    public Dir dir;
    /** 是否按住开火。 */
    public boolean fire;
    /** 本帧是否按下暂停（边沿触发，不是"按住"）。 */
    public boolean pausePressed;
    /** 本帧是否按下确认（Enter，边沿触发）。 */
    public boolean confirmPressed;
    /** 本帧是否按下静音（M，边沿触发）。 */
    public boolean mutePressed;
    /** 本帧是否按下切换调试信息（F1，边沿触发）。 */
    public boolean debugPressed;
    /** 本帧是否刚按下「上」（边沿触发）。标题菜单用它选人数，游玩态不消费：
     *  游玩中的移动是持续量 {@link #dir}，拿它当菜单输入会让一次按键被多个
     *  逻辑帧重复消费。 */
    public boolean upPressed;
    /** 本帧是否刚按下「下」（边沿触发），语义同 {@link #upPressed}。 */
    public boolean downPressed;

    /** 全空输入，作为默认值。 */
    public static final Input NONE = new Input();

    public void clear() {
        dir = null;
        fire = false;
        pausePressed = false;
        confirmPressed = false;
        mutePressed = false;
        debugPressed = false;
        upPressed = false;
        downPressed = false;
    }

    public void copyFrom(Input o) {
        dir = o.dir;
        fire = o.fire;
        pausePressed = o.pausePressed;
        confirmPressed = o.confirmPressed;
        mutePressed = o.mutePressed;
        debugPressed = o.debugPressed;
        upPressed = o.upPressed;
        downPressed = o.downPressed;
    }

    /** 清掉边沿触发标志，避免一次按键被多个逻辑帧消费。 */
    public void clearEdges() {
        pausePressed = false;
        confirmPressed = false;
        mutePressed = false;
        debugPressed = false;
        upPressed = false;
        downPressed = false;
    }

    @Override public String toString() {
        return "Input[dir=" + dir + " fire=" + fire + "]";
    }
}
