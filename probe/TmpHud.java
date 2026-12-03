import java.awt.image.BufferedImage;
import model.GameState;
import model.Tuning;
import model.World;
import ui.Renderer;
import ui.Theme;

/** 一次性探针：把 HUD 面板逐行分类（卡片底/面板底/有内容），还原版面结构。 */
public class TmpHud {
    public static void main(String[] a) {
        World w = new World(7L);
        Renderer r = new Renderer();
        w.debugJumpToStage(3);
        w.forceStateForTest(GameState.PLAYING);
        BufferedImage img = new BufferedImage(Tuning.FIELD * Theme.SCALE + Renderer.HUD_W * Theme.SCALE, Tuning.FIELD * Theme.SCALE, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g2 = img.createGraphics();
        r.paint(g2, w, false);
        g2.dispose();

        int hudX = Tuning.FIELD * Theme.SCALE;
        int mid = hudX + (img.getWidth() - hudX) / 2;
        int h = img.getHeight();

        String prev = null;
        int runStart = 0;
        for (int y = 0; y <= h; y++) {
            String kind = y == h ? "END" : classify(img.getRGB(mid, y));
            if (!kind.equals(prev)) {
                if (prev != null)System.out.printf("y=%3d..%3d (%2dpx)  %s%n", runStart, y - 1, y - runStart, prev);
                prev = kind;
                runStart = y;
            }
        }

        System.out.println();
        int ink = 0, blank = 0, run = 0, runAt = 0, widest = 0, widestAt = 0;
        StringBuilder runs = new StringBuilder();
        for (int y = 0; y < h; y++) {
            boolean has = false;
            for (int x = hudX + Theme.S5 / 2; x < img.getWidth(); x++) {
                if (hasInk(img.getRGB(x, y))) { has = true; break; }
            }
            if (has) { ink++; run = 0; }
            else {
                blank++;
                run++;
                if (run > widest) { widest = run; widestAt = y - run + 1; }
            }
        }
        int r2 = 0, s2 = 0;
        for (int y = 0; y < h; y++) {
            boolean has = false;
            for (int x = hudX + Theme.S5 / 2; x < img.getWidth(); x++) {
                if (hasInk(img.getRGB(x, y))) { has = true; break; }
            }
            if (!has) {
                r2++;
            } else {
                if (r2 >= 20) runs.append(String.format("y=%d×%dpx ", y - r2, r2));
                r2 = 0;
            }
        }
        if (r2 >= 20) runs.append(String.format("y=%d×%dpx ", h - r2, r2));
        System.out.printf("有内容行 %d / 空白行 %d，最大空白带 %dpx（起于 y=%d）%n", ink, blank, widest, widestAt);
        System.out.println("高于 20px 的空白带: " + runs.toString().trim());
    }

    private static String classify(int rgb) {
        if (rgb == Theme.HUD_CARD.getRGB()) return "HUD_CARD";
        if (rgb == Theme.HUD_BG.getRGB()) return "HUD_BG";
        return "other";
    }

    private static boolean hasInk(int rgb) {
        return rgb != Theme.HUD_CARD.getRGB() && rgb != Theme.HUD_BG.getRGB();
    }
}
