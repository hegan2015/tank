import audio.SoundRom;

public class TmpFrames {
    public static void main(String[] a) {
        for (int i = 0; i < SoundRom.SLOTS; i++) {
            System.out.printf("%2d %-20s %d%n", i, SoundRom.name(i), SoundRom.frameCount(i));
        }
    }
}
