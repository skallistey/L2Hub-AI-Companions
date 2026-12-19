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
    "org.l2jmobius.gameserver.entity.item.enums.ItemProcessType",
    "org.l2jmobius.gameserver.network.serverpackets.GMViewItemList",
    "org.l2jmobius.gameserver.network.serverpackets.GameServerPacket",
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

# Client packet implementations are inspected as bytecode references only. The companion UI
# must reproduce their validation rules or delegate to the same native handler path.
for name in (
    "org.l2jmobius.gameserver.network.serverpackets.GMViewItemList",
    "org.l2jmobius.gameserver.network.clientpackets.UseItem",
    "org.l2jmobius.gameserver.network.clientpackets.RequestUnEquipItem",
):
    result = subprocess.run(
        ["javap", "-classpath", "libs/GameServer.jar", "-p", "-c", name],
        text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
    )
    lines += ["", "=" * 88, name + " BYTECODE", "=" * 88, f"javap exit code: {result.returncode}", result.stdout.rstrip()]
    if result.returncode != 0 or not result.stdout.strip():
        raise SystemExit(f"Could not inspect native packet bytecode for {name}: {result.stdout}")
    print("\\n".join(["", "=" * 88, name + " BYTECODE", "=" * 88, result.stdout.rstrip()]))
OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
print("Updated bytecode details:")
print("\n".join(line for line in lines if "BYTECODE" in line or line.startswith("public ") or line.startswith("  public ")))
