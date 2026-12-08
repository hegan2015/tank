package ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.List;

import model.Bullet;
import model.Dir;
import model.Effect;
import model.EnemySpawner;
import model.GameState;
import model.Grid;
import model.PowerUp;
import model.Tank;
import model.TileType;
import model.Tuning;
import model.World;

/**
 * 全部绘制逻辑。
 *
 * <p><b>绘制顺序是规则的一部分</b>：草地排在坦克与子弹之后，才能实现
 * "坦克钻进草丛看不见"（需求 C5）。改顺序等于改规则，{@code UiSelfTest} 会失败。
 *
 * <p><b>专业感的三个来源</b>（都是可量化的，不靠"感觉好看"）：
 * <ol>
 *   <li><b>字号阶梓</b>：标题/区块/正文/注释各只有一档，全部取自 {@link Theme}，
 *       绘制代码里不允许出现字号字面量；</li>
 *   <li><b>统一的 8px 栅格</b>：内边距、行距、图标尺寸都取 {@code Theme.S1..S7}，
 *       所以元素能对齐——界面显得业余，八成是间距各自为政；</li>
 *   <li><b>分层与描边</b>：每个实体都有暗色轮廓（{@link Theme#UNIT_OUTLINE}），
 *       保证在砖墙/水面等复杂底色上仍然可辨，这是可读性而非装饰。</li>
 * </ol>
 */
public final class Renderer {

    /** 右侧 HUD 面板宽度（未缩放）。 */
    public static final int HUD_W = 56;

    /**
     * TITLE 画面的操作提示行。
     *
     * <p>按人数分两套：单人是纯粹的「方向键 + 空格」；双人则要说清
     * 「键盘左边的 WASD 组管屏幕左边的玩家、右边的方向键组管屏幕右边的玩家」。
     * 两组键位一句话挤不下，所以分成两个常量，宽度都由 U18 断言兜住。
     */
    public static final String TITLE_HINT_CONTROLS_1P = "方向键移动   空格/J 开火";
    public static final String TITLE_HINT_CONTROLS_2P = "左 WASD+F    右 方向键+空格";
    public static final String TITLE_HINT_KEYS = "P 暂停   M 静音   F1 调试   F4 设置";

    /**
     * HUD「操作」块的提示项，{键位, 动作}。
     *
     * <p>实测数据驱动的结论：原来每组排成上下两行，两行基线距只有 15px，
     * 而 15px 字号需要 ascent+descent=18px，**文字实际上下相碰 3px**；
     * 同时横向每行最宽仅 129px，而可用宽有 192px，白白闲置 63px。
     * 改成键位与动作并排后，纵向 5 行正好用满，横向也在余量内。
     */
    public static final String[][] HINTS = {
            {"方向键+空格", "单人·双人右"},
            {"WASD+F", "双人左·P1"},
            {"P", "暂停"},
            {"M", "静音"},
            {"F4", "设置"},
    };

    private final int s = Theme.SCALE;

    /**
     * ROM 真图块。拿不到 CHR 时 {@code isLoaded()} 为 false，各绘制函数据此
     * 回退到下面的矢量手绘——**两条通路必须共存**：仓库里不携带 ROM，
     * clone 下来没有 .nes 也得能跑（README 承诺纯 Java 可玩）。
     */
    private final RomArt romArt = new RomArt(RomAssets.chr());

    private final Font fontTitle = new Font(Font.MONOSPACED, Font.BOLD, Theme.FONT_TITLE);
    private final Font fontHead = new Font(Font.MONOSPACED, Font.BOLD, Theme.FONT_HEAD);
    private final Font fontBody = new Font(Font.MONOSPACED, Font.PLAIN, Theme.FONT_BODY);
    private final Font fontBodyBold = new Font(Font.MONOSPACED, Font.BOLD, Theme.FONT_BODY);
    private final Font fontLabel = new Font(Font.MONOSPACED, Font.PLAIN, Theme.FONT_LABEL);

    public Renderer() {
    }

    /** 按语义名取字体，供探针遍历检查字号下限。 */
    public Font fontFor(String name) {
        return switch (name) {
            case "title" -> fontTitle;
            case "big", "head" -> fontHead;
            case "mid", "body" -> fontBodyBold;
            default -> fontLabel;
        };
    }

    /** 供 UiSelfTest 使用。 */
    public Font fontMid() { return fontBodyBold; }

    /** 画布首选尺寸（含 HUD）。 */
    public Dimension preferredSize() {
        return new Dimension(Tuning.FIELD * s + HUD_W * s, Tuning.FIELD * s);
    }

    /** 战场区域（不含 HUD）。 */
    public Dimension fieldSize() {
        return new Dimension(Tuning.FIELD * s, Tuning.FIELD * s);
    }

