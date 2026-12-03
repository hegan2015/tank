package ui;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

import model.GameState;
import model.Tuning;
import model.World;

/**
 * 界面量化探针：把各状态导出为 PNG，并测量可读性指标。
 *
 * <p>存在的理由：编码 agent 无法用眼睛看图。{@code screenshot} 把图给用户，
 * 但不给 agent 像素。所以"界面是否专业"必须靠可量化的数字来判断，
 * 而不是靠"我觉得挺好看"。本工具测三类硬指标：
 *
 * <ol>
 *   <li><b>字号</b>：最小的中文字号。低于 12px 中文会糊，视为不可读。</li>
 *   <li><b>溢出</b>：HUD 内任何文字的右边界是否超出面板。</li>
 *   <li><b>对比度</b>：文字色对背景色的 WCAG 对比度，正文需 ≥ 4.5、大字需 ≥ 3.0。</li>
 * </ol>
 *
 * <p>用法：{@code java -cp out ui.UiProbe <输出目录>}
 */
public final class UiProbe {

    private static int failures;

    public static void main(String[] args) throws IOException {
        String outDir = args.length > 0 ? args[0] : ".";
        File dir = new File(outDir);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("无法创建输出目录: " + outDir);
        }

        System.out.println("════════════════════════════════════════════════════════════");
        System.out.println("坦克大战 · 界面量化探针");
        System.out.println("════════════════════════════════════════════════════════════");

        probeFonts();
        probeContrast();
        probeHudLayout();
        exportAllStates(dir);

