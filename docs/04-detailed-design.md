# 坦克大战 · 详细设计

版本：v1.0
上游：`03-architecture.md`
本文档是编码阶段的唯一依据：**每个数值、每个判定顺序、每张地图都在这里定死**。

---

## 1. 数值总表（`Tuning.java`）

所有可调参数集中在这里，代码其他位置**不得出现字面量**。

### 1.1 网格与尺寸

| 常量 | 值 | 单位 | 说明 |
| --- | --- | --- | --- |
| `TILE` | 16 | px | 大格边长 |
| `CELL` | 8 | px | 小格边长（碰撞/破坏粒度） |
| `FIELD` | 208 | px | 战场边长 = 13 × 16 |
| `TILES` | 13 | 格 | 每边大格数 |
| `CELLS` | 26 | 格 | 每边小格数 |
| `TANK_SIZE` | 16 | px | 坦克边长 |
| `BULLET_SIZE` | 6 | px | 子弹边长 |
| `BASE_TILES` | 2 | 格 | 基地边长（大格），基地占 2×2 大格 = 32×32px |
| `SNAP_THRESHOLD` | 4.0 | px | 转向吸附的最大距离（半格） |
| `BRICK_CELLS_PER_HIT` | 1 | 格 | 一发子弹最多削掉几个砖 cell（4 发清一块砖） |
| `STEEL_CELLS_PER_HIT` | 2 | 格 | 满级一发最多削掉几个钢 cell（2 发清一块钢） |

**基地尺寸的更正**：需求文档初稿写"2×2 小格"，与 FC 原版不符。原版老鹰是
32×32 像素 = **2×2 大格 = 4×4 小格**。本文档按 2×2 大格实现，并已回改需求文档。

### 1.2 玩家

| 常量 | 值 | 说明 |
| --- | --- | --- |
| `PLAYER_SPEED` | 45 | px/s，四个星级都不变（原版 60 帧里 48 帧各走 1px，bc.asm:4712-4721 门控；早期表格写 72 是复刻初版取值，`Tuning.PLAYER_SPEED = 45.0` 为准） |
| `PLAYER_BULLET_SLOW` | 240 | px/s，0 星 |
| `PLAYER_BULLET_FAST` | 380 | px/s，1~3 星 |
| `PLAYER_MAX_BULLETS_LOW` | 1 | 0~1 星同屏弹数 |
| `PLAYER_MAX_BULLETS_HIGH` | 2 | 2~3 星同屏弹数 |
| `PLAYER_FIRE_CD` | 0.35 | s，枪口冷却 |
| `PLAYER_LIVES` | 5 | 初始命数。原版为 3（bc.asm:674-676 `LDA #3 / STA Player1_Lives`），本作取 5，属已知偏差；`Settings.DEFAULT_LIVES` 引用本常量，不再另写字面量 |
| `PLAYER_RESPAWN_DELAY` | 1.0 | s |
| `PLAYER_INVULN` | 3.0 | s，复活后的短暂无敌 |
| `HELMET_DURATION` | 5.0 | s，吃头盔后的无敌时长（与时钟语义独立，原先误借用 `CLOCK_DURATION`） |
| `STAR_MAX` | 3 | 星级上限 |
| `STAR_STEEL_LEVEL` | 3 | 达到该星级可破钢 |

### 1.3 敌人

| 常量 | 值 | 说明 |
| --- | --- | --- |
| `ENEMY_MAX_ON_FIELD` | 4 | 同屏上限 |
| `ENEMY_PER_STAGE` | 20 | 每关总数 |
| `POWERUP_CARRIER_COUNT` | 3 | 每关道具兵数量（原版 3 辆） |
| `ENEMY_THINK_MIN` | 0.4 | s，AI 决策间隔下限 |
| `ENEMY_THINK_MAX` | 1.1 | s，AI 决策间隔上限 |
| `AI_RESPAWN_DELAY_BASE` | 190 | 原版 `Respawn_Delay` 基数，AI 目标切换阈值的分母 |
| `AI_RESPAWN_DELAY_PER_STAGE` | 4 | 每关递减量：`D = 190 - 4*关卡` |

> 敌人开火已无冷却常量：对齐原版为「每帧 1/32 概率 + 每辆同屏 1 发」。
> 玩家移速 `PLAYER_SPEED = 45` px/s（原版 64 帧里 48 帧走 1px）。

### 1.4 敌人类型表

| 类型 | 速度 px/s | 子弹 px/s | HP | 分数 | 颜色序列（按剩余 HP） |
| --- | --- | --- | --- | --- | --- |
| NORMAL | 30 | 260 | 1 | 100 | 灰 |
| FAST | 60 | 260 | 1 | 200 | 浅灰 |
| POWER | 30 | 380 | 1 | 300 | 绿 |
| ARMOR | 30 | 260 | 4 | 400 | 紫 → 蓝 → 绿 → 白 |

`ARMOR` 的 4 HP 对应 4 段颜色：满 HP 紫，3 蓝，2 绿，1 白。

### 1.5 生成与道具

| 常量 | 值 | 说明 |
| --- | --- | --- |
| `SPAWN_BLINK` | 1.0 | s，生成点闪烁时长 |
| `SPAWN_RETRY` | 0.5 | s，落地被占后的重试间隔 |
| `SPAWN_INTERVAL` | 1.2 | s，两次生成之间的最小间隔 |
| `POWERUP_LIFETIME` | 20.0 | s，道具存在时长 |
| `POWERUP_BLINK_HZ` | 2.0 | Hz，道具与道具兵的闪烁频率 |
| `SHOVEL_DURATION` | 20.0 | s，铁锹生效时长 |
| `SHOVEL_BLINK_LAST` | 3.0 | s，到期前开始闪烁的时长 |
| `CLOCK_DURATION` | 5.0 | s，时钟冻结时长 |

### 1.6 状态机计时

| 常量 | 值 | 说明 |
| --- | --- | --- |
| `INTRO_DURATION` | 2.0 | s，`STAGE N` 显示时长 |
| `CLEAR_DURATION` | 2.0 | s，`STAGE CLEAR` 显示时长 |
| `GAMEOVER_FREEZE` | 1.5 | s，基地爆炸后静止时长 |
| `STEP` | 1/60 | s，逻辑步长 |

### 1.7 分数

| 事件 | 分值 |
| --- | --- |
| 击毁 NORMAL / FAST / POWER / ARMOR | 100 / 200 / 300 / 400 |
| 拾取道具 | 500 |
| 通关第 n 关 | 1000 × n |

---

## 2. 数据结构

### 2.1 Rect（矩形）

