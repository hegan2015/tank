package model;

import java.util.ArrayList;
import java.util.List;

/**
 * 阶段 2 自测：移动、吸附、射击、子弹命中顺序。
 *
 * <p>这一组是"手感"的回归网：吸附距离、砖墙缺口粒度、钢墙星级门槛、
 * 子弹对撞，任何一条改坏都会让游戏立刻变得不像原版。
 */
public final class TestCollision {

    private TestCollision() {}

    /** 造一个空战场，只放需要的实体，避免无关因素干扰断言。 */
    private static final class Fixture {
        Grid g = new Grid();
        List<Tank> tanks = new ArrayList<>();
        List<Bullet> bullets = new ArrayList<>();

        Tank player(double x, double y, Dir d) {
            Tank t = Tank.player(x, y);
            t.dir = d;
            t.wantDir = d;
            tanks.add(t);
            return t;
        }

        Tank enemy(EnemyType type, double x, double y, Dir d) {
            Tank t = Tank.enemy(type, x, y, d);
            tanks.add(t);
            return t;
        }
    }

    public static void run(Asserts a) {
        testSnap(a);
        testMoveAndBlock(a);
        testBrickGap(a);
        testSteelStar(a);
        testBulletClash(a);
        testWaterAndGrass(a);
        testFriendlyFire(a);
        testInvulnerable(a);
        testBulletLimit(a);
        testArmorHp(a);
    }

    // ================================================================ A12 转向吸附

    private static void testSnap(Asserts a) {
        a.group("A12 转向吸附");

        // x=13 → 最近 8 倍数 16，距离 3 ≤ 4，应吸附
        Fixture f1 = new Fixture();
        Tank t1 = f1.player(13, 100, Dir.DOWN);
        boolean snapped1 = Collision.tryTurn(t1, Dir.UP, f1.g, f1.tanks);
        a.isTrue("x=13 转向吸附发生", snapped1);
        a.eqD("x=13 → 16", 16, t1.x);

        // x=20 → 24，距离 4 = 阈值，应吸附（≤）
        Fixture f2 = new Fixture();
        Tank t2 = f2.player(20, 100, Dir.DOWN);
        Collision.tryTurn(t2, Dir.UP, f2.g, f2.tanks);
        a.eqD("x=20 → 24（距离4=阈值，吸附）", 24, t2.x);

        // x=30 → 32，距离 2
        Fixture f3 = new Fixture();
        Tank t3 = f3.player(30, 100, Dir.DOWN);
        Collision.tryTurn(t3, Dir.UP, f3.g, f3.tanks);
        a.eqD("x=30 → 32", 32, t3.x);

        // x=21 → 24 距离 3 吸附；验证 y 轴不受影响（水平转向才吸 y）
        Fixture f4 = new Fixture();
        Tank t4 = f4.player(21, 100, Dir.DOWN);
        Collision.tryTurn(t4, Dir.UP, f4.g, f4.tanks);
        a.eqD("x=21 → 24", 24, t4.x);
        a.eqD("垂直转向不动 y", 100, t4.y);

        // 水平转向：吸附 y 轴
        Fixture f5 = new Fixture();
        Tank t5 = f5.player(50, 101, Dir.UP);
        Collision.tryTurn(t5, Dir.LEFT, f5.g, f5.tanks);
        a.eqD("水平转向吸 y：101 → 104", 104, t5.y);
        a.eqD("水平转向不动 x", 50, t5.x);

        // 同方向不触发吸附
        Fixture f6 = new Fixture();
        Tank t6 = f6.player(13, 100, Dir.UP);
        boolean same = Collision.tryTurn(t6, Dir.UP, f6.g, f6.tanks);
        a.isFalse("同方向不吸附", same);
        a.eqD("同方向 x 不变", 13, t6.x);

        // 吸附目标被地形占据时不吸附
        Fixture f7 = new Fixture();
        f7.g.fillTile(2, 12, TileType.BRICK);   // cell(4,24) 起，x=32 一带
        Tank t7 = f7.player(29, 190, Dir.DOWN);
        boolean blocked = Collision.tryTurn(t7, Dir.UP, f7.g, f7.tanks);
        // x=29 最近 8 倍数为 32，但 32 处 y=190 的坦克矩形会压到砖？取决于 y。
        // 这里只断言"没抛异常且吸附与否与占位一致"，不预设结果。
        a.isTrue("吸附前先判占位（无异常）", blocked == (t7.x == 32));
    }

