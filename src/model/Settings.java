package model;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 可配置项：命数、速度倍率、静音、中文文案开关。
 *
 * <p>与 {@link Tuning} 的分工：{@code Tuning} 是<b>设计基线</b>（编译期常量，
 * 自测对其断言）；本类是<b>玩家可改的运行时覆盖</b>，默认值取自 Tuning，
 * 一旦被设置就只影响玩法数值，不改变任何规则判定。
 *
 * <p>为什么不做成 static 全局：全局可变量会让自测之间互相污染（前一个用例
 * 改了速度，后一个用例就测不准）。因此这里是<b>实例</b>，由 {@link World} 持有。
 *
 * <p><b>持久化是可选能力</b>：只有调用过 {@link #attachHome} 的实例才会落盘。
 * 自测用 {@code new Settings()} 得到的实例没有 home，{@link #save()} 直接跳过，
 * 不会往磁盘写文件、也不会让用例之间互相影响。
 *
 * <p>本类刻意不引用任何 awt/swing 类型（同 {@link World}），
 * 保证无头环境能完整测试。界面层只读写这里的字段，不反过来依赖界面。
 */
public final class Settings {

    /** 命数下限：再少就不是游戏了。 */
    public static final int LIVES_MIN = 1;
    /** 命数上限：与原版道具加命上限一致，避免 HUD 溢出。 */
    public static final int LIVES_MAX = 9;

    /** 速度倍率下限：再慢玩家会觉得卡顿。 */
    public static final double SPEED_MIN = 0.5;
    /** 速度倍率上限：再快就来不及反应。 */
    public static final double SPEED_MAX = 1.5;
    /** 速度倍率步进，供运行时按键微调。 */
    public static final double SPEED_STEP = 0.05;

    /**
     * 默认命数。<b>这里不写数字</b>：值的唯一出处是 {@link Tuning#PLAYER_LIVES}，
     * 本项只是把它接进可被玩家覆盖的设置。
     *
     * <p>曾经两处各写一份字面量（{@code Tuning.PLAYER_LIVES = 3} 与
     * {@code DEFAULT_LIVES = 5}），而 {@code Tuning} 那份<b>零引用</b>——改它
     * 什么都不会发生，等于埋了个假开关。现收敛为单一来源。
     */
    public static final int DEFAULT_LIVES = Tuning.PLAYER_LIVES;
    /** 默认速度倍率：设计原速。 */
    public static final double DEFAULT_SPEED = 1.0;
    /** 默认静音状态：默认开声音。 */
    public static final boolean DEFAULT_MUTED = false;
    /**
     * 默认是否在死亡后保留星级：false = 忠于原版（死亡归零）。
     *
     * <p>原版的星级惩罚是核心节奏：满星破钢弹不能带进下一条命。
     * 这里保留开关，但默认必须是 false，否则等于悄悄削弱难度。
     */
    public static final boolean DEFAULT_RETAIN_STAR = false;

    /** 默认参战人数：单人。双人是可选项，不改默认体验。 */
    public static final int DEFAULT_PLAYERS = 1;
    /** 参战人数下限/上限。 */
    public static final int PLAYERS_MIN = 1;
    public static final int PLAYERS_MAX = 2;

    /**
     * 默认是否启用中文文案：true（保持既有体验不变）。
     *
     * <p><b>为什么必须有这个开关</b>：CHR 里的字模只有大写字母与数字，这是 ROM 的
     * 硬事实——HUD 走图块通路时<b>物理上画不出中文</b>（字形缺失只能逐串回退矢量）。
     * 此前只做了「ROM 优先」这一半，缺「用户优先」那一半：想全中文就得整套放弃
     * CHR 图块，两个诉求直接打架。
     *
     * <p>关掉（false）后全部文案走 ASCII 字模通路，串一律取 ROM 原串
     * （1 PLAYER / 2 PLAYERS …，见 PRG $52c6/$52cf），HUD 不再中英混排。
     * 开着（默认）时按串逐条判定：ASCII 走图块、含中文走矢量——即
     * {@code Renderer.drawAscii} 的现有行为。
     *
     * <p>随 {@code .settings} 落盘，跨重启保持。
     */
    public static final boolean DEFAULT_LANGUAGE = true;

    /** 设置文件名。与最高分文件同目录，便于用户一并备份/清理。 */
    private static final String SETTINGS_FILE = ".settings";

    /**
     * 背景音乐默认关闭。
     *
     * <p>原版 FC Battle City 只有开局 jingle 与音效，<b>没有对局中的循环 BGM</b>。
     * 早前曾加过一首混音素材曲，听感与原版差距过大，已按「与原版一致」移除播放链路。
     * 字段保留仅为读取旧存档不报错，已无 UI 入口。
     */
    public static final boolean DEFAULT_MUSIC = false;

    private int lives = DEFAULT_LIVES;
    private int players = DEFAULT_PLAYERS;
    private double speedScale = DEFAULT_SPEED;
    private boolean muted = DEFAULT_MUTED;
    private boolean retainStar = DEFAULT_RETAIN_STAR;
    private boolean music = DEFAULT_MUSIC;
    private boolean languageEnabled = DEFAULT_LANGUAGE;

    /** 设置文件所在目录；{@code null} 表示不落盘（自测/临时实例）。 */
    private Path home;

    /**
     * 指定设置文件的存放目录，并立即尝试载入。
     *
     * <p>由 {@link World} 的正式构造路径调用；测试构造器不调用，
     * 于是测试实例永远不碰磁盘。
     */
    public void attachHome(Path dir) {
        this.home = dir;
        load();
    }

    // ================================================================ 命数

    /** 每关开局命数。 */
    public int lives() { return lives; }

    /** 设置每关开局命数，超出范围自动钳制。 */
    public void setLives(int v) {
        lives = Math.max(LIVES_MIN, Math.min(LIVES_MAX, v));
    }

    // ================================================================ 参战人数

    /** 参战人数（1 或 2）。 */
    public int players() { return players; }

    /** 设置参战人数，超出范围自动钳制。 */
    public void setPlayers(int v) {
        players = Math.max(PLAYERS_MIN, Math.min(PLAYERS_MAX, v));
    }

    /** 是否双人模式。 */
    public boolean twoPlayer() { return players >= 2; }

    // ================================================================ 速度

    /** 速度倍率，1.0 = 设计原速。 */
    public double speedScale() { return speedScale; }

    /** 设置速度倍率，超出范围自动钳制；非有限值忽略。 */
    public void setSpeedScale(double v) {
        if (!Double.isFinite(v)) return;
        speedScale = Math.max(SPEED_MIN, Math.min(SPEED_MAX, v));
    }

    /** 按步进调整速度倍率，返回调整后的值。 */
    public double nudgeSpeed(int steps) {
        setSpeedScale(speedScale + steps * SPEED_STEP);
        return speedScale;
    }

    /** 对速度施加倍率。 */
    public double scale(double baseSpeed) {
        return baseSpeed * speedScale;
    }

    // ================================================================ 静音

    /** 是否静音。 */
    public boolean muted() { return muted; }

    /** 设置静音开关。 */
    public void setMuted(boolean v) { muted = v; }

    // ================================================================ 星级保留

    /** 死亡后是否保留星级。false（默认）= 忠于原版，死亡归零。 */
    public boolean retainStar() { return retainStar; }

    /** 设置死亡是否保留星级。 */
    public void setRetainStar(boolean v) { retainStar = v; }

    // ================================================================ 背景音乐

    /** 是否开启背景音乐。 */
    public boolean music() { return music; }

    /** 设置背景音乐开关。 */
    public void setMusic(boolean v) { music = v; }

    // ================================================================ 文案语言

    /**
     * 是否允许中文文案。false = 全英文（对齐 CHR 字模，ROM 优先）。
     *
     * <p>读侧在 {@code Renderer}：为 false 时连菜单、提示都换成 ROM 原串，
     * 于是整屏都能走图块通路。
     */
    public boolean languageEnabled() { return languageEnabled; }

    /** 设置中文文案开关。 */
    public void setLanguageEnabled(boolean v) { languageEnabled = v; }

    // ================================================================ 默认值 / 持久化

    /** 全部恢复设计默认值（不落盘，由调用方决定是否 {@link #save()}）。 */
    public void resetToDefaults() {
        lives = DEFAULT_LIVES;
        players = DEFAULT_PLAYERS;
        speedScale = DEFAULT_SPEED;
        muted = DEFAULT_MUTED;
        retainStar = DEFAULT_RETAIN_STAR;
        music = DEFAULT_MUSIC;
        languageEnabled = DEFAULT_LANGUAGE;
    }

    /** 是否有可写入的目录。 */
    public boolean canPersist() { return home != null; }

    /**
     * 从 {@code .settings} 载入。文件缺失/损坏/无权限一律保持当前值。
     *
     * <p>不能因为一个坏文件就阻止游戏启动——这是需求 A14 的一贯要求。
     */
    public void load() {
        if (home == null) return;
        Path f = home.resolve(SETTINGS_FILE);
        if (!Files.isReadable(f)) return;
        try {
            Map<String, String> kv = parse(Files.readString(f, StandardCharsets.UTF_8));
            String livesV = kv.get("lives");
            if (livesV != null) {
                try {
                    setLives(Integer.parseInt(livesV.trim()));
                } catch (NumberFormatException ignored) {
                    // 单行损坏只丢这一项，其余照常载入
                }
            }
            String playersV = kv.get("players");
            if (playersV != null) {
                try {
                    setPlayers(Integer.parseInt(playersV.trim()));
                } catch (NumberFormatException ignored) {
                    // 同上
                }
            }
            String speedV = kv.get("speed");
            if (speedV != null) {
                try {
                    setSpeedScale(Double.parseDouble(speedV.trim()));
                } catch (NumberFormatException ignored) {
                    // 同上
                }
            }
            String mutedV = kv.get("muted");
            if (mutedV != null) {
                if (mutedV.trim().equalsIgnoreCase("true")) muted = true;
                else if (mutedV.trim().equalsIgnoreCase("false")) muted = false;
            }
            String retainV = kv.get("retainStar");
            if (retainV != null) {
                if (retainV.trim().equalsIgnoreCase("true")) retainStar = true;
                else if (retainV.trim().equalsIgnoreCase("false")) retainStar = false;
            }
            String musicV = kv.get("music");
            if (musicV != null) {
                if (musicV.trim().equalsIgnoreCase("true")) music = true;
                else if (musicV.trim().equalsIgnoreCase("false")) music = false;
            }
            String langV = kv.get("language");
            if (langV != null) {
                // 只认字面 true/false：写 0/1/yes 一律保持默认，不做猜谜式容错
                if (langV.trim().equalsIgnoreCase("true")) languageEnabled = true;
                else if (langV.trim().equalsIgnoreCase("false")) languageEnabled = false;
            }
        } catch (IOException | RuntimeException e) {
            // 文件损坏/编码异常：保持默认，不影响启动
        }
    }

    /**
     * 写入 {@code .settings}。
     *
     * <p>与最高分一样用「写临时文件 + 原子替换」：直接覆写时若进程被杀，
     * 会留下半截文件，下次启动读到垃圾值。原子替换保证要么旧值要么新值。
     */
    public void save() {
        if (home == null) return;
        String text = "lives=" + lives + "\n"
                + "players=" + players + "\n"
                + "speed=" + String.format(java.util.Locale.ROOT, "%.2f", speedScale) + "\n"
                + "muted=" + muted + "\n"
                + "retainStar=" + retainStar + "\n"
                + "music=" + music + "\n"
                + "language=" + languageEnabled + "\n";
        try {
            Files.createDirectories(home);
            Path target = home.resolve(SETTINGS_FILE);
            Path tmp = Files.createTempFile(home, ".settings", ".tmp");
            Files.writeString(tmp, text, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, target,
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                // 部分网络盘不支持原子移动，退化普通替换
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            // 落盘失败不影响本局游戏，设置仅在内存中生效
            System.err.println("警告: 设置保存失败 (" + e.getMessage() + ")");
        }
    }

    private static Map<String, String> parse(String text) {
        Map<String, String> kv = new LinkedHashMap<>();
        for (String line : text.split("\n")) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            kv.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
        }
        return kv;
    }

    @Override public String toString() {
        return String.format("Settings[lives=%d, speed=%.2f×, muted=%s]",
                lives, speedScale, muted);
    }
}