```java
public final class Rect {
    public final double x, y, w, h;
    public boolean overlaps(Rect o) {
        return x < o.x + o.w && x + w > o.x && y < o.y + o.h && y + h > o.y;
    }
    public Rect moved(double dx, double dy) { return new Rect(x+dx, y+dy, w, h); }
    public Rect at(double nx, double ny)     { return new Rect(nx, ny, w, h); }
}
```

用 `double` 而非 `int`：坦克位置是连续的，取整会引入 ±0.5px 的抖动。

### 2.2 Grid（地形网格）

```java
public final class Grid {
    private final byte[] cells = new byte[CELLS * CELLS];   // 26×26

    public byte at(int cx, int cy);                  // 越界返回 STEEL（当作墙）
    public void set(int cx, int cy, byte type);
    public void fillTile(int tx, int ty, byte type); // 把一个 tile 的 4 个 cell 全设
    public Rect baseRect();                          // 基地矩形
}
```

**越界返回 STEEL** 是一处刻意的设计：让"战场外"与"钢墙"共用同一套判定，
省掉边界特判，且语义正确（都不能通过）。

### 2.3 Tank

```java
public final class Tank {
    public final boolean isPlayer;
    public EnemyType type;          // 敌人类型；玩家为 null
    public double x, y;
    public Dir dir;
    public double speed, bulletSpeed;
    public int hp;
    public int maxBullets;
    public double fireCooldown;     // 剩余冷却
    public boolean alive;
    public double invulnTimer;      // >0 无敌
    public boolean powerUpCarrier;  // 道具兵（白闪）
    // AI 字段（仅敌人）
    public int aiSlot = -1;         // 稳定槽位 0..3；双人时按奇偶分流目标
    public Dir wantDir;
    public int stuckCount;          // 连续被阻挡次数
    public double aimX, aimY;       // 目标坐标快照（原版 AI_X_Aim / AI_Y_Aim）
    public boolean hasAim;          // 是否已有坐标目标（游走阶段为 false）
    public double retargetTimer;    // 距上次重选的秒数，仅用于超时兜底
    public boolean aiHold;          // 测试/调试：锁死朝向不再重选
}
```

玩家与敌人共用 `Tank`，用 `isPlayer` 区分。理由：它们的移动、碰撞、炮口逻辑
完全一致，拆成两个类会产生大量重复代码。差异通过字段（`type`、`maxBullets`）表达。

### 2.4 Bullet

```java
public final class Bullet {
    public double x, y;
    public Dir dir;
    public double speed;
    public final Tank owner;
    public final boolean fromPlayer;
    public boolean alive;
}
```

`fromPlayer` 从 `owner.isPlayer` 复制而非每次查 owner：owner 可能已被移除，
复制一份避免空指针。

### 2.5 PowerUp

```java
public final class PowerUp {
    public PowerUpType type;
    public double x, y;          // 左上角
    public double life;          // 剩余存在时间
    public boolean alive;
}
```

### 2.6 World

```java
public final class World {
    public final Grid grid;
    public final List<Tank> tanks;
    public final List<Bullet> bullets;
    public final List<PowerUp> powerUps;
    public final List<Effect> effects;
    public final EnemySpawner spawner;
    public final Scoring scoring;
    public GameState state;
    public int stage;                       // 1..10
    public int lives;
    public int star;
    public Tank player;                     // 可能为 null（重生间隙）
    public double stateTimer;
    public double shovelTimer;
    public double clockTimer;
    public Dir baseSteelRestore;            // 见 §7.4
    public final Random rng;
    public final Input input = new Input();
}
```

---

## 3. 移动算法

### 3.1 坦克能否占据位置

```java
static boolean tankCanOccupy(World w, Rect r, Tank self) {
    // 1) 出界
    if (r.x < 0 || r.y < 0 || r.x + r.w > FIELD || r.y + r.h > FIELD) return false;

    // 2) 地形：覆盖的所有 cell 都不可阻挡
    int c0 = floor(r.x / CELL), c1 = floor((r.x + r.w - 1) / CELL);
    int r0 = floor(r.y / CELL), r1 = floor((r.y + r.h - 1) / CELL);
    for (int cy = r0; cy <= r1; cy++)
        for (int cx = c0; cx <= c1; cx++)
            if (TileType.blocksTank(grid.at(cx, cy))) return false;

    // 3) 其他坦克
    for (Tank o : w.tanks)
        if (o != self && o.alive && r.overlaps(o.rect())) return false;

    return true;
}
```

注意 `- 1`：坦克占 `[x, x+16)`，右边界是 `x+15`，直接除以 8 会多算一格。

### 3.2 转向吸附

```java
void tryTurn(Tank t, Dir nd) {
    if (t.dir == nd) return;
    t.dir = nd;
    boolean horiz = (nd == LEFT || nd == RIGHT);
    double cur   = horiz ? t.y : t.x;
    double snap  = Math.round(cur / CELL) * CELL;
    if (Math.abs(snap - cur) > SNAP_THRESHOLD) return;   // 太远，放弃
    Rect test = horiz ? t.rect().at(t.x, snap) : t.rect().at(snap, t.y);
    if (tankCanOccupy(w, test, t)) { if (horiz) t.y = snap; else t.x = snap; }
}
```

### 3.3 移动 + 贴墙

```java
void move(Tank t, double dt) {
    double dist = t.speed * dt;
    double nx = t.x + DX[t.dir] * dist;
    double ny = t.y + DY[t.dir] * dist;

    if (tankCanOccupy(w, t.rect().at(nx, ny), t)) { t.x = nx; t.y = ny; return; }

    // 分步逼近：从整步开始按 0.5px 递减，取第一个可行位置
    for (double step = dist; step > 0; step -= 0.5) {
        double px = t.x + DX[t.dir] * step;
        double py = t.y + DY[t.dir] * step;
        if (tankCanOccupy(w, t.rect().at(px, py), t)) { t.x = px; t.y = py; return; }
    }
    // 完全动不了：标记卡住（AI 据此换方向）
    t.stuckCount++;
}
```

**0.5px 步长**：坦克最小可感知位移，足够贴墙，又不会让循环跑太久（最多 288 次）。

### 3.4 冰面行为

需求 C6 要求冰面打滑。实现方式：在冰上时，松开方向键后仍有惯性滑行。

```java
// Tank 增加滑行速度字段
double slideVx, slideVy;

void updateTankOnIce(Tank t, double dt) {
    boolean onIce = TileType.isIce(grid.at(cellOf(t.x + 8), cellOf(t.y + 8)));
    if (onIce && !inputHeld) {
        // 以 PLAYER_SPEED * 0.6 的初速滑行，按 300 px/s² 减速
        double sp = Math.hypot(slideVx, slideVy);
        if (sp > 0) {
            sp = Math.max(0, sp - 300 * dt);
            // 以 sp 的速度尝试移动
            ...
        }
    }
}
```

