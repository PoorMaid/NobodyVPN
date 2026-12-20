import glob
import re
import sys

SKIP = ("layout", "data", "merge", "include", "item", "string")

problems = []

for path in sorted(glob.glob("app/src/main/res/layout/*.xml")):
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

if problems:
    print("\n".join(problems))
    sys.exit(1)

print("layout check ok")
