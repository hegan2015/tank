package model;

/**
 * 不可变矩形。坐标用 {@code double}：坦克位置是连续量，取整会引入 ±0.5px 抖动，
 * 表现为移动时"一格一格地跳"。
 *
 * <p>矩形占 {@code [x, x+w)} 半开区间，因此 {@code overlaps} 用严格不等号——
 * 边界相接不算重叠。这点对贴墙移动很重要：坦克贴住墙时不该被判为相交。
 */
public final class Rect {

    public final double x, y, w, h;

    public Rect(double x, double y, double w, double h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    public static Rect of(double x, double y, int size) {
        return new Rect(x, y, size, size);
    }

    public double right() { return x + w; }
    public double bottom() { return y + h; }
    public double centerX() { return x + w / 2.0; }
    public double centerY() { return y + h / 2.0; }

    public boolean overlaps(Rect o) {
        return x < o.x + o.w && x + w > o.x && y < o.y + o.h && y + h > o.y;
    }

    public Rect moved(double dx, double dy) {
        return new Rect(x + dx, y + dy, w, h);
    }

    public Rect at(double nx, double ny) {
        return new Rect(nx, ny, w, h);
    }

    /** 覆盖的最小 cell 列号（含）。 */
    public int cellLeft() { return (int) Math.floor(x / Tuning.CELL); }
    /** 覆盖的最大 cell 列号（含）。{@code -1} 是为了处理右开区间。 */
    public int cellRight() { return (int) Math.floor((x + w - 1e-9) / Tuning.CELL); }
    public int cellTop() { return (int) Math.floor(y / Tuning.CELL); }
    public int cellBottom() { return (int) Math.floor((y + h - 1e-9) / Tuning.CELL); }

    @Override public String toString() {
        return String.format("Rect[%.1f,%.1f %.1fx%.1f]", x, y, w, h);
    }
}