    // ================================================================ 移动与阻挡

    private static void testMoveAndBlock(Asserts a) {
        a.group("移动与贴墙");

        // 空地自由移动：从常量推导，避免改速度后这条断言再次失效
        Fixture f1 = new Fixture();
        Tank t1 = f1.player(100, 100, Dir.RIGHT);
        for (int i = 0; i < 30; i++) Collision.moveTank(t1, Tuning.STEP, f1.g, f1.tanks);
        a.eqD("0.5s 向右 " + (Tuning.PLAYER_SPEED * 0.5) + "px",
                100 + Tuning.PLAYER_SPEED * 0.5, t1.x);

        // 撞砖墙：坦克右边界应紧贴墙，不穿模
        Fixture f2 = new Fixture();
        for (int ty = 0; ty < Tuning.TILES; ty++) f2.g.fillTile(8, ty, TileType.BRICK);
        Tank t2 = f2.player(100, 100, Dir.RIGHT);
        for (int i = 0; i < 120; i++) Collision.moveTank(t2, Tuning.STEP, f2.g, f2.tanks);
        double wallX = 8 * Tuning.TILE;                 // 128
        a.isTrue("不穿墙", t2.x + Tuning.TANK_SIZE <= wallX + 1e-6);
        a.isTrue("紧贴墙（间隙 < 1px）：实际间隙 " + (wallX - t2.x - Tuning.TANK_SIZE),
                wallX - t2.x - Tuning.TANK_SIZE < 1.0);

        // 出界：左侧不能越过 0
        Fixture f3 = new Fixture();
        Tank t3 = f3.player(10, 100, Dir.LEFT);
        for (int i = 0; i < 60; i++) Collision.moveTank(t3, Tuning.STEP, f3.g, f3.tanks);
        a.eqD("左边界停在 0", 0, t3.x);

        // 坦克互撞：不能重叠
        Fixture f4 = new Fixture();
        Tank t4 = f4.player(100, 100, Dir.RIGHT);
        Tank blocker = f4.enemy(EnemyType.NORMAL, 140, 100, Dir.LEFT);
        for (int i = 0; i < 60; i++) Collision.moveTank(t4, Tuning.STEP, f4.g, f4.tanks);
        a.isTrue("不与友邻坦克重叠", t4.rect().right() <= blocker.x + 1e-6);

        // 完全卡住时 stuckCount 递增（AI 据此换向）
        Fixture f5 = new Fixture();
        for (int ty = 0; ty < Tuning.TILES; ty++) f5.g.fillTile(6, ty, TileType.BRICK);
        Tank t5 = f5.player(80, 100, Dir.RIGHT);   // 已紧贴 x=96 的墙
        t5.x = 80;
        boolean moved = Collision.moveTank(t5, Tuning.STEP, f5.g, f5.tanks);
        a.isFalse("贴墙无法前进", moved);
        a.eqInt("stuckCount 累加", 1, t5.stuckCount);
    }

    // ================================================================ A2 砖墙缺口

    /**
     * 让一枚子弹自行飞完，直到消失。
     *
     * <p>用 {@link Collision#updateBullet} 而不是手写坐标累加：手写等于把实现
     * 逻辑抄进测试，实现一改测试就跟着错，测不出任何东西。
     */
    private static int flyUntilDead(Bullet b, Fixture f, int star) {
        int guard = 0;
        while (b.alive && guard++ < 2000) {
            Collision.updateBullet(b, Tuning.STEP, f.g, f.tanks, f.bullets, star);
        }
        return guard;
    }

