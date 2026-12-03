package audio;

/** 一次性核查：SoundPlayer 构造（含全部 10 个事件的原版音效渲染）耗时。 */
public class TmpTime {
    public static void main(String[] args) {
        long t0 = System.nanoTime();
        SoundPlayer p = new SoundPlayer(true);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        System.out.printf("SoundPlayer 构造 + 全部音效渲染: %d ms（可用=%s）%n", ms, p.isAvailable());
        // 二次访问走缓存，应当接近 0
        long t1 = System.nanoTime();
        SoundRom.forEvent(model.GameEvent.STAGE_CLEAR);
        System.out.printf("缓存命中: %.2f ms%n", (System.nanoTime() - t1) / 1e6);
        p.close();
    }
}
