package audio;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

/** 一次性核查：把 28 条音效分别渲染成 wav，供与 NSF 真实渲染结果（probe/rendered）对比。 */
public class TmpDump {
    public static void main(String[] args) throws IOException {
        Path dir = Path.of(args.length > 0 ? args[0] : "out-probe/snd");
        Files.createDirectories(dir);
        for (int id = 0; id < SoundRom.SLOTS; id++) {
            SoundRom.Driver d = new SoundRom.Driver(new int[]{id});
            SoundSynth.Clip c = d.render(12.0);
            Files.write(dir.resolve(String.format("sound%02d.wav", id)), wav(c.pcm()));
            System.out.printf("%2d %-18s %6.3fs%n", id, SoundRom.name(id), c.seconds());
        }
    }

    private static byte[] wav(byte[] pcm) {
        int rate = (int) SoundSynth.SAMPLE_RATE;
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        writeLE(body, "RIFF", 4);
        writeIntLE(body, 36 + pcm.length);
        writeLE(body, "WAVEfmt ", 8);
        writeIntLE(body, 16);
        writeShortLE(body, 1);       // PCM
        writeShortLE(body, 1);       // mono
        writeIntLE(body, rate);
        writeIntLE(body, rate * 2);
        writeShortLE(body, 2);
        writeShortLE(body, 16);
        writeLE(body, "data", 4);
        writeIntLE(body, pcm.length);
        body.writeBytes(pcm);
        return body.toByteArray();
    }

    private static void writeLE(ByteArrayOutputStream o, String s, int n) { o.writeBytes(s.getBytes()); }
    private static void writeIntLE(ByteArrayOutputStream o, int v) {
        o.writeBytes(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array());
    }
    private static void writeShortLE(ByteArrayOutputStream o, int v) {
        o.writeBytes(ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort((short) v).array());
    }
}