为控制复杂度：**只对玩家生效**（敌人 AI 在冰上打滑会让行为不可预测，
原版敌人也基本不利用冰面）。这一点记录为对原版的简化。

---

## 4. 射击

```java
void fire(Tank t) {
    if (t.fireCooldown > 0 || !t.alive) return;

    // 同屏弹数上限
    int mine = 0;
    for (Bullet b : bullets) if (b.alive && b.owner == t) mine++;
    if (mine >= t.maxBullets) return;

    t.fireCooldown = PLAYER_FIRE_CD;      // 仅玩家有冷却；敌人按原版每帧 1/32 概率

    double cx = t.x + TANK_SIZE / 2.0;
    double cy = t.y + TANK_SIZE / 2.0;
    double off = TANK_SIZE / 2.0 + BULLET_SIZE / 2.0;   // 8 + 3 = 11

    Bullet b = new Bullet();
    b.dir    = t.dir;
    b.speed  = t.bulletSpeed;
    b.owner  = t;
    b.fromPlayer = t.isPlayer;
    b.x = cx + DX[t.dir] * off - BULLET_SIZE / 2.0;
    b.y = cy + DY[t.dir] * off - BULLET_SIZE / 2.0;
    b.alive = true;
    bullets.add(b);
    // 播开炮音效（由 UI 层监听事件，见 §10）
}
```

**炮口偏移 11px**：坦克中心到炮口 8px（半身），子弹半宽 3px，保证子弹出生时
不与坦克自身重叠，否则第一帧就会触发与自己的碰撞。

---

## 5. 子弹更新与命中

### 5.1 扫掠

```java
void updateBullets(double dt) {
    for (Bullet b : bullets) {
        if (!b.alive) continue;
        double remain = b.speed * dt;
        while (remain > 0 && b.alive) {
            double step = Math.min(2.0, remain);    // 每次 ≤2px
            remain -= step;
            b.x += DX[b.dir] * step;
            b.y += DY[b.dir] * step;
            resolveBullet(b);
        }
    }
    bullets.removeIf(b -> !b.alive);
}
```

### 5.2 命中顺序（**重要**）

严格按此顺序，任一命中即返回：

```java
void resolveBullet(Bullet b) {
    Rect r = new Rect(b.x, b.y, BULLET_SIZE, BULLET_SIZE);

    // ① 出界 → 消失
    if (r.x < 0 || r.y < 0 || r.x + r.w > FIELD || r.y + r.h > FIELD) { b.alive = false; return; }

    // ② 地形（砖/钢/基地）；水/草/冰放行
    int brickBudget = BRICK_CELLS_PER_HIT;   // 砖：1 格/发 → 4 发一块
    int steelBudget = STEEL_CELLS_PER_HIT;   // 钢：2 格/发 → 2 发一块（仅 3 星）
    for (cell in 重叠的 cell，按「前沿 → 离弹道近」排序) {
        switch (type) {
            case BRICK -> { if (brickBudget-- > 0) 移除该 cell; }
            case STEEL -> {
                if (b.fromPlayer && star >= STAR_STEEL_LEVEL && steelBudget-- > 0) 移除;
            }
            case BASE  -> { onBaseDestroyed(); b.alive = false; return; }
            default -> { /* 放行 */ }
        }
    }
    if (碰到砖) { 碎块粒子; b.alive = false; return; }   // 命中即停下
    if (碰到钢) { b.alive = false; return; }

    // ③ 坦克：只打敌对阵营；无敌状态免疫
    for (Tank t : tanks) {
        if (!t.alive || t.invulnTimer > 0 || t == b.owner) continue;
        if (t.isPlayer == b.fromPlayer) continue;      // 同阵营不打
        if (r.overlaps(t.rect())) { hitTank(t, b); b.alive = false; return; }
    }

    // ④ 子弹对撞：仅玩家弹 vs 敌弹
    for (Bullet o : bullets) {
        if (o == b || !o.alive || o.fromPlayer == b.fromPlayer) continue;
        if (r.overlaps(o.rect())) { b.alive = false; o.alive = false; return; }
    }
}
```

**为什么地形优先于坦克**：需求 §3.2 已说明——贴墙的敌人应该先被墙挡住，
而不是隔着墙吃伤害。

**为什么同阵营子弹互不伤害**：原版敌人子弹不会误伤友军。玩家弹同理不能伤玩家。

### 5.3 撞墙的缺口形状

子弹是 6×6，落在 8×8 cell 上时可能同时覆盖 2 个 cell（横向或纵向）。

**每发有配额，不是打掉所有重叠格**：

| 地形 | 单发上限 | 一块 tile（2×2 cell） | 常量 |
|---|---|---|---|
| 砖 | 1 格 | 4 发打空 | `Tuning.BRICK_CELLS_PER_HIT` |
| 钢（3 星） | 2 格 | 2 发打空 | `Tuning.STEEL_CELLS_PER_HIT` |

配额花在**排序后**的前几格上：先按沿飞行方向的"前沿度"降序（`ahead`），
同一深度再按到弹道中线的垂直距离升序（`offAxis`）。排序是必需的——否则
打掉哪一格由 `cy/cx` 的循环次序决定，缺口会长在玩家没瞄的地方。

配额而非"全打掉"是为了对上原版手感：一炮一大片砖会让砖墙失去掩体意义，
也不再需要走位绕行。缺口位置随瞄准点变化，仍是原版"砖墙被打出不规则缺口"
的来源。

### 5.4 击中坦克

```java
void hitTank(Tank t, Bullet b) {
    if (t.isPlayer) {
        // 玩家只有无敌能免伤，已在 ③ 中排除
        onPlayerDestroyed();
        return;
    }
    t.hp--;
    if (t.hp <= 0) {
        t.alive = false;
        scoring.add(t.type.score());
        spawner.onEnemyKilled(t);
        explosion(t.x + 8, t.y + 8, 8);
        if (t.powerUpCarrier) spawnPowerUp();
    } else {
        // 装甲坦变色（渲染层按 hp 取色）
        effects.add(Effect.hitSpark(t.x + 8, t.y + 8));
    }
}
```

---

## 6. 敌人 AI

### 6.1 状态

敌人没有决策计时器——重选目标是**事件驱动**的：只在坐标落到 8px 格点时掷一次 1/16 的骰子
（原版 `Check_TileReach`，`probe/bc.asm:4794-4806`）。两次重选之间方向保持不变，
敌人因此会一条直线走到底。

