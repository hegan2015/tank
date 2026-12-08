package model;

/**
 * 碰撞与移动的纯逻辑。全部是静态方法，不持有状态，可被单测随意组合调用。
 *
 * <p>这个类是"手感"的所在：转向吸附、贴墙逼近、子弹扫掠命中顺序都在这里。
 * 任何一处改错，玩家立刻会觉得"不像原版"。
 *
 * <p>判定依据见 {@code docs/04-detailed-design.md} §3~§5。
 */
public final class Collision {

    private Collision() {}

    // ================================================================ 坦克

    /**
     * 坦克能否占据给定矩形。
     *
     * <p>三件事依次判：出界 → 地形 → 其他坦克。顺序不能变，因为出界必须最先判，
     * 否则 {@link Grid} 的越界返回 STEEL 会让边界处多算一次。
     *
     * @param self 调用者自身，比较其他坦克时要跳过它（可为 null）
     */
    public static boolean tankCanOccupy(Grid g, java.util.List<Tank> tanks, Rect r, Tank self) {
        if (!terrainFree(g, r)) return false;
        return overlapArea(r, tanks, self) <= 0;
    }

    /**
     * 地形是否放得下一辆坦克（出界 / 砖墙钢墙等阻挡格）。
     *
     * <p>从 {@link #tankCanOccupy} 拆出来是因为「逃脱重叠」只需要地形判定，
     * 重叠程度另外算。出界必须最先判：{@link Grid} 越界返回 STEEL，
     * 不先判会让边界处多算一次。
     */
    public static boolean terrainFree(Grid g, Rect r) {
        if (r.x < 0 || r.y < 0 || r.right() > Tuning.FIELD || r.bottom() > Tuning.FIELD) {
            return false;
        }
        int c0 = r.cellLeft(), c1 = r.cellRight();
        int r0 = r.cellTop(), r1 = r.cellBottom();
        for (int cy = r0; cy <= r1; cy++) {
            for (int cx = c0; cx <= c1; cx++) {
                if (TileType.blocksTank(g.at(cx, cy))) return false;
            }
        }
        return true;
    }

    /**
     * 与其它坦克的重叠总面积。
     *
     * <p>正常情况下恒为 0；一旦 &gt;0 说明两车已经叠在一起（复活时出生点被占、
     * 关卡脚本摆位等）。此时用「面积是否变小」判断能否移动，才能让卡住的车
     * 越走越开——否则任何方向都仍然重叠，坦克永久卡死。
     */
    public static double overlapArea(Rect r, java.util.List<Tank> tanks, Tank self) {
        if (tanks == null) return 0;
        double sum = 0;
        for (Tank o : tanks) {
            if (o == self || !o.alive) continue;
            Rect or = o.rect();
            double w = Math.min(r.right(), or.right()) - Math.max(r.x, or.x);
            double h = Math.min(r.bottom(), or.bottom()) - Math.max(r.y, or.y);
            if (w > 0 && h > 0) sum += w * h;
        }
        return sum;
    }

    /**
     * 转向 + 吸附。
     *
     * <p>把"垂直于新方向"的坐标吸到最近的 8 的倍数。这是坦克能顺畅穿过 16px
     * 通道的原因：玩家几乎不可能把坦克开得正好对齐，不吸附就会卡在通道口。
     *
     * <p>吸附距离上限 {@link Tuning#SNAP_THRESHOLD}（半格）。超过说明玩家其实
     * 在另一条通道上，强行吸附会变成瞬移。
     *
     * @return 是否发生了吸附
     */
    public static boolean tryTurn(Tank t, Dir nd, Grid g, java.util.List<Tank> tanks) {
        if (t.dir == nd) return false;
        t.dir = nd;

        boolean horiz = nd.isHorizontal();
        double cur = horiz ? t.y : t.x;
        double snap = Math.round(cur / Tuning.CELL) * Tuning.CELL;
        if (Math.abs(snap - cur) > Tuning.SNAP_THRESHOLD) return false;

        Rect test = horiz ? t.rect().at(t.x, snap) : t.rect().at(snap, t.y);
        if (!tankCanOccupy(g, tanks, test, t)) return false;

        if (horiz) t.y = snap; else t.x = snap;
        return true;
    }

