package ui;

import java.awt.Color;

import model.TileType;

/**
 * 设计令牌的唯一出处：配色、字号阶梓、间距、描边。
 *
 * <p>颜色刻意贴近 FC 原版：战场底色接近纯黑，砖墙是暖橙红、钢墙是银灰、
 * 草地压在最上层遮挡坦克。集中在这里而不是散落在绘制代码里，是为了
 * {@code UiSelfTest} 能对"某地形必须用某颜色"直接断言。
 *
 * <p><b>为什么要有"阶梓"</b>：界面显得业余，最常见的原因不是颜色不好看，
 * 而是同一个角色（标题/正文/辅助）在不同地方用了四五个接近但不相同的字号
 * 和间距。这里把字号和间距各收敛成有限几档，绘制代码只允许引用令牌，
 * 不允许写字面量。
 */
public final class Theme {

    private Theme() {}

    /**
     * 缩放倍数。
     *
     * <p>战场逻辑尺寸固定为 {@link model.Tuning#FIELD}=208，1 个大格 16 逻辑像素。
     * 放大倍数只影响"一个逻辑像素画成几个物理像素"，不改动任何游戏规则常量，
     * 所以调这里不会影响碰撞、速度、计分等内核行为。
     *
     * <p>取值受屏幕逻辑分辨率约束：战场边长 = {@code 208 × SCALE}，
     * 再加 HUD 后整窗必须放得下。SCALE=4 时整窗 1056×832，
     * 在 1728×1117 的逻辑屏幕上留有余量，不至于顶满。
     */
    public static final int SCALE = 4;

    /** 字号/间距的设计基准倍数：下列数值都是"SCALE 等于它时"的像素值。 */
    private static final int BASE_SCALE = 3;

    /**
     * 把基准倍数下设计的像素值换算到当前 SCALE。
     *
     * <p>字号和间距必须与 {@link #SCALE} 联动，否则放大窗口后会出现
     * "面板变宽但文字还是原大小"的比例失衡——这是 HUD 显得业余的典型症状：
     * 内边距和字号相对于容器偏小，内容挤在左上角，右下留出大片空白带。
     */
    public static int px(int base) {
        return (base * SCALE + BASE_SCALE / 2) / BASE_SCALE;
    }

    // ================================================================ 字号阶梓
    // 基准（SCALE=3）下标题 24px / 正文 13px / 注释 11px。下限 11px 是刻意的：
    // 再小在 1x 屏上就已经难辨，属于"设计上不专业"的典型症状。
    /** 主标题。 */
    public static final int FONT_TITLE = px(24);
    /** 区块标题 / 大数字。 */
    public static final int FONT_HEAD  = px(15);
    /** 正文。 */
    public static final int FONT_BODY  = px(13);
    /** 标签、辅助说明。 */
    public static final int FONT_LABEL = px(11);

    /**
     * 构造 Swing 控件用字体，字号取上面的令牌。
     *
     * <p>设置对话框是自己用 Swing 控件搭的，不像战场那样由 {@link Renderer}
     * 直接绘制。若不在这里统一，控件字号会退回系统默认（约 12px），
     * 与令牌体系脱钩 —— 这正是"阶梓失效"的表现。
     *
     * <p>用等宽体与游戏内 HUD 保持一致。
     */
    public static java.awt.Font font(int size, boolean bold) {
        return new java.awt.Font(java.awt.Font.MONOSPACED,
                bold ? java.awt.Font.BOLD : java.awt.Font.PLAIN, size);
    }

    /** 正文控件字体。 */
    public static java.awt.Font plain() { return font(FONT_BODY, false); }

    /** 强调控件字体。 */
    public static java.awt.Font bold() { return font(FONT_BODY, true); }

    /** 辅助说明字体。 */
    public static java.awt.Font small() { return font(FONT_LABEL, false); }

    // ================================================================ 间距阶梓
    // 8px 网格的常用切分（基准 SCALE=3）。绘制时一律引用，不写魔法数字。
    public static final int S1 = px(2);
    public static final int S2 = px(4);
    public static final int S3 = px(6);
    public static final int S4 = px(8);
    public static final int S5 = px(12);
    public static final int S6 = px(16);
    public static final int S7 = px(24);

    // ================================================================ 界面底色
    public static final Color BG          = new Color(0x0A0A0A);
    public static final Color HUD_BG      = new Color(0x14161A);
    /** HUD 内的卡片/分组底色，比面板略亮，制造层次。 */
    public static final Color HUD_CARD    = new Color(0x1D2026);
    /** 分组之间的分隔线。 */
    public static final Color HUD_RULE    = new Color(0x2A2F37);
    /** HUD 面板左缘的立体高光。 */
    public static final Color HUD_EDGE    = new Color(0x3A414C);

    public static final Color HUD_TEXT    = new Color(0xE8EDF3);
    public static final Color HUD_DIM     = new Color(0x9AA4B0);
    /** 更弱的注释级文字（单位、序号）。 */
    public static final Color HUD_FAINT   = new Color(0x6C7683);
    public static final Color HUD_ACCENT  = new Color(0xF2C14E);
    public static final Color HUD_ACCENT_DIM = new Color(0x8A6D1B);

    // ================================================================ 地形
    /*
     * 以下地形色全部由 ROM 真值换算而来，不再凭眼调：
     * 取 {@code LevelPalette}（ROM 0x5575，bc.asm:3438）的组色，经标准 2C02 表换算。
     * {@code UiSelfTest} 的颜色断言引用的是这些常量本身，所以「改色」与「改测试」
     * 是同一件事——这也是刻意让 Theme 成为唯一色源的原因。
     */
    /** 砖面：组 0 色 1 = $17。 */
    public static final Color BRICK       = NesPalette.color(NesPalette.levelPalette(), 0, 1);
    /** 砖亮面（受光边），比 $17 更亮一档。 */
    public static final Color BRICK_LIGHT = new Color(NesPalette.rgb(0x24));
    /** 砖灰浆暗线：组 0 色 2 = $06。 */
    public static final Color BRICK_DARK  = NesPalette.color(NesPalette.levelPalette(), 0, 2);

