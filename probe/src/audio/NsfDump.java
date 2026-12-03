package audio;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 只读探针：跑原版 NSF 的 6502 代码，dump 出对 APU 寄存器的写入序列。
 *
 * <p>目的是给「本项目音效像不像商业版」提供事实依据，而不是靠耳朵争论。
 * 输出的 period/duty/volume 就是原版真实参数。
 */
public final class NsfDump {

    public static void main(String[] args) throws Exception {
        Path p = Path.of(args.length > 0 ? args[0]
                : "nsf/Battle City (1985-09-09)(Namco).nsf");
        NsfPlayer nsf = new NsfPlayer(p);
        System.out.println("名字 : " + nsf.name());
        System.out.println("作者 : " + nsf.artist());
        System.out.println("版权 : " + nsf.copyright());
        System.out.printf("曲目数=%d  load=$%04X init=$%04X play=$%04X%n",
                nsf.totalSongs, nsf.loadAddr, nsf.initAddr, nsf.playAddr);
        System.out.println();

        for (int song = 0; song < nsf.totalSongs; song++) {
            nsf.reset();
            nsf.call(nsf.initAddr, song);
            List<int[]> all = new ArrayList<>();
            int frames = 600;   // 10 秒
            for (int f = 0; f < frames; f++) {
                nsf.frame = f;
                nsf.call(nsf.playAddr, 0);
                all.addAll(nsf.writes);
                nsf.writes.clear();
            }
            if (all.isEmpty()) { System.out.printf("曲目 %d：无 APU 写入%n", song); continue; }

            // 统计每个寄存器的取值分布，能看出脉冲波音高范围与音量档位
            Map<Integer, List<Integer>> byReg = new LinkedHashMap<>();
            for (int[] w : all) byReg.computeIfAbsent(w[0], k -> new ArrayList<>()).add(w[1]);

            System.out.printf("=== 曲目 %d：%d 次 APU 写入，%d 个寄存器 ===%n",
                    song, all.size(), byReg.size());
            for (Map.Entry<Integer, List<Integer>> e : byReg.entrySet()) {
                int reg = e.getKey();
                List<Integer> vs = e.getValue();
                int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
                Map<Integer, Integer> hist = new LinkedHashMap<>();
                for (int v : vs) {
                    min = Math.min(min, v); max = Math.max(max, v);
                    hist.merge(v, 1, Integer::sum);
                }
                System.out.printf("  $%04X  n=%-5d 范围[%d,%d] 取值种数=%d%n",
                        reg, vs.size(), min, max, hist.size());
                // 脉冲波高 2 位（周期高位），低 3 位是音量/包络
                if (reg == 0x4000 || reg == 0x4004) {
                    List<Integer> duties = new ArrayList<>();
                    for (int v : vs) { int d = (v >> 6) & 3; if (!duties.contains(d)) duties.add(d); }
                    System.out.println("        duty 档位: " + duties);
                }
                if (reg == 0x4015) continue;
                if (hist.size() <= 12) System.out.println("        取值: " + hist.keySet());
            }
            System.out.println();
        }
    }
}