    /**
     * 沿当前朝向移动一帧。
     *
     * <p>整步可行就直接走；否则按 0.5px 递减逼近，让坦克紧贴障碍物停下。
     * 不逼近的话，坦克会停在离墙最多 {@code speed*dt} 像素处，且每次位置都
     * 不一样，手感发黏。
     *
     * @return 是否移动了（false 表示完全卡住，调用方据此累加 stuckCount）
     */
    public static boolean moveTank(Tank t, double dt, Grid g, java.util.List<Tank> tanks) {
        double dist = t.speed * dt;
        if (dist <= 0) return false;
        int dx = t.dir.dx(), dy = t.dir.dy();
        double curOverlap = overlapArea(t.rect(), tanks, t);

        double nx = t.x + dx * dist;
        double ny = t.y + dy * dist;
        if (canMoveTo(t, g, tanks, t.rect().at(nx, ny), curOverlap)) {
            t.x = nx;
            t.y = ny;
            t.stuckCount = 0;
            advanceTrack(t, dist);
            return true;
        }

        for (double step = dist; step > 0; step -= Tuning.TANK_MOVE_STEP) {
            double px = t.x + dx * step;
            double py = t.y + dy * step;
            if (canMoveTo(t, g, tanks, t.rect().at(px, py), curOverlap)) {
                t.x = px;
                t.y = py;
                t.stuckCount = 0;
                advanceTrack(t, step);
                return true;
            }
        }
        t.stuckCount++;
        return false;
    }

    /**
     * 按实际位移推进履带相位（原版 {@code Track_Pos}）。
     *
     * <p>原版每调用一次移动就 {@code EOR #4}（bc.asm:4895-4897），而它每次恰好走
     * 1 像素：普通坦隔帧走（bc.asm:4728-4736）→ 翻转周期 4 帧＝15Hz；快速坦每帧走
     * → 30Hz。所以「每前进 1px 翻转一次」是与两者都等价的连续化写法，不需要
     * 为两种兵种分别配频率。卡住时不调用，履带自然静止 —— 这正是
     * bc.asm:161 那句 "if it changes, the tank is moving" 的语义。
     */
    private static void advanceTrack(Tank t, double movedPx) {
        t.trackAccum += movedPx;
        while (t.trackAccum >= 1.0) {
            t.trackAccum -= 1.0;
            t.trackPos ^= 4;
        }
    }

    /**
     * 能走到目标矩形吗。
     *
     * <p>没重叠时就是「地形通 且 不压到别人」，和原逻辑等价。
     * <b>已经重叠</b>时（复活点被占等），只要重叠面积严格变小就放行——
     * 这是把卡死车辆解救出来的唯一出口：若仍按「不许重叠」判定，
     * 任何方向都还重叠，坦克就永久动不了。
     */
    private static boolean canMoveTo(Tank t, Grid g, java.util.List<Tank> tanks,
                                     Rect target, double curOverlap) {
        if (!terrainFree(g, target)) return false;
        double newOverlap = overlapArea(target, tanks, t);
        if (curOverlap <= 0) return newOverlap <= 0;
        return newOverlap < curOverlap;
    }

    // ================================================================ 射击

    /**
     * 开火。只受同屏弹数限制：原版玩家按键边沿即发，没有冷却
     * （probe/bc.asm:5751 读 Joypad1_Differ）。
     *
     * <p>炮口偏移 = 半身(8) + 子弹半径(3) = 11px，保证子弹出生时不与自身重叠，
     * 否则第一帧就会自己打自己。
     *
     * @return 新子弹；无法开火时返回 {@code null}
     */
    public static Bullet fire(Tank t, java.util.List<Bullet> bullets) {
        if (!t.alive) return null;

        int mine = 0;
        for (Bullet b : bullets) {
            if (b.alive && b.owner == t) mine++;
        }
        if (mine >= t.maxBullets) return null;

        double off = Tuning.TANK_SIZE / 2.0 + Tuning.BULLET_SIZE / 2.0;
        double bx = t.centerX() + t.dir.dx() * off - Tuning.BULLET_SIZE / 2.0;
        double by = t.centerY() + t.dir.dy() * off - Tuning.BULLET_SIZE / 2.0;

        Bullet b = new Bullet(t, bx, by, t.dir, t.bulletSpeed);
        bullets.add(b);
        return b;
    }

