import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "app", "src", "main", "java")
BASE = os.path.join(SRC, "io", "nekohasekai", "sagernet", "nobody")

DECL = re.compile(
    r"^(?:(?:public|internal|private|open|abstract|sealed|data|enum|annotation|inline|value|operator|infix|suspend|const|lateinit)\s+)*"
    r"(?:class|interface|object|fun|val|var|typealias)\s+([A-Za-z0-9_]+)"
)
IMPORT = re.compile(r"^import\s+([A-Za-z0-9_.]+)(?:\s+as\s+[A-Za-z0-9_]+)?\s*$")


def package_of(text):
    match = re.search(r"^package\s+([A-Za-z0-9_.]+)\s*$", text, re.M)
    return match.group(1) if match else ""


def top_level_symbols(text):
    names = set()
    depth = 0
    for line in text.split("\n"):
        stripped = line.strip()
        if depth == 0:
            match = DECL.match(stripped)
            if match:
                names.add(match.group(1))
        depth += line.count("{") - line.count("}")
        if depth < 0:
            depth = 0
    return names


def nested_symbols(text):
    names = set()
    depth = 0
    container = ""
    for line in text.split("\n"):
        stripped = line.strip()
        if depth == 0:
            match = DECL.match(stripped)
            if match and re.match(r"^(?:(?:public|internal|open|abstract|sealed|data|inner)\s+)*(?:class|interface|object)\b", stripped):
                container = match.group(1)
            elif match:
                container = ""
        elif depth == 1 and container:
            match = DECL.match(stripped)
            if match:
                names.add(container + "." + match.group(1))
        depth += line.count("{") - line.count("}")
        if depth < 0:
            depth = 0
    return names


def scan_index():
    index = {}
    for folder, _, files in os.walk(SRC):
        for name in files:
            if not name.endswith(".kt"):
                continue
            path = os.path.join(folder, name)
            text = open(path, encoding="utf-8").read()
            pkg = package_of(text)
            if not pkg:
                continue
            entry = index.setdefault(pkg, set())
            entry.update(top_level_symbols(text))
            entry.update(nested_symbols(text))
            entry.add(name[:-3])
    return index


def main():
    check_only = "--check" in sys.argv
    index = scan_index()
    owners = {}
    for pkg, names in index.items():
        for name in names:
            owners.setdefault(name, set()).add(pkg)
    removed = 0
    fixed = 0
    problems = []
    for folder, _, files in os.walk(SRC):
        for name in files:
            if not name.endswith(".kt"):
                continue
            path = os.path.join(folder, name)
            text = open(path, encoding="utf-8").read()
            original = text
            pkg = package_of(text)
            lines = text.split("\n")
            output = []
            for line in lines:
                match = IMPORT.match(line)
                if match:
                    target = match.group(1)
                    if target.startswith("io.nekohasekai.sagernet.nobody."):
                        parts = target.split(".")
                        owner = ".".join(parts[:-1])
                        symbol = parts[-1]
                        known = index.get(owner)
                        if known is None:
                            head, _, holder = owner.rpartition(".")
                            parent = index.get(head)
                            if parent is not None and (holder + "." + symbol) in parent:
                                output.append(line)
                                continue
                        if known is None or symbol not in known:
                            candidates = owners.get(symbol)
                            if candidates and len(candidates) == 1:
                                only = list(candidates)[0]
                                line = "import " + only + "." + symbol
                                fixed += 1
                                output.append(line)
                                continue
                            removed += 1
                            continue
                    if "." not in target[len("io.nekohasekai.sagernet.nobody."):] and target == pkg:
                        pass
                output.append(line)
            text = "\n".join(output)
            text = re.sub(r"^package\s+([A-Za-z0-9_.]+)\s*$\n(\n)+", r"package \1\n\n", text, count=1, flags=re.M)
            if text != original:
                if check_only:
                    problems.append(path)
                else:
                    open(path, "w", encoding="utf-8").write(text)
    for folder, _, files in os.walk(SRC):
        for name in files:
            if not name.endswith(".kt"):
                continue
            text = open(os.path.join(folder, name), encoding="utf-8").read()
            if "\n\n\n\n" in text:
                problems.append(os.path.join(folder, name))
    print("imports removed " + str(removed) + ", repointed " + str(fixed))
    if check_only and problems:
        for item in problems[:20]:
            print("stale import: " + os.path.relpath(item, ROOT))
        return 1
    if problems:
        print("blank line clustering: " + str(len(problems)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
