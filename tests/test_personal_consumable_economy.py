import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]


class PersonalConsumableEconomyTests(unittest.TestCase):
    def test_companion_consumables_use_loaded_gm_shop_multisells_and_own_adena(self):
        economy = (ROOT / "integration/ct26_highfive/native/PersonalCompanionConsumableEconomy.java").read_text(encoding="utf-8")
        shop = (ROOT / "integration/ct26_highfive/native/PersonalCompanionLiveShop.java").read_text(encoding="utf-8")

        self.assertIn("SHOT_LOW_WATER = 300", economy)
        self.assertIn("SHOT_TARGET = 3000", economy)
        self.assertIn("POTION_LOW_WATER = 10", economy)
        self.assertIn("POTION_TARGET = 100", economy)
        self.assertIn("PersonalCompanionLiveShop.find(itemId)", economy)
        self.assertNotIn("HunterShopPrices.personalConsumablePrice", economy)
        self.assertIn("ItemProcessType.BUY", economy)
        self.assertIn("PhantomCompat.reduceAdena", economy)
        self.assertIn("PhantomCompat.addItem", economy)
        self.assertIn("PhantomCompat.addAdena", economy)
        self.assertIn("NOTICE_INTERVAL_MS = 300000", economy)

        self.assertIn("MultisellData.getInstance()", shop)
        self.assertIn("multisell.getList(listId)", shop)
        self.assertIn("list.isNpcAllowed(GM_SHOP_NPC)", shop)
        self.assertIn("PhantomCompat.gmShopSells(listId, productId)", shop)
        self.assertIn("cost.getItemId() != ADENA", shop)
        self.assertIn("validateWeight(weight)", shop)
        self.assertIn("validateCapacity(slots)", shop)
        self.assertIn('"data/multisell/custom"', shop)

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
