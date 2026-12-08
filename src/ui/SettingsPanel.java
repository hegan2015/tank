package ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.util.Locale;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JSlider;
import javax.swing.SwingConstants;

import model.Settings;

/**
 * 设置对话框：命数、速度倍率、静音。
 *
 * <p><b>为什么即时生效、不做"取消"</b>：这三项都是手感参数，玩家调完就想
 * 立刻试。撤销语义在这里只会多一步操作，没有价值——所以控件一改就写回
 * {@link Settings} 并回调通知世界立即生效,关闭时才落盘。
 *
 * <p><b>为什么用 {@code Window} 而不是 {@code Frame} 做 owner</b>：
 * 正式运行时传的是 {@link TankGame} 的 JFrame，但自测/其他调用方可能只持有
 * 窗口引用，收紧到 Frame 会让调用方为了类型转换而多写代码。
 *
 * <p><b>调用方必须先暂停</b>：本对话框是模态的，只挡住 EDT 的输入，
 * 而坦克大战的逻辑跑在独立线程上（见 {@link GamePanel} 的主循环）。
 * 不暂停的话，玩家调设置的这几秒里敌人照样在走、照样会打死玩家。
 * 暂停由 {@link GamePanel} 在弹出前完成，本类不负责。
 */
public final class SettingsPanel extends JDialog {

    private final Settings settings;
    private final Runnable onChanged;

    /** 速度滑块用整数刻度表示倍率：50 = 0.50×，150 = 1.50×。 */
    private static final int SPEED_SCALE = 100;

    private final JSlider livesSlider;
    private final JSlider speedSlider;
    private final JCheckBox muteBox;
    private final JCheckBox retainStarBox;
    private final JCheckBox languageBox;
    private final JRadioButton onePlayerRadio;
    private final JRadioButton twoPlayerRadio;
    private final JLabel livesValue = new JLabel();
    private final JLabel speedValue = new JLabel();

    public SettingsPanel(Window owner, Settings settings, Runnable onChanged) {
        super(owner, "设置", ModalityType.APPLICATION_MODAL);
        this.settings = settings;
        this.onChanged = onChanged;

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.HUD_BG);
        root.setBorder(BorderFactory.createEmptyBorder(
                Theme.px(14), Theme.px(16), Theme.px(10), Theme.px(16)));
        setContentPane(root);

