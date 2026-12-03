package model;

/**
 * 地形种类与通行表。
 *
 * <p>通行规则用<b>查表</b>而非散落的 {@code if}，是刻意的：需求里的
 * "水挡坦克不挡子弹"（C4）、"草挡视线不挡人"（C5）这类容易搞错的规则，
 * 在代码里只允许有一处定义。自测直接对表断言。
 */
public final class TileType {

    private TileType() {}

    public static final byte EMPTY = 0;
    public static final byte BRICK = 1;
    public static final byte STEEL = 2;
    public static final byte WATER = 3;
    public static final byte GRASS  = 4;
    public static final byte ICE    = 5;
    public static final byte BASE   = 6;

    /** 地形种类总数，用于校验表长度。 */
    public static final int COUNT = 7;

    /**
     * 坦克是否被该地形阻挡。
     *
     * <p>砖、钢、水、基地阻挡；草与冰不阻挡。
     */
    private static final boolean[] BLOCK_TANK = {
            false,  // EMPTY
            true,   // BRICK
            true,   // STEEL
            true,   // WATER
            false,  // GRASS
            false,  // ICE
            true,   // BASE
    };

    /**
     * 子弹是否被该地形阻挡。
     *
     * <p>砖、钢、基地阻挡；<b>水放行</b>（子弹从水面飞过，C4）；
     * 草放行（C5）；冰放行。
     */
    private static final boolean[] BLOCK_BULLET = {
            false,  // EMPTY
            true,   // BRICK
            true,   // STEEL
            false,  // WATER  ← 关键差异
            false,  // GRASS
            false,  // ICE
            true,   // BASE
    };

    public static boolean blocksTank(byte t) {
        return t >= 0 && t < COUNT && BLOCK_TANK[t];
    }

    public static boolean blocksBullet(byte t) {
        return t >= 0 && t < COUNT && BLOCK_BULLET[t];
    }

    public static boolean isIce(byte t) { return t == ICE; }

    /** 供自测校验表长度与地形数一致。 */
    public static int tableLength() { return BLOCK_TANK.length; }

    public static String name(byte t) {
        return switch (t) {
            case EMPTY -> "EMPTY";
            case BRICK -> "BRICK";
            case STEEL -> "STEEL";
            case WATER -> "WATER";
            case GRASS -> "GRASS";
            case ICE   -> "ICE";
            case BASE  -> "BASE";
            default -> "?" + t;
        };
    }
}
