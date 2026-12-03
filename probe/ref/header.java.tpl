package model;

/**
 * 关卡数据：原版《Battle City》(Namco, 1985) 的 35 张地图与敌人构成。
 *
 * <p><b>编码</b>：每行 {@link Tuning#TILES} 个 tile，每个 tile 固定 2 个字符，
 * 所以一行 26 字符。首字符是类型，次字符是该 tile 的 8×8 子块掩码（hex）：
 *
 * <ul>
 *   <li>首字符：{@code .} 空 / {@code B} 砖 / {@code S} 钢 / {@code W} 水
 *       / {@code G} 草 / {@code I} 冰（基地由加载时强制填充，数据里不写）；</li>
 *   <li>掩码 bit0=左上、bit1=右上、bit2=左下、bit3=右下（各 8×8px）。
 *       砖与钢按掩码逐块落位，因此"半块砖"可精确复现；水/草/冰用 {@code f} 整格。</li>
 * </ul>
 *
 * <p><b>来源</b>：布局转录自公开的 ROM 关卡数据（feichao93/battle-city 的
 * {@code stage-1..35.json}，13×13 主格 + 8×8 子块掩码）。敌人构成取自同源的
 * {@code bots} 字段，顺序即出场顺序。
 *
 * <p><b>约束</b>（{@link TestStage} 逐条断言）：
 * <ul>
 *   <li>每行恰好 26 字符，恰好 13 行；</li>
 *   <li>三个敌人生成点区域（左上 2×2、中上 2×2、右上 2×2 tile）必须为空；</li>
 *   <li>玩家出生点 tile (4,12) 必须为空；</li>
 *   <li>基地 4 个 tile (6,11)(7,11)(6,12)(7,12) 加载后必须是 BASE。</li>
 * </ul>
 */
public final class StageData {

    private StageData() {}

    /** 每行 26 字符（13 tile × 2）、共 13 行的地图。索引 0 是第 1 关。 */
    private static final String[][] MAPS = {

