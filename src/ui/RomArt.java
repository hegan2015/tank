package ui;

import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * ROM 图形映射：把模型层的语义（地形种类、坦克种类、方向）翻译成 NES 图块号。
 *
 * <p>所有常数都取自本 ROM 的实测偏移，逐条注明，改动前请先核取证：
 * <ul>
 *   <li>16 个 TSA block 的 tile 组成表 —— PRG {@code 0x5ACB}（对应反汇编
 *       {@code bc.asm:4492}，已用明文字节逐字命中确认本 ROM 含同一张表）；</li>
 *   <li>每个 TSA block 的子调色板号 —— {@code bc.asm:4484}，注释见 4486-4490；</li>
 *   <li>背景调色板 —— PRG {@code 0x5575}（LevelPalette）；精灵调色板 —— PRG {@code 0x5555}
 *       （SpritePalette）；</li>
 *   <li>敌人坦克图块基址 $80/$A0/$C0/$E0、子弹 $B1、道具 $80、复活 $A1、
 *       GameOver $79 —— {@code bc.asm:2830,5711,1084,1096,1737}。</li>
 * </ul>
 *
 * <p><b>为什么地形可以逐 8×8 cell 直接取图块</b>：原版的砖墙破坏是"以 cell 为单位
 * 改写 Name Table"，而本项目的 {@link model.Grid} 也是 8×8 cell 粒度，两者天然同构。
 * 因此不需要重建 16 个 TSA block 的组合语义——一个 cell 是一个地形种类，
 * 直接取该种类对应的单个图块即可（砖=$0F、钢=$10、水=$12、草=$22、冰=$21）。
 */
public final class RomArt {

    /** 背景在 PT1（$1000），故 Name Table 值 v 对应 CHR 图块 256+v。 */
    private static final int BG = ChrSheet.BG_TILE_BASE;

    /**
     * 两套调色板在此**一次性**取好并长期持有：{@code tile()} 的缓存键靠对象身份
     * 区分它们（避免同一图块号在背景/精灵两套表下串色），所以不能每次新建数组。
     */
    private static final int[][] LEVEL_PAL = NesPalette.levelPalette();
    private static final int[][] SPRITE_PAL = NesPalette.spritePalette();

    // ---------------------------------------------------------------- 地形单块
    /** 砖墙：PRG 0x5ACB 表里砖墙块用的就是 $0F。 */
    static final int TILE_BRICK = BG + 0x0F;
    /** 钢墙。 */
    static final int TILE_STEEL = BG + 0x10;
    /** 水（动画靠换色而非换块，见 bc.asm:721 Swap_Pal_Colors）。 */
    static final int TILE_WATER = BG + 0x12;
    /** 冰：bc.asm:4508 注释明说"ice block ($0C) contains all 4 tiles $21"。 */
    static final int TILE_ICE = BG + 0x21;
    /** 草。 */
    static final int TILE_GRASS = BG + 0x22;
    /** 空白。 */
    static final int TILE_BLANK = BG + 0x00;

    /*
     * 老鹰基地：HQ 的 TSA 用 Name Table 值 $C8-$CB（bc.asm:3137-3149），
     * 属背景层，故同样要加 PT1 基址。
     */
    static final int TILE_EAGLE_TL = BG + 0xC8;
    static final int TILE_EAGLE_TR = BG + 0xCA;
    static final int TILE_EAGLE_BL = BG + 0xC9;
    static final int TILE_EAGLE_BR = BG + 0xCB;
    /** 基地被毁后的残骸（Armour/Destroyed HQ 用同组 $CC-$CF）。 */
    static final int TILE_RUIN_TL = BG + 0xCC;
    static final int TILE_RUIN_TR = BG + 0xCE;
    static final int TILE_RUIN_BL = BG + 0xCD;
    static final int TILE_RUIN_BR = BG + 0xCF;

