import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import ui.ChrSheet;
import ui.NesPalette;
import ui.RomAssets;

/**
 * 一次性探针：把整张 CHR（512 块）渲染成网格 PNG。
 *
 * <p>存在的理由：先前按 {@code 0x80} 猜敌人坦克基址，ASCII 打出来是一团噪点
 * 而非坦克轮廓——同一段解码器画地形块（271 砖）却是正常砖纹，说明 2bpp 解码
 * 无误、<b>基址猜错</b>。这种「数据到底在哪」的问题只能整张看，不能再猜。
 *
 * <p>用法：{@code TmpGrid <out.png> <scale> <pal> [first] [count]}
 */
public class TmpGrid {
    public static void main(String[] args) throws Exception {
        ChrSheet chr = RomAssets.chr();
        if (chr == null || !chr.isLoaded()) {
            System.out.println("ROM 未加载");
            return;
        }
        String out = args.length > 0 ? args[0] : ".tmp/grid.png";
        int scale = args.length > 1 ? Integer.parseInt(args[1]) : 4;
        int pal = args.length > 2 ? Integer.parseInt(args[2]) : 2;
        int first = args.length > 3 ? Integer.parseInt(args[3]) : 0;
        int count = args.length > 4 ? Integer.parseInt(args[4]) : chr.tileCount();

        int per = 8 * scale;
        int cols = 32;                                  // 32 块 = 一行 256px（NES 原生）
        int rows = (count + cols - 1) / cols;
        BufferedImage img = new BufferedImage(cols * per, (rows + 1) * per,
                BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = img.createGraphics();
        g.setColor(java.awt.Color.MAGENTA);             // 透明（色号0）会露出洋红
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        int[][] spr = NesPalette.spritePalette();
        int[][] lvl = NesPalette.levelPalette();
        for (int i = 0; i < count; i++) {
            int t = first + i;
            int cx = i % cols, cy = i / cols;
            if (t < 256) {
                chr.drawSpriteTile(img, t, cx * per, (cy + 1) * per, pal, spr);
            } else {
                chr.drawTile(img, t, cx * per, (cy + 1) * per, pal, lvl);
            }
        }
        // 行号标注（tile 号），便于定位
        g.setColor(java.awt.Color.YELLOW);
        g.setFont(new java.awt.Font("Monospaced", java.awt.Font.PLAIN, 11));
        for (int r = 0; r < rows; r++) {
            g.drawString(String.format("$%02X", first + r * cols), 2, (r + 1) * per + per - 3);
        }
        g.setColor(new java.awt.Color(0, 200, 255));
        g.drawLine(0, per, img.getWidth(), per);        // PT0/PT1 分界提示在下方自算
        g.dispose();

        File f = new File(out);
        if (f.getParentFile() != null) {
            f.getParentFile().mkdirs();
        }
        ImageIO.write(img, "png", f);
        System.out.println("wrote " + f.getAbsolutePath() + " " + img.getWidth() + "x"
                + img.getHeight() + " first=" + first + " count=" + count + " pal=" + pal);
    }
}
