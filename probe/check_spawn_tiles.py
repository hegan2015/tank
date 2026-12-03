"""检查 StageData.MAPS 每关第 0 行 tile 6 / tile 12 是否为空（.）。

用途：若把生成点从 2x2 tile 改为 1x1 tile（列 0/6/12，与需求 2x2 cell 一致），
需确认新中/右点落在空地上。只读脚本，不修改任何文件。
"""
import re
import pathlib

SRC = pathlib.Path(__file__).resolve().parents[1] / "src/model/StageData.java"
text = SRC.read_text(encoding="utf-8")

body = text.split("private static final String[][] MAPS = {", 1)[1]
stages = []
for block in re.findall(r"\{([^{}]*)\}", body):
    rows = re.findall(r'"([^"]*)"', block)
    if len(rows) == 13:
        stages.append(rows)

print(f"解析到 {len(stages)} 关")
bad = 0
for i, rows in enumerate(stages, 1):
    top = rows[0]
    tiles = [top[j * 2:j * 2 + 2] for j in range(13)]
    for col in (0, 6, 12):
        if tiles[col][0] != '.':
            print(f"  第 {i} 关 行0 tile{col} = {tiles[col]!r} 非空")
            bad += 1
print("全部为空" if bad == 0 else f"共 {bad} 处非空，需处理")
