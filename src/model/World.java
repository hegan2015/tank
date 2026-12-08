package model;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 世界总控：持有全部实体与状态机，是内核唯一对外的门面。
 *
 * <p>设计要点（详见 {@code docs/03-architecture.md}）：
 * <ul>
 *   <li><b>固定步长</b>：{@link #step} 永远推进 {@link Tuning#STEP} 秒，
 *       UI 端累积真实时间后多次调用。这样物理表现与帧率无关。</li>
 *   <li><b>状态门控</b>：只有 {@link GameState#logicRuns()} 为真时才推进实体，
 *       暂停因此天然不消耗逻辑时间。</li>
 *   <li><b>零 GUI 依赖</b>：不引用任何 awt/swing 类型，可在无头环境完整测试。</li>
 * </ul>
 */
public final class World {

    // ---------------------------------------------------------------- 实体
    private Grid grid = new Grid();
    private final List<Tank> tanks = new ArrayList<>();
    private final List<Bullet> bullets = new ArrayList<>();
    private final List<Effect> effects = new ArrayList<>();
    private final List<PowerUp> powerUps = new ArrayList<>();

    /** 待播放事件，UI 每帧取走。 */
    private final List<GameEvent> events = new ArrayList<>();

    /** 玩家槽位：单人 1 个，双人 2 个。见 {@link Player} 的类注释。 */
    private final List<Player> players = new ArrayList<>();

    // ---------------------------------------------------------------- 状态
    private GameState state = GameState.TITLE;
    private int stage = 1;
    private double stateTimer;
    private double globalTime;
    /** 本关已过秒数，供 AI 的三段式目标切换使用（原版 Seconds_Counter）。 */
    private double stageTime;

    private final Scoring scoring;
    private final Random rng;
    private final boolean scoringEnabled;
    private final Settings settings = new Settings();
    private EnemySpawner spawner;
    /** 本局是否刷新了最高分（供结算画面提示）。 */
    private boolean newRecord;
    /**
     * 标题菜单光标：0 = 1 PLAYER，1 = 2 PLAYERS。
     *
     * <p>原版是 {@code CursorPos}（bc.asm:123），三项菜单 0..2 用 SELECT 循环
     * （1861 {@code INC CursorPos} / 1887-1891 到 3 归零），光标本体是一辆坦克
     * 精灵，纵向位置 = {@code CursorPos × 16}（{@code CurPos_To_PixelCoord}，
     * 1962-1971）。本移植有两点差异，都是被迫的：
     * <ul>
     *   <li>第三项 CONSTRUCTION（掩关建造关卡）本工程没有对应玩法，故只做两项；</li>
     *   <li>原版靠 SELECT 键循环，键盘没有这个键，改成方向键**直选**——
     *       上=单人、下=双人，与原版「光标行号 = 人数 - 1」的语义等价。</li>
     * </ul>
     */
    private int menuCursor;
    /**
     * 本关老鹰基地是否已被打爆。
     *
     * <p>必须单独留这个标记，而不是让渲染层去读 grid：{@link #destroyBase()} 会把基地
     * 那 2×2 格清成 EMPTY，渲染层从地形里就再也读不到 BASE，于是画不出"废墟"。
     * 原版同样是靠全局变量 {@code HQ_Status} 驱动废墟图的
     * （bc.asm:6668-6677：{@code CMP #$C8} 命中基地后读 {@code HQ_Status}，
     * 非零则进爆炸动画并 {@code JSR Draw_Destroyed_HQ}），这里等价。
     */
    private boolean baseDestroyed;

    // ---------------------------------------------------------------- 限时效果
    private double freezeTimer;      // 时钟：敌人冻结
    private double shovelTimer;      // 铁锹：护墙变钢

    public World(Path highScoreFile, long seed) {
        this.scoring = new Scoring(highScoreFile);
        this.rng = new Random(seed);
        this.scoringEnabled = true;
        // 设置与最高分同目录。必须在 resetToTitle 之前载入：
        // resetToTitle 会把 settings.lives() 写进 lives，晚一步就会用默认值开局。
        if (highScoreFile != null) {
            Path dir = highScoreFile.toAbsolutePath().getParent();
            if (dir != null) settings.attachHome(dir);
        }
        resetToTitle();
    }

    /**
     * 测试用：不落盘、可指定种子。
     *
     * <p>刻意不调用 {@code settings.attachHome}：测试实例既不读也不写
     * {@code .settings}，否则用例结果会随开发者本机的设置文件变化，
     * 断言就失去意义。
     */
    public World(long seed) {
        this.scoring = new Scoring((Path) null);
        this.rng = new Random(seed);
        this.scoringEnabled = false;
        resetToTitle();
    }

    // ================================================================ 只读访问

    public Grid grid() { return grid; }
    public List<Tank> tanks() { return tanks; }
    public List<Bullet> bullets() { return bullets; }
    public List<Effect> effects() { return effects; }
    public List<PowerUp> powerUps() { return powerUps; }
    public GameState state() { return state; }
    public int stage() { return stage; }
    /** 玩家1 的剩余命数。双人模式下玩家2 用 {@link #lives(int)} 取。 */
    public int lives() { return lives(0); }
    /** 指定玩家的剩余命数。 */
    public int lives(int i) { return players.get(i).lives; }
    /** 玩家1 的星级。双人模式下玩家2 用 {@link #star(int)} 取。 */
    public int star() { return star(0); }
    /** 指定玩家的星级。 */
    public int star(int i) { return players.get(i).star; }
    public int score() { return scoring.score(); }
    public int highScore() { return scoring.highScore(); }
    /** 老鹰基地是否已被打爆（决定渲染完好鹰徽还是废墟）。 */
    public boolean baseDestroyed() { return baseDestroyed; }
    public double stateTimer() { return stateTimer; }
    public double globalTime() { return globalTime; }
    /** 玩家1 的坦克。双人模式下玩家2 用 {@link #player(int)} 取。 */
    public Tank player() { return player(0); }
    /** 指定玩家的坦克；阵亡待复活期间为 {@code null}。 */
    public Tank player(int i) { return players.get(i).tank; }
    /** 参战人数（1 或 2）。 */
    public int playerCount() { return players.size(); }
    /** 标题菜单光标（0 = 单人，1 = 双人），渲染层据此画坦克光标的位置。 */
    public int menuCursor() { return menuCursor; }

    /**
     * 移动标题菜单光标并**立即落到设置上**。
     *
     * <p>之所以不等到确认再写 {@code settings}：HUD/标题渲染读的就是
     * {@code settings.twoPlayer()}（Renderer 1305-1310），若只在开局时写一次，
     * 光标移动与画面上的人数提示就会各说各话。
     */
    public void setMenuCursor(int idx) {
        menuCursor = Math.max(0, Math.min(MENU_ITEMS - 1, idx));
        settings.setPlayers(menuCursor + 1);
    }

    /** 菜单项数：1 PLAYER / 2 PLAYERS（原版的 CONSTRUCTION 需要掩关玩法，未移植）。 */
    public static final int MENU_ITEMS = 2;
    /** 指定玩家的完整槽位。 */
    public Player playerSlot(int i) { return players.get(i); }
    /** 按坦克对象反查玩家槽位；不是玩家坦克返回 {@code null}。 */
    public Player slotOf(Tank t) {
        if (t == null || !t.isPlayer) return null;
        for (Player p : players) if (p.tank == t) return p;
        return null;
    }
    public Settings settings() { return settings; }
    /** 本局是否刷新了最高分（结算画面据此显示「新纪录」）。 */
    public boolean newRecord() { return newRecord; }
    public EnemySpawner spawner() { return spawner; }
    public double freezeTimer() { return freezeTimer; }
    public double shovelTimer() { return shovelTimer; }
    /** 玩家1 的复活倒计时。双人模式下玩家2 用 {@link #respawnTimer(int)} 取。 */
    public double respawnTimer() { return respawnTimer(0); }
    /** 指定玩家的复活倒计时；{@code 0} 表示不在等待复活。 */
    public double respawnTimer(int i) { return players.get(i).respawnTimer; }

    /** 场上存活敌人数。 */
    public int enemiesAlive() {
        int n = 0;
        for (Tank t : tanks) if (!t.isPlayer && t.alive) n++;
        return n;
    }

    /** HUD「剩余敌人」= 未出场 + 场上存活。原版算法。 */
    public int enemiesRemaining() {
        // TITLE / GAME_OVER 等非关卡态下 spawner 为 null（见 resetToTitle），
        // 标题画面也要画 HUD，这里不能直接解引用。
        return (spawner == null ? 0 : spawner.remainingToSpawn()) + enemiesAlive();
    }

    /** 取走并清空事件列表。 */
    public List<GameEvent> drainEvents() {
        List<GameEvent> out = new ArrayList<>(events);
        events.clear();
        return out;
    }

    void emit(GameEvent e) {
        events.add(e);
    }

    void addEnemy(Tank e) {
        // 生产路径的唯一入口：在这里套倍率，敌人生成与调试添加都能覆盖。
        e.applySpeedScale(settings.speedScale());
        if (e.aiSlot < 0) e.aiSlot = claimEnemySlot();
        tanks.add(e);
    }

    /**
     * 取最小空闲 AI 槽位（{@code 0..ENEMY_MAX_ON_FIELD-1}）。
     *
     * <p>槽位必须稳定：原版靠槽序号奇偶分流追击目标（bc.asm:5196-5207），
     * 若改用 {@code tanks} 列表下标，敌人会随生成/清理中途换目标。
     */
    private int claimEnemySlot() {
        boolean[] used = new boolean[Tuning.ENEMY_MAX_ON_FIELD];
        int alive = 0;
        for (Tank t : tanks) {
            if (t.isPlayer || !t.alive) continue;
            alive++;
            if (t.aiSlot >= 0 && t.aiSlot < used.length) used[t.aiSlot] = true;
        }
        for (int i = 0; i < used.length; i++) {
            if (!used[i]) return i;
        }
        // 理论上到不了（同屏上限就是槽位数）；真到了也不返回 -1，免得永远分不到槽
        return alive % Math.max(1, used.length);
    }

    /**
     * 把当前速度倍率重新套到场上所有坦克。
     *
     * <p>运行时改设置必须调用，否则已经在场上的坦克仍用旧速度，
     * 玩家会看到"新出的敌人快、老的敌人慢"这种不一致。
     */
    public void reapplySpeedScale() {
        for (Tank t : tanks) t.applySpeedScale(settings.speedScale());
    }

    /**
     * 正在游玩则暂停；其它状态原样不动。
     *
     * <p>供设置面板这类模态界面使用：面板会挡住画面，但逻辑线程仍按固定步长推进，
     * 不暂停等于让玩家在看不见战场的情况下挨打。写成"仅 PLAYING 才改"而不是
     * 无条件置 PAUSED，是为了不把 STAGE_INTRO / STAGE_CLEAR 这类过场打断——
     * 那些状态本来就不推进实体，pause 了反而卡住过场计时。
     *
     * @return 是否真的切换了状态（调用方据此决定是否恢复）
     */
    public boolean pauseIfPlaying() {
        if (state != GameState.PLAYING) return false;
        state = GameState.PAUSED;
        return true;
    }

    /**
     * 仅在暂停中才恢复游玩，返回是否真的恢复了。
     *
     * <p>与 {@link #pauseIfPlaying()} 配对使用。之所以不无条件置 PLAYING，
     * 是因为模态面板打开期间状态可能已被别的路径改掉（例如面板里触发了重开），
     * 盲目恢复会把 TITLE / GAME_OVER 强行变成 PLAYING。
     */
    public boolean resumeIfPaused() {
        if (state != GameState.PAUSED) return false;
        state = GameState.PLAYING;
        return true;
    }

    /**
     * 运行中直接改命数并立即生效（调试/热调参用）。
     *
     * <p>同时写入 {@link Settings}，这样后续关卡与重开也沿用新值；
     * 否则玩家调到 8 命，过一关又变回 5，看起来像设置没生效。
     */
    public void setLivesNow(int v) {
        settings.setLives(v);
        for (Player p : players) {
            // 已出局的玩家不给"复活命"：否则热调命数会让阵亡者凭空回来。
            if (!p.isOut() || p.tank != null) p.lives = settings.lives();
        }
    }

    // ================================================================ 生命周期

    /** 回到标题画面。 */
    public void resetToTitle() {
        state = GameState.TITLE;
        menuCursor = settings.twoPlayer() ? 1 : 0;
        stateTimer = 0;
        globalTime = 0;
        stage = 1;
        newRecord = false;
        baseDestroyed = false;
        scoring.reset();
        clearEntities();
        spawner = null;
        resetPlayers();
    }

    /** 开始新游戏（从第 1 关）。 */
    public void startNewGame() {
        stage = 1;
        newRecord = false;
        scoring.reset();
        resetPlayers();
        beginStage(1);
    }

    /**
     * 按当前设置重建玩家槽位（人数可能被设置面板改过）。
     *
     * <p>槽位必须整体重建而不是就地改 {@code lives}：人数从 2 降到 1 时要丢掉
     * 玩家2 的全部状态，否则他那份星/命会残留在列表里继续参与规则判定。
     */
    private void resetPlayers() {
        players.clear();
        int n = settings.players();
        for (int i = 0; i < n; i++) {
            Player p = new Player(i,
                    i == 0 ? Tuning.PLAYER_SPAWN_TX : Tuning.PLAYER2_SPAWN_TX,
                    Tuning.PLAYER_SPAWN_TY);
            p.lives = settings.lives();
            p.star = 0;
            p.respawnTimer = 0;
            players.add(p);
        }
    }

    /** 装载某关并进入开场。 */
    private void beginStage(int stageNo) {
        // 人数可能在设置面板改过（debugJumpToStage 等路径不经 startNewGame），
        // 这里统一对齐，保证"槽位数量"与"当前设置"在任何开局路径下都一致。
        if (players.size() != settings.players()) resetPlayers();
        this.stage = stageNo;
        grid = StageData.load(stageNo);
        stageTime = 0;
        baseDestroyed = false;
        clearEntities();
        freezeTimer = 0;
        shovelTimer = 0;
        spawner = new EnemySpawner(stageNo, rng);
        for (Player p : players) {
            p.respawnTimer = 0;
            spawnPlayer(p);
        }
        state = GameState.STAGE_INTRO;
        stateTimer = Tuning.INTRO_DURATION;
        emit(GameEvent.STAGE_START);
    }

    private void clearEntities() {
        tanks.clear();
        bullets.clear();
        effects.clear();
        powerUps.clear();
        for (Player p : players) p.tank = null;
    }

    private void spawnPlayer(Player slot) {
        Tank p = Tank.player(slot.spawnTx * Tuning.TILE,
                slot.spawnTy * Tuning.TILE);
        p.playerIndex = slot.index;
        p.applyStar(slot.star);
        p.applySpeedScale(settings.speedScale());
        p.invulnTimer = Tuning.PLAYER_INVULN;
        tanks.add(p);
        slot.tank = p;
    }

    /**
     * 出生点是否空着（地形可站 + 没被别的坦克占）。
     *
     * <p>出生 {TANK_SIZE} 与一格 tile 同为 16px，出生矩形恰好是一格，
     * 所以这里直接用坦克矩形判定即可，不必另算偏移。
     */
    private boolean spawnAreaFree(Player slot) {
        Rect r = new Rect(slot.spawnTx * Tuning.TILE, slot.spawnTy * Tuning.TILE,
                Tuning.TANK_SIZE, Tuning.TANK_SIZE);
        return Collision.tankCanOccupy(grid, tanks, r, null);
    }

    // ================================================================ 主循环

    /**
     * 推进一帧。固定步长，与调用频率无关。
     *
     * <p>顺序：状态机 → （若在游玩）实体 → 清理。清理放最后，避免遍历中删除
     * 导致 ConcurrentModificationException。
     *
     * <p><b>输入按位置对应玩家</b>：{@code inputs[0]} 驱动玩家1，{@code inputs[1]}
     * 驱动玩家2。写成可变参数而不是固定两个形参，是为了让单人调用
     * {@code step(in)} 保持原样——既有的 300 多个用例因此一行都不用改。
     * 传得比玩家少时，缺的玩家当作"无输入"；传得比玩家多时多出的忽略。
     *
     * <p>状态机用的边沿键（暂停/确认）取<b>所有玩家输入的或</b>：双人时谁按
     * 暂停都能停，符合同屏双人的直觉。
     */
    public void step(Input... inputs) {
        Input any = mergeEdges(inputs);
        updateStateMachine(any);

        if (state.logicRuns()) {
            // 逻辑时间只在游玩态前进：需求 A15「暂停时逻辑时间不前进」。
            // 无条件递增会让暂停帧也推进道具闪烁相位，A15 就无法成立。
            globalTime += Tuning.STEP;
            stageTime += Tuning.STEP;
            updateTimedEffects();
            updatePlayers(inputs);
            updateEnemies();
            updateSpawner();
            updateBullets();
            updatePowerUps();
        }
        updateEffects();
        cleanup();
    }

    /**
     * 把各玩家的边沿按键合并成一份"全局输入"，供状态机消费。
     *
     * <p>只合并边沿标志，不合并 {@code dir}/{@code fire}：那两个是每玩家独立的，
     * 合并了会让玩家2 按住开火时玩家1 也跟着打。
     */
    private static Input mergeEdges(Input... inputs) {
        if (inputs == null || inputs.length == 0) return Input.NONE;
        if (inputs.length == 1 && inputs[0] != null) return inputs[0];
        Input out = new Input();
        for (Input in : inputs) {
            if (in == null) continue;
            out.pausePressed |= in.pausePressed;
            out.confirmPressed |= in.confirmPressed;
            out.mutePressed |= in.mutePressed;
            out.debugPressed |= in.debugPressed;
            out.upPressed |= in.upPressed;
            out.downPressed |= in.downPressed;
        }
        return out;
    }

    // ---------------------------------------------------------------- 状态机

    private void updateStateMachine(Input in) {
        switch (state) {
            case TITLE -> {
                // 方向键直选人数（见 menuCursor 注释）。这里用边沿量而不用 in.dir：
                // dir 是持续量，标题画面玩家不移动，且一次按键会跨多个逻辑帧重复消费。
                if (in.upPressed) {
                    setMenuCursor(0);
                } else if (in.downPressed) {
                    setMenuCursor(1);
                }
                if (in.confirmPressed) {
                    startNewGame();
                }
            }
            case STAGE_INTRO -> {
                stateTimer -= Tuning.STEP;
                if (stateTimer <= 0) {
                    state = GameState.PLAYING;
                    stateTimer = 0;
                }
            }
            case PLAYING -> {
                if (in.pausePressed) {
                    state = GameState.PAUSED;
                    emit(GameEvent.PAUSE);
                }
            }
            case PAUSED -> {
                if (in.pausePressed) {
                    state = GameState.PLAYING;
                }
            }
            case STAGE_CLEAR -> {
                stateTimer -= Tuning.STEP;
                if (stateTimer <= 0) {
                    advanceStage();
                }
            }
            case GAME_OVER -> {
                stateTimer -= Tuning.STEP;
                if (stateTimer <= 0 && in.confirmPressed) {
                    resetToTitle();
                }
            }
            case ALL_CLEAR -> {
                stateTimer -= Tuning.STEP;
                if (stateTimer <= 0 && in.confirmPressed) {
                    resetToTitle();
                }
            }
        }
    }

    private void advanceStage() {
        if (stage >= Tuning.STAGE_COUNT) {
            state = GameState.ALL_CLEAR;
            stateTimer = 0;
            // 全通关也要落盘最高分：此前只有 gameOver 提交，
            // 打通全部 STAGE_COUNT 关的成绩反而不入榜——这是确认的缺陷。
            // 不写死关数（曾因 10→35 的扩容让这句说明变成假话）。
            commitRecord();
            return;
        }
        // 过关奖励：命数回满。放在这里而不是 beginStage，
        // 因为 beginStage 也被 startNewGame / debugJumpToStage 复用，语义不同。
        // 双人模式下两人都回满，包括已出局的那个——否则一方早早出局后就再也回不来。
        for (Player p : players) {
            p.lives = settings.lives();
            p.star = 0;
        }
        beginStage(stage + 1);
    }

    // ---------------------------------------------------------------- 限时效果

    private void updateTimedEffects() {
        if (freezeTimer > 0) {
            freezeTimer -= Tuning.STEP;
            if (freezeTimer < 0) freezeTimer = 0;
        }

        // 复活：每个玩家各自计时。双人模式下两人可能错开阵亡，
        // 用单一计时器会让后死的人被前一个人的倒计时"顶掉"。
        //
        // 倒计时结束后还要确认出生点空着：出生点可能正被敌坦克占着
        // （玩家在复活前一刻被顶掉命），此时强行出生会与对方重叠，
        // 而重叠状态下任何方向都不合法，坦克就永久卡死。
        // 所以这里每帧重试，等出生点空出来再放人。
        for (Player p : players) {
            if (p.respawnTimer > 0) {
                p.respawnTimer -= Tuning.STEP;
                if (p.respawnTimer < 0) p.respawnTimer = 0;
            }
            if (p.respawnTimer <= 0 && p.lives > 0 && p.tank == null && spawnAreaFree(p)) {
                spawnPlayer(p);
            }
        }

        if (shovelTimer > 0) {
            double before = shovelTimer;
            shovelTimer -= Tuning.STEP;
            if (shovelTimer <= 0) {
                shovelTimer = 0;
                // 钢墙变回砖墙
                restoreShovelWalls();
            } else if (before > Tuning.SHOVEL_BLINK_LAST && shovelTimer <= Tuning.SHOVEL_BLINK_LAST) {
                // 进入闪烁阶段，保持钢墙（渲染层读 shovelTimer 自己闪）
            }
        }
    }

    /** 铁锹范围内把 BASE 以外的钢墙恢复成砖墙。 */
    private void restoreShovelWalls() {
        for (int[] t : shovelTiles()) {
            if (Grid.isBaseTile(t[0], t[1])) continue;
            for (int cy = 0; cy < 2; cy++) {
                for (int cx = 0; cx < 2; cx++) {
                    int ccx = t[0] * 2 + cx;
                    int ccy = t[1] * 2 + cy;
                    if (grid.at(ccx, ccy) == TileType.STEEL) {
                        grid.set(ccx, ccy, TileType.BRICK);
                    }
                }
            }
        }
    }

    /**
     * 铁锹覆盖的 tile 集合：基地外框 4 列 × 3 行，去掉基地自身 4 格。
     *
     * <p>基地在 (6,11)-(7,12)，外框是 (5,10)-(8,12) 共 12 格，其中 4 格是基地，
     * 因此实际护墙 8 格。
     */
    public static int[][] shovelTiles() {
        int x0 = Grid.BASE_TX - 1;
        int y0 = Grid.BASE_TY - 1;
        int x1 = Grid.BASE_TX + Tuning.BASE_TILES;
        int y1 = Grid.BASE_TY + Tuning.BASE_TILES - 1;
        List<int[]> out = new ArrayList<>();
        for (int ty = y0; ty <= y1; ty++) {
            for (int tx = x0; tx <= x1; tx++) {
                if (Grid.isBaseTile(tx, ty)) continue;
                out.add(new int[]{tx, ty});
            }
        }
        return out.toArray(new int[0][]);
    }

    /** 把护墙变成钢墙（铁锹生效瞬间调用）。 */
    private void applyShovel() {
        for (int[] t : shovelTiles()) {
            for (int cy = 0; cy < 2; cy++) {
                for (int cx = 0; cx < 2; cx++) {
                    grid.set(t[0] * 2 + cx, t[1] * 2 + cy, TileType.STEEL);
                }
            }
        }
        shovelTimer = Tuning.SHOVEL_DURATION;
    }

    // ---------------------------------------------------------------- 玩家

    /** 按玩家顺序推进输入；{@code inputs} 比玩家少时，缺的玩家本帧不动。 */
    private void updatePlayers(Input... inputs) {
        for (int i = 0; i < players.size(); i++) {
            Input in = (inputs != null && i < inputs.length && inputs[i] != null)
                    ? inputs[i] : Input.NONE;
            updatePlayer(players.get(i), in);
        }
    }

    private void updatePlayer(Player slot, Input in) {
        // 连发间隔先走：放在坦克存活判定之前，玩家阵亡期间也照常倒计时，
        // 复活后不会因为死前的残留冷却而卡一下。
        if (slot.fireCooldown > 0) {
            slot.fireCooldown -= Tuning.STEP;
            if (slot.fireCooldown < 0) slot.fireCooldown = 0;
        }

        Tank p = slot.tank;
        if (p == null || !p.alive) return;

        if (p.invulnTimer > 0) {
            p.invulnTimer -= Tuning.STEP;
            if (p.invulnTimer < 0) p.invulnTimer = 0;
        }

        if (in.dir != null) {
            Collision.tryTurn(p, in.dir, grid, tanks);
            Collision.moveTank(p, Tuning.STEP, grid, tanks);
        }

        // 按住即连发，由 PLAYER_FIRE_CD 限速；同屏弹数不够时 Collision.fire
        // 返回 null，这一帧就不发、也不吃掉冷却，下一帧槽位一空立刻补上。
        if (in.fire && slot.fireCooldown <= 0) {
            Bullet b = Collision.fire(p, bullets);
            if (b != null) {
                slot.fireCooldown = Tuning.PLAYER_FIRE_CD;
                // ownerStar 已由 Bullet 构造器从 owner 继承，这里无需再赋值。
                emit(GameEvent.FIRE);
            }
        }
    }

    // ---------------------------------------------------------------- 敌人

    private void updateEnemies() {
        boolean frozen = freezeTimer > 0;
        for (Tank e : tanks) {
            if (e.isPlayer || !e.alive) continue;

            if (frozen) { e.frozen = true; continue; }
            e.frozen = false;

            // 目标阶段由本关秒数决定（原版 Get_RandomAim）
            Brain.Phase phase = Brain.phase(stage, stageTime);
            updateEnemyHeading(e, phase);

            if (e.wantDir != null) {
                Collision.tryTurn(e, e.wantDir, grid, tanks);
            }

            boolean moved = Collision.moveTank(e, Tuning.STEP, grid, tanks);
            if (!moved) onEnemyBlocked(e, phase);

            // 开火：对齐原版 Make_Enemy_Shot——每帧 1/32 概率，无冷却，
            // 射速上限由「同屏 1 发」约束（Tank.java:97）
            if (Brain.shouldFire(rng)) {
                Bullet b = Collision.fire(e, bullets);
                if (b != null) emit(GameEvent.FIRE);
            }
        }
    }

    /**
     * 按原版时机重选目标：<b>只在 8px 格点对齐时、以 1/16 概率</b>才重选
     * （{@code Check_TileReach}，probe/bc.asm:4794-4806）。
     *
     * <p>这条门控决定了原版的手感——敌人一条直线走到底，走到格点才偶尔改主意。
     * 另有 {@link Tuning#AI_RETARGET_TIMEOUT} 兜底，防止坐标永远落不到格点时
     * 敌人一路撞墙到死。
     */
    private void updateEnemyHeading(Tank e, Brain.Phase phase) {
        if (e.aiHold) return;
        e.retargetTimer += Tuning.STEP;
        boolean timeout = e.retargetTimer >= Tuning.AI_RETARGET_TIMEOUT;
        if (!timeout && !(Brain.aligned(e) && Brain.retargetRoll(rng))) return;

        e.retargetTimer = 0;
        Dir d = Brain.pickTarget(e, phase, players, rng);
        e.wantDir = (d != null) ? d : Brain.steerToAim(e, rng, grid, tanks);
        e.stuckCount = 0;
    }

    /**
     * 撞墙后的换向，对齐原版 {@code GetRnd_CheckObj}（probe/bc.asm:4880-4898）：
     * <b>1/4</b> 走格点分支（只把方向转一位），<b>3/4</b> 走 {@code Get_RandomStatus}
     * （其中 1/2 小幅转 ±1、1/2 重新瞄准）。
     *
     * <p>所以原版敌人撞墙后多数是"乱转"，不会立刻又精准地朝目标拐——这一点
     * 1.0 版做成了每次都完整重算，敌人显得过于聪明。
     */
    private void onEnemyBlocked(Tank e, Brain.Phase phase) {
        if (e.aiHold) return;
        if (e.stuckCount < Tuning.AI_STUCK_LIMIT) return;
        e.stuckCount = 0;

        if (!Brain.randomTurnOnBlock(rng)
                || rng.nextInt(Tuning.AI_SMALL_TURN_ONE_IN) == 0) {
            e.wantDir = Brain.turnByOne(e.dir, rng);
            return;
        }
        Dir d = Brain.pickTarget(e, phase, players, rng);
        e.wantDir = (d != null) ? d : Brain.steerToAim(e, rng, grid, tanks);
        e.retargetTimer = 0;
    }

    private void updateSpawner() {
        if (spawner == null) return;
        EnemyType landed = spawner.update(Tuning.STEP, enemiesAlive(), this);
        // landed 非 null 时敌人已由 spawner 放入 tanks
    }

    // ---------------------------------------------------------------- 子弹

    private void updateBullets() {
        for (Bullet b : new ArrayList<>(bullets)) {
            if (!b.alive) continue;
            // 敌弹在冻结期间原地不动
            if (freezeTimer > 0 && !b.fromPlayer) continue;

            Collision.Hit hit = Collision.updateBullet(
                    b, Tuning.STEP, grid, tanks, bullets, b.ownerStar);
            handleHit(hit, b);
        }
    }

    private void handleHit(Collision.Hit hit, Bullet b) {
        switch (hit.kind()) {
            case BRICK -> {
                emit(GameEvent.HIT_BRICK);
                spawnDebris(b, 3);
            }
            case STEEL -> {
                emit(GameEvent.HIT_STEEL);
                if (hit.steelBroken()) spawnDebris(b, 2);
            }
            case BASE -> {
                emit(GameEvent.BASE_DESTROYED);
                destroyBase();
            }
            case TANK -> damageTank(hit.tank());
            default -> { }
        }
    }

    private void spawnDebris(Bullet b, int n) {
        for (int i = 0; i < n; i++) {
            effects.add(Effect.debris(b.x, b.y, rng));
        }
    }

    // ---------------------------------------------------------------- 伤害

    private void damageTank(Tank t) {
        if (t == null || !t.alive) return;
        t.hp--;
        if (t.hp > 0) {
            // 装甲坦未死：火花，不销毁。弹开音效走槽 14（ArmourRicochetTank）。
            emit(GameEvent.ARMOUR_RICOCHET);
            effects.add(Effect.spark(t.centerX(), t.centerY()));
            return;
        }
        killTank(t, true);
    }

    /**
     * 销毁一辆坦克并播放爆炸。
     *
     * @param awardScore 是否计入击杀分。<b>手雷传 false</b>：原版手雷清场不给分，
     *                   否则一颗手雷就能白拿 100+200+400，玩家会刻意攒雷刷分。
     *                   注意击杀<b>数</b>（{@code spawner.killed()}）无论如何都累加 ——
     *                   它驱动 HUD 的关卡进度条，漏掉会让进度条卡住。
     */
    private void killTank(Tank t, boolean awardScore) {
        t.alive = false;
        int rgb = t.isPlayer ? 0xFFD700
                : switch (t.type) {
                    case NORMAL -> 0xC0C0C0;
                    case FAST -> 0x66D9FF;
                    case POWER -> 0xFF9E3D;
                    case ARMOR -> 0xB47CFF;
                };
        // 一次爆炸 = 原地一颗三帧精灵（见 Effect.explosion 的取证注释），
        // 不是 6 颗散开的粒子。参数用中心，与原版 Tank_X/Y 即中心的约定一致。
        effects.add(Effect.explosion(t.centerX(), t.centerY(), rgb));

        if (t.isPlayer) {
            // 只发 PLAYER_DIED（ROM bc.asm:6789 → 槽 7 PlayerExplode）。
            // 这里以前还发了一条 EXPLODE，而 EXPLODE 映射槽 10 EnemyExplode
            // （ROM bc.asm:6882，只用于敌人被击毁）——两段噪声同帧齐响，
            // 玩家阵亡音被敌人爆炸音盖住，听感上就是"阵亡没声音"。
            emit(GameEvent.PLAYER_DIED);
            onPlayerDied(t);
        } else {
            emit(GameEvent.EXPLODE);
            if (awardScore) awardScore(t.type.score);
            if (spawner != null) spawner.onKill();
            if (t.powerUpCarrier) dropPowerUp(t);
        }
    }

    private void onPlayerDied(Tank dead) {
        Player slot = slotOf(dead);
        // 不是受管的玩家坦克（理论上不会发生）：按老路径结束，避免状态卡死。
        if (slot == null) {
            gameOver();
            return;
        }
        slot.tank = null;
        slot.lives--;
        // 原版规则：死亡即星级归零（power level only resets when you die）。
        // 此前完全没做，玩家带着满星破钢弹重生，等于取消了原版最核心的死亡惩罚。
        // retainStar 设置项可关闭此惩罚（降低难度），默认 false = 忠于原版。
        if (!settings.retainStar()) slot.star = 0;

        // 双人：一人出局另一人还能继续，只有全员命尽才真的结束。
        // 单人时这里等价于原来的 lives <= 0 → gameOver()。
        if (allPlayersOut()) {
            gameOver();
        } else if (slot.lives > 0) {
            slot.respawnTimer = Tuning.PLAYER_RESPAWN_DELAY;
        }
    }

    /** 所有玩家是否都已出局（命尽且不在场）。 */
    private boolean allPlayersOut() {
        for (Player p : players) if (!p.isOut()) return false;
        return true;
    }

    private void destroyBase() {
        // 基地 2×2 大格全部清空，视觉上"老鹰被毁"；标记留着让渲染层画废墟
        baseDestroyed = true;
        for (int ty = Grid.BASE_TY; ty < Grid.BASE_TY + Tuning.BASE_TILES; ty++) {
            for (int tx = Grid.BASE_TX; tx < Grid.BASE_TX + Tuning.BASE_TILES; tx++) {
                grid.fillTile(tx, ty, TileType.EMPTY);
            }
        }
        Rect r = Grid.baseRect();
        effects.add(Effect.hqExplosion(r.centerX(), r.centerY(), 0xFF6B3D));
        gameOver();
    }

    private void gameOver() {
        if (state == GameState.GAME_OVER) return;
        state = GameState.GAME_OVER;
        stateTimer = Tuning.GAMEOVER_FREEZE;
        emit(GameEvent.GAME_OVER);
        commitRecord();
    }

    /**
     * 提交最高分并记录是否破纪录。
     *
     * <p>返回值必须接住：{@code commitHighScore()} 返回 true 表示刷新了记录，
     * 结算画面据此显示「新纪录」。此前直接丢弃返回值，玩家打破纪录时毫无反馈。
     */
    private void commitRecord() {
        if (!scoringEnabled) return;
        if (scoring.commitHighScore()) newRecord = true;
    }

    // ---------------------------------------------------------------- 道具

    private void dropPowerUp(Tank carrier) {
        PowerUpType type = PowerUpType.all()[rng.nextInt(PowerUpType.all().length)];
        spawnPowerUp(type);
    }

    /** 在随机空位放置道具；找不到就放弃（不抛异常）。 */
    public boolean spawnPowerUp(PowerUpType type) {
        for (int attempt = 0; attempt < Tuning.POWERUP_SPAWN_ATTEMPTS; attempt++) {
            int tx = 1 + rng.nextInt(Tuning.TILES - 2);
            int ty = 2 + rng.nextInt(Tuning.TILES - 4);
            Rect r = new Rect(tx * Tuning.TILE, ty * Tuning.TILE,
                    Tuning.TANK_SIZE, Tuning.TANK_SIZE);
            if (!Collision.tankCanOccupy(grid, tanks, r, null)) continue;
            boolean overlap = false;
            for (PowerUp p : powerUps) {
                if (p.alive && p.rect().overlaps(r)) { overlap = true; break; }
            }
            if (overlap) continue;
            powerUps.add(new PowerUp(type, r.x, r.y));
            emit(GameEvent.POWERUP_APPEAR);
            return true;
        }
        return false;
    }

    private void updatePowerUps() {
        // 快照遍历：applyPowerUp 会间接往 powerUps 里加元素——
        // GRENADE → grenadeAll → killTank → dropPowerUp → spawnPowerUp → add。
        // 直接遍历 powerUps 会让 ArrayList 迭代器抛 ConcurrentModificationException
        // （吃手雷且场上有携带道具的敌人时必崩）。快照也保证本帧新掉落的道具
        // 从下一帧才开始计时，不会同帧被拾取。
        for (PowerUp p : new ArrayList<>(powerUps)) {
            if (!p.alive) continue;
            p.life -= Tuning.STEP;
            if (p.life <= 0) { p.alive = false; continue; }

            // 双人：谁先碰到算谁的。按玩家顺序取第一个重叠者，
            // 保证同一帧两人都压上去时归属确定（不会随机漂移）。
            Player picker = null;
            for (Player slot : players) {
                Tank t = slot.tank;
                if (t != null && t.alive && p.rect().overlaps(t.rect())) {
                    picker = slot;
                    break;
                }
            }
            if (picker != null) {
                p.alive = false;
                applyPowerUp(p.type, picker);
            }
        }
    }

    /**
     * 应用道具效果（单人/测试入口）：归给玩家1。
     *
     * <p>公开是为了能直接测规则，不必绕碰撞。双人逻辑走
     * {@link #applyPowerUp(PowerUpType, Player)}。
     */
    public void applyPowerUp(PowerUpType type) {
        applyPowerUp(type, players.get(0));
    }

    /**
     * 应用道具效果，归属到指定玩家。
     *
     * <p>归属规则分两类，别混：
     * <ul>
     *   <li><b>个人增益</b>（星、命、头盔）：只作用于拾取者。原版就是各吃各的，
     *       合并会抹掉"抢道具"这个双人核心张力。</li>
     *   <li><b>全场效果</b>（手雷、时钟、铁锹）：作用于战场，与谁吃的无关。</li>
     * </ul>
     */
    public void applyPowerUp(PowerUpType type, Player picker) {
        emit(GameEvent.PICKUP);
        awardScore(Tuning.POWERUP_SCORE);
        Tank pl = picker.tank;
        effects.add(Effect.pickup(
                pl != null ? pl.centerX() : Tuning.FIELD / 2.0,
                pl != null ? pl.centerY() : Tuning.FIELD / 2.0));

        switch (type) {
            case STAR -> {
                picker.star = Math.min(Tuning.STAR_MAX, picker.star + 1);
                if (pl != null) pl.applyStar(picker.star);
            }
            case TANK -> picker.lives++;
            case GRENADE -> grenadeAll();
            case HELMET -> {
                if (pl != null) pl.invulnTimer = Tuning.HELMET_DURATION;
            }
            case CLOCK -> freezeTimer = Tuning.CLOCK_DURATION;
            case SHOVEL -> applyShovel();
        }
    }

    /**
     * 手雷：全屏敌人在场即毁，<b>不计击杀分</b>（原版规则），但计入击杀数。
     *
     * <p>道具自身的 {@link Tuning#POWERUP_SCORE} 照旧加 —— 那是拾取奖励，
     * 与"用手雷换分"是两件事。
     */
    private void grenadeAll() {
        for (Tank e : new ArrayList<>(tanks)) {
            if (e.isPlayer || !e.alive) continue;
            killTank(e, false);
        }
    }

    // ---------------------------------------------------------------- 计分
    /**
     * 所有加分的唯一入口：加分后结算「每 {@link Tuning#EXTRA_LIFE_SCORE} 分奖 1 命」。
     *
     * <p>必须统一入口而不是在各个加分点各写一遍：原版是「每满 2 万分奖命」，
     * 分散实现极易漏掉某条加分路径（通关奖励、拾取、连杀），导致奖命时有时无。
     */
    private void awardScore(int points) {
        if (points <= 0) return;
        scoring.add(points);
        int grant = scoring.claimExtraLives();
        if (grant > 0) {
            // 奖命给还在场上的玩家：双人时若给已出局的一方，他会复活但另一方
            // 白吃亏。两人都在场则都加——奖命是"团队奖励"，不制造内部抢分。
            boolean anyAlive = false;
            for (Player p : players) {
                if (!p.isOut()) {
                    p.lives += grant;
                    anyAlive = true;
                }
            }
            if (!anyAlive) players.get(0).lives += grant;
            emit(GameEvent.EXTRA_LIFE);
        }
    }

    // ---------------------------------------------------------------- 效果与清理

    private void updateEffects() {
        for (Effect e : effects) e.update(Tuning.STEP);
    }

    private void cleanup() {
        tanks.removeIf(t -> !t.alive && !t.isPlayer);
        bullets.removeIf(b -> !b.alive);
        effects.removeIf(e -> !e.alive());
        powerUps.removeIf(p -> !p.alive);

        // 本关是否打完
        if (state == GameState.PLAYING && spawner != null) {
            if (spawner.allSpawned() && !spawner.hasPendingBlink()
                    && enemiesAlive() == 0 && !anyPlayerRespawning()) {
                onStageCleared();
            }
        }
    }

    /** 是否有玩家正在等复活。有过关判定用：等人回来再结算，避免漏掉一条命。 */
    private boolean anyPlayerRespawning() {
        for (Player p : players) if (p.respawnTimer > 0) return true;
        return false;
    }

    private void onStageCleared() {
        awardScore(Tuning.STAGE_CLEAR_SCORE_UNIT * stage);
        emit(GameEvent.STAGE_CLEAR);
        state = GameState.STAGE_CLEAR;
        stateTimer = Tuning.CLEAR_DURATION;
    }

    // ================================================================ 测试辅助

    /**
     * 直接放一个敌人在指定位置。仅供测试与调试使用。
     *
     * <p>生产路径必须走 {@link EnemySpawner}，否则同屏上限、道具兵标记都会失效。
     */
    public Tank debugAddEnemy(EnemyType type, double x, double y, Dir dir) {
        Tank e = Tank.enemy(type, x, y, dir);
        tanks.add(e);
        return e;
    }

    /** 直接投放障碍，供测试构造场景。 */
    public void debugSetTile(int tx, int ty, byte type) {
        grid.fillTile(tx, ty, type);
    }

    /**
     * 直接加裸分（不含击杀/拾取语义），供测试驱动奖命阈值。
     *
     * <p>走 {@link #awardScore} 而非 {@code scoring.add}，这样测的就是真实加分路径
     * ——否则测试通过而线上漏发奖命。
     */
    public void debugAddScore(int points) {
        awardScore(points);
    }

    /** 直接打死指定坦克，走真实死亡路径（爆炸/掉命/出局判定），供测试用。 */
    public void debugKillTankForTest(Tank t) {
        if (t == null || !t.alive) return;
        damageTank(t);
    }

    /** 把某个道具结算给指定玩家，绕过掉落与碰撞，供测试用。 */
    public void debugGivePowerUpTo(int playerIndex, PowerUpType type) {
        applyPowerUp(type, players.get(playerIndex));
    }

    /** 子弹列表本身（测试要直接喂给 {@link Collision#fire}）。 */
    public java.util.List<Bullet> bulletsForTest() {
        return bullets;
    }

    /** 强制进入某关（跳过开场），供测试用。 */
    public void debugJumpToStage(int stageNo) {
        // 正常流程里 players 已由 resetToTitle 建好；这里兜底，
        // 让直接 new World() 后立刻跳关的测试也能拿到玩家坦克。
        if (players.isEmpty()) resetPlayers();
        beginStage(stageNo);
        state = GameState.PLAYING;
        stateTimer = 0;
    }

    /**
     * 强制切换到指定状态，供渲染测试构造"通关/失败/全通"画面。
     *
     * <p>刻意只给测试用：正常流程必须走状态机，否则计时器与事件都不会正确推进。
     */
    public void forceStateForTest(GameState s) {
        this.state = s;
        this.stateTimer = 1.0;
    }

    /** 强制结束本关生成流程，让过关判定立刻可触发，供测试用。 */
    public void debugFinishSpawning() {
        while (spawner != null && spawner.remainingToSpawn() > 0) {
            spawner.update(Tuning.STEP, Tuning.ENEMY_MAX_ON_FIELD + 99, this);
            // 直接消耗队列，不落地
            if (spawner.remainingToSpawn() > 0) {
                spawner.forceAdvanceCursor();
            }
        }
    }
}
