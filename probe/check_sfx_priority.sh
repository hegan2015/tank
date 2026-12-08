#!/usr/bin/env bash
# P1-3 验收：证明默认音源是 ROM 原版驱动，外部 mp3 只是 fallback。
#
# 判据用「离哪条音源更近」而不是严格相等：混音线程按固定块输出、尾部补零，
# 实测经 SoundPlayer 得到 5720 字节、直调 SoundRom 得到 5646 字节，
# 永远不可能相等（见 probe/TmpSfxSource.java 注释）。
set -u
cd "$(dirname "$0")/.." || exit 2

./run.sh --build >/dev/null 2>&1 || { echo "FAIL: 编译失败"; exit 1; }

rm -rf .tmp/pb
mkdir -p .tmp/pb
javac -d .tmp/pb -cp out probe/TmpSfxSource.java || { echo "FAIL: 探针编译失败"; exit 1; }

CP="out"
for j in lib/*.jar; do CP="$CP:$j"; done

d=$(java -cp ".tmp/pb:$CP" TmpSfxSource 2>/dev/null | grep -o 'nearest=[a-z]*')
s=$(java -Dtank.sfx.synth=true -cp ".tmp/pb:$CP" TmpSfxSource 2>/dev/null | grep -o 'nearest=[a-z]*')
m=$(java -Dtank.sfx.sampled=true -cp ".tmp/pb:$CP" TmpSfxSource 2>/dev/null | grep -o 'nearest=[a-z]*')

echo "默认          → $d   (期望 nearest=rom)"
echo "sfx.synth     → $s   (期望 nearest=synth，证明开关没变成死代码)"
echo "sfx.sampled   → $m   (期望 nearest=rom，mp3 缺失时回退 ROM)"

[ "$d" = "nearest=rom" ] || { echo "FAIL: 默认不是 ROM 驱动"; exit 1; }
[ "$s" = "nearest=synth" ] || { echo "FAIL: synth 开关失效"; exit 1; }
[ "$m" = "nearest=rom" ] || { echo "FAIL: mp3 缺失未回退 ROM"; exit 1; }
echo "P1-3-OK"