| 字段 | 含义 |
| --- | --- |
| `aiSlot` | 稳定槽位 0..3；双人时偶数盯玩家1、奇数盯玩家2 |
| `aimX` / `aimY` | 目标坐标**快照**，玩家之后跑开也不改 |
| `hasAim` | 游走阶段为 false（没有坐标目标，只有一个持久随机方向） |
| `retargetTimer` | 距上次重选的秒数，只用于超时兜底 |
| `stuckCount` | 连续被阻挡次数，≥2 时按原版规则换向 |

### 6.2 决策算法

目标阶段完全由**本关经过秒数**决定，对齐原版 `Get_RandomAim`（`probe/bc.asm:5172`）：

```java
// D = 190 - 4*关卡号（原版 Respawn_Delay，名字有误导：只用作阈值分母）
Phase phase(int stage, double stageTime) {
    double d = respawnDelay(stage);              // max(190 - 4*stage, 8)
    if (stageTime < d / 8) return WANDER;        // 开局：随机游走
    if (stageTime < d / 4) return CHASE_PLAYER;  // 中段：追玩家
    return ATTACK_BASE;                          // 后段：直扑基地
}

void updateEnemy(Tank t, double dt) {
    Phase ph = phase(stage, stageTime);

    // ① 重选目标的时机：8px 格点对齐 且 掷中 1/16（原版 Check_TileReach）
    //    timeout 只是兜底：坐标若永远落不到格点，敌人会一路撞墙
    t.retargetTimer += dt;
    if (t.retargetTimer >= AI_RETARGET_TIMEOUT
            || (aligned(t) && rng.nextInt(16) == 0)) {
        t.retargetTimer = 0;
        t.wantDir = pickTarget(t, ph, players, rng);   // 游走阶段返回持久随机方向
        if (t.wantDir == null) t.wantDir = steerToAim(t, rng, grid, tanks);
        t.stuckCount = 0;
    }

    // ② 转向 + 移动
    tryTurn(t, t.wantDir);
    boolean moved = move(t, dt);

    // ③ 撞墙：3/4 走 Get_RandomStatus（其中 1/2 小幅转 ±1、1/2 重选目标），
    //    1/4 走格点分支只改方向位（原版 GetRnd_CheckObj）
    if (!moved && t.stuckCount >= 2) {
        t.stuckCount = 0;
        boolean reaim = rng.nextInt(4) != 0;        // 3/4 走 Get_RandomStatus
        if (reaim && rng.nextInt(2) != 0) {         // 其中 1/2 重选目标
            t.wantDir = pickTarget(t, ph, players, rng);
            if (t.wantDir == null) t.wantDir = steerToAim(t, rng, grid, tanks);
        } else {
            t.wantDir = turnByOne(t.dir, rng);      // 小幅转 ±1（方向不改对向）
        }
    }

    // ④ 开火：每帧 1/32 概率，无瞄准加成、无冷却（原版 probe/bc.asm:5796）
    if (rng.nextInt(32) == 0) fire(t);
}

/** 目标坐标快照：追玩家阶段按槽位奇偶选人，选不到才退化打基地（原版 Get_RandomAim）。 */
Dir pickTarget(Tank t, Phase ph, List<Player> ps, Random rng) {
    if (ph == WANDER) { t.hasAim = false; return randomDir(rng); }   // 无坐标，只有向
    Player p = (ph == ATTACK_BASE) ? null : playerFor(t, ps);
    if (p == null) { t.aimX = Grid.baseRect().centerX();              // 基地 $78/$D8
                     t.aimY = Grid.baseRect().centerY(); }
    else { t.aimX = p.tank.centerX(); t.aimY = p.tank.centerY(); }
    t.hasAim = true;
    return null;                                                     // 朝向交给 steerToAim
}

/** 偶数槽盯玩家1、奇数槽盯玩家2；该玩家出局才换另一个，都出局返回 null（打基地）。 */
Player playerFor(Tank t, List<Player> ps) {
    if (ps.isEmpty()) return null;
    int want = (t.aiSlot & 1);                       // 0→玩家1，1→玩家2
    if (want < ps.size() && !ps.get(want).isOut()) return ps.get(want);
    for (Player p : ps) if (!p.isOut()) return p;     // 退化：打还活着的那个
    return null;
}
```

### 6.3 `steerTo`：由坐标快照选方向

目标坐标先写进 `aimX/aimY`（见 §6.2 的 `pickTarget`），再统一交给 `Brain.steerToAim`
读取快照选方向；`steerTo` 是纯函数，只做「朝某点该往哪走」的判断：

```java
Dir steerTo(Tank e, double tx, double ty, Random rng, Grid g, List<Tank> tanks) {
    double dx = tx - e.centerX(), dy = ty - e.centerY();

    // 主方向：原版 AI_Status 查表（probe/bc.asm:6423）是硬编码 Y 轴优先——
    // 只要 dy != 0 就选上/下，只有 dy == 0 才看左右。
    // 不是「差距大的轴优先」：那样敌人在横向拉锯时会朝侧面飘。
    Dir primary   = dy != 0 ? (dy < 0 ? UP : DOWN)
                  : dx != 0 ? (dx < 0 ? LEFT : RIGHT) : UP;
    // 备用方向：主方向走不通时换另一轴（原版没有这一层，是本项目防卡死的容错）
    Dir secondary = dy != 0 ? (dx < 0 ? LEFT : RIGHT) : DOWN;

    if (canStartMove(e, primary, ...))   return primary;
    if (canStartMove(e, secondary, ...)) return secondary;
    return randomDir(rng);   // 两轴都堵死也要给方向，否则原地顶墙
}
```

`canStartMove` 用 `TANK_MOVE_STEP * 2` 的极小步长试探而非一整格：坦克常常紧贴墙面，
按格子探会把可通行误判成通行，选出的方向立刻撞墙，敌人就在原地抖动。

### 6.4 相对旧版的删除项

- 删除「加权随机 55/30/15」配比：方向不再随机混合，由阶段唯一决定。
- 删除「曼哈顿距离 < 8 tiles 才追玩家」的距离门控，改由阶段控制。
- 删除开火瞄准加成（0.90 / 0.35）与 0.6~1.6s 冷却，改为每帧 1/32。
- 保留 `canStartMove` 的 1px 起步试探：用于避免选出的方向立刻撞墙导致抖动。

### 6.5 防止抖动

如果敌人每帧都重新选方向，会出现"原地左右摇摆"。三道保险：

1. **格点门控 + 1/16 概率**：重选只在 8px 对齐时才有机会发生，实测改向间隔 2.4~6.6s。
2. `wantDir` 与当前 `dir` 分开：决策产出 `wantDir`，移动始终朝 `wantDir`。
3. `stuckCount` 只在完全无法移动时累加，能移动就不换向；撞墙后按原版 `GetRnd_CheckObj` 换向。

