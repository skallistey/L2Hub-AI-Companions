#!/usr/bin/env python3
"""Dump the exact item/inventory persistence API exposed by the uploaded High Five JAR."""
from pathlib import Path
import subprocess

CLASSPATH = "libs/*"
CLASSES = [
    "org.l2jmobius.gameserver.model.items.instance.Item",
    "org.l2jmobius.gameserver.model.items.Inventory",
    "org.l2jmobius.gameserver.model.items.ItemInstance",
    "org.l2jmobius.gameserver.model.actor.Player",
    "org.l2jmobius.gameserver.model.items.ItemTemplate",
    "org.l2jmobius.gameserver.data.xml.ItemData",
    "org.l2jmobius.gameserver.database.DatabaseFactory",
]
OUT = Path("dist/INVENTORY-API-AUDIT.txt")
OUT.parent.mkdir(parents=True, exist_ok=True)
parts = [
    "L2Hub AI Companions — exact GameServer.jar inventory API audit",
    "Purpose: identify safe persistent identity/ownership hooks for template-issued gear.",
    "The report is generated from the repository's uploaded libs/GameServer.jar.",
]
for name in CLASSES:
    result = subprocess.run(
        ["javap", "-classpath", CLASSPATH, "-p", name],
        text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
    )
    parts += ["", "=" * 88, name, "=" * 88, result.stdout.rstrip()]
    if result.returncode:
        parts.append(f"[javap exit code: {result.returncode}]")
OUT.write_text("\n".join(parts) + "\n", encoding="utf-8")
print(OUT.read_text(encoding="utf-8"))
