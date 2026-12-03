package model;

/**
 * 游戏事件。World 只登记事件，不播放音效——模型层不依赖音频。
 *
 * <p>UI 每帧 {@link World#drainEvents()} 后逐条播放对应音效。这样
 * 「音效设备不可用」不会影响内核，事件序列本身也能被自测断言。
 */
public enum GameEvent {
    /** 开炮。 */
    FIRE,
    /** 打在砖上。 */
    HIT_BRICK,
    /** 打在钢上。 */
    HIT_STEEL,
    /** 有坦克被击毁。 */
    EXPLODE,
    /** 拾取道具。 */
    PICKUP,
    /** 关卡开始。 */
    STAGE_START,
    /** 基地被摧毁。 */
    BASE_DESTROYED,
    /** 通关一关。 */
    STAGE_CLEAR,
    /** 玩家阵亡。 */
    PLAYER_DIED,
    /** 累计分跨过奖命阈值，奖励 1 条命。 */
    EXTRA_LIFE,

    /** 全员命尽，进入 GAME OVER。原版是三声部 jingle（槽 24/25/26）。 */
    GAME_OVER,
    /** 游戏暂停。原版槽 0。 */
    PAUSE,
    /** 场上出现道具（区别于 {@link #PICKUP} 拾取时）。原版槽 9。 */
    POWERUP_APPEAR,
    /** 坦克在冰面上开始打滑。原版槽 16。 */
    ICE_SLIDE,
    /** 子弹打在装甲坦克上但没打穿（掉一格血未死）。原版槽 14。 */
    ARMOUR_RICOCHET
}
