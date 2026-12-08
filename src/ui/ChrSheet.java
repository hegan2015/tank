package ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.awt.image.BufferedImage;

/**
 * NES CHR 图块的解码与 blit。
 *
 * <p>数据来源是 {@code .nes} 镜像里的 8KB CHR：512 个 8×8 图块，每块 16 字节
 * （前 8 字节是颜色 bit0 平面、后 8 字节是 bit1 平面，每字节 8 像素、**最高位在最左**）。
 *
 * <p>本项目的基址与常见写法不同，是取证定的（{@code probe/bc.asm}）：
 * <ul>
 *   <li><b>背景用 PT1（256+）</b>：bc.asm:310 的 {@code LDA #$10 / STA $2000} 置的是
 *       bit4，而 $2000 里 <b>bit4 = 背景表地址</b>（bit3 才是精灵）。独立印证：
 *       实测 512 块中 12 个全零块全部落在 256+（{@code [256,279,281,283,285,287,288,
 *       352,353,358,359,360]}），而 TSA 表里的"空块"用的正是图块号 {@code $00}
 *       （bc.asm:4492）—— 只有 {@code 256+$00} 才是空的。</li>
 *   <li><b>精灵用 PT0（0-255）</b>：bc.asm:311 之后 {@code $2001} 的写入保持 bit3=0。</li>
 * </ul>
 *
 * <p>所以背景 name table 值 {@code v} 对应图块 {@code v + 256}；精灵索引直接用原值。
 */
public final class ChrSheet {

    /** 图块边长（像素）。 */
    public static final int TILE_SIZE = 8;

    /** 一个图块的字节数：2bpp × 8 行。 */
    public static final int TILE_BYTES = 16;

    /** 本项目背景 pattern table 的基址（图块号），取证见类注释。 */
    public static final int BG_TILE_BASE = 256;

    /** 精灵 pattern table 基址。 */
    public static final int SPRITE_TILE_BASE = 0;

    /** 每行 8 像素的调色板索引缓存：{@code [tile][y*8+x]}，值 0-3。 */
    private final int[][] indices;

    /** 是否为真实 ROM 数据；false 时调用方应回退到程序化绘制。 */
    private final boolean loaded;

    private ChrSheet(int[][] indices, boolean loaded) {
        this.indices = indices;
        this.loaded = loaded;
    }

    /** 真实 ROM 数据是否可用。 */
    public boolean isLoaded() {
        return loaded;
    }

    /** 图块总数。 */
    public int tileCount() {
        return indices.length;
    }

    /**
     * 读一个 .nes（或纯 CHR 转储）。
     *
     * @throws IOException 文件不存在或不可读
     */
    public static ChrSheet fromFile(Path nes) throws IOException {
        return fromBytes(Files.readAllBytes(nes), nes.toString());
    }

    /**
     * 从内存字节加载，自动区分 iNES 镜像与裸 CHR。
     *
     * <p>iNES 布局：16B 头 + PRG（byte4 × 16KB）+ 可选 512B trainer（byte6 bit2）
     * + CHR（byte5 × 8KB）。PRG 被整段跳过，不做拷贝。
     */
    public static ChrSheet fromBytes(byte[] raw, String name) {
        byte[] chr = extractChr(raw, name);
        int count = chr.length / TILE_BYTES;
        if (count == 0) {
            throw new IllegalArgumentException(name + " 里取不到任何 CHR 图块");
        }
        int[][] idx = new int[count][TILE_SIZE * TILE_SIZE];
        for (int t = 0; t < count; t++) {
            int base = t * TILE_BYTES;
            int[] out = idx[t];
            for (int y = 0; y < TILE_SIZE; y++) {
                int lo = chr[base + y] & 0xFF;
                int hi = chr[base + TILE_SIZE + y] & 0xFF;
                for (int x = 0; x < TILE_SIZE; x++) {
                    int bit = 7 - x;
                    out[y * TILE_SIZE + x] = ((hi >> bit) & 1) * 2 | ((lo >> bit) & 1);
                }
            }
        }
        return new ChrSheet(idx, true);
    }

    /** 供无 ROM 时的占位（不用于正式渲染路径，只让 API 不返回 null）。 */
    public static ChrSheet empty() {
        return new ChrSheet(new int[0][0], false);
    }

