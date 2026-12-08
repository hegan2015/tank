import javax.imageio.ImageIO;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import ui.ChrSheet;
import ui.RomArt;
import ui.RomAssets;

/**
 * 一次性探针：把坦克候选图块按 ROM 自己的拼法画成 16×16，供人眼定方向与动画帧。
 *
 * <p>拼法取自 bc.asm:4426-4440 {@code Draw_WholeSpr} 的注释
 * "sprite tiles stored in Raw Interleaved format: 13 24"：
 * 一个 16×16 = 四个 8×8，+0 左上、+1 左下、+2 右上、+3 右下
 * （PPU 走 8×16 精灵模式，同行两块之间夹着一块，故右列要 +2）。
 *
 * <p>为什么要看图而不是继续读 ASM：{@code Set_SprIndex}（bc.asm:5408）是
 * {@code ASL A / ASL A}（方向 ×4 tile），即<b>每个方向占一个 16×16</b>；
 * 而兵种基址间距 {@code 0x20}=32 tile=8 个 16×16，正好＝4 方向 ×2 履带帧。
 * 这与我先前写的 {@code DIR_STEP=8} 矛盾，方向/帧的归属只能靠眼睛定。
 *
 * <p>用法：{@code TmpSheet <out.png> <scale> <spritePal>}
 */
public class TmpSheet {

    /** 兵种图块基址，来自 Tank_Status AND #$F0（bc.asm:5475）。 */
    private static final int[] TYPE_BASE = {0x80, 0xA0, 0xC0, 0xE0};

    /** 每个兵种 0x20/4 = 8 个 16×16 候选（4 方向 × 2 帧）。 */
    private static final int SPRITES_PER_TYPE = 8;

    public static void main(String[] args) throws Exception {
        ChrSheet chr = RomAssets.chr();
        if (chr == null || !chr.isLoaded()) {
            System.out.println("ROM 未加载，无法出图");
            return;
        }
        String out = args.length > 0 ? args[0] : ".tmp/tanks.png";
        int scale = args.length > 1 ? Integer.parseInt(args[1]) : 8;
        int pal = args.length > 2 ? Integer.parseInt(args[2]) : 2;

        RomArt art = new RomArt(chr);
        int sprite = 16 * scale;
        int pad = 10;
        int head = 26;
        BufferedImage img = new BufferedImage(
                SPRITES_PER_TYPE * sprite + pad * (SPRITES_PER_TYPE + 1),
                TYPE_BASE.length * (sprite + pad) + head + pad,
                BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = img.createGraphics();
        g.setColor(java.awt.Color.MAGENTA);   // 色号 0 透明时会露出洋红
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        g.setColor(java.awt.Color.WHITE);
        g.setFont(new java.awt.Font("Monospaced", java.awt.Font.BOLD, 13));
        g.drawString("行=兵种基址 列=偏移+0/+4/+8/+C/+10/+14/+18/+1C  pal=" + pal, pad, 17);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);

        for (int r = 0; r < TYPE_BASE.length; r++) {
            int oy = head + pad + r * (sprite + pad);
            for (int c = 0; c < SPRITES_PER_TYPE; c++) {
                int ox = pad + c * (sprite + pad);
                int base = TYPE_BASE[r] + c * 4;
                blit16(art, g, base, ox, oy, scale, pal);
            }
        }
        g.dispose();

        File f = new File(out);
        if (f.getParentFile() != null) {
            f.getParentFile().mkdirs();
        }
        ImageIO.write(img, "png", f);
        System.out.println("wrote " + f.getAbsolutePath() + "  " + img.getWidth() + "x"
                + img.getHeight());
    }

    /** 按 Draw_WholeSpr 的交错排布画一个 16×16（色号 0 透明）。 */
    private static void blit16(RomArt art, java.awt.Graphics2D g, int base,
                               int dx, int dy, int scale, int pal) {
        int t = 8 * scale;
        g.drawImage(art.spriteTile(base + 0, pal), dx, dy, t, t, null);            // 左上
        g.drawImage(art.spriteTile(base + 1, pal), dx, dy + t, t, t, null);        // 左下
        g.drawImage(art.spriteTile(base + 2, pal), dx + t, dy, t, t, null);        // 右上
        g.drawImage(art.spriteTile(base + 3, pal), dx + t, dy + t, t, t, null);    // 右下
    }
}
