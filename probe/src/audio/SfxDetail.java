package audio;

import java.nio.file.Path;

/**
 * 只读探针：导出指定 track 的完整 APU 写入序列（含帧号与换算后的频率）。
 * 用于把原版音效参数逐条抄下来，替换本项目「风格重建」的参量表。
 */
public final class SfxDetail {

    static final double CPU = 1789772.727;

    public static void main(String[] args) throws Exception {
        Path p = Path.of("nsf/Battle City (1985-09-09)(Namco).nsf");
        int[] songs = {3, 6, 9, 12, 14, 15, 20};
        int frames = 120;

        NsfPlayer nsf = new NsfPlayer(p);
        String[] chName = {"pulse1", "pulse2", "tri", "noise"};
        int[] base = {0x4000, 0x4004, 0x4008, 0x400C};

        for (int song : songs) {
            nsf.reset();
            nsf.call(nsf.initAddr, song);
            System.out.println("======== track " + song + " ========");

            int[] period = new int[2];
            for (int f = 0; f < frames; f++) {
                nsf.frame = f;
                nsf.call(nsf.playAddr, 0);
                for (int[] w : nsf.writes) {
                    int reg = w[0], v = w[1];
                    String tag = null;
                    for (int c = 0; c < 4; c++) {
                        int off = reg - base[c];
                        if (off >= 0 && off <= 3) {
                            switch (off) {
                                case 0 -> tag = chName[c] + " CTRL duty=" + ((v >> 6) & 3)
                                        + " 恒定=" + (((v & 0x10) != 0) ? "Y" : "N")
                                        + " vol=" + (v & 0x0F);
                                case 1 -> tag = chName[c] + " sweep env=$" + String.format("%02X", v);
                                case 2 -> {
                                    if (c < 2) { period[c] = (period[c] & 0x700) | v; }
                                    tag = chName[c] + " period_lo=" + v
                                            + (c < 2 ? String.format("  → %.0fHz", CPU / (16.0 * (period[c] + 1))) : "");
                                }
                                case 3 -> {
                                    if (c < 2) { period[c] = (period[c] & 0xFF) | ((v & 7) << 8); }
                                    tag = chName[c] + " period_hi=" + (v & 7) + " len=" + (v >> 3)
                                            + (c < 2 ? String.format("  → %.0fHz", CPU / (16.0 * (period[c] + 1))) : "");
                                }
                            }
                            if (tag != null) break;
                        }
                    }
                    if (tag == null) tag = String.format("$%04X = %d", reg, v);
                    System.out.printf("  f=%-3d %s%n", f, tag);
                }
                nsf.writes.clear();
            }
            System.out.println();
        }
    }
}