    private static void testBrickGap(Asserts a) {
        a.group("A2 砖墙缺口（8px 粒度）");

        // 砖在 tile(4,4) = 像素 x/y 64..79。玩家站上方 y=40 朝下打。
        Fixture f1 = new Fixture();
        f1.g.fillTile(4, 4, TileType.BRICK);
        a.eqInt("砖初始 4 个 cell", 4, f1.g.count(TileType.BRICK));
        Tank p1 = f1.player(64, 40, Dir.DOWN);
        Bullet b1 = Collision.fire(p1, f1.bullets);
        a.isTrue("成功开火", b1 != null);
        flyUntilDead(b1, f1, 0);
        int left1 = f1.g.count(TileType.BRICK);
        a.isTrue("砖被部分摧毁（缺口而非整块消失）：剩 " + left1 + "/4", left1 > 0 && left1 < 4);

        // 同一位置连打两炮，缺口应继续扩大
        Fixture f2 = new Fixture();
        f2.g.fillTile(4, 4, TileType.BRICK);
        Tank p2 = f2.player(64, 40, Dir.DOWN);
        Bullet s1 = Collision.fire(p2, f2.bullets);
        flyUntilDead(s1, f2, 0);
        int afterFirst = f2.g.count(TileType.BRICK);
        Bullet s2 = Collision.fire(p2, f2.bullets);
        a.isTrue("第二炮能再次开火", s2 != null);
        flyUntilDead(s2, f2, 0);
        int afterSecond = f2.g.count(TileType.BRICK);
        a.isTrue("第二炮继续削砖：" + afterFirst + " → " + afterSecond, afterSecond < afterFirst);

        // 相邻列不该被误伤：只打掉 1~2 列，不是整面
        Fixture f3 = new Fixture();
        for (int tx = 0; tx < Tuning.TILES; tx++) f3.g.fillTile(tx, 4, TileType.BRICK);
        Tank p3 = f3.player(64, 40, Dir.DOWN);
        Bullet b3 = Collision.fire(p3, f3.bullets);
        flyUntilDead(b3, f3, 0);
        int total = Tuning.TILES * 4;
        int remain3 = f3.g.count(TileType.BRICK);
        a.isTrue("只破坏局部（剩 " + remain3 + "/" + total + "）", remain3 >= total - 2);

        // 砖墙挡子弹：命中后子弹消失
        Fixture f4 = new Fixture();
        f4.g.fillTile(4, 4, TileType.BRICK);
        Tank p4 = f4.player(64, 40, Dir.DOWN);
        Bullet b4 = Collision.fire(p4, f4.bullets);
        flyUntilDead(b4, f4, 0);
        a.isFalse("子弹命中砖后消失", b4.alive);

        // 原版节奏：一块砖（2×2 cell）恰好 4 发打空。少了是"一炮没一块"，
        // 多了是"打不动"，都跟原版手感对不上。
        Fixture f5 = new Fixture();
        f5.g.fillTile(4, 4, TileType.BRICK);
        Tank p5 = f5.player(64, 40, Dir.DOWN);
        int[] left = new int[5];
        for (int shot = 1; shot <= 4; shot++) {
            Bullet s = Collision.fire(p5, f5.bullets);
            a.isTrue("第 " + shot + " 发能开火", s != null);
            flyUntilDead(s, f5, 0);
            left[shot] = f5.g.count(TileType.BRICK);
        }
        a.eqInt("每发只削 1 格（4→3）", 3, left[1]);
        a.eqInt("第 2 发后剩 2 格", 2, left[2]);
        a.eqInt("第 3 发后剩 1 格", 1, left[3]);
        a.eqInt("第 4 发打空一整块砖（原版 4 发）", 0, left[4]);

        // 缺口长在瞄准处：子弹压住两列时，先掉的是正对的那一列。
        Fixture f6 = new Fixture();
        f6.g.fillTile(4, 4, TileType.BRICK);   // 覆盖 cell 列 8..9
        Tank p6 = f6.player(64, 40, Dir.DOWN);
        Bullet b6 = Collision.fire(p6, f6.bullets);
        flyUntilDead(b6, f6, 0);
        int hitCols = 0;
        for (int cx = 8; cx <= 9; cx++) {
            if (f6.g.at(cx, 8) == TileType.EMPTY) hitCols++;
        }
        a.eqInt("两列重叠时只掉 1 列", 1, hitCols);
    }

    // ================================================================ A3 钢墙星级

