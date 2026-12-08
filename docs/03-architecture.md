# 坦克大战 · 架构设计

版本：v1.0
上游：`01-requirements.md`
下游：`04-detailed-design.md`

---

## 1. 架构目标

三个硬约束决定了本项目的架构：

| 约束 | 出处 | 架构含义 |
| --- | --- | --- |
| 内核可无头测试 | 需求 §5 可测试性 | `src/model/**` 不得 import `java.awt` / `javax.swing` |
| 固定步长 60Hz | 需求 §5 帧率 | 逻辑与渲染解耦，逻辑只接受 `dt`，不读时钟 |
| 数值改一处全局生效 | 需求 §1 "不做 demo" | 所有可调数值集中在 `Tuning` |

第 1 条是最强的约束，它直接决定了包结构与依赖方向。

---

## 2. 分层

```
┌─────────────────────────────────────────────────────────┐
│  ui 层（可有 AWT/Swing）                                 │
│    TankGame        窗口、主循环、按键绑定                 │
│    GamePanel       渲染（Java2D）                        │
│    HudPanel        HUD 侧栏                              │
│    Theme           配色与字体                             │
└───────────────────────┬─────────────────────────────────┘
                        │ 只读：World 的字段 + 快照
                        │ 写入：Command / Input 对象
┌───────────────────────▼─────────────────────────────────┐
│  model 层（零 GUI 依赖，纯 JVM）                          │
│    World          世界状态 + step(dt)                    │
│    Grid           地形网格（cell 级）                     │
│    Tank           坦克实体                               │
│    Bullet         子弹实体                               │
│    PowerUp        道具实体                               │
│    EnemySpawner   敌人生成与队列                          │
│    EnemyBrain     敌人 AI                                │
│    Collision      碰撞判定（纯函数）                       │
│    StageData      关卡字符地图                            │
│    Scoring        计分                                    │
│    GameState      状态机（TITLE/PLAYING/…）               │
│    Tuning         全部数值常量                            │
└─────────────────────────────────────────────────────────┘
┌─────────────────────────────────────────────────────────┐
│  audio 层（可在无头环境降级为空实现）                   │
│    SoundRom        原版音效字节码 + 逐帧解释器          │
│    Apu2A03         寄存器级 2A03 合成                   │
│    SoundSynth      波形合成（A/B 备用）                 │
└─────────────────────────────────────────────────────────┘
```

### 2.1 依赖规则（可被静态检查）

1. `model` 不得依赖 `ui` 或 `audio`。
2. `ui` 可以依赖 `model`，反之不行。
3. `model` 中不得出现 `java.awt`、`javax.swing`、`java.awt.image` 的 import。

第 3 条用一条 grep 就能验证，会写进自测里（见 §7）。

### 2.2 为什么不让 UI 直接改 World

UI 把输入翻译成 **`Input` 值对象**（`up/down/left/right/fire` 布尔位），
`World.step(dt, input)` 内部决定如何消费。好处：

- 输入对逻辑的影响可被测试（给定 Input 序列，断言世界变化）。
- 不存在"UI 直接写 `tank.x` 绕过碰撞"的后门。

**唯一例外**：`World` 暴露少量只读查询（`getPlayer()`、`getGrid()`、`getTanks()`），
UI 渲染时直接读，避免每帧构造大量快照对象。

---

## 3. 主循环

### 3.1 固定步长 + 累加器

```java
// ui.TankGame 的循环骨架（渲染线程，60fps）
long prev = System.nanoTime();
double acc = 0;
final double STEP = 1.0 / 60;

while (running) {
    long now = System.nanoTime();
    double dt = (now - prev) / 1e9;
    prev = now;
    if (dt > 0.25) dt = 0.25;      // 窗口拖动/系统休眠后防爆冲
    acc += dt;
    while (acc >= STEP) {
        world.step(STEP, input.poll());   // 逻辑固定步长
        acc -= STEP;
    }
    panel.repaint();                       // 渲染不参与逻辑
    Thread.sleep(1);                       // 让出 CPU
}
```

**为什么用固定步长**：坦克速度是 px/s，若直接用可变 dt，帧率波动会让"同样的
按键时长"走出不同距离，玩家会觉得"手感飘"。固定步长让每个逻辑帧的位移恒定，
这是原版（NES 每帧固定位移）的手感来源。

