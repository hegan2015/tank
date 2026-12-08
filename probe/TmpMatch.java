import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import ui.ChrSheet;
import ui.NesPalette;
import ui.RomAssets;

/**
 * 一次性探针：用参考图 enemy_a.png 做模板匹配，客观定出
 * 坦克图块的<b>基址</b>与 16×16 的<b>拼法</b>。
 *
 * <p>为什么不用肉眼也不用继续读 ASM：ASCII 打出来的是调色板索引（.123）
 * 不是明暗，人眼看文本无法判断"像不像坦克"；而 ASM 里只有
 * {@code Tank_Type AND #$F0}（兵种基址）与 {@code +方向*8}（Spr_TileIndex_Add），
 * 给不出"某个具体方向落在哪个偏移"。模板匹配能一次性把两者都定下来。
 *
 * <p>参考图实测为 32×32 = 16×16 艺术 ×2（TmpPng 输出），故先降采样到 16×16。
 */
public class TmpMatch {

    /** 两种候选拼法。 */
    private enum Layout {
        /** Draw_WholeSpr 的 "13/24" 交错：+0左上 +1左下 +2右上 +3右下。 */
        INTERLEAVED,
        /** 行主序：+0左上 +1右上 +2左下 +3右下。 */
        ROW_MAJOR
    }

    public static void main(String[] args) throws Exception {
        ChrSheet chr = RomAssets.chr();
        if (chr == null || !chr.isLoaded()) {
            System.out.println("ROM 未加载");
            return;
        }
        BufferedImage ref = ImageIO.read(new File("probe/ref/enemy_a.png"));
        int[][] refShade = downsample(ref);       // 16×16 亮度等级 0..3

        System.out.println("参考图 " + ref.getWidth() + "x" + ref.getHeight()
                + " → 16×16 亮度图，非零像素 " + countNonZero(refShade) + "/256");

        int bestScore = -1;
        String bestDesc = "";
        for (int base = 0; base < 256 - 4; base++) {
            for (Layout layout : Layout.values()) {
                int[][] g = assemble(chr, base, layout);
                int score = matchScore(refShade, g);
                if (score > bestScore) {
                    bestScore = score;
                    bestDesc = String.format("base=$%02X layout=%s", base, layout);
                }
                if (score >= 250) {
                    System.out.printf("近乎完全命中: base=$%02X %s 分=%d/256%n",
                            base, layout, score);
                }
            }
        }
        System.out.printf("%n最优: %s  分=%d/256%n", bestDesc, bestScore);
    }

    /** 参考图降采样到 16×16，按亮度映射成 0..3 四级。 */
    private static int[][] downsample(BufferedImage ref) {
        int[][] out = new int[16][16];
        int sx = ref.getWidth() / 16;
        int sy = ref.getHeight() / 16;
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int rgb = ref.getRGB(x * sx, y * sy) & 0xFFFFFF;
                int lum = ((rgb >> 16) & 0xFF) * 30 + ((rgb >> 8) & 0xFF) * 59
                        + (rgb & 0xFF) * 11;
                out[y][x] = lum / 100;   // 0..3
            }
        }
        return out;
    }

    /** 把 4 个 8×8 按指定拼法组成 16×16 的调色板索引图。 */
    private static int[][] assemble(ChrSheet chr, int base, Layout layout) {
        int[][] g = new int[16][16];
        for (int q = 0; q < 4; q++) {
            int[] px = chr.tileIndices(base + q);
            int col = layout == Layout.INTERLEAVED ? (q >= 2 ? 1 : 0) : (q % 2);
            int row = layout == Layout.INTERLEAVED ? (q % 2) : (q / 2);
            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 8; x++) {
                    g[row * 8 + y][col * 8 + x] = px[y * 8 + x];
                }
            }
        }
        return g;
    }

    /**
     * 结构相似度：只在「是否留空（色号0 / 参考透明）」上比对。
     *
     * <p>刻意不比颜色值——参考图的配色来自另一套调色板，比颜色必然低分；
     * 而轮廓（哪些像素有东西）与调色板无关，才是定位图块的可靠特征。
     */
    private static int matchScore(int[][] ref, int[][] g) {
        int hit = 0;
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                boolean refSolid = ref[y][x] != 0;
                boolean chrSolid = g[y][x] != 0;
                if (refSolid == chrSolid) {
                    hit++;
                }
            }
        }
        return hit;
    }

    private static int countNonZero(int[][] g) {
        int n = 0;
        for (int[] row : g) {
            for (int v : row) {
                if (v != 0) n++;
            }
        }
        return n;
    }
}
