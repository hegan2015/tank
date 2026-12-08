package model;

import java.util.List;
import java.util.Random;

/**
 * 内核阶段 5 自测：状态机、生成器、AI、道具、整关流程。
 *
 * <p>这一层测的是「一局游戏能不能正确走完」，所以断言都围绕状态迁移和
 * 可观察结果（分数、命数、场上数量），不测内部私有字段。
 */
public final class TestWorld {

    private static Input none() { return new Input(); }

    private static Input pause() {
        Input in = new Input();
        in.pausePressed = true;
        return in;
    }

    private static Input confirm() {
        Input in = new Input();
        in.confirmPressed = true;
        return in;
    }

    /** 推进 n 帧，输入恒为空。 */
    private static void idle(World w, int frames) {
        for (int i = 0; i < frames; i++) w.step(none());
    }

    /**
     * 把某个 tile 清成空地。
     *
     * <p>原版 35 关导入后，测试场景里写死的坐标不再保证是空地（旧自制图
     * 第 1 关恰好空，原版第 1 关那里是砖/钢）。所以凡是"测试自己搭场景"
     * 的地方都先显式清地形，别依赖具体关卡数据 —— 换图不该让用例失效。
     */
    private static void clearTile(World w, int tx, int ty) {
        w.debugSetTile(tx, ty, TileType.EMPTY);
    }

    private static boolean has(java.util.List<GameEvent> events, GameEvent e) {
        return events.contains(e);
    }