**暂停**：`acc` 清零且不调用 `step`，因此逻辑时间不前进（需求 A15）。

### 3.2 逻辑帧内的执行顺序

顺序错了会产生一类很隐蔽的 bug（比如穿墙、子弹穿过坦克不伤），因此定死：

```
step(dt):
  1. if (state != PLAYING) { 只更新计时器; return; }
  2. updatePlayerInput(input)        // 转向吸附、移动、开火
  3. updateEnemySpawns(dt)           // 生成点闪烁计时、落地
  4. updateEnemies(dt)               // AI 决策 + 移动 + 开火
  5. updateBullets(dt)               // 扫掠移动 + 命中判定
  6. updatePowerUps(dt)              // 计时、拾取判定
  7. updateEffects(dt)               // 爆炸粒子、闪烁计时
  8. reapDeadEntities()              // 统一移除死亡实体
  9. checkStageProgress()            // 通关 / 失败判定
```

关键点：**子弹移动在第 5 步、坦克移动在第 4 步**，意味着同一帧内先动坦克再动子弹，
子弹用的是坦克移动后的位置。这比反过来更符合直觉（坦克先撞上子弹）。

### 3.3 扫掠检测

子弹速度 380 px/s，单帧位移 6.3px，而砖 cell 是 8px、子弹 6px。
若只在"当前位置"做重叠检测，6.3+6 > 8 时可能跨越一整块 cell 而不触发。

处理：把一帧的位移切成 **≤2px 的小段**，每段做一次完整判定，命中即停。
2px 小于任何阻挡物最小尺寸（cell 8px）的一半，保证不会漏判。

---

## 4. 地形网格

### 4.1 两级网格

| 网格 | 尺寸 | 用途 |
| --- | --- | --- |
| tile（大格） | 16×16px，13×13 | 关卡数据的书写粒度 |
| cell（小格） | 8×8px，26×26 | 碰撞判定、砖墙破坏粒度 |

`Grid` 内部只存 cell 级 `byte[26*26]`。tile 级只是**关卡加载时的临时概念**：
一个 `B` 字符展开成 4 个 cell 的 `BRICK`。

**为什么必须两级**：原版砖墙是 8px 粒度的缺口。若只有 16px 一级，
"一炮打掉半块砖"就做不出来，手感立刻不对。这是 C2 的实现基础。

### 4.2 地形值

```java
public static final byte EMPTY = 0, BRICK = 1, STEEL = 2, WATER = 3,
                         GRASS = 4, ICE = 5, BASE = 6;
```

两种通行矩阵由 `Collision` 用**查表法**给出，而不是在各地写 `if`：

```java
// 坦克是否被地形阻挡
private static final boolean[] BLOCK_TANK = { false, true, true, true, false, false, true };
// 子弹是否被地形阻挡（水、草、冰放行）
private static final boolean[] BLOCK_BULLET = { false, true, true, false, false, false, true };
```

这样"水挡坦克不挡子弹"（C4）在代码里只有一处定义，测试直接对表断言。

---

## 5. 碰撞

`Collision` 全部是静态纯函数，输入是矩形/网格，输出是布尔或命中列表。
不持状态，因此可以被单测随意组合调用。

```java
static boolean overlaps(Rect a, Rect b)
static boolean tankCanOccupy(Grid g, List<Tank> tanks, Rect r, Tank self)
static HitResult bulletHit(Grid g, List<Tank> tanks, List<Bullet> bullets, Bullet b)
```

### 5.1 坦克移动的"贴墙"处理

坦克以 px/s 的速度移动，若只做"下一位置能否占据"的判断，坦克会在离墙
最多 `speed*dt` 像素处停下，且每次停的位置不一致，手感发黏。

处理：**分步逼近**。若整步被阻挡，从整步开始按 0.5px 递减试探，取第一个
可占据的位置。这样坦克会紧贴障碍物停下，位置稳定。

### 5.2 转向吸附

```java
// 转向时，把垂直轴坐标吸附到 8 的倍数；距离 > 4px 则放弃吸附（避免瞬移）
if (newDir != tank.dir) {
    tank.dir = newDir;
    boolean horiz = (newDir == LEFT || newDir == RIGHT);
    double moved = horiz ? tank.y : tank.x;
    double snapped = Math.round(moved / 8.0) * 8.0;
    if (Math.abs(snapped - moved) <= 4.0) {
        Rect test = ...;
        if (Collision.tankCanOccupy(grid, tanks, test, tank)) { 应用吸附; }
    }
}
```

