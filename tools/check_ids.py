import glob
import re
import sys

CHAIN = {
    "view": [],
    "viewgroup": ["view"],
    "linearlayout": ["viewgroup", "view"],
    "relativelayout": ["viewgroup", "view"],
    "framelayout": ["viewgroup", "view"],
    "constraintlayout": ["viewgroup", "view"],
    "coordinatorlayout": ["viewgroup", "view"],
    "appbarlayout": ["linearlayout", "viewgroup", "view"],
    "collapsingtoolbar": ["framelayout", "viewgroup", "view"],
    "toolbar": ["viewgroup", "view"],
    "materialtoolbar": ["toolbar", "viewgroup", "view"],
    "scrollview": ["framelayout", "viewgroup", "view"],
    "horizontalscrollview": ["framelayout", "viewgroup", "view"],
    "nestedscrollview": ["framelayout", "viewgroup", "view"],
    "viewpager": ["viewgroup", "view"],
    "viewpager2": ["viewgroup", "view"],
    "recyclerview": ["viewgroup", "view"],
    "listview": ["viewgroup", "view"],
    "gridview": ["viewgroup", "view"],
    "spinner": ["viewgroup", "view"],
    "expandablelistview": ["viewgroup", "view"],
    "webview": ["viewgroup", "view"],
    "tablayout": ["horizontalscrollview", "framelayout", "viewgroup", "view"],
    "bottomnavigationview": ["framelayout", "viewgroup", "view"],
    "navigationview": ["framelayout", "viewgroup", "view"],
    "drawerlayout": ["viewgroup", "view"],
    "swiperefreshlayout": ["viewgroup", "view"],
    "cardview": ["framelayout", "viewgroup", "view"],
    "materialcardview": ["cardview", "framelayout", "viewgroup", "view"],
    "textinputlayout": ["linearlayout", "viewgroup", "view"],
    "imageview": ["view"],
    "imagebutton": ["imageview", "view"],
    "appcompatimageview": ["imageview", "view"],
    "floatingactionbutton": ["imagebutton", "imageview", "view"],
    "shapeableimageview": ["imageview", "view"],
    "textview": ["view"],
    "appcompattextview": ["textview", "view"],
    "materialtextview": ["textview", "view"],
    "button": ["textview", "view"],
    "appcompatbutton": ["button", "textview", "view"],
    "materialbutton": ["button", "textview", "view"],
    "edittext": ["textview", "view"],
    "appcompatedittext": ["edittext", "textview", "view"],
    "textinputedittext": ["appcompatedittext", "edittext", "textview", "view"],
    "autocompletetextview": ["edittext", "textview", "view"],
    "compoundbutton": ["button", "textview", "view"],
    "switch": ["compoundbutton", "button", "textview", "view"],
    "switchcompat": ["compoundbutton", "button", "textview", "view"],
    "switchmaterial": ["switchcompat", "compoundbutton", "button", "textview", "view"],
    "checkbox": ["compoundbutton", "button", "textview", "view"],
    "radiobutton": ["compoundbutton", "button", "textview", "view"],
    "togglebutton": ["compoundbutton", "button", "textview", "view"],
    "radiogroup": ["linearlayout", "viewgroup", "view"],
    "tablelayout": ["linearlayout", "viewgroup", "view"],
    "tablerow": ["linearlayout", "viewgroup", "view"],
    "progressbar": ["view"],
    "seekbar": ["progressbar", "view"],
    "viewstub": ["view"],
    "space": ["view"],
    "chip": ["appcompatcheckbox", "compoundbutton", "button", "textview", "view"],
    "chipgroup": ["flowlayout", "viewgroup", "view"],
    "surfaceview": ["view"],
    "textureview": ["view"],
    "videoview": ["surfaceview", "view"],
}

SKIP_DIRS = ("build",)

ids = {}
sources = {}

for path in sorted(glob.glob("app/src/main/res/layout*/*.xml")):
    if any(part in path for part in SKIP_DIRS):
        continue
    with open(path, "r", encoding="utf-8") as handle:
        text = handle.read()
    sources[path] = text
    for match in re.finditer(r"<([A-Za-z0-9_.]+)\b([^>]*)>", text, re.S):
        attrs = match.group(2)
        found = re.search(r'android:id="@\+id/([A-Za-z0-9_]+)"', attrs)
        if not found:
            continue
        tag = match.group(1).split(".")[-1].lower()
        name = found.group(1)
        if name not in ids or tag in CHAIN:
            ids.setdefault(name, []).append(tag)

problems = []
seen = set()

for path in sorted(glob.glob("app/src/main/java/**/*.kt", recursive=True)):
    with open(path, "r", encoding="utf-8") as handle:
        lines = handle.read().split("\n")
    for number, line in enumerate(lines, 1):
        for match in re.finditer(r"findViewById<([A-Za-z0-9_.]+)>\(R\.id\.([A-Za-z0-9_]+)\)", line):
            want = match.group(1).split(".")[-1].lower()
            name = match.group(2)
            if want not in CHAIN:
                continue
            actuals = ids.get(name)
            if not actuals:
                continue
            ok = False
            for actual in actuals:
                if actual in CHAIN and (want == actual or want in CHAIN[actual] or actual in CHAIN.get(want, [])):
                    ok = True
                    break
                if actual not in CHAIN:
                    ok = True
                    break
            if not ok:
                key = (path, number, name, want)
                if key in seen:
                    continue
                seen.add(key)
                problems.append(
                    f"{path}:{number}: R.id.{name} 实际是 {'/'.join(actuals)}，不能强转为 {want}"
                )

if problems:
    print("\n".join(problems))
    sys.exit(1)

print("id type check ok")
