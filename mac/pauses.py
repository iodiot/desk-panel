#!/usr/bin/python3
"""Checks a new pack for the hourly minute and hands it to the panel.

  pauses.py add pack.json     check the pack; if every item is fine, add it
  pauses.py used              everything shown or waiting so far, one line each
  pauses.py stock pack.json   check the pack; if every item is fine, build it into the app (assets/stock.js)

A pack is a list of {"kind": "Quote" | "Formula" | "Code", "body": "...", "note": "..."}.
"""
import json, pathlib, re, sys

HOME = pathlib.Path.home() / "Library/Application Support/DeskPanel"
PACK, USED = HOME / "pauses.json", HOME / "pauses-used.json"
ASSETS = pathlib.Path(__file__).resolve().parent.parent / "assets"
BUILT_IN, STOCK = ASSETS / "pause.js", ASSETS / "stock.js"
KEEP = 420  # four weeks stay on the phone, in case the Mac is away


def load(path):
    return json.loads(path.read_text()) if path.exists() else []


def key(body):
    return re.sub(r"[\W_]+", "", re.sub(r"</?\w+>", "", body)).lower() or body


def built_in():
    rows = [line.rstrip(";,") for line in BUILT_IN.read_text().splitlines() if line.startswith('["')]
    return [json.loads(row[:-1] if row.endswith("]]") else row)[0] for row in rows] + [row[1] for row in stock()]


def stock():
    lines = STOCK.read_text().splitlines() if STOCK.exists() else []
    return [json.loads(line.rstrip(",")) for line in lines if line.startswith('["')]


def problems(item, seen):
    if not isinstance(item, dict) or set(item) != {"kind", "body", "note"} or not all(isinstance(v, str) and v.strip() for v in item.values()):
        return "needs kind, body and note"
    kind, body, note = item["kind"], item["body"], item["note"]
    if kind not in ("Quote", "Formula", "Code"):
        return "unknown kind"
    if key(body) in seen:
        return "already used"
    if len(note) > 95:
        return "note is longer than 95"
    if kind == "Quote" and (len(body) > 115 or "\n" in body):
        return "quote is longer than 115"
    if kind == "Formula":
        if re.sub(r"</?(i|b|sup|sub)>", "", body).count("<") or len(re.sub(r"<[^>]+>", "", body)) > 48:
            return "formula: only i, b, sup, sub, and up to 48 characters"
        if any("/" not in f for f in re.findall(r"<b>(.*?)</b>", body)):
            return "formula: <b> is a fraction, top/bottom"
    if kind == "Code":
        lines = body.split("\n")
        if len(lines) > 6 or max(map(len, lines)) > 36:
            return "code: up to 6 lines of 36"
    return None


def main():
    HOME.mkdir(parents=True, exist_ok=True)
    used = load(USED)
    if sys.argv[1:] == ["used"]:
        print("\n".join(b.replace("\n", " / ") for b in built_in() + used))
        return
    if len(sys.argv) != 3 or sys.argv[1] not in ("add", "stock"):
        sys.exit(__doc__)
    try:
        pack = json.loads(pathlib.Path(sys.argv[2]).read_text())
    except (OSError, ValueError) as e:
        sys.exit(f"Can't read the pack: {e}")
    if not isinstance(pack, list) or not pack:
        sys.exit("The pack is empty or not a list")
    seen, bad = {key(b) for b in built_in() + used}, 0
    for n, item in enumerate(pack):
        why = problems(item, seen)
        if why:
            bad += 1
            print(f"{n}: {why}: {str(item)[:90]}")
        else:
            seen.add(key(item["body"]))
    if bad:
        sys.exit(f"{bad} of {len(pack)} need work; nothing was added")
    if sys.argv[1] == "stock":
        rows = stock() + [[i["kind"], i["body"], i["note"]] for i in pack]
        STOCK.write_text("/** The stock for the hourly minute: months of items that need neither the Mac nor the network. */\nfor(const p of [\n"
                         + ",\n".join(json.dumps(r, ensure_ascii=False) for r in rows) + "\n])addPause(...p);\n")
        print(f"stock: {len(rows)}")
        return
    for path, data in ((USED, used + [i["body"] for i in pack]), (PACK, (load(PACK) + pack)[-KEEP:])):
        tmp = path.with_suffix(".tmp")
        tmp.write_text(json.dumps(data, ensure_ascii=False, indent=0))
        tmp.replace(path)
    print(f"added {len(pack)}:", ", ".join(f"{k} {sum(i['kind'] == k for i in pack)}" for k in ("Quote", "Formula", "Code")))


main()