**4px 阈值的理由**：半格。超过半格说明玩家其实在另一条通道上，强行吸附会瞬移。

---

## 6. 状态机

`GameState` 是一个枚举 + `World` 内的转移表。不做通用状态机框架——就 7 个状态，
手写 `switch` 比任何框架都清楚。

| 状态 | 进入条件 | 退出条件 | 逻辑是否推进 |
| --- | --- | --- | --- |
| `TITLE` | 启动 / 回标题 | Enter | 否 |
| `STAGE_INTRO` | 关卡加载完 | 2s 后 | 否（只走计时） |
| `PLAYING` | — | 基地毁 / 命尽 / 20 辆清空 / 暂停 | 是 |
| `PAUSED` | P/Esc | P/Esc | 否 |
| `STAGE_CLEAR` | 20 辆清空 | 2s 后 → 下一关或 `ALL_CLEAR` | 否 |
| `GAME_OVER` | 基地毁 / 命尽 | Enter | 否 |
| `ALL_CLEAR` | 通过第 35 关（`Tuning.STAGE_COUNT`） | Enter | 否 |

"逻辑是否推进"这一列是 A15 的实现依据：非 `PLAYING` 状态下 `step()` 只更新
动画计时器，不移动任何实体。

---

## 7. 可测试性设计

### 7.1 自测入口

`./run.sh --test` 依次运行：

| 程序 | 覆盖内容 |
| --- | --- |
| `model.SelfTest` | 规则内核：网格、碰撞矩阵、砖墙破坏、星级、子弹对撞、道具、渲染无关的 AI 决策 |
| `ui.UiSelfTest` | 无头 UI：版面几何、HUD 格子数、配色对比度、设置持久化容错 |

`SelfTest` 聚合多个测试类，任一断言失败即以非 0 退出码退出。

### 7.2 架构约束测试

在 `SelfTest` 中加一条"源码扫描"用例：读取 `src/model/` 下所有 `.java`，
断言不包含 `java.awt` / `javax.swing`。这是把 §2.1 的规则变成可执行检查，
避免日后有人为了"临时图个方便"在模型里 import 了 `Color`。

### 7.3 确定性

- 敌人 AI 的随机性来自注入的 `Random`（种子可指定）。
- `SelfTest` 用固定种子，保证失败可复现。
- 生产代码用 `new Random()`，每局不同。

### 7.4 无头 UI 测试怎么测

`UiSelfTest` 用 `-Djava.awt.headless=true` 运行，不创建窗口，只测：

- 纯几何计算函数（`fieldScale()`、`hudLayout()`）。
- 常量表自洽性（如地形表长度 == 地形种类数）。
- 设置文件读写容错（写入损坏内容后能回退默认值）。

不测"像素长得对不对"——那是人看的，不是测试该断言的。

---

## 8. 渲染

### 8.1 缩放策略

战场 208×208 逻辑像素，按窗口可用空间取**整数倍**放大（`2x/3x/4x/5x`），
用 `Graphics2D` 的 `scale()` 或最近邻插值，保证像素边缘锐利。

```
scale = max(1, floor(min(availW, availH) / 208))
```

不用浮点缩放：非整数倍会让 8px cell 出现宽度不一致的像素缝，
一眼就能看出"糊了"。

### 8.2 绘制顺序（层级）

```
1. 背景（黑）
2. 地形：空/砖/钢/水/冰（BASE 单独画）
3. 道具（闪烁）
4. 坦克
5. 子弹
6. 爆炸/粒子效果
7. 草（盖住坦克和子弹——C5）
8. 生成点闪烁标记
9. 覆盖层（PAUSED / GAME OVER / STAGE N）
```

草在第 7 层是刻意的：它必须能遮住坦克，这是原版伏击感的来源。

### 8.3 无图片资源

全部地形/坦克/道具用 Java2D 的基本图元绘制（`fillRect` / `fillOval` / `Path2D`）。
好处：二进制大小为 0、任意缩放不糊、便于色盲配色调整。

---

## 9. 音频