实测对照（`probe/AiPressure.java`，120s，玩家钉住不动，9 组种子×关卡）：改前的「每 0.4~1.1s
定时重选」模型改向间隔 0.1~0.2s、敌弹最高 683 发/分（剧烈抖动）；现模型复测为改向间隔
2.4~6.6s、敌弹 38~203 发/分、最近逼近玩家 80~143px、逼近基地 24~49px，且 9 组全部把基地打掉
——方向更持久，敌人仍在有效进攻，没有退化成沿墙乱转。

---

## 7. 敌人生成器

### 7.1 生成点

| 点 | tile 坐标 | 说明 |
| --- | --- | --- |
| SPOT_LEFT | (0, 0) | 左上 |
| SPOT_MID | (6, 0) | 中上 |
| SPOT_RIGHT | (12, 0) | 右上 |

每个生成点占 2×2 小格（cell）= 1 大格 16px，正好是坦克尺寸，与原版一致。
三点中心落在 x = 8 / 104 / 200，关于战场中线（104）对称；右点能取 12
正因为只占 1 格宽（12 + 1 = 13，不越界）。

### 7.2 生成流程

```java
class EnemySpawner {
    int remainingToSpawn;         // 本关还剩几辆未生成
    int killed;
    List<EnemyType> queue;        // 按顺序出场（20 项）
    Set<Integer> carrierIndices;  // 哪几个 index 是道具兵（3 个）
    SpawnPoint active;            // 当前正在闪烁的生成点，可为 null
    double blinkTimer;
    double retryTimer;
    double intervalTimer;

    void update(World w, double dt) {
        // 有正在闪烁的点：推进闪烁，到点则落地
        if (active != null) {
            blinkTimer -= dt;
            if (blinkTimer <= 0) { placeEnemy(w); active = null; intervalTimer = SPAWN_INTERVAL; }
            return;
        }
        if (intervalTimer > 0) { intervalTimer -= dt; return; }

        int alive = countAliveEnemies(w);
        if (alive >= ENEMY_MAX_ON_FIELD) return;
        if (remainingToSpawn <= 0) return;

        // 选生成点：优先"附近最空"的点
        active = pickSpot(w);
        blinkTimer = SPAWN_BLINK;
    }

    void placeEnemy(World w) {
        if (spotBlocked(w, active)) {          // 落点被坦克/子弹占据
            retryTimer = SPAWN_RETRY;
            active = pickSpot(w);              // 换点重试
            blinkTimer = SPAWN_BLINK;
            return;
        }
        EnemyType t = queue.get(20 - remainingToSpawn);
        boolean carrier = carrierIndices.contains(20 - remainingToSpawn);
        w.tanks.add(Tank.enemy(t, active, carrier));
        remainingToSpawn--;
    }
}
```

### 7.3 生成点选择

```java
SpawnPoint pickSpot(World w) {
    // 统计每个生成点周围 2 tiles 内的坦克数，取最少者；并列取随机
    SpawnPoint best = null; int bestCount = Integer.MAX_VALUE;
    for (SpawnPoint p : SpawnPoint.values()) {
        int c = countTanksNear(w, p);
        if (c < bestCount) { best = p; bestCount = c; }
    }
    return best;
}
```

**为什么不用纯随机**：三个点随机时，容易出现"连续三次同一个点"，
玩家会觉得被针对；取最空的点更接近原版的分布感。

### 7.4 落地被占的处理

`spotBlocked` 检查生成点 16×16（与坦克同尺寸）区域是否与任何坦克/子弹重叠。
若被占，**换一个点重新闪烁 1s**（而不是原地无限重试），避免玩家看到
一个永远不落地的闪烁标记。

### 7.5 道具兵分配

```java
// 关卡开始时
carrierIndices.clear();
List<Integer> pool = IntStream.range(0, 16).boxed().collect(toList());
Collections.shuffle(pool, rng);
for (int i = 0; i < POWERUP_CARRIER_COUNT; i++) carrierIndices.add(pool.get(i));
```

从**前 16 辆**中选 3 辆，保证道具兵不会全挤在最后，玩家每关都能见到道具。

### 7.6 关卡构成

```java
List<EnemyType> buildQueue(int stage) {
    // 基础构成：随关卡递增难度
    // 第1关：12 普通, 4 快速, 3 快炮, 1 装甲
    // 每过一关，普通 -1，装甲 +1，直到构成稳定
}
```

具体表见 §9.2。

---

## 8. 道具

### 8.1 类型与效果

```java
public enum PowerUpType {
    STAR,      // 星级 +1
    GRENADE,   // 全屏敌人消灭（不计击杀分，只加拾取分）
    HELMET,    // 无敌 5s
    CLOCK,     // 敌人冻结 5s
    SHOVEL,    // 基地变钢 20s
    TANK       // 生命 +1
}
```

### 8.2 生成位置

```java
void spawnPowerUp() {
    // 在战场内随机找一个"不被地形阻挡的 2×2 cell 区域"
    for (int attempt = 0; attempt < 200; attempt++) {
        int cx = rng.nextInt(CELLS - 2);
        int cy = rng.nextInt(CELLS - 2);
        if (areaIsFree(cx, cy, 2, 2)) { 放置; return; }
    }
    // 200 次都找不到：放弃本次掉落（不要死循环）
}
```

`areaIsFree` 要求 4 个 cell 都是 EMPTY（不能放在水里/砖上，否则玩家拿不到）。

### 8.3 拾取判定

```java
// 每帧检查玩家矩形与每个道具矩形是否重叠
if (player != null && player.alive && player.rect().overlaps(p.rect())) {
    apply(p); p.alive = false; scoring.add(500); effects.add(Effect.pickup(p.x, p.y));
}
```

### 8.4 铁锹的基地保护

```java
void applyShovel(World w) {
    shovelTimer = SHOVEL_DURATION;
    // 把基地周围一圈（4×4 tile 外框，去掉基地本身的 2×2）设为 STEEL
    for (int ty = 10; ty <= 12; ty++)
        for (int tx = 5; tx <= 8; tx++)
            if (!isBaseTile(tx, ty)) grid.fillTile(tx, ty, STEEL);
    shovelTilesSnapshot = 记录原本是砖的位置;
}
```

到期恢复：

```java
void updateShovel(double dt) {
    if (shovelTimer <= 0) return;
    shovelTimer -= dt;
    boolean blinking = shovelTimer <= SHOVEL_BLINK_LAST;
    if (shovelTimer <= 0) {
        // 恢复为砖（即使玩家已经把某些格子打掉，也只恢复"原本是砖"的位置）
        for (pos : shovelTilesSnapshot) if (grid.at(pos) == STEEL) grid.set(pos, BRICK);
    }
}
```

