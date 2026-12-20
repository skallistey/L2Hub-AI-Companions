import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]


class PersonalConsumableEconomyTests(unittest.TestCase):
    def test_companion_consumables_are_bought_from_direct_gm_shop_adena_prices(self):
        source = (ROOT / "integration/ct26_highfive/native/PersonalCompanionConsumableEconomy.java").read_text(encoding="utf-8")
        self.assertIn("SHOT_LOW_WATER = 300", source)
        self.assertIn("SHOT_TARGET = 3000", source)
        self.assertIn("POTION_LOW_WATER = 10", source)
        self.assertIn("POTION_TARGET = 100", source)
        self.assertIn("HunterShopPrices.personalConsumablePrice(itemId)", source)
        self.assertIn("ItemProcessType.BUY", source)
        self.assertIn("PhantomCompat.reduceAdena", source)
        self.assertIn("PhantomCompat.addAdena", source)
        self.assertIn("NOTICE_INTERVAL_MS = 300000", source)

    def test_high_five_build_compiles_replacement_personal_companion_economy(self):
        workflow = (ROOT / ".github/workflows/compile-support-overlay.yml").read_text(encoding="utf-8")
        self.assertIn("PersonalCompanions.java", workflow)
        self.assertIn("HunterShopPrices.java", workflow)
        self.assertIn("PersonalCompanionConsumableEconomy.java", workflow)
        self.assertIn("if (!PersonalCompanions.personal(template))", workflow)


if __name__ == "__main__":
    unittest.main()
