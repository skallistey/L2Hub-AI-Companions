#!/usr/bin/env python3
"""Inspect the exact High Five server JAR APIs used by the live GM Shop and item automation.

This is intentionally an audit, not a source guess: it prints the classes and bytecode
entry points present in the pinned GameServer.jar so the companion implementation can
call the same loaded catalog and native purchase/use APIs.
"""
from __future__ import annotations

import subprocess
import sys
import zipfile
from pathlib import Path

JAR = Path(sys.argv[1] if len(sys.argv) > 1 else "libs/GameServer.jar")
if not JAR.is_file():
    raise SystemExit(f"Missing server JAR: {JAR}")

needles = (
    b"multisell", b"MultiSell", b"Multisell", b"multiSell",
    b"setAutoPotionItem", b"getAutoPotionItem", b"AutoPotion",
    b"rechargeShots", b"useItem", b"RequestMultiSell",
)
with zipfile.ZipFile(JAR) as archive:
    names = [n for n in archive.namelist() if n.endswith(".class")]
    matches: dict[bytes, list[str]] = {needle: [] for needle in needles}
    for name in names:
        data = archive.read(name)
        for needle in needles:
            if needle in data:
                matches[needle].append(name)

    selected = set()
    print("=== GM SHOP / MULTISELL REFERENCES ===")
    for needle in needles[:4]:
        found = matches[needle]
        print(f"{needle.decode()}: {len(found)} classes")
        for name in found:
            print("  " + name)
            selected.add(name)

    print("=== NATIVE ITEM / POTION REFERENCES ===")
    for needle in needles[4:]:
        found = matches[needle]
        print(f"{needle.decode()}: {len(found)} classes")
        for name in found:
            print("  " + name)
            selected.add(name)

# Only disassemble likely API owners/callers. The complete reference inventory above
# remains available for follow-up without spawning javap once per incidental caller.
api_name = ("multisell", "MultiSell", "Multisell", "buylist", "BuyList",
            "AutoUseTaskManager", "RequestUseItem", "RequestMultiSell",
            "Player.class", "Inventory.class", "AdminCommandHandler", "AdminData",
            "GameClient", "ClientPacket", "FloodProtectors", "FloodProtectorAction", "Connection", "Client", "ReadablePacket")
full_api_classes = {
    "org/l2jmobius/gameserver/data/xml/MultisellData.class",
    "org/l2jmobius/gameserver/mechanics/multisell/ListContainer.class",
    "org/l2jmobius/gameserver/mechanics/multisell/Entry.class",
    "org/l2jmobius/gameserver/mechanics/multisell/Ingredient.class",
    "org/l2jmobius/gameserver/mechanics/multisell/PreparedListContainer.class",
    "org/l2jmobius/gameserver/mechanics/multisell/PreparedEntry.class",
    "org/l2jmobius/gameserver/network/clientpackets/MultiSellChoose.class",
    "org/l2jmobius/gameserver/taskmanagers/AutoPotionTaskManager.class",
    "org/l2jmobius/gameserver/taskmanagers/AutoUseTaskManager$AutoUse.class",
    "org/l2jmobius/gameserver/entity/actor/holders/player/AutoUseSettingsHolder.class",
    "org/l2jmobius/gameserver/handler/AdminCommandHandler.class",
    "org/l2jmobius/gameserver/data/xml/AdminData.class",
    "org/l2jmobius/gameserver/network/GameClient.class",
    "org/l2jmobius/gameserver/network/clientpackets/ClientPacket.class",
    "org/l2jmobius/gameserver/util/FloodProtectors.class",
    "org/l2jmobius/gameserver/util/FloodProtectorAction.class",
    "org/l2jmobius/commons/network/Connection.class",
    "org/l2jmobius/commons/network/Client.class",
    "org/l2jmobius/commons/network/packet/ReadablePacket.class",
}
selected.update(full_api_classes)
candidates = [name for name in sorted(selected) if any(token in name for token in api_name)]
print(f"Disassembling {len(candidates)} focused API classes (of {len(selected)} references).")
for name in candidates[:50]:
    class_name = name[:-6].replace("/", ".")
    print(f"=== JAVAP {class_name} ===")
    result = subprocess.run(
        ["javap", "-classpath", f"{JAR}:libs/*", "-p", "-c", class_name],
        text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, check=False,
    )
    output = result.stdout
    # Emit complete declarations and bytecode for the exact catalog, purchase-packet,
    # and consumable automation classes. For broad callers such as Player, keep the
    # focused excerpts below to avoid megabytes of unrelated methods.
    if name in full_api_classes:
        print(output)
        continue
    lines = output.splitlines()
    relevant = set()
    terms = ("multisell", "MultiSell", "Multisell", "AutoPotion",
             "setAutoPotionItem", "getAutoPotionItem", "rechargeShots",
             "useItem", "reduceAdena", "addItem", "addAdena", "BUY",
             "getList", "getEntries", "getIngredients", "getProducts",
             "getItemId", "getItemCount", "runImpl", "execute",
             "setMultiSell", "getMultiSell", "getInventory", "getAdena")
    for i, line in enumerate(lines):
        if any(term in line for term in terms):
            relevant.update(range(max(0, i - 5), min(len(lines), i + 9)))
    if relevant:
        print("\n".join(lines[i] for i in sorted(relevant)))
    else:
        print("\n".join(lines[:100]))
