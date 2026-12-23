import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
TABLE = ROOT / "brains" / "highfive" / "src" / "main" / "resources" / "highfive-armor-set-preferences.tsv"


class ArmorSetPreferenceTests(unittest.TestCase):
    def test_runtime_json_v3_covers_every_high_five_profession_and_jewelry_slot(self):
        manager = (ROOT / "integration" / "ct26_highfive" / "native" / "PersonalArmorSetManager.java").read_text(encoding="utf-8")
        jewelry = (ROOT / "integration" / "ct26_highfive" / "native" / "PersonalEpicJewelryManager.java").read_text(encoding="utf-8")
        defaults = (ROOT / "brains" / "highfive" / "src" / "main" / "resources" / "highfive-jewelry-preferences.tsv").read_text(encoding="utf-8")
        expected_ids = {88, 89, 90, 91, 92, 93, 94, 95, 96, 97, 98, 99, 100, 101, 102, 103, 104, 105, 106, 107, 108, 109, 110, 111, 112, 113, 114, 115, 116, 117, 118, 131, 132, 133, 134, 136}
        self.assertEqual(36, len(expected_ids))
        import json
        config = json.loads((ROOT / "brains" / "highfive" / "src" / "main" / "resources" / "highfive-armor-set-preferences-v3.json").read_text(encoding="utf-8"))
        self.assertEqual(3, config["version"])
        self.assertEqual(36, len(config["professions"]))
        expected_names = {100: "Sword Muse", 106: "Shillien Templar", 107: "Spectral Dancer", 112: "Shillien Saint", 116: "Doomcryer", 117: "Fortune Seeker", 118: "Maestro", 131: "Doombringer"}
        for class_id, name in expected_names.items():
            self.assertEqual(class_id, config["professions"][name]["classId"])
        for profession, data in config["professions"].items():
            self.assertEqual({"NG", "D", "C", "B", "A", "S", "S80", "S84"}, set(data["grades"]), profession)
            for grade, rules in data["grades"].items():
                self.assertEqual({"preferred", "alternative", "fallback"}, set(rules["ArmorSets"]), f"{profession}/{grade}")
                self.assertEqual({"epic", "standard"}, set(rules["Jewels"]), f"{profession}/{grade}")
                for kind in ("epic", "standard"):
                    self.assertEqual({"rings", "earrings", "necklaces"}, set(rules["Jewels"][kind]), f"{profession}/{grade}/{kind}")
        hell_knight = config["professions"]["Hell Knight"]
        self.assertEqual(91, hell_knight["classId"])
        self.assertEqual("TANK", hell_knight["role"])
        # Armor type is validated against Mobius ItemData by the dedicated CI validator;
        # names alone are insufficient (e.g. Brigandine Tunic is Heavy armor).
        for class_id in expected_ids:
            self.assertIn(f"{class_id}|", defaults, f"missing profession jewelry defaults for {class_id}")
        rows = [line.split("|", 4) for line in defaults.splitlines() if line.strip() and not line.startswith("#")]
        self.assertEqual(396, len(rows), "every profession needs 4 ring, 3 earring and 4 necklace epic priorities")
        for class_id in expected_ids:
            profession_rows = [row for row in rows if int(row[0]) == class_id]
            self.assertEqual({"RING": 4, "EARRING": 3, "NECKLACE": 4}, {slot: sum(row[2] == slot for row in profession_rows) for slot in ("RING", "EARRING", "NECKLACE")})
        self.assertIn(r'\"version\": 2', manager)
        self.assertIn(r'\"jewelryPreferences\"', manager)
        self.assertIn(r'\"itemId\"', manager)
        self.assertIn("Never regenerate it on startup", manager)
        self.assertIn("parseV3PreferencesJson", manager)
        self.assertIn("findTemplateByName", manager)
        self.assertIn("jsonObjectEntries", jewelry)
        self.assertIn("gradeFor(template)", jewelry)
        self.assertIn("if (version2)", manager)
        self.assertIn("else if (!version3)", manager)
        self.assertIn('"RING"', manager)
        self.assertIn('"EARRING"', manager)
        self.assertIn('"NECKLACE"', manager)
        self.assertIn("loadJewelryPreferences", manager)
        self.assertNotIn("Ring of Baium", manager)
        self.assertNotIn("Ring of Baium", jewelry)
        self.assertIn('RANKS.getOrDefault(classId + "|"', jewelry, "v3 jewelry rules should be class-specific")
        self.assertIn('isPriorityJewelry(candidate)', jewelry, "epic duplicate-slot protection must remain separate from ordinary jewelry")

    def test_equipping_and_party_transfer_use_the_same_json_jewelry_rules(self):
        armor = (ROOT / "integration" / "ct26_highfive" / "native" / "PersonalArmorSetManager.java").read_text(encoding="utf-8")
        trading = (ROOT / "integration" / "ct26_highfive" / "native" / "PersonalCompanionTrading.java").read_text(encoding="utf-8")
        self.assertIn("PersonalEpicJewelryManager.equipPreferred(companion, template)", armor)
        self.assertIn("PersonalEpicJewelryManager.isConfiguredJewelry(candidate, recipientTemplate)", trading)
        self.assertIn("PersonalEpicJewelryManager.preferenceRank(right, recipientTemplate)", trading)

    def test_rows_match_runtime_schema(self):
        rows = []
        for line_number, line in enumerate(TABLE.read_text(encoding="utf-8").splitlines(), 1):
            if not line.strip() or line.startswith("#"):
                continue
            fields = line.split("|", 5)
            self.assertEqual(6, len(fields), f"bad field count at line {line_number}")
            class_id, role, armor, grade, rank, aliases = fields
            self.assertTrue(class_id == "*" or class_id.isdigit(), f"bad class selector at line {line_number}")
            self.assertIn(role, {"*", "DAMAGE", "TANK", "HEALER", "BUFFER"}, f"bad role at line {line_number}")
            self.assertIn(armor, {"HEAVY", "LIGHT", "ROBE"}, f"bad armor type at line {line_number}")
            self.assertIn(grade, {"NG", "D", "C", "B", "A", "S", "S80", "S84"}, f"bad grade at line {line_number}")
            self.assertGreater(int(rank), 0, f"bad rank at line {line_number}")
            self.assertTrue(any(alias.strip() for alias in aliases.split(";")), f"missing alias at line {line_number}")
            rows.append(fields)
        self.assertGreaterEqual(len(rows), 50)

    def test_every_high_five_grade_has_set_preferences(self):
        rows = [
            line.split("|", 5)
            for line in TABLE.read_text(encoding="utf-8").splitlines()
            if line.strip() and not line.startswith("#")
        ]
        grades = {row[3] for row in rows}
        self.assertEqual({"NG", "D", "C", "B", "A", "S", "S80", "S84"}, grades)

    def test_s80_has_moirai_and_dynasty_preferences_from_mobius_armor_sets(self):
        rows = [
            line.split("|", 5)
            for line in TABLE.read_text(encoding="utf-8").splitlines()
            if line.strip() and not line.startswith("#")
        ]
        for armor in ("HEAVY", "LIGHT", "ROBE"):
            aliases = {
                alias.strip()
                for row in rows
                if row[2] == armor and row[3] == "S80"
                for alias in row[5].split(";")
            }
            self.assertTrue(any("Moirai" in alias for alias in aliases), f"missing S80 Moirai {armor} preference")
            self.assertTrue(any("Dynasty" in alias for alias in aliases), f"missing S80 Dynasty {armor} preference")
        s_aliases = {
            alias.strip()
            for row in rows
            if row[2] in ("HEAVY", "LIGHT", "ROBE") and row[3] == "S"
            for alias in row[5].split(";")
        }
        self.assertFalse(any("Dynasty" in alias for alias in s_aliases), "Dynasty armor belongs to Mobius S80 ArmorSetData")

    def test_dynasty_is_classified_as_s80_by_mobius_armor_set_data(self):
        rows = [
            line.split("|", 5)
            for line in TABLE.read_text(encoding="utf-8").splitlines()
            if line.strip() and not line.startswith("#")
        ]
        self.assertTrue(any(row[3] == "S80" and any("Dynasty" in alias for alias in row[5].split(";")) for row in rows))
        self.assertFalse(any(row[3] == "S" and any("Dynasty" in alias for alias in row[5].split(";")) for row in rows))
        tiers = (ROOT / "brains" / "highfive" / "src" / "main" / "resources" / "highfive-armor-set-tiers.tsv").read_text(encoding="utf-8")
        self.assertIn("9417|S80|65|s80_dynasty", tiers)
        tier_rows = [line for line in tiers.splitlines() if line.strip() and not line.lstrip().startswith("#")]
        self.assertEqual(137, len(tier_rows), "bundled tier map must cover all current Mobius ArmorSetData chest IDs")

    def test_current_companion_class_overrides_exist(self):
        rows = [
            line.split("|", 5)
            for line in TABLE.read_text(encoding="utf-8").splitlines()
            if line.strip() and not line.startswith("#")
        ]
        selectors = {(row[0], row[1], row[3]) for row in rows}
        for class_id in ("88", "89", "113", "114", "94", "95", "103", "110"):
            self.assertIn((class_id, "DAMAGE", "A"), selectors)


    def test_workflow_packages_v3_and_armor_tier_resources(self):
        workflow = (ROOT / ".github" / "workflows" / "compile-support-overlay.yml").read_text(encoding="utf-8")
        self.assertIn("--tier-map brains/highfive/src/main/resources/highfive-armor-set-tiers.tsv", workflow)
        self.assertIn("highfive-armor-set-preferences-v3.json", workflow)
        self.assertIn("highfive-armor-set-tiers.tsv", workflow)

if __name__ == "__main__":
    unittest.main()
