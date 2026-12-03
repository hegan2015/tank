package audio;

import java.io.File;

import model.GameEvent;

/**
 * 只读探针：量化「原始素材 → 实际播放波形」的损失。
 *
 * <p>为什么需要它：UiSelfTest 只断言「裁剪后 ≤ 上限、可闻、不削波」，
 * 但回答不了「砍掉了多少、砍在哪」。这里把解码后的原始长度、前导静音、
 * 裁剪后长度、保留比例并排列出来，供评估听感差距用。不参与正式构建。
 */
public final class AudioProbe {

    public static void main(String[] args) {
        System.out.printf("%-15s %8s %8s %9s %9s %7s %8s%n",
                "事件", "原时长", "前导静音", "裁剪后", "保留比", "峰值", "原始率");
        System.out.println("-".repeat(72));

        double sumRaw = 0, sumCut = 0;
        for (GameEvent e : GameEvent.values()) {
            File f = AudioLoader.sfxFile(e);
            AudioLoader.Pcm raw = (f != null && f.isFile()) ? AudioLoader.decode(f) : null;
            if (raw == null) {
                System.out.printf("%-15s %s%n", e, "解码失败");
                continue;
            }
            double rawSec = raw.samples().length / (double) raw.rate();
            int lead = AudioLoader.firstAudible(raw.samples());
            double leadSec = lead / (double) raw.rate();
            double cutSec = (AudioLoader.loadSfx(e).length / 2) / (double) AudioLoader.SAMPLE_RATE;
            int peak = 0;
            for (short v : raw.samples()) peak = Math.max(peak, Math.abs(v));
            sumRaw += rawSec;
            sumCut += cutSec;

            System.out.printf("%-15s %7.3fs %7.3fs %8.3fs %8.1f%% %7d %7.0f%n",
                    e, rawSec, leadSec, cutSec,
                    cutSec / rawSec * 100, peak, raw.rate());
        }
        System.out.println("-".repeat(72));
        System.out.printf("合计: 原始 %.2fs → 实际播放 %.2fs（保留 %.1f%%）%n",
                sumRaw, sumCut, sumCut / sumRaw * 100);

        // BGM 单独看：它是唯一没被 maxMillis 截断的素材
        File bgm = AudioLoader.musicFile(AudioLoader.DEFAULT_TRACK);
        AudioLoader.Pcm p = bgm.isFile() ? AudioLoader.decode(bgm) : null;
        if (p != null) {
            System.out.printf("BGM %s: 原始 %.1fs / %.0fHz → loopTrim 后 %.1fs%n",
                    AudioLoader.DEFAULT_TRACK, p.samples().length / (double) p.rate(), p.rate(),
                    AudioLoader.loopTrim(p).samples().length / (double) p.rate());
        }
    }
}
