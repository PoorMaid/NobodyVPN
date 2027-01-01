import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "app", "src", "main", "java")
BASE = os.path.join(SRC, "io", "nekohasekai", "sagernet", "nobody")

FUN = re.compile(r"^\s*fun\s+([A-Za-z0-9_]+)\s*\(([^)]*)\)")
ASSIGN = re.compile(r"^\s*(?:val|var)\s+([A-Za-z0-9_]+)\s*(?::\s*[A-Za-z0-9_.<>?]+)?\s*=\s*([A-Za-z0-9_]+)\.([A-Za-z0-9_]+)\s*\(")


def auto_add_functions(path, receiver):
    table = set()
    if not os.path.exists(path):
        return table
    lines = open(path, encoding="utf-8").read().split("\n")
    current = None
    for line in lines:
        match = FUN.match(line)
        if match:
            current = (match.group(1), match.group(2))
            continue
        if current and (receiver + ".addView(" in line or " parent.addView(" in line):
            table.add(current[0])
    return table


def scan_autoadd():
    table = {}
    for name in ("NbKit", "NbB", "NbPage", "NbSheet"):
        for folder, _, files in os.walk(BASE):
            for file in files:
                if file == name + ".kt":
                    found = auto_add_functions(os.path.join(folder, file), "parent")
                    if found:
                        table[name] = found
    return table


def main():
    autoadd = scan_autoadd()
    problems = []
    for folder, _, files in os.walk(SRC):
        for name in sorted(files):
            if not name.endswith(".kt"):
                continue
            path = os.path.join(folder, name)
            lines = open(path, encoding="utf-8").read().split("\n")
            created = {}
            for index, line in enumerate(lines):
                stripped = line.strip()
                if stripped.startswith("//"):
                    continue
                if re.match(r"^\s{0,4}(?:(?:private|public|internal|protected|override|open|suspend|inline|operator)\s+)*fun\s+[A-Za-z0-9_]+", line):
                    created = {}
                    continue
                match = ASSIGN.match(line)
                if match:
                    receiver = match.group(2)
                    function = match.group(3)
                    if receiver in autoadd and function in autoadd[receiver]:
                        created[match.group(1)] = index + 1
                    continue
                match = re.search(r"([A-Za-z0-9_]+)\.addView\(\s*([A-Za-z0-9_]+)\b", line)
                if match:
                    parent = match.group(1)
                    child = match.group(2)
                    if child in created and parent != "parent":
                        problems.append(
                            os.path.relpath(path, ROOT)
                            + ":"
                            + str(index + 1)
                            + ": 视图 "
                            + child
                            + " 由 "
                            + "自动挂载的构造方法生成（第 "
                            + str(created[child])
                            + " 行），这里又 addView 会抛 child already has a parent，改用 NbKit.attach"
                        )
                match = re.search(r"\.addView\(\s*(NbKit|NbB)\.([A-Za-z0-9_]+)\s*\(", line)
                if match and match.group(2) in autoadd.get(match.group(1), set()):
                    problems.append(
                        os.path.relpath(path, ROOT)
                        + ":"
                        + str(index + 1)
                        + ": 内联 addView("
                        + match.group(1)
                        + "."
                        + match.group(2)
                        + ") 重复挂载，构造方法已经 addView"
                    )
    for item in problems:
        print(item)
    if problems:
        print("重复挂载检查失败：" + str(len(problems)) + " 项")
        return 1
    print("addview check ok")
    return 0


if __name__ == "__main__":
    sys.exit(main())
