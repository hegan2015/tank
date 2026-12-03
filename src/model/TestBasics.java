package model;

/**
 * 阶段 1 自测：网格、矩形、地形表。
 *
 * <p>这些是最底层的约定，后续所有规则都建立在它们之上，所以单独成类、
 * 单独可跑，定位失败时不必翻整个 SelfTest。
 */
public final class TestBasics {

    private TestBasics() {}

    public static void run(Asserts a) {
        a.group("A1 网格换算");

        a.eqInt("CELLS = 26", 26, Tuning.CELLS);
        a.eqInt("FIELD = 208", 208, Tuning.FIELD);
        a.eqInt("TILE/CELL = 2", 2, Tuning.TILE / Tuning.CELL);

        Grid g = new Grid();
        // tile(0,0) 覆盖 cell (0,0)(1,0)(0,1)(1,1)
        g.fillTile(0, 0, TileType.BRICK);
        a.eqInt("tile(0,0) → cell(0,0)", TileType.BRICK, g.at(0, 0));
        a.eqInt("tile(0,0) → cell(1,1)", TileType.BRICK, g.at(1, 1));
        a.eqInt("tile(0,0) 不影响 cell(2,0)", TileType.EMPTY, g.at(2, 0));
        a.eqInt("fillTile 恰好填 4 个 cell", 4, g.count(TileType.BRICK));

        // 越界返回 STEEL：与"战场外不能通过"共用同一套判定
        a.eqInt("越界 at(-1,0) = STEEL", TileType.STEEL, g.at(-1, 0));
        a.eqInt("越界 at(26,26) = STEEL", TileType.STEEL, g.at(26, 26));

        g.clear();
        a.eqInt("clear 后无砖", 0, g.count(TileType.BRICK));

        a.group("A4 地形通行矩阵");
        a.eqInt("通行表长度 == 地形种类数", TileType.COUNT, TileType.tableLength());

        // 坦克：砖钢水基地挡；草冰不挡
        a.isTrue ("坦克被砖阻挡", TileType.blocksTank(TileType.BRICK));
        a.isTrue ("坦克被钢阻挡", TileType.blocksTank(TileType.STEEL));
        a.isTrue ("坦克被水阻挡", TileType.blocksTank(TileType.WATER));
        a.isTrue ("坦克被基地阻挡", TileType.blocksTank(TileType.BASE));
        a.isFalse("坦克可过草",  TileType.blocksTank(TileType.GRASS));
        a.isFalse("坦克可过冰",  TileType.blocksTank(TileType.ICE));
        a.isFalse("坦克可过空",  TileType.blocksTank(TileType.EMPTY));

        // 子弹：砖钢基地挡；水草冰不挡  ← C4/C5 的唯一出处
        a.isTrue ("子弹被砖阻挡", TileType.blocksBullet(TileType.BRICK));
        a.isTrue ("子弹被钢阻挡", TileType.blocksBullet(TileType.STEEL));
        a.isTrue ("子弹被基地阻挡", TileType.blocksBullet(TileType.BASE));
        a.isFalse("子弹可过水（C4）", TileType.blocksBullet(TileType.WATER));
        a.isFalse("子弹可过草（C5）", TileType.blocksBullet(TileType.GRASS));
        a.isFalse("子弹可过冰", TileType.blocksBullet(TileType.ICE));

        a.group("Rect 几何");
        Rect r = new Rect(0, 0, 16, 16);
        a.isTrue ("同位置重叠", r.overlaps(new Rect(0, 0, 16, 16)));
        a.isTrue ("部分重叠", r.overlaps(new Rect(8, 8, 16, 16)));
        a.isFalse("边界相接不算重叠", r.overlaps(new Rect(16, 0, 16, 16)));
        a.isFalse("完全分离", r.overlaps(new Rect(100, 100, 16, 16)));

        // cell 覆盖范围：16px 的矩形从 x=8 起，只覆盖 cell 1..2，不含 3
        Rect r2 = new Rect(8, 0, 16, 16);
        a.eqInt("cellLeft", 1, r2.cellLeft());
        a.eqInt("cellRight", 2, r2.cellRight());
        Rect r3 = new Rect(0, 0, 16, 16);
        a.eqInt("cellRight 不含右开边界", 1, r3.cellRight());

        a.group("基地几何");
        Rect base = Grid.baseRect();
        a.eqInt("基地 32×32", 32, (int) base.w);
        // 13 列是奇数，2 格宽的基地无法精确居中（原版同样偏半格）。
        // 断言"偏离战场中心不超过 1 大格"，而不是精确相等。
        double offCenter = Math.abs(base.centerX() - Tuning.FIELD / 2.0);
        a.isTrue("基地在底部中央(偏差 " + (int) offCenter + "px ≤ 1 格)", offCenter <= Tuning.TILE);
        a.isTrue("基地贴底", base.bottom() <= Tuning.FIELD);
        a.isTrue("基地不与边界外重叠", base.bottom() == Tuning.FIELD);
        a.isTrue("tile(6,11) 属于基地", Grid.isBaseTile(6, 11));
        a.isTrue("tile(7,12) 属于基地", Grid.isBaseTile(7, 12));
        a.isFalse("tile(5,11) 不属于基地", Grid.isBaseTile(5, 11));
        a.isFalse("tile(6,10) 不属于基地", Grid.isBaseTile(6, 10));

        a.group("Dir 向量");
        a.eqInt("UP.dx = 0", 0, Dir.UP.dx());
        a.eqInt("UP.dy = -1", -1, Dir.UP.dy());
        a.eqInt("DOWN.dy = 1", 1, Dir.DOWN.dy());
        a.eqInt("LEFT.dx = -1", -1, Dir.LEFT.dx());
        a.eqInt("RIGHT.dx = 1", 1, Dir.RIGHT.dx());
        a.eq("UP 反向", Dir.DOWN, Dir.UP.opposite());
        a.isTrue("LEFT 是水平", Dir.LEFT.isHorizontal());
        a.isFalse("UP 不是水平", Dir.UP.isHorizontal());
    }
}
