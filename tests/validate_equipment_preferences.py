#!/usr/bin/env python3
"""Validate editable High Five equipment JSON against exact Mobius ItemData XML."""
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
    92: {"LIGHT"}, 93: {"LIGHT"}, 101: {"LIGHT"}, 102: {"LIGHT"},
    108: {"LIGHT"}, 109: {"LIGHT"}, 114: {"LIGHT"}, 117: {"HEAVY", "LIGHT"},
    131: {"LIGHT"}, 132: {"LIGHT"}, 133: {"LIGHT"}, 134: {"LIGHT"}, 136: {"LIGHT"},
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
            name, item_id = item.get("name"), item.get("id")
            if not name or not item_id:
                continue
            sets = {node.get("name"): node.get("val", "") for node in item.findall("./set")}
            bodypart = sets.get("bodypart", "").casefold()
            crystal = sets.get("crystal_type", "NONE").upper()
            grade = "NG" if crystal in ("", "NONE", "NG") else crystal
            armor_type = sets.get("armor_type", "").upper()
            if armor_type == "MAGIC":
                armor_type = "ROBE"
            entry = {
                "id": int(item_id), "name": name, "type": item.get("type", ""),
                "bodypart": bodypart, "grade": grade, "armor_type": armor_type,
                "path": str(path),
            }
            catalog.setdefault(norm(name), []).append(entry)
    return catalog

def read_armor_set_tiers(root: Path):
    tiers = {}
    ambiguous = set()
    for path in sorted(root.glob("*.xml")):
        stem = path.stem
        if stem.startswith("s80_"):
            grade = "S80"
        elif stem.startswith("s84_"):
            grade = "S84"
        elif stem == "s_grade":
            grade = "S"
        elif stem in ("a_grade", "b_grade", "c_grade", "d_grade", "no_grade"):
            grade = {"a_grade": "A", "b_grade": "B", "c_grade": "C", "d_grade": "D", "no_grade": "NG"}[stem]
        else:
            continue
        document = ET.parse(path)
        for chest in document.findall(".//set/chest"):
            item_id = int(chest.get("id"))
            if item_id in tiers and tiers[item_id] != grade:
                ambiguous.add(item_id)
            else:
                tiers[item_id] = grade
    for item_id in ambiguous:
        tiers.pop(item_id, None)
    return tiers