**只恢复仍为 STEEL 的格子**：如果钢墙被满级玩家打掉了，不要把它变回砖，
否则会出现"凭空长墙"。

### 8.5 时钟

```java
void updateClock(double dt) {
    if (clockTimer <= 0) return;
    clockTimer -= dt;
    // 冻结实现：在 updateEnemies 与 updateBullets 中提前返回
}
```

冻结期间：敌人不移动、不开火、敌弹不移动。玩家可以自由行动。
这是原版时钟道具的爽点。

---

## 9. 关卡数据

### 9.1 编码格式

每张地图 13 行，每行 13 个 tile，**每个 tile 固定 2 个字符 → 一行 26 字符**。

| 位置 | 含义 |
| --- | --- |
| 首字符 | 地形类型：`.` 空 / `B` 砖 / `S` 钢 / `W` 水 / `G` 草 / `I` 冰 |
| 次字符 | 该 tile 的 8×8 子块掩码（hex）：bit0=左上、bit1=右上、bit2=左下、bit3=右下 |

砖与钢按掩码逐格落位，因此「半块砖」「带缺口的墙」能精确复现原版：`B3` 是只有
上半两格是砖，`Bf` 是整格砖，`Sf` 是整格钢。水/草/冰不分块，一律写 `f`。

**基地不写在数据里**——原版 35 关基地位置完全相同，加载时强制填充（见 §9.3）。

> 早期文档记录的「一行 13 字符、地形字符直接铺满、数据里写 `E` 标基地」是复刻
> 初版手工设计 10 关时的格式。转录原版 ROM 关卡数据后已换成上述 26 字符编码，
> `E` 相应废弃；§9.2 旧样例里的 `E` 与 13 字符宽度均属过时，勿再照抄。

### 9.2 35 关地图

**地图数据以 `src/model/StageData.java` 的 `MAPS` 为唯一来源**（35 张，索引 0 是第 1 关）。
本文档不再逐张复制全部地图：曾有 10 张样例与代码长期脱节，贴全文只会制造第二个
需要人工同步的副本。下面两张是真实格式样例。

约定：第 1 行是顶部，第 13 行是底部。基地固定在 tile (6,11)-(7,12)（加载时强制
填充）；玩家出生 tile (4,12) 必须为空；三个敌人生成 tile (0,0)、(6,0)、(12,0)
必须无地形阻挡——注意判据是「可站立」而非「整 tile 为空」：原版第 32 关顶行
两个角都是冰地 `If`（见 `StageData.java` 第 1 行），坦克照样能在那儿落地，
按「必须是 `.`」判会误报，所以 `TestStage` S3 走 `Collision.terrainFree`。

**Stage 1** —— 构成 18 普通 / 2 快速 / 0 快炮 / 0 装甲

```
.f.f.f.f.f.f.f.f.f.f.f.f.f
.fBf.fBf.fBf.fBf.fBf.fBf.f
.fBf.fBf.fBf.fBf.fBf.fBf.f
.fBf.fBf.fBfSfBf.fBf.fBf.f
.fBf.fBf.fB3.fB3.fBf.fBf.f
.fB3.fB3.fBc.fBc.fB3.fB3.f
Bc.fBcBc.fB3.fB3.fBcBc.fBc
S3.fB3B3.fBc.fBc.fB3B3.fS3
.fBc.fBc.fBfBfBf.fBc.fBc.f
.fBf.fBf.fBf.fBf.fBf.fBf.f
.fBf.fBf.fB3.fB3.fBf.fBf.f
.fBf.fBf.fB8BcB4.fBf.fBf.f
.f.f.f.f.fBa.fB5.f.f.f.f.f
```

**Stage 2** —— 构成 14 普通 / 4 快速 / 0 快炮 / 2 装甲

```
.f.f.fSf.f.f.fSf.f.f.f.f.f
.fB3.fSf.f.f.fBf.fBf.fBf.f
.fBf.f.f.f.fBfBf.fBfSfBf.f
.f.f.fBf.f.f.f.f.fSf.f.f.f
Gf.f.fBf.f.fSf.f.fBfGfBfSf
GfGf.f.f.fBf.f.fSf.fGf.f.f
.fBfBfBfGfGfGfSf.f.fGfBf.f
.f.f.fSfGfBf.fBf.fBf.fBf.f
SfBf.fSf.fBf.fBf.f.f.fBf.f
.fBf.fBf.fBfBfBf.fBfSfBf.f
.fBf.fBf.fBfBfBf.f.f.f.f.f
.fBf.f.f.fB8BcB4.fBf.fBf.f
.fBf.fBf.fBa.fB5.fBfBfBf.f
```

> **注**：`TestStage` 分 7 组逐关断言（组名即 `src/model/TestStage.java` 里的
> `a.group(...)`）：**S1** 关卡数 = 35 且每关构成 = 20 辆、**S2** 每关 13 行且每行
> 26 字符、**S3** 三个敌人生成点可站立、**S4** 玩家出生点 tile 字符为 `.`、
> **S5** 加载后基地 4 tile 全为 BASE、**S6** 玩家出生点可站立、
> **S7** 地形类型字符与掩码字符合法。**任何一张图写错，测试直接失败。**

### 9.3 关卡加载

见 `StageData.load(int stage)`，要点：

```java
for (int tx = 0; tx < Tuning.TILES; tx++) {
    char type = row.charAt(tx * 2);              // 首字符 → 地形类型
    int  bits = hexBits(row.charAt(tx * 2 + 1)); // 次字符 → 子块掩码
    byte t = typeOf(type);
    if (t == TileType.BRICK || t == TileType.STEEL) {
        // 1 个 16px tile = 2×2 个 8px cell，按 4 bit 逐格落位
        if ((bits & 0b0001) != 0) g.set(tx * 2,     ty * 2,     t);
        if ((bits & 0b0010) != 0) g.set(tx * 2 + 1, ty * 2,     t);
        if ((bits & 0b0100) != 0) g.set(tx * 2,     ty * 2 + 1, t);
        if ((bits & 0b1000) != 0) g.set(tx * 2 + 1, ty * 2 + 1, t);
    } else if (t != TileType.EMPTY) {
        g.fillTile(tx, ty, t);                   // 水/草/冰整格落位
    }
}
// 末尾强制基地 2×2 大格完整（数据里不记录，避免 35 张图重复同一处）
for (int ty = Grid.BASE_TY; ty < Grid.BASE_TY + Tuning.BASE_TILES; ty++)
    for (int tx = Grid.BASE_TX; tx < Grid.BASE_TX + Tuning.BASE_TILES; tx++)
        g.fillTile(tx, ty, TileType.BASE);
```

