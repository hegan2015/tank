package model;

/**
 * 四个移动方向。
 *
 * <p>序数即索引，配 {@link #DX}/{@link #DY} 使用，避免到处写 switch。
 * 坦克只能沿 4 轴移动（无斜向），这与 FC 原版一致。
 */
public enum Dir {
    UP, RIGHT, DOWN, LEFT;

    /** 单位向量 x 分量。 */
    public static final int[] DX = {0, 1, 0, -1};
    /** 单位向量 y 分量。 */
    public static final int[] DY = {-1, 0, 1, 0};

    public int dx() { return DX[ordinal()]; }
    public int dy() { return DY[ordinal()]; }

    public Dir opposite() {
        return switch (this) {
            case UP -> DOWN;
            case DOWN -> UP;
            case LEFT -> RIGHT;
            case RIGHT -> LEFT;
        };
    }

    /** 是否为水平方向（LEFT/RIGHT）。转向吸附时用它决定吸哪个轴。 */
    public boolean isHorizontal() {
        return this == LEFT || this == RIGHT;
    }
}
