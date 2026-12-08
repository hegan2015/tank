import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

import model.Tuning;
import model.World;
import ui.RomAssets;
import ui.Renderer;
import ui.Theme;

/**
 * 一次性探针：导出战场截图用于「与原版对目」。只读渲染，不改任何状态。
 *
 * <p>走 {@link Renderer#paint} 而不是 GamePanel.renderToImage（后者是包内方法），
 * 与 probe/TmpHud.java 同一做法。
 *
 * 用法：java -cp out:lib/*:.tmp TmpShot <out.png> [stage]
 */
public final class TmpShot {
    public static void main(String[] a) throws Exception {
        String out = a.length > 0 ? a[0] : ".tmp/shot.png";
        int stage = a.length > 1 ? Integer.parseInt(a[1]) : 1;
        System.out.println("ROM available = " + RomAssets.available()
                + "  path = " + RomAssets.path());
        World w = new World(12345L);
        w.debugJumpToStage(stage);
        Renderer r = new Renderer();
        int s = Theme.SCALE;
        BufferedImage img = new BufferedImage(r.preferredSize().width,
                r.preferredSize().height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        r.paint(g, w, false);
        g.dispose();
        ImageIO.write(img, "png", new File(out));
        System.out.println("wrote " + out + " " + img.getWidth() + "x" + img.getHeight()
                + "  stage=" + stage + "  field=" + Tuning.CELLS + "cells");

        // 顺带打几个地形采样点的实际像素，验证不是「画了等于没画」
        int cell = Tuning.CELL * s;
        for (int[] p : new int[][] {{2, 4}, {10, 12}, {0, 10}, {4, 4}}) {
            int rgb = img.getRGB(p[0] * cell + cell / 2, p[1] * cell + cell / 2) & 0xFFFFFF;
            System.out.println("  cell(" + p[0] + "," + p[1] + ") type="
                    + w.grid().at(p[0], p[1]) + " → #" + String.format("%06X", rgb));
        }
    }
}