    // ================================================================ 子弹命中

    /**
     * cell 沿飞行方向的"前沿度"：越靠前数值越大。
     *
     * <p>子弹朝 RIGHT 时 x 越大的 cell 越先被碰到，所以取 {@code cx}；朝 LEFT 取
     * {@code -cx}。纵向同理。只用于给重叠格排序，不参与阻挡判定。
     */
    private static int ahead(int[] cell, Dir d) {
        return d.isHorizontal() ? cell[0] * (d.dx() > 0 ? 1 : -1)
                                : cell[1] * (d.dy() > 0 ? 1 : -1);
    }

    /**
     * cell 中心到弹道中线的垂直距离：越小表示越正对。
     *
     * <p>子弹会同时压住两格时，用它决定先打哪一格 —— 打在正对的那格，缺口才长
     * 在玩家瞄的位置上。
     */
    private static double offAxis(int[] cell, Rect r, Dir d) {
        double cx = cell[0] * Tuning.CELL + Tuning.CELL / 2.0;
        double cy = cell[1] * Tuning.CELL + Tuning.CELL / 2.0;
        return d.isHorizontal() ? Math.abs(cy - r.centerY()) : Math.abs(cx - r.centerX());
    }

    /** 子弹命中的结果分类。 */
    public enum HitKind {
        /** 什么都没碰到。 */
        NONE,
        /** 飞出战场。 */
        OUT_OF_BOUNDS,
        /** 打碎砖墙（可能摧毁多个 cell）。 */
        BRICK,
        /** 打在钢墙上；满级玩家可摧毁。 */
        STEEL,
        /** 命中基地 —— 游戏结束。 */
        BASE,
        /** 命中坦克。 */
        TANK,
        /** 与对方子弹对撞，双消。 */
        BULLET_CLASH
    }

    /**
     * 一次命中的完整描述。
     *
     * @param kind     命中类型
     * @param tank     命中的坦克（仅 {@link HitKind#TANK} 有效，否则为 null）
     * @param steelBroken 命中钢墙时是否真的摧毁了（满级玩家）
     */
    public record Hit(HitKind kind, Tank tank, boolean steelBroken) {
        static Hit of(HitKind k) { return new Hit(k, null, false); }
    }

    /**
     * 让子弹移动一帧，逐步扫掠并结算命中。
     *
     * <p>为什么必须扫掠：子弹 380px/s，单帧位移 6.3px，而砖 cell 只有 8px。
     * 只判"当前位置"会跨越整块 cell 而不触发命中，表现为子弹穿墙。
     * 单步 ≤2px 保证不会漏判。
     *
     * @param playerStar 玩家星级，决定能否破钢
     * @return 本帧最后一次命中的结果（无命中返回 {@link HitKind#NONE}）
     */
    public static Hit updateBullet(Bullet b, double dt, Grid g,
                                   java.util.List<Tank> tanks, java.util.List<Bullet> bullets,
                                   int playerStar) {
        if (!b.alive) return Hit.of(HitKind.NONE);
        Hit last = Hit.of(HitKind.NONE);
        double remain = b.speed * dt;
        while (remain > 0 && b.alive) {
            double step = Math.min(Tuning.BULLET_SWEEP_STEP, remain);
            remain -= step;
            b.x += b.dir.dx() * step;
            b.y += b.dir.dy() * step;
            Hit h = resolve(b, g, tanks, bullets, playerStar);
            if (h.kind() != HitKind.NONE) last = h;
        }
        return last;
    }

