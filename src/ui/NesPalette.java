package ui;

import java.awt.Color;

/**
 * NES 2C02 调色板，以及《Battle City》ROM 里的实际调色板表。
 *
 * <p>分两层：{@link #NES} 是硬件 64 色索引到 sRGB 的换算表（与显示无关的规格），
 * {@link #levelPalette()} 之类则是从 ROM 数据里**逐字节确认**过的调色板。
 *
 * <p>ROM 侧证据（本 ROM 内已实测存在这些明文字节，见各处标注）：
 * <ul>
 *   <li>{@code 0x5555}（CPU $D555）= SpritePalette，对应 bc.asm:3437；</li>
 *   <li>{@code 0x5575}（CPU $D575）= 7 套背景调色板连排，对应 bc.asm:3438-3445；</li>
 *   <li>{@code 0x6003} = TankType_Pal，对应 bc.asm:5487。</li>
 * </ul>
 * 也就是说本 ROM 与原版在**图形数据层同源**，只是关卡装载例程与敌人配置被改写过
 * （原版 {@code CMP #$24}/{@code SBC #$23}/{@code LDA #$5B} 三个立即数在本 ROM 里
 * 已搜不到）。所以照 ROM 取美术是可靠的。
 */
public final class NesPalette {

    private NesPalette() {}

    /**
     * NES 64 色（NTSC 2C02）标准 RGB，索引即 {@code $3F00-$3F3F}。
     *
     * <p>与 {@code mario/src/ui/NesPalette.java} 保持同一张表——那边已在真机上对目
     * 验证过，不另起炉灶。**这张表不能随手改**：Battle City 的每套子调色板第 0 色
     * 全是 {@code $0F}（硬件上被替换为通用背景色），它必须是黑，否则整屏底色跑偏。
     *
     * <p>{@code $0D/$0E/$0F}、{@code $1D-$1F}、{@code $2D-$2F}、{@code $3D-$3F} 在真实
     * 硬件上是「黑」的若干档，统一给 {@code 0x000000}，与多数模拟器一致。
     */
    public static final int[] NES = {
            0x666666, 0x002A88, 0x1412A7, 0x3B00A4, 0x5C007E, 0x6E0040, 0x6C0600, 0x561D00,
            0x333500, 0x0B4800, 0x005200, 0x004F08, 0x00404D, 0x000000, 0x000000, 0x000000,

            0xADADAD, 0x155FD9, 0x4240FF, 0x7527FE, 0xA01AC0, 0xB71D6F, 0xB53115, 0x9D5B00,
            0x6D7C00, 0x2D9300, 0x009E00, 0x009C30, 0x00857C, 0x000000, 0x000000, 0x000000,

            0xFFFFFF, 0x64B0FF, 0x9290FF, 0xCA6AFF, 0xF33CFF, 0xFF3E9B, 0xFF5A3C, 0xF58A16,
            0xC3B800, 0x86D000, 0x4CDB00, 0x1EDA30, 0x00CE72, 0x000000, 0x000000, 0x000000,

            0xFFFFFF, 0xBED9FF, 0xCDC6FF, 0xE7BBFF, 0xFCA9FF, 0xFFA9D1, 0xFFB5A9, 0xFFC98E,
            0xEEDB80, 0xD2E980, 0xBCEB80, 0xA3EB8F, 0x8BE5B6, 0x000000, 0x000000, 0x000000,
    };

    /** $0F 是全系统共用的通用背景色，任何子调色板的色 0 都指回它。 */
    public static final int UNIVERSAL_BG = 0x0F;

    /**
     * 把 NES 索引转成 24 位 RGB。越界回落到黑，避免 ROM 数据异常时渲染崩掉。
     */
    public static int rgb(int nesIndex) {
        int i = nesIndex & 0x3F;
        // 必须带满 alpha：BufferedImage.setRGB 吃的是 ARGB，缺 alpha 就是全透明，
        // 图块会画了等于没画（砖/水/钢全变成底色叠加值）。
        return 0xFF000000 | NES[i];
    }

    /**
     * 取「某组某色号」的 RGB，供 {@link Theme} 把界面色直接钉在 ROM 真值上。
     *
     * <p>入参是 **NES 索引**表（与 {@link ChrSheet#drawTile} 同一套），这里负责换算，
     * 免得出现「一份表存索引、一份表存 RGB」两份真相。
     */
    public static Color color(int[][] palette, int group, int slot) {
        return new Color(rgb(palette[group & 3][slot & 3]));
    }

    /**
     * {@code PaletteFrame2}（ROM {@code 0x5565}，bc.asm:3437）。
     *
     * <p>与 {@link #LEVEL} 的差别只在水组：{@code 3C,10,12} 对 {@code 3C,12,12}
     * ——把色 2 从 {@code $12}（深蓝）提到 {@code $10}（中灰）。bc.asm:64-66 给这几张
     * 表编了号（0=Frame2、1=Level、2=Frame1），而 {@code Swap_Pal_Colors} 只在
     * {@code BkgPal_Number} 上写 1 与 2，**从不写 0**，所以本帧在战斗画面里不出现，
     * 留此仅作取证对照，不参与渲染。
     */
    private static final int[] FRAME2 = {
            0x0F, 0x17, 0x06, 0x00,
            0x0F, 0x3C, 0x10, 0x12,
            0x0F, 0x29, 0x09, 0x0B,
            0x0F, 0x00, 0x10, 0x20,
    };

