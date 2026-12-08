#!/usr/bin/env bash
# 坦克大战（Battle City 复刻）：编译 + 自测 + 启动。
#
# 用法:
#   ./run.sh            编译并启动游戏
#   ./run.sh --test     只跑无头自测（内核 + UI 断言，不开窗口）
#   ./run.sh --build    只编译
#   ./run.sh --mute     启动时静音
#   ./run.sh --lives N  每关开局命数（1~9，默认 5）
#   ./run.sh --speed X  速度倍率（0.5~1.5，默认 1.0）
#   ./run.sh --rom P    指定 NES ROM 以使用原版图块（P 为 .nes 路径）
#   ./run.sh --help
#
# 依赖: JDK 17+。界面为纯 Java2D 自绘；mp3 解码用 lib/ 下的
# mp3spi + jlayer + tritonus-share（缺了不影响启动，音频自动静音降级）。

set -euo pipefail

cd "$(dirname "$0")"
APP_DIR="$(pwd)"

MODE="run"
JAVA_ARGS=()
# 传给 ui.TankGame.main 的参数，必须排在类名之后。
# 塞进 JAVA_ARGS 会被 JVM 当成非法选项，启动直接失败。
PROGRAM_ARGS=()

while [[ $# -gt 0 ]]; do
  case "$1" in
    --test)  MODE="test"; shift ;;
    --build) MODE="build"; shift ;;
    --mute)  JAVA_ARGS+=("-Dtank.mute=true"); shift ;;
    --lives)
      [[ $# -ge 2 ]] || { echo "错误: --lives 需要一个数字" >&2; exit 1; }
      JAVA_ARGS+=("-Dtank.lives=$2"); shift 2 ;;
    --speed)
      [[ $# -ge 2 ]] || { echo "错误: --speed 需要一个数字" >&2; exit 1; }
      JAVA_ARGS+=("-Dtank.speed=$2"); shift 2 ;;
    --rom)
      # 走 -Dtank.rom 而非 PROGRAM_ARGS：JVM 属性在 main 之前生效，
      # RomAssets 的懒加载发生在 new Renderer() 里，晚设就晚了。
      [[ $# -ge 2 ]] || { echo "错误: --rom 需要一个 .nes 路径" >&2; exit 1; }
      [[ -f "$2" ]] || echo "警告: $2 不存在，将回退程序化绘制" >&2
      JAVA_ARGS+=("-Dtank.rom=$2"); shift 2 ;;
    -h|--help) sed -n '2,12p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "未知参数: $1（试试 --help）" >&2; exit 1 ;;
  esac
done

if ! command -v javac >/dev/null 2>&1; then
  echo "错误: 找不到 javac，请安装 JDK 17 或更高版本" >&2
  exit 1
fi

compile() {
  rm -rf out
  mkdir -p out
  echo "编译中 ..."
  javac --release 17 -encoding UTF-8 -d out \
        src/model/*.java src/audio/*.java src/ui/*.java
  echo "编译完成。"
}

# mp3 素材要解码，classpath 必须带上 lib/ 下的 SPI。
# 自测与正式运行共用同一个 CP，避免「自测全绿但真跑无声」。
CP="out:lib/*"

case "$MODE" in
  build)
    compile
    ;;

  test)
    compile
    echo
    # 两段自测，set -e 保证任一段失败即中止，退出码可直接给 CI。
    #   1) model.SelfTest —— 规则内核（碰撞/砖墙/星级/道具/状态机/35 关）
    #   2) ui.UiSelfTest  —— 渲染像素、HUD 版面、输入栈、音频素材与波形
    java -cp "$CP" model.SelfTest
    java -Djava.awt.headless=true -Dtank.home="$APP_DIR" -cp "$CP" ui.UiSelfTest
    ;;

  run)
    compile
    echo "启动 ..."
    exec java -cp "$CP" \
         ${JAVA_ARGS[@]+"${JAVA_ARGS[@]}"} \
         -Dtank.home="$APP_DIR" \
         ui.TankGame ${PROGRAM_ARGS[@]+"${PROGRAM_ARGS[@]}"}
    ;;
esac