    public static void run(Asserts a) {

        a.group("W1 状态机：标题 → 开场 → 游玩");
        {
            World w = new World(1L);
            a.eq("初始状态 TITLE", GameState.TITLE, w.state());

            w.step(none());
            a.eq("空输入不会离开 TITLE", GameState.TITLE, w.state());

            w.step(confirm());
            a.eq("确认后进入 STAGE_INTRO", GameState.STAGE_INTRO, w.state());
            a.eqInt("从第 1 关开始", 1, w.stage());
            // 期望值写字面量 5，不引用常量：
            // 否则常量被改错时断言会跟着"自己证明自己"，变异测试抓不住（实测踩过）。
            a.eqInt("初始命数 5（可配置默认值）", 5, w.lives());
            a.isNotNull("玩家已就位", w.player());

            idle(w, (int) Math.ceil(Tuning.INTRO_DURATION / Tuning.STEP) + 1);
            a.eq("开场结束进入 PLAYING", GameState.PLAYING, w.state());
        }

        a.group("W2 A15 暂停时逻辑时间不前进");
        {
            World w = new World(2L);
            w.debugJumpToStage(1);
            idle(w, 10);
            double t0 = w.globalTime();
            a.isTrue("游玩态时间在走", t0 > 0);

            w.step(pause());
            a.eq("进入 PAUSED", GameState.PAUSED, w.state());

            double frozen = w.globalTime();
            idle(w, 120);
            a.eqD("暂停 2s 后逻辑时间不变", frozen, w.globalTime());

            w.step(pause());
            a.eq("再按恢复 PLAYING", GameState.PLAYING, w.state());
            idle(w, 10);
            a.isTrue("恢复后时间继续前进", w.globalTime() > frozen);
        }

        a.group("W3 暂停时实体不移动");
        {
            World w = new World(3L);
            w.debugJumpToStage(1);
            Tank e = w.debugAddEnemy(EnemyType.NORMAL, 100, 100, Dir.RIGHT);
            e.aiHold = true;               // 别让它自己改方向
            e.wantDir = Dir.RIGHT;
            double x0 = e.x;

            w.step(pause());
            idle(w, 60);
            a.eqD("暂停期间敌人 x 不变", x0, e.x);
            a.eq("暂停期间状态仍是 PAUSED", GameState.PAUSED, w.state());
        }

        a.group("W4 敌人生成器与同屏上限");
        {
            World w = new World(4L);
            w.debugJumpToStage(1);
            Tank p = w.player();
            p.invulnTimer = 999;           // 别让玩家中途死掉干扰计数

            int maxSeen = 0;
            boolean over = false;
            for (int i = 0; i < 600; i++) {
                w.step(none());
                int n = w.enemiesAlive();
                maxSeen = Math.max(maxSeen, n);
                if (n > Tuning.ENEMY_MAX_ON_FIELD) over = true;
            }
            a.isFalse("同屏敌人从未超过上限", over);
            a.isTrue("确实生成过敌人", maxSeen > 0);
            a.isTrue("生成器记录了已出场数", w.spawner().spawnedOrKilled() > 0);
            a.eqInt("本关总数 20", 20, w.spawner().total());
        }

        a.group("W5 击毁敌人加分");
        {
            World w = new World(5L);
            w.debugJumpToStage(1);
            Tank p = w.player();
            p.invulnTimer = 0;

            // 原版第 1 关 tile(6,3) 是钢墙、tile(7,3) 是砖，先清出弹道
            for (int ty = 3; ty <= 5; ty++) { clearTile(w, 6, ty); clearTile(w, 7, ty); }

            // 冻结敌人：不冻的话它会朝下开火，玩家子弹与敌弹对撞、两弹同亡，
            // 测到的就成了"子弹对撞"而不是"命中计分"。
            w.applyPowerUp(PowerUpType.CLOCK);

            Tank e = w.debugAddEnemy(EnemyType.NORMAL, 100, 60, Dir.DOWN);
            int s0 = w.score();

            // 玩家子弹自下方上射命中敌人
            Bullet b = new Bullet(p, 104, 90, Dir.UP, 240);
            w.bullets().add(b);
            for (int i = 0; i < 20 && e.alive; i++) w.step(none());

            a.isFalse("敌人已被击毁", e.alive);
            a.eqInt("普通敌人 +100", s0 + EnemyType.NORMAL.score, w.score());
            a.eqInt("生成器击毁计数 1", 1, w.spawner().killed());
        }

        a.group("W6 装甲坦需要 4 次命中");
        {
            World w = new World(6L);
            w.debugJumpToStage(1);
            Tank p = w.player();
            p.invulnTimer = 0;

            // 选 tile x=1 一列：原版第 1 关这一列 row9..row11 是砖，先清空，
            // 避免子弹一出膛就撞砖。
            for (int ty = 9; ty <= 11; ty++) clearTile(w, 1, ty);
            // 用时钟冻结，确保敌人原地不动、测试只验证"命中计数"这一件事。
            w.applyPowerUp(PowerUpType.CLOCK);

            Tank e = w.debugAddEnemy(EnemyType.ARMOR, 16, 144, Dir.DOWN);
            int s0 = w.score();

            for (int hit = 1; hit <= 3; hit++) {
                Bullet b = new Bullet(p, 19, 190, Dir.UP, 240);
                w.bullets().add(b);
                for (int i = 0; i < 30 && b.alive; i++) w.step(none());
                a.isTrue("第 " + hit + " 次命中后仍存活", e.alive);
                a.eqInt("第 " + hit + " 次命中后 hp", 4 - hit, e.hp);
            }
            Bullet last = new Bullet(p, 19, 190, Dir.UP, 240);
            w.bullets().add(last);
            for (int i = 0; i < 30 && e.alive; i++) w.step(none());
            a.isFalse("第 4 次命中后击毁", e.alive);
            a.eqInt("装甲坦 +400", s0 + EnemyType.ARMOR.score, w.score());
        }

        a.group("W7 基地被毁 → GAME OVER");
        {
            World w = new World(7L);
            w.debugJumpToStage(1);
            Tank p = w.player();
            p.invulnTimer = 999;

            // 清掉基地正上方那格砖，让子弹能直达老鹰
            w.debugSetTile(Grid.BASE_TX, Grid.BASE_TY - 1, TileType.EMPTY);
            double bx = Grid.BASE_TX * Tuning.TILE + Tuning.TILE / 2.0;
            Bullet b = new Bullet(p, bx, (Grid.BASE_TY - 1) * Tuning.TILE + 4, Dir.DOWN, 240);
            w.bullets().add(b);

            for (int i = 0; i < 60 && w.state() == GameState.PLAYING; i++) w.step(none());

            a.eq("基地被毁后进入 GAME_OVER", GameState.GAME_OVER, w.state());
            a.eq("基地格子已被清空", TileType.EMPTY,
                    w.grid().at(Grid.BASE_TX * 2, Grid.BASE_TY * 2));
        }

        a.group("W8 玩家阵亡扣命并复活");
        {
            World w = new World(8L);
            w.debugJumpToStage(1);
            Tank p = w.player();
            p.invulnTimer = 0;

            Tank e = w.debugAddEnemy(EnemyType.NORMAL, 100, 40, Dir.DOWN);
            Bullet b = new Bullet(e, p.centerX() - 3, p.y - 20, Dir.DOWN, 200);
            w.bullets().add(b);

            // 以"进场时的实际命数"为基准，不引用常量：
            // 命数已可配置（默认 5），写死数字会在改配置时误报。
            int lives0 = w.lives();
            for (int i = 0; i < 30 && w.lives() == lives0; i++) w.step(none());

            a.eqInt("命数减 1", lives0 - 1, w.lives());
            a.isNull("阵亡后玩家坦克被移除", w.player());

            idle(w, (int) Math.ceil(Tuning.PLAYER_RESPAWN_DELAY / Tuning.STEP) + 5);
            a.isNotNull("延迟后自动复活", w.player());
        }

        a.group("W9 命尽 → GAME OVER");
        {
            World w = new World(9L);
            w.debugJumpToStage(1);

            int startLives = w.lives();
            // 多跑一轮兜底：万一某次子弹没打中，循环也不会无限空转。
            for (int life = 0; life < startLives + 1 && w.lives() > 0; life++) {
                Tank p = w.player();
                if (p == null) break;
                p.invulnTimer = 0;
                Tank e = w.debugAddEnemy(EnemyType.NORMAL, 100, 40, Dir.DOWN);
                w.bullets().add(new Bullet(e, p.centerX() - 3, p.y - 20, Dir.DOWN, 200));
                for (int i = 0; i < 40; i++) w.step(none());
                idle(w, (int) Math.ceil(Tuning.PLAYER_RESPAWN_DELAY / Tuning.STEP) + 5);
            }
            a.eq("命尽后 GAME_OVER", GameState.GAME_OVER, w.state());
            a.eqInt("命数归零", 0, w.lives());
        }

        a.group("W10 清场 → STAGE_CLEAR → 下一关");
        {
            World w = new World(10L);
            w.debugJumpToStage(1);
            w.debugFinishSpawning();

            for (int i = 0; i < 10 && w.state() == GameState.PLAYING; i++) w.step(none());
            a.eq("清场后进入 STAGE_CLEAR", GameState.STAGE_CLEAR, w.state());
            a.eqInt("通关奖励 1000×1", 1000, w.score());

            idle(w, (int) Math.ceil(Tuning.CLEAR_DURATION / Tuning.STEP) + 2);
            a.eqInt("推进到第 2 关", 2, w.stage());
            a.eq("新关卡进入开场", GameState.STAGE_INTRO, w.state());
        }

        a.group("W11 末关（STAGE_COUNT）通关 → ALL_CLEAR");
        {
            World w = new World(11L);
            w.debugJumpToStage(Tuning.STAGE_COUNT);
            w.debugFinishSpawning();

            for (int i = 0; i < 10 && w.state() == GameState.PLAYING; i++) w.step(none());
            a.eq("末关清场", GameState.STAGE_CLEAR, w.state());

            idle(w, (int) Math.ceil(Tuning.CLEAR_DURATION / Tuning.STEP) + 2);
            a.eq("全 35 关通 → ALL_CLEAR", GameState.ALL_CLEAR, w.state());
        }

        a.group("W12 道具效果");
        {
            World w = new World(12L);
            w.debugJumpToStage(1);

            // STAR
            a.eqInt("初始星级 0", 0, w.star());
            w.applyPowerUp(PowerUpType.STAR);
            a.eqInt("吃星后星级 1", 1, w.star());
            a.eqD("1 星子弹变快", Tuning.PLAYER_BULLET_FAST, w.player().bulletSpeed);

            w.applyPowerUp(PowerUpType.STAR);
            w.applyPowerUp(PowerUpType.STAR);
            a.eqInt("星级封顶 3", Tuning.STAR_MAX, w.star());
            w.applyPowerUp(PowerUpType.STAR);
            a.eqInt("超过上限仍为 3", Tuning.STAR_MAX, w.star());
            a.eqInt("3 星同屏 2 弹", Tuning.PLAYER_MAX_BULLETS_HIGH, w.player().maxBullets);

            // TANK
            int before = w.lives();
            w.applyPowerUp(PowerUpType.TANK);
            a.eqInt("坦克道具 +1 命", before + 1, w.lives());

            // HELMET
            w.applyPowerUp(PowerUpType.HELMET);
            a.eqD("头盔无敌 5s", Tuning.HELMET_DURATION, w.player().invulnTimer);

            // CLOCK
            w.applyPowerUp(PowerUpType.CLOCK);
            a.eqD("时钟冻结 5s", Tuning.CLOCK_DURATION, w.freezeTimer());

            // SHOVEL
            w.applyPowerUp(PowerUpType.SHOVEL);
            a.eqD("铁锹 20s", Tuning.SHOVEL_DURATION, w.shovelTimer());
            int[][] tiles = World.shovelTiles();
            a.eqInt("护墙 8 格", 8, tiles.length);
            boolean allSteel = true;
            for (int[] t : tiles) {
                for (int cy = 0; cy < 2; cy++)
                    for (int cx = 0; cx < 2; cx++)
                        if (w.grid().at(t[0] * 2 + cx, t[1] * 2 + cy) != TileType.STEEL) allSteel = false;
            }
            a.isTrue("护墙全部变钢", allSteel);
        }

        a.group("W13 手雷清场不计分（原版规则）");
        {
            World w = new World(13L);
            w.debugJumpToStage(1);
            Tank p = w.player();
            p.invulnTimer = 999;

            w.debugAddEnemy(EnemyType.NORMAL, 100, 40, Dir.DOWN);
            w.debugAddEnemy(EnemyType.FAST, 140, 40, Dir.DOWN);
            w.debugAddEnemy(EnemyType.ARMOR, 180, 40, Dir.DOWN);
            int s0 = w.score();
            int killed0 = w.spawner().killed();

            w.applyPowerUp(PowerUpType.GRENADE);

            a.eqInt("敌人全部清空", 0, w.enemiesAlive());
            // 只有拾取奖励 +500，不含击杀分 100+200+400
            a.eqInt("手雷击杀不给分（只加拾取分）",
                    s0 + Tuning.POWERUP_SCORE, w.score());
            // 击杀数必须照算：HUD 进度条读的是它
            a.eqInt("击杀数仍累加 3", killed0 + 3, w.spawner().killed());
        }

        a.group("W14 时钟冻结敌人");
        {
            World w = new World(14L);
            w.debugJumpToStage(1);
            w.player().invulnTimer = 999;

            Tank e = w.debugAddEnemy(EnemyType.FAST, 100, 100, Dir.RIGHT);
            e.aiHold = true;
            e.wantDir = Dir.RIGHT;
            w.applyPowerUp(PowerUpType.CLOCK);

            double x0 = e.x;
            idle(w, 30);
            a.eqD("冻结期间敌人不动", x0, e.x);
            a.isTrue("敌人被标记 frozen", e.frozen);

            idle(w, (int) Math.ceil(Tuning.CLOCK_DURATION / Tuning.STEP) + 5);
            a.isFalse("冻结结束后解冻", e.frozen);
        }

        a.group("W15 事件流");
        {
            World w = new World(15L);
            w.step(confirm());
            boolean hasStart = false;
            for (GameEvent ev : w.drainEvents()) {
                if (ev == GameEvent.STAGE_START) hasStart = true;
            }
            a.isTrue("开场发出 STAGE_START", hasStart);
            a.eqInt("事件取走后清空", 0, w.drainEvents().size());
        }

        // 开场音乐只能每关响一次。此前 EnemySpawner.placeEnemy 每落地一辆敌人
        // 就发一次 STAGE_START，一关 20 辆 = 那段 4.1s 三声部 jingle 反复播，
        // 听感就是「背景音乐在循环」。这条断言钉住"生成敌人不得发声"。
        a.group("W15a 开场音乐不因敌人出场而重播");
        {
            World w = new World(151L);
            w.debugJumpToStage(1);
            w.drainEvents();
            int tanksBefore = w.tanks().size();
            int tanksPeak = tanksBefore;
            boolean leaked = false;
            for (int i = 0; i < 900; i++) {
                w.step(none());
                tanksPeak = Math.max(tanksPeak, w.tanks().size());
                if (has(w.drainEvents(), GameEvent.STAGE_START)) leaked = true;
            }
            // 前置条件：这段窗口内真的有敌人落地，否则下面那条断言等于没测。
            a.isTrue("900 帧内确有敌人出场（前置条件）", tanksPeak > tanksBefore);
            a.isFalse("敌人陆续出场不会重发 STAGE_START", leaked);
        }

        // 新增的 5 个事件必须真的从内核里冒出来。只测「EVENTS 表里有映射」
        // 会漏掉「World 忘了 emit」——那种情况音效永远不响，测试却全绿。
        a.group("W15b 事件流：暂停/道具出现/装甲弹开/游戏结束");
        {
            World w = new World(16L);
            w.step(confirm());
            // 开场有 STAGE_INTRO 倒计时，只有 PLAYING 才会响应暂停键。
            for (int i = 0; i < 600 && w.state() != GameState.PLAYING; i++) w.step(none());
            a.eq("已进入 PLAYING", GameState.PLAYING, w.state());
            w.drainEvents();

            w.step(pause());
            a.isTrue("暂停发出 PAUSE", has(w.drainEvents(), GameEvent.PAUSE));
            w.step(pause());
            w.drainEvents();

            a.isTrue("道具出现成功", w.spawnPowerUp(PowerUpType.STAR));
            a.isTrue("道具出现发出 POWERUP_APPEAR",
                    has(w.drainEvents(), GameEvent.POWERUP_APPEAR));

            // 装甲坦 4 血：打掉 1 格未死 → 弹开音；不是爆炸
            Tank armor = w.debugAddEnemy(EnemyType.ARMOR, 100, 100, Dir.DOWN);
            w.debugKillTankForTest(armor);
            var ricochet = w.drainEvents();
            a.isTrue("装甲坦掉血发出 ARMOUR_RICOCHET", has(ricochet, GameEvent.ARMOUR_RICOCHET));
            a.isFalse("装甲坦未死不发 EXPLODE", has(ricochet, GameEvent.EXPLODE));

            // 单人把命耗尽 → GAME_OVER，且只发一次（重复进 GAME_OVER 不能重复响）
            for (int i = 0; i < 12 && w.state() != GameState.GAME_OVER; i++) {
                Tank p = w.player();
                if (p != null) w.debugKillTankForTest(p);
                idle(w, 200);
            }
            a.eq("命尽进入 GAME_OVER", GameState.GAME_OVER, w.state());
            a.isTrue("GAME_OVER 发出 GAME_OVER", has(w.drainEvents(), GameEvent.GAME_OVER));
        }

        a.group("W15c 玩家阵亡音效：只发 PLAYER_DIED");
        {
            // 需求：玩家阵亡播 ROM 槽 7 PlayerExplode（bc.asm:6789）。
            // 这里以前同时发 EXPLODE，而 EXPLODE 映射槽 10 EnemyExplode
            // （bc.asm:6882，只用于敌人被击毁）——两段噪声同帧齐响，
            // 阵亡音被敌人爆炸音盖住，听感上就是"阵亡没声音"。
            World w = new World(17L);
            w.debugJumpToStage(1);
            w.drainEvents();
            w.debugKillTankForTest(w.player());
            var death = w.drainEvents();
            a.isTrue("玩家阵亡发出 PLAYER_DIED", has(death, GameEvent.PLAYER_DIED));
            a.isFalse("玩家阵亡不发敌人爆炸音 EXPLODE", has(death, GameEvent.EXPLODE));
        }

        // 命题只到「结算链路」：debugFinishSpawning 消耗队列不落地，队列空 +
        // 场上无敌 → STAGE_CLEAR。它证明每关都能进入并通过通关判定，
        // 不证明玩家真能打完 20 辆（那是 A16，见 README「已知缺口」）。
        a.group("W16 全部 35 关结算链路：空队列 → STAGE_CLEAR");
        {
            boolean allOk = true;
            for (int s = 1; s <= Tuning.STAGE_COUNT; s++) {
                World w = new World(100L + s);
                w.debugJumpToStage(s);
                a.eqInt("第 " + s + " 关已装载", s, w.stage());
                w.debugFinishSpawning();
                for (int i = 0; i < 10 && w.state() == GameState.PLAYING; i++) w.step(none());
                if (w.state() != GameState.STAGE_CLEAR) allOk = false;
            }
            a.isTrue("全部 " + Tuning.STAGE_COUNT + " 关空队列后都能判定通关", allOk);
        }

        a.group("W17 生成点不重叠不越界");
        {
            for (EnemySpawner.Spot s : EnemySpawner.SPOTS) {
                Rect r = s.rect();
                boolean inBounds = r.x >= 0 && r.y >= 0
                        && r.x + r.w <= Tuning.FIELD && r.y + r.h <= Tuning.FIELD;
                a.isTrue("生成点 (" + s.tx() + "," + s.ty() + ") 在战场内", inBounds);
            }
            a.eqInt("生成点共 3 个", 3, EnemySpawner.SPOTS.length);
        }

        a.group("W18 设置：默认值、钳制、倍率幂等");
        {
            Settings s = new Settings();
            a.eqInt("默认命数 5", 5, s.lives());
            s.setLives(0);
            a.eqInt("命数下限钳制到 1", Settings.LIVES_MIN, s.lives());
            s.setLives(999);
            a.eqInt("命数上限钳制到 9", Settings.LIVES_MAX, s.lives());

            a.eqD("默认速度倍率 1.0", 1.0, s.speedScale());
            s.setSpeedScale(0.01);
            a.eqD("倍率下限钳制到 0.5", Settings.SPEED_MIN, s.speedScale());
            s.setSpeedScale(99.0);
            a.eqD("倍率上限钳制到 1.5", Settings.SPEED_MAX, s.speedScale());
            s.setSpeedScale(Double.NaN);
            a.eqD("NaN 被忽略，保持原值", Settings.SPEED_MAX, s.speedScale());

            s.setSpeedScale(0.8);
            a.eqD("scale 按倍率生效", Tuning.PLAYER_SPEED * 0.8, s.scale(Tuning.PLAYER_SPEED));

            // 原版 FC Battle City 无对局循环 BGM，故默认关闭（字段仅为存档兼容保留）。
            a.isTrue("背景音乐默认关闭（原版无 BGM）", !s.music());
            s.setMusic(false);
            a.isTrue("背景音乐可关闭", !s.music());
            s.setMusic(true);
            a.isTrue("背景音乐字段仍可读写（旧存档兼容）", s.music());
            s.setMusic(true);
            a.isTrue("背景音乐可再开启", s.music());
        }

        a.group("W18c 设置：中文文案开关默认值与落盘往返");
        {
            // 默认必须开中文：关掉等于把所有提示换成英文，属于用户显式选择，
            // 不能是默认行为（P0-1 只做「ROM 优先」那半会改掉既有体验）。
            Settings d = new Settings();
            a.isTrue("默认启用中文文案", d.languageEnabled());
            d.setLanguageEnabled(false);
            a.isTrue("可切到全英文（对齐 CHR 字模）", !d.languageEnabled());
            d.setLanguageEnabled(true);
            a.isTrue("可切回中文", d.languageEnabled());
            d.resetToDefaults();
            a.isTrue("恢复默认回到中文", d.languageEnabled());

            java.nio.file.Path dir = null;
            try {
                dir = java.nio.file.Files.createTempDirectory("tank-lang");
                Settings s1 = new Settings();
                s1.attachHome(dir);
                s1.setLanguageEnabled(false);
                s1.save();

                Settings s2 = new Settings();
                s2.attachHome(dir);
                a.isTrue("全英文设置跨重启保持", !s2.languageEnabled());

                s2.setLanguageEnabled(true);
                s2.save();
                Settings s3 = new Settings();
                s3.attachHome(dir);
                a.isTrue("中文设置跨重启保持", s3.languageEnabled());
            } catch (java.io.IOException ex) {
                a.isTrue("临时目录可创建", false);
            } finally {
                if (dir != null) {
                    try {
                        java.nio.file.Files.deleteIfExists(dir.resolve(".settings"));
                        java.nio.file.Files.deleteIfExists(dir);
                    } catch (java.io.IOException ignored) {
                        // 清理失败不影响结论
                    }
                }
            }
        }

        a.group("W18b 设置：背景音乐开关落盘往返");
        {
            java.nio.file.Path dir = null;
            try {
                dir = java.nio.file.Files.createTempDirectory("tank-settings");
                Settings s1 = new Settings();
                s1.attachHome(dir);
                s1.setMusic(false);
                s1.save();

                Settings s2 = new Settings();
                s2.attachHome(dir);
                a.isTrue("关闭状态读回来仍是关", !s2.music());

                s2.setMusic(true);
                s2.save();
                Settings s3 = new Settings();
                s3.attachHome(dir);
                a.isTrue("开启状态读回来仍是开", s3.music());
            } catch (java.io.IOException ex) {
                a.isTrue("临时目录可创建", false);
            } finally {
                if (dir != null) {
                    try {
                        java.nio.file.Files.deleteIfExists(dir.resolve(".settings"));
                        java.nio.file.Files.deleteIfExists(dir);
                    } catch (java.io.IOException ignored) {
                        // 清理失败不影响结论
                    }
                }
            }
        }

        a.group("W19 速度倍率不累乘、不吃掉星级加成");
        {
            Tank t = Tank.player(0, 0);
            t.applySpeedScale(0.5);
            double once = t.speed;
            t.applySpeedScale(0.5);
            a.eqD("重复套用同倍率结果不变（幂等）", once, t.speed);
            a.eqD("试玩家速度 = 基线×倍率", Tuning.PLAYER_SPEED * 0.5, t.speed);

            t.applyStar(1);
            a.eqD("吃星后仍保留倍率（不被覆盖）",
                    Tuning.PLAYER_BULLET_FAST * 0.5, t.bulletSpeed);

            Tank e = Tank.enemy(EnemyType.FAST, 0, 0, Dir.DOWN);
            e.applySpeedScale(0.5);
            a.eqD("敌人速度同样受倍率影响", EnemyType.FAST.speed * 0.5, e.speed);
        }

        a.group("W20 跳关不重置命数（过关才回满）");
        {
            World w = new World(20L);
            w.debugJumpToStage(1);
            w.setLivesNow(2);
            w.debugJumpToStage(3);
            a.eqInt("debugJumpToStage 不动命数", 2, w.lives());
        }

        a.group("W21 过关 → 命数回满");
        {
            World w = new World(21L);
            w.settings().setLives(5);
            w.startNewGame();
            idle(w, (int) Math.ceil(Tuning.INTRO_DURATION / Tuning.STEP) + 1);

            // 消耗 3 条命，剩 2 条
            for (int i = 0; i < 3; i++) {
                Tank p = w.player();
                if (p == null) break;
                p.invulnTimer = 0;
                Tank e = w.debugAddEnemy(EnemyType.NORMAL, 100, 40, Dir.DOWN);
                w.bullets().add(new Bullet(e, p.centerX() - 3, p.y - 20, Dir.DOWN, 200));
                for (int k = 0; k < 40; k++) w.step(none());
                idle(w, (int) Math.ceil(Tuning.PLAYER_RESPAWN_DELAY / Tuning.STEP) + 5);
            }
            a.eqInt("阵亡 3 次后剩 2 命", 2, w.lives());

            // 先清掉阵亡测试里投放的敌人，否则 enemiesAlive() != 0，
            // 过关判定永远不会触发（这里是测试构造问题，不是功能问题）。
            w.applyPowerUp(PowerUpType.GRENADE);
            for (int i = 0; i < 5; i++) w.step(none());
            a.eqInt("手雷清场后场上无敌", 0, w.enemiesAlive());

            // 清场过关 → 下一关
            w.debugFinishSpawning();
            for (int i = 0; i < 10 && w.state() == GameState.PLAYING; i++) w.step(none());
            a.eq("清场进入 STAGE_CLEAR", GameState.STAGE_CLEAR, w.state());

            idle(w, (int) Math.ceil(Tuning.CLEAR_DURATION / Tuning.STEP) + 2);
            a.eqInt("已到第 2 关", 2, w.stage());
            a.eqInt("过关后命数回满 5", 5, w.lives());
        }

        a.group("W22 破纪录标记（gameOver 路径）");
        {
            // 用 World(Path,seed) 而非 World(seed)：后者 scoringEnabled=false，
            // commitRecord() 会直接 return，新纪录逻辑永远不会执行，断言等于没测。
            // 传 null 路径时 load() 返回 0、save() 立即 return，不触碰磁盘。
            World w = new World((java.nio.file.Path) null, 22L);
            w.debugJumpToStage(1);

            a.isFalse("开局未破纪录", w.newRecord());

            // 先拿分：无分时 score(0) <= highScore(0)，不算破纪录。
            //
            // 分数来自**拾取奖励**（+500），不再依赖击杀分：手雷击杀按原版不计分。
            // 手雷仍是构造场景最稳的手段——该坐标附近有砖墙，子弹会被拦下，
            // 且命中与否还取决于 AI 走位与随机种子，断言会随种子飘。
            w.debugAddEnemy(EnemyType.NORMAL, 100, 60, Dir.DOWN);
            w.applyPowerUp(PowerUpType.GRENADE);
            for (int i = 0; i < 5; i++) w.step(none());
            a.isTrue("已拿到分数 (" + w.score() + ")", w.score() > 0);

            // 命尽 → GAME_OVER 时才提交记录
            w.setLivesNow(1);
            Tank p2 = w.player();
            p2.invulnTimer = 0;
            Tank e2 = w.debugAddEnemy(EnemyType.NORMAL, 100, 40, Dir.DOWN);
            w.bullets().add(new Bullet(e2, p2.centerX() - 3, p2.y - 20, Dir.DOWN, 200));
            for (int i = 0; i < 40 && w.state() != GameState.GAME_OVER; i++) w.step(none());

            a.eq("已进入 GAME_OVER", GameState.GAME_OVER, w.state());
            a.isTrue("有分且超过旧纪录 → 标记新纪录", w.newRecord());
            a.eqInt("最高分已更新为本局分数", w.score(), w.highScore());

            // 重开一局必须清掉标记，否则下一局开局就显示"新纪录"
            w.resetToTitle();
            a.isFalse("回到标题后标记清零", w.newRecord());
        }

        a.group("W23 破纪录标记（ALL_CLEAR 路径）");
        {
            // 此前 ALL_CLEAR 分支完全不调用 commitHighScore，
            // 打通全部关卡的成绩不会入榜；这条断言钉住修复。
            World w = new World((java.nio.file.Path) null, 23L);
            w.debugJumpToStage(Tuning.STAGE_COUNT);

            // 同 W22：分数来自拾取奖励（手雷击杀不计分），清场仍用 GRENADE，
            // 避免子弹被地形拦截 / AI 走位影响结果。
            w.debugAddEnemy(EnemyType.NORMAL, 100, 60, Dir.DOWN);
            w.applyPowerUp(PowerUpType.GRENADE);
            for (int i = 0; i < 5; i++) w.step(none());
            a.isTrue("末关已拿到分数 (" + w.score() + ")", w.score() > 0);

            w.debugFinishSpawning();
            for (int i = 0; i < 10 && w.state() == GameState.PLAYING; i++) w.step(none());
            a.eq("末关清场进入 STAGE_CLEAR", GameState.STAGE_CLEAR, w.state());

            idle(w, (int) Math.ceil(Tuning.CLEAR_DURATION / Tuning.STEP) + 2);
            a.eq("推进到 ALL_CLEAR", GameState.ALL_CLEAR, w.state());
            a.isTrue("全通关也提交并标记新纪录", w.newRecord());
            a.eqInt("全通关最高分已更新", w.score(), w.highScore());
        }

        a.group("W24 死亡后星级归零（原版规则）");
        {
            World w = new World(77L);
            w.debugJumpToStage(1);
            w.applyPowerUp(PowerUpType.STAR);
            w.applyPowerUp(PowerUpType.STAR);
            a.eqInt("死前 2 星", 2, w.star());

            int livesBefore = w.lives();
            Tank p = w.player();
            a.isNotNull("玩家在场", p);
            p.invulnTimer = 0;
            Tank e = w.debugAddEnemy(EnemyType.NORMAL, 100, 40, Dir.DOWN);
            w.bullets().add(new Bullet(e, p.centerX() - 3, p.y - 20, Dir.DOWN, 200));
            idle(w, 40);
            a.eqInt("死亡后星级归零", 0, w.star());
            a.eqInt("死亡扣一条命", livesBefore - 1, w.lives());
        }

        a.group("W25 开启「保留星级」后死亡不掉星");
        {
            World w = new World(78L);
            w.debugJumpToStage(1);
            w.settings().setRetainStar(true);
            w.applyPowerUp(PowerUpType.STAR);
            w.applyPowerUp(PowerUpType.STAR);
            Tank p = w.player();
            p.invulnTimer = 0;
            Tank e = w.debugAddEnemy(EnemyType.NORMAL, 100, 40, Dir.DOWN);
            w.bullets().add(new Bullet(e, p.centerX() - 3, p.y - 20, Dir.DOWN, 200));
            idle(w, 40);
            a.eqInt("保留星级后仍为 2", 2, w.star());
        }

        a.group("W26 每 2 万分奖命（原版规则）");
        {
            World w = new World(79L);
            w.debugJumpToStage(1);
            int lives0 = w.lives();
            w.debugAddScore(Tuning.EXTRA_LIFE_SCORE - 1);
            a.eqInt("差 1 分不发奖命", lives0, w.lives());
            w.debugAddScore(1);
            a.eqInt("满 20000 分奖 1 命", lives0 + 1, w.lives());

            // 跨阈值：一次加 40000 分应发 2 条，而不是 0/1 条
            int lives1 = w.lives();
            w.debugAddScore(Tuning.EXTRA_LIFE_SCORE * 2);
            a.eqInt("一次跨两个阈值奖 2 命", lives1 + 2, w.lives());

            // 幂等：同一分数段内继续加分不再发
            int lives2 = w.lives();
            w.debugAddScore(1);
            a.eqInt("未跨新阈值不重复发", lives2, w.lives());
        }

        a.group("W27 奖命计数随重开归零");
        {
            World w = new World(80L);
            w.debugJumpToStage(1);
            int lives0 = w.lives();
            w.debugAddScore(Tuning.EXTRA_LIFE_SCORE);
            a.eqInt("首次奖命生效", lives0 + 1, w.lives());

            w.resetToTitle();
            w.debugJumpToStage(1);
            int livesAfterRestart = w.lives();
            w.debugAddScore(Tuning.EXTRA_LIFE_SCORE);
            a.eqInt("重开后 20000 分仍能奖 1 命", livesAfterRestart + 1, w.lives());
        }

        a.group("W28 道具兵数量为 3（原版）");
        {
            a.eqInt("常量为 3", 3, Tuning.POWERUP_CARRIER_COUNT);
            World w = new World(81L);
            w.debugJumpToStage(1);
            a.eqInt("第 1 关道具兵 3 辆", 3, w.spawner().carrierCount());
        }

        dualPlayerTests(a);
    }

