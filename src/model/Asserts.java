package model;

import java.util.ArrayList;
import java.util.List;

/**
 * 极简断言器。
 *
 * <p>不引入 JUnit：这个项目只需要"跑完、失败即非 0 退出"。
 * 自己写 40 行比拖一个依赖树更可控，也让 {@code run.sh} 不必解决
 * 离线依赖问题。
 */
public final class Asserts {

    private int passed = 0;
    private final List<String> failures = new ArrayList<>();
    private String currentGroup = "";

    public void group(String name) {
        currentGroup = name;
        System.out.println("\n[" + name + "]");
    }

    public void ok(String msg) {
        passed++;
        System.out.println("  ✓ " + msg);
    }

    public void fail(String msg, String detail) {
        String full = currentGroup + " / " + msg + (detail == null ? "" : "  → " + detail);
        failures.add(full);
        System.out.println("  ✗ " + msg + (detail == null ? "" : "  → " + detail));
    }

    public void eq(String msg, Object expected, Object actual) {
        if (java.util.Objects.equals(expected, actual)) {
            ok(msg);
        } else {
            fail(msg, "期望 " + expected + "，实际 " + actual);
        }
    }

    public void eqInt(String msg, int expected, int actual) {
        if (expected == actual) {
            ok(msg + " (=" + actual + ")");
        } else {
            fail(msg, "期望 " + expected + "，实际 " + actual);
        }
    }

    public void eqD(String msg, double expected, double actual) {
        if (Math.abs(expected - actual) < 1e-6) {
            ok(msg + " (=" + actual + ")");
        } else {
            fail(msg, "期望 " + expected + "，实际 " + actual);
        }
    }

    public void eqChar(String msg, char expected, char actual) {
        if (expected == actual) {
            ok(msg + " (='" + actual + "')");
        } else {
            fail(msg, "期望 '" + expected + "'，实际 '" + actual + "'");
        }
    }

    public void isNull(String msg, Object o) {
        if (o == null) ok(msg);
        else fail(msg, "期望 null，实际 " + o);
    }

    public void isNotNull(String msg, Object o) {
        if (o != null) ok(msg);
        else fail(msg, "期望非 null");
    }

    public void isTrue(String msg, boolean cond) {
        if (cond) ok(msg);
        else fail(msg, null);
    }

    public void isFalse(String msg, boolean cond) {
        if (!cond) ok(msg);
        else fail(msg, null);
    }

    public int passed() { return passed; }
    public List<String> failures() { return failures; }

    /** 输出汇总并返回进程退出码。 */
    public int report() {
        System.out.println();
        System.out.println("─".repeat(60));
        if (failures.isEmpty()) {
            System.out.println("全部通过：" + passed + " 项断言");
            return 0;
        }
        System.out.println("失败 " + failures.size() + " 项 / 通过 " + passed + " 项");
        for (String f : failures) System.out.println("  ✗ " + f);
        return 1;
    }
}
