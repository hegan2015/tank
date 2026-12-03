package audio;

import java.nio.file.Path;

/** 只读探针：打印指定 track 前 N 帧的原始 APU 写入，用于甄别伪影。 */
public final class OneTrack {
    public static void main(String[] args) throws Exception {
        Path p = Path.of("nsf/Battle City (1985-09-09)(Namco).nsf");
        int song = Integer.parseInt(args[0]);
        int frames = args.length > 1 ? Integer.parseInt(args[1]) : 24;
        NsfPlayer nsf = new NsfPlayer(p);
        nsf.reset();
        nsf.call(nsf.initAddr, song);
        System.out.println("=== track " + song + " 前 " + frames + " 帧原始写入 ===");
        for (int f = 0; f < frames; f++) {
            nsf.frame = f;
            nsf.call(nsf.playAddr, 0);
            if (nsf.writes.isEmpty()) { System.out.printf("f=%-3d (无写入)%n", f); continue; }
            StringBuilder sb = new StringBuilder();
            for (int[] w : nsf.writes) sb.append(String.format("$%04X=%02X ", w[0], w[1]));
            System.out.printf("f=%-3d %s%n", f, sb);
            nsf.writes.clear();
        }
    }
}