    // ---------------------------------------------------------------- 子调色板号
    /** 砖墙块用组 0（TSABlock_PalNumber[0..4]=0，注释"brick color"）。 */
    static final int PAL_BRICK = 0;
    /** 水用组 1（"water color"）。 */
    static final int PAL_WATER = 1;
    /** 草用组 2（"forest color"）。 */
    static final int PAL_GRASS = 2;
    /** 钢与冰用组 3（"armor color"）。 */
    static final int PAL_STEEL = 3;
    /**
     * 战斗中的坦克 → 精灵子调色板组号，逐条取自 {@code OperatingTank}（bc.asm:5432-5470）。
     *
     * <p>已证事实（**推翻**早先「坦克都在组 2」的读法——bc.asm:2828 那句
     * "Tanks will be on sprite palette 2" 属于 {@code Draw_Tank_Column}，
     * 是选关界面那一列预览图，不是战斗中的坦克）：
     * <ul>
     *   <li>玩家：{@code CPX #2 / BCC OperTank_Player}，玩家分支最后
     *       {@code TXA / STA TSA_Pal}（5467-5470）——槽号即组号，
     *       <b>P1 = 组 0，P2 = 组 1</b>。对照 SpritePalette
     *       （组0 {@code $18,$27,$38}、组1 {@code $0A,$1B,$3B}）正好是黄/绿两人色，
     *       这就是双人同屏的辨识方式，不需要自造改表。</li>
     *   <li>道具兵：{@code AND #4} 命中时取 {@code (Frame_Counter>>3 AND 1)+2}
     *       （5436-5445），即<b>组 2↔3 交替</b>——原版靠换组实现反色闪烁。</li>
     *   <li>普通敌人：{@code TankType_Pal[((Frame_Counter<<2)+Tank_Type) AND 7]}
     *       （5447-5455），值域 0/1/2，且按帧在两项间交替。</li>
     * </ul>
     *
     * <p>另外玩家的 {@code Player_Blink_Timer} 期间是 {@code RTS} <b>整辆不画</b>
     * （5459-5465，每 8 帧一次＝4Hz），不是半透明——友伤无敌期照此实现才对得上。
     */
    public static int tankPaletteGroup(boolean isPlayer, int playerSlot, int enemyOrdinal,
                                       boolean powerUpCarrier, int frameCounter) {
        if (isPlayer) {
            return playerSlot & 1;
        }
        if (powerUpCarrier) {
            return 2 + ((frameCounter >> 3) & 1);
        }
        int type = Math.max(0, Math.min(3, enemyOrdinal));
        return TANK_TYPE_PAL[((frameCounter << 2) + type) & 7];
    }

    /** bc.asm:5487 逐字节原样：{@code 2,0,0,1,2,1,2,2}。 */
    private static final int[] TANK_TYPE_PAL = {2, 0, 0, 1, 2, 1, 2, 2};

