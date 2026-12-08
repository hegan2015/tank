import javax.imageio.ImageIO;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import ui.ChrSheet;
import ui.NesPalette;
import ui.RomAssets;

/**
 * 一次性探针：把 PT0 里所有候选 16×16 精灵（索引 0..252 步长 4）带标签排成网格，
 * 用眼睛定「哪些图块是坦克、哪些是道具、哪些是闪烁」，以及方向归属。
 *
 * <p>为什么必须看图：我先前猜的 {@code ENEMY_TANK_BASE = $80/$A0/$C0/$E0}
 * 与 ROM 自己的注释冲突——{@code bc.asm:1084} "Start of drop graphics" 是
 * {@code #$9D}，{@code bc.asm:1119} "Start of respawn graphics" 是 {@code #$A1}，
 * 两者都落在我猜的 type1 区间 $80-$9F 内，同一段 CHR 不可能既是坦克又是掉落动画。
 * 说明基址是<b>猜错</b>的，而 ASCII 打出来的是调色板索引（.123）不是明暗，
 * 文本判读根本不成立。
 *
 * <p>拼法取自 {@code Draw_WholeSpr}（bc.asm:4426-4440）："13/24" 交错，
 * 即 +0 左上、+1 左下、+2 右上、+3 右下。
 *
 * <p>用法：{@code TmpSprites <out.png> <scale> <pal> [firstIdx] [count] [cols]}
 */
public class TmpSprites {
    public static void main(String[] args) throws Exception {
        ChrSheet chr = RomAssets.chr();
        if (chr == null || !chr.isLoaded()) {
            System.out.println("ROM 未加载");
            return;
        }
        String out = args.length > 0 ? args[0] : ".tmp/sprites.png";
        int scale = args.length > 1 ? Integer.parseInt(args[1]) : 8;
        int pal = args.length > 2 ? Integer.parseInt(args[2]) : 2;
        int first = args.length > 3 ? Integer.parseInt(args[3]) : 0;
        int count = args.length > 4 ? Integer.parseInt(args[4]) : 64;
        int cols = args.length > 5 ? Integer.parseInt(args[5]) : 8;

        int sprite = 16 * scale;
        int pad = 16;
        int head = 24;
        int rows = (count + cols - 1) / cols;
        BufferedImage img = new BufferedImage(cols * (sprite + pad) + pad,
                rows * (sprite + pad) + head, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = img.createGraphics();
        g.setColor(new java.awt.Color(24, 24, 28));
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        java.awt.Font f0 = new java.awt.Font("Monospaced", java.awt.Font.BOLD, 12);
        g.setFont(f0);

        ui.RomArt art = new ui.RomArt(chr);
        g.setColor(java.awt.Color.YELLOW);
        g.drawString("每格=一个16x16(按13/24交错拼) 标签=Spr_TileIndex  pal=" + pal, pad, 16);

        for (int i = 0; i < count; i++) {
            int idx = first + i * 4;
            if (idx + 3 >= 256) {
                break;
            }
            int cx = i % cols, cy = i / cols;
            int ox = pad + cx * (sprite + pad);
            int oy = head + pad + cy * (sprite + pad);
            // 洋红底 = 色号 0 透明处会露出来
            g.setColor(java.awt.Color.MAGENTA);
            g.fillRect(ox, oy, sprite, sprite);
            int t = 8 * scale;
            g.drawImage(art.spriteTile(idx + 0, pal), ox, oy, t, t, null);
            g.drawImage(art.spriteTile(idx + 1, pal), ox, oy + t, t, t, null);
            g.drawImage(art.spriteTile(idx + 2, pal), ox + t, oy, t, t, null);
            g.drawImage(art.spriteTile(idx + 3, pal), ox + t, oy + t, t, t, null);
            g.setColor(java.awt.Color.WHITE);
            g.drawString(String.format("$%02X", idx), ox + 2, oy - 3);
        }
        g.dispose();

        File f = new File(out);
        if (f.getParentFile() != null) {
            f.getParentFile().mkdirs();
        }
        ImageIO.write(img, "png", f);
        System.out.println("wrote " + f.getAbsolutePath() + " " + img.getWidth() + "x"
                + img.getHeight() + " first=$" + Integer.toHexString(first));
    }

    /** 小工具：先拿 RomArt 再取图块，避免每格新建。 */
    private interface F {
        BufferedImage apply(ui.RomArt a);
    }

    private static ui.RomArt ART;

    private static BufferedImage tile(F f) {
        return f.apply(ART);
    }
}
