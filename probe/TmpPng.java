import javax.imageio.ImageIO;
import java.io.File;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;

public class TmpPng {
    public static void main(String[] a) throws Exception {
        for (String n : new String[]{"brick", "water", "enemy_a"}) {
            BufferedImage im = ImageIO.read(new File("probe/ref/" + n + ".png"));
            System.out.printf("%n=== %s  %dx%d type=%d%n", n, im.getWidth(), im.getHeight(), im.getType());
            Map<Integer, Integer> hist = new LinkedHashMap<>();
            for (int y = 0; y < im.getHeight(); y++)
                for (int x = 0; x < im.getWidth(); x++) {
                    int rgb = im.getRGB(x, y) & 0xFFFFFF;
                    hist.merge(rgb, 1, Integer::sum);
                }
            hist.entrySet().stream()
                .sorted((p, q) -> q.getValue() - p.getValue())
                .limit(6)
                .forEach(e -> System.out.printf("  #%06X  %4d px%n", e.getKey(), e.getValue()));
            if (im.getWidth() <= 16) {
                for (int y = 0; y < im.getHeight(); y++) {
                    StringBuilder sb = new StringBuilder("  ");
                    for (int x = 0; x < im.getWidth(); x++) {
                        int rgb = im.getRGB(x, y);
                        int alpha = (rgb >>> 24) & 0xFF;
                        sb.append(alpha < 128 ? '.' : shade((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF));
                    }
                    System.out.println(sb);
                }
            }
        }
    }

    private static char shade(int r, int g, int b) {
        int v = (r * 30 + g * 59 + b * 11) / 100;
        if (v < 40) return '#';
        if (v < 90) return '+';
        if (v < 150) return '-';
        return ' ';
    }
}
