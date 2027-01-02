#!/usr/bin/env python3
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "app/src/main/java/io/nekohasekai/sagernet/nobody"

FACTORY = ("solidButton", "input", "tile", "chip")
CONTAINERS = ("addView(", "attach(", "attachAt(", "setView(")

def call_at(text, after):
    depth = 0
    i = after
    while i < len(text):
        ch = text[i]
        if ch == "(":
            depth += 1
        elif ch == ")":
            depth -= 1
            if depth == 0:
                return text[after:i + 1]
        i += 1
    return text[after:]

def check(path):
    text = path.read_text(encoding="utf-8")
    problems = []
    pattern = r"(?:NbKit|NbB)\.(" + "|".join(FACTORY) + r")\("
    for m in re.finditer(pattern, text):
        name = m.group(1)
        line_no = text.count("\n", 0, m.start()) + 1
        prefix = text[max(0, m.start() - 160):m.start()]
        prefix = prefix[prefix.rfind("\n") + 1:]
        prev_lines = text[:m.start()].splitlines()
        if len(prev_lines) >= 2 and "fun " in prev_lines[-2] and prev_lines[-2].rstrip().endswith("="):
            continue
        if re.search(r"fun\s+\w+\s*\(.*\)\s*=\s*$", prefix):
            continue
        statement = call_at(text, m.end() - 1)
        m2 = re.search(r"val\s+(\w+)\s*=\s*$", prefix)
        if m2:
            var = m2.group(1)
            rest = text[m.end():]
            used = False
            for c in CONTAINERS:
                if re.search(re.escape(c) + r"[^)\n]*\b" + re.escape(var) + r"\b", rest):
                    used = True
                    break
            if not used:
                problems.append((line_no, "创建了 " + name + " 但从未加进任何容器（变量 " + var + " 没有父容器）"))
        else:
            window = prefix + statement
            if any(c in window for c in CONTAINERS):
                continue
            problems.append((line_no, "创建了 " + name + " 但没有父容器接收，控件不会显示"))
    return problems

def main():
    failures = 0
    for path in sorted(SRC.rglob("*.kt")):
        for line, msg in check(path):
            failures += 1
            print(str(path.relative_to(ROOT)) + ":" + str(line) + " " + msg)
    if failures:
        print("widget check failed: " + str(failures))
        return 1
    print("widget check ok")
    return 0

if __name__ == "__main__":
    sys.exit(main())