    private static byte[] extractChr(byte[] raw, String name) {
        if (raw.length >= 16 && raw[0] == 'N' && raw[1] == 'E' && raw[2] == 'S' && raw[3] == 0x1A) {
            int prgPages = raw[4] & 0xFF;
            int chrPages = raw[5] & 0xFF;
            boolean trainer = (raw[6] & 0x04) != 0;
            if (chrPages == 0) {
                throw new IllegalArgumentException(name + " 的 iNES 头声明 CHR 为 0 页");
            }
            int off = 16 + prgPages * 16384 + (trainer ? 512 : 0);
            int len = chrPages * 8192;
            if (off + len > raw.length) {
                len = Math.max(0, raw.length - off);
            }
            byte[] chr = new byte[len];
            System.arraycopy(raw, off, chr, 0, len);
            return chr;
        }
        // 裸 CHR 转储
        return raw;
    }

    /** 一个图块的 8×8 调色板索引（行优先）。 */
    public int[] tileIndices(int tile) {
        return indices[tile];
    }

    /**
     * 把一个图块按 1:1 画进目标图（NES 原生分辨率下 size == 8）。
     *
     * @param tile       CHR 图块号
     * @param subPalette 子调色板 0-3
     * @param palette    {@code [组][色号]} 的 NES 索引表
     */
    public void drawTile(BufferedImage dst, int tile, int dx, int dy,
                         int subPalette, int[][] palette) {
        if (tile < 0 || tile >= indices.length) {
            return;
        }
        int[] px = indices[tile];
        int[] pal = palette[subPalette & 3];
        int w = dst.getWidth();
        int h = dst.getHeight();
        for (int y = 0; y < TILE_SIZE; y++) {
            int ty = dy + y;
            if (ty < 0 || ty >= h) {
                continue;
            }
            for (int x = 0; x < TILE_SIZE; x++) {
                int tx = dx + x;
                if (tx < 0 || tx >= w) {
                    continue;
                }
                dst.setRGB(tx, ty, NesPalette.rgb(pal[px[y * TILE_SIZE + x]]));
            }
        }
    }

    /**
     * 把一个**精灵**图块按 1:1 画进目标图，色号 0 留空（透明）。
     *
     * <p>与 {@link #drawTile} 的区别是必须存在的：NES 精灵调色板的索引 0 是硬件
     * 保留的透明位，而背景调色板的索引 0 是不透明的通用底色 {@code $0F}。
     * 实测本 ROM 的敌人坦克图块里有 41-47% 的像素是色号 0，若照背景那样画成黑，
     * 每辆坦克周围都会套一圈黑框（mario 项目踩过同一个坑）。
     */
    public void drawSpriteTile(BufferedImage dst, int tile, int dx, int dy,
                               int subPalette, int[][] palette) {
        if (tile < 0 || tile >= indices.length) {
            return;
        }
        int[] px = indices[tile];
        int[] pal = palette[subPalette & 3];
        int w = dst.getWidth();
        int h = dst.getHeight();
        for (int y = 0; y < TILE_SIZE; y++) {
            int ty = dy + y;
            if (ty < 0 || ty >= h) {
                continue;
            }
            for (int x = 0; x < TILE_SIZE; x++) {
                int idx = px[y * TILE_SIZE + x];
                if (idx == 0) {
                    continue;   // 透明：让下层的砖墙/水面透出来
                }
                int tx = dx + x;
                if (tx < 0 || tx >= w) {
                    continue;
                }
                dst.setRGB(tx, ty, NesPalette.rgb(pal[idx]));
            }
        }
    }

    /**
     * 放大 blit：{@code scale} 为整数倍（1 = NES 原生）。
     *
     * <p>刻意自己逐像素写而不用 {@code Graphics2D.drawImage} 缩放：Java2D 的缩放
     * 会插值，把 2bpp 点阵糊成一圈灰边，一眼就不像 FC。
     */
    public void drawTileScaled(BufferedImage dst, int tile, int dx, int dy, int scale,
                              int subPalette, int[][] palette) {
        if (tile < 0 || tile >= indices.length || scale <= 0) {
            return;
        }
        int[] px = indices[tile];
        int[] pal = palette[subPalette & 3];
        int w = dst.getWidth();
        int h = dst.getHeight();
        for (int y = 0; y < TILE_SIZE; y++) {
            for (int x = 0; x < TILE_SIZE; x++) {
                int rgb = NesPalette.rgb(pal[px[y * TILE_SIZE + x]]);
                for (int sy = 0; sy < scale; sy++) {
                    int ty = dy + y * scale + sy;
                    if (ty < 0 || ty >= h) {
                        continue;
                    }
                    for (int sx = 0; sx < scale; sx++) {
                        int tx = dx + x * scale + sx;
                        if (tx >= w) {
                            break;
                        }
                        if (tx >= 0) {
                            dst.setRGB(tx, ty, rgb);
                        }
                    }
                }
            }
        }
    }
}
