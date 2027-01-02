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


def enclosing_body(text, idx):
    head = text.rfind("\n    fun ", 0, idx)
    if head < 0:
        head = text.rfind("\nfun ", 0, idx)
    if head < 0:
        return text[idx:idx + 4000]
    open_at = text.find("{", head)
    if open_at < 0 or open_at > idx:
        end_line = text.find("\n", idx)
        return text[idx:end_line if end_line > 0 else len(text)]
    depth = 0
    i = open_at
    while i < len(text):
        ch = text[i]
        if ch == "{":
            depth += 1
        elif ch == "}":
            depth -= 1
            if depth == 0:
                return text[open_at:i + 1]
        i += 1
    return text[open_at:]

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
            rest = enclosing_body(text, m.start())[text.find("\n", 0):] if False else enclosing_body(text, m.start())
            used = False
            for c in CONTAINERS:
                if c in rest and re.search(r"\b" + re.escape(var) + r"\b", rest):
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
