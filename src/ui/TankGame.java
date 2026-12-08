package ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;

import audio.SoundPlayer;
import model.Settings;
import model.World;

/**
 * 程序入口：建窗口、挂主循环、处理退出。
 *
 * <p>应用数据（最高分）落在 {@code -Dtank.home} 指定的目录，与 jar/classes 同级的
 * 项目目录。这样多份 checkout 不会互相覆盖成绩，也避免往用户 home 乱写文件。
 */
public final class TankGame {

    private final JFrame frame;
    private final GamePanel panel;
    private final SoundPlayer sound;

    private TankGame(boolean muted) {
        Path home = resolveHome();
        Path highScore = home.resolve(".highscore");

        // 固定种子只用于自测；正式运行用系统随机源，保证每局不同
        World world = new World(highScore, System.nanoTime());
        applySystemSettings(world);
        // 音效初值取「命令行 --mute」与「持久化设置里的静音」的并集：
        // 玩家上次在设置面板勾了静音，这里必须尊重，否则每次启动都被重置。
        this.sound = new SoundPlayer(muted || world.settings().muted());
        // 不建对局 BGM：原版 FC Battle City 只有 jingle 与音效，没有循环 BGM。
        this.panel = new GamePanel(world, sound);
        this.frame = new JFrame("坦克大战 · Battle City");

        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.setLayout(new BorderLayout());
        frame.add(panel, BorderLayout.CENTER);
        frame.pack();
        frame.setResizable(false);
        frame.setLocationRelativeTo(null);

        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) {
                shutdown();
            }
        });

        panel.start();
        panel.requestFocusInWindow();
    }

    /**
     * 从系统属性读取可配置项。
     *
     * <p>属性名用 {@code tank.lives} / {@code tank.speed}，由 {@code run.sh}
     * 的 {@code --lives} / {@code --speed} 转写。解析失败就保持默认并给出提示，
     * 绝不因为一个手滑的参数把游戏启动搞崩。
     */
    private static void applySystemSettings(World world) {
        Settings s = world.settings();

        String lives = System.getProperty("tank.lives");
        if (lives != null) {
            try {
                s.setLives(Integer.parseInt(lives.trim()));
            } catch (NumberFormatException ex) {
                System.err.println("提示: --lives 需要整数，收到 \"" + lives + "\"，沿用默认 "
                        + s.lives());
            }
        }

        String speed = System.getProperty("tank.speed");
        if (speed != null) {
            try {
                s.setSpeedScale(Double.parseDouble(speed.trim()));
            } catch (NumberFormatException ex) {
                System.err.println("提示: --speed 需要数字，收到 \"" + speed + "\"，沿用默认 "
                        + s.speedScale());
            }
        }

        world.reapplySpeedScale();
        System.out.println("设置: " + s);
    }

    /**
     * 决定数据目录。
     *
     * <p>优先级：{@code -Dtank.home} → 当前工作目录 → 用户 home。
     * 前两个都不可写时退回 home，保证最高分功能不会因为权限而崩。
     */
    private static Path resolveHome() {
        String prop = System.getProperty("tank.home");
        Path candidate = prop != null ? Path.of(prop) : Path.of("").toAbsolutePath();
        if (Files.isWritable(candidate)) return candidate;

        Path fallback = Path.of(System.getProperty("user.home"));
        System.err.println("提示: " + candidate + " 不可写，最高分改存 " + fallback);
        return fallback;
    }

    private void shutdown() {
        panel.stop();
        sound.close();
        frame.dispose();
        // 最高分已由 Scoring 在变化时写盘，这里无需再保存
        System.exit(0);
    }

    private void show() {
        SwingUtilities.invokeLater(() -> {
            frame.setVisible(true);
            panel.requestFocusInWindow();
        });
    }

    public static void main(String[] args) {
        boolean muted = false;
        /*
         * --rom <路径> 必须写成系统属性后再构造窗口：RomAssets 是「只读一次、
         * 失败也记住已试过」的懒加载（RomAssets.java:47 chr()），而第一次读发生在
         * new Renderer() 的字段初始化里（Renderer.java:82），晚设就晚了。
         */
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            if ("--mute".equals(a)) {
                muted = true;
            } else if ("--rom".equals(a) && i + 1 < args.length) {
                System.setProperty(RomAssets.PROP, args[++i]);
            } else if (a.startsWith("--rom=")) {
                System.setProperty(RomAssets.PROP, a.substring("--rom=".length()));
            }
        }
        TankGame game = new TankGame(muted);
        game.show();
    }

    /** 供 UiSelfTest 检查窗口默认尺寸是否与渲染器一致。 */
    static Dimension expectedWindowSize() {
        Renderer r = new Renderer();
        return r.preferredSize();
    }
}
