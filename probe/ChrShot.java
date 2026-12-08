package ui;

import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import model.Tank;
import model.Tuning;
import model.World;

/**
 * 渲染同一场景并存 PNG，供跨进程比对「有 ROM / 无 ROM」两条通路。
 *
 * <p>必须在不同进程里跑：{@link RomAssets} 的 CHR 是静态缓存，同进程内
 * 无法在加载与未加载之间切换，故判据①只能靠两个进程各出一张图再比。
 *
 * <p>用法：java -Dtank.home=&lt;空目录|仓库根&gt; -cp ... ui.ChrShot &lt;out.png&gt;
 */
public final class ChrShot {

    private ChrShot() { }

    public static void main(String[] a) throws Exception {
        if (a.length < 1) throw new IllegalArgumentException("需要输出路径");
        World w = new World(7L);
        w.settings().setPlayers(2);
        w.debugJumpToStage(1);
        for (Tank t : w.tanks()) if (!t.isPlayer) t.alive = false;
        Tank p1 = w.player(0), p2 = w.player(1);
        p1.invulnTimer = 0;
        p2.invulnTimer = 0;
        p1.x = 3 * Tuning.TILE;
        p1.y = 6 * Tuning.TILE;
        p1.dir = model.Dir.UP;
        p2.x = 8 * Tuning.TILE;
        p2.y = 6 * Tuning.TILE;
        p2.dir = model.Dir.RIGHT;
        w.step(model.Input.NONE);

        BufferedImage img = new GamePanel(w, null).renderToImage();
        System.out.println("CHR_LOADED=" + new RomArt(RomAssets.chr()).chr().isLoaded());
        ImageIO.write(img, "png", new File(a[0]));
    }
}
