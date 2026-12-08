#!/usr/bin/env python3
"""独立参考实现：按 PPU 8x16 精灵规范从 CHR 直接解出色号点阵，
与 Java 侧 ui.ChrDump 导出的结果逐像素比对。

为什么要两条独立代码路径：本次接入唯一的风险点是「tile 索引 → CHR 字节」
的换算（NES 在 8x16 精灵模式下，tile ID 的 bit0 选 pattern table，bits1-7 选
表内序号）。地形层早有 301 项断言兜底，实体层是新代码，必须用另一条不共享
实现的通路证伪，而不是看截图点头。

换算由规范独立推出（与 RomArt.chrTile 无共享代码）：
    table        = t & 1            # 0 = PT0($0000)，1 = PT1($1000)
    tile_in_tab  = (t >> 1) * 2     # 8x16 占两个 8x8
    global       = 256 * table + tile_in_tab + half

16x16 的两列排布取自 bc.asm:4425-4443 的 Draw_WholeSpr：先画索引 i 的 8x16
（左列），再 INC 两次画 i+2 的 8x16（右列），注释写明表内为 "Raw Interleaved
format: 13 24"。

用法：python3 probe/chr_reference.py java_dump.txt > ref.txt
"""
import sys

ROM = "rom/超级坦克.nes"

# 精灵子调色板，取自 ROM 0x5555（bc.asm:3437）。这里只要「组内第几色」，
# 故实际比对时直接用 pattern 的 bit 值 0..3，无需转 RGB。
SPRITE = [
    [0x0F, 0x18, 0x27, 0x38],
    [0x0F, 0x0A, 0x1B, 0x3B],
    [0x0F, 0x0C, 0x10, 0x20],
    [0x0F, 0x04, 0x16, 0x20],
]


def load_chr(path=ROM):
    with open(path, "rb") as f:
        raw = f.read()
    assert raw[0:4] == b"NES\x1a", "不是 iNES 文件"
    prg_banks, chr_banks = raw[4], raw[5]
    off = 16 + prg_banks * 16384
    # trainer 只在「总长正好多出 512」时存在，不能拿 >= 判，否则普通 ROM 会被
    # 误判为带 trainer 而整体偏移 8192，读出来的全是 CHR 之后的空数据。
    if len(raw) == off + 512 + chr_banks * 8192:
        off += 512
    chr_ = raw[off:off + chr_banks * 8192]
    assert len(chr_) == chr_banks * 8192, "CHR 长度不足：%d" % len(chr_)
    return chr_


def tile_bits(chr_, global_index):
    """8x8 → 16 个 [8]int，值为 0..3 的子调色板色号（行主序）。"""
    base = global_index * 16
    lo = chr_[base:base + 8]
    hi = chr_[base + 8:base + 16]
    out = []
    for y in range(8):
        row = []
        for x in range(8):
            bit = 7 - x
            row.append(((hi[y] >> bit) & 1) * 2 + ((lo[y] >> bit) & 1))
        out.append(row)
    return out


def sprite8x16_bits(chr_, t):
    """tile ID t（8x16 语义）→ 8x16 色号阵。"""
    table = t & 1
    first = 256 * table + ((t >> 1) << 1)
    top = tile_bits(chr_, first)
    bot = tile_bits(chr_, first + 1)
    return top + bot


def sprite16_bits(chr_, t):
    """16x16：左列 t、右列 t+2（bc.asm:4425-4443）。"""
    left = sprite8x16_bits(chr_, t)
    right = sprite8x16_bits(chr_, t + 2)
    return [lr + rr for lr, rr in zip(left, right)]


def emit(out, key, mat):
    for y, row in enumerate(mat):
        for x, c in enumerate(row):
            out.append("%s %d %d %d" % (key, x, y, c))


def main():
    chr_ = load_chr()
    out = []

    DIR = [0, 3, 2, 1]      # Dir.ordinal → ROM 方向（bc.asm:152）
    # 坦克：基址 + 方向*8 + Track_Pos(0/4)
    for d in range(4):
        for tr in (0, 4):
            emit(out, "tankP0_d%d_t%d" % (d, tr),
                 sprite16_bits(chr_, 0 + DIR[d] * 8 + tr))
    for e, base in enumerate((0x80, 0xA0, 0xC0, 0xE0)):
        for d in range(4):
            emit(out, "enemy%d_d%d" % (e, d),
                 sprite16_bits(chr_, base + DIR[d] * 8))
    # 子弹：$B1 + 方向*2，单个 8x16（bc.asm:5707-5714 走 Indexed_SaveSpr）
    for d in range(4):
        emit(out, "bullet%d" % d, sprite8x16_bits(chr_, 0xB1 + DIR[d] * 2))
    # 道具：$81 + n*4（bc.asm:5971-5978）
    for n in range(6):
        emit(out, "bonus%d" % n, sprite16_bits(chr_, 0x81 + n * 4))
    # 复活：$A1 + step*4（bc.asm:1119 与 5505 的 ASL ASL）
    for f in range(4):
        emit(out, "respawn%d" % f, sprite16_bits(chr_, 0xA1 + f * 4))
    # 爆炸：$F1 + f*4（bc.asm:6106/6110/6114）
    for f in range(3):
        emit(out, "boom%d" % f, sprite16_bits(chr_, 0xF1 + f * 4))
    # 力场：$29 / $2D（bc.asm:6014-6018 的 AND #2 / ASL A）
    for f in range(2):
        emit(out, "shield%d" % f, sprite16_bits(chr_, 0x29 + f * 4))
    # 32x32 大爆炸的四颗 16x16（bc.asm:6163-6189）
    for k in range(4):
        emit(out, "bigboom%d" % k, sprite16_bits(chr_, 0xD1 + k * 4))

    # HUD 字形：背景表 PT1，tile 号 == ASCII。依据是 String_to_Screen_Buffer
    # （定义在 bc.asm:3602，循环体 3616-3623）逐字节 LDA (LowPtr_Byte),Y / STA
    # 直写，中间没有码表转换；实测 aHiscore（bc.asm:3098）的 "HISCORE"
    # 七字节在 PT1 逐一成形。
    for ch in "0123456789HISCOREPLAY":
        emit(out, "glyph_" + ch, tile_bits(chr_, 256 + ord(ch)))
    # 剩余敌人图标 $6A（定义 bc.asm:3131，被 ReinforceToRAM 于 1618-1626 引用）
    emit(out, "reinforce", tile_bits(chr_, 256 + 0x6A))

    sys.stdout.write("\n".join(out) + "\n")


if __name__ == "__main__":
    main()
