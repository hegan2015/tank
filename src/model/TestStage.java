package model;

/** 原版 35 关地图的合法性校验：写错一张图，这里就失败。 */
public final class TestStage {

    private TestStage() {}

    public static void run(Asserts a) {
        a.group("S1 关卡数量与构成");
        a.eqInt("共 35 关", 35, StageData.count());
        for (int s = 1; s <= StageData.count(); s++) {
            EnemyType[] comp = StageData.composition(s);
            a.eqInt("第" + s + "关敌人总数 = " + Tuning.ENEMY_PER_STAGE,
                    Tuning.ENEMY_PER_STAGE, comp.length);
        }

        a.group("S2 地图尺寸");
        boolean allRowsOk = true;
        boolean allCountOk = true;
        for (int s = 1; s <= StageData.count(); s++) {
            String[] rows = StageData.mapRows(s);
            if (rows.length != Tuning.TILES) allCountOk = false;
            for (String r : rows) {
                if (r.length() != Tuning.TILES * 2) allRowsOk = false;
            }
        }
        a.isTrue("每关都是 13 行", allCountOk);
        a.isTrue("每行 26 字符（13 tile × 2）", allRowsOk);

        a.group("S3 敌人生成点可站立");
        // 生成点与坦克同尺寸（1 tile = 2×2 cell）：左上 (0,0)、中上 (6,0)、右上 (12,0)。
        // 用 terrainFree 而不是「必须是 '.'」：原版第 32 关两角就是冰地（If），
        // 坦克照样能站上去，按字符白名单判会误报。
        for (int s = 1; s <= StageData.count(); s++) {
            Grid g = StageData.load(s);
            boolean ok = true;
            for (EnemySpawner.Spot sp : EnemySpawner.SPOTS) {
                if (!Collision.terrainFree(g, sp.rect())) ok = false;
            }
            a.isTrue("第" + s + "关三个敌人生成点无地形阻挡", ok);
        }

        a.group("S4 玩家出生点为空");
        int px = Tuning.PLAYER_SPAWN_TX;
        int py = Tuning.PLAYER_SPAWN_TY;
        for (int s = 1; s <= StageData.count(); s++) {
            String[] rows = StageData.mapRows(s);
            a.eqChar("第" + s + "关玩家出生点 tile 为空", '.', rows[py].charAt(px * 2));
        }

        a.group("S5 装载后基地完整 2×2");
        for (int s = 1; s <= StageData.count(); s++) {
            Grid g = StageData.load(s);
            boolean ok = true;
            for (int ty = Grid.BASE_TY; ty < Grid.BASE_TY + Tuning.BASE_TILES; ty++) {
                for (int tx = Grid.BASE_TX; tx < Grid.BASE_TX + Tuning.BASE_TILES; tx++) {
                    for (int cy = 0; cy < 2; cy++) {
                        for (int cx = 0; cx < 2; cx++) {
                            if (g.at(tx * 2 + cx, ty * 2 + cy) != TileType.BASE) ok = false;
                        }
                    }
                }
            }
            a.isTrue("第" + s + "关基地 4 tile 全为 BASE", ok);
        }

        a.group("S6 玩家出生点可站立");
        for (int s = 1; s <= StageData.count(); s++) {
            Grid g = StageData.load(s);
            Rect spawn = new Rect(Tuning.PLAYER_SPAWN_TX * Tuning.TILE,
                    Tuning.PLAYER_SPAWN_TY * Tuning.TILE,
                    Tuning.TANK_SIZE, Tuning.TANK_SIZE);
            boolean ok = Collision.tankCanOccupy(g, java.util.List.of(), spawn, null);
            a.isTrue("第" + s + "关玩家出生点无地形阻挡", ok);
        }

        a.group("S7 地图编码合法（类型字符 + hex 子块掩码）");
        int bad = 0;
        for (int s = 1; s <= StageData.count(); s++) {
            for (String r : StageData.mapRows(s)) {
                for (int i = 0; i < r.length(); i += 2) {
                    if (".BSWGIE".indexOf(r.charAt(i)) < 0) bad++;
                    if (Character.digit(r.charAt(i + 1), 16) < 0) bad++;
                }
            }
        }
        a.eqInt("非法字符总数", 0, bad);
    }
}
