package model;

/** 临时探针：扫描全部关卡里 整块同质 的地形 tile（供测试挑坐标）。用完删除。 */
public final class ProbeMap {
    public static void main(String[] args) {
        for (int st = 1; st <= 35; st++) scan(st, TileType.GRASS);
    }

    private static void scan(int stage, byte type) {
        Grid g = StageData.load(stage);
        StringBuilder hits = new StringBuilder();
        int n = 0;
        for (int ty = 0; ty < Tuning.TILES; ty++) {
            for (int tx = 0; tx < Tuning.TILES; tx++) {
                boolean all = true;
                for (int dy = 0; dy < 2 && all; dy++) {
                    for (int dx = 0; dx < 2; dx++) {
                        if (g.at(tx * 2 + dx, ty * 2 + dy) != type) { all = false; break; }
                    }
                }
                if (all) {
                    n++;
                    if (n <= 20) hits.append("(").append(tx).append(",").append(ty).append(") ");
                }
            }
        }
        if (n > 0) System.out.printf("第 %d 关 纯 %s tile 共 %d 个: %s%n", stage, TileType.name(type), n, hits);
    }
}
