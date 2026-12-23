#!/usr/bin/env python3
"""Validate the editable High Five equipment JSON against the exact Mobius ItemData XML."""
from __future__ import annotations

import argparse
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

GRADES = ("NG", "D", "C", "B", "A", "S", "S80", "S84")
SLOTS = {"rings": "finger", "earrings": "ear", "necklaces": "neck"}
CLASS_ARMOR = {
    88: {"HEAVY", "LIGHT"}, 113: {"HEAVY", "LIGHT"},
    89: {"HEAVY"}, 90: {"HEAVY"}, 91: {"HEAVY"}, 99: {"HEAVY"},
    106: {"HEAVY"}, 118: {"HEAVY"},
    100: {"HEAVY", "LIGHT"}, 107: {"HEAVY", "LIGHT"},
    92: {"LIGHT"}, 93: {"LIGHT"}, 101: {"LIGHT"}, 102: {"LIGHT"}, 108: {"LIGHT"},
    109: {"LIGHT"}, 114: {"LIGHT"}, 117: {"LIGHT"}, 131: {"LIGHT"}, 132: {"LIGHT"},
    133: {"LIGHT"}, 134: {"LIGHT"}, 136: {"LIGHT"},
    94: {"ROBE"}, 95: {"ROBE"}, 103: {"ROBE"}, 110: {"ROBE"},
    96: {"LIGHT", "ROBE"}, 97: {"LIGHT", "ROBE"}, 104: {"LIGHT", "ROBE"},
    105: {"LIGHT", "ROBE"}, 111: {"LIGHT", "ROBE"}, 112: {"LIGHT", "ROBE"},
    98: {"LIGHT", "ROBE"}, 115: {"LIGHT", "ROBE"}, 116: {"LIGHT", "ROBE"},
}

def norm(value: str) -> str:
    return re.sub(r"[^a-z0-9]+", " ", value.casefold()).strip()