    // ---------------------------------------------------------------- 精灵图块
    /**
     * 四种敌人坦克的图块基址，间隔 $20。
     *
     * <p>依据是 {@code Tank_Type AND #$F0}（bc.asm:5475）——高 4 位定图形基址，
     * 而 {@code bc.asm:155-158} 说明 Tank_Type 的 bit5/6/7 是兵种号，故基址按 $20 递增。
     *
     * <p><b>待核实的冲突</b>：{@code bc.asm:1084} 写掉落道具从 {@code #$9D} 起、
     * {@code bc.asm:1119} 写闪烁动画从 {@code #$A1} 起，两者都落在本表区间内部。
     * 若这两个注释准确，则 $80-$BF 不可能被两个兵种完整占满，本表就有问题。
     * 地形层不受影响（PT1 已独立验证且 301 全绿），故先沿用，接入前须以实机对目定论。
     */
    static final int[] ENEMY_TANK_BASE = {0x80, 0xA0, 0xC0, 0xE0};
    /**
     * 玩家坦克图块基址 = tile 索引 $00。
     *
     * <p><b>单位是 PPU tile 索引，不是 CHR 字节地址</b>（CHR 偏移 = 索引 ×16，
     * {@link ChrSheet} 按此换算）。判据：{@code Spr_TileIndex} 被原样写进精灵缓冲的
     * <b>tile 号槽</b>——{@code LDA Spr_TileIndex / STA SprBuffer+1,X}（bc.asm:4379-4380），
     * 该缓冲是四字节一条记录 Y/tile/attrib/X（bc.asm:4376-4383）。
     * {@code Draw_WholeSpr} 的注释进一步说明 PPU 工作在 8x16 模式、ROM 内同行相邻两块
     * 之间还夹着一块，故右移一格要 {@code INC} 两次（bc.asm:4434-4435）。
     * 方向步进 {@code ASL} ×3 = 8 块（bc.asm:4414-4416），4 方向共 32 块，
     * 与 {@code Tank_Type AND #$F0} 的 $20 间距自洽。
     *
     * <p>依据 {@code OperatingTank} 的玩家分支：{@code CPX #2 / BCC OperTank_Player}
     * （bc.asm:5431-5432）一路落到 {@code OperTank_Draw}，那里以
     * {@code Tank_Type AND #$F0}（bc.asm:5474）为基址；玩家 {@code Tank_Type}
     * 恒被置 0（{@code Make_Respawn}，bc.asm:6186），故基址恒为 $00。
     *
     * <p><b>修正记录</b>：原注「与 enemy type1 同形、靠调色板区分」是按 $80 想当然，
     * 按上式玩家不可能落到 $80。
     *
     * <p>⚠ {@link #ENEMY_TANK_BASE} 与本常量**尚未接入渲染**（{@code Renderer.drawTank}
     * 仍走矢量通路，只有地形/草用了 CHR），且此前按 tile 索引复核 $00/$80 两组
     * 图块时形状仍不可判读——接入前必须实机对目，不要当成已验证结论。
     */
    static final int PLAYER_TANK_BASE = 0x00;
    /** 方向步进 8：bc.asm:4411「Spr_TileIndex + (A * 8)」，4 方向 × 8 = $20 与兵种间距一致。 */
    static final int DIR_STEP = 8;
    /**
     * 履带帧步进 4：{@code Track_Pos} 只有 0 与 4 两个取值
     * （bc.asm:160-163「Possible 2 positions = 0 or 4 (each tank 4 tiles 16x16)」，
     * 由 {@code EOR #4} 交替，bc.asm:4776-4778）。
     *
     * <p>这条实证**推翻**了早先把 +0/+4/+8/+C 读成「4 个方向」的判断：
     * 同一方向的两个相邻 16×16 才是履带动画帧。
     */
    static final int FRAME_STEP = 4;
    /** 子弹基址 $B1，方向索引 A*2（bc.asm:5711 + Indexed_SaveSpr 的 ASL A）。 */
    static final int BULLET_BASE = 0xB1;
    /** 道具图块基址 $80，每道具 4 块（bc.asm:1096 附近 ADC #$81）。 */
    static final int BONUS_BASE = 0x80;
    /** 复活/出场闪烁 $A1，3 档（bc.asm:1096）。 */
    static final int RESPAWN_BASE = 0xA1;

    private final ChrSheet chr;
    private final Map<Long, BufferedImage> cache = new HashMap<>();

    public RomArt(ChrSheet chr) {
        this.chr = chr;
    }

    public ChrSheet chr() {
        return chr;
    }

    /** 背景层图块（LevelPalette，色号 0 不透明＝通用底色 $0F）。 */
    public BufferedImage tile(int index, int subPalette) {
        return tile(index, subPalette, LEVEL_PAL, false);
    }

    /** 精灵层图块（SpritePalette，色号 0 透明，实测占敌人图块 4 成像素）。 */
    public BufferedImage spriteTile(int index, int subPalette) {
        return tile(index, subPalette, SPRITE_PAL, true);
    }

    /**
     * 取一个 8×8 图块的彩色点阵（NES 原生分辨率，未放大）。
     *
     * <p>缓存键 = (图块号 << 9) | (调色板槽 << 3) | (透明位 << 2) | 子调色板号。
     * 同一图块号在不同调色板表、不同「色号 0 是否透明」模式下像素完全不同
     * （水面两帧就是同 tile 换表），任一维度漏进键都会串图。
     */
    public BufferedImage tile(int index, int subPalette, int[][] palette,
                              boolean transparentZero) {
        int slot = paletteSlot(palette);
        long key = ((long) index << 9) | (slot << 3)
                | ((transparentZero ? 1 : 0) << 2) | (subPalette & 3);
        BufferedImage img = cache.get(key);
        if (img == null) {
            img = new BufferedImage(ChrSheet.TILE_SIZE, ChrSheet.TILE_SIZE,
                    BufferedImage.TYPE_INT_ARGB);
            if (transparentZero) {
                chr.drawSpriteTile(img, index, 0, 0, subPalette, palette);
            } else {
                chr.drawTile(img, index, 0, 0, subPalette, palette);
            }
            cache.put(key, img);
        }
        return img;
    }

