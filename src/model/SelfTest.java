package model;

/**
 * 内核自测入口。<b>不依赖任何 GUI 类</b>，可在无头环境直接跑。
 *
 * <p>用法：{@code java -cp out model.SelfTest}，退出码 0 表示全部通过。
 * 每个 {@code Test*} 类负责一组规则，失败信息带分组名，便于定位。
 */
public final class SelfTest {

    public static void main(String[] args) {
        System.out.println("═".repeat(60));
        System.out.println("坦克大战 · 内核自测");
        System.out.println("═".repeat(60));

        Asserts a = new Asserts();

        TestBasics.run(a);
        TestCollision.run(a);
        TestStage.run(a);
        TestWorld.run(a);

        int code = a.report();
        if (code != 0) {
            System.exit(code);
        }
    }
}
