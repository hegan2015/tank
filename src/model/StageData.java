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
 * {@code stage-1..35.json}，13×13 主格 + 8×8 子块掩码）。敌人构成的四种兵种
 * 总数取自同源的 {@code bots} 字段，但出场顺序不沿用原版分组：{@link #compose}
 * 按 NORMAL→FAST→POWER→ARMOR 归堆排列（例：第 4 关原版先出 10 辆 POWER，
 * 这里先出 2 辆 NORMAL）。
 *
 * <p><b>约束</b>（{@link TestStage} 逐条断言）：
 * <ul>
 *   <li>每行恰好 26 字符，恰好 13 行；</li>
 *   <li>三个敌人生成点区域（左上、中上、右上，各 2×2 小格 = 1 tile）必须无地形阻挡；</li>
 *   <li>玩家出生点 tile (4,12) 必须为空；</li>
 *   <li>基地 4 个 tile (6,11)(7,11)(6,12)(7,12) 加载后必须是 BASE。</li>
 * </ul>
 */
public final class StageData {

    private StageData() {}

    /** 每行 26 字符（13 tile × 2）、共 13 行的地图。索引 0 是第 1 关。 */
    private static final String[][] MAPS = {

        // 第 1 关（原版，难度 1）
        {
            ".f.f.f.f.f.f.f.f.f.f.f.f.f",
            ".fBf.fBf.fBf.fBf.fBf.fBf.f",
            ".fBf.fBf.fBf.fBf.fBf.fBf.f",
            ".fBf.fBf.fBfSfBf.fBf.fBf.f",
            ".fBf.fBf.fB3.fB3.fBf.fBf.f",
            ".fB3.fB3.fBc.fBc.fB3.fB3.f",
            "Bc.fBcBc.fB3.fB3.fBcBc.fBc",
            "S3.fB3B3.fBc.fBc.fB3B3.fS3",
            ".fBc.fBc.fBfBfBf.fBc.fBc.f",
            ".fBf.fBf.fBf.fBf.fBf.fBf.f",
            ".fBf.fBf.fB3.fB3.fBf.fBf.f",
            ".fBf.fBf.fB8BcB4.fBf.fBf.f",
            ".f.f.f.f.fBa.fB5.f.f.f.f.f",
        },

        // 第 2 关（原版，难度 1）
        {
            ".f.f.fSf.f.f.fSf.f.f.f.f.f",
            ".fB3.fSf.f.f.fBf.fBf.fBf.f",
            ".fBf.f.f.f.fBfBf.fBfSfBf.f",
            ".f.f.fBf.f.f.f.f.fSf.f.f.f",
            "Gf.f.fBf.f.fSf.f.fBfGfBfSf",
            "GfGf.f.f.fBf.f.fSf.fGf.f.f",
            ".fBfBfBfGfGfGfSf.f.fGfBf.f",
            ".f.f.fSfGfBf.fBf.fBf.fBf.f",
            "SfBf.fSf.fBf.fBf.f.f.fBf.f",
            ".fBf.fBf.fBfBfBf.fBfSfBf.f",
            ".fBf.fBf.fBfBfBf.f.f.f.f.f",
            ".fBf.f.f.fB8BcB4.fBf.fBf.f",
            ".fBf.fBf.fBa.fB5.fBfBfBf.f",
        },

        // 第 3 关（原版，难度 1）
        {
            ".f.f.f.fBf.f.f.fBf.f.f.f.f",
            ".fGfGfGfBf.f.f.f.f.fScScSc",
            "BfGfGfGf.f.f.f.f.f.f.f.f.f",
            "GfGfGfGf.f.f.fBf.fBfBfBfB5",
            "GfGfGfGfBfBfBfB3.fBf.fBa.f",
            "GfGfGfGf.f.fBf.f.f.f.fBa.f",
            ".fGf.f.f.f.fSfSfSf.f.fGf.f",
            ".fBc.fBf.f.f.f.f.fGfGfGfGf",
            "BfB5BaBfB5BcB3B3B3GfGfGfGf",
            ".f.f.f.f.fBf.fBcBcGfGfGfGf",
            "Bf.f.fS5.f.f.fB3B3GfGfGf.f",
            "BfBf.fS5.fB8BcB4.fGfGfGf.f",
            "SfBfBf.f.fBa.fB5.fBf.f.f.f",
        },

        // 第 4 关（原版，难度 1）
        {
            ".fGfGf.f.f.f.f.f.f.f.fGf.f",
            "GfGf.f.fBcBfBfBcBc.f.f.fGf",
            "Gf.f.fBaBfBfBfBfBfBfBc.fS3",
            "S3.f.fBfBfBfBfBfBfBfBfB5.f",
            ".f.fBaB3.f.f.fB3BfBf.fB5.f",
            "Wf.fBa.fS5.fS5.fBfB5.f.f.f",
            ".f.fBf.fBcBc.f.fBfB5.fWfWf",
            ".f.fBfBfBfBfBfBfBfBf.f.f.f",
            ".fBaBfBfBfBfBfBfBfBfB5.f.f",
            ".fB3B3BfBfBfBfBfBfB3B3.f.f",
            ".fBfBfBcB3BfBfB3BcBfBf.fGf",
            "Gf.fB3B3.fB8BcB4B3B3.fGfGf",
            "SfGf.f.f.fBa.fB5.f.fGfGfSf",
        },

        // 第 5 关（原版，难度 1）
        {
            ".f.f.f.fBfBf.f.f.f.f.f.f.f",
            "Sc.fBc.fBf.f.f.fS3S3Sf.f.f",
            "Sf.fBf.f.f.fBf.f.f.f.f.f.f",
            "Bf.fBfBfBf.fBfBf.fWfWf.fWf",
            "B3.f.f.fB3.f.f.f.fWf.f.f.f",
            ".f.fBc.fWfWf.fWfWfWf.fBfBf",
            "BfBf.f.fWfBf.fBfBf.f.f.f.f",
            ".f.f.f.fWf.f.f.f.f.fSaS5.f",
            "WfWfWf.fWf.fSf.fBf.fSa.f.f",
            ".f.f.fBcBc.f.f.f.f.fSaBfBf",
            ".f.f.f.fBfB3B3B3BfBc.f.f.f",
            "BfBfB3.f.fB8BcB4.fB3Bf.f.f",
            "B3.f.f.f.fBa.fB5.f.f.f.f.f",
        },

        // 第 6 关（原版，难度 1）
        {
            ".f.f.f.f.fBa.fB5GfGf.f.f.f",
            ".fB5Sa.fB5.f.f.fBaGfB5BaGf",
            ".fB5Sa.fB5.fBf.fBaGfB5BaGf",
            ".fBf.f.fBf.fSf.fBfGf.fBfGf",
            ".f.f.fBaS3.fBf.fB3S5.fGfGf",
            "BfBfB5.f.fGfBfGf.f.fBaBfBf",
            ".f.f.f.fBaGfGfGfB5.f.f.f.f",
            "SfBfBf.fB3GfGfGfB3BaBfBfSf",
            "S3S3S3.fBc.fGf.fBc.fS3S3S3",
            ".fBf.f.fBf.f.f.fBf.f.f.f.f",
            ".fBfB5.f.fB3.fB3.f.fBaBfGf",
            ".f.fB3.f.fB8BcB4.f.fGfGfGf",
            ".f.fBc.f.fBa.fB5.f.fBcGfGf",
        },

        // 第 7 关（原版，难度 2）
        {
            ".f.f.f.f.f.f.fS3S3.f.f.f.f",
            ".f.fSfS3S3S3.f.f.f.fSf.f.f",
            ".f.fSf.f.f.fGf.fS3SfSf.f.f",
            ".fSf.f.f.fGfSf.f.f.fSf.f.f",
            ".f.f.f.fGfSfSf.f.f.fS3Sf.f",
            ".fSf.fGfSfSfSf.fSf.f.f.f.f",
            ".fSa.fSfSf.f.f.fSfSf.f.f.f",
            "S5.f.f.fSf.fSfSfSf.f.fSa.f",
            ".fSaSf.f.f.fSfSfGf.f.fSf.f",
            ".fSf.f.f.f.fSfGf.f.fSfSf.f",
            ".fS3S3Sf.f.fGf.f.fSf.f.f.f",
            ".f.f.f.f.fB8BcB4.fS3.fScSf",
            "ScSc.f.f.fBa.fB5.f.f.f.f.f",
        },

        // 第 8 关（原版，难度 3）
        {
            ".f.fBf.f.fBf.fBc.fBf.f.f.f",
            "GfBfBfBf.fBf.fSc.fBfB5.f.f",
            "GfGfGf.f.fB3.fBf.fB3.fBaB5",
            "GfWfWfWfWfWfWfWfWfWfWf.fWf",
            ".fBf.f.f.f.fBcBc.f.f.f.f.f",
            ".f.fBf.f.fBaBfBfB3BfB3S3S3",
            "BfBf.fBf.fBaBfBfGfBfScScBf",
            ".f.f.fSf.fSc.fGfGfGfGf.f.f",
            "WfWf.fWfWfWfWfWf.fWfWfWfWf",
            "GfGf.fBa.f.fBcBc.f.f.f.f.f",
            "GfGfBf.fB5.f.fBa.fScBcBf.f",
            "GfScBf.fB5B8BcB4.fB3.fBf.f",
            ".f.f.f.f.fBa.fB5.fBc.fB3.f",
        },

        // 第 9 关（原版，难度 1）
        {
            ".f.f.fBf.f.f.f.f.fScGf.f.f",
            "Bf.f.f.f.f.fScGfSaSfS5.fBf",
            ".f.f.fScGfSaSfS5.fS3Gf.f.f",
            ".f.fSaSfS5.fS3Gf.f.f.f.f.f",
            ".f.f.fS3Gf.f.f.f.f.f.f.f.f",
            ".f.f.fGfScGf.fGfScGf.f.f.f",
            "SfBf.fSaSfS5.fSaSfS5.fBfSf",
            ".f.f.fGfS3Gf.fGfS3Gf.f.f.f",
            ".f.f.f.fSc.f.f.fSc.f.f.f.f",
            "Bf.f.fSaSfS5.fSaSfS5.f.fBf",
            "Bf.f.fGfS3Gf.fGfS3Gf.f.fBf",
            ".f.fBc.f.fB8BcB4.f.fBc.f.f",
            ".f.fBfBf.fBa.fB5.fBfBf.f.f",
        },

        // 第 10 关（原版，难度 1）
        {
            ".f.f.f.f.f.f.f.f.f.f.f.f.f",
            ".fBaB3Bf.f.f.f.f.f.fBfB3B5",
            "BaB3.f.fBf.fGfGf.fBf.f.fBa",
            "Bf.f.f.fBfGfGfGfGfBf.f.fBa",
            "Bf.f.f.fBfGfSfSfGfBf.f.fBf",
            "BaBcBcBfWfWfWfWfWfWfBfBfBf",
            ".fBfBfBfSfSfBfSfSfBfBfBfB5",
            ".f.fBfBfSf.fBf.fSfBfBfB5.f",
            ".f.fBfBfBfBfBfBfBfBfBfB5.f",
            "BfGfB3B3B3SfSfB3B3B3B3GfBf",
            "BfGfGfGfGfGfGfGfGfGfGfGfBf",
            ".f.fGfGfGfB8BcB4GfGfGfGf.f",
            ".f.f.fB5.fBa.fB5.f.fB5.f.f",
        },

        // 第 11 关（原版，难度 2）
        {
            ".f.f.f.f.fSf.fBf.fBfBf.f.f",
            ".fBaBfBfBfBf.fBf.f.f.f.f.f",
            ".f.f.fB5.fBf.fBfBf.fGfGfGf",
            ".fBa.f.f.f.f.fSf.fGfGfGfGf",
            ".fBa.fBfBfBfSfBfBfGfGfB3Sf",
            ".fB3B3B3Sf.f.fBf.fGfGf.fBa",
            "BaBfBfBf.fSfGfGfGfGfGf.f.f",
            ".f.f.fSf.f.fGfGfGfGfGfBf.f",
            "SfBf.fGfGfGfGfSfGfGfGfBf.f",
            "BaBfGfGfGfGfGf.f.f.f.fBfB5",
            ".fBfGfGf.f.f.f.fS3BfBfBf.f",
            ".f.fGfGf.fB8BcB4.fBf.fBa.f",
            ".fBcGfGf.fBa.fB5.f.f.f.f.f",
        },

        // 第 12 关（原版，难度 1）
        {
            ".f.f.f.f.f.f.fBfBfBf.f.f.f",
            ".fBfBfBfBc.fBc.f.fBf.f.f.f",
            ".f.f.f.fBf.fB3.f.f.f.fBfBf",
            ".fWfWfWfWfWf.fBfB5.f.fBfS3",
            ".f.fScScScWf.fBf.fSfS5Bf.f",
            "Bf.fBfBfBfWfWfWf.fWfBfBf.f",
            ".f.f.f.fSfWf.f.f.fWfS3.f.f",
            "WfWfWf.fWfWfBfBf.fWf.f.f.f",
            ".f.f.f.f.fBfS3S3.fWfWfWf.f",
            "BfBfBf.f.f.f.f.f.f.f.f.f.f",
            ".f.fBf.fS3S3.f.f.fBfBf.fBa",
            "Bf.f.f.f.fB8BcB4.fBf.f.fBf",
            ".f.f.f.f.fBa.fB5.f.f.f.f.f",
        },

        // 第 13 关（原版，难度 3）
        {
            ".f.f.f.fBc.f.f.fBc.f.f.f.f",
            ".fBfBfBfBf.f.f.fBfBfBfBf.f",
            ".fBf.f.f.f.fBf.f.f.f.fSf.f",
            ".fSf.fBfB3.f.f.fB3Bf.fBfBf",
            ".fBf.fB5GfScSfScGfBa.fSfBf",
            ".fB3.f.fGfGfGfGfGf.f.fS3Bf",
            "BfSc.f.fGfGfGfGfGf.f.fBcBf",
            "BfSf.fB5GfS3SfS3GfBa.fBf.f",
            "BfBf.fBfBc.f.f.fBcBf.fSf.f",
            "BfSf.f.f.f.fBf.f.f.f.fBf.f",
            "BfBfBfBfBf.f.f.fBfBfBfSfSf",
            "BfBf.f.fB3B8BcB4B3.f.fBf.f",
            "BfBf.f.f.fBa.fB5.f.f.f.f.f",
        },

        // 第 14 关（原版，难度 3）
        {
            ".f.f.f.f.f.f.f.f.f.f.f.f.f",
            "GfGf.f.fBcBfBfBfBc.f.fGfGf",
            "Gf.f.fBaBfBfBfBfBfB5.f.fGf",
            ".f.f.fBfBfGfBfGfBfBf.f.f.f",
            ".f.f.fBfGfGfBfGfGfBf.f.f.f",
            "Gf.f.fBfBfBfBfBfBfBf.f.fGf",
            "GfGf.f.fBfGfBfGfBf.f.fGfGf",
            "WfWfWf.fBfBfBfBfBf.fWfWfWf",
            ".f.f.f.fBaBaBaBaBa.f.f.f.f",
            ".f.f.f.fB5B5B5B5B5.f.f.f.f",
            "SaSaSa.f.f.f.f.f.f.fS5S5S5",
            "B5B5B5.f.fB8BcB4.f.fBaBaBa",
            "S5S5S5Sa.fBa.fB5.fS5SaSaSa",
        },

        // 第 15 关（原版，难度 2）
        {
            ".f.f.f.fBfBf.f.fBf.f.f.f.f",
            ".fGfGfBfBf.f.f.fBf.f.f.f.f",
            "GfGfGfGfGfGfGfGfBfBf.f.f.f",
            "GfS3BfGfBfBfBfGfGfGfGfBfSf",
            "GfGfBfGfGfGfS3GfGfBfS5Bf.f",
            ".fGfGfBfScGfGfGfGfBf.fBf.f",
            ".fBfBfBfBfBfGfGfBfBfB5GfGf",
            "SaS3BfBf.f.f.fBfB3.f.f.fGf",
            ".fBf.fBf.fScBcB3GfGfBfB5Gf",
            ".fBf.f.fBaBfB3GfGfBf.f.fGf",
            ".fBfBfB5BaB3GfGfBcGfBfGfGf",
            ".f.fBf.fGfB8BcB4BfGfB3Gf.f",
            ".f.fB3.f.fBa.fB5.fGfGfGf.f",
        },

        // 第 16 关（原版，难度 1）
        {
            ".f.f.f.f.f.f.f.f.f.f.f.f.f",
            ".f.fSfGfSf.f.f.f.f.f.f.f.f",
            ".f.f.fGf.fGfSc.f.f.f.f.f.f",
            ".fGf.f.f.f.fGfBc.f.f.f.f.f",
            ".fGfGf.f.fGf.fGfSc.f.f.f.f",
            ".fGf.fGf.fGf.f.fGfBc.f.f.f",
            ".fGf.f.fGf.f.f.fGfGfSc.f.f",
            ".f.fGf.f.f.f.fGfGfGfGfBc.f",
            ".f.f.fGf.f.fGf.fGfGfGfGf.f",
            "Bf.f.f.f.f.fGf.f.fGfGfGfSf",
            "BfBf.f.f.f.f.fGf.fGfGfGfGf",
            "SfBfBf.f.fB8BcB4Gf.fGfGfGf",
            "SfSfBfBf.fBa.fB5Gf.f.fGfGf",
        },

        // 第 17 关（原版，难度 2）
        {
            ".f.f.f.fBc.f.f.f.f.fBc.f.f",
            ".fBf.fBfBf.f.fIfIfIfBfBf.f",
            ".fBf.f.fBf.fSfIfIfIfIfIf.f",
            "IfIfIfS5Bf.f.fBfIfIfIfIf.f",
            "IfIfIfIfIfIfBfBfBaB5.f.f.f",
            ".f.fSaIfIfIfIfBfBaB5.fS3S3",
            "BfBfBfBfIfIfIfIfIfIfIfBfBf",
            ".f.f.fBfBfIfIfIfIfS5.f.f.f",
            ".fBfBfBf.fIfIfIfBfBf.fBf.f",
            "IfIfIfBfIf.f.f.f.fBf.fBf.f",
            "IfIfIfIfIfS3.fS3.f.fBcBf.f",
            "BfIfIfIfIfB8BcB4.fBf.f.f.f",
            "BfBfS5.f.fBa.fB5.fBf.fBf.f",
        },

        // 第 18 关（原版，难度 2）
        {
            ".f.f.f.f.f.f.f.fSfSfSfGf.f",
            ".fBf.f.f.f.f.f.fSf.f.fSf.f",
            "BfGfBf.f.f.fBfBfBfBf.fSf.f",
            ".fBfGfBf.f.fBf.fGfBfSfSf.f",
            ".f.fBf.fGfSfBfGf.fBf.f.f.f",
            ".f.f.f.fSf.fBfSfBfBf.f.f.f",
            ".f.fBfBfSfBf.fSf.f.f.f.f.f",
            ".f.fBf.fGfBfSfGf.f.f.f.f.f",
            "SfSfSfGf.fBf.f.fBfBf.f.f.f",
            "Sf.fBfBfBfBf.f.fBfSfSf.f.f",
            "Sf.f.fSf.f.f.f.f.fSfBfBf.f",
            "GfSfSfSf.fB8BcB4.f.fBfSfSf",
            ".f.f.f.f.fBa.fB5.f.f.fSfSf",
        },

        // 第 19 关（原版，难度 3）
        {
            ".fBf.fBf.fBf.fBf.fBf.fBf.f",
            ".fBf.fBf.fBf.fBf.fBf.fBf.f",
            ".fS3.fS3.fS3.fS3.fS3.fS3.f",
            "Bc.fBc.fBf.f.f.fBf.fBc.fBc",
            "Bf.fBfB3Bf.fBf.fBfB3Bf.fBf",
            "S3.fS3.fSf.fS3.fSf.fS3.fS3",
            "GfGf.f.fBf.fGf.fBf.f.fGfGf",
            "GfGfGfGfBfB3GfB3BfGfGfGfGf",
            "GfGfGfGfGfGfGfGfGfGfGfGfGf",
            "Bc.fBc.fBfGfGfGfBf.fBc.fBc",
            ".fBf.fBf.f.fGf.f.fBf.fBf.f",
            ".fBf.fBf.fB8BcB4.fBf.fBf.f",
            ".fB3.fB3.fBa.fB5.fB3.fB3.f",
        },

        // 第 20 关（原版，难度 4）
        {
            ".f.f.fWf.fBf.f.fBf.fBf.f.f",
            ".f.f.f.f.f.f.f.fBf.fSf.f.f",
            ".f.f.fWf.fBcSf.fBf.fBf.f.f",
            "S3.fBfWf.fSf.fBcB3.fBf.f.f",
            ".f.fBfWf.f.f.fBf.f.f.f.f.f",
            "Bf.fBfWfWf.fWfWfWfWf.f.fBf",
            ".f.f.fBc.f.f.fGf.fWf.fS3S3",
            "BfBfBaBf.fSfGfGfGfWf.fBcBc",
            "B3.fBa.f.fBfGfGfGfWf.fBf.f",
            ".fSc.f.f.fBf.fGf.fWf.fGf.f",
            ".fBf.fSc.fB3B3B3.f.fGfGfGf",
            ".fBf.fBf.fB8BcB4.fWfGfGfGf",
            ".f.f.f.f.fBa.fB5.fWf.fGf.f",
        },

        // 第 21 关（原版，难度 3）
        {
            ".f.f.fBcBcBc.f.fBc.f.f.f.f",
            ".fBcBfBfBfBfBfBfBfBf.f.f.f",
            ".fGfGfGfGfGfGfGfGfBfBf.f.f",
            "GfGf.f.f.f.f.f.fGfGfBfBf.f",
            "Gf.fSf.f.fSf.f.f.fGfGfGf.f",
            "Gf.fSf.f.fSf.f.f.fGfGfGf.f",
            "Gf.f.fGf.f.f.f.fGfGfBfBfB5",
            "GfGfGfGfGfGfGfGfGfBfBfBfB5",
            "BfGfGfBfBfGfGfGfBfBfBfBf.f",
            ".fBfBfBfBfBfBfBfBfBfBf.fSf",
            "Sf.fBfSfBfBfBfBfBfBfB5.fSf",
            ".fSfBfB3SfB8BcB4BfBfSfSfSf",
            ".f.f.f.f.fBa.fB5.f.f.f.f.f",
        },

        // 第 22 关（原版，难度 3）
        {
            ".f.f.f.f.fGf.f.f.f.f.f.f.f",
            ".f.f.f.fGfSfGf.f.f.f.f.f.f",
            ".f.fGf.f.fGf.f.fGfGf.f.f.f",
            ".fGfBfGf.f.f.fGfBfBfGf.f.f",
            ".f.fGfBfGf.f.f.fGfGf.f.fGf",
            "Gf.f.fGf.f.fGf.f.f.f.fGfSf",
            "BfGf.f.f.fGfSfGf.f.fGf.fGf",
            "SfBfGf.f.f.fGf.f.fGfSfGf.f",
            "BfGf.f.fGf.f.f.fGf.fGf.f.f",
            "Gf.f.fGfBfGf.fGfBfGf.f.f.f",
            ".f.f.fGfBfGf.f.fGf.f.fGf.f",
            ".fGf.f.fGfB8BcB4.f.fGfSfGf",
            "GfSfGf.f.fBa.fB5.fGfBfGf.f",
        },

        // 第 23 关（原版，难度 2）
        {
            ".f.f.f.f.f.f.f.f.f.f.f.f.f",
            ".f.f.f.f.fSfSf.f.f.f.f.f.f",
            ".f.f.f.f.f.fSf.f.f.f.f.f.f",
            ".fSfSfGfGfBfSfBfGfGfSfSf.f",
            ".f.f.fSfGfGfSfGfGfSf.f.f.f",
            "Gf.f.f.fSfGfGfGfSf.f.f.fGf",
            "SfGf.f.f.fGfGfGf.f.f.fGfSf",
            "Gf.f.f.fScS3GfS3Sc.f.f.fGf",
            ".f.f.f.fSf.fSc.fSf.f.f.f.f",
            ".f.f.fSf.f.fSf.f.fSf.f.f.f",
            ".f.f.f.f.f.f.f.f.f.f.f.f.f",
            ".f.f.f.f.fB8BcB4.f.f.f.f.f",
            ".f.fSf.f.fBa.fB5.f.fSf.f.f",
        },

        // 第 24 关（原版，难度 3）
        {
            ".f.fSf.fBfS3.f.f.f.fBa.f.f",
            ".f.fBf.fBfGf.fB3BfBfBf.f.f",
            ".fGfGf.fBfGfBaB5.f.f.fSfSf",
            "GfGfGfGfGfGfBfBfBf.fBaBf.f",
            ".f.fGfGfBcBcS3Bf.fBaBfB3Ba",
            "BfS3.fBcB3B3.f.f.fBfB3.fBa",
            "Ba.fBcBfIfIfIfIfIfIfIfIfIf",
            "Ba.fB3.fIfIfIfIfIfIfIfIfIf",
            ".f.fSf.fIfIfIfIfIfIfIfIfIf",
            "Bf.fBf.fIfIfIfIfIfIfIfIfIf",
            "Ba.fBf.fIfIfIfIfIfIfIfIfIf",
            "Ba.fBf.f.fB8BcB4IfIfIfIfIf",
            ".f.fB3.f.fBa.fB5.fIfIfIfIf",
        },

        // 第 25 关（原版，难度 3）
        {
            ".f.f.fSf.fBf.fBf.fBf.fSf.f",
            ".fBf.fBf.f.f.f.f.fSf.f.f.f",
            ".fBf.fBf.f.fSf.f.fSf.fSfSf",
            ".fBf.f.f.fBf.fSfBf.f.f.fSf",
            ".f.f.f.fBfBf.fBfBf.fSf.f.f",
            ".f.fSf.fBf.f.fBfBf.fBfBf.f",
            "Sf.fSf.f.fBf.fSf.f.fSfBf.f",
            ".f.fBfBf.fBf.f.f.fBfSf.f.f",
            ".fSfBfBf.fBfBf.fBfBf.f.fBf",
            ".fBf.f.f.fBfSf.f.f.f.fBfBf",
            ".f.f.fBf.fBfBfSf.fSf.f.fBf",
            "Bf.fBfBf.fB8BcB4.fBfSf.f.f",
            "Bf.fBf.f.fBa.fB5.fBfBfBf.f",
        },

        // 第 26 关（原版，难度 2）
        {
            ".f.fWfWf.f.f.f.f.f.f.f.f.f",
            "Sc.f.fWfGf.fB5.f.f.f.f.f.f",
            "GfSc.f.f.f.fS5.fB5.fWfWf.f",
            "GfGf.fS3BcBa.f.fS5GfWf.f.f",
            "GfGfGf.f.fSfBcBa.f.f.f.fSc",
            "GfGfS3Sc.fBa.fSfBc.f.fScGf",
            "GfS3.f.fB3Sf.fBa.fS3.fGfGf",
            ".f.f.f.f.fB5B3Sf.f.fGfGfGf",
            ".f.fWfGfSa.f.fB5B3ScS3GfGf",
            ".fWfWf.fBa.fSa.f.f.f.f.fGf",
            ".f.f.f.f.f.fBa.fGfWf.f.fS3",
            "Sf.f.f.f.fB8BcB4.fWfWf.f.f",
            "SfSf.f.f.fBa.fB5.f.f.f.fSf",
        },

        // 第 27 关（原版，难度 4）
        {
            ".f.f.f.fSf.f.f.f.f.f.f.f.f",
            "SfSf.f.fSf.f.fSfSf.f.f.f.f",
            ".fSf.f.fSf.f.f.fSf.fSfSfGf",
            ".fSf.f.fSfSfSf.fGf.fSf.f.f",
            ".fBf.f.f.f.fSf.fSfSfSf.f.f",
            "GfSfSf.fSfBfSfBfBf.f.f.f.f",
            ".f.fSfGfSfGf.f.fBf.f.fSfSf",
            ".f.fSf.f.fGf.f.fSf.f.fSf.f",
            ".f.fBf.f.fSf.f.fSfSfBfSf.f",
            "GfSfSfSfGfGfBfSfSf.fBfSf.f",
            ".f.f.fBf.f.f.f.fGfGf.fBf.f",
            ".f.f.fSf.fB8BcB4.fGf.fBf.f",
            ".f.f.fSf.fBa.fB5.fSf.fBf.f",
        },

        // 第 28 关（原版，难度 3）
        {
            ".f.f.f.f.f.f.f.f.f.fSaS5.f",
            ".f.f.f.f.f.fSc.f.f.fSf.f.f",
            ".f.f.f.f.fBcGfBc.fBfB5.f.f",
            ".f.f.f.fScGfGfGfScBfB5.f.f",
            ".f.f.fBcGfGfIfGfGfBfB5.f.f",
            ".f.fScGfGfIfIfIfGfGfB5.f.f",
            ".fBcGfGfIfIfIfIfIfGfGfBc.f",
            "ScGfGfIfIfIfIfIfIfIfGfGfSc",
            "GfGfIfIfIfIfIfIfIfIfIfGfGf",
            ".fGfIfIfIfIfIfIfIfIfIfGf.f",
            ".fGfIfIfIfIfIfIfIfIfIfGf.f",
            ".fGfIfIfIfB8BcB4IfIfIfGf.f",
            ".fGfIfIf.fBa.fB5.fIfIfGf.f",
        },

        // 第 29 关（原版，难度 3）
        {
            ".f.f.f.f.f.f.f.f.f.fBf.f.f",
            ".fBfWfWf.fSf.fBf.f.f.f.f.f",
            ".f.fWfWfBfGfGfGfWfWf.fSf.f",
            ".f.f.f.f.fGfGfGfWfWfBf.f.f",
            ".fSf.f.fWfWf.fGf.f.f.f.f.f",
            "GfGfBf.fWfWfSf.f.f.f.fBf.f",
            "GfGfGf.f.f.f.f.f.fSf.f.fSf",
            ".fBfWfWf.fBf.f.f.f.f.f.f.f",
            "Sf.fWfWfGfGfWfWfGfGf.fBf.f",
            ".f.f.f.fGf.fWfWfGfGfWfWf.f",
            ".f.f.fSfGf.f.f.fGfGfWfWf.f",
            ".f.fBf.fBfB8BcB4.f.f.f.f.f",
            "Bf.f.f.f.fBa.fB5.fBfSf.f.f",
        },

        // 第 30 关（原版，难度 2）
        {
            ".f.f.f.f.f.f.f.f.f.f.f.f.f",
            ".f.f.f.f.fBcBc.f.f.fSc.f.f",
            ".fScSc.fBcGfGfSc.fBcGfBc.f",
            "BcGfGfBcGfGfGfGfBcGfGfGfBc",
            "GfGfGfGfGfGfGfGfGfGfGfGfGf",
            "SfGfWfGfGfGfGfGfWfGfGfGfGf",
            "GfGfWfWfWfGfGfGfWfWfWfGfSf",
            "GfGfGfGfWfGfSfGfGfGfWfGfGf",
            "GfGfGfGfGfGfGfGfGfGfGfGfGf",
            "GfGfGfGfGfB3B3GfGfGfGfGfS3",
            "S3GfGfGfB3.f.fB3GfGfGfS3.f",
            ".fS3B3B3.fB8BcB4B3B3B3.f.f",
            ".f.f.f.f.fBa.fB5.f.f.f.f.f",
        },

        // 第 31 关（原版，难度 2）
        {
            ".f.f.fWf.f.f.f.fWf.f.f.f.f",
            "WfWf.fWf.fWfWfWfWf.fWfWfWf",
            "GfGfBf.f.fBf.f.fWf.fWfGfWf",
            "GfWfWfWfWf.fSf.f.fBfGfGfGf",
            "GfGf.fWf.f.fWf.fWfWfWfWfGf",
            "WfWf.fWf.fWfWf.f.fWf.f.f.f",
            ".f.fBfGfBf.fBfGf.fWf.f.fWf",
            ".fWfWfGfWfWfWfWf.fGfBf.fWf",
            "Bf.f.fBf.f.fWf.fGfGfWf.fWf",
            "WfWf.fWfWf.fWfBfWfWfWf.f.f",
            ".f.fBf.fGfGf.f.fGfWf.f.fWf",
            ".fWfWfWfGfB8BcB4.fWf.fWfWf",
            ".fWf.f.f.fBa.fB5.f.f.f.f.f",
        },

        // 第 32 关（原版，难度 3）
        {
            "IfIfIfIfIfIf.fIfIfIfIfIfIf",
            "IfIfIfIfIfIfIfIfIfIfIfIfIf",
            "IfIfIfBfIfIfIfIfIfBfIfIfIf",
            "IfBf.fBf.fBfIfBf.fBf.fBfIf",
            "IfB3B3Bf.f.f.f.f.fBfB3B3If",
            "IfIfIfBfBcBfSfBfBcBfIfIfIf",
            "SfIfIfIf.fS3.fS3.fIfIfIfSf",
            "IfIfIfIf.fBc.fBc.fIfIfIfIf",
            "IfIfIfIf.fBf.fBf.fIfIfIfIf",
            "IfIfIfBf.f.fBc.f.fBfIfIfIf",
            "IfBfIfBf.fS3S3S3.fBfIfBfIf",
            ".fBfBcBf.fB8BcB4.fBfBcBf.f",
            ".fB3.f.f.fBa.fB5.f.f.fB3.f",
        },

        // 第 33 关（原版，难度 3）
        {
            ".f.f.f.fSf.f.f.f.fSf.f.f.f",
            ".fSf.f.f.fSf.f.fSfGfGf.f.f",
            ".f.fSf.f.f.f.fSfGfScS5.f.f",
            ".f.f.fSf.fGfGfGfGfGf.fSa.f",
            ".fS5.f.fSfGfGfSfGf.f.fSf.f",
            ".fS3S5Gf.fSfGfGfSf.f.fSa.f",
            ".f.fGfGfGfGfGf.f.fSf.f.f.f",
            ".fScS5Gf.fSfGf.f.f.fSf.f.f",
            ".fGfGfGfSf.fSf.fSc.f.fSf.f",
            "GfGfGfSf.f.f.f.fSa.f.f.f.f",
            ".f.fSf.f.f.f.f.f.f.f.fSaSf",
            ".f.f.f.f.fB8BcB4.fScS5.f.f",
            "S5.fSc.f.fBa.fB5.f.f.f.f.f",
        },

        // 第 34 关（原版，难度 4）
        {
            ".f.f.f.fB5Ba.f.f.f.f.f.f.f",
            "B5B5B5Ba.fB5.f.fB5B5.f.f.f",
            "B5B5B5BfBf.f.f.fB5BfB5.f.f",
            "BaBa.fBfB5.f.fBaB5BfBf.f.f",
            ".fB5.fBfBaB5.fB5BfBfBf.f.f",
            ".fB5Ba.f.fBfB5BfBaBaBf.f.f",
            ".fB5.f.fBaBfBfB5.fB5Bf.f.f",
            ".fBa.f.fB5BfBfB5.fB5Bf.f.f",
            ".fBaB3B3.fBfBfBf.fB5B5B3Bf",
            ".fBa.f.fBaB5BfBaB5B5B5BaBa",
            ".f.fB5.fBfBaB5BfBf.f.fBa.f",
            ".f.fB5BaB5B8BcB4BfB5.fB5.f",
            ".f.fB5Ba.fBa.fB5.fBfBf.f.f",
        },

        // 第 35 关（原版，难度 2）
        {
            ".f.f.f.f.f.f.f.f.f.f.f.f.f",
            ".f.f.f.fBf.fBf.f.f.f.f.f.f",
            "Gf.f.fGfBfGfBfGf.f.fGf.f.f",
            "BfGfGfBfBfBfBfBfGfGfBfGf.f",
            "BfBfBfBfSfBfSfBfBfBfBfGf.f",
            "WfWfWfBfBfBfBfBfWfWfWfGf.f",
            "WfBfBfBfBfBfBfBfBfBfWfWfGf",
            "BfBfBfWfBfBfBfWfBfBfBfGfGf",
            "BfBfWfWfWfBfWfWfWfBfBfWfWf",
            "GfWfWfGfGfGfGfGfWfWfGfWfGf",
            ".fGfGf.f.f.f.f.fGfGf.fGf.f",
            ".f.f.f.f.fB8BcB4.f.f.f.f.f",
            ".f.f.f.f.fBa.fB5.f.f.f.f.f",
        },
    };

    /** 每关 20 辆敌人的构成，索引 0 是第 1 关。 */
    private static final EnemyType[][] COMPOSITIONS = {
        compose(18, 2, 0, 0),   // 第 1 关
        compose(14, 4, 0, 2),   // 第 2 关
        compose(14, 4, 0, 2),   // 第 3 关
        compose(2, 5, 10, 3),   // 第 4 关
        compose(8, 5, 5, 2),   // 第 5 关
        compose(9, 2, 7, 2),   // 第 6 关
        compose(10, 4, 6, 0),   // 第 7 关
        compose(7, 4, 7, 2),   // 第 8 关
        compose(0, 10, 7, 3),   // 第 9 关
        compose(12, 2, 4, 2),   // 第 10 关
        compose(0, 10, 4, 6),   // 第 11 关
        compose(0, 6, 8, 6),   // 第 12 关
        compose(0, 8, 8, 4),   // 第 13 关
        compose(0, 4, 10, 6),   // 第 14 关
        compose(2, 10, 0, 8),   // 第 15 关
        compose(16, 2, 0, 2),   // 第 16 关
        compose(8, 2, 0, 10),   // 第 17 关
        compose(2, 8, 6, 4),   // 第 18 关
        compose(4, 4, 4, 8),   // 第 19 关
        compose(2, 8, 2, 8),   // 第 20 关
        compose(6, 2, 8, 4),   // 第 21 关
        compose(6, 8, 2, 4),   // 第 22 关
        compose(0, 10, 4, 6),   // 第 23 关
        compose(10, 4, 4, 2),   // 第 24 关
        compose(0, 8, 2, 10),   // 第 25 关
        compose(4, 6, 4, 6),   // 第 26 关
        compose(2, 8, 2, 8),   // 第 27 关
        compose(15, 2, 2, 1),   // 第 28 关
        compose(0, 4, 10, 6),   // 第 29 关
        compose(4, 8, 4, 4),   // 第 30 关
        compose(0, 8, 6, 6),   // 第 31 关
        compose(6, 4, 2, 8),   // 第 32 关
        compose(0, 8, 4, 8),   // 第 33 关
        compose(0, 10, 4, 6),   // 第 34 关
        compose(0, 6, 4, 10),   // 第 35 关
    };

    private static EnemyType[] compose(int normal, int fast, int power, int armor) {
        int total = normal + fast + power + armor;
        if (total != Tuning.ENEMY_PER_STAGE) {
            throw new IllegalStateException(
                    "关卡构成总数必须是 " + Tuning.ENEMY_PER_STAGE + "，实际 " + total);
        }
        EnemyType[] q = new EnemyType[total];
        int i = 0;
        for (int k = 0; k < normal; k++) q[i++] = EnemyType.NORMAL;
        for (int k = 0; k < fast; k++) q[i++] = EnemyType.FAST;
        for (int k = 0; k < power; k++) q[i++] = EnemyType.POWER;
        for (int k = 0; k < armor; k++) q[i++] = EnemyType.ARMOR;
        return q;
    }

    public static int count() {
        return MAPS.length;
    }

    /** 取第 stage 关（1 起）的原始地图行，返回副本防止外部修改。 */
    public static String[] mapRows(int stage) {
        checkStage(stage);
        return MAPS[stage - 1].clone();
    }

    /**
     * 取第 stage 关的敌人队列（20 辆）。
     *
     * <p>数组顺序即出场顺序，但它不是原版 {@code bots} 的顺序：{@link #compose}
     * 按 NORMAL→FAST→POWER→ARMOR 归堆，只保证四种兵种的总数与原版一致。
     */
    public static EnemyType[] composition(int stage) {
        checkStage(stage);
        return COMPOSITIONS[stage - 1].clone();
    }

    private static void checkStage(int stage) {
        if (stage < 1 || stage > MAPS.length) {
            throw new IllegalArgumentException("关卡号越界: " + stage);
        }
    }

    /** 把第 stage 关（1 起）加载成地形网格。 */
    public static Grid load(int stage) {
        checkStage(stage);
        Grid g = new Grid();
        String[] rows = MAPS[stage - 1];
        for (int ty = 0; ty < Tuning.TILES; ty++) {
            String row = rows[ty];
            for (int tx = 0; tx < Tuning.TILES; tx++) {
                char type = row.charAt(tx * 2);
                int bits = hexBits(row.charAt(tx * 2 + 1));
                byte t = typeOf(type);
                if (t == TileType.BRICK || t == TileType.STEEL) {
                    // 一个 16px tile = 2×2 个 8px cell，按 4 bit 掩码逐格落位
                    if ((bits & 0b0001) != 0) g.set(tx * 2, ty * 2, t);
                    if ((bits & 0b0010) != 0) g.set(tx * 2 + 1, ty * 2, t);
                    if ((bits & 0b0100) != 0) g.set(tx * 2, ty * 2 + 1, t);
                    if ((bits & 0b1000) != 0) g.set(tx * 2 + 1, ty * 2 + 1, t);
                } else if (t != TileType.EMPTY) {
                    g.fillTile(tx, ty, t);
                }
            }
        }
        // 强制基地 2×2 大格完整（原版 35 关基地位置相同，数据里不重复记录）
        for (int ty = Grid.BASE_TY; ty < Grid.BASE_TY + Tuning.BASE_TILES; ty++) {
            for (int tx = Grid.BASE_TX; tx < Grid.BASE_TX + Tuning.BASE_TILES; tx++) {
                g.fillTile(tx, ty, TileType.BASE);
            }
        }
        return g;
    }

    private static byte typeOf(char c) {
        return switch (c) {
            case 'B' -> TileType.BRICK;
            case 'S' -> TileType.STEEL;
            case 'W' -> TileType.WATER;
            case 'G' -> TileType.GRASS;
            case 'I' -> TileType.ICE;
            default -> TileType.EMPTY;
        };
    }

    private static int hexBits(char c) {
        int v = Character.digit(c, 16);
        return v < 0 ? 0b1111 : v;
    }
}
