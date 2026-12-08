package ui;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.InputMap;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

import audio.SoundPlayer;
import model.Dir;
import model.GameEvent;
import model.GameState;
import model.Input;
import model.Tuning;
import model.World;

/**
 * 画布 + 主循环 + 键盘绑定。
 *
 * <p>三件事必须分开说清楚，否则后面维护的人会踩坑：
 *
 * <p><b>1. 固定步长。</b>逻辑永远按 {@link Tuning#STEP} 推进，渲染频率跟着屏幕走。
 * 这样在 120Hz/60Hz/掉帧的机器上手感一致，也让自测可复现——
 * 相同帧数必然得到相同世界状态。
 *
 * <p><b>2. 方向栈。</b>同时按两个方向键时取最后按下的（原版行为）。用栈而不是
 * 布尔位，是因为"松开后回落到上一个仍按住的方向"用位运算写会绕晕。
 *
 * <p><b>3. 边沿事件不能丢。</b>暂停/确认这类按键是"按下瞬间生效"，
 * 但一帧内可能多次按下。用待处理标志累积，逻辑帧消费后清空，
 * 保证不会因为渲染帧与逻辑帧错位而吞掉按键。
 */
public final class GamePanel extends JPanel {

    /**
     * 按键诊断日志开关（{@code -Dtank.debugkeys=true}）。
     *
     * <p>它在时把每次按下/松开和实际开火打到 stdout，用真实按键取证，
     */
    private static final boolean DEBUG_KEYS = Boolean.getBoolean("tank.debugkeys");

    private final World world;
    private final Renderer renderer = new Renderer();
    private final SoundPlayer sound;

    /**
     * 世界状态锁：把「逻辑步进」与「绘制」互斥。
     *
     * <p>没有它会在启动瞬间崩 —— 循环线程调 {@code world.step()} 增删
     * {@code tanks/bullets/effects} 列表，而 EDT 的 {@code paintComponent}
     * 正遍历同一份列表，抛 {@code ConcurrentModificationException}。
     * 单线程的 UI 自测永远发现不了这个竞态，只有真跑起来才暴露。
     */
    private final Object worldLock = new Object();

    /**
     * 每个玩家一套「方向栈」：同时按两个方向时取最后按下的（原版手感）。
     *
     * <p>必须按玩家分开：双人时玩家1 按住上、玩家2 按住右，共用一个栈会让
     * 玩家1 的坦克跟着玩家2 的方向走。
     */
    private final Deque<Dir>[] dirStacks;
    /** 每个玩家的开火键是否按住。按住即连发（射速由 Tuning.PLAYER_FIRE_CD 限）。 */
    private final boolean[] fireHeld;

    /**
     * 每个按键按下瞬间归给了哪个玩家（keyCode → 玩家索引）。
     *
     * <p>为什么需要它：方向键/开火键的归属<b>随人数切换而变</b>（单人时方向键归 P1，
     * 双人时归 P2）。若按住某个键的过程中在设置里改了人数，松开时用「当前归属」
     * 去清理就会清错玩家——旧玩家的栈里永远留着那个方向，坦克会自己一直走。
     * 所以按下时记账，松开时按<b>按下当时</b>的归属清理。
     */
    private final Map<Integer, Integer> keyOwner = new HashMap<>();

    /** 复用的每帧输入对象，避免每帧分配。 */
    private final Input[] frameInputs;

    /** 待逻辑帧消费的边沿事件。 */
    private boolean pendingPause;
    private boolean pendingConfirm;
    private boolean pendingMute;
    private boolean pendingDebug;
    /**
     * 标题菜单的方向边沿（上=单人，下=双人）。
     *
     * <p>与 {@code pendingPause} 同一套「按下置位、消费后清零」的做法，但必须
     * 先判 {@code held}：Swing 的 InputMap 在按键自动重复时会反复触发动作，
     * 不过滤的话长按一次光标就会来回跳。
     */
    private boolean pendingUp;
    private boolean pendingDown;

    /** 设置对话框是否已打开，挡住模态期间的重入（F4 连击）。 */
    private boolean settingsOpen;

    /**
     * 真正把设置对话框弹出来的动作。
     *
     * <p>抽成字段是为了自测能替换掉：{@code JDialog} 在
     * {@code java.awt.headless=true} 下构造即抛 {@code HeadlessException}，
     * 那样「打开时暂停 / 关闭后恢复」这段最容易写错的时序就一条都测不到。
     * 生产路径不受影响，默认实现就是建面板并模态显示。
     */
    interface DialogOpener { void open(Window owner, Runnable onChanged); }

