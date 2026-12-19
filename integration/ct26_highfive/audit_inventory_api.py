#!/usr/bin/env python3
"""Audit exact item identity and persistent per-item variable APIs from the uploaded High Five JAR."""
from pathlib import Path
import subprocess

CLASSES = [
    "org.l2jmobius.gameserver.entity.item.instance.Item",
    "org.l2jmobius.gameserver.entity.WorldObject",
    "org.l2jmobius.gameserver.entity.itemcontainer.ItemContainer",
    "org.l2jmobius.gameserver.entity.itemcontainer.Inventory",
    "org.l2jmobius.gameserver.entity.itemcontainer.PlayerInventory",
    "org.l2jmobius.gameserver.entity.actor.Player",
    "org.l2jmobius.gameserver.mechanics.variables.ItemVariables",
    "org.l2jmobius.gameserver.mechanics.variables.AbstractVariables",
    "org.l2jmobius.commons.database.DatabaseFactory",
]
OUT = Path("dist/INVENTORY-API-AUDIT.txt")
OUT.parent.mkdir(parents=True, exist_ok=True)
parts = [
    "L2Hub AI Companions — exact GameServer.jar inventory API audit",
    "Purpose: verify objectId identity, inventory lookup, and persistent item_variables storage.",
    "Source: repository's uploaded libs/GameServer.jar; no guessed legacy package names.",
]
failed = False
for name in CLASSES:
    result = subprocess.run(
        ["javap", "-classpath", "libs/*", "-p", name],
        text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
    )
    parts += ["", "=" * 88, name, "=" * 88, result.stdout.rstrip()]
    if result.returncode:
        failed = True
        parts.append(f"[javap exit code: {result.returncode}]")
    elif name.endswith(".Item"):
        required = ["getId()", "getOwnerId()", "setOwnerId(int)", "getVariables()"]
        missing = [method for method in required if method not in result.stdout]
        if missing:
            failed = True
            parts.append("MISSING REQUIRED ITEM API: " + ", ".join(missing))
    elif name.endswith(".WorldObject"):
        required = ["getObjectId()"]
        missing = [method for method in required if method not in result.stdout]
        if missing:
            failed = True
            parts.append("MISSING REQUIRED OBJECT ID API: " + ", ".join(missing))
    elif name.endswith(".ItemVariables"):
        required = ["restoreMe()", "storeMe()", "saveNow()"]
        missing = [method for method in required if method not in result.stdout]
        if missing:
            failed = True
            parts.append("MISSING REQUIRED PERSISTENCE API: " + ", ".join(missing))
    elif name.endswith(".ItemContainer"):
        required = ["getItemByObjectId(int)", "getItems()"]
        missing = [method for method in required if method not in result.stdout]
        if missing:
            failed = True
            parts.append("MISSING REQUIRED INVENTORY API: " + ", ".join(missing))
parts += ["", "Audit result: " + ("FAILED" if failed else "PASS")]
OUT.write_text("\n".join(parts) + "\n", encoding="utf-8")
print(OUT.read_text(encoding="utf-8"))
if failed:
    raise SystemExit("Required item identity or persistence APIs are missing.")
