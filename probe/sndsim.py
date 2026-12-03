#!/usr/bin/env python3
"""按 ROM 反汇编解出的 bytecode 语义，逐帧(60Hz)仿真 28 条音效流的时长。

用途：验证「音符/命令编码」的解码是否与真实硬件一致——把仿真出的时长
与 probe/rendered/*.wav（NSF 用真实 6502 代码渲染）的时长对齐。

数据源：probe/disasm/sound_engine_and_data.asm
语义来源：ROM 反汇编 Sound_Play/Play_Sound/readNextCommandByte（见 docs）
"""
import re
import sys
import pathlib

ASM = pathlib.Path(__file__).with_name("disasm") / "sound_engine_and_data.asm"

# 指针表顺序（28 条），索引即 sound id
PTR_ORDER = [
    "Sound_Pause", "Sound_Battle1", "Sound_Battle2", "sound_Battle3",
    "sound_Ancillary_Life1", "sound_Ancillary_Life2", "sound_BonusTaken",
    "sound_PlayerExplode", "sound_Unknown1", "sound_BonusAppears",
    "sound_EnemyExplode", "sound_HQExplode", "sound_BrickRicochet",
    "sound_ArmourRicochetWall", "sound_ArmourRicochetTank", "sound_Shoot",
    "sound_Ice", "sound_Move", "sound_Engine", "sound_PtsCount1",
    "sound_PtsCount2", "sound_RecordPts1", "sound_RecordPts2",
    "sound_RecordPts3", "sound_GameOver1", "sound_GameOver2",
    "sound_GameOver3", "sound_BonusPts",
]

CMD_NAMES = {
    0: "StopReset", 1: "SetDutyCycle", 2: "SetVolume", 3: "SetVolumeAlt",
    4: "SetSweep", 5: "SetTimerHigh", 6: "SetDutyVolume", 7: "ClearCounters",
    8: "LoopCount0", 9: "LoopCount1", 10: "LoopCount2", 11: "AdvancePointer",
    12: "AdvancePointer", 13: "AdvancePointer", 14: "AdvancePointer",
    15: "AdvancePointer", 16: "AdvancePointer", 17: "JumpToOffset",
}


def load_streams(text):
    """解析 .BYTE 行，返回 {label: bytes}；只取指针表里出现的 28 个。"""
    streams = {}
    cur = None
    for raw in text.splitlines():
        line = raw.split(";")[0]
        m = re.match(r"^(\w+):(.*)$", line)
        if m:
            label, rest = m.group(1), m.group(2)
            cur = label if label in PTR_ORDER else None
            if cur:
                streams[cur] = bytearray()
            line = rest
        elif cur is None:
            continue
        if cur and ".BYTE" in line:
            body = line.split(".BYTE", 1)[1]
            for tok in body.split(","):
                tok = tok.strip().replace("\t", "")
                if not tok:
                    continue
                if tok.startswith("$"):
                    streams[cur].append(int(tok[1:], 16))
                else:
                    streams[cur].append(int(tok, 0))
    return streams


def simulate(b):
    """返回 (时长帧数, 通道, 用到的命令集合)。停不下来则返回 None 表示循环音。"""
    if not b:
        return None
    pc = 0

    def nxt():
        nonlocal pc
        v = b[pc]
        pc += 1
        return v

    ch = nxt()            # offset0: 通道 1..4
    nxt()                 # offset1 -> $400x 音量/占空比
    nxt()                 # offset2 -> $4001 扫描
    nxt()                 # offset4 -> 定时器高字节
    if ch == 4:
        nxt()             # offset3 -> $400E 噪声周期
    dur = 0
    loopc = [0, 0, 0]
    frames = 0
    countdown = -1        # 触发帧: 直接处理
    cmds = set()
    for _ in range(60 * 120):   # 上限 120s，循环音会跑到上限
        frames += 1
        if countdown > 0:
            countdown -= 1
            if countdown != 0:
                continue
        # 本帧处理 bytecode，直到遇到音符/结束
        while True:
            if pc >= len(b):
                return None
            v = b[pc]
            if v >= 0xE8:
                pc += 1
                idx = v - 0xE8
                cmds.add(idx)
                if idx == 0:                      # StopReset
                    return frames, ch, cmds
                if idx in (1, 2, 3, 4, 5, 6):     # 带 1 字节操作数
                    pc += 1
                    continue
                if idx == 7:                      # ClearCounters
                    loopc = [0, 0, 0]
                    continue
                if idx in (8, 9, 10):
                    cnt = nxt()
                    k = idx - 8
                    loopc[k] += 1
                    if loopc[k] != cnt:
                        pc = nxt()                # JumpToOffset
                    else:
                        loopc[k] = 0
                        pc += 1                   # AdvancePointer
                    continue
                if idx <= 16:                     # AdvancePointer
                    pc += 1
                    continue
                if idx == 17:                     # JumpToOffset
                    pc = nxt()
                    continue
                return None                       # 越界命令
            if v == 0x60:                         # handleNote
                pc += 1
                countdown = dur
                break
            if v < 0x60:                          # 音符
                pc += 1
                countdown = dur
                break
            dur = v - 0x60                        # 时值
            pc += 1
    return None                                   # 超过上限 = 循环音


def main():
    streams = load_streams(ASM.read_text())
    missing = [n for n in PTR_ORDER if n not in streams]
    if missing:
        print("缺数据:", missing, file=sys.stderr)
    print(f"{'id':>2} {'label':<24} {'ch':>2} {'frames':>6} {'sec':>7}  命令")
    for i, name in enumerate(PTR_ORDER):
        r = simulate(streams.get(name, b""))
        if r is None:
            print(f"{i:>2} {name:<24} {'-':>2} {'loop':>6} {'-':>7}")
            continue
        frames, ch, cmds = r
        names = ",".join(CMD_NAMES.get(c, f"?{c}") for c in sorted(cmds))
        print(f"{i:>2} {name:<24} {ch:>2} {frames:>6} {frames/60:>7.3f}  {names}")


if __name__ == "__main__":
    main()