    /** 总绘制入口。 */
    public void paint(Graphics2D g, World w, boolean showDebug) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        /*
         * 点阵图必须最近邻放大。Java2D 默认的双线性会把 8×8 的 2bpp 图块糊成一圈
         * 灰边，一眼就不像 FC；矢量形状不受此 hint 影响（走的是 STROKE_CONTROL）。
         */
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);

        drawBackdrop(g);
        drawTerrain(g, w);
        drawPowerUps(g, w);
        drawBullets(g, w);
        drawTanks(g, w);
        drawEffects(g, w);
        drawGrass(g, w);
        drawSpawnBlink(g, w);
        drawHud(g, w, showDebug);
        drawOverlay(g, w);
    }

    // ================================================================ 背景与地形

    private void drawBackdrop(Graphics2D g) {
        int fullW = Tuning.FIELD * s + HUD_W * s;
        int h = Tuning.FIELD * s;
        g.setColor(Theme.BG);
        g.fillRect(0, 0, fullW, h);

        // 战场极淡的 8px 栅格：给玩家"这是一张地图"的空间感，同时不抢实体注意力
        int cell = Tuning.CELL * s;
        g.setColor(new Color(255, 255, 255, 6));
        for (int x = 0; x <= Tuning.FIELD * s; x += cell) {
            g.drawLine(x, 0, x, h);
        }
        for (int y = 0; y <= h; y += cell) {
            g.drawLine(0, y, Tuning.FIELD * s, y);
        }

        // 战场四周内阴影，把注意力收进画面中央
        g.setPaint(new GradientPaint(0, 0, new Color(0, 0, 0, 90),
                0, Tuning.TILE * s * 2, new Color(0, 0, 0, 0)));
        g.fillRect(0, 0, Tuning.FIELD * s, Tuning.TILE * s * 2);
    }

    private void drawTerrain(Graphics2D g, World w) {
        int cell = Tuning.CELL * s;
        boolean rom = romArt.chr().isLoaded();
        for (int cy = 0; cy < Tuning.CELLS; cy++) {
            for (int cx = 0; cx < Tuning.CELLS; cx++) {
                byte t = w.grid().at(cx, cy);
                if (t == TileType.EMPTY || t == TileType.GRASS) continue;
                int px = cx * cell;
                int py = cy * cell;

                // 有 CHR 时先 blit 真图块；成功即完成该格，失败（无 ROM）走矢量。
                // 基地例外：它占 2×2 个大格（BASE_TILES），必须整体画一次，
                // 逐 cell blit 会把同一只鹰切成 4 份重复画（见 drawEagle）。
                if (rom && t != TileType.BASE && blitTerrain(g, t, px, py, cell, w.globalTime())) {
                    continue;
                }

                switch (t) {
                    case TileType.BRICK -> drawBrickCell(g, px, py, cell);
                    case TileType.STEEL -> drawSteelCell(g, px, py, cell);
                    case TileType.WATER -> drawWaterCell(g, px, py, cell, w.globalTime());
                    case TileType.ICE -> drawIceCell(g, px, py, cell);
                    case TileType.BASE -> drawBaseCell(g, px, py, cell, w);
                    default -> { }
                }
            }
        }

        /*
         * 基地被打爆后 grid 里的 BASE 已被清成 EMPTY（见 World.destroyBase），
         * 上面的循环自然画不出任何东西。原版此时由 Draw_Destroyed_HQ 把废墟 TSA
         * 直接写进 nametable（bc.asm:6677 调用、2185-2201 实现，坐标 X=$E/Y=$1A-$1B），
         * 所以这里同样要**脱离地形表**单独补一次废墟 blit。
         */
        if (rom && w.baseDestroyed()) {
            drawEagleRom(g, Grid.BASE_TX * Tuning.TILE * s, Grid.BASE_TY * Tuning.TILE * s,
                    Tuning.BASE_TILES * Tuning.TILE * s, true);
        }
    }

    /**
     * 用地形种类对应的 CHR 图块填一格；无 ROM 返回 false 让调用方回退。
     *
     * <p>水面特殊：**换调色板不换图块**（{@link NesPalette#waterPalette}），
     * 这是 ROM 的 {@code Swap_Pal_Colors} 机制。它按 {@code Frame_Counter AND $3F}
     * 在 0 与 {@code $20} 两处触发（bc.asm:721-736），换算成秒就是
     * 每 32 帧（0.533s）换一帧，不是逐帧闪——照抄才不像水。
     */
    private boolean blitTerrain(Graphics2D g, byte type, int px, int py, int pw, double time) {
        int[] out = new int[2];
        if (!RomArt.terrainTile(type, out)) {
            return false;   // BASE 等无单块对应
        }
        int[][] palette = NesPalette.levelPalette();
        if (type == TileType.WATER) {
            int parity = ((int) (time / Tuning.STEP / 32.0)) & 1;
            palette = NesPalette.waterPalette(parity);
        }
        g.drawImage(romArt.tile(out[0], out[1], palette, false), px, py, pw, pw, null);
        return true;
    }

    /**
     * 砖墙：每 8px 逻辑格画 2×2 块小砖。
     *
     * <p>为什么要画出砖缝而不是纯色块：需求 C2 要求"一炮打出缺口"，
     * 缺口是按 8px 格逐格消失的。没有砖缝，玩家看不出"打掉了一小块"，
     * 只会觉得墙在闪烁。砖缝是这条规则的可视化载体。
     */
    private void drawBrickCell(Graphics2D g, int px, int py, int pw) {
        g.setColor(Theme.BRICK_DARK);
        g.fillRect(px, py, pw, pw);

        int half = pw / 2;
        int gap = Math.max(1, s / 2);
        // 上下两排错缝砌法
        for (int row = 0; row < 2; row++) {
            int offset = (row % 2 == 0) ? 0 : -half / 2;
            for (int col = -1; col < 3; col++) {
                int bx = px + col * half + offset;
                int by = py + row * half;
                int bw = half - gap;
                int bh = half - gap;
                if (bx + bw <= px || bx >= px + pw) continue;
                int cx0 = Math.max(bx, px);
                int cx1 = Math.min(bx + bw, px + pw);

                g.setColor(Theme.BRICK);
                g.fillRect(cx0, by, cx1 - cx0, bh);
                // 顶部高光一条，制造立体
                g.setColor(Theme.BRICK_LIGHT);
                g.fillRect(cx0, by, cx1 - cx0, Math.max(1, s / 2));
            }
        }
    }

    private void drawSteelCell(Graphics2D g, int px, int py, int pw) {
        g.setColor(Theme.STEEL_DARK);
        g.fillRect(px, py, pw, pw);

        int inset = Math.max(2, pw / 6);
        g.setColor(Theme.STEEL);
        g.fillRect(px + inset, py + inset, pw - inset * 2, pw - inset * 2);

        // 左上高光 + 右下暗边 = 金属斜面
        g.setColor(Theme.STEEL_LIGHT);
        g.fillRect(px + inset, py + inset, pw - inset * 2, Math.max(1, inset / 2));
        g.fillRect(px + inset, py + inset, Math.max(1, inset / 2), pw - inset * 2);

        g.setColor(Theme.STEEL);
        int core = Math.max(2, inset);
        g.fillRect(px + inset * 2, py + inset * 2, pw - core * 4, pw - core * 4);
    }

    private void drawWaterCell(Graphics2D g, int px, int py, int pw, double time) {
        g.setColor(Theme.WATER_A);
        g.fillRect(px, py, pw, pw);

        // 两道错相波光，制造流动感（纯视觉，不影响碰撞）
        int phase = ((int) (time * 3)) % 2;
        g.setColor(Theme.WATER_B);
        int h = Math.max(2, pw / 8);
        g.fillRect(px, py + pw / 4 + phase * 2, pw, h);
        g.fillRect(px, py + pw * 3 / 4 - phase * 2, pw, h);
    }

    private void drawIceCell(Graphics2D g, int px, int py, int pw) {
        g.setColor(Theme.ICE);
        g.fillRect(px, py, pw, pw);
        g.setColor(new Color(0xFFFFFF, true));
        g.setColor(new Color(255, 255, 255, 170));
        g.setStroke(new BasicStroke(Math.max(1f, s / 2f)));
        g.drawLine(px + pw / 5, py + pw * 3 / 4, px + pw * 3 / 4, py + pw / 5);
        g.setColor(new Color(255, 255, 255, 90));
        g.drawLine(px + pw / 2, py + pw * 4 / 5, px + pw * 4 / 5, py + pw / 2);
    }

    /**
     * 基地：2×2 大格整体画一只老鹰。
     *
     * <p>只在"左上角 cell"触发一次性铺满，避免每格重画 4 遍。
     */
    private void drawBaseCell(Graphics2D g, int px, int py, int pw, World w) {
        // 基地占 BASE_TILES×BASE_TILES 个 tile，而 drawTerrain 是逐 cell 调用的。
        // 只在左上角那个 cell 画一次：否则每个 tile 都会各画一只老鹰，
        // 2×2 区域就变成 4 只重复小鹰拼起来的一大块。
        int cell = Tuning.CELL * s;
        int cellsPerTile = Tuning.TILE / Tuning.CELL;
        if (px / cell != Grid.BASE_TX * cellsPerTile
                || py / cell != Grid.BASE_TY * cellsPerTile) {
            return;
        }

        int bx = Grid.BASE_TX * Tuning.TILE * s;
        int by = Grid.BASE_TY * Tuning.TILE * s;
        int bw = Tuning.BASE_TILES * Tuning.TILE * s;

        // 有 CHR：直接 blit 原版鹰徽。图块号取自 bc.asm:3146-3147
        // （Naked_HQ_TSA_FirstLine=$C8,$CA / SecndLine=$C9,$CB），子调色板取 0，
        // 依据是同文件 2113-2114 写 nametable 后的 {@code AND #%111111}
        // 与注释 "HQ uses zero palette"。
        if (romArt.chr().isLoaded()) {
            drawEagleRom(g, bx, by, bw, false);
            return;
        }

        // 深色底托铺满整个逻辑区域，保证基地在任何背景上都可辨认；
        // 老鹰本身只占中间约八成，四周留白，避免整格被糊死显得笨重。
        g.setColor(Theme.BASE_DARK);
        g.fillRect(bx, by, bw, bw);

        int pad = bw * 9 / 100;
        int ix = bx + pad;
        int iy = by + pad;
        int iw = bw - pad * 2;

        g.setColor(Theme.BASE_BODY);
        g.fillRect(ix, iy, iw, iw);

        // 双翼（左右镜像）
        int[] xs = {ix + iw / 8, ix + iw * 3 / 8, ix + iw / 2};
        int[] ys = {iy + iw / 2, iy + iw / 8, iy + iw / 3};

        g.setColor(Theme.BASE_WING);
        int[] wingX = new int[6];
        int[] wingY = new int[6];
        for (int i = 0; i < 3; i++) {
            wingX[i] = xs[i];
            wingY[i] = ys[i];
        }
        for (int i = 2; i >= 0; i--) {
            wingX[5 - i] = ix + iw - (xs[i] - ix);
            wingY[5 - i] = ys[i];
        }
        g.fillPolygon(wingX, wingY, 6);

        // 身体与头
        g.setColor(Theme.BASE_BODY);
        g.fillRect(ix + iw * 3 / 8, iy + iw / 3, iw / 4, iw / 3);
        g.fillOval(ix + iw * 3 / 8, iy + iw / 8, iw / 4, iw / 4);

        // 喙
        g.setColor(Theme.BASE_WING);
        g.fillPolygon(
                new int[]{ix + iw / 2, ix + iw * 5 / 8, ix + iw / 2},
                new int[]{iy + iw / 5, iy + iw / 4, iy + iw / 3}, 3);
    }

    /**
     * 用 CHR 真图块画基地：完好是鹰徽，被毁是废墟。
     *
     * <p>原版这两态都是**背景层** nametable 图块，不是精灵：
     * <ul>
     *   <li>完好 {@code Naked_HQ_TSA}：{@code $C8,$CA / $C9,$CB}（bc.asm:3146-3147）；</li>
     *   <li>废墟 {@code DestroyedHQ_TSA}：{@code $CC,$CE / $CD,$CF}（bc.asm:3148-3149），
     *       由 {@code Draw_Destroyed_HQ}（bc.asm:2185-2201）在打爆基地时写进
     *       screen buffer（调用点 bc.asm:6677）。</li>
     * </ul>
     * 子调色板固定 0：写 nametable 后紧跟 {@code AND #%111111} 清掉高 2 位属性，
     * 原注释写明 "HQ uses zero palette"（bc.asm:2113-2114）。
     * 组 0 的四个槽即 {@code LevelPalette} 的 $0F/$17/$06/$00
     * （通用黑 / 橙黄 $9D5B00 / 暗红 $6C0600 / 灰 $666666，bc.asm:3438）。
     * 实测完好鹰徽只用到**槽 0、2、3**：拼出的 16×16 里 122 个非底色像素全落在
     * 暗红与灰上，没有一像素取槽 1（橙黄）。所以原版基地是**银灰带暗红**，
     * 既不是本项目早期矢量版的金色、也不是"黄鹰"的常见印象——
     * 金色只是无 ROM 时的回退造型（{@link RomAssets} 未命中时才会走到）。
     *
     * <p>尺寸：原版鹰占 2×2 个 8×8 图块（16×16 NES 像素），而本作基地是
     * 2×2 个大格（{@code BASE_TILES×TILE} = 32×32 逻辑像素），故按 {@code bw/16}
     * 整数倍放大 blit；渲染管线已开 NEAREST_NEIGHBOR，不会糊边。
     *
     * @param destroyed true 画废墟，false 画完好鹰徽
     */
    private void drawEagleRom(Graphics2D g, int bx, int by, int bw, boolean destroyed) {
        // tile 顺序：TL, TR, BL, BR —— 与 bc.asm 两行 TSA 的排布一致
        int[] tiles = RomArt.eagleTiles(destroyed);
        int[][] pal = NesPalette.levelPalette();
        int half = bw / 2;   // 一块 8×8 → half×half，即 2s 倍放大，与 bw=32s 自洽
        g.drawImage(romArt.tile(tiles[0], 0, pal, false), bx, by, half, half, null);
        g.drawImage(romArt.tile(tiles[1], 0, pal, false), bx + half, by, half, half, null);
        g.drawImage(romArt.tile(tiles[2], 0, pal, false), bx, by + half, half, half, null);
        g.drawImage(romArt.tile(tiles[3], 0, pal, false), bx + half, by + half, half, half, null);
    }

    /** 草地画在最上层，遮住钻进去的坦克（需求 C5）。 */
    private void drawGrass(Graphics2D g, World w) {
        int cell = Tuning.CELL * s;
        boolean rom = romArt.chr().isLoaded();
        for (int cy = 0; cy < Tuning.CELLS; cy++) {
            for (int cx = 0; cx < Tuning.CELLS; cx++) {
                if (w.grid().at(cx, cy) != TileType.GRASS) continue;
                int px = cx * cell;
                int py = cy * cell;

                /*
                 * 草用**背景**通路绘制（色号 0 画成不透明底色），这正好实现了需求
                 * C5「坦克钻进草丛看不见」——不透明的草盖在实体之上即可。
                 * 实测草块 64 像素里只有 4 个角是色号 0，其余全实心。
                 */
                if (rom) {
                    g.drawImage(romArt.tile(RomArt.grassTile(), RomArt.grassPalette()),
                            px, py, cell, cell, null);
                    continue;
                }

                // 底色必须是 GRASS：自测在格心采样，纹理不能盖住格心
                g.setColor(Theme.GRASS);
                g.fillRect(px, py, cell, cell);

                // 只在四角点缀草叶，避开格心
                g.setColor(Theme.GRASS_LIGHT);
                int tuft = Math.max(2, cell / 6);
                g.fillRect(px + tuft, py + tuft, tuft / 2, tuft);
                g.fillRect(px + cell - tuft * 2, py + cell - tuft * 2, tuft / 2, tuft);
            }
        }
    }

    // ================================================================ 实体

    private void drawTanks(Graphics2D g, World w) {
        int frame = currentFrame(w);
        for (Tank t : w.tanks()) {
            if (!t.alive) continue;
            drawTank(g, t, w.globalTime(), frame);
        }
    }

    /**
     * 世界时间 → NES 帧号。原版所有动画节拍都挂在 {@code Frame_Counter}
     * （NMI 60Hz）上，这里用 {@code globalTime / Tuning.STEP} 换算，
     * 保证 UI 层与 model 层的 SelfTest 断言同一套节拍。
     */
    private static int currentFrame(World w) {
        return (int) Math.floor(w.globalTime() / Tuning.STEP);
    }

    /**
     * 无敌护盾：原版是两帧交替的**力场精灵**（bc.asm:6010-6016），
     * 基址 $29、每 2 帧换一档（{@code AND #2} 再 ASL → +0/+4）。
     * 无 ROM 时退化为描边方框。
     */
    private void drawForceField(Graphics2D g, int x, int y, int size, int frameCounter) {
        if (romArt.chr().isLoaded()) {
            int tile = 0x29 + ((frameCounter >> 1) & 1) * 4;
            g.drawImage(romArt.sprite16(tile, 2, NesPalette.spritePalette()),
                    x, y, size, size, null);
            return;
        }
        if ((frameCounter >> 2) % 2 == 0) return;   // 无 ROM：保留闪烁感
        g.setColor(new Color(0x8AE9FF));
        g.setStroke(new BasicStroke(Math.max(2f, s * 0.8f)));
        g.drawRect(x - 1, y - 1, size + 2, size + 2);
    }

    private void drawTank(Graphics2D g, Tank t, double time, int frameCounter) {
        int size = Tuning.TANK_SIZE * s;
        int x = (int) Math.round(t.x * s);
        int y = (int) Math.round(t.y * s);

        /*
         * 有 ROM 就 blit 真图块。三条与原版同构的细节，缺一就不像：
         * ① 子调色板按 OperatingTank 取（玩家组 0/1、道具兵组 2↔3 交替、
         *    敌人查 TankType_Pal，bc.asm:5436-5470）——原版四种敌人里
         *    $80/$C0 与 $A0/$E0 的图形确实高度相似（实测汉明距离 15/256），
         *    区分它们的正是调色板，不是图形；
         * ② 图块号含 Track_Pos，履带两帧交替（bc.asm:5474-5477）；
         * ③ 无敌是**力场精灵**$29/$2D 每 2 帧换（bc.asm:6010-6016），
         *    不是自造的半透明圆环。
         */
        if (romArt.chr().isLoaded()) {
            int base = RomArt.tankTileBase(t.type, t.isPlayer);
            int pal = RomArt.tankPaletteGroup(t.isPlayer, t.playerIndex,
                    t.type == null ? 0 : t.type.ordinal(), t.powerUpCarrier, frameCounter);
            g.drawImage(romArt.tankSprite(base, t.dir.ordinal(), t.trackPos, pal),
                    x, y, size, size, null);
            if (t.isInvulnerable()) {
                drawForceField(g, x, y, size, frameCounter);
            }
            return;
        }

        Color body;
        Color dark;
        if (t.isPlayer) {
            // 双人同屏靠配色区分：玩家1 金黄、玩家2 青绿。
            if (t.playerIndex == 1) {
                body = Theme.PLAYER2_BODY;
                dark = Theme.PLAYER2_DARK;
            } else {
                body = Theme.PLAYER_BODY;
                dark = Theme.PLAYER_DARK;
            }
        } else {
            switch (t.type) {
                case FAST -> { body = Theme.ENEMY_FAST; dark = body.darker(); }
                case POWER -> { body = Theme.ENEMY_POWER; dark = body.darker(); }
                case ARMOR -> {
                    body = Theme.ARMOR_STAGES[t.type.armorColorStage(t.hp)];
                    dark = body.darker();
                }
                default -> { body = Theme.ENEMY_NORMAL; dark = body.darker(); }
            }
        }

        // 道具兵：2Hz 反色闪烁（需求 C15）
        if (t.powerUpCarrier && ((int) (time * Tuning.POWERUP_BLINK_HZ * 2)) % 2 == 1) {
            body = Theme.CARRIER_FLASH;
            dark = body.darker();
        }

        // 投影：让坦克"浮"在地形上，避免与砖墙糊成一片
        g.setColor(new Color(0, 0, 0, 110));
        g.fillRect(x + Math.max(1, s / 2), y + Math.max(1, s / 2), size, size);

        int track = Math.max(3, size / 5);
        boolean horiz = t.dir.isHorizontal();

        // 履带（含齿纹）
        g.setColor(dark);
        if (horiz) {
            g.fillRect(x, y, size, track);
            g.fillRect(x, y + size - track, size, track);
        } else {
            g.fillRect(x, y, track, size);
            g.fillRect(x + size - track, y, track, size);
        }
        g.setColor(Theme.UNIT_OUTLINE);
        int tooth = Math.max(2, track / 2);
        for (int i = tooth; i < size - tooth; i += tooth * 2) {
            if (horiz) {
                g.fillRect(x + i, y, Math.max(1, tooth / 2), track);
                g.fillRect(x + i, y + size - track, Math.max(1, tooth / 2), track);
            } else {
                g.fillRect(x, y + i, track, Math.max(1, tooth / 2));
                g.fillRect(x + size - track, y + i, track, Math.max(1, tooth / 2));
            }
        }

        // 车体
        int inset = track;
        int hx = horiz ? x : x + inset;
        int hy = horiz ? y + inset : y;
        int hw = horiz ? size : size - inset * 2;
        int hh = horiz ? size - inset * 2 : size;

        g.setPaint(new GradientPaint(hx, hy, body.brighter(), hx, hy + hh, body));
        g.fillRect(hx, hy, hw, hh);

        // 车体轮廓
        g.setColor(Theme.UNIT_OUTLINE);
        g.setStroke(new BasicStroke(Math.max(1f, s / 2f)));
        g.drawRect(hx, hy, hw, hh);

        // 炮塔
        int cxs = x + size / 2;
        int cys = y + size / 2;
        int turret = Math.max(6, size * 2 / 5);
        g.setPaint(new GradientPaint(cxs - turret / 2, cys - turret / 2, body.brighter(),
                cxs + turret / 2, cys + turret / 2, body.darker()));
        g.fillOval(cxs - turret / 2, cys - turret / 2, turret, turret);
        g.setColor(Theme.UNIT_OUTLINE);
        g.drawOval(cxs - turret / 2, cys - turret / 2, turret, turret);

        // 炮管
        int barrelLen = size / 2;
        int barrelW = Math.max(3, size / 7);
        g.setColor(body.brighter());
        switch (t.dir) {
            case UP -> g.fillRect(cxs - barrelW / 2, y, barrelW, barrelLen);
            case DOWN -> g.fillRect(cxs - barrelW / 2, cys, barrelW, barrelLen);
            case LEFT -> g.fillRect(x, cys - barrelW / 2, barrelLen, barrelW);
            case RIGHT -> g.fillRect(cxs, cys - barrelW / 2, barrelLen, barrelW);
        }

        // 无敌：脉冲护盾环
        if (t.isInvulnerable() && ((int) (time * 12)) % 2 == 0) {
            g.setColor(new Color(0x8AE9FF));
            g.setStroke(new BasicStroke(Math.max(2f, s * 0.8f)));
            g.draw(new Ellipse2D.Double(x - 2, y - 2, size + 4, size + 4));
        }
    }

    /** 子弹视觉边长（单位=1，渲染时 ×SCALE）。小于碰撞盒 6：判定宽容，观感更精细。 */
    private static final int BULLET_DRAW_UNITS = 4;

    private void drawBullets(Graphics2D g, World w) {
        int bs = BULLET_DRAW_UNITS * s;
        boolean rom = romArt.chr().isLoaded();
        for (Bullet b : w.bullets()) {
            if (!b.alive) continue;
            Color core = b.fromPlayer ? Theme.BULLET_PLAYER : Theme.BULLET_ENEMY;
            // b.x/b.y 是碰撞盒左上角；绘制以中心为基准，否则光晕会偏移半身位。
            double half = Tuning.BULLET_SIZE / 2.0;
            int cx = (int) Math.round((b.x + half) * s);
            int cy = (int) Math.round((b.y + half) * s);
            boolean horiz = b.dir == Dir.LEFT || b.dir == Dir.RIGHT;

            if (rom) {
                /*
                 * ROM 的子弹是 **8×16**（bc.asm:4396-4405 的 Indexed_SaveSpr 只调一次
                 * SaveSprTo_SprBuffer，注释 "Resets one 8x16 sprite"），弹头画在
                 * 这一列的**正中**（实测 $B1/$B3/$B5/$B7 的非零像素都在 row 6-9）。
                 * 故以碰撞盒中心对齐精灵中心：水平方向仍是 8 宽，这是原版的样子。
                 * 恒用精灵组 2 —— asm 里写死 STA TSA_Pal,#2（5709-5710）。
                 */
                g.drawImage(romArt.bulletSprite(b.dir.ordinal()),
                        cx - 4 * s, cy - 8 * s, 8 * s, 16 * s, null);
                continue;
            }

            // 沿飞行方向拉长，横向 2:1，纵向 1:2 —— 静止也能看出弹道朝向
            int len = horiz ? bs * 2 : bs;
            int wid = horiz ? bs : bs * 2;

            // 外发光：暗底上才看得清弹道
            g.setColor(new Color(Theme.BULLET_GLOW.getRed(), Theme.BULLET_GLOW.getGreen(),
                    Theme.BULLET_GLOW.getBlue(), 90));
            g.fillOval(cx - len, cy - wid, len * 2, wid * 2);

            // 弹体
            g.setColor(core);
            g.fillOval(cx - len / 2, cy - wid / 2, len, wid);
            // 弹头高光
            g.setColor(new Color(255, 255, 255, 220));
            int dot = Math.max(2, bs / 2);
            g.fillOval(cx - dot / 2, cy - dot / 2, dot, dot);
        }
    }

    private void drawPowerUps(Graphics2D g, World w) {
        int size = Tuning.TANK_SIZE * s;
        boolean rom = romArt.chr().isLoaded();
        for (PowerUp p : w.powerUps()) {
            if (!p.alive) continue;
            if (p.life < Tuning.POWERUP_LIFETIME * 0.25 && !p.blinkOn(w.globalTime())) continue;

            int x = (int) Math.round(p.x * s);
            int y = (int) Math.round(p.y * s);

            if (rom) {
                /*
                 * ROM 里道具本身就是「带方框的 16×16 卡片」，实测 $81/$85/$89/$8D/
                 * $91/$95 六张外圈都是完整边框，所以不需要再叠一层自绘底卡。
                 * 原版还按 Frame_Counter AND #8 每 8 帧闪一次（bc.asm:5965-5967），
                 * 闪烁照抄，不另加发光。恒精灵组 2（bc.asm:5976）。
                 */
                if ((currentFrame(w) & 8) != 0) {
                    g.drawImage(romArt.bonusSprite(RomArt.bonusNumber(p.type)),
                            x, y, size, size, null);
                }
                continue;
            }

            // 卡片底 + 发光边
            g.setColor(new Color(0, 0, 0, 120));
            g.fillRoundRect(x + 2, y + 2, size, size, 10, 10);
            g.setColor(Theme.POWERUP_BG);
            g.fillRoundRect(x, y, size, size, 10, 10);
            g.setColor(Theme.POWERUP_EDGE);
            g.setStroke(new BasicStroke(Math.max(2f, s * 0.7f)));
            g.drawRoundRect(x + 1, y + 1, size - 2, size - 2, 10, 10);

            drawPowerUpIcon(g, p, x, y, size);
        }
    }

    /** 每个道具画一个可辨识的符号，不依赖字体（避免缺字形变成方块）。 */
    private void drawPowerUpIcon(Graphics2D g, PowerUp p, int x, int y, int size) {
        int cx = x + size / 2;
        int cy = y + size / 2;
        int r = size / 3;
        g.setColor(Theme.HUD_ACCENT);
        g.setStroke(new BasicStroke(Math.max(2f, s), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

        switch (p.type) {
            case STAR -> {
                int[] px = new int[10];
                int[] py = new int[10];
                for (int i = 0; i < 10; i++) {
                    double ang = -Math.PI / 2 + i * Math.PI / 5;
                    int rad = (i % 2 == 0) ? r : r / 2;
                    px[i] = cx + (int) (Math.cos(ang) * rad);
                    py[i] = cy + (int) (Math.sin(ang) * rad);
                }
                g.fillPolygon(px, py, 10);
            }
            case GRENADE -> {
                g.fillOval(cx - r * 2 / 3, cy - r / 3, r * 4 / 3, r * 4 / 3);
                g.fillRect(cx - r / 6, cy - r * 2 / 3, r / 3, r / 2);
            }
            case HELMET -> {
                g.fillArc(cx - r, cy - r, r * 2, r * 2, 0, 180);
                g.fillRect(cx - r, cy, r * 2, Math.max(2, r / 4));
            }
            case CLOCK -> {
                g.drawOval(cx - r, cy - r, r * 2, r * 2);
                g.drawLine(cx, cy, cx, cy - r * 3 / 4);
                g.drawLine(cx, cy, cx + r / 2, cy);
            }
            case SHOVEL -> {
                g.drawLine(cx - r / 2, cy + r / 2, cx + r / 2, cy - r / 2);
                g.fillRect(cx + r / 4, cy - r * 3 / 4, r / 2, r / 2);
            }
            case TANK -> tinyTank(g, cx - r, cy - r, r * 2, Theme.PLAYER_BODY);
            default -> g.fillOval(cx - r / 2, cy - r / 2, r, r);
        }
    }

    private void drawEffects(Graphics2D g, World w) {
        boolean rom = romArt.chr().isLoaded();
        for (Effect e : w.effects()) {
            if (!e.alive()) continue;
            double a = e.alpha();
            Color c = Theme.rgb(e.rgb);

            int x = (int) Math.round(e.x * s);
            int y = (int) Math.round(e.y * s);

            if (rom && (e.kind == Effect.Kind.EXPLOSION || e.kind == Effect.Kind.HQ_EXPLOSION)) {
                /*
                 * 原版爆炸是**中心坐标不变、只换图块**（bc.asm:5249-5263），
                 * 故这里以中心换算左上角：16×16 精灵的左上 = 中心 − 8。
                 * 帧数：普通爆炸 3 帧（$F1/$F5/$F9），基地 5 帧
                 * （后两帧 32×32，bc.asm:6163-6189 摆四颗 16×16）。
                 */
                if (e.kind == Effect.Kind.EXPLOSION) {
                    int frames = 3;
                    int f = Math.min(frames - 1, (int) ((1 - a) * frames));
                    g.drawImage(romArt.explosionSprite(f),
                            x - 8 * s, y - 8 * s, 16 * s, 16 * s, null);
                } else {
                    drawHqExplosion(g, x, y, a);
                }
                continue;
            }

            switch (e.kind) {
                case EXPLOSION, HQ_EXPLOSION -> {
                    // 三层：外焰 → 内焰 → 白心，比单个圆更有爆发感
                    int outer = (int) ((1 - a) * Tuning.TILE * s * 1.2);
                    paintCircle(g, x, y, Math.max(4, outer), c, a);
                    paintCircle(g, x, y, Math.max(2, outer * 2 / 3), Theme.SPARK_WARM, a * 0.9);
                    paintCircle(g, x, y, Math.max(1, outer / 3), Theme.SPARK_HOT, a * 0.85);
                }
                case DEBRIS -> {
                    int d = Math.max(2, (int) (a * s * 1.5));
                    g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(),
                            clampAlpha(a)));
                    g.fillRect(x, y, d, d);
                }
                case SPARK -> {
                    int rr = Math.max(2, (int) (a * s * 2));
                    g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), clampAlpha(a)));
                    g.fillOval(x - rr, y - rr, rr * 2, rr * 2);
                }
                case PICKUP -> {
                    int rr = (int) ((1 - a) * Tuning.TANK_SIZE * s);
                    g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), clampAlpha(a)));
                    g.setStroke(new BasicStroke(Math.max(2f, s * 0.8f)));
                    g.drawOval(x - rr / 2, y - rr / 2, Math.max(4, rr), Math.max(4, rr));
                }
            }
        }
    }

    /**
     * 基地被毁的五帧：前 3 帧 16×16 原地，后 2 帧 32×32。
     *
     * <p>32×32 在原版由 {@code Draw_BigExplode}（bc.asm:6163-6189）分四颗
     * 16×16 拼成，坐标是 HQ 中心的 ±8 像素（$70/$80 × $D0/$E0），基址
     * $D1/$D5/$D9/$DD；第 5 帧再整体 +$10（{@code HQExplode_SprBase}，
     * bc.asm:6142/6153）。这里照抄四颗的摆法。
     */
    private void drawHqExplosion(Graphics2D g, int cx, int cy, double alpha) {
        int f = Math.min(4, (int) ((1 - alpha) * 5));
        if (f < 3) {
            g.drawImage(romArt.explosionSprite(f),
                    cx - 8 * s, cy - 8 * s, 16 * s, 16 * s, null);
            return;
        }
        int base = 0xD1 + (f == 4 ? 0x10 : 0);
        int[][] pal = NesPalette.spritePalette();
        // 四颗的相对位置：左上、右上、左下、右下（bc.asm:6166-6185）
        int[][] offs = {{-8, -8}, {8, -8}, {-8, 8}, {8, 8}};
        for (int k = 0; k < 4; k++) {
            g.drawImage(romArt.sprite16(base + k * 4, 3, pal),
                    cx + offs[k][0] * s, cy + offs[k][1] * s, 16 * s, 16 * s, null);
        }
    }

    private void paintCircle(Graphics2D g, int x, int y, int r, Color c, double a) {
        g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), clampAlpha(a)));
        g.fillOval(x - r, y - r, r * 2, r * 2);
    }

    private static int clampAlpha(double a) {
        return (int) Math.max(0, Math.min(255, a * 255));
    }

    /** 生成点预警：闪烁方框 + 四角标记，给出"敌人即将出现"的明确信号。 */
    private void drawSpawnBlink(Graphics2D g, World w) {
        EnemySpawner sp = w.spawner();
        if (sp == null || sp.activeSpot() == null) return;

        int size = Tuning.SPAWN_TILES * Tuning.TILE * s;
        int x = (int) (sp.activeSpot().x() * s);
        int y = (int) (sp.activeSpot().y() * s);

        if (romArt.chr().isLoaded()) {
            /*
             * 原版出场是**四档星芒缩放**（$A1/$A5/$A9/$AD，实测非零像素
             * 21→33→45→61 递增），且 8 帧一轮往复
             * （bc.asm:1081「Outputs 8 different respawn animation frames」，
             * 由 {@code LDA #3 / SEC / SBC Counter} 再 {@code ASL ASL} 得
             * 0/4/8/12 的偏移，bc.asm:1096-1119）。所以不是"闪一下就没了"，
             * 而是先胀后缩的连续闪烁 —— 照抄才像原版。
             */
            int c = currentFrame(w) % 8;
            int step = c < 4 ? c : 7 - c;
            g.drawImage(romArt.respawnSprite(step), x, y, size, size, null);
            return;
        }

        if (((int) (w.globalTime() * 8)) % 2 == 0) return;

        g.setColor(new Color(Theme.HUD_ACCENT.getRed(), Theme.HUD_ACCENT.getGreen(),
                Theme.HUD_ACCENT.getBlue(), 60));
        g.fillRect(x, y, size, size);

        g.setColor(Theme.HUD_ACCENT);
        g.setStroke(new BasicStroke(Math.max(2f, s * 0.7f)));
        int arm = size / 4;
        g.drawLine(x, y, x + arm, y);
        g.drawLine(x, y, x, y + arm);
        g.drawLine(x + size, y, x + size - arm, y);
        g.drawLine(x + size, y, x + size, y + arm);
        g.drawLine(x, y + size, x + arm, y + size);
        g.drawLine(x, y + size, x, y + size - arm);
        g.drawLine(x + size, y + size, x + size - arm, y + size);
        g.drawLine(x + size, y + size, x + size, y + size - arm);
    }

    // ================================================================ HUD

    private void drawHud(Graphics2D g, World w, boolean showDebug) {
        int ox = Tuning.FIELD * s;
        int height = Tuning.FIELD * s;
        int wpx = HUD_W * s;

        g.setColor(Theme.HUD_BG);
        g.fillRect(ox, 0, wpx, height);
        // 左缘高光，把面板与战场分开
        g.setColor(Theme.HUD_EDGE);
        g.fillRect(ox, 0, Math.max(1, s / 2), height);

        int pad = Theme.S5;
        int x = ox + pad;
        int innerW = wpx - pad * 2;

        // ---- 排版度量
        // 先算每块的内容高度，再把剩余空间均摊成"块间距"。不做这一步的话，
        // 内容会从顶部一路堆下来，底部拖出一条大空白带，面板看起来上挤下空。
        // 探针用"最大垂直空白带"和"垂直填充率"两个数字卡这一点。
        int perRow = 5;
        int iconSize = Theme.px(12);
        int iconGap = Theme.px(4);
        int rows = (Tuning.ENEMY_PER_STAGE + perRow - 1) / perRow;
        int lifeIcon = Theme.px(14);
        int lifeGap = Theme.px(2);
        int starR = Theme.px(6);
        int starStep = Theme.px(14);
        int lineH = Theme.px(10);
        int barH = Theme.px(6);
        // 行距按"不碰字"定：15px 字号需要 18px 才不重叠，这里各留 3~6px 余量。
        // 原来操作块两行只隔 15px，比字高还小，文字实际是相碰的。
        int itemLine = Theme.px(16);
        int hintStep = Theme.px(18);

        // 道具块高度按实际状态算：无效果占 1 行，每个生效状态各加 1 行。
        // 固定占两行会白留一条 ~20px 空带——这正是"上挤下空"观感的直接来源。
        boolean frozen = w.freezeTimer() > 0;
        boolean shovel = w.shovelTimer() > 0;
        int itemLines = Math.max(1, (frozen ? 1 : 0) + (shovel ? 1 : 0));

        FontMetrics fmLabel = g.getFontMetrics(fontLabel);
        FontMetrics fmHead = g.getFontMetrics(fontHead);
        int secH = fmLabel.getHeight() + Theme.S3;

        int titleH = fmLabel.getHeight() + Theme.S2 + 1;
        // 各段高度只算"自身内容"，段与段的间隔统一由 blockGap 承担。
        // 段尾再补 S4/S3 会和 blockGap 叠成一条超宽白带（实测 32px）。
        int radarH = secH + rows * (iconSize + iconGap);
        int stageH = secH + fmHead.getHeight();
        int lifeH = secH + lifeIcon * w.playerCount() + lineH * (w.playerCount() - 1);
        int starH = secH + Theme.px(16) * w.playerCount();
        int progH = secH + Theme.px(14) + barH + Theme.S4 + lineH;
        int itemH = secH + itemLine * itemLines;
        // 操作提示并排成单行：5 组各占一个 hintStep，末行再补一个行高
        int hintH = secH + hintStep * (HINTS.length - 1) + fmLabel.getHeight();
        // 分数区三行的基线必须按字体度量自下而上堆叠。
        // 原来写成 by-S5-S4 / by-S4 / by，全是间距常量拼的、没一处对照字高，
        // 结果「分数」与大分数重叠 7px、大分数与「最高」重叠 8px，
        // 「最高」还越出面板底 4px（实测）。下面改成由度量反推基线。
        int scoreGap = Theme.S3;
        int[] scoreBase = scoreBaselines(fmLabel, fmHead, height - pad, scoreGap);
        int scoreH = scoreBlockHeight(fmLabel, fmHead, scoreGap);

        int contentH = radarH + stageH + lifeH + starH + progH + itemH + hintH;
        // 预留分数块以及两块卡片之间、卡片下沿的留白，否则状态卡片会盖到分数卡片上
        // （实测重叠 14px：statusH 多加了 S4，而 availH 没给卡片间隙留位置）。
        int availH = height - pad * 2 - titleH - scoreH - Theme.S4 - Theme.S3;
        // 7 个间隙：标题后 1 个 + 七个分区之间 6 个。
        // 不设上限：一旦封顶，用不掉的余量会全部堆在最后一块与贴底分数区之间，
        // 形成一条 40px+ 的空带（实测 y=732×44px）。均摊才是"上紧下不漏"。
        int blockGap = Math.max(0, (availH - contentH) / 7);

        int y = pad;

        // ---- 卡片底：把"状态"与"分数"分成两块，制造层次
        // HUD_CARD 比面板底色略亮，分组才能一眼可辨——这个令牌早就定义了却一直
        // 没用上，HUD 因此是一整片平色，缺乏层次。卡片只向外扩 pad/2，
        // 不压缩文字可用宽度（HUD 仅 224px，横向一点都压不得）。
        int cardX = ox + pad / 2;
        int cardW = wpx - pad;
        int radius = Theme.px(8);
        // 两张卡片之间的间隙固定为 S3：状态卡片的底边由分数卡片反推，
        // 这样道具行数变化（冻结/护墙）导致内容变高时，间隙也不会被挤成 0。
        int scoreTop = height - pad - scoreH - Theme.S3;
        int statusTop = pad + titleH + blockGap - Theme.S2;
        int statusH = scoreTop - Theme.S3 - statusTop;
        g.setColor(Theme.HUD_CARD);
        g.fill(new RoundRectangle2D.Double(cardX, statusTop, cardW, statusH, radius, radius));
        g.fill(new RoundRectangle2D.Double(
                cardX, scoreTop, cardW, scoreH + Theme.S4, radius, radius));

        // ---- 标题
        g.setColor(Theme.HUD_ACCENT);
        // "BATTLE CITY" 全 ASCII，11 字符 * 16 = 176 ≤ innerW，可整串走 CHR；
        // 若换更大档位（GLYPH_BIG=24 → 264px）就会溢出，届时必须回退矢量。
        drawAscii(g, "BATTLE CITY", fontLabel, Theme.HUD_ACCENT, x,
                y + fmLabel.getAscent(), GLYPH_SMALL);
        y += fmLabel.getHeight() + Theme.S2;
        g.setColor(Theme.HUD_RULE);
        g.fillRect(x, y, innerW, 1);
        y += blockGap;

        // ---- 敌方残存（雷达网格）
        y = section(g, x, y, innerW, "敌方残存");
        int remaining = Math.max(0, w.enemiesRemaining());
        /*
         * 有 CHR 时用 ROM 自己的 $6A 图标（RomArt.reinforceIcon，16×8 双块），
         * 它是 asm 里唯一有明确出处的 HUD 图标：Reinforcement_Icons
         * （probe/bc.asm:3131）。矢量版 tinyTank 保留作无 ROM 回退。
         * 纵向在 iconSize 高的槽位里居中，宽度不变，所以 perRow/行高都不用改。
         */
        boolean romIcon = romArt.chr().isLoaded();
        int iconH = iconSize / 2;   // $6A 是 16×8，宽:高 = 2:1
        for (int i = 0; i < Tuning.ENEMY_PER_STAGE; i++) {
            int ix = x + (i % perRow) * (iconSize + iconGap);
            int iy = y + (i / perRow) * (iconSize + iconGap);
            if (i < remaining) {
                if (romIcon) {
                    g.drawImage(romArt.reinforceIcon(), ix, iy + (iconSize - iconH) / 2,
                            iconSize, iconH, null);
                } else {
                    tinyTank(g, ix, iy, iconSize, Theme.ENEMY_NORMAL);
                }
            } else {
                g.setColor(Theme.HUD_RULE);
                if (romIcon) {
                    // 空位用同尺寸的方框，才能和 CHR 图标排成整齐的网格
                    g.drawRect(ix, iy + (iconSize - iconH) / 2, iconSize, iconH);
                } else {
                    g.drawRect(ix + 1, iy + iconSize / 3, iconSize - 2, iconSize / 2);
                }
            }
        }
        y += rows * (iconSize + iconGap) + blockGap;

        // ---- 关卡
        y = section(g, x, y, innerW, "关卡");
        g.setColor(Theme.HUD_TEXT);
        String stageStr = String.valueOf(w.stage());
        drawAscii(g, stageStr, fontHead, Theme.HUD_TEXT, x,
                y + fmHead.getAscent(), GLYPH_BIG);
        g.setColor(Theme.HUD_FAINT);
        /*
         * 后缀的起点必须让开主数字。矢量版字号 20px、等宽 charWidth=12，两位数
         * 已占到 24px，而原来写死的偏移只有 Theme.S6=21px，本身就压字 3px；
         * CHR 版一档 24px，两位数占 48px，再沿用 S6 会整串叠在一起。
         * 故取「主数字实际宽度」与「至少留 S6」的较大者。
         */
        int stageSuffixX = x + Math.max(Theme.S6,
                Math.max(fmHead.charWidth('0'), GLYPH_BIG) * stageStr.length());
        drawAscii(g, "/ " + Tuning.STAGE_COUNT, fontLabel, Theme.HUD_FAINT,
                stageSuffixX, y + fmHead.getAscent(), GLYPH_SMALL);
        y += fmHead.getHeight() + blockGap;

        // ---- 命
        y = section(g, x, y, innerW, "命");
        for (int pi = 0; pi < w.playerCount(); pi++) {
            Color body = pi == 1 ? Theme.PLAYER2_BODY : Theme.PLAYER_BODY;
            int lives = w.lives(pi);
            int shown = Math.min(Math.max(0, lives), 5);
            for (int i = 0; i < shown; i++) {
                tinyTank(g, x + i * (lifeIcon + lifeGap), y, lifeIcon, body);
            }
            if (lives > 5) {
                g.setFont(fontLabel);
                g.setColor(Theme.HUD_DIM);
                g.drawString("+" + (lives - 5), x + 5 * (lifeIcon + lifeGap), y + lifeIcon);
            }
            y += lifeIcon;
            if (pi < w.playerCount() - 1) y += lineH;
        }
        y += blockGap;

        // ---- 星级
        y = section(g, x, y, innerW, "星级");
        for (int pi = 0; pi < w.playerCount(); pi++) {
            int star = w.star(pi);
            for (int i = 0; i < Tuning.STAR_MAX; i++) {
                drawStar(g, x + i * starStep + starR + 1, y + starR + 1, starR, i < star);
            }
            y += Theme.px(16);
        }
        // 每段末尾都要吃掉一个 blockGap，否则这一段会贴着下一段。
        // 以前这里漏了，缺的 23px 全堆到卡片底部，实测形成 51px 死白带
        // （UiProbe 的门槛是 3 行字高 = 45px）。
        y += blockGap;

        // ---- 进程（击杀进度 + 场上敌数）
        y = section(g, x, y, innerW, "进程");
        int stageTotal = Math.max(1, Tuning.ENEMY_PER_STAGE);
        int killed = (w.spawner() == null ? 0 : w.spawner().killed());
        double ratio = Math.min(1.0, killed / (double) stageTotal);
        g.setColor(Theme.HUD_TEXT);
        // "12 / 20" 全是可放行字符（含空格与斜杠 $2F），6~7 字符 * 16 = 112 ≤ 192
        drawAscii(g, killed + " / " + stageTotal, fontLabel, Theme.HUD_TEXT,
                x, y + lineH, GLYPH_SMALL);
        int barY = y + Theme.px(14);
        g.setColor(Theme.HUD_RULE);
        g.fillRect(x, barY, innerW, barH);
        g.setColor(Theme.HUD_ACCENT);
        g.fillRect(x, barY, (int) (innerW * ratio), barH);
        g.setColor(Theme.HUD_EDGE);
        g.drawRect(x, barY, innerW, barH);
        y = barY + barH + Theme.S4;

        // drawAscii 走 CHR 分支时不会改 Graphics 的字体，凡是后面还要 drawString
        // 的地方都必须自己 setFont，否则继承到不确定的上一档字体。
        g.setFont(fontLabel);
        g.setColor(Theme.HUD_DIM);
        g.drawString("场上 " + w.enemiesAlive(), x, y + lineH);
        y = y + lineH + blockGap;

        // ---- 道具状态（高度按实际状态：无效果时画占位符占 1 行）
        int itemTop = section(g, x, y, innerW, "道具");
        int itemY = itemTop;
        if (frozen) {
            g.setColor(Theme.ENEMY_FAST);
            g.drawString(String.format("冻结 %.1fs", w.freezeTimer()), x, itemY + lineH);
            itemY += itemLine;
        }
        if (shovel) {
            g.setColor(Theme.STEEL_LIGHT);
            g.drawString(String.format("护墙 %.1fs", w.shovelTimer()), x, itemY + lineH);
            itemY += itemLine;
        }
        if (!frozen && !shovel) {
            g.setColor(Theme.HUD_FAINT);
            g.drawString("—", x, itemTop + lineH);
        }
        y = itemTop + itemLine * itemLines + blockGap;

        // ---- 操作提示（键位与动作并排单行，见 HINTS 的注释）
        y = section(g, x, y, innerW, "操作");
        g.setFont(fontLabel);
        // 键位列按最宽的一项对齐，动作列才不会参差不齐
        int keyColW = 0;
        for (String[] h : HINTS) keyColW = Math.max(keyColW, fmLabel.stringWidth(h[0]));
        keyColW += Theme.S3;
        for (String[] h : HINTS) {
            g.setColor(Theme.HUD_DIM);
            g.drawString(h[0], x, y + lineH);
            g.setColor(Theme.HUD_FAINT);
            g.drawString(h[1], x + keyColW, y + lineH);
            y += hintStep;
        }

        // ---- 分数（贴底）
        // 三行基线来自 scoreBaselines，行距等于真实字高，不会相碰也不会漏出面板底。
        g.setFont(fontLabel);
        g.setColor(Theme.HUD_DIM);
        g.drawString("分数", x, scoreBase[0]);

        g.setColor(Theme.HUD_TEXT);
        // 大分数是纯 ASCII，走 CHR；8 位数加千分位共 9 字符 = 216px > 192px 时
        // 由 drawAscii 的宽度闸门整串回退矢量，不会画到面板外。
        drawAscii(g, formatScore(w.score()), fontHead, Theme.HUD_TEXT, x,
                scoreBase[1], GLYPH_BIG);

        g.setFont(fontLabel);
        g.setColor(Theme.HUD_FAINT);
        /*
         * ROM 里没有中文字块，所以「最高」这串必须拆开：汉字继续用矢量字体，
         * 后面的数字仍走 CHR。偏移用矢量实测宽，不能用字符数乘算——汉字在
         * MONOSPACED 下是双宽，按 length 算会少让一位、造成叠字。
         */
        String hiLabel = "最高 ";
        g.drawString(hiLabel, x, scoreBase[2]);
        drawAscii(g, formatScore(w.highScore()), fontLabel, Theme.HUD_FAINT,
                x + fmLabel.stringWidth(hiLabel), scoreBase[2], GLYPH_SMALL);

        if (showDebug) {
            g.setColor(Theme.HUD_DIM);
            drawAscii(g, "60 fps", fontLabel, Theme.HUD_DIM, x,
                    pad + fmLabel.getHeight(), GLYPH_SMALL);
        }
    }

    /**
     * 分数块三行的基线，自下而上按字体度量堆叠。
     *
     * <p>「最高」是最后一行，它的 descent 底必须正好落在 {@code bottom} 上；
     * 往上每行退「上一行 descent + gap + 本行 ascent」。这样行距永远等于
     * 真实字高，不会像写死间距常量那样在换字号后悄悄重叠。
     *
     * @return {@code [「分数」基线, 大分数基线, 「最高」基线]}
     */
    private static int[] scoreBaselines(FontMetrics label, FontMetrics head, int bottom, int gap) {
        int b2 = bottom - label.getDescent();                       // 「最高」
        int b1 = b2 - label.getAscent() - gap - head.getDescent();   // 大分数
        int b0 = b1 - head.getAscent() - gap - label.getDescent();   // 「分数」
        return new int[] {b0, b1, b2};
    }

    /** 分数块总高：从第一行字顶到最后一行字底，不含额外留白。 */
    private static int scoreBlockHeight(FontMetrics label, FontMetrics head, int gap) {
        // 字顶到字底 = 三行字高 + 两处行间 gap
        return label.getAscent() + label.getDescent()          // 「分数」整行
                + gap + head.getAscent() + head.getDescent()   // 大分数整行
                + gap + label.getAscent() + label.getDescent(); // 「最高」整行
    }

    /**
     * HUD 字形的网格边长（屏幕像素）。必须是 8 的整数倍——NES 图块是 8×8，
     * 非整数倍放大即便有 NEAREST_NEIGHBOR 也会丢行。
     *
     * <ul>
     *   <li>{@code GLYPH_BIG=24}：对应 fontHead（字盒 24px）。7 字符的
     *       {@code "999,999"} 占 168px，落在可用宽
     *       {@code HUD_W*SCALE - 2*S5 = 192} 内。</li>
     *   <li>{@code GLYPH_SMALL=16}：对应 fontLabel（字盒 18px）。11 字符的
     *       "BATTLE CITY" 占 176px ≤ 192。</li>
     * </ul>
     * 换档位前先重算这两条不等式；超宽由 {@link #drawAscii} 的 limitX 闸门
     * 自动整串回退矢量，不会画到面板外。
     */
    private static final int GLYPH_BIG = 24;
    private static final int GLYPH_SMALL = 16;

    /**
     * 用 ROM 的 CHR 字形画一串 ASCII，串里只要有一个字块 ROM 没有就**整串**
     * 退回矢量字体（混用两种字形比统一用矢量更难看）。
     *
     * <p>原版 HUD 不走精灵，而是把字符串原样写进背景 nametable：
     * {@code String_to_Screen_Buffer}（bc.asm:3602-3622）中间没有任何码表转换，
     * 而本 ROM 的 PT1 里 tile 号等于 ASCII 码，故 {@link RomArt#glyph} 直接取块。
     *
     * <p>纵向对齐**沿用调用点原有的基线**，不改 {@link #scoreBaselines} 与
     * {@code section} 的排版：字形在 8×8 块内的墨迹实测只占 row 0..6（row 7 全空，
     * 十个数字逐一 dump 过），所以顶边取 {@code 基线 - 7*px/8} 就能让图块墨迹正好
     * 坐在基线上，与矢量字（ascent 14/19）几乎同高。这样 U8b/U8c 的行距、单条
     * 墨迹带高度、卡片间隙三条像素断言不会因为接了图块而变形。
     *
     * <p><b>宽度闸门</b>：网格是等宽整数倍，串一长就比矢量版宽（fontLabel 的
     * charWidth 只有 9px，而 {@code GLYPH_SMALL}=16px）。超出面板右内边的串
     * 一律整串回退矢量，避免把数字画到窗口外。
     *
     * @param px  字形边长，取 {@link #GLYPH_BIG} / {@link #GLYPH_SMALL}
     * @return 是否整串走了 CHR
     */
    private boolean drawAscii(Graphics2D g, String s, Font font, Color color,
                              int x, int baseline, int px) {
        if (romArt.chr().isLoaded() && s.length() > 0) {
            boolean all = true;
            for (int i = 0; i < s.length() && all; i++) {
                all = RomArt.hasGlyph(s.charAt(i));
            }
            // 面板右内边 = 战场宽 + HUD 宽 - 内边距（与 drawHud 的 pad 同源）。
            // 这里必须写 Theme.SCALE：本方法的参数名是 s（字符串），会遮蔽
            // 字段 s（缩放倍数），直接写 s 就是字符串乘法。
            int right = (Tuning.FIELD + HUD_W) * Theme.SCALE - Theme.S5;
            if (all && x + (s.length() - 1) * px + px <= right) {
                int top = baseline - px + px / 8;
                for (int i = 0; i < s.length(); i++) {
                    char c = s.charAt(i);
                    if (c == ' ') continue;   // $20 全空，省一次 blit
                    g.drawImage(romArt.glyph(c), x + i * px, top, px, px, null);
                }
                return true;
            }
        }
        g.setFont(font);
        g.setColor(color);
        g.drawString(s, x, baseline);
        return false;
    }

    /** 画一个 HUD 分区标题 + 分隔线，返回下一行 y。 */
    private int section(Graphics2D g, int x, int y, int w, String title) {
        g.setFont(fontLabel);
        FontMetrics fm = g.getFontMetrics(fontLabel);
        g.setColor(Theme.HUD_DIM);
        g.drawString(title, x, y + fm.getAscent());
        int lineY = y + fm.getHeight();
        g.setColor(Theme.HUD_RULE);
        g.fillRect(x, lineY, w, 1);
        return lineY + Theme.S3;
    }

    private void drawStar(Graphics2D g, int cx, int cy, int r, boolean filled) {
        int[] px = new int[10];
        int[] py = new int[10];
        for (int i = 0; i < 10; i++) {
            double ang = -Math.PI / 2 + i * Math.PI / 5;
            int rad = (i % 2 == 0) ? r : r / 2;
            px[i] = cx + (int) (Math.cos(ang) * rad);
            py[i] = cy + (int) (Math.sin(ang) * rad);
        }
        if (filled) {
            g.setColor(Theme.HUD_ACCENT);
            g.fillPolygon(px, py, 10);
        } else {
            // 未点亮用 HUD_FAINT 而不是 HUD_RULE：后者与卡片底几乎同色，
            // star=0 时整段星级会完全看不见（实测留下 60px 视觉空洞）。
            g.setColor(Theme.HUD_FAINT);
            g.drawPolygon(px, py, 10);
        }
    }

    /** 小坦克图标：HUD 里表示"剩余敌人"与"命"，比文字更直观。 */
    private void tinyTank(Graphics2D g, int x, int y, int sz, Color c) {
        g.setColor(c);
        g.fillRect(x, y + sz / 4, sz, sz / 2);
        g.fillRect(x + sz / 3, y, sz / 3, sz / 4);
        g.fillRect(x, y, Math.max(2, sz / 4), sz);
        g.fillRect(x + sz - Math.max(2, sz / 4), y, Math.max(2, sz / 4), sz);
    }

    private String formatScore(int v) {
        return String.format("%,d", v);
    }

    // ================================================================ 遮罩

    private void drawOverlay(Graphics2D g, World w) {
        int fieldW = Tuning.FIELD * s;
        int fieldH = Tuning.FIELD * s;
        int cxs = fieldW / 2;

        switch (w.state()) {
            case TITLE -> {
                shade(g, 0, 0, fieldW, fieldH, 0.78);
                int pw = fieldW * 3 / 5;
                int ph = 250;
                int px = (fieldW - pw) / 2;
                int py = fieldH / 2 - ph / 2;
                panel(g, px, py, pw, ph);

                textCenter(g, "坦克大战", cxs, py + 72, fontTitle, Theme.HUD_ACCENT);
                textCenter(g, "BATTLE CITY", cxs, py + 100, fontHead, Theme.HUD_TEXT);

                g.setColor(Theme.HUD_RULE);
                g.fillRect(px + 40, py + 118, pw - 80, 1);

                textCenter(g, w.settings().twoPlayer() ? "按 ENTER 开始（双人）" : "按 ENTER 开始",
                        cxs, py + 152, fontBodyBold, Theme.HUD_TEXT);
                textCenter(g, w.settings().twoPlayer()
                                ? TITLE_HINT_CONTROLS_2P : TITLE_HINT_CONTROLS_1P,
                        cxs, py + 188, fontLabel, Theme.HUD_DIM);
                textCenter(g, TITLE_HINT_KEYS, cxs, py + 208, fontLabel, Theme.HUD_FAINT);
            }
            case STAGE_INTRO -> {
                shade(g, 0, 0, fieldW, fieldH, 0.62);
                int pw = fieldW / 2;
                int ph = 120;
                int px = (fieldW - pw) / 2;
                int py = fieldH / 2 - ph / 2;
                panel(g, px, py, pw, ph);
                textCenter(g, "STAGE " + w.stage(), cxs, py + 58, fontTitle, Theme.HUD_TEXT);
                textCenter(g, "准备战斗", cxs, py + 88, fontLabel, Theme.HUD_DIM);
            }
            case PAUSED -> {
                shade(g, 0, 0, fieldW, fieldH, 0.66);
                int pw = fieldW / 3;
                int ph = 130;
                int px = (fieldW - pw) / 2;
                int py = fieldH / 2 - ph / 2;
                panel(g, px, py, pw, ph);
                textCenter(g, "暂停", cxs, py + 58, fontTitle, Theme.HUD_ACCENT);
                textCenter(g, "按 P 继续", cxs, py + 96, fontBody, Theme.HUD_TEXT);
            }
            case STAGE_CLEAR -> {
                shade(g, 0, 0, fieldW, fieldH, 0.62);
                int pw = fieldW * 2 / 3;
                int ph = 160;
                int px = (fieldW - pw) / 2;
                int py = fieldH / 2 - ph / 2;
                panel(g, px, py, pw, ph);
                textCenter(g, "STAGE " + w.stage() + " CLEAR", cxs, py + 60, fontTitle, Theme.HUD_ACCENT);
                textCenter(g, "关卡奖励 +" + formatScore(Tuning.STAGE_CLEAR_SCORE_UNIT * w.stage()),
                        cxs, py + 96, fontBody, Theme.HUD_TEXT);
                textCenter(g, "准备进入下一关", cxs, py + 126, fontLabel, Theme.HUD_DIM);
            }
            case GAME_OVER -> {
                shade(g, 0, 0, fieldW, fieldH, 0.76);
                int pw = fieldW * 3 / 5;
                int ph = 180;
                int px = (fieldW - pw) / 2;
                int py = fieldH / 2 - ph / 2;
                panel(g, px, py, pw, ph);
                textCenter(g, "GAME OVER", cxs, py + 64, fontTitle, Theme.CARRIER_FLASH);
                textCenter(g, "得分 " + formatScore(w.score()), cxs, py + 100, fontBodyBold, Theme.HUD_TEXT);
                if (w.newRecord()) {
                    textCenter(g, "★ 新纪录 ★", cxs, py + 124, fontLabel, Theme.HUD_ACCENT);
                }
                textCenter(g, "按 ENTER 重新开始", cxs, py + 152, fontLabel, Theme.HUD_DIM);
            }
            case ALL_CLEAR -> {
                shade(g, 0, 0, fieldW, fieldH, 0.76);
                int pw = fieldW * 3 / 5;
                int ph = 200;
                int px = (fieldW - pw) / 2;
                int py = fieldH / 2 - ph / 2;
                panel(g, px, py, pw, ph);
                textCenter(g, "ALL CLEAR", cxs, py + 60, fontTitle, Theme.HUD_ACCENT);
                textCenter(g, "全部 " + Tuning.STAGE_COUNT + " 关通关", cxs, py + 96, fontBody, Theme.HUD_TEXT);
                textCenter(g, "得分 " + formatScore(w.score()), cxs, py + 128, fontBodyBold, Theme.HUD_TEXT);
                if (w.newRecord()) {
                    textCenter(g, "★ 新纪录 ★", cxs, py + 152, fontLabel, Theme.HUD_ACCENT);
                }
                textCenter(g, "按 ENTER 再来一次", cxs, py + 178, fontLabel, Theme.HUD_DIM);
            }
            default -> { }
        }
    }

    /** 半透明暗幕：压暗战场，让文字成为唯一焦点。 */
    private void shade(Graphics2D g, int x, int y, int w, int h, double alpha) {
        g.setColor(new Color(0, 0, 0, (int) (alpha * 255)));
        g.fillRect(x, y, w, h);
    }

    /** 统一的对话框面板：圆角 + 内描边 + 顶部高光。 */
    private void panel(Graphics2D g, int x, int y, int w, int h) {
        g.setColor(new Color(10, 12, 16, 235));
        g.fill(new RoundRectangle2D.Double(x, y, w, h, 16, 16));

        g.setColor(new Color(255, 255, 255, 28));
        g.setStroke(new BasicStroke(1.5f));
        g.draw(new RoundRectangle2D.Double(x + 0.5, y + 0.5, w - 1, h - 1, 16, 16));

        g.setColor(Theme.HUD_ACCENT);
        g.fillRect(x + w / 2 - 24, y, 48, 2);
    }

    private void textCenter(Graphics2D g, String text, int cx, int baseline, Font f, Color c) {
        g.setFont(f);
        FontMetrics fm = g.getFontMetrics(f);
        g.setColor(c);
        g.drawString(text, cx - fm.stringWidth(text) / 2, baseline);
    }

    // ================================================================ 测试钩子

    /** 供 UiSelfTest 使用。 */
    public Rectangle2D fieldRect() {
        return new Rectangle2D.Double(0, 0, Tuning.FIELD * s, Tuning.FIELD * s);
    }

    /** 供 UiSelfTest 使用：坦克绘制矩形。 */
    public List<Rectangle2D> tankRects(World w) {
        return w.tanks().stream()
                .filter(t -> t.alive)
                .<Rectangle2D>map(t -> new Rectangle2D.Double(t.x * s, t.y * s,
                        Tuning.TANK_SIZE * s, Tuning.TANK_SIZE * s))
                .toList();
    }
}
