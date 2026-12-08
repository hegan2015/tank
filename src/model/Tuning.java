package model;

/**
 * 全部可调数值的唯一出处。
 *
 * <p>约定：model 包内其他类<b>不得</b>出现与游戏平衡相关的字面量（速度、时长、
 * 分数、尺寸等），一律引用本类常量。这样调参只改一处，且自测可以对本类断言。
 *
 * <p>数值依据见 {@code docs/04-detailed-design.md} §1。
 */
public final class Tuning {

    private Tuning() {}

    // ---------------------------------------------------------------- 网格与尺寸
    /** 大格边长（像素）。关卡数据的书写粒度。 */
    public static final int TILE = 16;
    /** 小格边长（像素）。碰撞与砖墙破坏的粒度。 */
    public static final int CELL = 8;
    /** 战场每边大格数。 */
    public static final int TILES = 13;
    /** 战场每边小格数。 */
    public static final int CELLS = TILES * TILE / CELL;
    /** 战场边长（像素）。 */
    public static final int FIELD = TILES * TILE;

    /** 坦克边长。恰好覆盖 2×2 小格。 */
    public static final int TANK_SIZE = 16;
    /** 子弹边长。 */
    public static final int BULLET_SIZE = 6;
    /** 基地每边大格数。2×2 大格 = 32×32 像素，忠于 FC 原版。 */
    public static final int BASE_TILES = 2;

    // ---------------------------------------------------------------- 生成点
    /**
     * 三个敌人生成点的左上角 tile 坐标，每个点占 2×2 小格（cell）。
     *
     * <p>2 个 cell = 1 tile = 16px，正好是坦克尺寸，与原版一致。因此生成点
     * 宽 1 tile，三点的中心落在 x = 8 / 104 / 200，关于战场中线（104）对称。
     * 右点能取 12 而不是 11，也正因为只占 1 格宽。
     */
    public static final int SPAWN_TILES = 1;
    public static final int SPAWN_LEFT_TX = 0;
    public static final int SPAWN_MID_TX = 6;
    public static final int SPAWN_RIGHT_TX = 12;
    public static final int SPAWN_TY = 0;

    /** 转向吸附的最大距离（半格）。超过则放弃吸附，避免瞬移感。 */
    public static final double SNAP_THRESHOLD = CELL / 2.0;

    /** 子弹扫掠检测的单步上限（像素）。必须小于最小阻挡物（cell 8px）的一半。 */
    public static final double BULLET_SWEEP_STEP = 2.0;

    /**
     * 一发子弹最多摧毁多少个砖 cell。
     *
     * <p>一块地形 tile = 2×2 个 cell，所以 4 发才能打空一整块砖 —— 这是原版手感
     * （需求 C2）。设成 4 会退化成"一炮打掉整块"，缺口也就不存在了。
     */
    public static final int BRICK_CELLS_PER_HIT = 1;

    /**
     * 满级玩家一发子弹最多摧毁多少个钢 cell。
     *
     * <p>同理，一块钢 2×2 cell，2 发打空一整块。未满级时该值不生效（打不掉）。
     */
    public static final int STEEL_CELLS_PER_HIT = 2;
    /** 坦克贴墙逼近的步长（像素）。 */
    public static final double TANK_MOVE_STEP = 0.5;