    /** 钢：组 3 色 2 = $10。 */
    public static final Color STEEL       = NesPalette.color(NesPalette.levelPalette(), 3, 2);
    /** 钢高光：组 3 色 3 = $20。 */
    public static final Color STEEL_LIGHT = NesPalette.color(NesPalette.levelPalette(), 3, 3);
    /** 钢暗面：组 3 色 1 = $00。 */
    public static final Color STEEL_DARK  = NesPalette.color(NesPalette.levelPalette(), 3, 1);

    /** 水深蓝：组 1 色 2 = $12（LevelPalette 静止态）。 */
    public static final Color WATER_A     = NesPalette.color(NesPalette.levelPalette(), 1, 2);
    /** 水亮波：组 1 色 1 = $3C，动画帧由 {@link NesPalette#waterPalette} 交替。 */
    public static final Color WATER_B     = NesPalette.color(NesPalette.levelPalette(), 1, 1);
    /** 水面高光波纹。 */
    public static final Color WATER_LIGHT = new Color(NesPalette.rgb(0x3C));

    /** 草主色：组 2 色 1 = $29。 */
    public static final Color GRASS       = NesPalette.color(NesPalette.levelPalette(), 2, 1);
    /** 草亮叶。 */
    public static final Color GRASS_LIGHT = new Color(NesPalette.rgb(0x2A));
    /** 草暗叶：组 2 色 2 = $09。 */
    public static final Color GRASS_DARK  = NesPalette.color(NesPalette.levelPalette(), 2, 2);

    public static final Color ICE         = new Color(NesPalette.rgb(0x30));
    public static final Color ICE_DARK    = NesPalette.color(NesPalette.levelPalette(), 3, 2);

    // ---------------------------------------------------------------- 基地（老鹰）
    public static final Color BASE_BODY   = new Color(0xC9A227);
    public static final Color BASE_WING   = new Color(0xF0D060);
    public static final Color BASE_DARK   = new Color(0x6B5411);

    // ---------------------------------------------------------------- 坦克
    public static final Color PLAYER_BODY = new Color(0xF2C14E);
    public static final Color PLAYER_DARK = new Color(0x8A6D1B);
    /** 玩家2：青绿。与玩家1 的金黄差 120° 色相，小尺寸下也能一眼分清。 */
    public static final Color PLAYER2_BODY = new Color(0x4DD9A6);
    public static final Color PLAYER2_DARK = new Color(0x1E6B4F);
    public static final Color ENEMY_NORMAL = new Color(0xC8CCD0);
    public static final Color ENEMY_FAST   = new Color(0x66D9FF);
    public static final Color ENEMY_POWER  = new Color(0xFF9E3D);
    /** 装甲坦四个血量档位：紫 → 蓝 → 绿 → 白。 */
    public static final Color[] ARMOR_STAGES = {
            new Color(0xB47CFF),
            new Color(0x4F9DFF),
            new Color(0x4ADE80),
            new Color(0xF0F4F8),
    };
    /** 道具兵反色闪烁的第二色。 */
    public static final Color CARRIER_FLASH = new Color(0xFF3B30);
    /** 坦克轮廓：统一压一圈深色，让任何底色上都能看清剪影。 */
    public static final Color UNIT_OUTLINE = new Color(0x0A0A0A);

    // ---------------------------------------------------------------- 子弹
    public static final Color BULLET_PLAYER = new Color(0xFFF1B8);
    public static final Color BULLET_ENEMY  = new Color(0xFF7A5C);
    /** 子弹外发光（低透明度晕）。 */
    public static final Color BULLET_GLOW   = new Color(0xFFC46B);

    // ---------------------------------------------------------------- 特效
    public static final Color SPARK_HOT   = new Color(0xFFE9A8);
    public static final Color SPARK_WARM  = new Color(0xFF8A3D);
    public static final Color SMOKE_DARK  = new Color(0x555B66);

    // ---------------------------------------------------------------- 道具
    public static final Color POWERUP_BG   = new Color(0x1E293B);
    public static final Color POWERUP_EDGE = new Color(0xF8FAFC);

    /** 地形 → 主体色。渲染与自测共用，避免两处各写一份。 */
    public static Color tileColor(byte t) {
        return switch (t) {
            case TileType.BRICK -> BRICK;
            case TileType.STEEL -> STEEL;
            case TileType.WATER -> WATER_A;
            case TileType.GRASS -> GRASS;
            case TileType.ICE   -> ICE;
            case TileType.BASE  -> BASE_BODY;
            default             -> BG;
        };
    }

    /** 把 0xRRGGBB 整数转成 Color，效果层用。 */
    public static Color rgb(int v) {
        return new Color((v >> 16) & 0xFF, (v >> 8) & 0xFF, v & 0xFF);
    }

    /** 同色但指定不透明度，做阴影/发光时高频使用。 */
    public static Color alpha(Color c, int a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(),
                Math.max(0, Math.min(255, a)));
    }

    /** 按比例调亮（f>1）或调暗（f<1），避免手写一堆近似色。 */
    public static Color shade(Color c, double f) {
        return new Color(
                Math.max(0, Math.min(255, (int) Math.round(c.getRed() * f))),
                Math.max(0, Math.min(255, (int) Math.round(c.getGreen() * f))),
                Math.max(0, Math.min(255, (int) Math.round(c.getBlue() * f))));
    }
}
