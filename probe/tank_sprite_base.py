#!/usr/bin/env python3
"""P0-3：用旋转自一致性客观定位 PT0 里的坦克精灵组，不靠肉眼对目。

依据（均已在 bc.asm 取证）：
  - 精灵为 8x16 模式，一个 16x16 坦克 = 左右两个 8x16
    （bc.asm:4434-4435 对 tile 号连 INC 两次）；
  - 故 4 块在 CHR 里按索引序 [A,B,C,D] 的几何排布为
    上左=A 下左=B 上右=C 下右=D，即 quad = [[A,C],[B,D]]；
  - Spr_TileIndex 单位是 PPU tile 索引（CHR 偏移 = 索引 x16，bc.asm:4379-4380）；
  - 方向步进 = 8 个 tile 索引（bc.asm:4414-4416 的 ASL x3 = 8），
    兵种基址步进 = $20（Tank_Type AND #$F0，bc.asm:5474）。

Battle City 的坦克图形是同一形状转 90 度，因此**上方向精灵顺时针转 90 度
应约等于右方向精灵**。这个判据可以量化，且随机数据不可能满足。
"""
import numpy as np
import os
import sys

def find_rom():
    """按 prop -> 环境变量 -> 仓库 rom/ 三级找 ROM，不硬编码用户目录。

    ROM 是 Namco 版权资产、已随 .gitignore 排除，故 clone 后本探针需要显式传路径
    或自备到 rom/；与 RomAssets.resolve 的优先级保持一致。
    """
    if len(sys.argv) > 1:
        return sys.argv[1]
    env = os.environ.get("TANK_ROM")
    if env:
        return env
    here = os.path.dirname(os.path.abspath(__file__))
    for name in sorted(os.listdir(os.path.join(here, "..", "rom"))) \
            if os.path.isdir(os.path.join(here, "..", "rom")) else []:
        if name.lower().endswith(".nes"):
            return os.path.join(here, "..", "rom", name)
    raise SystemExit("找不到 ROM：传路径参数、设 TANK_ROM，或把 .nes 放进 rom/")


path = find_rom()
raw = open(path, "rb").read()
cb = np.frombuffer(raw[16 + 2 * 16384:16 + 2 * 16384 + 8192], dtype=np.uint8)
SH = 7 - np.arange(8)


def t8(n):
    b = cb[n * 16:n * 16 + 16].astype(np.int16)
    return (((b[8:16][:, None] >> SH) & 1) * 2 | ((b[0:8][:, None] >> SH) & 1))


def quad(i):
    """tile 索引 i → 16x16 调色板索引矩阵（上左/下左/上右/下右）。"""
    m = np.zeros((16, 16), dtype=np.int16)
    m[0:8, 0:8] = t8(i)
    m[8:16, 0:8] = t8(i + 1)
    m[0:8, 8:16] = t8(i + 2)
    m[8:16, 8:16] = t8(i + 3)
    return m


def ham(a, c):
    return int((a != c).sum())


def rot90cw(m):
    return np.rot90(m, k=-1)


rows = []
for base in range(0, 256, 0x20):
    # ROM 方向序：0=上 1=左 2=下 3=右（bc.asm:152）
    dirs = [quad(base + d * 8) for d in range(4)]
    # 判据1 帧对：同方向第 2 帧基址 +4
    frames = [ham(quad(base + d * 8), quad(base + d * 8 + 4)) for d in range(4)]
    # 判据2 旋转环：上→左→下→右 每 90° 应吻合（取两帧中较优者）
    ring = []
    seq = [0, 3, 2, 1]           # 上 右 下 左（顺时针环）
    for k in range(4):
        a = dirs[seq[k]]
        b = dirs[seq[(k + 1) % 4]]
        ring.append(min(ham(rot90cw(a), b), ham(a, b)))
    # 判据3 反方向 180°：上 vs 下、左 vs 右
    opp = [min(ham(np.rot90(dirs[0], 2), dirs[2]), ham(np.rot90(dirs[1], 2), dirs[3]))]
    score = sum(ring) / 4 + sum(frames) / 8 + opp[0] / 4
    rows.append((score, base, ring, frames, opp[0]))

print("base   旋转环(4向)          帧对(4向)            180   总分")
for score, base, ring, frames, opp in sorted(rows):
    print("$%02X  %-20s %-22s %-5d %.1f" % (base, ring, frames, opp, score))