    /**
     * 默认实现是建面板并模态显示；在构造器里赋值，因为要用到 {@code world}
     * 字段（字段初始化器阶段它还没赋值，编译器会报"可能尚未初始化"）。
     */
    private DialogOpener dialogOpener;

    /** 待应用的运行时设置调整（按键累积，逻辑帧统一消费）。 */
    private int pendingLivesDelta;
    private int pendingSpeedDelta;

    private boolean showDebug;
    private volatile boolean running = true;
    private Thread loop;

    /** 累计未消费的时间（秒）。 */
    private double accumulator;
    private long lastNanos = System.nanoTime();

    public GamePanel(World world, SoundPlayer sound) {
        this.world = world;
        this.sound = sound;
        // 键位与输入缓冲按人数上限预分配，运行中切人数不必重建绑定。
        int n = Tuning.MAX_PLAYERS;
        @SuppressWarnings("unchecked")
        Deque<Dir>[] stacks = new ArrayDeque[n];
        for (int i = 0; i < n; i++) stacks[i] = new ArrayDeque<>();
        this.dirStacks = stacks;
        this.fireHeld = new boolean[n];
        this.frameInputs = new Input[n];
        for (int i = 0; i < n; i++) frameInputs[i] = new Input();
        // 默认弹窗实现依赖 world，只能在构造器里装
        this.dialogOpener = (owner, onChanged) -> {
            SettingsPanel dialog = new SettingsPanel(owner, world.settings(), onChanged);
            dialog.setVisible(true);
        };

        setPreferredSize(renderer.preferredSize());
        setMinimumSize(renderer.preferredSize());
        setBackground(Theme.BG);
        setFocusable(true);
        setDoubleBuffered(true);

        installKeyBindings();
    }

    // ================================================================ 键盘

