import ui.Theme;
import java.awt.Color;
import java.util.LinkedHashMap;
import java.util.Map;

/** 一次性探针：地形/实体主色两两色差，找出可能互相混淆的颜色对。 */
public class TmpPal {
    static Map<String, Color> m = new LinkedHashMap<>();
    public static void main(String[] a) {
        m.put("砖 BRICK", Theme.BRICK);
        m.put("钢 STEEL", Theme.STEEL);
        m.put("水 WATER_A", Theme.WATER_A);
        m.put("草 GRASS", Theme.GRASS);
        m.put("冰 ICE", Theme.ICE);

        String[] k = m.keySet().toArray(new String[0]);
        System.out.println("=== 地形主色两两 RGB 曼哈顿距离（<60 视为易混淆）===");
        for (int i = 0; i < k.length; i++)
            for (int j = i + 1; j < k.length; j++) {
                int d = dist(m.get(k[i]), m.get(k[j]));
                System.out.printf("%-14s vs %-14s = %3d %s%n", k[i], k[j], d, d < 60 ? "  <== 易混淆" : "");
            }

        System.out.println();
        System.out.println("=== 地形 vs 战场底色 BG (0x0A0A0A) ===");
        for (String s : k) {
            int d = dist(m.get(s), Theme.BG);
            System.out.printf("%-14s vs BG = %3d %s%n", s, d, d < 60 ? "  <== 太接近，看不出来" : "");
        }

        System.out.println();
        System.out.println("=== 玩家 vs 敌人 vs 地形 ===");
        m.clear();
        m.put("玩家1", Theme.PLAYER_BODY);
        m.put("玩家2", Theme.PLAYER2_BODY);
        m.put("砖", Theme.BRICK);
        m.put("草", Theme.GRASS);
        String[] q = m.keySet().toArray(new String[0]);
        for (int i = 0; i < q.length; i++)
            for (int j = i + 1; j < q.length; j++) {
                int d = dist(m.get(q[i]), m.get(q[j]));
                System.out.printf("%-6s vs %-6s = %3d %s%n", q[i], q[j], d, d < 60 ? "  <== 易混淆" : "");
            }
    }

    static int dist(Color x, Color y) {
        return Math.abs(x.getRed() - y.getRed()) + Math.abs(x.getGreen() - y.getGreen())
                + Math.abs(x.getBlue() - y.getBlue());
    }
}
