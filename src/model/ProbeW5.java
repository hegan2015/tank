package model;

/** 临时探针：复现 W5 场景，逐帧打印子弹与敌人状态。用完即删。 */
public final class ProbeW5 {
    public static void main(String[] args) {
        World w = new World(5L);
        w.debugJumpToStage(1);
        Tank p = w.player();
        p.invulnTimer = 0;

        for (int ty = 3; ty <= 5; ty++) { w.debugSetTile(6, ty, TileType.EMPTY); w.debugSetTile(7, ty, TileType.EMPTY); }

        Tank e = w.debugAddEnemy(EnemyType.NORMAL, 100, 60, Dir.DOWN);
        Bullet b = new Bullet(p, 104, 90, Dir.UP, 240);
        w.bullets().add(b);

        for (int i = 0; i < 3; i++) {
            b.y -= 4;
            Rect r = b.rect();
            System.out.println("y=" + b.y + " rect=" + r + " cells x " + r.cellLeft() + ".." + r.cellRight()
                    + " y " + r.cellTop() + ".." + r.cellBottom());
            for (int cy = r.cellTop(); cy <= r.cellBottom(); cy++) {
                StringBuilder sb = new StringBuilder("   ");
                for (int cx = r.cellLeft(); cx <= r.cellRight(); cx++) sb.append(w.grid().at(cx, cy)).append(' ');
                System.out.println(sb);
            }
            Collision.Hit h = Collision.resolve(b, w.grid(), w.tanks(), w.bullets(), 0);
            System.out.println("   resolve -> " + h.kind());
            b.alive = true;
        }
    }
}