    // ---------------------------------------------------------------- 玩家
    /** 玩家移速。45 px/s — 原版 60 帧里 48 帧各走 1px（bc.asm:4712-4721 门控）。 */
    public static final double PLAYER_SPEED = 45.0;
    public static final double PLAYER_BULLET_SLOW = 240.0;
    public static final double PLAYER_BULLET_FAST = 380.0;
    public static final int PLAYER_MAX_BULLETS_LOW = 1;
    public static final int PLAYER_MAX_BULLETS_HIGH = 2;
    /**
     * 开局命数。<b>全项目唯一起点</b>：{@link Settings#DEFAULT_LIVES} 引用本常量，
     * 设置面板与 {@code .settings} 存档都在它之上做覆盖，不再有第二处字面量。
     *
     * <p><b>5 是有意的偏离</b>。原版为 3（bc.asm:674-676 {@code LDA #3 / STA Player1_Lives}），
     * 本作按桌面休闲场景取 5，见 README「已知偏差」。要回到原版体验改这一处即可，
     * 但自测 {@code TestWorld} 里的期望值是<b>写死的字面量 5</b>，改这里必然报错——
     * 那是刻意的：常量自己证明自己等于没测（历史上踩过，见 README 变异测试表）。
     */
    public static final int PLAYER_LIVES = 5;
    public static final double PLAYER_RESPAWN_DELAY = 1.0;
    public static final double PLAYER_INVULN = 3.0;
    public static final int STAR_MAX = 3;
    /** 达到该星级后，玩家子弹可摧毁钢墙。 */
    public static final int STAR_STEEL_LEVEL = 3;

    /**
     * 按住开火键的连发间隔（秒）。
     *
     * <p><b>这是有意的、偏离原版的选择。</b>原版读 {@code Joypad1_Differ}
     * （bc.asm:3588-3591：{@code (~上一帧) AND 本帧}），只有「刚按下」那一帧
     * 非零，因此原版必须反复点按，按住不放只出一发。
     *
     * <p>本作要求「按住即连发」，所以改成按住每帧尝试、由本间隔限速：
     * 太快（比如每帧都发）会变成手感失控的倾泻，太慢又像卡弹。0.35s 是项目
     * 早期版本就在用的节奏（约每秒 2.9 发），配合「同屏弹数」正好。
     *
     * <p>真正的密度上限仍是 {@link Tank#maxBullets 同屏弹数}：本间隔只管
     * 两次尝试之间至少隔多久，子弹没腾出位置时开火会被直接拦下。
     */
    public static final double PLAYER_FIRE_CD = 0.35;

    /** 玩家出生点：tile (4,12) 左上角 → 像素。 */
    public static final int PLAYER_SPAWN_TX = 4;
    public static final int PLAYER_SPAWN_TY = 12;

    /**
     * 玩家2 出生点：tile (9,12)，与玩家1 关于基地轴对称。
     *
     * <p>基地占 (6,11)-(7,12)，tile 5 与 tile 8 是护墙砖，因此紧邻基地的
     * 可站立空位是 4 和 9。{@code TestStage} 会逐关校验这两格为空。
     */
    public static final int PLAYER2_SPAWN_TX = 9;

    /** 参战人数上限（同屏双人）。 */
    public static final int MAX_PLAYERS = 2;

