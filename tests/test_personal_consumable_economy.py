import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]


class PersonalConsumableEconomyTests(unittest.TestCase):
    def test_automatic_companion_item_grants_are_disabled_until_native_multisell_purchase(self):
        economy = (ROOT / "integration/ct26_highfive/native/PersonalCompanionConsumableEconomy.java").read_text(encoding="utf-8")

        self.assertIn("Automatic inventory grants are intentionally disabled", economy)
        self.assertIn("native High Five multisell purchase path", economy)
        self.assertIn("static boolean replenish(Player player, int shotItemId, long now)", economy)
        self.assertIn("return false;", economy)
        self.assertNotIn("PhantomCompat.addItem", economy)
        self.assertNotIn("PhantomCompat.reduceAdena", economy)

    def test_personal_junk_sale_is_selected_companion_only_and_uses_strict_allowlist(self):
        sale = (ROOT / "integration/ct26_highfive/native/PersonalCompanionJunkSale.java").read_text(encoding="utf-8")
        memo = (ROOT / "integration/ct26_highfive/communityboard/MemoBoard.java").read_text(encoding="utf-8")

        self.assertIn('PersonalCompanionJunkSale.sell(player, selected)', memo)
        self.assertIn('"Продай мусор", "selljunk"', memo)
        self.assertIn('ItemProcessType.SELL', sale)
        self.assertIn('PhantomCompat.addAdena', sale)
        self.assertIn('name.contains(" part")', sale)
        self.assertIn('name.contains("scroll of escape")', sale)
        self.assertIn('name.contains("arrow")', sale)
        self.assertIn('return !archer;', sale)
        for forbidden in ('"recipe"', '"кристалл"', '"crystal"', '"ore"', '"leather"',
                          '"bone"', '"thread"', '"coal"', '"fiber"', '"ingot"', '"gemstone"'):
            self.assertIn(forbidden, sale)

    def test_high_five_build_compiles_live_shop_helper_and_personal_economy(self):
        workflow = (ROOT / ".github/workflows/compile-support-overlay.yml").read_text(encoding="utf-8")
        self.assertIn("PersonalCompanions.java", workflow)
        self.assertIn("HunterShopPrices.java", workflow)
        self.assertIn("PersonalCompanionConsumableEconomy.java", workflow)
        self.assertIn("PersonalCompanionLiveShop.java", workflow)
        self.assertIn("if (!PersonalCompanions.personal(template))", workflow)


if __name__ == "__main__":
    unittest.main()