`hexBits` 对非法字符返回 `0b1111`（整格），但合法与否由 `TestStage` 的
「非法字符总数 = 0」断言兜住，不会静默变成一堵实心墙。

---

## 10. 事件与音效

`World` 不直接播放音效（否则模型依赖音频）。改为**事件队列**：

```java
public enum GameEvent { FIRE, HIT_BRICK, HIT_STEEL, EXPLODE, PICKUP, STAGE_START, BASE_DESTROYED }

// World 内
private final List<GameEvent> events = new ArrayList<>();
public List<GameEvent> drainEvents() { var r = List.copyOf(events); events.clear(); return r; }
```

UI 层每帧 `drainEvents()` 并播放对应音效。这样 `SoundPlayer` 的可用性
完全不影响内核，也便于测试（断言事件序列）。

播放链路：`GameEvent` → `SoundRom.forEvent(e)`（原版音效字节码 + `Apu2A03`
寄存器级合成 PCM）→ `SoundPlayer` 的混音线程叠加 → `SourceDataLine`。

**混音是必须的，不是优化。** `SourceDataLine.write` 不是混音器：多个线程各写整段
PCM，字节会在设备缓冲里交错。实测（22050Hz 单声道、8KB 线缓冲）：一线程写 7.675s
的通关 jingle 期间，另一线程写 0.128s 的射击音，`write` 只阻塞 0.707s 就返回
——它没等 jingle 放完。而 `CLEAR_DURATION` 只有 2s，两个 jingle（通关 7.68s、
开场 4.12s）必然与切换后的音效交叠，所以破音/断续只在**关卡切换前后**听得出来。

修法：`SoundPlayer` 只保留一条 `sfx-mixer` 线程，把当前所有声部按 10ms 一块
（220 帧）相加后写线；`play()` 只入队立即返回（旧实现每个事件新建一个线程）。
独占型 jingle（`STAGE_START`/`STAGE_CLEAR`/`GAME_OVER`）起播时把**其它 jingle**
淡出 15ms 再停——否则两首曲子会叠成一团。短音效不抢断：原版 4 通道并行，
`GAME_OVER` 三声部 + `PLAYER_DIED` 正好占满 4 通道，同帧抢占会让"最后一命阵亡"
的爆炸音只响 15ms（`World` 在同帧 emit 阵亡音与 `GAME_OVER`）。断言在
`UiSelfTest` U9e/U9f：并发两音的输出总长等于长音而不是「长音 + 短音」，
且开场 jingle 抢断后总长 ≈ 4.1s（不是 11.8s）。

**对局中无背景音乐**：原版 FC《Battle City》(1985) 只有短 jingle 与音效，
没有对局中的循环 BGM。早前曾加过一首素材曲，听感与原版差距过大，已按
「与原版一致」整体移除（含 `MusicPlayer` 与 `assets/audio/bgm/`）。

### 10.1 音源路线：2A03 硬件行为合成（而非采样）

早前一度改为加载 `assets/audio/sfx/*.mp3` 真实采样，但听感与原版差距明显。
根因是采样素材「类别不对」：下载来的音效多为 1~2 秒的写实拟音，按 `maxMillis`
硬截断后保留比例仅 **6.8%~63.8%**（如射击 2.194s 只取前 150ms，占 6.8%），
包络被拦腰削断；且 `stage_start.mp3` 原长 **30.07s**，实为一首曲子，截取前
1.7s（5.7%）不可能像音效。

改为按 2A03 硬件规格合成后，三项听感特征得以还原：

| 特征 | 旧实现 | 现实现 | 实测验证 |
|---|---|---|---|
| 占空比 | 恒为 50%（`sin>0`） | 12.5/25/50/75% 四档硬件表 | 实测 12.5/24.9/49.7/75.1%，偏差 ≤0.3% |
| 音量包络 | `Math.exp()` 连续曲线 | 4 位音量（0~15）按 240Hz 四分帧阶梯递减 | 单音事件离散幅度级数 = 音量参数（11→11、15→15） |
| 噪声 | `java.util.Random` 白噪 | 15 位 LFSR，长/短两种抽头 | 周期实测 32767 / 93，与理论值一致 |
| 音高 | 浮点频率直出 | 11 位 timer 周期量化（`f = CPU/(16·(p+1))`） | 440Hz→440.40Hz（+0.09%） |

**从「风格重建」到「ROM 移植」**：上一阶段的合成引擎遵循 2A03 公开规格，但每个
事件的参量表是手工配的，只能算风格还原。取证阶段拿到 ROM 反汇编后
（`probe/disasm/sound_engine_and_data.asm`），音效数据本身是可达的，于是改为直接移植：

| 环节 | 做法 | 验证 |
|---|---|---|
| 音效数据 | 28 条字节码流逐字节照抄进 `SoundRom.HEX` | 与反汇编解析结果 **28/28 逐字节一致** |
| 字节码解释器 | 移植原版「每帧推进每个槽位」：时值 `b-$60` 帧、音符 `周期=表[idx]>>shift`、3 个循环计数器、`E8` 停止 | 帧数与独立仿真器 `probe/sndsim.py` **28/28 完全一致**（含 2 条循环音） |
| 寄存器语义 | `writeRegisters` 每帧把槽位块的 4 字节写进 `$400x`，走 `Apu2A03` | 音高实测 442Hz / 262Hz（理论 440 / 261），偏差 <1% |
| 事件映射 | 开战=Battle1+2+3 三声部、通关=RecordPts1+2+3、基地被毁=HQExplode+PlayerExplode、游戏结束=GameOver1+2+3；暂停=Pause、道具出现=BonusAppears、装甲弹开=ArmourRicochetTank | `UiSelfTest` U9c 断言槽位组合，`model.TestWorld` W15b 断言事件真的被 `World` 发出 |

因此现在可以宣称：**听感与原版一致来自「同一份音效数据 + 同一套寄存器语义」**，
而不是逐个事件调参。仍保留的边界：
- 包络重启时机。原版 `$4015` 写入不在本次反汇编片段内，本实现改为「解析到音符时
  显式 `retrigger()`」，保留逐音符衰减的听感；斜体差异在 `Apu2A03` 类注释里写明。
- 混音权重用 NESdev 线性近似（pulse 0.00752 / triangle 0.00894 / noise 0.00494）。
- 渲染采样率 22050Hz、单声道，带 50Hz 高通与首尾淡入淡出，避免爆音。

旧的手工参量表路径（`SoundSynth`）保留为 A/B 备用，素材采样路径仍可用
`-Dtank.sfx.sampled=true` 打开，两者默认都不走。

