import importlib.util
import re
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parents[1] / "integration" / "ct26_highfive" / "expand_personal_companion_roster.py"
SPEC = importlib.util.spec_from_file_location("companion_roster", SCRIPT)
ROSTER = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(ROSTER)


class CompanionRosterTests(unittest.TestCase):
    def test_all_high_five_third_professions_are_catalogued(self):
        class_ids = {class_id for _, _, _, class_id in ROSTER.PROFILES}
        expected = set(range(88, 119)) | {131, 132, 133, 134, 136}
        self.assertEqual(class_ids, expected)
        self.assertEqual(len(class_ids), 36)
        self.assertEqual(len(ROSTER.PROFILES), 38)  # two extra Hierophant name variants

    def test_fortune_seeker_does_not_promote_hunter_template(self):
        nodes = []
        for key, _, _, class_id in ROSTER.PROFILES:
            if class_id == 118:
                continue
            if class_id in ROSTER.SYNTHETIC:
                continue
            nodes.append(
                f'<phantom name="Companion{class_id}" role="DAMAGE" female="false" '
                f'face="0" hairStyle="0" hairColor="0" classes="{class_id}" x="1" y="2" z="3">'
                '<gear grade="NONE" minLevel="1" rhand="1" /></phantom>'
            )
        nodes.append(
            '<phantom name="HunterFortune" kind="hunter" role="DAMAGE" female="false" '
            'face="0" hairStyle="0" hairColor="0" classes="53,56,57,118" x="1" y="2" z="3">'
            '<gear grade="NONE" minLevel="1" rhand="1" /></phantom>'
        )
        source = "<list>" + "".join(nodes) + "</list>"
        result = ROSTER.transform_xml(source)
        hunter_opening = re.search(r'<phantom\b[^>]*name="HunterFortune"[^>]*>', result).group(0)
        self.assertNotIn('profile="fortune_seeker"', hunter_opening)
        personal = re.search(r'<phantom\b[^>]*profile="fortune_seeker"[^>]*>', result)
        self.assertIsNotNone(personal)
        self.assertIn('name="FortuneSeekerAI"', personal.group(0))
        self.assertNotIn('kind="hunter"', personal.group(0))

    def test_synthetic_professions_use_real_high_five_parent_chains(self):
        for class_id, (_, _, chain, _) in ROSTER.SYNTHETIC.items():
            self.assertEqual(tuple(map(int, chain.split(","))), ROSTER.EXPECTED_CLASS_CHAINS[class_id])

    def test_xml_expansion_emits_correct_class_progression(self):
        synthetic_ids = set(ROSTER.SYNTHETIC)
        templates = []
        seen_98 = 0
        for _, _, _, class_id in ROSTER.PROFILES:
            if class_id in synthetic_ids:
                continue
            if class_id == 98:
                seen_98 += 1
                if seen_98 > 3:
                    continue
            templates.append(
                f'<phantom name="Template{class_id}_{seen_98}" role="DAMAGE" female="false" '
                f'face="0" hairStyle="0" hairColor="0" classes="{class_id}" x="1" y="2" z="3">'
                '<gear grade="NONE" minLevel="1" rhand="1" /></phantom>'
            )
        source = "<list>" + "".join(templates) + "</list>"
        result = ROSTER.transform_xml(source)
        emitted = {}
        for opening in re.findall(r'<phantom\b[^>]*>', result):
            attrs = ROSTER.attrs(opening)
            chain = tuple(map(int, attrs["classes"].split(",")))
            class_id = chain[-1]
            if class_id in ROSTER.EXPECTED_CLASS_CHAINS:
                emitted[class_id] = chain
        self.assertEqual(emitted, ROSTER.EXPECTED_CLASS_CHAINS)


if __name__ == "__main__":
    unittest.main()