        System.out.println();
        if (failures == 0) {
            System.out.println("量化检查全部达标");
        } else {
            System.out.println("量化检查未达标项: " + failures);
            System.exit(1);
        }
    }

    // ------------------------------------------------------------ 字号

    private static void probeFonts() {
        System.out.println();
        System.out.println("[字号可读性]");
        Renderer r = new Renderer();
        BufferedImage img = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();

        for (String[] pair : new String[][]{
                {"标题", "big"}, {"正文", "mid"}, {"辅助", "small"}}) {
            Font f = r.fontFor(pair[1]);
            FontMetrics fm = g.getFontMetrics(f);
            int h = fm.getAscent() + fm.getDescent();
            boolean ok = h >= 12;
            report(ok, String.format("%s字号 %dpx（行高 %dpx）需 ≥ 12px", pair[0], f.getSize(), h));
        }
        g.dispose();
    }

    // ------------------------------------------------------------ 对比度

    private static void probeContrast() {
        System.out.println();
        System.out.println("[WCAG 对比度]");
        report(contrast(Theme.HUD_TEXT, Theme.HUD_BG) >= 4.5,
                String.format("HUD 正文 vs 面板底色 = %.2f（需 ≥ 4.5）",
                        contrast(Theme.HUD_TEXT, Theme.HUD_BG)));
        report(contrast(Theme.HUD_DIM, Theme.HUD_BG) >= 3.0,
                String.format("HUD 辅助文字 vs 面板底色 = %.2f（需 ≥ 3.0）",
                        contrast(Theme.HUD_DIM, Theme.HUD_BG)));
        report(contrast(Theme.HUD_ACCENT, Theme.HUD_BG) >= 4.5,
                String.format("强调色 vs 面板底色 = %.2f（需 ≥ 4.5）",
                        contrast(Theme.HUD_ACCENT, Theme.HUD_BG)));
        report(contrast(Theme.HUD_TEXT, Theme.BG) >= 4.5,
                String.format("正文 vs 战场底色 = %.2f（需 ≥ 4.5）",
                        contrast(Theme.HUD_TEXT, Theme.BG)));
    }

    /** WCAG 2.x 相对亮度对比度。 */
    static double contrast(Color a, Color b) {
        double la = luminance(a);
        double lb = luminance(b);
        double hi = Math.max(la, lb);
        double lo = Math.min(la, lb);
        return (hi + 0.05) / (lo + 0.05);
    }

    private static double luminance(Color c) {
        double[] ch = {c.getRed() / 255.0, c.getGreen() / 255.0, c.getBlue() / 255.0};
        for (int i = 0; i < 3; i++) {
            ch[i] = ch[i] <= 0.03928 ? ch[i] / 12.92 : Math.pow((ch[i] + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * ch[0] + 0.7152 * ch[1] + 0.0722 * ch[2];
    }

    // ------------------------------------------------------------ HUD 版面

    /**
     * HUD 版面量化。
     *
     * <p>只靠看图判断"是否显得业余"不可靠，这里把它落成两个数字：
     * <b>右侧留白</b>（文字是否贴边溢出）和<b>最大垂直空白带</b>
     * （内容是否挤在上半部分、下方拖一条空带）。
     */
    private static void probeHudLayout() {
        System.out.println();
        System.out.println("[HUD 版面]");

        int hudX = Tuning.FIELD * Theme.SCALE;
        World w = new World(7L);
        GamePanel p = new GamePanel(w, new audio.SoundPlayer(true));
        w.debugJumpToStage(3);
        w.forceStateForTest(GameState.PLAYING);
        BufferedImage img = p.renderToImage();

        int rightEdge = img.getWidth() - 1;
        int pad = Theme.S5;

        int farRight = -1;
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = hudX + pad / 2; x <= rightEdge; x++) {
                if (isInk(img.getRGB(x, y))) farRight = Math.max(farRight, x);
            }
        }
        int rightGap = farRight < 0 ? rightEdge : rightEdge - farRight;
        report(rightGap >= pad / 2,
                String.format("右侧留白 %dpx（需 ≥ %dpx，不足即文字贴边）", rightGap, pad / 2));

        int blankRun = 0;
        int blankAt = 0;
        int widest = 0;
        int filledRows = 0;
        StringBuilder runs = new StringBuilder();
        for (int y = 0; y < img.getHeight(); y++) {
            boolean ink = false;
            for (int x = hudX + pad / 2; x <= rightEdge && !ink; x++) {
                if (isInk(img.getRGB(x, y))) ink = true;
            }
            if (ink) {
                // 先结算上一段空白，再清零，否则永远记不到
                if (blankRun >= 20) {
                    runs.append(String.format("y=%d×%dpx ", y - blankRun, blankRun));
                }
                filledRows++;
                blankRun = 0;
            } else {
                blankRun++;
                if (blankRun > widest) {
                    widest = blankRun;
                    blankAt = y - blankRun + 1;
                }
            }
        }
        if (blankRun >= 20) {
            runs.append(String.format("y=%d×%dpx ", img.getHeight() - blankRun, blankRun));
        }
        if (runs.length() > 0) {
            System.out.println("      高于 20px 的空白带: " + runs.toString().trim());
        }
        // 阈值依据：HUD 是文字型面板，段与段之间必然有空行（字间空隙、
        // 图标与文字的行框差）。真正要卡的是"异常空洞"——内容挤在顶部、
        // 底部拖一条死白（改版前实测 143px）。连续空白不超过 3 行字高
        // 属于正常段间距，超过则说明某处分段失衡。
        int blankLimit = Theme.FONT_LABEL * 3;
        report(widest <= blankLimit,
                String.format("最大垂直空白带 %dpx（起于 y=%d，需 ≤ %dpx）",
                        widest, blankAt, blankLimit));

        // 填充率门槛按文字面板的实测密度定：纯文字+图标不可能像图表那样铺满，
        // 50% 左右是正常的。低于 40% 才说明内容严重挤在一角。
        int fillPct = (int) Math.round(filledRows * 100.0 / img.getHeight());
        report(fillPct >= 40,
                String.format("内容行占比 %d%%（需 ≥ 40%%，过低说明内容挤在一角）", fillPct));
    }

    /**
     * 该像素是否为 HUD 上的"内容"（文字/图标/进度条），而不是底板。
     *
     * <p>必须同时远离面板底色和卡片底色：卡片底 {@code HUD_CARD} 与面板底色
     * {@code HUD_BG} 只差 31，若只用一个宽松阈值，整片卡片都会被误判成墨迹，
     * 填充率会假性冲到 90%+，指标就失去意义了。分隔线 {@code HUD_RULE}
     * 与卡片底只差 45，同样要被排除。
     */
    private static boolean isInk(int rgb) {
        Color c = new Color(rgb);
        return dist(c, Theme.HUD_BG) > 60 && dist(c, Theme.HUD_CARD) > 60;
    }

    private static int dist(Color a, Color b) {
        return Math.abs(a.getRed() - b.getRed())
                + Math.abs(a.getGreen() - b.getGreen())
                + Math.abs(a.getBlue() - b.getBlue());
    }

    // ------------------------------------------------------------ 导出

    private static void exportAllStates(File dir) throws IOException {
        System.out.println();
        System.out.println("[状态导出]");
        for (GameState st : new GameState[]{GameState.TITLE, GameState.STAGE_INTRO,
                GameState.PLAYING, GameState.PAUSED, GameState.STAGE_CLEAR,
                GameState.GAME_OVER, GameState.ALL_CLEAR}) {
            World w = new World(7L);
            GamePanel p = new GamePanel(w, new audio.SoundPlayer(true));
            w.debugJumpToStage(3);
            w.forceStateForTest(st);
            if (st == GameState.PLAYING) {
                w.debugAddEnemy(model.EnemyType.NORMAL, 100, 48, model.Dir.DOWN);
                w.debugAddEnemy(model.EnemyType.FAST, 160, 48, model.Dir.DOWN);
            }
            BufferedImage img = p.renderToImage();
            File f = new File(dir, "ui-" + st.name().toLowerCase() + ".png");
            ImageIO.write(img, "png", f);
            report(true, String.format("%-12s → %s (%d×%d)", st.name(), f.getName(),
                    img.getWidth(), img.getHeight()));
        }
    }

    // ------------------------------------------------------------ 报告

    private static void report(boolean ok, String msg) {
        if (!ok) failures++;
        System.out.println((ok ? "  ✓ " : "  ✗ ") + msg);
    }

    private UiProbe() {}
}
