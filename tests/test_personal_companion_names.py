import importlib.util
import re
import unittest
from pathlib import Path
import xml.etree.ElementTree as ET


ROOT = Path(__file__).resolve().parents[1]
MODULE_PATH = ROOT / "integration" / "ct26_highfive" / "expand_personal_companion_roster.py"
SPEC = importlib.util.spec_from_file_location("companion_roster", MODULE_PATH)
roster = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(roster)


class PersonalCompanionNameTests(unittest.TestCase):
    def test_all_synthetic_names_fit_l2hub_character_name_rules(self):
        for class_id, (name, _role, _chain, _source_id) in roster.SYNTHETIC.items():
            with self.subTest(class_id=class_id, name=name):
                self.assertRegex(name, r"^[A-Za-z0-9]{1,16}$")

    def test_generated_xml_contains_only_valid_personal_names(self):
        omitted_synthetic_classes = {102, 104, 106}
        occurrences = {}
        templates = []
        for _key, _family, _label, class_id in roster.PROFILES:
            if class_id in omitted_synthetic_classes:
                continue
            index = occurrences.get(class_id, 0)
            occurrences[class_id] = index + 1
            name = f"Base{class_id}{index}"
            templates.append(
                f'<phantom name="{name}" role="DAMAGE" classes="{class_id}" '
                f'x="0" y="0" z="0"><gear grade="NONE" minLevel="1" /></phantom>'
            )

        result = roster.transform_xml("<list>" + "".join(templates) + "</list>")
        root = ET.fromstring(result)
        personal = [node for node in root.findall("phantom") if node.get("profile")]
        self.assertEqual(len(personal), len(roster.PROFILES))
        for node in personal:
            with self.subTest(profile=node.get("profile"), name=node.get("name")):
                self.assertRegex(node.get("name", ""), r"^[A-Za-z0-9]{1,16}$")

        generated = {node.get("profile"): node.get("name") for node in personal}
        self.assertEqual(generated["moonlight_sentinel"], "MoonSentinel")
        self.assertEqual(generated["elemental_master"], "ElementMaster")
        self.assertEqual(generated["shillien_templar"], "ShillienGuard")


if __name__ == "__main__":
    unittest.main()