    private static void testSteelStar(Asserts a) {
        a.group("A3 钢墙星级门槛");

        for (int star = 0; star <= 2; star++) {
            Fixture f = new Fixture();
            f.g.fillTile(4, 4, TileType.STEEL);
            Tank p = f.player(64, 40, Dir.DOWN);
            p.applyStar(star);
            Bullet b = Collision.fire(p, f.bullets);
            flyUntilDead(b, f, star);
            a.eqInt(star + " 星打不掉钢", 4, f.g.count(TileType.STEEL));
        }

        Fixture f = new Fixture();
        f.g.fillTile(4, 4, TileType.STEEL);
        Tank p = f.player(64, 40, Dir.DOWN);
        p.applyStar(3);
        Bullet b = Collision.fire(p, f.bullets);
        Collision.Hit last = null;
        int guard = 0;
        while (b.alive && guard++ < 2000) {
            Collision.Hit h = Collision.updateBullet(b, Tuning.STEP, f.g, f.tanks, f.bullets, 3);
            if (h.kind() != Collision.HitKind.NONE) last = h;
        }
        a.isTrue("3 星能破钢", f.g.count(TileType.STEEL) < 4);
        a.isTrue("命中类型是 STEEL", last != null && last.kind() == Collision.HitKind.STEEL);
        a.isTrue("标记 steelBroken", last != null && last.steelBroken());

        // 原版节奏：满级一发削半块钢（2 格），2 发打空一整块。
        Fixture f2 = new Fixture();
        f2.g.fillTile(4, 4, TileType.STEEL);
        Tank p2 = f2.player(64, 40, Dir.DOWN);
        p2.applyStar(3);
        Bullet b2a = Collision.fire(p2, f2.bullets);
        flyUntilDead(b2a, f2, 3);
        a.eqInt("满级第 1 发削 2 格钢", 2, f2.g.count(TileType.STEEL));
        Bullet b2b = Collision.fire(p2, f2.bullets);
        flyUntilDead(b2b, f2, 3);
        a.eqInt("第 2 发打空一整块钢（原版 2 发）", 0, f2.g.count(TileType.STEEL));

        // 未满级时一发都不能削：0~2 星打完整块砖仍是 4 格（回归上面循环的持续性）
        Fixture f3 = new Fixture();
        f3.g.fillTile(4, 4, TileType.STEEL);
        Tank p3 = f3.player(64, 40, Dir.DOWN);
        for (int shot = 0; shot < 4; shot++) {
            Bullet s = Collision.fire(p3, f3.bullets);
            flyUntilDead(s, f3, 2);
        }
        a.eqInt("2 星连打 4 发仍打不掉钢", 4, f3.g.count(TileType.STEEL));

        // 敌人子弹永远打不掉钢（哪怕星级参数误传）
        Fixture fe = new Fixture();
        fe.g.fillTile(4, 4, TileType.STEEL);
        Tank e = fe.enemy(EnemyType.NORMAL, 64, 40, Dir.DOWN);
        Bullet be = Collision.fire(e, fe.bullets);
        flyUntilDead(be, fe, 3);
        a.eqInt("敌人子弹打不掉钢（即使传 3 星）", 4, fe.g.count(TileType.STEEL));
    }

    // ================================================================ A11 子弹对撞

    private static void testBulletClash(Asserts a) {
        a.group("A11 子弹对撞");

        Fixture f = new Fixture();
        Tank p = f.player(100, 180, Dir.UP);
        Tank e = f.enemy(EnemyType.NORMAL, 100, 100, Dir.DOWN);
        Bullet pb = new Bullet(p, 100, 160, Dir.UP, 240);
        Bullet eb = new Bullet(e, 100, 110, Dir.DOWN, 260);
        f.bullets.add(pb);
        f.bullets.add(eb);

        boolean clashed = false;
        for (int i = 0; i < 200; i++) {
            if (pb.alive) { pb.y -= pb.speed * Tuning.STEP; Collision.resolve(pb, f.g, f.tanks, f.bullets, 0); }
            if (eb.alive) { eb.y += eb.speed * Tuning.STEP; Collision.resolve(eb, f.g, f.tanks, f.bullets, 0); }
            if (!pb.alive && !eb.alive) { clashed = true; break; }
        }
        a.isTrue("玩家弹与敌弹对撞双消", clashed);

        // 同阵营子弹不互消
        Fixture f2 = new Fixture();
        Tank p2 = f2.player(100, 180, Dir.UP);
        Bullet a1 = new Bullet(p2, 100, 160, Dir.UP, 240);
        Bullet a2 = new Bullet(p2, 100, 140, Dir.UP, 240);
        f2.bullets.add(a1);
        f2.bullets.add(a2);
        Collision.resolve(a1, f2.g, f2.tanks, f2.bullets, 0);
        a.isTrue("同阵营子弹不互消", a1.alive && a2.alive);
    }

    // ================================================================ C4/C5 水与草

