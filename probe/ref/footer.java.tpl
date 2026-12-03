    };

    private static EnemyType[] compose(int normal, int fast, int power, int armor) {
        int total = normal + fast + power + armor;
        if (total != Tuning.ENEMY_PER_STAGE) {
            throw new IllegalStateException(
                    "关卡构成总数必须是 " + Tuning.ENEMY_PER_STAGE + "，实际 " + total);
        }
        EnemyType[] q = new EnemyType[total];
        int i = 0;
        for (int k = 0; k < normal; k++) q[i++] = EnemyType.NORMAL;
        for (int k = 0; k < fast; k++) q[i++] = EnemyType.FAST;
        for (int k = 0; k < power; k++) q[i++] = EnemyType.POWER;
        for (int k = 0; k < armor; k++) q[i++] = EnemyType.ARMOR;
        return q;
    }

    public static int count() {
        return MAPS.length;
    }

    /** 取第 stage 关（1 起）的原始地图行，返回副本防止外部修改。 */
    public static String[] mapRows(int stage) {
        checkStage(stage);
        return MAPS[stage - 1].clone();
    }

    /** 取第 stage 关的敌人队列（20 辆，顺序即出场顺序）。 */
    public static EnemyType[] composition(int stage) {
        checkStage(stage);
        return COMPOSITIONS[stage - 1].clone();
    }

    private static void checkStage(int stage) {
        if (stage < 1 || stage > MAPS.length) {
            throw new IllegalArgumentException("关卡号越界: " + stage);
        }
    }

    /** 把第 stage 关（1 起）加载成地形网格。 */
    public static Grid load(int stage) {
        checkStage(stage);
        Grid g = new Grid();
        String[] rows = MAPS[stage - 1];
        for (int ty = 0; ty < Tuning.TILES; ty++) {
            String row = rows[ty];
            for (int tx = 0; tx < Tuning.TILES; tx++) {
                char type = row.charAt(tx * 2);
                int bits = hexBits(row.charAt(tx * 2 + 1));
                byte t = typeOf(type);
                if (t == TileType.BRICK || t == TileType.STEEL) {
                    // 一个 16px tile = 2×2 个 8px cell，按 4 bit 掩码逐格落位
                    if ((bits & 0b0001) != 0) g.set(tx * 2, ty * 2, t);
                    if ((bits & 0b0010) != 0) g.set(tx * 2 + 1, ty * 2, t);
                    if ((bits & 0b0100) != 0) g.set(tx * 2, ty * 2 + 1, t);
                    if ((bits & 0b1000) != 0) g.set(tx * 2 + 1, ty * 2 + 1, t);
                } else if (t != TileType.EMPTY) {
                    g.fillTile(tx, ty, t);
                }
            }
        }
        // 强制基地 2×2 大格完整（原版 35 关基地位置相同，数据里不重复记录）
        for (int ty = Grid.BASE_TY; ty < Grid.BASE_TY + Tuning.BASE_TILES; ty++) {
            for (int tx = Grid.BASE_TX; tx < Grid.BASE_TX + Tuning.BASE_TILES; tx++) {
                g.fillTile(tx, ty, TileType.BASE);
            }
        }
        return g;
    }

    private static byte typeOf(char c) {
        return switch (c) {
            case 'B' -> TileType.BRICK;
            case 'S' -> TileType.STEEL;
            case 'W' -> TileType.WATER;
            case 'G' -> TileType.GRASS;
            case 'I' -> TileType.ICE;
            default -> TileType.EMPTY;
        };
    }

    private static int hexBits(char c) {
        int v = Character.digit(c, 16);
        return v < 0 ? 0b1111 : v;
    }
}