音频由**2A03 APU 硬件行为合成**驱动，不依赖二进制素材：

- `SoundRom`：**原版音效数据的直接移植**。28 条音效是 ROM 里的字节码流
  （`probe/disasm/sound_engine_and_data.asm`），本类逐字节照抄，并移植了原版的
  「每帧推进每个槽位」字节码解释器（时值 `b-$60` 帧、音符 `周期=表[idx]>>shift`、
  三种循环计数器、`E8` 停止）。`GameEvent → 音效 id` 的映射也按原版，
  开战/通关/奖命/基地被毁是多声部同时起播。
- `Apu2A03`：寄存器级 2A03 实现（`$4000-$400F`/`$4015`）——四档占空比、
  11 位 timer（`f = CPU/(16·(p+1))`，三角波 `/(32·(p+1))`）、240Hz 四分帧包络、
  120Hz 半帧 length/linear 计数与 sweep、15 位 LFSR 噪声、NESdev 线性近似混音。
  音效数据 + 寄存器语义 = 听感与原版一致，而不是逐个事件手调包络。
- `SoundPlayer`：每条 `GameEvent` 取 `SoundRom` 渲染好的 PCM，交给**混音线程**
  叠加后写入同一条 `SourceDataLine`——`write` 不是混音器，多线程各写整段只会把
  两段 PCM 交错（关卡切换时的破音就是这样来的）。设备不可用时静默降级。
- `AudioLoader`：保留的**可选**采样路径（`-Dtank.sfx.sampled=true` 才启用），
  用于 A/B 试听对比，默认不走。

| 事件 | 音效（通道） | 字节码帧数 / 渲染片段 |
| --- | --- | --- |
| 开炮 `FIRE` | sound_Shoot（pulse1） | 16 帧 / 0.13s |
| 打砖 `HIT_BRICK` | sound_BrickRicochet（三角波三连音） | 4 帧 / 0.09s |
| 打钢 `HIT_STEEL` | sound_ArmourRicochetWall（pulse2，75% 占空比） | 5 帧 / 0.09s |
| 爆炸 `EXPLODE` | sound_EnemyExplode（噪声周期下滑） | 15 帧 / 0.33s |
| 拾取 `PICKUP` | sound_BonusTaken（三角波） | 40 帧 / 0.67s |
| 关卡开始 `STAGE_START` | sound_Battle1+2+3（三声部齐奏） | 265 帧 / 4.1s |
| 通关 `STAGE_CLEAR` | sound_RecordPts1+2+3（三声部） | 461/461/381 帧 / 7.7s |
| 基地被毁 `BASE_DESTROYED` | sound_HQExplode + sound_PlayerExplode | 28/27 帧 / 0.54s |
| 阵亡 `PLAYER_DIED` | sound_PlayerExplode（噪声） | 27 帧 / 0.54s |
| 奖命 `EXTRA_LIFE` | sound_Ancillary_Life1+2（二通道） | 61/55 帧 / 1.02s |
| 游戏结束 `GAME_OVER` | sound_GameOver1+2+3（三声部 jingle） | 109/109/109 帧 / 1.59s |
| 暂停 `PAUSE` | sound_Pause（pulse1） | 37 帧 / 0.59s |
| 道具出现 `POWERUP_APPEAR` | sound_BonusAppears（pulse1） | 33 帧 / 0.56s |
| 冰面打滑 `ICE_SLIDE` | sound_Ice（pulse1） | 5 帧 / 0.10s |
| 装甲弹开 `ARMOUR_RICOCHET` | sound_ArmourRicochetTank（打坦克非打墙） | 6 帧 / 0.08s |

`GAME_OVER`/`PAUSE`/`POWERUP_APPEAR`/`ICE_SLIDE`/`ARMOUR_RICOCHET` 这 5 个事件的
`assets/audio/sfx/*.wav` 素材就是上表这些槽位渲染结果导出的：本机没有 mp3 编码器，
导出 wav 无损且 JDK 原生可解；`AudioLoader.sfxFile()` 先找 `.mp3`、缺失再回退 `.wav`，
老素材仍是 mp3，不动。默认播放路径是 `SoundRom` 合成（上表），wav 素材只服务可选
`-Dtank.sfx.sampled=true` 的 A/B 对比与自测 U9d，两条路径都能用。