`assets/audio/sfx/` 下新增的 5 个素材（`game_over` / `pause` / `powerup_appear` /
`ice_slide` / `armour_ricochet`）是 `.wav` 而不是 `.mp3`：本机无 mp3 编码器
（ffmpeg/lame/sox 均缺），内容是上表对应槽位渲染结果的直出，无损且 JDK 原生可解。
`AudioLoader.sfxFile()` 改为先找 `.mp3`、缺失回退 `.wav`，老素材不受影响。

**已知边界：`ICE_SLIDE` 没有发射点。** 槽位 16（`sound_Ice`）的映射、波形、素材
都已就位，但冰面滑行物理尚未实现——`Tuning.ICE_SLIDE_FACTOR` / `ICE_SLIDE_DECEL`
与 `Tank.slideDx/slideDy` 目前都是零引用，`World` 里没有任何地方会发这个事件。
即"音效备好了，触发条件还没有"，不是接线遗漏。

对局 BGM 已移除：与原版一致，对局中只有音效，关卡切换只播 jingle。

---

## 11. 状态机转移细节

```java
void step(double dt, Input in) {
    switch (state) {
        case PLAYING -> {
            if (in.pausePressed) { state = PAUSED; return; }
            this.input.copyFrom(in);
            updatePlaying(dt);
        }
        case PAUSED -> { if (in.pausePressed) state = PLAYING; }
        case STAGE_INTRO -> { stateTimer -= dt; if (stateTimer <= 0) state = PLAYING; }
        case STAGE_CLEAR -> { stateTimer -= dt; if (stateTimer <= 0) nextStageOrAllClear(); }
        case GAME_OVER -> { stateTimer -= dt; /* 冻结展示 */ }
        default -> { /* TITLE / ALL_CLEAR 等 Enter */ }
    }
}
```

`updatePlaying(dt)` 即架构文档 §3.2 的 9 个步骤。

---

## 12. 玩家死亡与重生

```java
void onPlayerDestroyed() {
    explosion(player.x + 8, player.y + 8, 12);
    events.add(EXPLODE);
    player.alive = false;
    player = null;
    lives--;
    if (!cfg.keepStarOnDeath) star = 0;      // 默认归零（忠于原版）
    if (lives <= 0) { state = GAME_OVER; stateTimer = GAMEOVER_FREEZE; return; }
    respawnTimer = PLAYER_RESPAWN_DELAY;
}

void updateRespawn(double dt) {
    if (player != null || respawnTimer <= 0) return;
    respawnTimer -= dt;
    if (respawnTimer <= 0) {
        player = Tank.player(PLAYER_SPAWN_X, PLAYER_SPAWN_Y);
        player.invulnTimer = PLAYER_INVULN;
        tanks.add(player);
    }
}
```

重生点被敌方坦克占据时，**等其离开再重生**（不要挤在一起）：

```java
if (!Collision.tankCanOccupy(w, spawnRect, null)) { respawnTimer = 0.5; return; }
```

---

## 13. 测试用例清单

`SelfTest` 按此表逐条实现，编号与需求文档的 A1~A16 对应。

> **口径说明**：本表是**设计期**的用例名与覆盖面清单，不是代码里的函数名索引。
> 实际实现把多项合并或改名（例如 `testGridConversion` / `testPassMatrix` 落在
> `TestGrid`、`TestCollision` 的分组断言里），以 `src/model/SelfTest.java` 与
> `Test*.java` 的 `a.group(...)` 为准；需求编号 A1~A16 的覆盖关系见需求文档 §A。

| 用例 | 断言 | 对应需求 |
| --- | --- | --- |
| `testGridConversion` | tile→cell 换算正确，26×26 全覆盖 | A1 |
| `testBrickGap` | 一发子弹只移除与其前端重叠的 1 个砖 cell，4 发打空一整块 | A2 |
| `testSteelStar` | 0~2 星打不掉钢，3 星每发削 2 格、2 发打空一整块 | A3 |
| `testPassMatrix` | 坦克/子弹通行矩阵 6 种地形全覆盖 | A4 |
| `testBaseDestroyed` | 任意子弹命中基地 → `GAME_OVER` | A5 |
| `testStarLevels` | 星级 0→3；0/1 星单弹、2/3 星双弹；死亡归零 | A6 |
| `testArmorHp` | 装甲坦 4 次命中死亡，1/2/3 次时 hp 正确 | A7 |
| `testSpawnCounts` | 长跑统计：每关生成 20 辆、同屏 ≤4、闪烁 1s | A8 |
| `testCarriers` | 每关 3 个道具兵，击毁必掉道具 | A9 |
| `testPowerUps` | 6 种道具效果；铁锹到期恢复砖 | A10 |
| `testBulletClash` | 玩家弹 vs 敌弹 → 双消 | A11 |
| `testSnap` | x=13 转向 → 16；x=20 → 24；x=30 → 32 | A12 |
| `testStageDataLegal` | 35 关全部合法（尺寸/基地/生成点/出生点） | A13 |
| `testScoring` | 计分表；最高分原子写入与损坏回退 | A14 |
| `testPauseFreeze` | 暂停后 step 不改变任何实体坐标 | A15 |
| ~~`testFullRun`~~ | ~~固定种子下脚本化清空一关~~ | **A16 未实现**：机器人打不出稳定通关（调试最好成绩 8/35），见 README「已知遗留 1」；现有 `TestWorld` W16 只覆盖结算链路 |
| `testModelNoAwt` | `src/model/**` 不含 awt/swing import（**事实成立但无自动化断言**：`grep -c awt src/model/*.java` 为 0，靠代码审查兜） | 架构 §2.1 |
| `testWaterBlocksTankNotBullet` | 水同时验证两个方向 | C4 |
| `testGrassLayers` | 草对碰撞放行 | C5 |
| ~~`testIceSlide`~~ | ~~冰上松手仍有位移~~ | **C6 未实现**：冰面滑行物理没写，取证见需求文档 §1「C6 交付状态」 |

---

## 14. 实现顺序

| 阶段 | 产出 | 完成标志 |
| --- | --- | --- |
| 1 | `Tuning` / `Dir` / `Rect` / `TileType` / `Grid` | 网格换算测试通过 |
| 2 | `Collision` + `Tank` + `Bullet` + 移动/射击 | A1~A4、A11、A12 通过 |
| 3 | `EnemyType` / `EnemySpawner` / `EnemyBrain` | A7~A9 通过 |
| 4 | `PowerUp` / 效果 | A10 通过 |
| 5 | `StageData` + `Scoring` + `World` + 状态机 | A5、A6、A13~A16 通过 |
| 6 | UI + 音效 + `run.sh` | 可视可玩 |
| 7 | 变异验证 + README | 交付 |