def read_catalog(root: Path):
    catalog = {}
    for path in sorted(root.rglob("*.xml")):
        try:
            document = ET.parse(path)
        except ET.ParseError as exc:
            raise SystemExit(f"Invalid item XML {path}: {exc}")
        for item in document.findall(".//item"):
            name = item.get("name")
            item_id = item.get("id")
            if not name or not item_id:
                continue
            sets = {node.get("name"): node.get("val", "") for node in item.findall("./set")}
            bodypart = sets.get("bodypart", "").casefold()
            crystal = sets.get("crystal_type", "NONE").upper()
            grade = "NG" if crystal in ("", "NONE", "NG") else crystal
            catalog[norm(name)] = {
                "id": int(item_id), "name": name, "type": item.get("type", ""),
                "bodypart": bodypart, "grade": grade,
                "armor_type": sets.get("armor_type", "").upper(),
                "path": str(path),
            }
    return catalog

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--preferences", required=True, type=Path)
    parser.add_argument("--items-root", required=True, type=Path)
    parser.add_argument("--report", type=Path)
    args = parser.parse_args()

    data = json.loads(args.preferences.read_text(encoding="utf-8"))
    if data.get("version") != 3 or not isinstance(data.get("professions"), dict):
        raise SystemExit("Expected version 3 and a keyed professions object.")
    catalog = read_catalog(args.items_root)
    errors, report = [], {}
    if len(data["professions"]) != 36:
        errors.append(f"Expected 36 professions, found {len(data['professions'])}.")

    for profession, config in data["professions"].items():
        class_id = int(config["classId"])
        if set(config.get("grades", {})) != set(GRADES):
            errors.append(f"{profession}: grade keys must be exactly {', '.join(GRADES)}.")
        report[profession] = {"classId": class_id, "grades": {}}
        allowed = set(CLASS_ARMOR.get(class_id, set()))
        for grade in GRADES:
            grade_data = config.get("grades", {}).get(grade, {})
            armor = grade_data.get("ArmorSets", {})
            jewels = grade_data.get("Jewels", {})
            if set(armor) != {"preferred", "alternative", "fallback"}:
                errors.append(f"{profession}/{grade}: ArmorSets must contain preferred, alternative, fallback.")
            if set(jewels) != {"epic", "standard"}:
                errors.append(f"{profession}/{grade}: Jewels must contain epic and standard.")
            grade_report = {"armor": {}, "jewels": {}}
            allowed_for_grade = set(allowed)
            if class_id in (88, 113) and grade != "S":
                allowed_for_grade.discard("LIGHT")
            if class_id in (132, 133) and grade != "S80":
                allowed_for_grade.discard("ROBE")
            for list_name in ("preferred", "alternative", "fallback"):
                resolved = []
                for name in armor.get(list_name, []):
                    item = catalog.get(norm(name))
                    if item is None:
                        errors.append(f"{profession}/{grade}/ArmorSets/{list_name}: item name not found in Mobius ItemData: {name}")
                        continue
                    if item["type"] != "Armor" or item["bodypart"] not in ("chest", "onepiece"):
                        errors.append(f"{profession}/{grade}/ArmorSets/{list_name}: not an armor chest/onepiece item: {name} (id={item['id']}, type={item['type']}, bodypart={item['bodypart']})")
                    if item["grade"] != grade:
                        errors.append(f"{profession}/{grade}/ArmorSets/{list_name}: wrong grade for {name}: ItemData says {item['grade']} (id={item['id']})")
                    if item["armor_type"] not in allowed_for_grade:
                        errors.append(f"{profession}/{grade}/ArmorSets/{list_name}: {item['armor_type']} is not allowed for classId {class_id}: {name} (id={item['id']})")
                    resolved.append({"id": item["id"], "name": item["name"], "armorType": item["armor_type"]})
                grade_report["armor"][list_name] = resolved

            for kind in ("epic", "standard"):
                group = jewels.get(kind, {})
                for slot_name, bodypart in SLOTS.items():
                    resolved = []
                    for name in group.get(slot_name, []):
                        item = catalog.get(norm(name))
                        if item is None:
                            errors.append(f"{profession}/{grade}/Jewels/{kind}/{slot_name}: item name not found in Mobius ItemData: {name}")
                            continue
                        if bodypart not in item["bodypart"]:
                            errors.append(f"{profession}/{grade}/Jewels/{kind}/{slot_name}: wrong slot for {name}: ItemData bodypart={item['bodypart']} (id={item['id']})")
                        if kind == "standard" and item["grade"] != grade:
                            errors.append(f"{profession}/{grade}/Jewels/{kind}/{slot_name}: wrong grade for {name}: ItemData says {item['grade']} (id={item['id']})")
                        resolved.append({"id": item["id"], "name": item["name"]})
                    grade_report["jewels"].setdefault(kind, {})[slot_name] = resolved
            report[profession]["grades"][grade] = grade_report

    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"Mobius ItemData catalog entries: {len(catalog)}")
    print(f"Validated professions: {len(data['professions'])}; configured grades: {len(data['professions']) * len(GRADES)}")
    print(f"Validation errors: {len(errors)}")
    for search in ("mithril scale", "earring", "necklace", "dynasty", "moirai", "tateossian"):
        candidates = [item for item in catalog.values() if search in norm(item["name"])]
        candidates.sort(key=lambda item: (item["grade"], item["name"].casefold()))
        print(f"ITEMDATA CANDIDATES [{search}]: " + "; ".join(f"{x['id']} {x['name']} [{x['grade']}/{x['bodypart']}/{x['armor_type']}]" for x in candidates[:80]))
    for error in errors[:250]:
        print("ERROR: " + error)
    if len(errors) > 250:
        print(f"... and {len(errors) - 250} more errors.")
    if errors:
        return 1
    print("Every configured armor/jewelry name, item ID, slot, grade and armor type matches the exact Mobius ItemData XML.")
    return 0

if __name__ == "__main__":
    sys.exit(main())
