#!/usr/bin/env python3
"""Discover the exact CT 2.6 High Five item action APIs before implementing companion UI."""
from pathlib import Path
import subprocess
import zipfile

JAR = Path("libs/GameServer.jar")
OUT = Path("dist/COMPANION-INVENTORY-UI-API-AUDIT.txt")
OUT.parent.mkdir(parents=True, exist_ok=True)

with zipfile.ZipFile(JAR) as jar:
    names = [n[:-6].replace("/", ".") for n in jar.namelist() if n.endswith(".class")]
    interesting = sorted(
        n for n in names
        if any(token in n.rsplit(".", 1)[-1].lower() for token in
               ("itemhandler", "useitem", "unequipitem", "inventory"))
    )

targets = [
    "org.l2jmobius.gameserver.entity.item.instance.Item",
    "org.l2jmobius.gameserver.entity.itemcontainer.ItemContainer",
    "org.l2jmobius.gameserver.entity.itemcontainer.Inventory",
    "org.l2jmobius.gameserver.entity.itemcontainer.PlayerInventory",
    "org.l2jmobius.gameserver.entity.actor.Player",
]
targets.extend(n for n in interesting if any(
    token in n.rsplit(".", 1)[-1].lower()
    for token in ("itemhandler", "useitem", "unequipitem")
))

lines = [
    "Companion inventory UI API discovery",
    "Target: uploaded libs/GameServer.jar (CT 2.6 High Five)",
    "This is discovery output only; no guessed API is treated as approved.",
    "",
    "Discovered matching class names:",
    *interesting,
]
seen = set()
for name in targets:
    if name in seen:
        continue
    seen.add(name)
    result = subprocess.run(
        ["javap", "-classpath", "libs/*", "-p", name],
        text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
    )
    lines += ["", "=" * 88, name, "=" * 88, result.stdout.rstrip()]
OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
print(OUT.read_text(encoding="utf-8"))