    /**
     * 调色板表 → 稳定的小整数槽号。用 identity 映射而不是 {@code hashCode}，
     * 因为数组的 hashCode 会碰撞，而这里碰撞就意味着串色。
     */
    private static int paletteSlot(int[][] palette) {
        Integer slot = SLOTS.get(palette);
        if (slot == null) {
            slot = SLOTS.size() + 1;
            SLOTS.put(palette, slot);
        }
        return slot;
    }

    private static final Map<int[][], Integer> SLOTS = new IdentityHashMap<>();

    /** 地形种类 → (图块号, 子调色板号)；返回 false 表示该种类无需绘制。 */
    public static boolean terrainTile(byte type, int[] out) {
        switch (type) {
            case model.TileType.BRICK -> { out[0] = TILE_BRICK; out[1] = PAL_BRICK; return true; }
            case model.TileType.STEEL -> { out[0] = TILE_STEEL; out[1] = PAL_STEEL; return true; }
            case model.TileType.WATER -> { out[0] = TILE_WATER; out[1] = PAL_WATER; return true; }
            case model.TileType.ICE   -> { out[0] = TILE_ICE;   out[1] = PAL_STEEL; return true; }
            default -> { return false; }   // EMPTY / GRASS / BASE 各有专门通路
        }
    }

    public static int grassTile() {
        return TILE_GRASS;
    }

    public static int grassPalette() {
        return PAL_GRASS;
    }

    /** 老鹰基地的 2×2 图块（左上/右上/左下/右下）。 */
    public static int[] eagleTiles(boolean destroyed) {
        return destroyed
                ? new int[] {TILE_RUIN_TL, TILE_RUIN_TR, TILE_RUIN_BL, TILE_RUIN_BR}
                : new int[] {TILE_EAGLE_TL, TILE_EAGLE_TR, TILE_EAGLE_BL, TILE_EAGLE_BR};
    }

    /**
     * 坦克图块基址。
     *
     * <p>玩家复用第一种敌人坦克的图形——原版也是如此，靠精灵子调色板区分
     * 黄(P1)/绿(P2)/灰(敌)，见 {@code bc.asm:5487} 的 TankType_Pal。
     */
    public static int tankTileBase(model.EnemyType type, boolean isPlayer) {
        if (isPlayer) return PLAYER_TANK_BASE;
        return type == null ? ENEMY_TANK_BASE[0]
                : ENEMY_TANK_BASE[Math.min(3, type.ordinal())];
    }

    /**
     * ROM 的方向编号：{@code bc.asm:152}「Direction attributes (bits 0,1):
     * <b>0=up, 1=left, 2=down, 3=right</b>」。
     *
     * <p>注意与 {@code model.Dir.ordinal()}（UP,RIGHT,DOWN,LEFT = 0,1,2,3）
     * 的 <b>1 与 3 互换</b>：直接拿 ordinal 当 ROM 方向会把左右贴反。
     */
    static final int[] ROM_DIR = {0, 3, 2, 1};

    /** 方向与履带帧合成最终图块号（帧来自 Track_Pos，只有 0/4 两态）。 */
    public static int tankTile(int base, int dirOrdinal, int frame) {
        return base + ROM_DIR[dirOrdinal & 3] * DIR_STEP + (frame & 1) * FRAME_STEP;
    }

    /** 子弹：$B1 + 方向×2（bc.asm:5707-5713，Indexed_SaveSpr 的 ASL A），恒用精灵组 2。 */
    public static int bulletTile(int dirOrdinal) {
        return BULLET_BASE + ROM_DIR[dirOrdinal & 3] * 2;
    }

    public static int respawnTile(int step) {
        return RESPAWN_BASE + Math.max(0, Math.min(2, step)) * 4;
    }
}
