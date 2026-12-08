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
    /**
     * 掉落道具首块 $81（{@code bc.asm:5978} 注释写"First bonus tile index equals $80"，
     * 但指令是 {@code ADC #$81}，以指令为准）。每个道具 4 块。
     */
    static final int BONUS_BASE = 0x81;
    /** 复活/出场闪烁 $A1，4 档 × 步进 4（bc.asm:1104-1119）。 */
    static final int RESPAWN_BASE = 0xA1;
    /**
     * 爆炸/跳弹首帧 $F1，帧步进 4（bc.asm:5288、5297 的 {@code ADC #$F1} 与
     * {@code FirstExplode_Pic}/$F5/$F9，bc.asm:6106-6116）。32×32 大爆炸另用 $D1/$D5/$D9/$DD。
     */
    static final int EXPLOSION_BASE = 0xF1;

    /**
     * 8×16 精灵图块索引 → CHR 8×8 块号。
     *
     * <p><b>bit0 选 pattern table</b>，这是 PPU 8×16 精灵模式的硬件行为
     * （PPU_CTRL bit3 选精灵表；本 ROM 用"奇偶交替"把两张表拼成一条 8×16 序列）。
     * 证据链：坦克基址 $80/$A0/$C0/$E0 与玩家 $00 <b>全为偶数</b>
     * （{@code EnemyType_ROMArray}，bc.asm:6477），而子弹 $B1…、道具 $81…、
     * 复活 $A1…、爆炸 $F1… <b>全为奇数</b>（bc.asm:5711、5983、1119、6106）。
     *
     * <p>这条换算同时**消掉了此前记为待办的区间冲突**：旧笔记问「道具 $9D、
     * 复活 $A1 落在敌人坦克 $80-$BF 内部，图不是打架了？」——不打架，
     * 因为偶索引走 PT0、奇索引走 PT1，两组数据在 CHR 里根本不是同一段。
     *
     * @param sprTile PPU 8×16 精灵索引（{@code Spr_TileIndex}）
     * @param half    0 = 上半块，1 = 下半块
     */
    static int chrTile(int sprTile, int half) {
        int t = Math.max(0, sprTile);
        return ((t & 1) == 0) ? t + half
                : ChrSheet.BG_TILE_BASE + t - 1 + half;
    }

    /**
     * 道具类型 → ROM 道具编号。
     *
     * <p>编号含义取自 {@code Bonus_JumpTable}（bc.asm:7210-7216）：
     * 0=Helmet、1=Watch、2=Shovel、3=Star、4=Grenade、5=Life。
     * 出奖序列另见 {@code BonusNumber_ROM_Array}（bc.asm:7046）= 0,1,2,3,4,5,4,3，
     * 即 4/3 出现频率被刻意调高（asm 注释："6 and 7 were planned but later
     * replaced with 4 and 3, so these upgrades appear more frequently"）。
     */
    public static int bonusNumber(model.PowerUpType type) {
        if (type == null) return 0;
        switch (type) {
            case HELMET: return 0;
            case CLOCK: return 1;
            case SHOVEL: return 2;
            case STAR: return 3;
            case GRENADE: return 4;
            case TANK: return 5;      // 原版第 5 号是 Life，图标即一辆坦克
            default: return 0;
        }
    }

    /** 道具图块：编号 ×4（bc.asm:5978-5983 的 ASL ASL 后 ADC #$81）。 */
    public static int bonusTile(int bonusNumber) {
        return BONUS_BASE + (bonusNumber & 7) * 4;
    }

    /** 爆炸第 frame 帧（原版小爆炸 $F1/$F5/$F9 共 3 帧）。 */
    public static int explosionTile(int frame) {
        return EXPLOSION_BASE + Math.max(0, Math.min(2, frame)) * 4;
    }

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
     * 取一个 **16×16 精灵**（4 个 8×8 块）的彩色点阵，NES 原生分辨率。
     *
     * <p>四块在 CHR 里的排布取自 {@code Draw_WholeSpr}（bc.asm:4425-4443）：
     * 先画左列（索引 i 的 8×16），再 {@code INC} 两次画右列——注释明说
     * "In Pattern Table sprite tiles stored in Raw Interleaved format: 13 24 …
     * so increase index by 2"。故视觉位置为
     * <pre>上左=chrTile(i,0)  上右=chrTile(i+2,0)
     * 下左=chrTile(i,1)  下右=chrTile(i+2,1)</pre>
     * 其中 {@link #chrTile} 负责 8×16 的奇偶选表。
     */
    public BufferedImage sprite16(int sprTile, int subPalette, int[][] palette) {
        int slot = paletteSlot(palette);
        long key = SPRITE_KEY_SEED | ((long) (sprTile & 0xFF) << 11)
                | (slot << 8) | ((long) (subPalette & 3) << 6);
        BufferedImage img = cache.get(key);
        if (img != null) {
            return img;
        }
        img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int half = 0; half < 2; half++) {
            for (int col = 0; col < 2; col++) {
                chr.drawSpriteTile(img, chrTile(sprTile + col * 2, half),
                        col * ChrSheet.TILE_SIZE, half * ChrSheet.TILE_SIZE,
                        subPalette, palette);
            }
        }
        cache.put(key, img);
        return img;
    }

    /**
     * 8×8、8×16、16×16 三类缓存共用一张 Map，靠高位种子区分，
     * 否则「tile 索引 8、槽 0、组 0」会与「sprTile 0、组 0」撞键拿到错图。
     */
    private static final long SPRITE_KEY_SEED = 1L << 62;
    private static final long SPRITE8_KEY_SEED = 1L << 61;

    /**
     * 取一个 **8×16 精灵**（一列两个 8×8 块）。
     *
     * <p>对应 {@code Indexed_SaveSpr}（bc.asm:4396-4406）：它只做一次
     * {@code SaveSprTo_SprBuffer}，注释写明 "Resets one 8x16 sprite"，
     * 与 {@code Draw_WholeSpr} 的 16×16（两列）是不同函数——子弹走的是前者
     * （bc.asm:5714），所以子弹是 8 宽而不是 16 宽。
     */
    public BufferedImage sprite8x16(int sprTile, int subPalette, int[][] palette) {
        int slot = paletteSlot(palette);
        long key = SPRITE8_KEY_SEED | ((long) (sprTile & 0xFF) << 11)
                | (slot << 8) | ((long) (subPalette & 3) << 6);
        BufferedImage img = cache.get(key);
        if (img != null) {
            return img;
        }
        img = new BufferedImage(ChrSheet.TILE_SIZE, ChrSheet.TILE_SIZE * 2,
                BufferedImage.TYPE_INT_ARGB);
        for (int half = 0; half < 2; half++) {
            chr.drawSpriteTile(img, chrTile(sprTile, half),
                    0, half * ChrSheet.TILE_SIZE, subPalette, palette);
        }
        cache.put(key, img);
        return img;
    }

    /** 坦克一个姿态的 16×16 精灵（含奇偶选表与四块排布）。 */
    public BufferedImage tankSprite(int base, int dirOrdinal, int trackPos, int subPalette) {
        return sprite16(tankTile(base, dirOrdinal, trackPos), subPalette, SPRITE_PAL);
    }

    /**
     * 标题菜单光标 = **玩家 1 的那辆坦克**，静止、朝上。
     *
     * <p>ROM 里光标不是箭头：菜单的坦克精灵直接借用玩家坦克图块，跳关时按
     * {@code Title_JumpTable}（bc.asm:1962-1971）取 {@code Cur_X_Position}
     * 并把 {@code Cur_Y_Position = CursorPos × 16} 换算成像素坐标。
     * 基址用 {@link #PLAYER_TANK_BASE}（$00，见 tankTileBase 注释与记忆纠错）、
     * 调色板取玩家 1 组（{@code tankPaletteGroup}：{@code playerSlot & 1} = 0）。
     */
    public BufferedImage menuCursorTank() {
        return tankSprite(PLAYER_TANK_BASE, 0, 0, 0);
    }

    /**
     * 子弹：**8×16**（不是 16×16）。
     *
     * <p>基址 $B1 + 方向×2（bc.asm:5707-5713 的 {@code LDA #2 / STA TSA_Pal /
     * LDA #$B1 / STA Spr_TileIndex / PLA / JSR Indexed_SaveSpr}），其中
     * {@code Indexed_SaveSpr} 内部 {@code ASL A} 即方向×2（bc.asm:4397）。
     * 关键：这条通路只调一次 {@code SaveSprTo_SprBuffer}（bc.asm:4405），
     * 注释写明 "Resets one 8x16 sprite"——所以子弹只有**一列**宽 8 像素。
     * 若误按 16×16 画，右列会取到 $B1+2（即左方向那颗弹头），渲染出双头弹。
     */
    public BufferedImage bulletSprite(int dirOrdinal) {
        return sprite8x16(bulletTile(dirOrdinal), 2, SPRITE_PAL);
    }

    /**
     * 无敌力场（16×16）：基址 $29，每 2 帧在 $29/$2D 间换，恒用精灵组 2。
     *
     * <p>{@code AND #2 / ASL A / ADC #$29}（bc.asm:6014-6018）算出 0 或 4 的
     * 偏移，所以是**两帧一副**的抖动，而不是四帧循环。
     */
    public BufferedImage shieldSprite(int frameCounter) {
        return sprite16(0x29 + ((frameCounter >> 1) & 1) * 4, 2, SPRITE_PAL);
    }

    /** 道具卡片。 */
    public BufferedImage bonusSprite(int bonusNumber) {
        return sprite16(bonusTile(bonusNumber), 2, SPRITE_PAL);
    }

    /** 出场星芒闪烁，4 帧。 */
    public BufferedImage respawnSprite(int frame) {
        return sprite16(RESPAWN_BASE + Math.max(0, Math.min(3, frame)) * 4, 3, SPRITE_PAL);
    }

    /** 爆炸，3 帧（$F1/$F5/$F9）。 */
    public BufferedImage explosionSprite(int frame) {
        return sprite16(explosionTile(frame), 3, SPRITE_PAL);
    }

    // ---------------------------------------------------------------- HUD 字形
    /**
     * HUD 字形图块号。
     *
     * <p>原版 HUD 不走精灵，而是把字符串**直接写进背景 nametable**：
     * {@code String_to_Screen_Buffer}（bc.asm:3602-3622）逐字节
     * {@code LDA (LowPtr_Byte),Y} 后原样 {@code STA} 到 PPU 地址，
     * 中间没有任何码表转换，所以 ROM 里的字面量本身就是 tile 号——
     * 例如 {@code aHiscore:.BYTE "HISCORE"}（bc.asm:3098）与
     * {@code Reinforcement_Icons:.BYTE $6A,$6A,$FF}（bc.asm:3131）。
     *
     * <p>实测本 ROM 的 PT1 里 tile 号**等于 ASCII 码**：$48='H'、$49='I'、
     * $53='S'、$43='C'、$4F='O'、$52='R'、$45='E' 七个字母逐一可辨，
     * $30..$39 = '0'..'9'（$30 确为 0；$3A 只有底部两点，不是数字）。
     * 故无需自造映射表，直接 {@code BG + ord(c)}。
     *
     * <p><b>ROM 里没有中文</b>：A-Z/0-9 之外的槽位是空白或图形块，所以 HUD 的
     * 中文标签只能继续用矢量字体，本通道只覆盖数字与 ASCII。
     */
    public static int glyphTile(char c) {
        return BG + (glyphChar(c) & 0xFF);
    }

    /**
     * 本 ROM 的 HUD 字形是否覆盖该字符（不可辨的一律 false，由调用方回退矢量）。
     *
     * <p>除 0-9 / A-Z 外，额外放行三个**逐块 dump 过**的槽位：
     * <ul>
     *   <li>{@code ' '} $20：非零位 0，是真空白，跳格语义正确；</li>
     *   <li>{@code ','} $2C：实测是带尾巴的弧，即逗号，分数千分位要用；</li>
     *   <li>{@code '/'} $2F：实测是斜杠，「已击杀 / 总数」要用。</li>
     * </ul>
     * <b>{@code '+'}($2B) 与 {@code '-'}($2D) 不放行</b>：两块 dump 出来都不是
     * 十字／横杠，而是同一条从右上到左下的斜撇（$2B 非零 20 位、$2D 非零 13 位，
     * 只是撇的长短不同），画进 HUD 会被读成别的符号，所以命数溢出标记「+N」
     * 继续走矢量。原版要画横杠用的是另一个槽：{@code aHik:.BYTE "HIk"} 里的
     * {@code k}=$6B（bc.asm:3099-3101），实测 $6B 是居中两行横条（12/64 非零），
     * 那才是真正的连字符；$6B 当'-' 会串到 HUD 图标区，故不并入。
     *
     * <p><b>小写字母放行，但按大写取块</b>（见 {@link #glyphChar}）：
     * 「tile 号等于 ASCII」只对 $20..$5F 成立，$60 往后是另一批东西——实测
     * $61 全空（0/64）、$6A 与 $6E 是坦克类图标（33/64、40/64）、$6B 是横杠、
     * $6C/$6D 是关卡号旗标（{@code LevelFlag_Upper/Lower_Icons}，bc.asm:3132-3133）。
     * 所以 'a'..'z' 若不归一，"fps" 就会被画成三面旗子，而屏幕上依然"有东西"，
     * 肉眼一扫很容易放过。
     */
    public static boolean hasGlyph(char c) {
        return c >= '0' && c <= '9' || c >= 'A' && c <= 'Z'
                || c >= 'a' && c <= 'z' || c == ' ' || c == ',' || c == '/';
    }

    /**
     * 字符 → 用于取图块的规范字形：小写折成大写。
     *
     * <p>ROM 的 PT1 没有小写字母槽位（见 {@link #hasGlyph} 的说明），
     * 折大写是「能不能显示」的问题，不是「像不像」的问题——不折就会串成 HUD 图标。
     */
    public static char glyphChar(char c) {
        return c >= 'a' && c <= 'z' ? (char) (c - 32) : c;
    }

    /**
     * HUD 字形图块（背景表 PT1，色号 0 透明）。
     *
     * <p>子调色板取组 3 是<b>可见性取舍，不是 asm 取证</b>：原版 HUD 与战场共用
     * 整张背景调色板，具体组号由 nametable 属性字节决定，我没有解出 HUD 区域的
     * 属性值。这里按实测亮度定：组 3 的 c1..c3 = NES $00/$10/$20 → 亮度
     * 101/173/255，数字主体落在 c3（白 255）；组 0 的 c2 亮度仅 35，画出来发暗。
     *
     * <p><b>必须走透明模式</b>：色号 0 是 NES $0F 纯黑，若不透明地铺出去会在
     * HUD 卡片上打出黑底，而 {@code UiSelfTest.cardGap()} 靠精确匹配卡片色来数
     * 卡片，黑块会让「卡片不粘连」的断言失真。
     */
    public BufferedImage glyph(char c) {
        return tile(glyphTile(c), 3, LEVEL_PAL, true);
    }

    /**
     * 剩余敌人图标：$6A 两块**左右并排**拼成 16×8，返回原生分辨率。
     *
     * <p>取证：{@code Reinforcement_Icons:.BYTE $6A,$6A,$FF}（probe/bc.asm:3131，
     * 全 PRG 里这一串只命中 1 处，不存在歧义），由
     * {@code ReinforceToRAM}（bc.asm:1618-1626）交 {@code String_to_Screen_Buffer}
     * 原样写进背景；而 {@code PointAt_RightScrnColumn} 的注释
     * "info column has always two tiles"（bc.asm:1606）说明每个图标占**两个 tile**，
     * 即 16 宽 8 高，不是单块 8×8。
     *
     * <p>出场时换成 {@code Empty_Tile:.BYTE $11}（bc.asm:3134，函数体 1632-1640）——
     * 也就是原版"图标会随出场减少"，与本工程 {@code enemiesRemaining()}
     * 递减的画法一致。
     */
    public BufferedImage reinforceIcon() {
        if (reinforceCache != null) {
            return reinforceCache;
        }
        BufferedImage img = new BufferedImage(16, ChrSheet.TILE_SIZE,
                BufferedImage.TYPE_INT_ARGB);
        // 两块同字节，各自画进左右半格；透明模式与 glyph() 一致（色号 0 不铺黑底）
        for (int col = 0; col < 2; col++) {
            chr.drawSpriteTile(img, BG + 0x6A, col * ChrSheet.TILE_SIZE, 0, 3, LEVEL_PAL);
        }
        reinforceCache = img;
        return img;
    }

    /** {@link #reinforceIcon()} 的懒加载缓存——HUD 每帧要摆 20 个，不能每帧新建。 */
    private BufferedImage reinforceCache;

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

    /**
     * 方向与履带相位合成图块号。
     *
     * <p>参数 {@code trackPos} 就是原版 {@code Track_Pos} 的 <b>0 或 4</b>
     * （bc.asm:161-163），asm 里也是直接 {@code ADC Track_Pos}（bc.asm:5476-5477），
     * 所以这里按位取 {@code & 4} 而不是 {@code & 1} —— 早先写 {@code frame & 1}
     * 会让 0 与 4 都算出 0，履带动画恒为静止帧。
     */
    public static int tankTile(int base, int dirOrdinal, int trackPos) {
        return base + ROM_DIR[dirOrdinal & 3] * DIR_STEP + (trackPos & FRAME_STEP);
    }

    /** 子弹：$B1 + 方向×2（bc.asm:5707-5713，Indexed_SaveSpr 的 ASL A），恒用精灵组 2。 */
    public static int bulletTile(int dirOrdinal) {
        return BULLET_BASE + ROM_DIR[dirOrdinal & 3] * 2;
    }

    public static int respawnTile(int step) {
        return RESPAWN_BASE + Math.max(0, Math.min(2, step)) * 4;
    }
}