def read_runtime_tier_map(path: Path):
    tiers = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        fields = line.split("|", 3)
        if len(fields) < 2:
            raise SystemExit(f"Invalid bundled armor tier row: {line}")
        tiers[int(fields[0])] = fields[1].upper()
    return tiers

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--preferences", required=True, type=Path)
    parser.add_argument("--items-root", required=True, type=Path)
    parser.add_argument("--armor-sets-root", required=True, type=Path)
    parser.add_argument("--tier-map", required=True, type=Path)
    parser.add_argument("--report", type=Path)
    args = parser.parse_args()

    data = json.loads(args.preferences.read_text(encoding="utf-8"))
    if data.get("version") != 3 or not isinstance(data.get("professions"), dict):
        raise SystemExit("Expected version 3 and a keyed professions object.")
    catalog = read_catalog(args.items_root)
    armor_set_tiers = read_armor_set_tiers(args.armor_sets_root)
    runtime_tiers = read_runtime_tier_map(args.tier_map)
    errors, report = [], {}
    for item_id, grade in armor_set_tiers.items():
        if runtime_tiers.get(item_id) != grade:
            errors.append(f"Bundled armor tier map mismatch for itemId={item_id}: expected {grade}, found {runtime_tiers.get(item_id)}")
    for item_id, grade in runtime_tiers.items():
        if armor_set_tiers.get(item_id) != grade:
            errors.append(f"Bundled armor tier map has unknown or incorrect itemId={item_id}: {grade}")
    if len(data["professions"]) != 36:
        errors.append(f"Expected 36 professions, found {len(data['professions'])}.")

    def candidates(name, allow_name_prefix=False):
        normalized = norm(name)
        if not allow_name_prefix:
            return catalog.get(normalized, [])
        return [item for key, values in catalog.items() if normalized in key for item in values]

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

            for list_name in ("preferred", "alternative", "fallback"):
                resolved = []
                for name in armor.get(list_name, []):
                    matches = [
                        item for item in candidates(name, allow_name_prefix=True)
                        if item["type"] == "Armor"
                        and item["bodypart"] in ("chest", "onepiece")
                        and armor_set_tiers.get(item["id"]) == grade
                        and item["armor_type"] in allowed_for_grade
                    ]
                    if not matches:
                        found = candidates(name, allow_name_prefix=True)
                        if not found:
                            errors.append(f"{profession}/{grade}/ArmorSets/{list_name}: item name not found in Mobius ItemData: {name}")
                        else:
                            details = ", ".join(f"id={x['id']} itemGrade={x['grade']} setGrade={armor_set_tiers.get(x['id'], 'NOT_IN_COMPLETE_SET')} bodypart={x['bodypart']} armor={x['armor_type']}" for x in found[:8])
                            errors.append(f"{profession}/{grade}/ArmorSets/{list_name}: no matching Mobius ArmorSetData chest/grade/class armor for {name}: {details}")
                        continue
                    resolved.append({"ids": sorted({item["id"] for item in matches}), "name": matches[0]["name"], "armorType": matches[0]["armor_type"]})
                grade_report["armor"][list_name] = resolved

            for kind in ("epic", "standard"):
                group = jewels.get(kind, {})
                for slot_name, bodypart in SLOTS.items():
                    resolved = []
                    for name in group.get(slot_name, []):
                        matches = [
                            item for item in candidates(name)
                            if item["type"] == "Armor"
                            and bodypart in item["bodypart"]
                            and (kind == "epic" or item["grade"] == grade)
                        ]
                        if not matches:
                            found = candidates(name)
                            if not found:
                                errors.append(f"{profession}/{grade}/Jewels/{kind}/{slot_name}: item name not found in Mobius ItemData: {name}")
                            else:
                                details = ", ".join(f"id={x['id']} grade={x['grade']} bodypart={x['bodypart']}" for x in found[:6])
                                errors.append(f"{profession}/{grade}/Jewels/{kind}/{slot_name}: no matching Mobius jewelry slot/grade for {name}: {details}")
                            continue
                        resolved.append({"ids": sorted({item["id"] for item in matches}), "name": matches[0]["name"]})
                    grade_report["jewels"].setdefault(kind, {})[slot_name] = resolved
            report[profession]["grades"][grade] = grade_report

    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    catalog_count = sum(len(values) for values in catalog.values())
    print(f"Mobius ItemData catalog entries: {catalog_count}")
    print(f"Mobius ArmorSetData chest mappings: {len(armor_set_tiers)}")
    print(f"Bundled armor tier map entries: {len(runtime_tiers)}")
    print(f"Validated professions: {len(data['professions'])}; configured grades: {len(data['professions']) * len(GRADES)}")
    print(f"Validation errors: {len(errors)}")
    for search in ("mithril", "apprentice", "knowledge", "earring", "necklace", "ring", "dynasty", "moirai", "tateossian", "baylor", "freya", "beleth"):
        found = [item for values in catalog.values() for item in values if search in norm(item["name"])]
        found.sort(key=lambda item: (item["grade"], item["name"].casefold(), item["id"]))
        print(f"ITEMDATA CANDIDATES [{search}]: " + "; ".join(f"{x['id']} {x['name']} [{x['grade']}/{x['bodypart']}/{x['armor_type']}]" for x in found[:100]))
    for error in errors[:250]:
        print("ERROR: " + error)
    if len(errors) > 250:
        print(f"... and {len(errors) - 250} more errors.")
    if errors:
        return 1
    print("Every configured name matches Mobius ItemData and complete-set membership from Mobius ArmorSetData.")
    return 0

if __name__ == "__main__":
    sys.exit(main())
