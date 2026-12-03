package model;

/**
 * 计分与最高分。
 *
 * <p>最高分落盘采用「写临时文件 + 原子替换」：直接覆写原文件时若进程被杀，
 * 会留下一个半截文件，下次启动读到垃圾值甚至抛异常。原子替换保证要么是旧值、
 * 要么是新值，不存在中间态。
 *
 * <p>读取失败一律回退 0，不弹窗不崩溃（需求 A14）。
 */
public final class Scoring {

    private int score;
    private int highScore;
    /** 已发放过的「2 万分奖命」次数，用于跨阈值判断。 */
    private int extraLivesGranted;
    private final java.nio.file.Path highScoreFile;

    public Scoring(java.nio.file.Path highScoreFile) {
        this.highScoreFile = highScoreFile;
        this.highScore = load();
    }

    public int score() { return score; }
    public int highScore() { return highScore; }

    public void add(int points) {
        score += points;
    }

    /** 本关通关奖励：1000 × 关卡序号。 */
    public void addStageClear(int stage) {
        score += Tuning.STAGE_CLEAR_SCORE_UNIT * stage;
    }

    /**
     * 返回本次应发放的奖命数（每 {@link Tuning#EXTRA_LIFE_SCORE} 分一条）。
     *
     * <p>内部按「已发放次数」记账，因此重复调用不会重复发；一次跨越多个阈值
     * （例如整关 20000 分一次结算）会一次性返回多条。
     */
    public int claimExtraLives() {
        int earned = score / Tuning.EXTRA_LIFE_SCORE;
        int grant = Math.max(0, earned - extraLivesGranted);
        extraLivesGranted += grant;
        return grant;
    }

    /** 把当前分数提交为最高分并落盘。返回是否刷新了记录。 */
    public boolean commitHighScore() {
        if (score <= highScore) return false;
        highScore = score;
        save();
        return true;
    }

    public void reset() {
        score = 0;
        extraLivesGranted = 0;
    }

    // ---------------------------------------------------------------- 落盘

    private int load() {
        if (highScoreFile == null || !java.nio.file.Files.exists(highScoreFile)) return 0;
        try {
            String s = java.nio.file.Files.readString(highScoreFile).trim();
            int v = Integer.parseInt(s);
            return Math.max(0, v);
        } catch (Exception e) {
            // 文件损坏、无权限、编码异常：一律当作 0，下次写入会覆盖成合法值
            return 0;
        }
    }

    private void save() {
        if (highScoreFile == null) return;
        try {
            java.nio.file.Path dir = highScoreFile.toAbsolutePath().getParent();
            if (dir != null) java.nio.file.Files.createDirectories(dir);

            java.nio.file.Path tmp = java.nio.file.Files.createTempFile(
                    dir, ".highscore", ".tmp");
            java.nio.file.Files.writeString(tmp, Integer.toString(highScore));
            try {
                java.nio.file.Files.move(tmp, highScoreFile,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                // 某些文件系统（如部分网络盘）不支持原子移动，退化为普通替换
                java.nio.file.Files.move(tmp, highScoreFile,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            // 落盘失败不影响本局游戏；最高分只在内存中生效
            System.err.println("警告: 最高分保存失败 (" + e.getMessage() + ")");
        }
    }
}
