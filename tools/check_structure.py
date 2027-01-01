import glob
import os
import re
import sys

BASE = "app/src/main/java/io/nekohasekai/sagernet/nobody"
PREFIX = "io.nekohasekai.sagernet.nobody"

LAYERS = ("core", "data", "music", "vod", "games", "browser", "list", "ui")

ALLOWED = {
    "core": ("core", "data", ""),
    "data": ("data", "core", ""),
    "music": ("music", "core", "data", ""),
    "vod": ("vod", "core", "data", ""),
}

BANNED_FRAMEWORK = ("androidx.appcompat", "com.google.android.material")


def layer_of(relative):
    head = relative.split(os.sep)[0]
    if head.endswith(".kt"):
        return ""
    return head if head in LAYERS else ""


problems = []

for path in sorted(glob.glob(BASE + "/**/*.kt", recursive=True)):
    relative = os.path.relpath(path, BASE)
    layer = layer_of(relative)
    if layer not in ALLOWED:
        continue
    with open(path, "r", encoding="utf-8") as handle:
        lines = handle.readlines()
    allowed = ALLOWED[layer]
    for index, raw in enumerate(lines, start=1):
        line = raw.strip()
        if not line.startswith("import "):
            continue
        name = line[len("import "):].strip()
        if not name.startswith(PREFIX):
            if layer in ("core", "data") and name.startswith(BANNED_FRAMEWORK):
                problems.append(f"{path}:{index}: {layer or 'root'} 层不得依赖界面框架，界面代码放到 ui 或 browser 层")
            continue
        rest = name[len(PREFIX):].lstrip(".")
        if rest.startswith("*"):
            problems.append(f"{path}:{index}: 禁止通配导入，逐个类导入才能看清依赖")
            continue
        first = rest.split(".")[0]
        target = first if first in LAYERS else ""
        if target == layer:
            continue
        if target not in allowed:
            problems.append(
                f"{path}:{index}: {layer or 'root'} 层不能依赖 {target or 'root'} 层（{name}）"
            )

if problems:
    for item in problems:
        print(item)
    print(f"结构检查失败：{len(problems)} 项")
    sys.exit(1)

print("structure check ok")