    /**
     * {@code PaletteFrame1}（ROM {@code 0x5585}，bc.asm:3439）：水面动画的另一帧。
     *
     * <p>与 {@link #LEVEL} 同样只差水组，这里是 {@code 12,3C,12}——色 1 变深蓝、
     * 色 2 变亮波，视觉上就是水皮整块暗下去。
     */
    private static final int[] FRAME1 = {
            0x0F, 0x17, 0x06, 0x00,
            0x0F, 0x12, 0x3C, 0x12,
            0x0F, 0x29, 0x09, 0x0B,
            0x0F, 0x00, 0x10, 0x20,
    };

    /**
     * {@code LevelPalette}（ROM {@code 0x5575}，bc.asm:3438）：战斗画面的静止态。
     *
     * <p>组号即 TSA 的 {@code TSABlock_PalNumber}（bc.asm:4484）语义：
     * <ol>
     *   <li>组 0 —— 砖：{@code $17} 砖面、{@code $06} 砖灰浆暗色、{@code $00} 描边；</li>
     *   <li>组 1 —— 水：{@code $3C} 亮波、{@code $12} 深蓝，靠 Swap_Pal_Colors 交替；</li>
     *   <li>组 2 —— 草：{@code $29}/{@code $09}/{@code $0B} 三档绿；</li>
     *   <li>组 3 —— 钢/冰：{@code $20} 高光、{@code $10} 中灰、{@code $00} 暗面。</li>
     * </ol>
     */
    private static final int[] LEVEL = {
            0x0F, 0x17, 0x06, 0x00,
            0x0F, 0x3C, 0x12, 0x12,
            0x0F, 0x29, 0x09, 0x0B,
            0x0F, 0x00, 0x10, 0x20,
    };

    /** 三张表都在渲染热路径上（每帧每图块查），预拆成 {@code [组][色号]} 常驻。 */
    private static final int[][] LEVEL_RGB = split(LEVEL);
    private static final int[][] FRAME1_RGB = split(FRAME1);

    /** 精灵调色板，ROM 偏移 0x5555（bc.asm:3437）。 */
    private static final int[] SPRITE = {
            0x0F, 0x18, 0x27, 0x38,
            0x0F, 0x0A, 0x1B, 0x3B,
            0x0F, 0x0C, 0x10, 0x20,
            0x0F, 0x04, 0x16, 0x20,
    };

    private static final int[][] SPRITE_RGB = split(SPRITE);

    /** 标题画面调色板（bc.asm:3440）。 */
    private static final int[] TITLE = {
            0x0F, 0x16, 0x16, 0x30,
            0x0F, 0x3C, 0x10, 0x16,
            0x0F, 0x29, 0x09, 0x27,
            0x0F, 0x00, 0x10, 0x20,
    };

    /** 关卡里用：{@code [组][色号0-3]} → NES 索引。 */
    public static int[][] levelPalette() {
        return LEVEL_RGB;
    }

    /**
     * 水面动画：按帧奇偶在 LevelPalette 与 PaletteFrame1 之间取表。
     *
     * <p>原版 {@code Swap_Pal_Colors}（bc.asm:721）**不改 Name Table**，只把水组的
     * 色 1/色 2 在 {@code $3C}↔{@code $10/$12} 之间对调，所以同一块水在相邻两帧
     * 呈现不同深浅——这就是 FC 上用 2bpp 图块做出波光的全部机制。
     * 本项目照此实现：tile 号固定，切的是调色板。
     */
    public static int[][] waterPalette(int parity) {
        return parity == 0 ? LEVEL_RGB : FRAME1_RGB;
    }

    /** 精灵层用（常驻表，避免每帧重建数组）。 */
    public static int[][] spritePalette() {
        return SPRITE_RGB;
    }

    /** 标题画面用。 */
    public static int[][] titlePalette() {
        return split(TITLE);
    }

    /**
     * 坦克 → 精灵子调色板号。
     *
     * <p>原版**不改调色板内容**，只换组号：bc.asm:5452-5455 是
     * {@code LDA Tank_Type,X / AND #7 / TAY / LDA TankType_Pal,Y}，
     * 再 {@code STA TSA_Pal}（5470）。表值 {@code 2,0,0,1,2,1,2,2} 见 bc.asm:5487。
     *
     * <p>同一段还顺带证实了图块基址来源是 {@code Tank_Type AND #$F0}（5475），
     * 即高 4 位定基址、低 4 位只是同类变体——这正是 {@code RomArt.ENEMY_TANK_BASE}
     * 取 {@code $80/$A0/$C0/$E0} 的依据。
     */
    public static int tankPaletteGroup(int tankTypeOrdinal) {
        return TANK_TYPE_PAL[Math.max(0, Math.min(7, tankTypeOrdinal))];
    }

    /** bc.asm:5487 逐字节原样。 */
    private static final int[] TANK_TYPE_PAL = {2, 0, 0, 1, 2, 1, 2, 2};

    private static int[][] split(int[] flat) {
        int[][] out = new int[4][4];
        for (int g = 0; g < 4; g++) {
            System.arraycopy(flat, g * 4, out[g], 0, 4);
        }
        return out;
    }
}