        JPanel form = new JPanel();
        form.setOpaque(false);
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));

        // ---- 玩法 ----
        form.add(sectionTitle("玩法"));

        JPanel playersRow = new JPanel(new FlowLayout(FlowLayout.LEFT, Theme.px(8), 0));
        playersRow.setOpaque(false);
        JLabel playersLabel = new JLabel("参战人数");
        playersLabel.setForeground(Theme.HUD_TEXT);
        playersLabel.setFont(Theme.plain());
        playersRow.add(playersLabel);

        onePlayerRadio = new JRadioButton("单人", !settings.twoPlayer());
        twoPlayerRadio = new JRadioButton("双人同屏", settings.twoPlayer());
        javax.swing.ButtonGroup pg = new javax.swing.ButtonGroup();
        pg.add(onePlayerRadio);
        pg.add(twoPlayerRadio);
        for (JRadioButton rb : new JRadioButton[]{onePlayerRadio, twoPlayerRadio}) {
            rb.setOpaque(false);
            rb.setForeground(Theme.HUD_TEXT);
            rb.setFont(Theme.plain());
            rb.setFocusPainted(false);
            playersRow.add(rb);
        }
        onePlayerRadio.addActionListener(e -> {
            settings.setPlayers(1);
            onChanged.run();
        });
        twoPlayerRadio.addActionListener(e -> {
            settings.setPlayers(2);
            onChanged.run();
        });
        form.add(playersRow);

        JLabel playersHint = new JLabel("玩家1 方向键+空格，玩家2 WASD+F（下次开局生效）");
        playersHint.setForeground(Theme.HUD_FAINT);
        playersHint.setFont(Theme.plain());
        playersHint.setBorder(BorderFactory.createEmptyBorder(0, Theme.px(2), Theme.px(4), 0));
        form.add(playersHint);

        livesSlider = new JSlider(Settings.LIVES_MIN, Settings.LIVES_MAX, settings.lives());
        livesSlider.setOpaque(false);
        livesSlider.setMajorTickSpacing(1);
        livesSlider.setPaintTicks(true);
        form.add(sliderRow("每关开局命数", "越高越宽容；F2/F3 也可在游戏中临时调整",
                livesSlider, livesValue));
        livesSlider.addChangeListener(e -> {
            settings.setLives(livesSlider.getValue());
            syncValues();
            onChanged.run();
        });

        speedSlider = new JSlider(
                (int) Math.round(Settings.SPEED_MIN * SPEED_SCALE),
                (int) Math.round(Settings.SPEED_MAX * SPEED_SCALE),
                (int) Math.round(settings.speedScale() * SPEED_SCALE));
        speedSlider.setOpaque(false);
        speedSlider.setMinorTickSpacing((int) Math.round(Settings.SPEED_STEP * SPEED_SCALE));
        speedSlider.setPaintTicks(true);
        form.add(sliderRow("速度倍率", "只改移动速度，不改规则；F5/F6 也可临时调整",
                speedSlider, speedValue));
        speedSlider.addChangeListener(e -> {
            settings.setSpeedScale(speedSlider.getValue() / (double) SPEED_SCALE);
            syncValues();
            onChanged.run();
        });

        // ---- 声音 ----
        form.add(Box.createVerticalStrut(Theme.px(10)));
        form.add(sectionTitle("声音"));

        muteBox = new JCheckBox("静音（游戏中按 M 亦可切换）", settings.muted());
        muteBox.setOpaque(false);
        muteBox.setForeground(Theme.HUD_TEXT);
        muteBox.setFont(Theme.plain());
        muteBox.setFocusPainted(false);
        muteBox.addActionListener(e -> {
            settings.setMuted(muteBox.isSelected());
            syncValues();
            onChanged.run();
        });
        form.add(muteBox);

        // 背景音乐开关已移除：原版 FC Battle City 无对局循环 BGM，
        // 保留一个勾了也没效果的勾选框只会误导玩家。
        // Settings.music 字段仍保留读取，仅为旧存档兼容。

        // ---- 规则 ----
        form.add(Box.createVerticalStrut(Theme.px(10)));
        form.add(sectionTitle("规则"));

        // 默认关闭 = 忠于原版：死亡即星级归零。打开后降到休闲难度。
        retainStarBox = new JCheckBox("死亡后保留星级（关闭 = 忠于原版）",
                settings.retainStar());
        retainStarBox.setOpaque(false);
        retainStarBox.setForeground(Theme.HUD_TEXT);
        retainStarBox.setFont(Theme.plain());
        retainStarBox.setFocusPainted(false);
        retainStarBox.addActionListener(e -> {
            settings.setRetainStar(retainStarBox.isSelected());
            onChanged.run();
        });
        form.add(retainStarBox);

        // ---- 界面 ----
        form.add(Box.createVerticalStrut(Theme.px(10)));
        form.add(sectionTitle("界面"));

        /*
         * 语言开关的存在理由：CHR 字模只有大写拉丁与数字（RomArt.hasGlyph），
         * 中文在图块通路下物理上画不出来，只能逐串回退矢量字体，于是同一屏
         * 会中英混排。勾掉中文 = 明确选「ROM 优先」，全部文案换成 ROM 原串。
         * 不新占游戏内快捷键：P/M/F1/F4 已用满，再加键会挤占对局操作。
         */
        languageBox = new JCheckBox("中文文案（取消 = 全英文，对齐 ROM 字模）",
                settings.languageEnabled());
        languageBox.setOpaque(false);
        languageBox.setForeground(Theme.HUD_TEXT);
        languageBox.setFont(Theme.plain());
        languageBox.setFocusPainted(false);
        languageBox.addActionListener(e -> {
            settings.setLanguageEnabled(languageBox.isSelected());
            onChanged.run();
        });
        form.add(languageBox);

        JLabel languageHint = new JLabel("取消后 HUD 与提示改用 ROM 原串，可整屏走 CHR 字模");
        languageHint.setForeground(Theme.HUD_FAINT);
        languageHint.setFont(Theme.plain());
        languageHint.setBorder(BorderFactory.createEmptyBorder(0, Theme.px(2), Theme.px(4), 0));
        form.add(languageHint);

        root.add(form, BorderLayout.CENTER);

        // ---- 底部按钮 ----
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, Theme.px(8), 0));
        buttons.setOpaque(false);

        JButton reset = new JButton("恢复默认");
        reset.setFont(Theme.plain());
        reset.addActionListener(e -> {
            settings.resetToDefaults();
            syncControlsFromSettings();
            onChanged.run();
        });

        JButton close = new JButton("关闭");
        close.setFont(Theme.bold());
        close.addActionListener(e -> {
            // 关闭即落盘：设置面板没有"取消"，改动一律保留
            settings.save();
            dispose();
        });

        buttons.add(reset);
        buttons.add(close);
        root.add(buttons, BorderLayout.SOUTH);

        // 回车/Esc 都当作"关闭并保存"，符合对话框的通常预期
        getRootPane().setDefaultButton(close);
        getRootPane().registerKeyboardAction(e -> close.doClick(),
                javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
                javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);

        syncValues();
        setResizable(false);
        pack();
        setMinimumSize(new Dimension(Theme.px(170), getHeight()));
        setLocationRelativeTo(owner != null ? owner : null);
    }

    /** 把当前设置值写回控件（用于"恢复默认"之后）。 */
    private void syncControlsFromSettings() {
        livesSlider.setValue(settings.lives());
        speedSlider.setValue((int) Math.round(settings.speedScale() * SPEED_SCALE));
        muteBox.setSelected(settings.muted());
        retainStarBox.setSelected(settings.retainStar());
        languageBox.setSelected(settings.languageEnabled());
        onePlayerRadio.setSelected(!settings.twoPlayer());
        twoPlayerRadio.setSelected(settings.twoPlayer());
        syncValues();
    }

    /** 刷新右侧数值标签。 */
    private void syncValues() {
        livesValue.setText(livesSlider.getValue() + " 命");
        speedValue.setText(String.format(Locale.ROOT, "%.2f×",
                speedSlider.getValue() / (double) SPEED_SCALE));
    }

    private JLabel sectionTitle(String text) {
        JLabel l = new JLabel(text);
        l.setFont(Theme.font(Theme.FONT_HEAD, true));
        l.setForeground(Theme.HUD_ACCENT);
        l.setBorder(BorderFactory.createEmptyBorder(0, 0, Theme.px(4), 0));
        return l;
    }

    /** 一行：左侧标题+数值，下方滑块，再下方辅助说明。 */
    private JPanel sliderRow(String title, String hint, JSlider slider, JLabel valueLabel) {
        JPanel row = new JPanel(new GridBagLayout());
        row.setOpaque(false);

        JLabel name = new JLabel(title);
        name.setFont(Theme.plain());
        name.setForeground(Theme.HUD_TEXT);

        valueLabel.setFont(Theme.bold());
        valueLabel.setForeground(Theme.HUD_ACCENT);
        valueLabel.setHorizontalAlignment(SwingConstants.RIGHT);

        JLabel help = new JLabel(hint);
        help.setFont(Theme.small());
        help.setForeground(Theme.HUD_DIM);

        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = 0;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.anchor = GridBagConstraints.WEST;
        row.add(name, gc);

        gc.gridx = 1;
        gc.weightx = 0;
        gc.fill = GridBagConstraints.NONE;
        row.add(valueLabel, gc);

        gc.gridx = 0;
        gc.gridy = 1;
        gc.gridwidth = 2;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(0, 0, 0, 0);
        row.add(slider, gc);

        gc.gridy = 2;
        gc.fill = GridBagConstraints.HORIZONTAL;
        row.add(help, gc);
        return row;
    }
}