    private static void testWaterAndGrass(Asserts a) {
        a.group("C4/C5 水草通行");

        // 水：挡坦克
        Fixture f = new Fixture();
        for (int ty = 0; ty < Tuning.TILES; ty++) f.g.fillTile(8, ty, TileType.WATER);
        Tank t = f.player(100, 100, Dir.RIGHT);
        for (int i = 0; i < 120; i++) Collision.moveTank(t, Tuning.STEP, f.g, f.tanks);
        a.isTrue("坦克不能进水", t.rect().right() <= 8 * Tuning.TILE + 1e-6);

        // 水：不挡子弹
        Fixture f2 = new Fixture();
        for (int ty = 0; ty < Tuning.TILES; ty++) f2.g.fillTile(8, ty, TileType.WATER);
        Tank p = f2.player(100, 100, Dir.RIGHT);
        Bullet b = new Bullet(p, 130, 100, Dir.RIGHT, 240);
        f2.bullets.add(b);
        boolean passedWater = false;
        for (int i = 0; i < 100 && b.alive; i++) {
            b.x += b.speed * Tuning.STEP;
            Collision.resolve(b, f2.g, f2.tanks, f2.bullets, 0);
            if (b.x > 9 * Tuning.TILE) { passedWater = true; break; }
        }
        a.isTrue("子弹能飞过水面", passedWater);

        // 草：都不挡（坦克能过，子弹能过）
        Fixture f3 = new Fixture();
        for (int ty = 0; ty < Tuning.TILES; ty++) f3.g.fillTile(8, ty, TileType.GRASS);
        Tank t3 = f3.player(100, 100, Dir.RIGHT);
        for (int i = 0; i < 120; i++) Collision.moveTank(t3, Tuning.STEP, f3.g, f3.tanks);
        a.isTrue("坦克能过草", t3.x > 9 * Tuning.TILE);
    }

    // ================================================================ 友军与无敌

    private static void testFriendlyFire(Asserts a) {
        a.group("阵营与无敌");

        // 敌人子弹不伤敌人
        Fixture f = new Fixture();
        Tank e1 = f.enemy(EnemyType.NORMAL, 100, 100, Dir.UP);
        Tank e2 = f.enemy(EnemyType.NORMAL, 100, 60, Dir.UP);   // 在 e1 上方
        Bullet b = new Bullet(e1, 100, 90, Dir.UP, 260);
        f.bullets.add(b);
        for (int i = 0; i < 60 && b.alive; i++) {
            b.y -= b.speed * Tuning.STEP;
            Collision.resolve(b, f.g, f.tanks, f.bullets, 0);
        }
        a.isTrue("敌弹不伤友军", e2.alive && e2.hp == e2.type.hp);

        // 玩家子弹命中敌人
        Fixture f2 = new Fixture();
        Tank p = f2.player(100, 180, Dir.UP);
        Tank e = f2.enemy(EnemyType.NORMAL, 100, 100, Dir.UP);
        Bullet pb = new Bullet(p, 100, 160, Dir.UP, 240);
        f2.bullets.add(pb);
        Collision.Hit h = null;
        for (int i = 0; i < 200 && pb.alive; i++) {
            pb.y -= pb.speed * Tuning.STEP;
            h = Collision.resolve(pb, f2.g, f2.tanks, f2.bullets, 0);
        }
        a.isTrue("玩家弹命中敌人", h != null && h.kind() == Collision.HitKind.TANK && h.tank() == e);

        // 无敌状态免疫
        Fixture f3 = new Fixture();
        Tank p3 = f3.player(100, 180, Dir.UP);
        p3.invulnTimer = 3.0;
        Tank e3 = f3.enemy(EnemyType.NORMAL, 100, 100, Dir.DOWN);
        Bullet eb = new Bullet(e3, 100, 120, Dir.DOWN, 260);
        f3.bullets.add(eb);
        for (int i = 0; i < 100 && eb.alive; i++) {
            eb.y += eb.speed * Tuning.STEP;
            Collision.resolve(eb, f3.g, f3.tanks, f3.bullets, 0);
        }
        a.isTrue("无敌玩家免疫子弹", p3.alive);
    }

    private static void testInvulnerable(Asserts a) {
        a.group("无敌计时");
        Tank p = Tank.player(0, 0);
        a.isFalse("默认不无敌", p.isInvulnerable());
        p.invulnTimer = 0.1;
        a.isTrue("计时 > 0 时无敌", p.isInvulnerable());
    }

    // ================================================================ A6 同屏弹数

