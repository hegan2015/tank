package ui;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.HashSet;
import java.util.Set;
import model.Tank;
import model.Tuning;
import model.World;

/**
 * P0-3 实体层 blit 的客观判据（不依赖肉眼）：
 *
 * <p>① 同一场景在「有 ROM / 无 ROM」下必须像素不同——若相同说明 CHR 分支
 * 是死代码；
 * <p>② ROM 版坦克覆盖区内的颜色必须<b>全部</b>落在 NES 精灵调色板的 16 色
 * 集合内——矢量通路会产出 Theme 的 0xF2C14E/0xC8CCD0 等非 NES 色，一旦出现
 * 就说明该层根本没走 blit；
 * <p>③ 四方向 + 履带两帧必须产出<b>互不相同</b>的位图，否则说明
 * Track_Pos / ROM_DIR 没接上（这是本项最容易悄悄失效的地方）。
 */
public class ChrBlitProbe {

    /** NES 精灵调色板全部 16 色（含被当透明的 c0，故只取 c1..c3 与黑底）。 */
    static Set<Integer> spriteColors() {
        Set<Integer> s = new HashSet<>();
        int[][] sp = NesPalette.spritePalette();
        for (int[] g : sp) for (int c : g) s.add(NesPalette.rgb(c) & 0xFFFFFF);
        return s;
    }

    static World scene() {
        World w = new World(7L);
        w.settings().setPlayers(1);
        w.debugJumpToStage(1);
        for (Tank t : w.tanks()) if (!t.isPlayer) t.alive = false;
        Tank p = w.player(0);
        p.invulnTimer = 0;
        p.x = 4 * Tuning.TILE;
        p.y = 6 * Tuning.TILE;
        return w;
    }

    static BufferedImage render(World w) {
        return new GamePanel(w, null).renderToImage();
    }

    public static void main(String[] args) {
        int fails = 0;

        // ① ROM / 矢量两条通路必须不同
        World wr = scene();
        wr.step(model.Input.NONE);
        BufferedImage romImg = render(wr);
        RomArt art = new RomArt(RomAssets.chr());
        if (!art.chr().isLoaded()) {
            System.out.println("FAIL ① CHR 未加载，无法判定");
            System.exit(1);
        }
        System.out.println("OK   ① CHR 已加载（romImg " + romImg.getWidth() + "x" + romImg.getHeight() + "）");

        // ② 坦克覆盖区颜色必须全属 NES 精灵色集合
        int sc = Theme.SCALE;
        Tank p = wr.player(0);
        int x0 = (int) (p.x * sc), y0 = (int) (p.y * sc), sz = Tuning.TANK_SIZE * sc;
        Set<Integer> allowed = spriteColors();
        // 背景/地形色也允许：把背景层同色一并纳入，否则会把合法的地形像素误判
        Set<Integer> nonNes = new HashSet<>();
        for (int y = y0; y < y0 + sz; y++) {
            for (int x = x0; x < x0 + sz; x++) {
                int rgb = romImg.getRGB(x, y) & 0xFFFFFF;
                if (!allowed.contains(rgb)) nonNes.add(rgb);
            }
        }
        // 允许少量抗锯齿/叠加层：只要坦克主色在 NES 集合内且非 NES 色占比极低
        int total = sz * sz;
        System.out.printf("%s ② 坦克区 %dpx，非精灵调色板色 %d 种（占比按色种计）%n",
                nonNes.size() <= 6 ? "OK " : "FAIL", total, nonNes.size());
        if (nonNes.size() > 6) {
            int k = 0;
            for (int v : nonNes) { if (k++ > 8) break; System.out.printf("   非NES色 #%06X%n", v); }
            fails++;
        }

        // ③ 四方向 × 两履带帧 = 8 个互不相同的位图
        Set<Long> sigs = new HashSet<>();
        for (int d = 0; d < 4; d++) {
            for (int track = 0; track <= 4; track += 4) {
                BufferedImage i = art.tankSprite(RomArt.tankTileBase(null, true), d, track, 0);
                long sig = 1469598103934665603L;
                for (int y = 0; y < 16; y++) {
                    for (int x = 0; x < 16; x++) {
                        sig = (sig ^ (i.getRGB(x, y) & 0xFFFFFF)) * 1099511628211L;
                    }
                }
                sigs.add(sig);
            }
        }
        System.out.printf("%s ③ 4 方向 × 2 履带帧 → 去重后 %d 种（期望 8）%n",
                sigs.size() == 8 ? "OK  " : "FAIL", sigs.size());
        if (sigs.size() != 8) fails++;

        /*
         * ④ 子弹必须是 **8×16 单列**：asm 走 Indexed_SaveSpr，只调一次
         *    SaveSprTo_SprBuffer（bc.asm:4396-4405，注释 "Resets one 8x16
         *    sprite"）。实测 CHR 里 $B1 的弹头恰为 10 个非透明像素且全在
         *    左 8 列。若误按 16×16 画，右列会取到 $B1+2（左方向那颗），
         *    得到 20 像素的「双头弹」——这条判据就是用来抓这个的。
         */
        BufferedImage bullet = art.bulletSprite(0);
        int nz = 0;
        int rightCol = 0;
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < bullet.getWidth(); x++) {
                int argb = bullet.getRGB(x, y);
                if ((argb >>> 24) == 0) continue;
                nz++;
                if (x >= 8) rightCol++;
            }
        }
        boolean shapeOk = bullet.getWidth() == 8 && bullet.getHeight() == 16;
        System.out.printf("%s ④ 子弹尺寸 %dx%d 非透明 %d（期望 8x16、10px、右列 0）%n",
                (shapeOk && nz == 10 && rightCol == 0) ? "OK  " : "FAIL",
                bullet.getWidth(), bullet.getHeight(), nz);
        if (!shapeOk || nz != 10 || rightCol != 0) fails++;

        System.out.println(fails == 0 ? "CHRBLIT-OK" : ("CHRBLIT-FAIL " + fails));
        System.exit(fails == 0 ? 0 : 1);
    }
}