    /**
     * W29~W35：双人同屏。
     *
     * <p>双人最容易错的地方不是"两辆坦克能不能同时动"，而是<b>状态串了</b>：
     * 命数、星级、复活计时原本是 World 上的三个标量，现在必须各归各的玩家。
     * 这里逐项卡死"一个玩家的变化不能漏到另一个身上"。
     */
    private static void dualPlayerTests(Asserts a) {
        a.group("W29 双人：两个玩家各自就位");
        {
            World w = new World(90L);
            w.settings().setPlayers(2);
            w.debugJumpToStage(1);
            a.eqInt("参战人数为 2", 2, w.playerCount());
            a.isNotNull("玩家1 有坦克", w.player(0));
            a.isNotNull("玩家2 有坦克", w.player(1));
            a.isTrue("两辆坦克都在场上", w.tanks().contains(w.player(0))
                    && w.tanks().contains(w.player(1)));
            a.isTrue("出生点不同",
                    w.player(0).x != w.player(1).x || w.player(0).y != w.player(1).y);
            a.eqInt("玩家1 的 playerIndex 标为 0", 0, w.player(0).playerIndex);
            a.eqInt("玩家2 的 playerIndex 标为 1", 1, w.player(1).playerIndex);
        }

        a.group("W30 双人：命数互相独立");
        {
            World w = new World(91L);
            w.settings().setPlayers(2);
            w.debugJumpToStage(1);
            int lives1 = w.lives(0), lives2 = w.lives(1);
            a.eqInt("开局两人命数相同", lives1, lives2);

            w.debugKillTankForTest(w.player(0));
            idle(w, 5);
            a.eqInt("玩家1 掉一条命", lives1 - 1, w.lives(0));
            a.eqInt("玩家2 命数不受影响", lives2, w.lives(1));
        }

        a.group("W31 双人：星级互相独立");
        {
            World w = new World(92L);
            w.settings().setPlayers(2);
            w.debugJumpToStage(1);
            w.debugGivePowerUpTo(0, PowerUpType.STAR);
            a.eqInt("玩家1 吃到 1 星", 1, w.star(0));
            a.eqInt("玩家2 仍是 0 星", 0, w.star(1));
            a.eqInt("玩家1 坦克星级同步", 1, w.player(0).starLevel());

            w.debugGivePowerUpTo(1, PowerUpType.STAR);
            a.eqInt("玩家2 吃到 1 星", 1, w.star(1));
            a.eqInt("玩家1 星级没被带偏", 1, w.star(0));
        }

        a.group("W32 双人：一人出局不影响另一人，全员出局才 GAME_OVER");
        {
            World w = new World(93L);
            w.settings().setPlayers(2);
            w.debugJumpToStage(1);
            w.setLivesNow(1);

            w.debugKillTankForTest(w.player(0));
            idle(w, 5);
            a.eqInt("玩家1 命尽", 0, w.lives(0));
            a.isTrue("玩家2 还能继续，状态仍是游玩中", w.state() == GameState.PLAYING);
            a.isNull("玩家1 不再有坦克", w.player(0));
            idle(w, 120);
            a.isNull("玩家1 确实没有复活", w.player(0));
            a.isTrue("玩家2 还活着", w.player(1) != null && w.player(1).alive);

            w.debugKillTankForTest(w.player(1));
            idle(w, 5);
            a.isTrue("全员出局后 GAME_OVER", w.state() == GameState.GAME_OVER);
        }

        a.group("W33 双人：破钢等级各算各的（子弹带开火者星级）");
        {
            World w = new World(94L);
            w.settings().setPlayers(2);
            w.debugJumpToStage(1);
            for (int i = 0; i < Tuning.STAR_STEEL_LEVEL; i++) {
                w.debugGivePowerUpTo(0, PowerUpType.STAR);
            }
            a.isTrue("玩家1 达到破钢等级", w.star(0) >= Tuning.STAR_STEEL_LEVEL);
            a.isTrue("玩家2 未达破钢等级", w.star(1) < Tuning.STAR_STEEL_LEVEL);

            Bullet b1 = Collision.fire(w.player(0), w.bulletsForTest());
            Bullet b2 = Collision.fire(w.player(1), w.bulletsForTest());
            a.isNotNull("玩家1 能开火", b1);
            a.isNotNull("玩家2 能开火", b2);
            a.eqInt("玩家1 子弹带自己的星级", w.star(0), b1.ownerStar);
            a.eqInt("玩家2 子弹带自己的星级", w.star(1), b2.ownerStar);
            a.isTrue("玩家1 子弹可破钢", b1.ownerStar >= Tuning.STAR_STEEL_LEVEL);
            a.isTrue("玩家2 子弹不可破钢", b2.ownerStar < Tuning.STAR_STEEL_LEVEL);
        }

        a.group("W34 双人：敌人按槽位奇偶分头追玩家（原版 bc.asm:5196-5207）");
        {
            World w = new World(95L);
            w.settings().setPlayers(2);
            w.debugJumpToStage(1);
            List<Player> ps = List.of(w.playerSlot(0), w.playerSlot(1));
            Random rng = new Random(7L);

            // 偶数槽 → 玩家1
            Tank even = w.debugAddEnemy(EnemyType.NORMAL, 40, 40, Dir.DOWN);
            even.aiSlot = 0;
            Brain.pickTarget(even, Brain.Phase.CHASE_PLAYER, ps, rng);
            a.eqD("偶数槽的瞄准点 x = 玩家1", ps.get(0).tank.centerX(), even.aimX);
            a.eqD("偶数槽的瞄准点 y = 玩家1", ps.get(0).tank.centerY(), even.aimY);

            // 奇数槽 → 玩家2
            Tank odd = w.debugAddEnemy(EnemyType.NORMAL, 200, 40, Dir.DOWN);
            odd.aiSlot = 1;
            Brain.pickTarget(odd, Brain.Phase.CHASE_PLAYER, ps, rng);
            a.eqD("奇数槽的瞄准点 x = 玩家2", ps.get(1).tank.centerX(), odd.aimX);

            // 原版：目标玩家出局才退化到另一个，不是就近选
            ps.get(1).tank.alive = false;
            Brain.pickTarget(odd, Brain.Phase.CHASE_PLAYER, ps, rng);
            a.eqD("玩家2 出局后奇数槽改盯玩家1", ps.get(0).tank.centerX(), odd.aimX);

            // 两人都出局 → 退化为攻基地
            ps.get(0).tank.alive = false;
            Brain.pickTarget(odd, Brain.Phase.CHASE_PLAYER, ps, rng);
            a.eqD("全员出局 → 瞄准点为基地 x", Grid.baseRect().centerX(), odd.aimX);
        }

        a.group("W35 单人设置下不会多出玩家2");
        {
            World w = new World(96L);
            w.settings().setPlayers(1);
            w.debugJumpToStage(1);
            a.eqInt("参战人数为 1", 1, w.playerCount());
            boolean threw = false;
            try {
                w.player(1);
            } catch (IndexOutOfBoundsException e) {
                threw = true;
            }
            a.isTrue("访问玩家2 越界报错（不静默返回）", threw);
        }

        a.group("W36 双人：道具归属拾取者，全场效果与谁吃无关");
        {
            World w = new World(97L);
            w.settings().setPlayers(2);
            w.debugJumpToStage(1);
            int l1 = w.lives(0), l2 = w.lives(1);
            w.debugGivePowerUpTo(1, PowerUpType.TANK);
            a.eqInt("坦克道具只给拾取者（玩家2）", l2 + 1, w.lives(1));
            a.eqInt("玩家1 命数不变", l1, w.lives(0));

            w.debugGivePowerUpTo(1, PowerUpType.CLOCK);
            a.isTrue("时钟是全场效果，按下就生效", w.freezeTimer() > 0);
        }

        a.group("W37 出生点被占：不能重叠复活，让开后正常复活");
        {
            // 复现用户报的 bug：我方复活时出生点正被敌方坦克占着。
            // 旧行为下 spawnPlayer 无条件占位，一出生就重叠；而 moveTank 的
            // tankCanOccupy 对任何方向都返回 false（仍然重叠），坦克永久卡死。
            // 修复后：出生点没空就不放人，等空出来再复活。
            World w = new World(101L);
            w.debugJumpToStage(1);
            double sx = Tuning.PLAYER_SPAWN_TX * Tuning.TILE;
            double sy = Tuning.PLAYER_SPAWN_TY * Tuning.TILE;

            w.debugKillTankForTest(w.player());
            a.isNull("玩家已阵亡待复活", w.player());

            Tank blocker = w.debugAddEnemy(EnemyType.NORMAL, sx, sy, Dir.UP);
            // 冻结敌人：否则 AI 会自行开走，"出生点被占"的前提就没了。
            w.debugGivePowerUpTo(0, PowerUpType.CLOCK);
            idle(w, (int) Math.ceil(Tuning.PLAYER_RESPAWN_DELAY / Tuning.STEP) + 10);

            a.isNull("出生点被占时先不复活（不重叠硬塞）", w.player());

            // 占位敌坦克让开 → 下一帧就该复活
            blocker.x = 1 * Tuning.TILE;
            blocker.y = 1 * Tuning.TILE;
            idle(w, 3);

            Tank p = w.player();
            a.isNotNull("让开后立即复活", p);
            if (p != null) {
                a.isTrue("复活位置与敌坦克不重叠", !p.rect().overlaps(blocker.rect()));

                double x0 = p.x, y0 = p.y;
                // 出生点右侧 tile(5,12) 是砖墙，向上 tile(4,11) 才是空的
                Input up = new Input();
                up.dir = Dir.UP;
                for (int i = 0; i < 30; i++) w.step(up);
                a.isTrue(String.format("复活的坦克能移动 (%.1f,%.1f → %.1f,%.1f)", x0, y0, p.x, p.y),
                        p.x != x0 || p.y != y0);
            }
        }

        a.group("W38 已重叠的坦克能自行解开（逃生兜底）");
        {
            // 兜底：无论重叠从哪来（复活、道具、坐标修正），都不能永久卡死。
            // 直接构造一对完全重合的坦克，验证能朝任一方向走开。
            World w = new World(103L);
            w.debugJumpToStage(1);
            for (Tank t : w.tanks()) if (!t.isPlayer) t.alive = false;

            Tank p = w.player();
            double px = 4 * Tuning.TILE, py = 9 * Tuning.TILE;
            p.x = px;
            p.y = py;
            // 原版第 1 关 tile(5,9) 起是一排砖，清出右侧通道再测"能向右脱身"
            for (int tx = 5; tx <= 8; tx++) clearTile(w, tx, 9);
            Tank twin = w.debugAddEnemy(EnemyType.NORMAL, px, py, Dir.UP);
            a.isTrue("构造出完全重合", p.rect().overlaps(twin.rect()));

            Input right = new Input();
            right.dir = Dir.RIGHT;
            for (int i = 0; i < 30; i++) w.step(right);
            a.isTrue(String.format("重合后能向右脱身 (x %.1f → %.1f)", px, p.x), p.x > px);
            a.isTrue("脱身后不再重叠", !p.rect().overlaps(twin.rect()));
        }

        a.group("W39 敌人 AI 对齐原版：三段目标 + Y 轴优先 + 每帧 1/32 开火");
        {
            // 原版 Get_RandomAim（probe/bc.asm:5172）按本关已过秒数切换目标，
            // 分母 Respawn_Delay = 190 - 4*关卡（probe/bc.asm:800）。
            a.eqD("第 1 关 Respawn_Delay = 186", 186.0, Brain.respawnDelay(1));
            a.eqD("第 20 关 Respawn_Delay = 110", 110.0, Brain.respawnDelay(20));
            a.isTrue("深关卡保底 8 秒，不出现负阈值", Brain.respawnDelay(100) >= 8.0);

            a.isTrue("t=0 在 D/8 之前 → 随机游走",
                    Brain.phase(1, 0) == Brain.Phase.WANDER);
            a.isTrue("t=23（<D/8=23.25）仍随机游走",
                    Brain.phase(1, 23) == Brain.Phase.WANDER);
            a.isTrue("t=24（>=D/8）切到追玩家",
                    Brain.phase(1, 24) == Brain.Phase.CHASE_PLAYER);
            a.isTrue("t=46（<D/4=46.5）仍追玩家",
                    Brain.phase(1, 46) == Brain.Phase.CHASE_PLAYER);
            a.isTrue("t=47（>=D/4）切到攻基地",
                    Brain.phase(1, 47) == Brain.Phase.ATTACK_BASE);
            a.isTrue("关卡越深切换越早：第 20 关 t=14 已追玩家，第 1 关同刻还在游走",
                    Brain.phase(20, 14) == Brain.Phase.CHASE_PLAYER
                            && Brain.phase(1, 14) == Brain.Phase.WANDER);

            // Y 轴优先：原版 AI_Status 表（probe/bc.asm:6423）只要 dy≠0 就走上下。
            World w = new World(201L);
            w.debugJumpToStage(1);
            for (Tank t : w.tanks()) if (!t.isPlayer) t.alive = false;
            Grid g = w.grid();
            List<Tank> ts = w.tanks();
            Random rng = new Random(7L);

            Tank e = Tank.enemy(EnemyType.NORMAL, 100, 100, Dir.UP);
            // (100,100) 覆盖 tile 6..7，第 1 关这里是砖和钢，四向全堵；
            // 不清场的话 steerTo 只能退化成"任一可行方向"，断言测不到 Y 轴优先。
            for (int tx = 4; tx <= 9; tx++) {
                for (int ty = 3; ty <= 9; ty++) {
                    w.debugSetTile(tx, ty, TileType.EMPTY);
                }
            }
            Tank pl = w.player();
            pl.x = 40;
            pl.y = 40;                                  // 玩家在左上：dx<0 且 dy<0
            boolean allUp = true;
            for (int i = 0; i < 8; i++) {
                if (Brain.steerTo(e, pl.centerX(), pl.centerY(), rng, g, ts) != Dir.UP) {
                    allUp = false;
                }
            }
            a.isTrue("dy≠0 时 Y 轴优先，始终走 UP 而不横向漂", allUp);

            pl.y = e.centerY() - Tuning.TANK_SIZE / 2.0;  // 使 dy==0，才轮到横向
            a.isTrue("dy==0 且目标在左 → LEFT",
                    Brain.steerTo(e, pl.centerX(), pl.centerY(), rng, g, ts) == Dir.LEFT);

            boolean sawOther = false;
            for (int i = 0; i < 40; i++) {
                if (Brain.pickTarget(e, Brain.Phase.WANDER, List.of(w.playerSlot(0)), rng)
                        != Dir.LEFT) {
                    sawOther = true;
                    break;
                }
            }
            a.isTrue("随机游走每次重选都可能换方向（两次重选之间方向不变）", sawOther);

            // 开火：原版每帧 Get_Random_A & $1F，即 1/32，不判是否瞄准。
            int hits = 0, n = 32000;
            Random fr = new Random(11L);
            for (int i = 0; i < n; i++) if (Brain.shouldFire(fr)) hits++;
            double rate = (double) hits / n;
            a.isTrue(String.format("开火率约 1/32（实测 %.4f）", rate),
                    rate > 0.02 && rate < 0.045);
        }

        a.group("W40 AI 决策时机与目标快照（原版 Check_TileReach / Get_RandomStatus）");
        {
            // 格点判定：原版 Tank_X & 7 == 0 && Tank_Y & 7 == 0
            Tank e = Tank.enemy(EnemyType.NORMAL, 96, 96, Dir.DOWN);
            a.isTrue("(96,96) 是 8px 格点 → 对齐", Brain.aligned(e));
            e.x = 100;
            a.isTrue("(100,96) 不在格点 → 不对齐", !Brain.aligned(e));
            e.x = 96;
            e.y = 100;
            a.isTrue("(96,100) 不在格点 → 不对齐", !Brain.aligned(e));

            // 1/16 重选掷骰（原版 Get_Random_A & $F）
            Random r1 = new Random(3L);
            int pass = 0, total = 16000;
            for (int i = 0; i < total; i++) if (Brain.retargetRoll(r1)) pass++;
            double p = (double) pass / total;
            a.isTrue(String.format("重选目标概率约 1/16（实测 %.4f）", p),
                    p > 0.05 && p < 0.075);

            // 撞墙分支：3/4 随机改向（原版 AND #3 / BEQ）
            Random r2 = new Random(5L);
            int rt = 0;
            for (int i = 0; i < total; i++) if (Brain.randomTurnOnBlock(r2)) rt++;
            double b = (double) rt / total;
            a.isTrue(String.format("撞墙后约 3/4 走随机改向（实测 %.4f）", b),
                    b > 0.72 && b < 0.78);

            // 小幅改向只转一位，不会掉头
            Random r3 = new Random(9L);
            boolean oneStep = true;
            for (int i = 0; i < 200; i++) {
                Dir d = Brain.turnByOne(Dir.UP, r3);
                if (d == Dir.UP || d == Dir.DOWN) oneStep = false;
            }
            a.isTrue("小幅改向只转 ±1 位（UP → LEFT/RIGHT，不掉头）", oneStep);

            // 目标快照：选定后玩家移动，瞄准点不变（原版 AI_X_Aim 存的是那一刻的坐标）
            World w = new World(303L);
            w.debugJumpToStage(1);
            List<Player> ps = List.of(w.playerSlot(0));
            Random r4 = new Random(13L);
            Tank en = w.debugAddEnemy(EnemyType.NORMAL, 40, 40, Dir.DOWN);
            en.aiSlot = 0;
            Brain.pickTarget(en, Brain.Phase.CHASE_PLAYER, ps, r4);
            double ax = en.aimX;
            ps.get(0).tank.x += 5 * Tuning.TILE;
            a.isTrue("玩家跑开后瞄准点仍停在旧坐标（快照不是实时追尾）",
                    en.aimX == ax && Math.abs(en.aimX - ps.get(0).tank.centerX()) > 30);

            // WANDER 段不设坐标，返回持久方向（原版只改低位方向位）
            a.isTrue("WANDER 段返回方向而不是坐标目标",
                    Brain.pickTarget(en, Brain.Phase.WANDER, ps, r4) != null && !en.hasAim);
        }
    }
}

