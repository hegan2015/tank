package ui;

import model.Bullet;
import model.Tank;
import model.World;

/** 探针：走 UI 层 injectInput，模拟「一直按住开火」，数实际打出多少发。 */
public final class RepeatFireProbe {

    public static void main(String[] args) {
        for (int star : new int[]{0, 2, 3}) {
            run(star);
        }
    }

    private static void run(int star) {
        World w = new World(42L);
        w.debugJumpToStage(1);
        for (Tank t : w.tanks()) if (!t.isPlayer) t.alive = false;

        Tank p = w.player();
        p.applyStar(star);
        p.invulnTimer = 9999;

        GamePanel panel = new GamePanel(w, null);

        // 一直按住空格：UI 层每帧都给出 fire=true
        panel.injectInput(null, true, false, false);

        int spawned = 0;
        int maxOnScreen = 0;
        for (int f = 0; f < 600; f++) {
            int before = countAlive(w);
            panel.stepOnce();
            int after = countAlive(w);
            if (after > before) spawned += after - before;
            maxOnScreen = Math.max(maxOnScreen, after);
        }

        System.out.printf("UI 层 star=%d maxBullets=%d 按住600帧生成 %d 发，同屏峰值 %d%n",
                star, p.maxBullets, spawned, maxOnScreen);
    }

    private static int countAlive(World w) {
        int n = 0;
        for (Bullet b : w.bulletsForTest()) {
            if (b.alive && b.fromPlayer) n++;
        }
        return n;
    }
}
