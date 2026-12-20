import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
TABLE = ROOT / "brains" / "highfive" / "src" / "main" / "resources" / "highfive-armor-set-preferences.tsv"


class ArmorSetPreferenceTests(unittest.TestCase):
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

    def test_current_companion_class_overrides_exist(self):
        rows = [
            line.split("|", 5)
            for line in TABLE.read_text(encoding="utf-8").splitlines()
            if line.strip() and not line.startswith("#")
        ]
        selectors = {(row[0], row[1], row[3]) for row in rows}
        for class_id in ("88", "89", "113", "114", "94", "95", "103", "110"):
            self.assertIn((class_id, "DAMAGE", "A"), selectors)


if __name__ == "__main__":
    unittest.main()