    // ---------------------------------------------------------------- 敌人
    public static final int ENEMY_MAX_ON_FIELD = 4;
    public static final int ENEMY_PER_STAGE = 20;
    /** 每关「道具兵」（闪红、掉落道具的敌人）数量。原版为 3 辆。 */
    public static final int POWERUP_CARRIER_COUNT = 3;
    /**
     * 重选目标的概率分母：原版 {@code Check_TileReach} 的 {@code Get_Random_A & $F}
     * （probe/bc.asm:4803-4805），即 1/16。
     *
     * <p>配合「8px 格点对齐」这一前置条件，敌人会一条直线走到底、走到格点才偶尔
     * 改主意。原先的 {@code ENEMY_THINK_MIN/MAX}（每 0.4~1.1 秒无条件重选）已删除。
     */
    public static final int AI_RETARGET_ONE_IN = 16;
    /**
     * 小幅改向的概率分母：原版 {@code Get_RandomStatus}（probe/bc.asm:4941-4944）
     * 的 {@code AND #1; BEQ}——1/2 概率只把方向转 ±1，1/2 概率才重选目标。
     */
    public static final int AI_SMALL_TURN_ONE_IN = 2;
    /**
     * 撞墙后走「随机换向」分支的占比分母：原版 {@code AND #3; BEQ CheckTile_Check_Obj}
     * （bc.asm:4890-4896）——1/4 走格点分支，3/4 走随机改向。
     */
    public static final int AI_BLOCKED_ONE_IN = 4;
    /**
     * 重选目标的兜底超时（秒）。<b>本项目自加，原版没有</b>。
     *
     * <p>原版用整数像素，{@code Tank_X & 7} 必然周期性成立；本作按 0.5px 步进，
     * 速度倍率一旦让坐标落不到 8 的整数倍，「格点对齐」就永不成立，敌人会一路
     * 撞墙到死。留这个兜底保证方向至少每 2 秒能更新一次。
     */
    public static final double AI_RETARGET_TIMEOUT = 2.0;
    /**
     * 原版 {@code Respawn_Delay = 190 - 4*关卡号}（probe/bc.asm:790-800），单位秒。
     *
     * <p>它不是生成延迟，而是 AI 的目标阶段阈值分母——见
     * {@link Brain#phase(int, double)}。关卡越深，分子越小，敌人越早开始攻基地。
     */
    public static final int AI_RESPAWN_DELAY_BASE = 190;
    public static final int AI_RESPAWN_DELAY_PER_STAGE = 4;
    /** 连续被阻挡多少次后强制换向。 */
    public static final int AI_STUCK_LIMIT = 2;

    // ---------------------------------------------------------------- 生成
    public static final double SPAWN_BLINK = 1.0;
    public static final double SPAWN_RETRY = 0.5;
    public static final double SPAWN_INTERVAL = 1.2;
    /** 道具兵从队列的前 N 辆中挑出，保证不会全挤在末尾。 */
    public static final int CARRIER_POOL = 16;

    // ---------------------------------------------------------------- 道具
    public static final double POWERUP_LIFETIME = 20.0;
    public static final double POWERUP_BLINK_HZ = 2.0;
    public static final double SHOVEL_DURATION = 20.0;
    public static final double SHOVEL_BLINK_LAST = 3.0;
    public static final double CLOCK_DURATION = 5.0;
    /**
     * 头盔：玩家无敌时长。
     *
     * <p>数值恰好与 {@link #CLOCK_DURATION} 相同，但<b>语义独立</b>：调整时钟时长
     * 不该连带改变头盔效果。原先借用 CLOCK_DURATION 是耦合错误。
     */
    public static final double HELMET_DURATION = 5.0;
    public static final int POWERUP_SCORE = 500;

    /**
     * 奖命分数阈值：每累计这么多分奖励 1 条命（原版 20000 分奖命）。
     *
     * <p>用「累计分 / 阈值」的整数部分与已发放次数比较，而不是在加分时判断
     * {@code score == 阈值}：一次拿高分（如手雷后连击、通关奖励）可能直接跨过
     * 阈值，等值判断会漏发。
     */
    public static final int EXTRA_LIFE_SCORE = 20000;
    /** 道具找空位的最大尝试次数，防止死循环。 */
    public static final int POWERUP_SPAWN_ATTEMPTS = 200;

    // ---------------------------------------------------------------- 状态机计时
    public static final double INTRO_DURATION = 2.0;
    public static final double CLEAR_DURATION = 2.0;
    public static final double GAMEOVER_FREEZE = 1.5;
    /** 逻辑固定步长（秒）。 */
    public static final double STEP = 1.0 / 60.0;

    // ---------------------------------------------------------------- 关卡
    public static final int STAGE_COUNT = 35;
    /** 通关第 n 关的分数系数：1000 × n。 */
    public static final int STAGE_CLEAR_SCORE_UNIT = 1000;

    // ---------------------------------------------------------------- 冰面
    /** 冰上滑行的初速度系数（相对玩家速度）。 */
    public static final double ICE_SLIDE_FACTOR = 0.6;
    /** 冰上滑行的减速度（px/s²）。 */
    public static final double ICE_SLIDE_DECEL = 300.0;
}
