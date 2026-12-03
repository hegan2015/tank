package model;

/**
 * 四种敌人。数值见 {@code docs/04-detailed-design.md} §1.4。
 *
 * <p>颜色序列不放在这里（那是渲染关心的事），但 {@link #armorColorStage(int)}
 * 提供的"HP → 颜色档位"是规则的一部分（需求 A7 要断言分档），所以留在模型层。
 */
public enum EnemyType {

    /** 普通：慢速、单发、1 血。30 px/s — 原版每 2 帧走 1px（bc.asm:4728-4736）。 */
    NORMAL(30.0, 260.0, 1, 100),
    /** 快速：速度翻倍、1 血。60 px/s — 原版该类型绕过隔帧门控，每帧 1px。 */
    FAST(60.0, 260.0, 1, 200),
    /** 快炮：子弹快、1 血。速度同普通：原版只有 $A0 类型加速，快炮走隔帧门控。 */
    POWER(30.0, 380.0, 1, 300),
    /** 装甲：4 血，每中一弹降一档颜色。速度同普通，原版装甲不减速。 */
    ARMOR(30.0, 260.0, 4, 400);

    public final double speed;
    public final double bulletSpeed;
    public final int hp;
    public final int score;

    EnemyType(double speed, double bulletSpeed, int hp, int score) {
        this.speed = speed;
        this.bulletSpeed = bulletSpeed;
        this.hp = hp;
        this.score = score;
    }

    /**
     * 装甲坦的颜色档位：hp=4→0(紫)，3→1(蓝)，2→2(绿)，1→3(白)。
     * 非装甲坦恒为 0。
     *
     * @param hp 剩余血量，必须 ≥1
     */
    public int armorColorStage(int hp) {
        if (this != ARMOR) return 0;
        int max = this.hp;
        int stage = max - hp;
        return Math.max(0, Math.min(max - 1, stage));
    }
}
