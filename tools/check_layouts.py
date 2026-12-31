import glob
import re
import sys

SKIP = ("layout", "data", "merge", "include", "item", "string")

problems = []
notes = []

for path in sorted(glob.glob("app/src/main/res/layout*/*.xml")):
    if "/build/" in path:
        continue
    with open(path, "r", encoding="utf-8") as handle:
        text = handle.read()
    for match in re.finditer(r"<([A-Za-z0-9_.]+)\b[^>]*>", text, re.S):
        tag = match.group(0)
        name = match.group(1)
        if name.split(".")[-1].lower() in SKIP:
            continue
        if "layout_width" in tag and "layout_height" in tag:
            continue
        line = text[: match.start()].count("\n") + 1
        problems.append(f"{path}:{line}: {name} 缺 layout_width / layout_height")

for path in sorted(glob.glob("app/src/main/res/layout/sheet_*.xml")):
    with open(path, "r", encoding="utf-8") as handle:
        text = handle.read()
    for match in re.finditer(r"<ScrollView\b", text):
        line = text[: match.start()].count("\n") + 1
        problems.append(f"{path}:{line}: 抽屉内滚动容器必须用 NestedScrollView，普通 ScrollView 会让列表中间下滑被当成关闭")

for path in sorted(glob.glob("app/src/main/res/layout/activity_*.xml")):
    with open(path, "r", encoding="utf-8") as handle:
        text = handle.read()
    for match in re.finditer(r"<ImageButton\b([^>]*)>", text, re.S):
        attrs = match.group(1)
        if "tint=" in attrs:
            continue
        line = text[: match.start()].count("\n") + 1
        id_match = re.search(r'android:id="@\+id/([A-Za-z0-9_]+)"', attrs)
        label = id_match.group(1) if id_match else "未命名按钮"
        notes.append(f"{path}:{line}: {label} 未显式声明 tint，由 NbBar 运行时兜底着色")

if problems:
    print("\n".join(problems))
    sys.exit(1)

if notes:
    print("提示 " + str(len(notes)) + " 个顶栏按钮依赖运行时兜底着色（不阻断）")
    for note in notes[:60]:
        print("  " + note)

print("layout check ok")
