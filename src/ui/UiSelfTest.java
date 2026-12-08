package ui;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

import javax.swing.ActionMap;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.KeyStroke;

import model.Asserts;
import model.Dir;
import model.EnemyType;
import model.GameState;
import model.Grid;
import model.PowerUpType;
import model.TileType;
import model.Tuning;
import model.World;
import audio.SoundSynth;

/**
 * UI 与音效的无头自测。
 *
 * <p>不弹窗：把画面画到 {@link BufferedImage} 上逐像素断言。这样 CI/容器里
 * 也能验证「砖是砖色、水是水色、草地盖住坦克」这类渲染规则，
 * 而不是靠人眼看截图。
 */
public final class UiSelfTest {

    private UiSelfTest() {}

    /**
     * 可执行入口。无头模式下也能跑：所有绘制都落到 BufferedImage，
     * 不创建任何窗口。
     */
    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "true");
        System.out.println("═".repeat(60));
        System.out.println("坦克大战 · UI / 音效自测（无头）");
        System.out.println("═".repeat(60));

        Asserts a = new Asserts();
        run(a);
        System.exit(a.report());
    }

    /** 取图像上某点的颜色。坐标为战场像素坐标（未含 HUD）。 */
    private static Color at(BufferedImage img, int x, int y) {
        return new Color(img.getRGB(x, y));
    }

    /** 大格 (tx,ty) 的中心像素坐标。 */
    private static int txCenter(int tx) { return tx * Tuning.TILE * Theme.SCALE + Tuning.TILE * Theme.SCALE / 2; }
    private static int tyCenter(int ty) { return ty * Tuning.TILE * Theme.SCALE + Tuning.TILE * Theme.SCALE / 2; }

    private static boolean near(Color a, Color b, int tol) {
        return Math.abs(a.getRed() - b.getRed()) <= tol
            && Math.abs(a.getGreen() - b.getGreen()) <= tol
            && Math.abs(a.getBlue() - b.getBlue()) <= tol;
    }

    /** 落在整个配色族里任意一色即可：砖/钢都有暗底与亮面，单点采样不该钉死某个具体色值。 */
    private static boolean nearAny(Color c, int tol, Color... palette) {
        for (Color p : palette) if (near(c, p, tol)) return true;
        return false;
    }

    /**
     * 某矩形区域内的颜色直方图（键 = 0xRRGGBB，值 = 像素数）。
     *
     * <p>点阵图块有一半像素是「让背景」的槽 0，单点采样会随机落空；判造型
     * 必须看整区域的色集合。
     */
    private static java.util.Map<Integer, Integer> regionColors(BufferedImage img,
                                                                int x, int y, int size) {
        java.util.Map<Integer, Integer> h = new java.util.LinkedHashMap<>();
        int x1 = Math.min(img.getWidth(), x + size);
        int y1 = Math.min(img.getHeight(), y + size);
        for (int yy = Math.max(0, y); yy < y1; yy++) {
            for (int xx = Math.max(0, x); xx < x1; xx++) {
                h.merge(img.getRGB(xx, yy) & 0xFFFFFF, 1, Integer::sum);
            }
        }
        return h;
    }

    /** 直方图里是否存在与 c 足够接近的色（且该色确有像素）。 */
    private static boolean hasNear(java.util.Map<Integer, Integer> hist, Color c, int tol) {
        for (java.util.Map.Entry<Integer, Integer> e : hist.entrySet()) {
            if (e.getValue() > 0 && near(new Color(e.getKey()), c, tol)) return true;
        }
        return false;
    }

    /**
     * 按 {@link RomArt#eagleTiles} 给的顺序把 2×2 个 8×8 图块拼成 16×16。
     *
     * <p>刻意在测试里**独立重拼**一遍，而不是读 Renderer 画出来的图：拼对没拼对
     * 要能被单独证出来，否则拼装与渲染两处一起写错就互相掩盖。
     */
    private static int[][] eagleGrid(RomArt art, boolean destroyed, int[][] pal) {
        int[] t = RomArt.eagleTiles(destroyed);
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(NesPalette.rgb(NesPalette.UNIVERSAL_BG)));
        g.fillRect(0, 0, 16, 16);
        g.drawImage(art.tile(t[0], 0, pal, false), 0, 0, null);
        g.drawImage(art.tile(t[1], 0, pal, false), 8, 0, null);
        g.drawImage(art.tile(t[2], 0, pal, false), 0, 8, null);
        g.drawImage(art.tile(t[3], 0, pal, false), 8, 8, null);
        g.dispose();
        int[][] g2 = new int[16][16];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) g2[y][x] = img.getRGB(x, y) & 0xFFFFFF;
        }
        return g2;
    }

    /** 两块 8×8 是否逐像素同色（用左上角坐标定位）。 */
    private static boolean rowEq(int[][] grid, int ay, int ax, int by, int bx) {
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                if (grid[ay + y][ax + x] != grid[by + y][bx + x]) return false;
            }
        }
        return true;
    }

    /** 16×16 数组的颜色直方图。 */
    private static java.util.Map<Integer, Integer> histOf(int[][] grid) {
        java.util.Map<Integer, Integer> h = new java.util.LinkedHashMap<>();
        for (int[] row : grid) {
            for (int px : row) h.merge(px, 1, Integer::sum);
        }
        return h;
    }

    public static void run(Asserts a) {
        renderTests(a);
        layoutTests(a);
        soundTests(a);
        loopTests(a);
        keyBindingTests(a);
        fireDebounceTests(a);
        titleMenuTests(a);
        languageTests(a);
    }

    // ================================================================ 渲染

    private static void renderTests(Asserts a) {
        a.group("U1 渲染尺寸与底色");

        World w = new World(42L);
        w.debugJumpToStage(1);
        GamePanel panel = new GamePanel(w, null);
        BufferedImage img = panel.renderToImage();

        Renderer r = panel.renderer();
        a.eqInt("画布宽 = 战场 + HUD",
                Tuning.FIELD * Theme.SCALE + Renderer.HUD_W * Theme.SCALE, img.getWidth());
        a.eqInt("画布高 = 战场", Tuning.FIELD * Theme.SCALE, img.getHeight());
        a.eqInt("战场区宽", Tuning.FIELD * Theme.SCALE, (int) r.fieldRect().getWidth());

        a.group("U2 地形配色");

        // 第 1 关 tile(1,2) 是整块砖（关卡数据 "Bf"）。取行 2 而不是行 1：
        // 战场顶部两行（0..127px）有内阴影渐变，会把底色压暗，干扰像素判色。
        Color brick = at(img, txCenter(1), tyCenter(2));
        a.isTrue("砖墙用暖橙红 (实际 " + hex(brick) + ")",
                nearAny(brick, 90, Theme.BRICK, Theme.BRICK_LIGHT, Theme.BRICK_DARK));

        /*
         * 基地（老鹰）。三条理由决定了不能用单点采样、也不能钉死某个 rgb：
         * 1) 鹰徽是 8×8 点阵，近半像素是「让背景」的槽 0，单点会随机落空；
         * 2) 两条通路造型本就不同：无 ROM 是矢量金色老鹰，有 ROM 是原版
         *    黑/灰/暗红鹰徽（LevelPalette 组 0 = $0F/$17/$06/$00，图块
         *    bc.asm:3146-3147，调色板依据 bc.asm:2113-2114 "HQ uses zero palette"）。
         *    金色是矢量版自造造型，**不是** ROM 色，拿它当唯一正解会误伤 CHR 通路；
         * 3) 必须用 PLAYING 态渲染：debugJumpToStage 之后是 STAGE_INTRO，
         *    overlay 把整屏压暗 62%，任何颜色判据都会失真。
         */
        a.group("U2b 基地（老鹰）配色");
        World wb = new World(42L);
        wb.debugJumpToStage(1);
        wb.forceStateForTest(GameState.PLAYING);
        BufferedImage imgb = new GamePanel(wb, null).renderToImage();
        java.util.Map<Integer, Integer> baseHist = regionColors(imgb,
                Grid.BASE_TX * Tuning.TILE * Theme.SCALE,
                Grid.BASE_TY * Tuning.TILE * Theme.SCALE,
                Tuning.BASE_TILES * Tuning.TILE * Theme.SCALE);
        int basePix = Tuning.BASE_TILES * Tuning.TILE * Theme.SCALE;
        basePix *= basePix;
        int baseInk = 0;
        boolean vectorGold = false;
        boolean romEagle = false;
        for (java.util.Map.Entry<Integer, Integer> e : baseHist.entrySet()) {
            Color c = new Color(e.getKey());
            if (Math.abs(c.getRed() - Theme.BG.getRed()) > 40
                    || Math.abs(c.getGreen() - Theme.BG.getGreen()) > 40
                    || Math.abs(c.getBlue() - Theme.BG.getBlue()) > 40) {
                baseInk += e.getValue();
            }
            if (near(c, Theme.BASE_BODY, 40) || near(c, Theme.BASE_WING, 40)) vectorGold = true;
        }
        // ROM 通路 = 组 0 的灰（$00）与暗红（$06）同时在场。
        // 只认灰不行：灰可能是别的东西，暗红才是这枚鹰徽的指纹色。
        romEagle = hasNear(baseHist, new Color(NesPalette.rgb(0x00)), 24)
                && hasNear(baseHist, new Color(NesPalette.rgb(0x06)), 24);
        a.isTrue("基地区域画出了实体（非底色像素 " + baseInk + "/" + basePix + "）",
                baseInk > basePix / 8);
        a.isTrue("基地符合其通路造型（矢量金色=" + vectorGold + " / ROM 鹰徽=" + romEagle + "）",
                vectorGold || romEagle);

        /*
         * U2c：鹰徽**拼装**正确性。截图对目在这套无头环境里不可靠（回传的图是纯黑），
         * 所以改用徽记自身必然满足、拼错一定不满足的几何判据：
         *  · 原版老鹰左右严格镜像 → 16×16 里 x 与 15-x 必须同色；
         *  · 左右两块内容不同 → TL≠TR、BL≠BR，否则 tile 表写错；
         *  · 上下两排内容不同 → TL≠BL，否则顺序写反；
         *  · 完好与废墟是两套图块（bc.asm:3146-3149）→ 差异像素必须显著。
         * 只在有 CHR 时断言：无 ROM 走矢量通路，本来就没有图块可拼。
         */
        if (RomAssets.available()) {
            a.group("U2c 鹰徽图块拼装（几何硬判据）");
            RomArt ea = new RomArt(RomAssets.chr());
            int[][] epal = NesPalette.levelPalette();
            int[][] alive = eagleGrid(ea, false, epal);
            int[][] ruin = eagleGrid(ea, true, epal);

            int mirrorBad = 0;
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 8; x++) {
                    if (alive[y][x] != alive[y][15 - x]) mirrorBad++;
                }
            }
            a.isTrue("完好鹰徽左右镜像（失配 " + mirrorBad + "/128）", mirrorBad <= 4);

            a.isTrue("TL≠TR（左右两块内容不同）", !rowEq(alive, 0, 0, 0, 8));
            a.isTrue("BL≠BR（左右两块内容不同）", !rowEq(alive, 8, 0, 8, 8));
            a.isTrue("TL≠BL（上下两块内容不同）", !rowEq(alive, 0, 0, 8, 0));

            int changed = 0;
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    if (alive[y][x] != ruin[y][x]) changed++;
                }
            }
            a.isTrue("废墟与完好是两套图块（差异 " + changed + " 像素）", changed > 40);

            /*
             * 钉住"原版基地是银灰带暗红"这个实测结论。它同时是三道保险：
             *  · 图块号写错 → 出现的色集合会变；
             *  · 子调色板误用组 1/2/3 → 会冒出 $3C/$29/$00 之类的亮色；
             *  · NES 主表被改坏（历史上曾自造出 $0F=紫色，整屏发紫）→ 灰值会变。
             * 灰 = NES $00 = #666666，暗红 = NES $06 = #6C0600，均已在 U12 单独验过。
             */
            java.util.Set<Integer> eagleInk = new java.util.TreeSet<>();
            for (int[] row : alive) {
                for (int px : row) eagleInk.add(px);
            }
            int grey = NesPalette.rgb(0x00) & 0xFFFFFF;
            int darkRed = NesPalette.rgb(0x06) & 0xFFFFFF;
            a.isTrue("鹰徽用色限于组 0 的灰与暗红（实测色集 " + eagleInk.size() + " 色）",
                    eagleInk.size() == 3
                            && eagleInk.contains(grey) && eagleInk.contains(darkRed));
            a.isTrue("鹰徽灰色即 NES $00=#666666 (实际 "
                    + String.format("#%06X", grey) + ")", grey == 0x666666);

            // 拼出来的必须真在游戏里出现：整局渲一次，基地区域应与 CHR 拼装一致
            java.util.Map<Integer, Integer> aliveHist = histOf(alive);
            int match = 0, total = 0;
            for (java.util.Map.Entry<Integer, Integer> e : aliveHist.entrySet()) {
                total += e.getValue();
                if (baseHist.containsKey(e.getKey())) match += e.getValue();
            }
            a.isTrue("战场基地区域确实画的是这套鹰徽（同色像素 " + match + "/" + total + "）",
                    match * 10 >= total * 9);
        }

        // 第 4 关 tile(0,5) 是整格水（关卡数据 "Wf"）
        World w4 = new World(7L);
        w4.debugJumpToStage(4);
        BufferedImage img4 = new GamePanel(w4, null).renderToImage();
        Color water = at(img4, txCenter(0), tyCenter(5));
        a.isTrue("第4关 tile(0,5) 是水色 (实际 " + hex(water) + ")",
                nearAny(water, 70, Theme.WATER_A, Theme.WATER_B));

        // 第 2 关 tile(10,2) 是整格钢（关卡数据 "Sf"）
        World w2 = new World(8L);
        w2.debugJumpToStage(2);
        BufferedImage img2 = new GamePanel(w2, null).renderToImage();
        Color steel = at(img2, txCenter(10), tyCenter(2));
        a.isTrue("第2关 tile(10,2) 是钢色 (实际 " + hex(steel) + ")",
                nearAny(steel, 80, Theme.STEEL, Theme.STEEL_LIGHT, Theme.STEEL_DARK));

        // 砖被打掉 1 个 cell 后，这个 8px 角必须露出战场底色：
        // 模型层的缺口若在渲染上不可见，玩家会觉得"打不动"，白改。
        a.group("U2b 砖墙缺口在像素上可见");
        {
            World wg = new World(12L);
            wg.debugJumpToStage(1);
            // 第 1 关 tile(1,2) 是整块砖，对应 cell 列 2..3、行 4..5。
            // 手工削掉右上角 cell(3,4)，其余 3 格保持。
            a.isTrue("前置：tile(1,2) 是砖", wg.grid().at(2, 4) == model.TileType.BRICK);
            wg.grid().set(3, 4, model.TileType.EMPTY);
            BufferedImage imgGap = new GamePanel(wg, null).renderToImage();
            int cellPx = Tuning.CELL * Theme.SCALE;
            // 缺口格中心 vs 相邻存活格中心
            Color hole = at(imgGap, 3 * cellPx + cellPx / 2, 4 * cellPx + cellPx / 2);
            Color kept = at(imgGap, 2 * cellPx + cellPx / 2, 5 * cellPx + cellPx / 2);
            a.isTrue("缺口格露出底色 (实际 " + hex(hole) + ")", near(hole, Theme.BG, 24));
            a.isTrue("相邻格仍是砖色 (实际 " + hex(kept) + ")",
                    nearAny(kept, 90, Theme.BRICK, Theme.BRICK_LIGHT, Theme.BRICK_DARK));
        }

        a.group("U3 坦克与子弹");

        World w3 = new World(9L);
        w3.debugJumpToStage(1);
        // 清掉敌人，避免干扰判断
        for (model.Tank t : w3.tanks()) {
            if (!t.isPlayer) t.alive = false;
        }
        w3.player().invulnTimer = 0;
        GamePanel p3 = new GamePanel(w3, null);
        BufferedImage img3 = p3.renderToImage();

        model.Tank pl = w3.player();
        int px = (int) (pl.x * Theme.SCALE) + Tuning.TANK_SIZE * Theme.SCALE / 2;
        int py = (int) (pl.y * Theme.SCALE) + Tuning.TANK_SIZE * Theme.SCALE / 2;
        Color tankPx = at(img3, px, py);
        a.isTrue("玩家坦克中心不是背景色 (实际 " + hex(tankPx) + ")",
                !near(tankPx, Theme.BG, 12));

        // 坦克绘制矩形必须落在战场内
        List<java.awt.geom.Rectangle2D> rects = p3.renderer().tankRects(w3);
        boolean inside = rects.stream().allMatch(rr ->
                rr.getMinX() >= 0 && rr.getMinY() >= 0
             && rr.getMaxX() <= Tuning.FIELD * Theme.SCALE
             && rr.getMaxY() <= Tuning.FIELD * Theme.SCALE);
        a.isTrue("坦克绘制矩形不越界 (" + rects.size() + " 辆)", inside);

        a.group("U4 草地遮挡坦克（需求 C5）");

        World w5 = new World(11L);
        w5.debugJumpToStage(2);
        for (model.Tank t : w5.tanks()) if (!t.isPlayer) t.alive = false;
        w5.player().invulnTimer = 0;
        // 把玩家挪到草地格上：第 2 关 tile(5,6) 是整块草（关卡数据 "Gf"），
        // 对应 cell 列 10..11、行 12..13；采样点取 cell(10,12) 的格心。
        w5.player().x = 5 * Tuning.TILE;
        w5.player().y = 6 * Tuning.TILE;
        byte grassCell = w5.grid().at(10, 12);
        a.eqInt("目标是草地 cell", TileType.GRASS, grassCell);

        BufferedImage img5 = new GamePanel(w5, null).renderToImage();
        int cell5 = Tuning.CELL * Theme.SCALE;
        Color overTank = at(img5, 10 * cell5 + cell5 / 2, 12 * cell5 + cell5 / 2);
        a.isTrue("草地画在坦克之上 (实际 " + hex(overTank) + ")",
                near(overTank, Theme.GRASS, 40));

        a.group("U5 各状态遮罩");
        for (GameState st : GameState.values()) {
            w.resetToTitle();
            switch (st) {
                case STAGE_INTRO -> { w.startNewGame(); }
                case PLAYING -> w.debugJumpToStage(1);
                case PAUSED -> { w.debugJumpToStage(1); w.step(pauseInput()); }
                case STAGE_CLEAR -> { w.debugJumpToStage(1); w.forceStateForTest(GameState.STAGE_CLEAR); }
                case GAME_OVER -> { w.debugJumpToStage(1); w.forceStateForTest(GameState.GAME_OVER); }
                case ALL_CLEAR -> { w.debugJumpToStage(1); w.forceStateForTest(GameState.ALL_CLEAR); }
                default -> { }
            }
            if (w.state() != st && w.state() != GameState.STAGE_INTRO) continue;
            BufferedImage im = new GamePanel(w, null).renderToImage();
            boolean drawn = im.getWidth() > 0;
            a.isTrue("状态 " + st + " 可渲染", drawn);
        }
    }

    private static model.Input pauseInput() {
        model.Input in = new model.Input();
        in.pausePressed = true;
        return in;
    }

    // ================================================================ 布局

    private static void layoutTests(Asserts a) {
        a.group("U6 窗口尺寸");

        Renderer r = new Renderer();
        a.eqInt("首选宽", Tuning.FIELD * Theme.SCALE + Renderer.HUD_W * Theme.SCALE,
                r.preferredSize().width);
        a.eqInt("首选高", Tuning.FIELD * Theme.SCALE, r.preferredSize().height);
        a.eqInt("战场为正方形", r.fieldSize().width, r.fieldSize().height);

        a.group("U7 HUD 绘制");

        World w = new World(13L);
        w.debugJumpToStage(3);
        BufferedImage img = new GamePanel(w, null).renderToImage();
        int hudX = Tuning.FIELD * Theme.SCALE + 4;
        Color hudPx = at(img, hudX, 10);
        a.isTrue("HUD 区域有底色 (实际 " + hex(hudPx) + ")", near(hudPx, Theme.HUD_BG, 40));

        a.group("U8 字体可用");

        a.isTrue("HUD 字体已解析", r.fontMid() != null);

        hudTypographyTests(a);
    }

    // ================================================================ HUD 排版

    /**
     * U8b：HUD 文字不能"看起来挤"。
     *
     * <p>这条测试来自一个真实缺陷：操作提示原来把「键位」和「动作」排成上下两行，
     * 两行基线只隔 15px，而 15px 字号需要 {@code ascent+descent}=18px 才不相碰，
     * 于是文字实际上下重叠 3px——肉眼就是"右边文字栏有点挤"。
     *
     * <p>关键在于<b>用字体度量算</b>，不是凭观感调大间距：只要行距小于字高，
     * 无论怎么加 padding 都会相碰。这里同时卡横向不溢出、纵向不重叠两个方向。
     */
    private static void hudTypographyTests(Asserts a) {
        a.group("U8b HUD 行距不重叠、横向不溢出");

        BufferedImage probe = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        Graphics2D pg = probe.createGraphics();
        try {
            Renderer r = new Renderer();
            FontMetrics fm = pg.getFontMetrics(r.fontFor("label"));
            int need = fm.getAscent() + fm.getDescent();
            int innerW = Renderer.HUD_W * Theme.SCALE - Theme.S5 * 2;

            // 行距常量与 Renderer 内部保持一致
            int hintStep = Theme.px(18);
            int itemLine = Theme.px(16);

            a.isTrue(String.format("操作行距 %dpx ≥ 字高 %dpx（否则文字相碰）", hintStep, need),
                    hintStep >= need);
            a.isTrue(String.format("道具行距 %dpx ≥ 字高 %dpx", itemLine, need),
                    itemLine >= need);

            // 键位列 + 动作列必须整体落在可用宽度内，留 0 余量都算溢出风险
            int keyColW = 0;
            for (String[] h : Renderer.HINTS) keyColW = Math.max(keyColW, fm.stringWidth(h[0]));
            keyColW += Theme.S3;

            int widest = 0;
            for (String[] h : Renderer.HINTS) {
                widest = Math.max(widest, keyColW + fm.stringWidth(h[1]));
            }
            a.isTrue(String.format("操作提示最右边界 %dpx ≤ 可用宽 %dpx", widest, innerW),
                    widest <= innerW);

            // 提示项数量与内容健全性：写了 F4 就必须真能看见
            a.eqInt("HUD 操作提示共 5 组", 5, Renderer.HINTS.length);
            boolean hasF4 = false;
            for (String[] h : Renderer.HINTS) {
                if (h[0].contains("F4") && h[1].contains("设置")) hasF4 = true;
            }
            a.isTrue("HUD 提示里标了 F4 设置", hasF4);
        } finally {
            pg.dispose();
        }

        hudPixelTests(a);
    }

    /**
     * U8c：像素级兜底——把 HUD 真渲染出来，逐行扫描文字墨迹。
     *
     * <p>U8b 用字体度量算行距，只证明"常量算得对"。真正出问题的是绘制时用了
     * 别的基线：分数块原来是 {@code by-S5-S4 / by-S4 / by}，三行全由间距常量
     * 拼成，度量算得再准也拦不住，实测「分数」与大分数重叠 7px、与「最高」
     * 重叠 8px、「最高」还越出面板底 4px。这里直接从渲染像素反查每一行文字的
     * 真实位置，重叠、越界、两张卡片粘连都跑不掉。
     */
    private static void hudPixelTests(Asserts a) {
        a.group("U8c HUD 像素级：无行重叠、无越界、卡片不粘连");

        Renderer r = new Renderer();
        Dimension pref = r.preferredSize();
        int W = pref.width, H = pref.height;
        int x0 = r.fieldSize().width;

        String[] names = {"常规", "道具两行", "调试条"};
        for (int i = 0; i < names.length; i++) {
            World w = new World(7L);
            if (i == 1) {
                // 冻结+护墙同时在场：道具块两行，是内容最高的极端情况
                w.applyPowerUp(PowerUpType.CLOCK);
                w.applyPowerUp(PowerUpType.SHOVEL);
            }
            BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            try {
                r.paint(g, w, i == 2);
            } finally {
                g.dispose();
            }

            List<int[]> bands = inkBands(img, x0, W, H);
            int minGap = Integer.MAX_VALUE;
            int maxBand = 0;
            for (int k = 0; k < bands.size(); k++) {
                int h = bands.get(k)[1] - bands.get(k)[0] + 1;
                if (h >= 8) maxBand = Math.max(maxBand, h);   // 进度条碎带不算
            }
            for (int k = 1; k < bands.size(); k++) {
                int prevH = bands.get(k - 1)[1] - bands.get(k - 1)[0] + 1;
                int curH = bands.get(k)[1] - bands.get(k)[0] + 1;
                if (prevH < 8 || curH < 8) continue;   // 进度条网格的碎带不是文字
                minGap = Math.min(minGap, bands.get(k)[0] - bands.get(k - 1)[1] - 1);
            }
            a.isTrue(names[i] + "：文字行最小行距 " + minGap + "px ≥ 0（无重叠）", minGap >= 0);

            // 行重叠在像素上会"粘成一整条"，负间隔反而看不见，所以必须卡单带高度：
            // 单行文字最高就是大分数字号 24px，超过 30px 说明两行叠在了一起。
            a.isTrue(names[i] + "：单条墨迹带最高 " + maxBand + "px ≤ 30（未粘连多行）",
                    maxBand <= 30);

            int lowest = bands.isEmpty() ? 0 : bands.get(bands.size() - 1)[1];
            a.isTrue(names[i] + "：最低墨迹 y=" + lowest + " 未越出面板底 " + (H - 1),
                    lowest <= H - 1);

            int gap = cardGap(img, x0, H);
            a.isTrue(names[i] + "：状态卡与分数卡间隙 " + gap + "px ≥ 4（不粘连）", gap >= 4);
        }

        hudGlyphChannelTests(a);
    }

    /**
     * U8d：HUD 的 ASCII 串是否**真的**走了 CHR 字形通路。
     *
     * <p>U8c 只保证「没排版事故」，矢量回退同样能过，所以它证明不了接线成功。
     * {@code RomArt.glyph()} 一旦被 Renderer 漏调用，画面看起来完全正常却仍是
     * 手绘字形——这个缺陷只能靠像素颜色来钉：CHR 字形是 NES 组 3 的 c3，
     * 实测恒为纯白 #FFFFFF，而矢量用的 {@code Theme.HUD_TEXT} 是 #E8EDF3，
     * 两者在 24bit 上精确可分。
     *
     * <p>只在有 CHR 时断言：无 ROM 走矢量通路，本来就没有图块可画。
     */
    private static void hudGlyphChannelTests(Asserts a) {
        if (!RomAssets.available()) {
            return;
        }
        a.group("U8d HUD 字形通路：ASCII 串确实画的是 CHR 图块");

        World w = new World(7L);
        w.debugJumpToStage(12);              // 两位数关卡号，顺带压到最宽的一档
        Renderer r = new Renderer();
        Dimension pref = r.preferredSize();
        BufferedImage img = new BufferedImage(pref.width, pref.height,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            r.paint(g, w, true);             // 带调试串，连 "60 fps" 一起覆盖
        } finally {
            g.dispose();
        }
        int x0 = r.fieldSize().width;

        int chrWhite = 0, vecWhite = 0;
        int rightmost = 0;
        for (int y = 0; y < pref.height; y++) {
            for (int x = x0; x < pref.width; x++) {
                int rgb = img.getRGB(x, y) & 0xFFFFFF;
                if (rgb == 0xFFFFFF) {
                    chrWhite++;
                    rightmost = Math.max(rightmost, x - x0);
                } else if (rgb == (Theme.HUD_TEXT.getRGB() & 0xFFFFFF)) {
                    vecWhite++;
                }
            }
        }
        a.isTrue("HUD 里出现 CHR 字形像素（实测 " + chrWhite + " 个纯白）", chrWhite > 200);
        a.isTrue("ASCII 串没有残留矢量字形（实测 " + vecWhite + " 个 #E8EDF3）",
                vecWhite == 0);

        /*
         * 宽度闸门：drawAscii 在串会越过面板右内边时整串回退矢量，
         * 所以 CHR 像素的最右列必须落在 innerW 之内。上面 vecWhite==0 已经
         * 保证没有回退发生，这条再把「没画到窗外」单独钉住。
         */
        int innerRight = Renderer.HUD_W * Theme.SCALE - Theme.S5;
        a.isTrue("最右 CHR 字形列 " + rightmost + " ≤ 面板右内边 " + innerRight,
                rightmost <= innerRight);

        // 网格必须是 8 的整数倍，否则 NES 图块会被非整数倍放大切行。
        RomArt art = new RomArt(RomAssets.chr());
        a.eqInt("字形图块是原生 8×8", 8, art.glyph('0').getWidth());
        a.eqInt("剩余敌人图标按 asm 拼成 16×8", 16, art.reinforceIcon().getWidth());
        a.eqInt("剩余敌人图标高", 8, art.reinforceIcon().getHeight());

        /*
         * 小写必须折成大写取块：tile 号等于 ASCII 只对 $20..$5F 成立，
         * $60..$6F 全是 HUD 图形块（$61 实测全空、$6A/$6E 是坦克图标、
         * $6B 横杠、$6C/$6D 关卡旗标）。不折的话 "fps" 会画成三面旗子——
         * 而画面依然"有东西"，肉眼扫一眼很容易放过，所以在这里钉死。
         */
        a.eqInt("glyphTile 小写折大写 ('f' 与 'F' 同块)",
                RomArt.glyphTile('F'), RomArt.glyphTile('f'));
        a.eqInt("且落在字母区而不是 $60+ 图标区",
                ChrSheet.BG_TILE_BASE + 0x46, RomArt.glyphTile('f'));
    }

    /** 逐行扫描 HUD 区域，返回亮度达标的连续行段 [起, 止]。 */
    private static List<int[]> inkBands(BufferedImage img, int x0, int W, int H) {
        List<int[]> out = new ArrayList<>();
        int start = -1;
        for (int y = 0; y <= H; y++) {
            boolean has = false;
            if (y < H) {
                for (int x = x0 + 2; x < W - 2; x++) {
                    if (lum(img.getRGB(x, y)) >= 110) { has = true; break; }
                }
            }
            if (has && start < 0) start = y;
            if (!has && start >= 0) {
                out.add(new int[]{start, y - 1});
                start = -1;
            }
        }
        return out;
    }

    /** 贴底那张卡片（分数卡）与它上方卡片的纵向间隙。 */
    private static int cardGap(BufferedImage img, int x0, int H) {
        int card = Theme.HUD_CARD.getRGB() & 0xFFFFFF;
        int probeX = x0 + 14;   // 卡片从 ox+pad/2 起，+14 避开圆角与文字
        List<int[]> bands = new ArrayList<>();
        int start = -1;
        for (int y = 0; y <= H; y++) {
            boolean has = y < H && (img.getRGB(probeX, y) & 0xFFFFFF) == card;
            if (has && start < 0) start = y;
            if (!has && start >= 0) {
                bands.add(new int[]{start, y - 1});
                start = -1;
            }
        }
        if (bands.size() < 2) return -1;
        int last = bands.size() - 1;
        return bands.get(last)[0] - bands.get(last - 1)[1] - 1;
    }

    /** 感知亮度：HUD 背景约 33，卡片 33~40，文字 ≥119，取 110 作阈值。 */
    private static int lum(int rgb) {
        int rr = (rgb >> 16) & 0xFF, gg = (rgb >> 8) & 0xFF, bb = rgb & 0xFF;
        return (Math.max(rr, Math.max(gg, bb)) + Math.min(rr, Math.min(gg, bb))) / 2;
    }

    // ================================================================ 音效

    /** 原版 28 条音效流的字节码时长（帧，60.0988Hz）；-1 = 自循环的持续音。 */
    private static final int[] ROM_FRAMES = {
            37, 265, 265, 265, 61, 55, 40, 27, 27, 33, 15, 28, 4, 5, 6, 16, 5, -1, -1,
            2, 2, 461, 461, 381, 109, 109, 109, 29
    };

    private static void soundTests(Asserts a) {
        a.group("U9 原版音效流：字节码执行结果与 ROM 反汇编一致");

        for (int i = 0; i < audio.SoundRom.SLOTS; i++) {
            // 帧数是"移植有没有跑偏"最硬的断言点：它同时约束字节码解释、
            // 时值/音符/循环计数/跳转的语义。期望值来自 probe/sndsim.py 的独立仿真。
            int frames = audio.SoundRom.frameCount(i);
            a.isTrue("sound " + i + "(" + audio.SoundRom.name(i) + ") 帧数 " + frames
                    + " = 期望 " + ROM_FRAMES[i], frames == ROM_FRAMES[i]);
        }

        a.group("U9c 事件 → 音效槽映射（多声部事件同时起播）");
        for (model.GameEvent e : model.GameEvent.values()) {
            a.isTrue("事件 " + e + " 有音效槽", audio.SoundRom.soundsFor(e).length > 0);
        }
        a.isTrue("开战 3 声部（Battle1/2/3）",
                audio.SoundRom.soundsFor(model.GameEvent.STAGE_START).length == 3);
        a.isTrue("通关 3 声部（RecordPts1/2/3）",
                audio.SoundRom.soundsFor(model.GameEvent.STAGE_CLEAR).length == 3);
        a.isTrue("奖命 2 通道（Ancillary_Life1/2）",
                audio.SoundRom.soundsFor(model.GameEvent.EXTRA_LIFE).length == 2);
        a.isTrue("基地被毁 2 通道（HQExplode+PlayerExplode）",
                audio.SoundRom.soundsFor(model.GameEvent.BASE_DESTROYED).length == 2);

        a.group("U9b 音效波形：时长与非静音（不依赖声卡）");

        for (model.GameEvent e : model.GameEvent.values()) {
            SoundSynth.Clip c = audio.SoundRom.forEvent(e);
            a.isTrue("事件 " + e + " 有波形", c != null);
            if (c == null) continue;
            // 上限 = 该事件最长声部按 60Hz 算出的应有长度 + 余音余量。
            // 通关 jingle 本来就有 7.7s（原版 RecordPts 三声部），不是 bug。
            double longest = 0;
            for (int id : audio.SoundRom.soundsFor(e)) {
                longest = Math.max(longest, Math.max(0, ROM_FRAMES[id]) / 60.0988);
            }
            double limit = longest * 1.3 + 0.25;
            double sec = c.seconds();
            a.isTrue("事件 " + e + " 时长 " + String.format("%.2f", sec)
                    + "s ≤ " + String.format("%.2f", limit) + "s", sec > 0.01 && sec < limit);
            a.isTrue("事件 " + e + " 非静音", hasSignal(c.pcm()));
            int peak = peakOf(c.pcm());
            a.isTrue("事件 " + e + " 不削波 (峰值 " + peak + ")", peak > 3000 && peak <= 32767);
        }

        a.group("U10 波形无削波爆音");

        SoundSynth.Clip loud = SoundSynth.square(0.1, 440, 440, 0.5);
        a.isTrue("首帧接近静音（淡入）", Math.abs(shortAt(loud.pcm(), 0)) < 3000);
        a.isTrue("尾帧接近静音（淡出）",
                Math.abs(shortAt(loud.pcm(), loud.frames() - 1)) < 3000);
        // 原版驱动渲染的波形同样要满足首尾无爆音（这两处淡入淡出在 SoundRom.finish 里）。
        SoundSynth.Clip shoot = audio.SoundRom.forEvent(model.GameEvent.FIRE);
        a.isTrue("原版 Shoot 首帧接近静音", Math.abs(shortAt(shoot.pcm(), 0)) < 3000);
        a.isTrue("原版 Shoot 尾帧接近静音",
                Math.abs(shortAt(shoot.pcm(), shoot.frames() - 1)) < 3000);

        a.group("U9b2 音高：ROM 音符表 → 2A03 定时器 → 实际频率");

        // sound_Shoot 的定时器周期 = 1524>>4 = 95 → 1789772.727/(16*96) = 1165Hz。
        // 它同时带扫频（$4001=$82，向下扫），所以只能量级校验：窗口取首帧之后
        // 到第一次半帧扫频的几毫秒，允许 ±35%——足以抓出"差一个八度"这类错。
        double hz = zcHz(shoot, 1 / 60.0, 0.024);
        a.isTrue("Shoot 起始音高约 1165Hz (实测 " + Math.round(hz) + "Hz)",
                hz > 750 && hz < 1600);
        // 三角波：sound_BrickRicochet 首个音符 1358>>2 = 339 → 1789772.727/(32*340) = 164Hz。
        SoundSynth.Clip brick = audio.SoundRom.forEvent(model.GameEvent.HIT_BRICK);
        double tri = zcHz(brick, 1 / 60.0, 0.030);
        a.isTrue("BrickRicochet 三角波音高百赫兹级 (实测 " + Math.round(tri) + "Hz)",
                tri > 100 && tri < 300);

        a.group("U9d 音频素材（可选 A/B 路径）：解码、时长、可闻");

        for (model.GameEvent e : model.GameEvent.values()) {
            a.isTrue("事件 " + e + " 素材文件存在", audio.AudioLoader.hasSfx(e));
            byte[] pcm = audio.AudioLoader.loadSfx(e);
            a.isTrue("事件 " + e + " 能解码出样本", pcm.length > 0);
            if (pcm.length == 0) continue;
            double sec = (pcm.length / 2) / (double) audio.AudioLoader.SAMPLE_RATE;
            a.isTrue("事件 " + e + " 已按上限裁剪 (" + String.format("%.2f", sec) + "s)",
                    sec <= 1.75);
            int peak = peakOf(pcm);
            a.isTrue("事件 " + e + " 可闻 (峰值 " + peak + ")", peak > 5000);
            a.isTrue("事件 " + e + " 不削波 (峰值 " + peak + ")", peak <= 32767);
        }

        a.group("U9e 混音：并发声部真正叠加，短音不会被拼到 jingle 后面");

        // 这条断言直接对应一个听得出、但单线程测试碰不到的缺陷：旧实现每个事件
        // 起一个线程各自写同一条 SourceDataLine，write 不是混音器，短音会插进
        // 长 jingle 的 PCM 中间（实测 7.675s 的 jingle 写入期间，0.128s 的射击
        // 只阻塞 0.707s 就返回）。关卡切换正好是 jingle 与音效交叠的时刻。
        CapturedSink cap = new CapturedSink(1);   // 每块模拟 1ms 设备耗时，保证两音真的并发
        audio.SoundPlayer mix = new audio.SoundPlayer(false, cap);
        a.isTrue("无设备混音路径可用", mix.isAvailable());

        SoundSynth.Clip clear = audio.SoundRom.forEvent(model.GameEvent.STAGE_CLEAR);
        mix.play(model.GameEvent.STAGE_CLEAR);
        sleep(20);
        long t0 = System.nanoTime();
        mix.play(model.GameEvent.FIRE);
        double playMs = (System.nanoTime() - t0) / 1e6;
        a.isTrue("play() 不阻塞调用方 (" + String.format("%.2f", playMs) + "ms)", playMs < 25);
        a.isTrue("两个声部能同时播放完", waitIdle(mix, 8000));
        mix.close();

        double outSec = cap.frames() / (double) SoundSynth.SAMPLE_RATE;
        a.isTrue("输出总长 " + String.format("%.2f", outSec) + "s ≈ 通关 jingle "
                        + String.format("%.2f", clear.seconds()) + "s（射击是叠加，没被接在末尾）",
                Math.abs(outSec - clear.seconds()) < 0.05);
        int mixed = diffFrames(cap.bytes(), clear.pcm());
        a.isTrue("射击样本确实混进了 jingle 的采样里 (" + mixed + " 帧不同)", mixed > 500);

        a.group("U9f 关卡切换：开场 jingle 抢断通关 jingle");

        // CLEAR_DURATION 只有 2s，而通关 jingle 有 7.7s、开场 jingle 有 4.1s ——
        // 两段同时响就会叠成一团。独占型 jingle 起播时淡出其它声部。
        CapturedSink cap2 = new CapturedSink(2);
        audio.SoundPlayer stage = new audio.SoundPlayer(false, cap2);
        stage.play(model.GameEvent.STAGE_CLEAR);
        stage.play(model.GameEvent.STAGE_START);   // 立刻切下一关
        a.isTrue("抢断后能放完", waitIdle(stage, 8000));
        stage.close();

        double startSec = audio.SoundRom.forEvent(model.GameEvent.STAGE_START).seconds();
        double out2 = cap2.frames() / (double) SoundSynth.SAMPLE_RATE;
        a.isTrue("总长 " + String.format("%.2f", out2) + "s ≈ 开场 jingle "
                        + String.format("%.2f", startSec) + "s（不与通关 jingle 叠加成 "
                        + String.format("%.2f", clear.seconds() + startSec) + "s）",
                out2 > startSec * 0.98 && out2 < startSec + 0.25);

        // 原先的 U9c/U9d/U9e（BGM 素材、曲目降级、MusicPlayer 状态机）已随
        // 「与原版一致：移除对局 BGM」的方案一并删除——播放链路不再存在，
        // 保留这些断言只会测到死代码。
    }

    /** 收集混音块；{@code blockMs} 模拟设备每块消耗的时间，0 表示全速跑完。 */
    private static final class CapturedSink implements audio.SoundPlayer.Sink {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private final long blockMs;

        CapturedSink(long blockMs) {
            this.blockMs = blockMs;
        }

        @Override
        public void write(byte[] pcm, int len) {
            out.write(pcm, 0, len);
            if (blockMs > 0) sleep(blockMs);
        }

        byte[] bytes() {
            return out.toByteArray();
        }

        int frames() {
            return bytes().length / 2;
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** 等混音线程把所有声部放完；超时返回 false。 */
    private static boolean waitIdle(audio.SoundPlayer p, long timeoutMs) {
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            if (p.isIdle()) return true;
            sleep(5);
        }
        return false;
    }

    /** 两段 PCM 中不同的帧数（同长比较）。 */
    private static int diffFrames(byte[] a, byte[] b) {
        int n = Math.min(a.length, b.length) / 2;
        int d = 0;
        for (int i = 0; i < n; i++) {
            int pa = (short) ((a[i * 2] & 0xFF) | (a[i * 2 + 1] << 8));
            int pb = (short) ((b[i * 2] & 0xFF) | (b[i * 2 + 1] << 8));
            if (pa != pb) d++;
        }
        return d;
    }

    private static int peakOf(byte[] pcm) {
        int peak = 0;
        for (int i = 0; i < pcm.length - 1; i += 2) {
            peak = Math.max(peak, Math.abs((short) ((pcm[i] & 0xFF) | (pcm[i + 1] << 8))));
        }
        return peak;
    }

    private static boolean hasSignal(byte[] pcm) {
        for (int i = 0; i < pcm.length; i += 2) {
            if (Math.abs((short) ((pcm[i] & 0xFF) | (pcm[i + 1] << 8))) > 500) return true;
        }
        return false;
    }

    private static short shortAt(byte[] pcm, int frame) {
        int i = frame * 2;
        return (short) ((pcm[i] & 0xFF) | (pcm[i + 1] << 8));
    }

    /**
     * 一段波形的过零率（Hz），用来粗测音高。
     *
     * @param fromSec 起始时间（秒），跳过首帧——原版驱动要下一帧才写寄存器，
     *                所以每条音效前面有一帧静音（16.7ms），这是原版行为不是 bug
     */
    private static double zcHz(SoundSynth.Clip c, double fromSec, double toSec) {
        int from = Math.min(c.frames(), (int) (fromSec * c.sampleRate()));
        int to = Math.min(c.frames(), (int) (toSec * c.sampleRate()));
        int cross = 0;
        int prev = 0;
        for (int i = from; i < to; i++) {
            int v = shortAt(c.pcm(), i);
            if ((v >= 0) != (prev >= 0)) cross++;
            prev = v;
        }
        return to <= from ? 0 : cross / 2.0 / ((to - from) / (double) c.sampleRate());
    }

    // ================================================================ 主循环

    private static void loopTests(Asserts a) {
        a.group("U11 固定步长与方向栈");

        World w = new World(21L);
        w.debugJumpToStage(1);
        for (model.Tank t : w.tanks()) if (!t.isPlayer) t.alive = false;
        GamePanel panel = new GamePanel(w, null);

        model.Tank p = w.player();
        // 出生点 tile(4,12) 左右都是砖；改用第 1 关行 0（索引 0）——整行无地形。
        // 敌人最快要 SPAWN_BLINK=1.0s 才落地，30 帧（0.5s）内不会有敌人进来挡路。
        p.x = 2 * Tuning.TILE;
        p.y = 0;
        double x0 = p.x;

        // 按住右键 30 个逻辑帧，应向右移动
        panel.injectInput(Dir.RIGHT, false, false, false);
        for (int i = 0; i < 30; i++) panel.stepOnce();
        a.isTrue("按住右键后 x 增大 (" + String.format("%.1f→%.1f", x0, p.x) + ")", p.x > x0);
        a.eq("朝向为右", Dir.RIGHT, p.dir);

        a.group("U12 方向栈后按优先");

        World w2 = new World(22L);
        w2.debugJumpToStage(1);
        for (model.Tank t : w2.tanks()) if (!t.isPlayer) t.alive = false;
        GamePanel panel2 = new GamePanel(w2, null);
        model.Tank p2 = w2.player();
        double y0 = p2.y;

        panel2.injectInput(Dir.RIGHT, false, false, false);
        panel2.stepOnce();
        panel2.injectInput(Dir.UP, false, false, false);   // 后按上，应覆盖右
        for (int i = 0; i < 20; i++) panel2.stepOnce();
        a.isTrue("后按的上方向生效 (y " + String.format("%.1f→%.1f", y0, p2.y) + ")", p2.y < y0);

        a.group("U13 暂停键边沿不丢失");

        World w3 = new World(23L);
        w3.debugJumpToStage(1);
        GamePanel panel3 = new GamePanel(w3, null);
        panel3.injectInput(null, false, true, false);
        panel3.stepOnce();
        a.eq("按 P 后进入 PAUSED", GameState.PAUSED, w3.state());

        a.group("U14 开火产生子弹");

        World w4 = new World(24L);
        w4.debugJumpToStage(1);
        for (model.Tank t : w4.tanks()) if (!t.isPlayer) t.alive = false;
        GamePanel panel4 = new GamePanel(w4, null);
        int b0 = w4.bullets().size();
        panel4.injectInput(null, true, false, false);
        panel4.stepOnce();
        a.isTrue("开火后子弹增加 (" + b0 + "→" + w4.bullets().size() + ")",
                w4.bullets().size() > b0);

        a.group("U15 1:1 绘制无留边");

        // 窗口不可缩放，面板锁定渲染器的首选尺寸，所以绘制路径是 1:1：
        // 既不缩放也不居中偏移，画布上不会出现黑边或半像素采样。
        Renderer rr = new Renderer();
        Dimension pref = rr.preferredSize();

        World w5 = new World(25L);
        w5.debugJumpToStage(1);
        GamePanel panel5 = new GamePanel(w5, null);

        a.eqInt("面板首选宽 = 渲染器", pref.width, panel5.getPreferredSize().width);
        a.eqInt("面板首选高 = 渲染器", pref.height, panel5.getPreferredSize().height);
        a.eqInt("最小宽锁定首选宽", pref.width, panel5.getMinimumSize().width);
        a.eqInt("最小高锁定首选高", pref.height, panel5.getMinimumSize().height);

        BufferedImage img5 = panel5.renderToImage();
        a.eqInt("画布宽 = 首选宽（无横向留边）", pref.width, img5.getWidth());
        a.eqInt("画布高 = 首选高（无纵向留边）", pref.height, img5.getHeight());
        a.eqInt("画布高 = 战场高（战场不压扁）",
                Tuning.FIELD * Theme.SCALE, img5.getHeight());
        a.eqInt("HUD 宽 = HUD_W × SCALE",
                Renderer.HUD_W * Theme.SCALE,
                pref.width - Tuning.FIELD * Theme.SCALE);
        // 战场与 HUD 肩并肩拼满画布：既无重叠也无空隙
        a.eqInt("战场宽 + HUD 宽 = 画布宽",
                img5.getWidth(),
                Tuning.FIELD * Theme.SCALE + Renderer.HUD_W * Theme.SCALE);
        // 1:1 下重复渲染不会累积变换，尺寸必须稳定
        a.eqInt("重复渲染尺寸稳定", img5.getWidth(), panel5.renderToImage().getWidth());

        settingsTests(a);
    }

    // ================================================================ 设置面板接线

    /**
     * U16：F4 设置入口的时序。
     *
     * <p>这里不创建 {@code JDialog}（headless 下构造即抛异常），而是替换
     * {@code dialogOpener}，让自测能精确观察"弹窗期间"的世界状态——
     * 暂停/恢复这段时序是最容易写错、又最影响手感的部分。
     */
    private static void settingsTests(Asserts a) {
        a.group("U16 设置入口：暂停→弹窗→恢复");

        // --- 场景 1：游玩中打开，关闭后必须回到 PLAYING 且期间是 PAUSED ---
        World w = new World(26L);
        w.debugJumpToStage(1);
        GamePanel panel = new GamePanel(w, null);

        GameState[] during = new GameState[1];
        boolean[] openDuring = new boolean[1];
        int[] calls = new int[1];
        panel.setDialogOpener((owner, onChanged) -> {
            calls[0]++;
            during[0] = w.state();
            openDuring[0] = panel.settingsOpen();
        });
        panel.triggerSettings();

        a.eq("弹窗期间世界为 PAUSED", GameState.PAUSED, during[0]);
        a.isTrue("弹窗期间 settingsOpen 为真", openDuring[0]);
        a.eq("关闭后恢复 PLAYING", GameState.PLAYING, w.state());
        a.isFalse("关闭后 settingsOpen 复位", panel.settingsOpen());

        // --- 场景 2：从 TITLE 打开，关闭后不能强行变成 PLAYING ---
        World w2 = new World(27L);   // 构造后即为 TITLE
        GamePanel panel2 = new GamePanel(w2, null);
        panel2.setDialogOpener((owner, onChanged) -> { /* 立刻关闭 */ });
        panel2.triggerSettings();
        a.eq("TITLE 打开设置后仍是 TITLE", GameState.TITLE, w2.state());

        // --- 场景 3：GAME_OVER 同理，不能被"恢复"成可玩 ---
        World w3 = new World(28L);
        w3.forceStateForTest(GameState.GAME_OVER);
        GamePanel panel3 = new GamePanel(w3, null);
        panel3.setDialogOpener((owner, onChanged) -> { });
        panel3.triggerSettings();
        a.eq("GAME_OVER 打开设置后仍是 GAME_OVER", GameState.GAME_OVER, w3.state());

        // --- 场景 4：弹窗期间再次触发 F4 必须被挡住 ---
        World w4 = new World(29L);
        w4.debugJumpToStage(1);
        GamePanel panel4 = new GamePanel(w4, null);
        int[] reopened = new int[1];
        panel4.setDialogOpener((owner, onChanged) -> {
            reopened[0]++;
            panel4.triggerSettings();      // 模拟 F4 连击
        });
        panel4.triggerSettings();
        a.eqInt("弹窗期间 F4 不重入", 1, reopened[0]);
        a.eq("重入被挡后状态仍正确恢复", GameState.PLAYING, w4.state());

        // --- 场景 6/7：双人键位分离与玩家2 配色 ---
        a.group("U19 双人：两名玩家各自独立移动");

        World wd = new World(31L);
        wd.settings().setPlayers(2);
        wd.debugJumpToStage(1);
        for (model.Tank t : wd.tanks()) if (!t.isPlayer) t.alive = false;
        GamePanel pd = new GamePanel(wd, null);

        model.Tank q1 = wd.player(0);
        model.Tank q2 = wd.player(1);
        // 第 1 关行 0 是全空行；用它做水平测试，避免砖墙挡住误判成"输入没生效"。
        // 敌人 SPAWN_BLINK=1.0s 后才落地，这里只跑 10 帧，不会被生成物干扰。
        q1.x = 2 * Tuning.TILE; q1.y = 0;
        q2.x = 9 * Tuning.TILE; q2.y = 0;
        double q1x0 = q1.x, q2x0 = q2.x;

        // 只给玩家1 输入：玩家2 必须原地不动（证明两套输入栈没串）
        pd.injectInput(0, Dir.RIGHT, false, false, false);
        pd.injectInput(1, null, false, false, false);
        for (int i = 0; i < 10; i++) pd.stepOnce();
        a.isTrue("玩家1 向右移动了 (" + String.format("%.1f→%.1f", q1x0, q1.x) + ")",
                q1.x > q1x0);
        a.eqD("玩家2 没被玩家1 的输入带走", q2x0, q2.x);

        // 反过来只给玩家2 输入：玩家1 必须停住
        double q1x1 = q1.x, q2x1 = q2.x;
        pd.injectInput(0, null, false, false, false);
        pd.injectInput(1, Dir.LEFT, false, false, false);
        for (int i = 0; i < 10; i++) pd.stepOnce();
        a.isTrue("玩家2 向左移动了 (" + String.format("%.1f→%.1f", q2x1, q2.x) + ")",
                q2.x < q2x1);
        a.eqD("玩家1 停下后不再移动", q1x1, q1.x);

        a.group("U20 双人：玩家2 配色与玩家1 可区分");

        World wc = new World(32L);
        wc.settings().setPlayers(2);
        wc.debugJumpToStage(1);
        for (model.Tank t : wc.tanks()) if (!t.isPlayer) t.alive = false;
        model.Tank c1 = wc.player(0), c2 = wc.player(1);
        c1.invulnTimer = 0; c2.invulnTimer = 0;
        c1.x = 2 * Tuning.TILE; c1.y = 9 * Tuning.TILE;
        c2.x = 9 * Tuning.TILE; c2.y = 9 * Tuning.TILE;

        BufferedImage imgD = new GamePanel(wc, null).renderToImage();
        int sc = Theme.SCALE;
        Color body1 = at(imgD, (int) (c1.x * sc + Tuning.TANK_SIZE * sc * 0.5),
                              (int) (c1.y * sc + Tuning.TANK_SIZE * sc * 0.5));
        Color body2 = at(imgD, (int) (c2.x * sc + Tuning.TANK_SIZE * sc * 0.5),
                              (int) (c2.y * sc + Tuning.TANK_SIZE * sc * 0.5));
        /*
         * 两条渲染通路都要认：无 ROM 时车体取 Theme 的手绘配色，有 ROM 时
         * 颜色来自 NES 精灵调色板——玩家1 用组 0、玩家2 用组 1（见
         * RomArt.tankPaletteGroup），两组 c2 实测为 NES $27(#F58A16 橙) 与
         * NES $1B(#009C30 绿)。这里真正要锁的语义是**两台不同色且各自符合
         * 其通路**，不是钉死某个 rgb，否则接上 CHR 图块就成了假失败。
         */
        Color rom1 = new Color(NesPalette.rgb(NesPalette.spritePalette()[0][2]));
        Color rom2 = new Color(NesPalette.rgb(NesPalette.spritePalette()[1][2]));
        a.isTrue("玩家1 是原配色 (实际 " + hex(body1) + ")",
                nearAny(body1, 60, Theme.PLAYER_BODY, rom1));
        a.isTrue("玩家2 用第二种配色 (实际 " + hex(body2) + ")",
                nearAny(body2, 60, Theme.PLAYER2_BODY, rom2));
        a.isTrue("两人配色确实不同", !near(body1, body2, 30));

        // --- 场景 5：面板改速度 → 已在场坦克立即换速 ---
        a.group("U17 设置改动即时生效");

        World w5 = new World(30L);
        w5.debugJumpToStage(1);
        GamePanel panel5 = new GamePanel(w5, null);
        double before = w5.player().speed;
        panel5.setDialogOpener((owner, onChanged) -> {
            w5.settings().setSpeedScale(0.5);
            onChanged.run();               // SettingsPanel 的滑块就是这么回调的
        });
        panel5.triggerSettings();
        a.eqD("改倍率后场上玩家速度立即变化",
                Tuning.PLAYER_SPEED * 0.5, w5.player().speed);
        a.isTrue("速度确实被调低了 (" + String.format("%.1f→%.1f", before, w5.player().speed) + ")",
                w5.player().speed < before);

        // 反复打开关闭不应把速度越乘越小（applySpeedScale 的幂等性）
        panel5.setDialogOpener((owner, onChanged) -> onChanged.run());
        panel5.triggerSettings();
        panel5.triggerSettings();
        a.eqD("重复回调不累乘", Tuning.PLAYER_SPEED * 0.5, w5.player().speed);

        a.group("U18 TITLE 提示：F4 可见且不溢出面板");

        // 提示是给玩家看的入口文档，写了却不能完整显示等于没写。
        // 这里按真实字体度量算宽度，而不是靠肉眼比对截图。
        a.isTrue("提示里标了 F4 设置", Renderer.TITLE_HINT_KEYS.contains("F4"));

        // 双人标题多了「（双人）」后缀，同样必须放得下
        {
            BufferedImage pb = new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB);
            Graphics2D pg0 = pb.createGraphics();
            try {
                FontMetrics fm0 = pg0.getFontMetrics(new Renderer().fontFor("bodyBold"));
                int usable0 = Tuning.FIELD * Theme.SCALE * 3 / 5 - 80;
                int w2p = fm0.stringWidth("按 ENTER 开始（双人）");
                a.isTrue("双人标题行不溢出 (" + w2p + " ≤ " + usable0 + ")", w2p <= usable0);
            } finally {
                pg0.dispose();
            }
        }


        BufferedImage probe = new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB);
        Graphics2D pg = probe.createGraphics();
        try {
            FontMetrics fm = pg.getFontMetrics(new Renderer().fontFor("label"));
            int fieldW = Tuning.FIELD * Theme.SCALE;
            int panelW = fieldW * 3 / 5;      // 与 Renderer 的标题面板同宽
            int usable = panelW - 80;         // 面板左右各留 40 的呼吸位

            int wKeys = fm.stringWidth(Renderer.TITLE_HINT_KEYS);
            int wCtrl1 = fm.stringWidth(Renderer.TITLE_HINT_CONTROLS_1P);
            int wCtrl2 = fm.stringWidth(Renderer.TITLE_HINT_CONTROLS_2P);
            a.isTrue("按键提示行不溢出 (" + wKeys + " ≤ " + usable + ")", wKeys <= usable);
            a.isTrue("单人操作提示行不溢出 (" + wCtrl1 + " ≤ " + usable + ")", wCtrl1 <= usable);
            a.isTrue("双人操作提示行不溢出 (" + wCtrl2 + " ≤ " + usable + ")", wCtrl2 <= usable);
        } finally {
            pg.dispose();
        }
    }

    /** 走真实 InputMap/ActionMap 路径触发一次按键（不是直接改字段）。 */
    private static void fireKey(GamePanel p, int keyCode, boolean released) {
        InputMap im = p.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        Object name = im.get(KeyStroke.getKeyStroke(keyCode, 0, released));
        if (name == null) return;
        javax.swing.Action act = p.getActionMap().get(name);
        if (act == null) return;
        act.actionPerformed(new ActionEvent(p, ActionEvent.ACTION_PERFORMED, String.valueOf(name)));
    }

    private static void press(GamePanel p, int keyCode) { fireKey(p, keyCode, false); }
    private static void lift(GamePanel p, int keyCode) { fireKey(p, keyCode, true); }

    /**
     * U21：键位归属。
     *
     * <p>需求是「单人用方向键」「双人时左边键管左边、右边键管右边」。
     * 玩家1 出生在战场左侧、玩家2 在右侧，所以双人时应当
     * 键盘左手的 WASD+F 归玩家1、右手的 方向键+空格/J 归玩家2。
     * 这些归属在运行时由 settings.players() 决定，只能靠真实按键路径验证。
     */
    private static void keyBindingTests(Asserts a) {
        a.group("U21 键位归属：单人方向键 / 双人左右对应");

        // --- 单人：方向键控制玩家1 ---
        World w1 = new World(41L);
        GamePanel p1 = new GamePanel(w1, null);

        press(p1, KeyEvent.VK_UP);
        a.isTrue("单人：方向键↑控制玩家1", p1.held(0, Dir.UP));
        a.isTrue("单人：方向键↑不落到玩家2", !p1.held(1, Dir.UP));
        lift(p1, KeyEvent.VK_UP);
        a.isTrue("单人：松开↑后玩家1 停住", !p1.held(0, Dir.UP));

        press(p1, KeyEvent.VK_LEFT);
        a.isTrue("单人：方向键←控制玩家1", p1.held(0, Dir.LEFT));
        lift(p1, KeyEvent.VK_LEFT);

        press(p1, KeyEvent.VK_SPACE);
        a.isTrue("单人：空格控制玩家1 开火", p1.firing(0));
        lift(p1, KeyEvent.VK_SPACE);
        // 松手立即停火（不再有松手确认窗，见 GamePanel#releaseFire）
        p1.stepOnce();
        a.isTrue("单人：松开空格后停火", !p1.firing(0));

        // 单人保留 WASD 作别名，不改变「方向键可用」这一条
        press(p1, KeyEvent.VK_W);
        a.isTrue("单人：WASD 仍是玩家1 的别名", p1.held(0, Dir.UP));
        lift(p1, KeyEvent.VK_W);
        a.isTrue("单人：松开 W 后停住", !p1.held(0, Dir.UP));

        // --- 双人：左键管左(玩家1)，右键管右(玩家2) ---
        World w2 = new World(42L);
        w2.settings().setPlayers(2);
        GamePanel p2 = new GamePanel(w2, null);

        press(p2, KeyEvent.VK_W);
        a.isTrue("双人：WASD(键盘左) 控制左边的玩家1", p2.held(0, Dir.UP));
        press(p2, KeyEvent.VK_LEFT);
        a.isTrue("双人：方向键(键盘右) 控制右边的玩家2", p2.held(1, Dir.LEFT));
        a.isTrue("双人：两组方向键互不串人",
                !p2.held(1, Dir.UP) && !p2.held(0, Dir.LEFT));

        press(p2, KeyEvent.VK_F);
        a.isTrue("双人：F 是左边玩家1 的开火键", p2.firing(0) && !p2.firing(1));
        press(p2, KeyEvent.VK_SPACE);
        a.isTrue("双人：空格是右边玩家2 的开火键", p2.firing(1));

        // 松开必须只松自己那一侧
        lift(p2, KeyEvent.VK_LEFT);
        a.isTrue("双人：松开方向键←只停玩家2", !p2.held(1, Dir.LEFT) && p2.held(0, Dir.UP));
        lift(p2, KeyEvent.VK_W);
        a.isTrue("双人：松开 W 只停玩家1", !p2.held(0, Dir.UP));

        // --- 按住键时切换人数：残留必须清掉，否则坦克会自己走 ---
        press(p2, KeyEvent.VK_W);
        a.isTrue("切换前玩家1 确实按住↑", p2.held(0, Dir.UP));
        p2.setDialogOpener((owner, onChanged) -> onChanged.run());
        p2.triggerSettings();
        a.isTrue("切换人数后方向残留被清空", !p2.held(0, Dir.UP) && !p2.held(1, Dir.LEFT));
        a.isTrue("切换人数后开火残留被清空", !p2.firing(0) && !p2.firing(1));
    }

    /**
     * U22 长按开火不连发（回归：曾出现按住空格无限子弹）。
     *
     * <p>根因是系统 auto-repeat 在连发的 KEY_PRESSED 之间插入 KEY_RELEASED，
     * 每次假松手都让 model 层看到一次新的 false→true 边沿。这里用真实
     * InputMap/ActionMap 路径复现：假松手必须被 4 帧确认窗吸收。
     */
    private static void fireDebounceTests(Asserts a) {
        a.group("U22 按住空格连发（射速 + 同屏弹数双重限制）");

        // --- 按住 = 连发 ---
        World w1 = new World(51L);
        w1.debugJumpToStage(1);
        for (model.Tank t : w1.tanks()) if (!t.isPlayer) t.alive = false;
        model.Tank p = w1.player();
        p.applyStar(3);                       // maxBullets = 2
        p.invulnTimer = 9999;
        GamePanel g1 = new GamePanel(w1, null);

        press(g1, KeyEvent.VK_SPACE);
        int spawned1 = countSpawned(g1, w1, 300);       // 5 秒
        a.isTrue("按住 5 秒能连发（>1 发），实际 " + spawned1, spawned1 > 1);

        // 射速上限：5 秒最多 ceil(5/0.35)+2 次尝试
        int maxAttempts = (int) Math.ceil(5.0 / model.Tuning.PLAYER_FIRE_CD) + 2;
        a.isTrue("连发受射速限制（≤ " + maxAttempts + " 发），实际 " + spawned1,
                spawned1 <= maxAttempts);

        // 同屏弹数仍是硬上限
        a.isTrue("按住时同屏不超过 maxBullets(2)",
                peakPlayerBullets(g1, w1, 300) <= 2);

        // --- 0 星：连发也不能突破同屏 1 发 ---
        World w2 = new World(52L);
        w2.debugJumpToStage(1);
        for (model.Tank t : w2.tanks()) if (!t.isPlayer) t.alive = false;
        model.Tank p2 = w2.player();          // 0 星 → maxBullets = 1
        p2.invulnTimer = 9999;
        GamePanel g2 = new GamePanel(w2, null);
        press(g2, KeyEvent.VK_SPACE);
        a.isTrue("0 星连发时同屏仍只有 1 发", peakPlayerBullets(g2, w2, 300) <= 1);

        // --- 松手立即停火 ---
        World w3 = new World(53L);
        w3.debugJumpToStage(1);
        for (model.Tank t : w3.tanks()) if (!t.isPlayer) t.alive = false;
        model.Tank p3 = w3.player();
        p3.applyStar(3);
        p3.invulnTimer = 9999;
        GamePanel g3 = new GamePanel(w3, null);

        press(g3, KeyEvent.VK_SPACE);
        for (int i = 0; i < 60; i++) g3.stepOnce();
        lift(g3, KeyEvent.VK_SPACE);
        g3.stepOnce();
        a.isTrue("松手当帧立即停火", !g3.firing(0));
        a.eqInt("松手后 2 秒不再生成子弹", 0, countSpawned(g3, w3, 120));

        // --- 松手后再按能重新开火 ---
        press(g3, KeyEvent.VK_SPACE);
        a.isTrue("松手后再按能再开火", countSpawned(g3, w3, 30) > 0);
    }

    private static int countPlayerBullets(World w) {
        int n = 0;
        for (model.Bullet b : w.bulletsForTest()) {
            if (b.alive && b.fromPlayer) n++;
        }
        return n;
    }

    /** 推进 frames 帧，返回期间玩家子弹同屏数量的峰值。 */
    private static int peakPlayerBullets(GamePanel g, World w, int frames) {
        int peak = 0;
        for (int i = 0; i < frames; i++) {
            g.stepOnce();
            int now = countPlayerBullets(w);
            if (now > peak) peak = now;
        }
        return peak;
    }

    /**
     * 推进 frames 帧，返回期间新生成的玩家子弹总数（同屏数是封顶值，看不出连发）。
     *
     * <p>基线必须取「当前在场数」而不是 0：否则上一轮按住时还在飞的子弹会被
     * 当成新生成的，让「松手后不再生成」这类断言误报。
     */
    private static int countSpawned(GamePanel g, World w, int frames) {
        int spawned = 0;
        int prev = countPlayerBullets(w);
        for (int i = 0; i < frames; i++) {
            g.stepOnce();
            int now = countPlayerBullets(w);
            if (now > prev) spawned += now - prev;
            prev = now;
        }
        return spawned;
    }

    /**
     * U23：标题人数菜单。
     *
     * <p>原版标题是「1 PLAYER / 2 PLAYERS」两项 + 一辆坦克光标，靠 SELECT 循环
     * （bc.asm:1858-1891），光标纵向 = {@code CursorPos × 16}
     * （{@code CurPos_To_PixelCoord}，1962-1971）。本移植键盘没有 SELECT，改成
     * 方向键直选，所以必须验三件事：
     * ① 方向键边沿真的改到光标；② 按键自动重复不会让光标来回抖；
     * ③ 光标行在像素上真的下移了一整行（画面对得上状态，而不只是字段变了）。
     */
    private static void titleMenuTests(Asserts a) {
        a.group("U23 标题人数菜单：方向键直选 + 光标行移动");

        World w = new World(61L);                 // 构造后即为 TITLE，人数默认 1
        GamePanel g = new GamePanel(w, null);
        a.eqInt("默认光标在第一项（单人）", 0, w.menuCursor());
        a.isFalse("默认不是双人", w.settings().twoPlayer());

        press(g, KeyEvent.VK_DOWN);
        g.stepOnce();
        a.eqInt("按 ↓ 光标到第二项", 1, w.menuCursor());
        a.isTrue("光标到第二项即切双人", w.settings().twoPlayer());

        press(g, KeyEvent.VK_UP);
        g.stepOnce();
        a.eqInt("按 ↑ 回到第一项", 0, w.menuCursor());
        a.eqInt("回到第一项即切回单人", 1, w.settings().players());

        // 自动重复：↑ 仍按着，再走一帧不应把光标弹回/抖动。
        // 这里必须用真实按键路径而不是 injectInput——边沿量正是由
        // GamePanel 的 held() 过滤后才会挂到 frameInputs 上。
        g.stepOnce();
        g.stepOnce();
        a.eqInt("按住不放不会让光标乱跳", 0, w.menuCursor());

        // 光标必须真的改画面。判据不能是「哪行墨迹最多」：菜单两行文字始终都在，
        // 换光标时整幅画面墨迹几乎不变，那样测出来位移恒为 0（第一版就栽在这）。
        // 改成对渲染器交出的光标框做区域差分，并额外验「平移一致性」。
        World wa = new World(62L);
        World wb = new World(62L);
        wb.setMenuCursor(1);
        BufferedImage ia = titleFrame(wa);
        BufferedImage ib = titleFrame(wb);
        Renderer r = new Renderer();
        int top = r.titlePanelTop();
        int[] b0 = r.menuCursorBoxAt(top, 0);
        int[] b1 = r.menuCursorBoxAt(top, 1);
        a.eqInt("光标框宽 = 16 逻辑像素", Theme.px(16), b0[2]);
        a.isTrue("光标框落在画面内", b0[1] > 0 && b1[1] + b1[2] < ia.getHeight());
        int dCur = regionDiff(ia, b0, ib, b0);
        int dPrev = regionDiff(ia, b1, ib, b1);
        a.isTrue("选中行内画面确有变化 (" + dCur + " px)", dCur > 20);
        a.isTrue("上一行确实清空 (" + dPrev + " px)", dPrev > 20);
        // 平移一致性：光标 1 的第 1 行 == 光标 0 的第 0 行 ⇒ 同一图形整体下移
        a.eqInt("两行是同一图形平移（框内逐像素相等）", 0, regionDiff(ia, b0, ib, b1));

        // ---- 排版几何。刻意用 Renderer 交出的布局量算，不去扫像素：
        // 初版的 bug 是把「行距 / 光标偏移」按逻辑像素传给吃物理像素的
        // drawAscii，行距与偏移双双缩水，末行墨盒顶到面板下缘、光标错位。
        // 扫像素抓不到这个（面板描边本身就是亮像素），几何判据一行就钉死。
        int[] pr = r.titlePanelRect();
        int glyph = r.menuGlyphPx();
        int pad = r.menuInset();
        int base0 = r.menuBaseline(pr[1], 0);
        int base1 = r.menuBaseline(pr[1], 1);
        a.isTrue("菜单行距 ≥ 字盒高，两行不重叠 (行距=" + (base1 - base0) + " ≥ " + glyph + ")",
                base1 - base0 >= glyph);
        int firstInkTop = Renderer.inkTop(base0, glyph);
        int lastInkBottom = Renderer.inkTop(base1, glyph) + glyph;
        a.isTrue("首行墨盒未越面板顶 (" + firstInkTop + " ≥ " + pr[1] + ")",
                firstInkTop >= pr[1]);
        a.isTrue("末行墨盒未越面板底 (" + lastInkBottom + " ≤ " + (pr[1] + pr[3]) + ")",
                lastInkBottom <= pr[1] + pr[3]);
        // 最长项 "2 PLAYERS" 的字串右缘不得越过面板右内边
        int textRight = r.menuTextLeft(pr[0]) + Renderer.MENU_ITEMS_LABEL[1].length() * glyph;
        a.isTrue("菜单文字右缘在面板内 (" + textRight + " ≤ " + (pr[0] + pr[2] - pad) + ")",
                textRight <= pr[0] + pr[2] - pad);
        // 光标框必须跨过它那一行的基线，否则就是错行/错单位
        a.isTrue("光标框跨过选中行基线", b1[1] <= base1 && b1[1] + b1[2] >= base1);
        // 文字左缘必须让开光标的右缘，否则坦克压在字母上——初版把光标偏移按
        // 逻辑像素传进吃物理像素的通路，就是这个重叠现象。
        int cursorRight = b1[0] + b1[2];
        int textLeft = r.menuTextLeft(pr[0]);
        a.isTrue("菜单文字让开光标右缘 (" + textLeft + " ≥ " + cursorRight + ")",
                textLeft >= cursorRight);

        // 选中项确认后必须按光标人数开局
        World wc = new World(63L);
        GamePanel gc = new GamePanel(wc, null);
        press(gc, KeyEvent.VK_DOWN);
        gc.stepOnce();
        gc.injectInput(null, false, false, true);   // ENTER
        gc.stepOnce();
        a.eqInt("确认后按菜单人数开局", 2, wc.playerCount());

        // 菜单只该在标题态吃方向键：游玩态 ↑ 不能偷偷改光标
        World wd = new World(64L);
        wd.debugJumpToStage(1);
        GamePanel gd = new GamePanel(wd, null);
        press(gd, KeyEvent.VK_DOWN);
        gd.stepOnce();
        a.eqInt("游玩态按 ↓ 不改菜单光标", 0, wd.menuCursor());

        // 回到标题时光标要跟着当前设置复位，否则「显示单人、实际双人」
        World we = new World(65L);
        we.settings().setPlayers(2);
        we.debugJumpToStage(1);
        we.resetToTitle();
        a.eqInt("回标题时光标对齐当前人数", 1, we.menuCursor());
    }

    /** 渲染一帧标题画面（TITLE 态）。 */
    private static BufferedImage titleFrame(World w) {
        Renderer rr = new Renderer();
        Dimension d = rr.preferredSize();
        BufferedImage img = new BufferedImage(d.width, d.height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g0 = img.createGraphics();
        try {
            rr.paint(g0, w, false);
        } finally {
            g0.dispose();
        }
        return img;
    }

    /**
     * 两幅图各取一个等尺寸框，返回框内颜色不同的像素数。
     *
     * <p>不用整帧 diff：整帧里标题大字、暗化底等共同内容太多，变化占比小、
     * 阈值难定；限定在光标框内，「画了/没画」直接体现为计数。
     */
    private static int regionDiff(BufferedImage x0, int[] boxA,
                                  BufferedImage x1, int[] boxB) {
        int n = 0;
        for (int dy = 0; dy < boxA[2]; dy++) {
            for (int dx = 0; dx < boxA[2]; dx++) {
                if (x0.getRGB(boxA[0] + dx, boxA[1] + dy)
                        != x1.getRGB(boxB[0] + dx, boxB[1] + dy)) n++;
            }
        }
        return n;
    }

    /**
     * U24：语言开关（{@code Settings.languageEnabled}）。
     *
     * <p>CHR 只有大写拉丁/数字字模（{@link RomArt#hasGlyph}），中文画不出来，
     * 所以「要 ROM 图块」与「要全中文」必然冲突。这个开关就是让用户显式二选一，
     * 于是需要两类判据：
     * ① <b>字集闭环</b>——凡走图块通路的候选串（纯 ASCII 串）都必须落在
     *    {@code hasGlyph} 内。{@code drawAscii} 是「一个字符缺就整串回退」，
     *    漏一个 {@code '+'} 会让该串静默变回矢量，肉眼在混排下根本看不出，
     *    所以这里用反射把 Renderer 里所有 String/String[]/String[][] 常量过一遍，
     *    <b>不靠手工登记表</b>（手工表会漏登记，漏了断言就等于没写）。
     * ② <b>效果闭环</b>——关掉中文后，HUD 上真的多出图块字形（白色像素变多）。
     */
    private static void languageTests(Asserts a) {
        a.group("U24 语言开关：英文串限 ROM 字集 + 关掉中文后 CHR 覆盖变大");

        // ① 反射遍历 Renderer 的字符串常量
        int checked = 0;
        List<String> bad = new ArrayList<>();
        try {
            for (java.lang.reflect.Field f : Renderer.class.getFields()) {
                if (!java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                Class<?> t = f.getType();
                List<String> vals = new ArrayList<>();
                if (t == String.class) {
                    Object v = f.get(null);
                    if (v != null) vals.add((String) v);
                } else if (t == String[].class) {
                    String[] arr = (String[]) f.get(null);
                    if (arr != null) for (String v : arr) if (v != null) vals.add(v);
                } else if (t == String[][].class) {
                    String[][] arr = (String[][]) f.get(null);
                    if (arr != null) for (String[] row : arr)
                        for (String v : row) if (v != null) vals.add(v);
                }
                for (String v : vals) {
                    // 含非 ASCII（中文）的串本来就注定走矢量，不参与本判据
                    if (!isPureAscii(v)) continue;
                    checked++;
                    // 格式化占位（%.1f 等）不是要画出来的字符，先剥掉再核字集
                    String probe = v.replaceAll("%-?\\d*(\\.\\d+)?[dfis]", "0");
                    for (int i = 0; i < probe.length(); i++) {
                        if (!RomArt.hasGlyph(probe.charAt(i))) {
                            bad.add(f.getName() + " 缺字形 '" + probe.charAt(i) + "' → " + v);
                            break;
                        }
                    }
                }
            }
        } catch (ReflectiveOperationException e) {
            a.isTrue("反射读 Renderer 常量失败：" + e.getMessage(), false);
            return;
        }
        a.isTrue("参与字集校验的 ASCII 串 ≥ 20 条（实测 " + checked + "）", checked >= 20);
        a.isTrue("全部 ASCII 串落在 ROM 字集内，违规：" + bad, bad.isEmpty());

        // ② 关掉中文 → 更多串走图块 → 白色字形像素必须变多（仅有 CHR 时可测）
        if (!RomAssets.available()) return;
        World zh = new World(71L);
        zh.debugJumpToStage(12);
        World en = new World(71L);
        en.debugJumpToStage(12);
        en.settings().setLanguageEnabled(false);
        int whiteZh = whitePixels(zh);
        int whiteEn = whitePixels(en);
        a.isTrue("英文模式白字像素 " + whiteEn + " > 中文模式 " + whiteZh
                + "（分区标题也进了 CHR）", whiteEn > whiteZh);
        a.isTrue("英文模式仍有图块字形 (" + whiteEn + ")", whiteEn > 0);
    }

    private static boolean isPureAscii(String v) {
        for (int i = 0; i < v.length(); i++) {
            if (v.charAt(i) > 0x7F) return false;
        }
        return true;
    }

    /** HUD 区里的纯白像素数——CHR 字形主体实测恒为 #FFFFFF（见 U8d）。 */
    private static int whitePixels(World w) {
        Renderer r = new Renderer();
        Dimension d = r.preferredSize();
        BufferedImage img = new BufferedImage(d.width, d.height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g0 = img.createGraphics();
        try {
            r.paint(g0, w, false);
        } finally {
            g0.dispose();
        }
        int x0 = Tuning.FIELD * Theme.SCALE;
        int n = 0;
        for (int y = 0; y < d.height; y++) {
            for (int x = x0; x < d.width; x++) {
                if ((img.getRGB(x, y) & 0xFFFFFF) == 0xFFFFFF) n++;
            }
        }
        return n;
    }

    private static String hex(Color c) {
        return String.format("#%02X%02X%02X", c.getRed(), c.getGreen(), c.getBlue());
    }
}