**对局中无背景音乐**：原版《Battle City》(FC/NES 1985) 对局中并无 BGM，
只有短 jingle 与音效。为与原版一致，`MusicPlayer` 与 `assets/audio/bgm/`
已整体移除，`Settings.music` 字段仅保留用于读取旧存档。

音频设备不可用时，`SoundPlayer` 捕获异常降级为静默，**不抛到调用栈**。

---

## 10. 持久化

| 文件 | 内容 | 写入方式 |
| --- | --- | --- |
| `tank/.highscore` | 最高分（纯数字一行） | 写临时文件 + `ATOMIC_MOVE` |
| `tank/.settings` | 静音、调试开关、保留星级 | 同上 |

路径由 `-Dtank.home=<项目目录>` 注入（`run.sh` 传入），避免换目录后互相污染。

读失败/内容损坏 → 回退默认值，不弹窗、不崩溃（A14）。

---

## 11. 包与文件清单

```
tank/
├── run.sh
├── README.md
├── .gitignore
├── docs/
│   ├── 01-requirements.md
│   ├── 02-prototype.md
│   ├── 03-architecture.md        ← 本文
│   ├── 04-detailed-design.md
│   └── prototype/index.html
└── src/
    ├── model/
    │   ├── Tuning.java           所有数值常量
    │   ├── Dir.java              方向枚举 + 向量
    │   ├── Rect.java             矩形与重叠判定
    │   ├── Grid.java             地形网格
    │   ├── TileType.java         地形常量与通行表
    │   ├── Tank.java             坦克实体
    │   ├── Bullet.java           子弹实体
    │   ├── PowerUp.java          道具
    │   ├── PowerUpType.java      道具种类与效果
    │   ├── Collision.java        纯函数碰撞
    │   ├── EnemyBrain.java       敌人 AI
    │   ├── EnemySpawner.java     生成队列与生成点
    │   ├── EnemyType.java        敌人类型
    │   ├── StageData.java        35 关字符地图（26 字符/行 + 子块掩码）
    │   ├── Scoring.java          计分
    │   ├── GameState.java        状态枚举
    │   ├── Input.java            输入值对象
    │   ├── Effect.java           爆炸/粒子
    │   ├── World.java            世界状态 + step()
    │   └── SelfTest.java         内核自测
    ├── ui/
    │   ├── TankGame.java         入口、窗口、主循环
    │   ├── GamePanel.java        战场渲染
    │   ├── HudPanel.java         侧栏
    │   ├── Theme.java            配色
    │   ├── Settings.java         设置读写
    │   └── UiSelfTest.java       无头 UI 自测
    └── audio/
        ├── AudioLoader.java      可选采样解码（A/B 对比用）
        ├── SoundRom.java         原版 28 条音效字节码 + 逐帧解释器（主路径）
        ├── Apu2A03.java          寄存器级 2A03 合成（$4000-$4015）
        ├── SoundSynth.java       2A03 APU 波形合成（A/B 备用）
        └── SoundPlayer.java      播放与降级
```

选中 `World` 作为唯一可变状态容器，而不是让每个实体自己 `update()`：
实体互相引用（子弹要查坦克、AI 要查玩家与基地）时，中央调度比分散更新
更容易保证顺序稳定、也更容易测试。

---

## 12. 关键取舍记录

| 决策 | 备选 | 为什么选它 |
| --- | --- | --- |
| 中央 `World.step()` | 实体自治更新 | 执行顺序需要定死（§3.2），分散更新无法保证 |
| px + cell 两级网格 | 纯 tile 网格 | 砖墙缺口是手感核心（C2），tile 级做不到 |
| 静态纯函数碰撞 | Collision 类持有引用 | 纯函数可任意组合测试 |
| 整数倍缩放 | 浮点自适应 | 像素游戏非整数倍会糊 |
| 枚举 + switch 状态机 | 通用状态机框架 | 7 个状态，框架是负资产 |
| 道具主动吃 | 自动吸附 | 忠于原版；也让玩家有"取舍"（冒险去捡） |
| 双人用 Player 槽位列表 | 全局单例玩家 + 分支判断 | `players` 列表长度为 1 或 2，规则代码不写 `if (双人)`；`lives()/star()/player()` 保留为玩家1 的旧口径，新增按索引重载 |