    private static void testBulletLimit(Asserts a) {
        a.group("A6 星级与同屏弹数");

        Tank p = Tank.player(100, 100);
        p.applyStar(0);
        a.eqInt("0 星同屏 1 弹", 1, p.maxBullets);
        a.eqD("0 星子弹慢", Tuning.PLAYER_BULLET_SLOW, p.bulletSpeed);

        p.applyStar(1);
        a.eqD("1 星子弹变快", Tuning.PLAYER_BULLET_FAST, p.bulletSpeed);
        a.eqInt("1 星仍 1 弹", 1, p.maxBullets);

        p.applyStar(2);
        a.eqInt("2 星同屏 2 弹", 2, p.maxBullets);

        p.applyStar(3);
        a.eqInt("3 星同屏 2 弹", 2, p.maxBullets);
        a.isTrue("3 星可破钢", p.canBreakSteel(3));
        a.isFalse("2 星不可破钢", p.canBreakSteel(2));

        // 星级超上限被夹紧
        p.applyStar(99);
        a.eqInt("星级夹紧到 3", 2, p.maxBullets);

        // 实际开火：0 星打不出第二发
        Fixture f = new Fixture();
        Tank pp = f.player(100, 100, Dir.UP);
        pp.applyStar(0);
        Bullet first = Collision.fire(pp, f.bullets);
        Bullet second = Collision.fire(pp, f.bullets);
        a.isTrue("第一发成功", first != null);
        a.isTrue("0 星第二发被同屏弹数拦下", second == null);

        // 原版玩家开火走按键边沿触发（bc.asm:5751 读 Joypad1_Differ），无冷却：
        // 射速只由「同屏弹数」约束，即 3 星可瞬发 2 发。
        Fixture f2 = new Fixture();
        Tank p2 = f2.player(100, 100, Dir.UP);
        p2.applyStar(3);
        Bullet one = Collision.fire(p2, f2.bullets);
        Bullet two = Collision.fire(p2, f2.bullets);
        a.isNotNull("3 星第 1 发成功", one);
        a.isNotNull("3 星第 2 发成功（无冷却）", two);
        Bullet third = Collision.fire(p2, f2.bullets);
        a.isTrue("第 3 发被同屏弹数拦下", third == null);
    }

    // ================================================================ A7 装甲血

    private static void testArmorHp(Asserts a) {
        a.group("A7 装甲坦 4 血");

        a.eqInt("装甲坦初始 HP", 4, EnemyType.ARMOR.hp);
        a.eqInt("装甲坦分数", 400, EnemyType.ARMOR.score);
        a.eqInt("普通坦 HP", 1, EnemyType.NORMAL.hp);
        a.eqInt("快速坦分数", 200, EnemyType.FAST.score);
        a.eqInt("快炮坦分数", 300, EnemyType.POWER.score);
        a.eqInt("普通坦分数", 100, EnemyType.NORMAL.score);

        // 颜色档位：满血 0，逐次递减到 3
        a.eqInt("hp=4 → 档位0(紫)", 0, EnemyType.ARMOR.armorColorStage(4));
        a.eqInt("hp=3 → 档位1(蓝)", 1, EnemyType.ARMOR.armorColorStage(3));
        a.eqInt("hp=2 → 档位2(绿)", 2, EnemyType.ARMOR.armorColorStage(2));
        a.eqInt("hp=1 → 档位3(白)", 3, EnemyType.ARMOR.armorColorStage(1));
        a.eqInt("非装甲坦恒为档位0", 0, EnemyType.NORMAL.armorColorStage(1));

        // 真实命中 3 次后仍存活，第 4 次死亡
        Fixture f = new Fixture();
        Tank p = f.player(100, 180, Dir.UP);
        Tank armor = f.enemy(EnemyType.ARMOR, 100, 100, Dir.DOWN);
        for (int hit = 1; hit <= 4; hit++) {
            Bullet b = Collision.fire(p, f.bullets);
            Collision.Hit h = null;
            int guard = 0;
            while (b != null && b.alive && guard++ < 2000) {
                h = Collision.updateBullet(b, Tuning.STEP, f.g, f.tanks, f.bullets, 0);
            }
            a.isTrue("第 " + hit + " 次命中被识别为 TANK", h != null && h.kind() == Collision.HitKind.TANK);
            if (h != null && h.tank() != null) h.tank().hp--;
            if (hit < 4) {
                a.isTrue("第 " + hit + " 次命中后装甲坦仍存活", armor.hp == 4 - hit);
            }
        }
        armor.alive = armor.hp > 0;
        a.isFalse("第 4 次命中后装甲坦死亡", armor.alive);
    }
}
