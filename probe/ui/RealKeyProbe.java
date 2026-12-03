package ui;

import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import javax.swing.ActionMap;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import model.Bullet;
import model.Tank;
import model.World;

/**
 * 探针：不经系统键盘，直接沿 InputMap/ActionMap 触发按键动作。
 * 按真实 60fps 节奏推进，三种场景：
 * <ol>
 *   <li>纯按住：期望只出 maxBullets 发</li>
 *   <li>跨帧抖动（模拟 auto-repeat 插假 released）：期望同纯按住</li>
 *   <li>真松手后再按：期望能正常再发（验证去抖没把功能堵死）</li>
 * </ol>
 */
public final class RealKeyProbe {

    private static int spawned;
    private static int maxOnScreen;
    private static World world;
    private static GamePanel panel;

    private static final int FRAME_MS = 16;

    public static void main(String[] args) throws Exception {
        System.out.println("== 1 纯按住 300 帧 ==");
        setup();
        fire(panel, KeyEvent.VK_SPACE, false);
        step(300, -1);
        System.out.println("  生成 " + spawned + " 发，峰值 " + maxOnScreen);
        int holdSpawned = spawned;

        System.out.println("== 2 跨帧抖动 300 帧 ==");
        setup();
        fire(panel, KeyEvent.VK_SPACE, false);
        step(300, 0);   // 0 = 每帧交替 release/press
        System.out.println("  生成 " + spawned + " 发，峰值 " + maxOnScreen);
        int jitterSpawned = spawned;

        System.out.println("== 3 真松手后再按 ==");
        setup();
        fire(panel, KeyEvent.VK_SPACE, false);
        step(60, -1);
        fire(panel, KeyEvent.VK_SPACE, true);   // 真松手
        step(60, -1);                           // 等超时生效
        int afterRelease = spawned;
        boolean stoppedAfterRelease = countAlive() == 0;
        fire(panel, KeyEvent.VK_SPACE, false);  // 再按一次
        step(60, -1);
        boolean firedAgain = countAlive() > 0 || spawned > afterRelease;

        System.out.println("  松手后场上子弹清空: " + stoppedAfterRelease
                + "，再按能再发: " + firedAgain + "，总计 " + spawned + " 发");

        System.out.println();
        System.out.println("[判定] 纯按住=" + holdSpawned + " 抖动=" + jitterSpawned
                + " → " + (jitterSpawned <= holdSpawned + 1 ? "抖动已不影响连发 ✓" : "仍有连发 ✗"));
        System.exit(0);
    }

    private static void setup() throws Exception {
        spawned = 0;
        maxOnScreen = 0;
        SwingUtilities.invokeAndWait(() -> {
            world = new World(42L);
            world.debugJumpToStage(1);
            for (Tank t : world.tanks()) if (!t.isPlayer) t.alive = false;
            Tank p = world.player();
            p.applyStar(3);
            p.invulnTimer = 9999;
            panel = new GamePanel(world, null);
        });
    }

    /** 推进 frames 帧；jitterMode >= 0 时每帧交替假松开/按下。 */
    private static void step(int frames, int jitterMode) throws Exception {
        for (int f = 0; f < frames; f++) {
            if (jitterMode >= 0 && f % 2 == 0) {
                fire(panel, KeyEvent.VK_SPACE, true);
            } else if (jitterMode >= 0) {
                fire(panel, KeyEvent.VK_SPACE, false);
            }
            SwingUtilities.invokeAndWait(() -> {
                int before = countAlive();
                panel.stepOnce();
                int after = countAlive();
                if (after > before) spawned += after - before;
                if (after > maxOnScreen) maxOnScreen = after;
            });
            Thread.sleep(FRAME_MS);
        }
    }

    /** 沿真实 InputMap/ActionMap 同步触发一次按键动作（同 UiSelfTest.fireKey）。 */
    private static void fire(JComponent c, int keyCode, boolean released) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            InputMap im = c.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
            Object name = im.get(KeyStroke.getKeyStroke(keyCode, 0, released));
            if (name == null) return;
            ActionMap am = c.getActionMap();
            javax.swing.Action act = am.get(name);
            if (act != null) {
                act.actionPerformed(new ActionEvent(c, ActionEvent.ACTION_PERFORMED, String.valueOf(name)));
            }
        });
    }

    private static int countAlive() {
        int n = 0;
        for (Bullet b : world.bulletsForTest()) {
            if (b.alive && b.fromPlayer) n++;
        }
        return n;
    }
}
