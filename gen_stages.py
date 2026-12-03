"""把 feichao93/battle-city 的原版 35 关 JSON 转成项目的 Java 关卡常量。

关键：输出格式为「每 tile 2 个字符 = 类型 + 4bit 象限掩码」，
因为项目 Grid 是 CELL=8 粒度 26x26，一个 16px tile 正好摊成 2x2 cells，
而原版砖/钢的子块位图也正好是 4 个 8x8 象限。

符号重映射（两套命名冲突，必须显式转）：
    feichao: X=空 B=砖 T=钢 R=河 S=雪 F=森林 E=老鹰
    项目:    .=空 B=砖 S=钢 W=水 I=冰  G=草   E=基地(由 load 强制填充)
"""
import json
import glob
import re
import sys

STAGE_DIR = "probe/ref/stages"

# feichao 类型字符 -> 项目类型字符
TYPE_MAP = {
    "x": ".",   # 空
    "b": "B",   # 砖
    "t": "S",   # 钢（项目用 S，因为项目 S=STEEL）
    "r": "W",   # 河 -> 水
    "s": "I",   # 雪 -> 冰
    "f": "G",   # 森林 -> 草
    "e": ".",   # 老鹰（基地由 StageData.load 强制填 2x2，这里留空）
}

BOT_MAP = {
    "basic": "NORMAL",
    "fast": "FAST",
    "power": "POWER",
    "armor": "ARMOR",
}


def parse_tile(item):
    """返回 (项目类型字符, 4bit 掩码)。掩码仅对砖/钢有意义。"""
    s = item.strip().lower()
    if not s:
        return ".", 15
    t = s[0]
    if t == "b":
        bits = int(s[1:], 16)          # 短格式单 hex；完整格式本项目数据里未出现
        return TYPE_MAP["b"], bits
    if t == "t":
        bits = int(s[1:], 16)
        return TYPE_MAP["t"], bits
    if t in TYPE_MAP:
        return TYPE_MAP[t], 15
    raise ValueError("未知地图符号: %r" % item)


def main():
    files = sorted(
        glob.glob(STAGE_DIR + "/stage-*.json"),
        key=lambda p: int(re.search(r"(\d+)", p.split("/")[-1]).group(1)),
    )
    assert len(files) == 35, "关卡数应为 35，实际 %d" % len(files)

    maps_lines = []
    comp_lines = []

    for idx, f in enumerate(files, 1):
        d = json.load(open(f, encoding="utf-8-sig"))
        rows = d["map"]
        assert len(rows) == 13, "第 %d 关行数 %d" % (idx, len(rows))

        maps_lines.append("        // 第 %d 关（原版，难度 %d）" % (idx, d.get("difficulty", 0)))
        maps_lines.append("        {")
        for r in rows:
            items = r.split()
            assert len(items) == 13, "第 %d 关某行列数 %d" % (idx, len(items))
            cells = []
            for it in items:
                tc, bits = parse_tile(it)
                cells.append(tc + ("%x" % bits))
            maps_lines.append('            "%s",' % "".join(cells))
        maps_lines.append("        },")
        maps_lines.append("")

        # 敌人构成：展开成 20 辆
        counts = {"NORMAL": 0, "FAST": 0, "POWER": 0, "ARMOR": 0}
        for desc in d["bots"]:
            cnt, kind = desc.split("*")
            counts[BOT_MAP[kind.strip()]] += int(cnt.strip())
        total = sum(counts.values())
        assert total == 20, "第 %d 关敌人总数 %d != 20" % (idx, total)

        comp_lines.append(
            "        compose(%d, %d, %d, %d),   // 第 %d 关"
            % (counts["NORMAL"], counts["FAST"], counts["POWER"], counts["ARMOR"], idx)
        )

    open("probe/ref/MAPS.java.txt", "w").write("\n".join(maps_lines))
    open("probe/ref/COMPOSITIONS.java.txt", "w").write("\n".join(comp_lines))
    print("MAPS 行数:", len(maps_lines))
    print("COMPOSITIONS 行数:", len(comp_lines))
    print("样例第 1 关首行:", maps_lines[2])


if __name__ == "__main__":
    main()
