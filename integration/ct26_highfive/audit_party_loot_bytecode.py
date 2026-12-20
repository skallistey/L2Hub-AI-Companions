#!/usr/bin/env python3
"""Inspect the pinned High Five GameServer.jar for actual party-loot hook call sites."""
from pathlib import Path
import subprocess
import sys
import zipfile

jar_path = Path(sys.argv[1] if len(sys.argv) > 1 else "libs/GameServer.jar")
if not jar_path.is_file():
    raise SystemExit(f"Missing server JAR: {jar_path}")

with zipfile.ZipFile(jar_path) as jar:
    names = [name for name in jar.namelist() if name.endswith(".class")]
    refs = []
    for name in names:
        data = jar.read(name)
        if b"PhantomPartyRules" in data:
            refs.append(name)

print(f"Classes referencing PhantomPartyRules: {len(refs)}")
for name in refs:
    class_name = name[:-6].replace("/", ".")
    print(f"\n===== {class_name} =====")
    result = subprocess.run(
        ["javap", "-classpath", str(jar_path), "-p", "-c", class_name],
        check=False, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
    )
    lines = result.stdout.splitlines()
    matches = [i for i, line in enumerate(lines) if "PhantomPartyRules" in line]
    if not matches:
        print("Constant-pool reference found, but javap did not resolve call sites.")
    for index in matches:
        start, end = max(0, index - 18), min(len(lines), index + 22)
        print("\n".join(lines[start:end]))

print("\n===== LOOT / PICKUP CLASS CANDIDATES =====")
for name in names:
    if name.endswith(("/Party.class", "/Attackable.class", "/Player.class")):
        print(name)

for class_name, method_fragment in (
    ("org.l2jmobius.gameserver.entity.actor.Attackable", "doItemDrop(org.l2jmobius.gameserver.entity.actor.templates.NpcTemplate"),
    ("org.l2jmobius.gameserver.entity.groups.Party", "getActualLooter("),
    ("org.l2jmobius.gameserver.entity.actor.Player", "doAutoLoot("),
):
    print(f"\\n===== FULL METHOD: {class_name}.{method_fragment} =====")
    result = subprocess.run(
        ["javap", "-classpath", str(jar_path), "-p", "-c", class_name],
        check=False, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
    )
    lines = result.stdout.splitlines()
    start = next((i for i, line in enumerate(lines) if method_fragment in line), None)
    if start is None:
        print("Method not found.")
        continue
    end = next((i for i in range(start + 1, len(lines)) if lines[i].startswith("  ") and not lines[i].startswith("    ")), len(lines))
    print("\\n".join(lines[start:end]))

for class_name, needles in (
    ("org.l2jmobius.gameserver.entity.actor.Attackable",
     ("getActualLooter", "getRandomLootRecipient", "distributeItem", "doItemDrop", "dropItem", "AUTO_LOOT", "AUTOLOOT")),
    ("org.l2jmobius.gameserver.entity.groups.Party",
     ("getActualLooter", "getRandomLootRecipient", "distributeItem", "distributeAdena")),
):
    print(f"\\n===== DROP FLOW: {class_name} =====")
    result = subprocess.run(
        ["javap", "-classpath", str(jar_path), "-p", "-c", class_name],
        check=False, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
    )
    lines = result.stdout.splitlines()
    matches = [i for i, line in enumerate(lines) if any(needle in line for needle in needles)]
    seen = set()
    for index in matches:
        start, end = max(0, index - 22), min(len(lines), index + 30)
        block = (start, end)
        if block in seen:
            continue
        seen.add(block)
        print("\\n".join(lines[start:end]))
