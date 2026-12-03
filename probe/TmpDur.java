import audio.SoundRom;
import audio.SoundSynth;
import model.GameEvent;

/** 一次性核查：各事件波形时长，用来算关卡切换时音效排队/重叠的时间线。 */
public class TmpDur {
    public static void main(String[] a) {
        for (GameEvent e : GameEvent.values()) {
            SoundSynth.Clip c = SoundRom.forEvent(e);
            System.out.printf("%-16s %7.3fs  slots=%s%n", e,
                    c == null ? 0 : c.pcm().length / 2.0 / c.sampleRate(),
                    java.util.Arrays.toString(SoundRom.soundsFor(e)));
        }
    }
}
