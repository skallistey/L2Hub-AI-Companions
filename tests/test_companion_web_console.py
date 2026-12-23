import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]


class CompanionWebConsoleTests(unittest.TestCase):
    def test_console_has_navigation_for_all_major_sections(self):
        html = (ROOT / "integration/ct26_highfive/web/index.html").read_text(encoding="utf-8")
        for section in ("dashboard", "companions", "phantoms", "economy", "gm"):
            self.assertIn(f'data-page="{section}"', html)
            self.assertIn(f'id="page-{section}"', html)

    def test_live_phantom_and_read_only_economy_views_use_server_api(self):
        html = (ROOT / "integration/ct26_highfive/web/index.html").read_text(encoding="utf-8")
        api = (ROOT / "integration/ct26_highfive/native/CompanionWebApi.java").read_text(encoding="utf-8")
        self.assertIn("api('/api/phantoms')", html)
        self.assertIn("api('/api/economy')", html)
        self.assertIn('"/api/phantoms"', api)
        self.assertIn('"/api/economy"', api)
        self.assertIn("ledgerAvailable", api)
        self.assertIn("purchasesAvailable", api)
        self.assertIn("p.getAdena()", api)

    def test_unimplemented_privileged_actions_are_not_faked_in_web_ui(self):
        html = (ROOT / "integration/ct26_highfive/web/index.html").read_text(encoding="utf-8")
        self.assertIn("Штатные GM-команды", html)
        self.assertIn("не имеет безопасного вызова штатного GM command handler", html)
        self.assertIn("Покупки", html)
        self.assertIn("не подключена", html.lower())


if __name__ == "__main__":
    unittest.main()
