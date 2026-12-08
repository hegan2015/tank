package ui;

import java.awt.image.BufferedImage;
import java.io.PrintWriter;
import java.io.FileWriter;

/**
 * 导出 Java 侧 CHR 解码得到的**色号点阵**（0=透明/通用色，1..3=子调色板色号），
 * 供与一份完全独立的 python 参考实现逐像素比对。
 *
 * <p>为什么比色号而不是 RGB：色号只由 CHR 字节与图块索引换算决定，与 NES→RGB
 * 主表无关。而「索引换算」正是本项唯一有风险的部分（8×16 精灵索引 bit0 选
 * pattern table、Draw_WholeSpr 的四块排布）。主表另有 mario 的既有验证兜底。
 *
 * <p>用法：java -Dtank.home=&lt;仓库根&gt; -cp ... ui.ChrDump &lt;out.txt&gt;
 * 每行：{@code KEY x y CODE}
 */
public final class ChrDump {

    private ChrDump() { }

    static final int[][] SP = NesPalette.spritePalette();
    /** 背景表：HUD 字形用，与精灵表同名组号色值不同，反查不可混用。 */
    static final int[][] LV = NesPalette.levelPalette();

    /**
     * 像素 → 子调色板色号。透明（色号 0 被跳过）与真正的 0 是同一含义，故都记 0。
     *
     * <p>反查必须用**该通路自己那张贴图**：HUD 字形走背景表 LevelPalette，
     * 若拿精灵表反查，同一个 NES 索引解出的 RGB 不同，会把每个像素都判成串色。
     */
    static int code(BufferedImage img, int x, int y, int group, int[][] palette) {
        int argb = img.getRGB(x, y);
        if ((argb >>> 24) == 0) return 0;
        int rgb = argb & 0xFFFFFF;
        for (int c = 1; c < 4; c++) {
            if ((NesPalette.rgb(palette[group][c]) & 0xFFFFFF) == rgb) return c;
        }
        return -1;   // 串色：该像素不在指定子调色板内
    }

    static int code(BufferedImage img, int x, int y, int group) {
        return code(img, x, y, group, SP);
    }

    static void dump(PrintWriter pw, String key, BufferedImage img, int group) {
        dump(pw, key, img, group, SP);
    }

    static void dump(PrintWriter pw, String key, BufferedImage img, int group,
                     int[][] palette) {
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                pw.println(key + " " + x + " " + y + " " + code(img, x, y, group, palette));
            }
        }
    }

    public static void main(String[] a) throws Exception {
        if (a.length < 1) throw new IllegalArgumentException("需要输出路径");
        RomArt art = new RomArt(RomAssets.chr());
        if (!art.chr().isLoaded()) {
            System.err.println("CHR 未加载：用 -Dtank.home=<仓库根> 或 -Dtank.rom=<路径>");
            System.exit(2);
        }
        int bad = 0;
        try (PrintWriter pw = new PrintWriter(new FileWriter(new java.io.File(a[0])))) {
            // 坦克：玩家基址 $00（组 0）、四兵种基址（组 2），四方向 × 履带两帧
            for (int d = 0; d < 4; d++) {
                for (int tr = 0; tr <= 4; tr += 4) {
                    bad += check(pw, "tankP0_d" + d + "_t" + tr,
                            art.tankSprite(0, d, tr, 0), 0);
                }
            }
            for (int e = 0; e < 4; e++) {
                for (int d = 0; d < 4; d++) {
                    bad += check(pw, "enemy" + e + "_d" + d,
                            art.tankSprite(RomArt.ENEMY_TANK_BASE[e], d, 0, 2), 2);
                }
            }
            // 子弹四方向（8×16，组 2）
            for (int d = 0; d < 4; d++) {
                bad += check(pw, "bullet" + d, art.bulletSprite(d), 2);
            }
            // 道具六种（组 2）、复活四帧（组 3）、爆炸三帧（组 3）、力场两帧（组 2）
            for (int n = 0; n < 6; n++) {
                bad += check(pw, "bonus" + n, art.bonusSprite(n), 2);
            }
            // HUD 字形（背景表 PT1，组 3）：证明 tile 号 == ASCII 的通路可复现
            for (String g : new String[] {"0", "1", "2", "3", "4", "5", "6", "7", "8", "9",
                                          "H", "I", "S", "C", "O", "R", "E", "P", "L", "A", "Y"}) {
                bad += check(pw, "glyph_" + g, art.glyph(g.charAt(0)), 3, LV);
            }
            bad += check(pw, "reinforce", art.reinforceIcon(), 3, LV);
            for (int f = 0; f < 4; f++) {
                bad += check(pw, "respawn" + f, art.respawnSprite(f), 3);
            }
            for (int f = 0; f < 3; f++) {
                bad += check(pw, "boom" + f, art.explosionSprite(f), 3);
            }
            for (int f = 0; f < 2; f++) {
                bad += check(pw, "shield" + f, art.shieldSprite(f * 2), 2);
            }
            // 32×32 大爆炸基址 $D1 起四颗（组 3）
            for (int k = 0; k < 4; k++) {
                bad += check(pw, "bigboom" + k,
                        art.sprite16(0xD1 + k * 4, 3, NesPalette.spritePalette()), 3);
            }
        }
        System.out.println("已导出 " + a[0] + "；串色像素 " + bad + " 个");
        System.exit(bad == 0 ? 0 : 1);
    }

    static int check(PrintWriter pw, String key, BufferedImage img, int group) {
        return check(pw, key, img, group, SP);
    }

    static int check(PrintWriter pw, String key, BufferedImage img, int group,
                     int[][] palette) {
        dump(pw, key, img, group, palette);
        int bad = 0;
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                if (code(img, x, y, group, palette) < 0) bad++;
            }
        }
        return bad;
    }
}