    /**
     * 单点命中判定。顺序<b>必须</b>是：出界 → 地形 → 坦克 → 子弹对撞。
     *
     * <p>地形优先于坦克，是为了让贴着墙的敌人先被墙挡住——否则会出现
     * "隔着墙打伤坦克、墙却没事"，与原版不符。
     */
    public static Hit resolve(Bullet b, Grid g, java.util.List<Tank> tanks,
                              java.util.List<Bullet> bullets, int playerStar) {
        Rect r = b.rect();

        // ① 出界
        if (r.x < 0 || r.y < 0 || r.right() > Tuning.FIELD || r.bottom() > Tuning.FIELD) {
            b.alive = false;
            return Hit.of(HitKind.OUT_OF_BOUNDS);
        }

        // ② 地形。基地优先于砖钢：子弹同时压住基地与砖时，必须是"基地被毁"。
        int c0 = r.cellLeft(), c1 = r.cellRight();
        int r0 = r.cellTop(), r1 = r.cellBottom();

        for (int cy = r0; cy <= r1; cy++) {
            for (int cx = c0; cx <= c1; cx++) {
                if (g.at(cx, cy) == TileType.BASE) {
                    b.alive = false;
                    return Hit.of(HitKind.BASE);
                }
            }
        }

        // 重叠的地形格按"打到谁先"排序：沿飞行方向靠前的先，同深度按离弹道中线
        // 近的先。上限（砖 1 格 / 钢 2 格）就作用在这个顺序上 —— 不排序的话，
        // 打掉哪一格取决于 cy/cx 的循环次序，缺口形状会跟玩家瞄的地方对不上。
        java.util.List<int[]> order = new java.util.ArrayList<>(4);
        for (int cy = r0; cy <= r1; cy++) {
            for (int cx = c0; cx <= c1; cx++) order.add(new int[]{cx, cy});
        }
        order.sort((p, q) -> {
            int dp = ahead(p, b.dir), dq = ahead(q, b.dir);
            if (dp != dq) return Integer.compare(dq, dp);   // 更靠前 = 数值更大 = 排前面
            return Double.compare(offAxis(p, r, b.dir), offAxis(q, r, b.dir));
        });

        boolean canBreakSteel = b.fromPlayer && playerStar >= Tuning.STAR_STEEL_LEVEL;
        int brickBudget = Tuning.BRICK_CELLS_PER_HIT;
        int steelBudget = Tuning.STEEL_CELLS_PER_HIT;

        boolean hitBrick = false;
        boolean hitSteel = false;
        boolean steelBroken = false;
        for (int[] c : order) {
            byte t = g.at(c[0], c[1]);
            if (t == TileType.BRICK) {
                hitBrick = true;
                if (brickBudget > 0) {
                    g.set(c[0], c[1], TileType.EMPTY);
                    brickBudget--;
                }
            } else if (t == TileType.STEEL) {
                hitSteel = true;
                if (canBreakSteel && steelBudget > 0) {
                    g.set(c[0], c[1], TileType.EMPTY);
                    steelBudget--;
                    steelBroken = true;
                }
            }
        }
        if (hitBrick) { b.alive = false; return Hit.of(HitKind.BRICK); }
        if (hitSteel) { b.alive = false; return new Hit(HitKind.STEEL, null, steelBroken); }

        // ③ 坦克：只打敌对阵营；无敌免疫；不打自己
        for (Tank t : tanks) {
            if (!t.alive || t == b.owner) continue;
            if (t.isPlayer == b.fromPlayer) continue;
            if (t.invulnTimer > 0) continue;
            if (r.overlaps(t.rect())) {
                b.alive = false;
                return new Hit(HitKind.TANK, t, false);
            }
        }

        // ④ 子弹对撞：仅玩家弹 vs 敌弹
        for (Bullet o : bullets) {
            if (o == b || !o.alive) continue;
            if (o.fromPlayer == b.fromPlayer) continue;
            if (r.overlaps(o.rect())) {
                b.alive = false;
                o.alive = false;
                return Hit.of(HitKind.BULLET_CLASH);
            }
        }

        return Hit.of(HitKind.NONE);
    }
}