    /**
     * 用 InputMap/ActionMap 绑定而不是 KeyListener。
     *
     * <p>KeyListener 在面板失去焦点时会静默失效，玩家会以为游戏卡死；
     * 绑定到 WHEN_IN_FOCUSED_WINDOW 后只要窗口在前台就能收到。
     *
     * <p><b>键位分工</b>（左右手对应屏幕左右）：
     * <ul>
     *   <li>单人：方向键移动，空格/J 开火（WASD 仍作别名，保历史手感）；</li>
     *   <li>双人：屏幕<b>左</b>边的玩家1 用 WASD + F，
     *       屏幕<b>右</b>边的玩家2 用方向键 + 空格/J。</li>
     * </ul>
     *
     * <p>归属随人数变，是因为玩家1 出生在战场左侧、玩家2 在右侧
     * （{@code PLAYER_SPAWN_TX}/{@code PLAYER2_SPAWN_TX}），而键盘上 WASD 在左、
     * 方向键在右——两组键各管自己那半边，两人就不会抢同一组键。
     * 具体归属见 {@link #arrowPlayer()} / {@link #wasdPlayer()}。
     */
    private void installKeyBindings() {
        InputMap im = getInputMap(WHEN_IN_FOCUSED_WINDOW);
        ActionMap am = getActionMap();

        // 方向键：单人归 P1，双人归屏幕右侧的 P2
        bind(im, am, "UP", KeyEvent.VK_UP, () -> {
            if (!held(arrowPlayer(), Dir.UP)) pendingUp = true;
            pressOwned(KeyEvent.VK_UP, arrowPlayer(), Dir.UP);
        });
        bind(im, am, "DOWN", KeyEvent.VK_DOWN, () -> {
            if (!held(arrowPlayer(), Dir.DOWN)) pendingDown = true;
            pressOwned(KeyEvent.VK_DOWN, arrowPlayer(), Dir.DOWN);
        });
        bind(im, am, "LEFT", KeyEvent.VK_LEFT,
                () -> pressOwned(KeyEvent.VK_LEFT, arrowPlayer(), Dir.LEFT));
        bind(im, am, "RIGHT", KeyEvent.VK_RIGHT,
                () -> pressOwned(KeyEvent.VK_RIGHT, arrowPlayer(), Dir.RIGHT));

        // W/S/A/D：恒归屏幕左侧的 P1（单人时同时是方向键别名）
        bind(im, am, "W", KeyEvent.VK_W,
                () -> pressOwned(KeyEvent.VK_W, wasdPlayer(), Dir.UP));
        bind(im, am, "S", KeyEvent.VK_S,
                () -> pressOwned(KeyEvent.VK_S, wasdPlayer(), Dir.DOWN));
        bind(im, am, "A", KeyEvent.VK_A,
                () -> pressOwned(KeyEvent.VK_A, wasdPlayer(), Dir.LEFT));
        bind(im, am, "D", KeyEvent.VK_D,
                () -> pressOwned(KeyEvent.VK_D, wasdPlayer(), Dir.RIGHT));

        release(im, am, "relUP", KeyEvent.VK_UP,
                () -> releaseOwned(KeyEvent.VK_UP, arrowPlayer(), Dir.UP));
        release(im, am, "relDOWN", KeyEvent.VK_DOWN,
                () -> releaseOwned(KeyEvent.VK_DOWN, arrowPlayer(), Dir.DOWN));
        release(im, am, "relLEFT", KeyEvent.VK_LEFT,
                () -> releaseOwned(KeyEvent.VK_LEFT, arrowPlayer(), Dir.LEFT));
        release(im, am, "relRIGHT", KeyEvent.VK_RIGHT,
                () -> releaseOwned(KeyEvent.VK_RIGHT, arrowPlayer(), Dir.RIGHT));
        release(im, am, "relW", KeyEvent.VK_W,
                () -> releaseOwned(KeyEvent.VK_W, wasdPlayer(), Dir.UP));
        release(im, am, "relS", KeyEvent.VK_S,
                () -> releaseOwned(KeyEvent.VK_S, wasdPlayer(), Dir.DOWN));
        release(im, am, "relA", KeyEvent.VK_A,
                () -> releaseOwned(KeyEvent.VK_A, wasdPlayer(), Dir.LEFT));
        release(im, am, "relD", KeyEvent.VK_D,
                () -> releaseOwned(KeyEvent.VK_D, wasdPlayer(), Dir.RIGHT));

        // 开火：空格/J 跟随方向键那组（单人 P1、双人 P2）
        bind(im, am, "FIRE", KeyEvent.VK_SPACE,
                () -> pressFire(KeyEvent.VK_SPACE, arrowPlayer()));
        release(im, am, "relFIRE", KeyEvent.VK_SPACE,
                () -> releaseFire(KeyEvent.VK_SPACE, arrowPlayer()));
        bind(im, am, "FIRE2", KeyEvent.VK_J,
                () -> pressFire(KeyEvent.VK_J, arrowPlayer()));
        release(im, am, "relFIRE2", KeyEvent.VK_J,
                () -> releaseFire(KeyEvent.VK_J, arrowPlayer()));
        // F 紧邻 WASD，属左手组，跟随 WASD 归属（恒为 P1）
        bind(im, am, "FIRE_WASD", KeyEvent.VK_F,
                () -> pressFire(KeyEvent.VK_F, wasdPlayer()));
        release(im, am, "relFIRE_WASD", KeyEvent.VK_F,
                () -> releaseFire(KeyEvent.VK_F, wasdPlayer()));

        bind(im, am, "PAUSE", KeyEvent.VK_P, () -> pendingPause = true);
        bind(im, am, "ENTER", KeyEvent.VK_ENTER, () -> pendingConfirm = true);
        bind(im, am, "MUTE", KeyEvent.VK_M, () -> pendingMute = true);
        bind(im, am, "DEBUG", KeyEvent.VK_F1, () -> pendingDebug = true);

        // F4 打开设置：用 F4 而不是 ESC/S，避免和退出、移动冲突。
        bind(im, am, "SETTINGS", KeyEvent.VK_F4, this::openSettings);

        // 运行时热调参：F2/F3 改命数，F5/F6 改速度。
        // 选功能键而不是数字键，避免和"暂停/静音"这类常用键冲突。
        bind(im, am, "LIVES_DOWN", KeyEvent.VK_F2, () -> pendingLivesDelta -= 1);
        bind(im, am, "LIVES_UP", KeyEvent.VK_F3, () -> pendingLivesDelta += 1);
        bind(im, am, "SPEED_DOWN", KeyEvent.VK_F5, () -> pendingSpeedDelta -= 1);
        bind(im, am, "SPEED_UP", KeyEvent.VK_F6, () -> pendingSpeedDelta += 1);

        // ESC 退出由窗口层处理，这里不拦
        addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {
                    System.exit(0);
                }
            }
        });
    }

    private void bind(InputMap im, ActionMap am, String name, int key, Runnable action) {
        im.put(KeyStroke.getKeyStroke(key, 0, false), name);
        am.put(name, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { action.run(); }
        });
    }

    private void release(InputMap im, ActionMap am, String name, int key, Runnable action) {
        im.put(KeyStroke.getKeyStroke(key, 0, true), name);
        am.put(name, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { action.run(); }
        });
    }

    /**
     * 方向键 + 空格/J 这组键当前归谁：单人归 P1，双人归屏幕<b>右</b>侧的 P2。
     *
     * <p>用 {@code settings.twoPlayer()} 而不是 {@code world.playerCount()}：
     * 后者在 TITLE 画面也是 1，但玩家刚在设置里改成双人准备开局，
     * 此时按键就该立刻按双人分工，否则开局第一下会按错人。
     */
    private int arrowPlayer() {
        return world.settings().twoPlayer() ? 1 : 0;
    }

    /**
     * WASD + F 这组键当前归谁：恒为屏幕<b>左</b>侧的 P1。
     *
     * <p>单人时它与方向键同为 P1（保留「单手 WASD 也能玩」的老习惯），
     * 双人时正好让左手管左半边。
     */
    private int wasdPlayer() {
        return 0;
    }

    /**
     * 按下方向键：记账「这个键归了谁」，再压栈。
     *
     * <p>记账是给松开时用的——按住期间切人数会让归属变化，见 {@link #keyOwner}。
     */
    private void pressOwned(int keyCode, int player, Dir d) {
        keyOwner.put(keyCode, player);
        pressDir(player, d);
    }

    /** 松开方向键：按<b>按下当时</b>的归属清理，没有记录就退回当前归属。 */
    private void releaseOwned(int keyCode, int fallbackPlayer, Dir d) {
        Integer owner = keyOwner.remove(keyCode);
        releaseDir(owner != null ? owner : fallbackPlayer, d);
    }

    private void pressFire(int keyCode, int player) {
        keyOwner.put(keyCode, player);
        if (DEBUG_KEYS) {
            System.out.printf("  [key] %6d ms  PRESS  k=%d p=%d  held=%b%n",
                    System.currentTimeMillis() % 100000, keyCode, player, fireHeld[player]);
        }
        fireHeld[player] = true;
    }

    /**
     * 松开开火键：立即停火。
     *
     * <p>不再做松手去抖 —— 现在 model 层是「按住即连发、由 PLAYER_FIRE_CD 限速」，
     * 按键自动重复插入的假 KEY_RELEASED 只会在两次尝试之间留一帧空档，
     * 冷却本来就没到，不影响射速。反倒是去抖会让松手后多打 0.15s，很粘手。
     *
     * <p>三个开火键（空格/J/F）可能同归一人，只有一个键抬起时不能停火。
     */
    private void releaseFire(int keyCode, int fallbackPlayer) {
        Integer owner = keyOwner.remove(keyCode);
        int p = owner != null ? owner : fallbackPlayer;
        if (anyFireKeyHeld(p)) return;
        if (DEBUG_KEYS) {
            System.out.printf("  [key] %6d ms  RELEASE k=%d p=%d  停火%n",
                    System.currentTimeMillis() % 100000, keyCode, p);
        }
        fireHeld[p] = false;
    }

    /** 该玩家当前是否还有任意一个开火键映射在自己名下（键位仍按住）。 */
    private boolean anyFireKeyHeld(int player) {
        for (Map.Entry<Integer, Integer> e : keyOwner.entrySet()) {
            if (e.getValue() != player) continue;
            int k = e.getKey();
            if (k == KeyEvent.VK_SPACE || k == KeyEvent.VK_J || k == KeyEvent.VK_F) return true;
        }
        return false;
    }

    /**
     * 清空全部按键残留状态。
     *
     * <p>切人数时调用：按下时归 P1 的键，若在切换后仍被按住，其「松开」事件
     * 按新归属会清到别的玩家身上，旧玩家的栈就永远留着那个方向。
     * 与其逐个推断，不如在归属规则变化的瞬间整体归零。
     */
    private void clearAllInput() {
        for (Deque<Dir> stack : dirStacks) stack.clear();
        Arrays.fill(fireHeld, false);
        keyOwner.clear();
    }

    private void pressDir(int player, Dir d) {
        Deque<Dir> stack = dirStacks[player];
        stack.remove(d);
        stack.push(d);
    }

    private void releaseDir(int player, Dir d) {
        dirStacks[player].remove(d);
    }

    // ================================================================ 主循环

    public void start() {
        running = true;
        lastNanos = System.nanoTime();
        loop = new Thread(this::loopBody, "game-loop");
        loop.setDaemon(true);
        loop.start();
    }

    public void stop() {
        running = false;
        if (loop != null) loop.interrupt();
    }

    private void loopBody() {
        // 最多追 5 帧，防止从休眠恢复时一次补太多帧卡死
        final int maxCatchUp = 5;
        while (running) {
            long now = System.nanoTime();
            double elapsed = (now - lastNanos) / 1_000_000_000.0;
            lastNanos = now;

            // 单次超过 0.25s 视为系统卡顿/休眠，直接丢弃，避免雪崩
            if (elapsed > 0.25) elapsed = 0.25;
            accumulator += elapsed;

            int steps = 0;
            while (accumulator >= Tuning.STEP && steps < maxCatchUp) {
                stepOnce();
                accumulator -= Tuning.STEP;
                steps++;
            }
            if (steps == maxCatchUp) accumulator = 0;

            SwingUtilities.invokeLater(this::repaint);

            try {
                Thread.sleep(4);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /** 推进一个逻辑帧。包级可见，便于 UiSelfTest 直接驱动。 */
    void stepOnce() {
        java.util.List<GameEvent> events;
        boolean toggleMute;
        synchronized (worldLock) {
            // 每帧现算：单人时玩家2 不参战，其输入无人消费（World 只遍历实际玩家）。
            for (int i = 0; i < frameInputs.length; i++) {
                frameInputs[i].dir = dirStacks[i].peek();
                frameInputs[i].fire = fireHeld[i];
            }
            // 边沿键只在玩家1 的输入上挂：它们是全局键（暂停/确认/静音/调试），
            // 若两人都挂会在 World 里被消费两次，一次按键触发两次暂停。
            frameInputs[0].pausePressed = pendingPause;
            frameInputs[0].confirmPressed = pendingConfirm;
            frameInputs[0].mutePressed = pendingMute;
            frameInputs[0].debugPressed = pendingDebug;
            frameInputs[0].upPressed = pendingUp;
            frameInputs[0].downPressed = pendingDown;

            pendingPause = false;
            pendingConfirm = false;
            pendingMute = false;
            pendingDebug = false;
            pendingUp = false;
            pendingDown = false;

            // 热调参在 world.step 之前应用，让调整当帧就生效。
            if (pendingLivesDelta != 0) {
                world.setLivesNow(world.settings().lives() + pendingLivesDelta);
                pendingLivesDelta = 0;
            }
            if (pendingSpeedDelta != 0) {
                world.settings().nudgeSpeed(pendingSpeedDelta);
                world.reapplySpeedScale();
                pendingSpeedDelta = 0;
            }

            world.step(frameInputs);
            toggleMute = frameInputs[0].mutePressed;
            events = world.drainEvents();
        }

        // 音效在锁外播放：音频 IO 不应阻塞 EDT 的绘制
        if (toggleMute && sound != null) sound.toggleMuted();
        if (sound != null) {
            for (GameEvent e : events) sound.play(e);
        }
        if (DEBUG_KEYS) {
            for (GameEvent e : events) {
                if (e == GameEvent.FIRE) {
                    System.out.printf("  [key] %6d ms  ===> World 实际开火（FIRE 事件）%n",
                            System.currentTimeMillis() % 100000);
                }
            }
        }
    }

    // ================================================================ 设置

    /**
     * 打开设置对话框（F4）。
     *
     * <p>三条时序约定，缺一条都会出问题：
     *
     * <p><b>1. 先暂停再弹窗。</b>对话框是模态的，只挡 EDT 的输入；
     * 逻辑跑在 {@code game-loop} 线程上，不暂停就是让玩家蒙着眼挨打。
     *
     * <p><b>2. 只在真的从 PLAYING 切过去时才恢复。</b>用
     * {@link World#pauseIfPlaying()} 的返回值记住这件事：若打开时本来就是
     * TITLE / GAME_OVER，关闭后不能强行变成 PLAYING。
     *
     * <p><b>3. 期间不再重复打开。</b>模态对话框会阻塞当前调用，但按键绑定
     * 在对话框的 window 里仍可能触发，加个标志挡住二次进入。
     */
    private void openSettings() {
        if (settingsOpen) return;

        Window owner = SwingUtilities.getWindowAncestor(this);
        boolean paused;
        synchronized (worldLock) {
            paused = world.pauseIfPlaying();
        }

        settingsOpen = true;
        try {
            dialogOpener.open(owner, this::applySettings);
        } finally {
            settingsOpen = false;
            if (paused) {
                synchronized (worldLock) {
                    world.resumeIfPaused();
                }
            }
            // 焦点回到画布，否则关闭后方向键要再点一下才生效
            requestFocusInWindow();
        }
    }

    /**
     * 设置面板改动后的即时生效回调。
     *
     * <p>速度必须 {@code reapplySpeedScale()}：已在场的坦克是各自持有速度值的，
     * 只改 {@link model.Settings} 会让「新出的敌人快、老的敌人慢」。
     */
    private void applySettings() {
        synchronized (worldLock) {
            world.reapplySpeedScale();
            // 单人/双人切换会改变方向键的归属（见 arrowPlayer()），
            // 残留的按住状态必须清掉，否则坦克会沿着旧方向一直走。
            clearAllInput();
        }
        if (sound != null) sound.setMuted(world.settings().muted());
    }

    /** 供 UiSelfTest 检查（无头环境不弹窗，只验证标志位语义）。 */
    boolean settingsOpen() { return settingsOpen; }

    /**
     * 供 UiSelfTest 取证：某玩家当前是否按住方向 {@code d}。
     *
     * <p>键位归属（单人/双人不同）从外部看不出来，只能把方向栈开个只读口子，
     * 让测试能断言「按方向键到底动了谁」。
     */
    boolean held(int player, Dir d) { return dirStacks[player].contains(d); }

    /** 供 UiSelfTest 取证：某玩家开火键是否按住。 */
    boolean firing(int player) { return fireHeld[player]; }

    /** 供 UiSelfTest 替换弹窗动作，从而在无头环境验证暂停时序。 */
    void setDialogOpener(DialogOpener opener) { this.dialogOpener = opener; }

    /** 供 UiSelfTest 直接触发 F4 对应的动作（绕过 InputMap 的按键合成）。 */
    void triggerSettings() { openSettings(); }

    /** 供 UiSelfTest 注入输入并推进一帧。 */
    void injectInput(Dir dir, boolean fire, boolean pause, boolean confirm) {
        injectInput(0, dir, fire, pause, confirm);
    }

    /**
     * 指定玩家注入输入（双人自测用）。
     *
     * <p>{@code dir} 为 null 表示「该玩家本帧不按方向」，因此要清掉他的方向栈：
     * 注入的是<b>本帧完整快照</b>。若只压栈不清栈，玩家会沿原方向一直走，
     * 测试就无法区分「被另一个玩家的输入带走」和「自己没松手」。
     */
    void injectInput(int player, Dir dir, boolean fire, boolean pause, boolean confirm) {
        if (player == 0) {
            pendingPause |= pause;
            pendingConfirm |= confirm;
        }
        if (dir == null) dirStacks[player].clear();
        else pressDir(player, dir);
        fireHeld[player] = fire;
    }

    /** 供 UiSelfTest 检查渲染尺寸。 */
    Dimension fieldSize() { return renderer.fieldSize(); }

    // ================================================================ 绘制

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        try {
            // 面板尺寸锁定为首选尺寸（窗口不可缩放），因此直接 1:1 绘制。
            // 不做缩放就没有黑边、没有半像素采样，像素级断言才稳定可复现。
            g.setColor(Theme.BG);
            g.fillRect(0, 0, getWidth(), getHeight());

            synchronized (worldLock) {
                renderer.paint(g, world, showDebug);
            }
        } finally {
            g.dispose();
        }
    }

    /** 无头渲染一帧到图像，供 UiSelfTest 断言。 */
    BufferedImage renderToImage() {
        BufferedImage img = new BufferedImage(
                renderer.preferredSize().width, renderer.preferredSize().height,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setColor(Theme.BG);
            g.fillRect(0, 0, img.getWidth(), img.getHeight());
            synchronized (worldLock) {
                renderer.paint(g, world, showDebug);
            }
        } finally {
            g.dispose();
        }
        return img;
    }

    /** 供 UiSelfTest 使用。 */
    World world() { return world; }
    Renderer renderer() { return renderer; }
    boolean showDebug() { return showDebug; }

    void setShowDebug(boolean v) { showDebug = v; }
}
