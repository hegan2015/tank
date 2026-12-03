# 原版音效取证结论（ROM 反汇编级）

来源：`probe/disasm/sound_engine_and_data.asm`（音效引擎片段）+ 完整反汇编 `bc.asm`（8056 行）。
本文所有结论都有 `file:line` 或字节级数据支撑，不是"风格重建"。

## 1 数据结构

- `bc.asm:7801` — `Sound_PtrTbl` 指针表，**28 条**音效。
- `bc.asm:187-192` — `Sound_CurrentSlot` / `Sound_NumberOfSlots`（0x1C = 28）/ `SoundChannels`（4 个硬件通道占用标记）。
- 每个音效槽 8 字节：`[0]`通道 / `[1]`$400x 控制 / `[2]`$400x+1 / `[3]`$400x+2 / `[4]`$400x+3 / `[5]`数据指针偏移 / `[6]`当前音符时值 / `[7]`时值倒计数。

## 2 字节码语义（`bc.asm:7512-7560` 命令分发）

| 字节区间 | 含义 |
|---|---|
| `$00-$5F` | 音符：`idx=(b&$F8)>>3` 查 `Frequency_LUT`（12 项），`shift=b&7` 右移（升八度） |
| `$60` | 同音重触发（沿用上一音符音高） |
| `$61-$E7` | 时值：`b-$60` 帧（60Hz） |
| `$E8+i` | 命令 i：0 停止、1 占空比、2 音量、3 音量(alt)、4 扫频、5 定时器高、6 占空比+音量、7 清循环计数、8/9/10 循环计数(带"次数+回跳偏移"两个操作数)、11-16 指针推进、17 绝对跳转(1 操作数) |

`Frequency_LUT`（`bc.asm:7798`，`.WORD` 小端但引擎按「低地址字节=高字节」使用）：

| idx | 周期 | Hz | idx | 周期 | Hz |
|---|---|---|---|---|---|
| 0 | 2034 | 54.97 | 6 | 1438 | 77.74 |
| 1 | 1920 | 58.23 | 7 | 1358 | 82.31 |
| 2 | 1812 | 61.70 | 8 | 1282 | 87.19 |
| 3 | 1710 | 65.38 | 9 | 1210 | 92.37 |
| 4 | 1603 | 69.74 | 10 | 1142 | 97.87 |
| 5 | 1524 | 73.35 | 11 | 1078 | 103.67 |

## 3 解码结果

逐条展开见 `probe/decoded_sounds.txt`（由 `probe/sndsim.py` + 附加解码脚本生成）。
例：

- `sound_Shoot`：ch1，`$8F $82`（占空比 25%+扫频），单音 **1165 Hz / 15 帧**
- `sound_BrickRicochet`：ch3，三音 329→493→279 Hz，各 1 帧（共 4 帧）
- `sound_HQExplode`：ch2，9 个音级联，每音 3 帧（共 28 帧）
- `sound_Move` / `sound_Engine`：无 `$E8` 结束字节，靠 `$F9` 绝对跳转自循环（持续音）

仿真（`probe/sndsim.py`）对 28 条全部跑通：26 条正常终止，2 条（Move/Engine）无限循环——与 NSF 渲染中恰好只有 track16/17 两条 15s 持续音**结构一致**。

> 注意：不能用"时长对 wav 时长"来验证。渲染 wav 的时长由 APU 包络释放尾巴决定（例：2 帧的音效 wav 长 0.33s），只能做量级比对。唯一精确命中的巧合是 `sound_HQExplode` 0.467s = track14 0.467s。

## 4 事件映射（ROM 触发点，逐条有行号）

| 游戏事件 | ROM 触发 | 音效 id |
|---|---|---|
| FIRE | `bc.asm:5618` Make_Shot（仅玩家 `CPX #2 BCS skip`） | 15 Shoot |
| HIT_BRICK | `bc.asm:6699` / `6709`（仅玩家） | 12 BrickRicochet |
| HIT_STEEL | `bc.asm:6720` Armored_Wall（仅玩家） | 13 ArmourRicochetWall |
| 敌坦克被击毁 | `bc.asm:6882` | 10 EnemyExplode |
| 装甲坦克未死 | `bc.asm:6875` | 14 ArmourRicochetTank |
| PLAYER_DIED | `bc.asm:6789` | 7 PlayerExplode |
| BASE_DESTROYED | `bc.asm:6675-6676`（**同时**触发两条） | 11 HQExplode + 7 PlayerExplode |
| PICKUP | `bc.asm:7188` | 6 BonusTaken（拾取 500 分另有 27 BonusPts，`bc.asm:2549`） |
| EXTRA_LIFE | `bc.asm:7299-7300`（**双通道**同触发） | 4 Ancillary_Life1 + 5 Ancillary_Life2 |
| STAGE_START | `bc.asm:517-519`（槽 1/2/3 同时置 1） | 1 Battle1 + 2 Battle2 + 3 Battle3 三声部齐奏 |
| STAGE_CLEAR | `bc.asm:931-933`（记分/最高分画面） | 21 RecordPts1 + 22 RecordPts2 + 23 RecordPts3 |
| GAME_OVER | `bc.asm:1162-1164` | 24 GameOver1 + 25 GameOver2 + 26 GameOver3 |
| 敌人冒出 | `bc.asm:7014` | 9 BonusAppears |
| 分数滚动 | `bc.asm:2377-2378` / `2392-2393` | 19 PtsCount1 + 20 PtsCount2 |
| 冰面滑行 | `bc.asm:4662` | 16 Ice |
| 移动 / 引擎 | `bc.asm:711` / `787` | 17 Move / 18 Engine |
| 暂停 | `bc.asm:519` `Sound_PlaybackState` | 0 Pause |

未解出：`sound_Unknown1`(8) 在完整反汇编里没有 `Snd_Unknown1` 触发点，判定为**未使用**。

## 5 建议的落地方式

字节码 + 命令语义已经**完整**，可以直接把原版驱动移植成 Java（约 250 行）：
28 条字节流原样内嵌 → 解释执行 → 输出到 pulse1/pulse2/triangle/noise 四通道合成。

相比「把 NSF 渲染成 wav 再当素材」的优势：
- 零二进制素材，字节流共约 300 字节；
- 与时序、包络、扫频完全一致（因为就是原版代码）；
- 可无头测试（帧数、音高序列、通道占用都能断言）。
