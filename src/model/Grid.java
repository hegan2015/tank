package model;

/**
 * 地形网格，粒度是 cell（8×8px），共 26×26。
 *
 * <p>关卡数据以 tile（16px）书写，加载时一个字符展开成 2×2 个 cell。两级网格
 * 是这个游戏"手感像原版"的关键：砖墙缺口是 8px 粒度（需求 C2），只做 16px
 * 一级就做不出"一炮打掉半块砖"。
 *
 * <p>越界访问返回 {@link TileType#STEEL}：让"战场外"与"钢墙"共用同一套判定，
 * 省掉边界特判，语义也正确（都不能通过）。
 */
public final class Grid {

    private final byte[] cells = new byte[Tuning.CELLS * Tuning.CELLS];

    /** 基地左上角的 tile 坐标，固定为 (6,11)。 */
    public static final int BASE_TX = 6;
    public static final int BASE_TY = 11;

    public static int index(int cx, int cy) {
        return cy * Tuning.CELLS + cx;
    }

    public byte at(int cx, int cy) {
        if (cx < 0 || cy < 0 || cx >= Tuning.CELLS || cy >= Tuning.CELLS) {
            return TileType.STEEL;
        }
        return cells[index(cx, cy)];
    }

    public void set(int cx, int cy, byte type) {
        if (cx < 0 || cy < 0 || cx >= Tuning.CELLS || cy >= Tuning.CELLS) return;
        cells[index(cx, cy)] = type;
    }

    /** 把一个 tile（2×2 cell）整体设为某地形。 */
    public void fillTile(int tx, int ty, byte type) {
        int cx = tx * Tuning.TILE / Tuning.CELL;
        int cy = ty * Tuning.TILE / Tuning.CELL;
        for (int dy = 0; dy < Tuning.TILE / Tuning.CELL; dy++) {
            for (int dx = 0; dx < Tuning.TILE / Tuning.CELL; dx++) {
                set(cx + dx, cy + dy, type);
            }
        }
    }

    /** 读取某 tile 左上角 cell 的地形，供"这块砖是什么"这类粗粒度查询。 */
    public byte tileAt(int tx, int ty) {
        return at(tx * Tuning.TILE / Tuning.CELL, ty * Tuning.TILE / Tuning.CELL);
    }

    /** 基地矩形（2×2 大格 = 32×32px）。 */
    public static Rect baseRect() {
        return new Rect(BASE_TX * Tuning.TILE, BASE_TY * Tuning.TILE,
                Tuning.BASE_TILES * Tuning.TILE, Tuning.BASE_TILES * Tuning.TILE);
    }

    /** 某 tile 是否属于基地区域。 */
    public static boolean isBaseTile(int tx, int ty) {
        return tx >= BASE_TX && tx < BASE_TX + Tuning.BASE_TILES
                && ty >= BASE_TY && ty < BASE_TY + Tuning.BASE_TILES;
    }

    /** 清空全部地形（测试与关卡重载用）。 */
    public void clear() {
        java.util.Arrays.fill(cells, TileType.EMPTY);
    }

    /** 统计某地形的 cell 数量，供自测与调试。 */
    public int count(byte type) {
        int n = 0;
        for (byte c : cells) if (c == type) n++;
        return n;
    }
}
