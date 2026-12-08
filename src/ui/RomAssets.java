package ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * NES 素材（ROM）的定位与加载。
 *
 * <p><b>为什么不硬编码路径</b>：ROM 文件在用户机器上被移动过一次（Downloads →
 * 游戏文件目录），写死任何绝对路径都会在某天突然失效，且换台机器就不可用。
 * 因此按「显式指定优先、自动发现兜底、找不到就回退」的顺序解析，
 * 回退时**保持原有程序化绘制**，游戏不会因此起不来。
 *
 * <p>解析顺序（命中即止）：
 * <ol>
 *   <li>{@code -Dtank.rom=<路径>}：JVM 属性，run.sh 的 JAVA_ARGS 与 IDE 都能给；</li>
 *   <li>环境变量 {@code TANK_ROM}：适合「ROM 放固定库目录」的用户；</li>
 *   <li>命令行 {@code --rom <路径>}：由 {@link TankGame} 转成系统属性后走到这里；</li>
 *   <li>自动发现 {@code <tank.home>/rom/*.nes} 与 {@code <tank.home>/assets/*.nes}：
 *       把 ROM 拷进项目即可长期生效，这也是唯一「随仓库走」的合法位置。</li>
 * </ol>
 *
 * <p>{@code tank.home} 已由 run.sh 统一注入（run.sh:73,81），这里复用同一约定。
 */
public final class RomAssets {

    /** 系统属性名；{@link TankGame} 解析 {@code --rom} 后写回这里。 */
    public static final String PROP = "tank.rom";

    /** 只加载一次；加载失败也要记住「已试过」，避免每帧重读文件。 */
    private static volatile ChrSheet cached;
    private static volatile boolean tried;

    /** 实际命中的来源，供调试层与日志显示（可能为 null）。 */
    private static volatile String origin;

    private RomAssets() {}

    /**
     * 取 CHR 图块表；无 ROM 或读取失败返回 {@link ChrSheet#empty()}
     * （{@code isLoaded()} 为 false，调用方据此回退程序化绘制）。
     */
    public static synchronized ChrSheet chr() {
        if (tried) {
            return cached;
        }
        tried = true;
        Path p = resolve();
        if (p == null) {
            cached = ChrSheet.empty();
            System.out.println("[RomAssets] 未找到 NES ROM，地形与坦克沿用程序化绘制。"
                    + " 可用 -D" + PROP + "=<路径>、环境变量 TANK_ROM、--rom <路径>"
                    + " 或把 .nes 放进 " + home() + "/rom/ 来启用真图块。");
            return cached;
        }
        try {
            ChrSheet sheet = ChrSheet.fromFile(p);
            cached = sheet;
            origin = p.toString();
            System.out.println("[RomAssets] CHR 已加载: " + p + "（"
                    + sheet.tileCount() + " 个图块，来源 " + sourceKind() + "）");
        } catch (IOException | RuntimeException e) {
            System.out.println("[RomAssets] 读取 " + p + " 失败: " + e.getMessage()
                    + " → 回退程序化绘制");
            cached = ChrSheet.empty();
        }
        return cached;
    }

    /** ROM 是否真的可用。 */
    public static boolean available() {
        return chr().isLoaded();
    }

    /** 命中的文件路径；未启用时为 null。 */
    public static String path() {
        chr();
        return origin;
    }

    /** 命中的是哪一个渠道，用于把「为什么生效/没生效」说清楚。 */
    public static String sourceKind() {
        if (origin == null) {
            return "none";
        }
        String prop = System.getProperty(PROP);
        if (prop != null && Paths.get(prop).toString().equals(origin)) {
            return prop.equals(System.getenv("TANK_ROM")) ? "env/prop" : "prop";
        }
        return "autodiscover";
    }

    private static Path resolve() {
        String explicit = System.getProperty(PROP);
        if (isBlank(explicit)) {
            explicit = System.getenv("TANK_ROM");
        }
        Path p = usable(explicit);
        if (p != null) {
            return p;
        }
        return autodiscover();
    }

    /** 存在、可读、且扩展名像 iNES/CHR 转储才接受，避免把目录或文本当 ROM 读。 */
    private static Path usable(String s) {
        if (isBlank(s)) {
            return null;
        }
        Path p = Paths.get(s.trim());
        if (!Files.isRegularFile(p) || !Files.isReadable(p)) {
            System.out.println("[RomAssets] 指定的 ROM 不可用: " + p);
            return null;
        }
        String n = p.getFileName().toString().toLowerCase();
        return (n.endsWith(".nes") || n.endsWith(".chr") || n.endsWith(".rom")
                || n.endsWith(".bin")) ? p : null;
    }

    private static Path autodiscover() {
        for (String dir : new String[] {"rom", "assets"}) {
            Path d = home().resolve(dir);
            if (!Files.isDirectory(d)) {
                continue;
            }
            try (Stream<Path> s = Files.list(d)) {
                List<Path> nes = s.filter(Files::isRegularFile)
                        .filter(f -> f.getFileName().toString().toLowerCase().endsWith(".nes"))
                        .sorted()
                        .collect(Collectors.toList());
                if (!nes.isEmpty()) {
                    return nes.get(0);
                }
            } catch (IOException e) {
                return null;
            }
        }
        return null;
    }

    /** 与 run.sh 注入的 {@code -Dtank.home} 保持一致，缺省为当前工作目录。 */
    private static Path home() {
        String h = System.getProperty("tank.home");
        return isBlank(h) ? Paths.get(".").toAbsolutePath().normalize() : Paths.get(h);
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
