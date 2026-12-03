package audio;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Path;

/**
 * 只读探针：把 NSF 的每个 track 渲染成 wav，供人耳判定「哪个 track 是哪个音效」。
 *
 * <p>为什么要渲染：NSF 不带事件标签，寄存器数据只能说明「有多少音」，
 * 说不出「这是开炮还是爆炸」。唯一可靠的判定方式是听。
 */
public final class NsfRender {

    static final double CPU = 1789772.727;
    static final int RATE = 22050;
    static final int[] LENGTH_TABLE = {
            10, 254, 20, 2, 40, 4, 80, 6, 160, 8, 60, 10, 14, 12, 26, 14,
            12, 16, 24, 18, 48, 20, 96, 22, 192, 24, 72, 26, 16, 28, 32, 30
    };
    /** 四档占空比的方波表（长度 8，按 12.5/25/50/75% 高电平比例）。 */
    static final int[][] DUTY = {
            {0, 0, 0, 0, 0, 0, 0, 1},
            {0, 0, 0, 0, 0, 0, 1, 1},
            {0, 0, 0, 0, 1, 1, 1, 1},
            {0, 0, 1, 1, 1, 1, 1, 1}
    };

    static final class Ch {
        int ctrl, period, length, envVol = 15, envDiv, sweep;
        boolean enabled, constant, halt;
        double phase;
        int lfsr = 1;
        boolean audible() { return enabled && length > 0 && (constant ? (ctrl & 0x0F) > 0 : envVol > 0); }
        int vol() { return constant ? (ctrl & 0x0F) : envVol; }
    }

    public static void main(String[] args) throws Exception {
        Path p = Path.of("nsf/Battle City (1985-09-09)(Namco).nsf");
        File outDir = new File("rendered");
        outDir.mkdirs();
        int maxFrames = 900;   // 15s 上限

        NsfPlayer nsf = new NsfPlayer(p);
        for (int song = 0; song < nsf.totalSongs; song++) {
            nsf.reset();
            nsf.call(nsf.initAddr, song);
            Ch[] ch = {new Ch(), new Ch(), new Ch(), new Ch()};

            ByteArrayOutputStream pcm = new ByteArrayOutputStream();
            int lastAudible = -1;
            for (int f = 0; f < maxFrames; f++) {
                nsf.frame = f;
                nsf.call(nsf.playAddr, 0);
                apply(nsf.writes, ch);
                nsf.writes.clear();

                // 渲染这一帧到 PCM
                int samplesPerFrame = (int) Math.round((double) RATE / 60.0);
                for (int s = 0; s < samplesPerFrame; s++) {
                    int mix = 0;
                    for (int c = 0; c < 3; c++) mix += sample(ch[c], c);
                    mix += sampleNoise(ch[3]);
                    mix = Math.max(-32767, Math.min(32767, mix * 4));
                    pcm.write(mix & 0xFF);
                    pcm.write((mix >> 8) & 0xFF);
                }

                boolean any = false;
                for (Ch c : ch) {
                    if (c.length > 0 && !c.halt) c.length = Math.max(0, c.length - 2);
                    if (!c.constant && c.length > 0) {
                        if (++c.envDiv >= ((c.ctrl & 0x0F) + 1) * 4) { c.envDiv = 0; if (c.envVol > 0) c.envVol--; }
                    }
                    if (c.audible()) any = true;
                }
                if (any) lastAudible = f;
            }

            // 裁掉尾部静音：只保留到最后一次发声之后 0.3s
            byte[] all = pcm.toByteArray();
            int keepSamples = lastAudible < 0 ? 0
                    : Math.min(all.length / 2, (lastAudible + 1) * 368 + 18 * 368);
            byte[] data = new byte[keepSamples * 2];
            System.arraycopy(all, 0, data, 0, data.length);

            File out = new File(outDir, String.format("track%02d.wav", song));
            writeWav(out, data);

            int peak = 0;
            for (int i = 0; i + 1 < data.length; i += 2) {
                int v = (short) ((data[i] & 0xFF) | (data[i + 1] << 8));
                peak = Math.max(peak, Math.abs(v));
            }
            System.out.printf("track %02d  %6.2fs  峰值=%-6d %s%n",
                    song, keepSamples / (double) RATE, peak, out.getName());
        }
    }

    private static int sample(Ch c, int idx) {
        if (!c.audible()) return 0;
        if (idx == 2) {   // triangle
            if ((c.ctrl & 0x7F) == 0) return 0;
            c.phase += CPU / (32.0 * (c.period + 1)) / RATE;
            if (c.phase >= 1) c.phase -= 1;
            int step = (int) (c.phase * 32);
            int tri = step < 16 ? 15 - step : step - 16;
            return (tri - 7) * 60;
        }
        c.phase += CPU / (16.0 * (c.period + 1)) / RATE;
        if (c.phase >= 8) c.phase -= 8;
        int bit = DUTY[(c.ctrl >> 6) & 3][(int) c.phase];
        return bit == 1 ? c.vol() * 110 : -c.vol() * 110;
    }

    private static int sampleNoise(Ch c) {
        if (!c.audible()) return 0;
        double freq = 120.0;
        c.phase += freq / RATE;
        if (c.phase >= 1) {
            c.phase -= 1;
            int fb = ((c.lfsr ^ (c.lfsr >> 1)) & 1);
            c.lfsr = (c.lfsr >> 1) | (fb << 14);
        }
        return (c.lfsr & 1) == 1 ? c.vol() * 110 : -c.vol() * 110;
    }

    private static void apply(java.util.List<int[]> writes, Ch[] ch) {
        int[] base = {0x4000, 0x4004, 0x4008, 0x400C};
        for (int[] w : writes) {
            int reg = w[0], v = w[1];
            if (reg == 0x4015) { for (int c = 0; c < 4; c++) ch[c].enabled = ((v >> c) & 1) != 0; continue; }
            if (reg == 0x4017) continue;
            for (int c = 0; c < 4; c++) {
                int off = reg - base[c];
                if (off < 0 || off > 3) continue;
                Ch s = ch[c];
                switch (off) {
                    case 0 -> { s.ctrl = v; s.halt = (v & 0x20) != 0; s.constant = (v & 0x10) != 0;
                                if (!s.constant) { s.envVol = 15; s.envDiv = 0; } }
                    case 1 -> s.sweep = v;
                    case 2 -> s.period = (s.period & 0x700) | v;
                    case 3 -> { s.period = (s.period & 0xFF) | ((v & 7) << 8);
                                if (s.enabled) s.length = LENGTH_TABLE[(v >> 3) & 0x1F]; }
                }
            }
        }
    }

    private static void writeWav(File f, byte[] pcm) throws IOException {
        int dataLen = pcm.length;
        try (FileOutputStream os = new FileOutputStream(f)) {
            os.write("RIFF".getBytes()); writeInt(os, 36 + dataLen); os.write("WAVE".getBytes());
            os.write("fmt ".getBytes()); writeInt(os, 16); writeShort(os, 1); writeShort(os, 1);
            writeInt(os, RATE); writeInt(os, RATE * 2); writeShort(os, 2); writeShort(os, 16);
            os.write("data".getBytes()); writeInt(os, dataLen); os.write(pcm);
        }
    }
    private static void writeInt(FileOutputStream os, int v) throws IOException {
        os.write(v & 0xFF); os.write((v >> 8) & 0xFF); os.write((v >> 16) & 0xFF); os.write((v >> 24) & 0xFF);
    }
    private static void writeShort(FileOutputStream os, int v) throws IOException {
        os.write(v & 0xFF); os.write((v >> 8) & 0xFF);
    }
}
