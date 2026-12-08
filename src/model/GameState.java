package model;

/**
 * 玩家可见的游戏状态（需求 §5 状态机）。
 *
 * <p>{@link #logicRuns()} 是关键：只有 {@link #PLAYING} 状态下实体才会移动。
 * 需求 A15「暂停时逻辑时间不前进」就是靠它实现的——这比在每个 update 方法里
 * 判断 {@code if (paused)} 更难写错。
 */
public enum GameState {

    /** 标题画面，等待 Enter。 */
    TITLE,
    /** 关卡开场 "STAGE N"，只走计时。 */
    STAGE_INTRO,
    /** 正常游玩。 */
    PLAYING,
    /** 暂停：逻辑不推进。 */
    PAUSED,
    /** 通关过场，2s 后进入下一关。 */
    STAGE_CLEAR,
    /** 失败（基地被毁或命尽）。 */
    GAME_OVER,
    /** 全部 {@link Tuning#STAGE_COUNT} 关通关。 */
    ALL_CLEAR;

    /** 该状态下实体是否推进。 */
    public boolean logicRuns() {
        return this == PLAYING;
    }

    /** 该状态下是否接受 P/Esc 暂停。 */
    public boolean pausable() {
        return this == PLAYING || this == PAUSED;
    }
}
