import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]


class PersonalConsumableEconomyTests(unittest.TestCase):
    def test_automatic_companion_consumables_use_native_multisell_without_free_grants(self):
        economy = (ROOT / "integration/ct26_highfive/native/PersonalCompanionConsumableEconomy.java").read_text(encoding="utf-8")
        shop = (ROOT / "integration/ct26_highfive/native/PersonalCompanionLiveShop.java").read_text(encoding="utf-8")

        self.assertIn("static boolean replenish(Player player, int shotItemId, long now)", economy)
        self.assertIn("SHOT_LOW = 300", economy)
        self.assertIn("SHOT_TARGET = 3000", economy)
        self.assertIn("POTION_LOW = 10", economy)
        self.assertIn("POTION_TARGET = 100", economy)
        self.assertIn("PersonalCompanionLiveShop.buy(player, itemId, packs)", economy)
        self.assertIn("new MultiSellChoose()", shop)
        self.assertIn("runImpl.invoke(packet)", shop)
        self.assertIn("GmShopEnchantPolicy.filter(prepared, player)", shop)
        self.assertIn("synchronized (player)", shop)
        self.assertIn("PURCHASE_COOLDOWNS.get(cooldownKey)", shop)
        self.assertNotIn("PURCHASE_COOLDOWNS.put(cooldownKey, now)", shop)
        self.assertNotIn("PhantomCompat.addItem", economy)
        self.assertNotIn("PhantomCompat.reduceAdena", economy)

    def test_personal_junk_sale_is_selected_companion_only_and_uses_strict_allowlist(self):
        sale = (ROOT / "integration/ct26_highfive/native/PersonalCompanionJunkSale.java").read_text(encoding="utf-8")
        memo = (ROOT / "integration/ct26_highfive/communityboard/MemoBoard.java").read_text(encoding="utf-8")

        self.assertIn('PersonalCompanionJunkSale.sell(player, selected)', memo)
        self.assertIn('"Продай мусор", "selljunk"', memo)
        self.assertIn('ItemProcessType.SELL', sale)
        self.assertIn('PhantomCompat.addAdena', sale)
        self.assertIn("allowNameEndsWith", sale)
        self.assertIn("scroll of escape", sale)
        self.assertIn("allowNameContains", sale)
        self.assertIn("excludeIfArcherNameContains", sale)
        self.assertIn("denyNameContains", sale)
        self.assertIn("recipe", sale)
        self.assertIn("кристалл", sale)

    def test_high_five_build_compiles_live_shop_helper_and_personal_economy(self):
        workflow = (ROOT / ".github/workflows/compile-support-overlay.yml").read_text(encoding="utf-8")
        self.assertIn("PersonalCompanions.java", workflow)
        self.assertIn("HunterShopPrices.java", workflow)
        self.assertIn("PersonalCompanionConsumableEconomy.java", workflow)
        self.assertIn("PersonalCompanionLiveShop.java", workflow)
        self.assertIn("if (!PersonalCompanions.personal(template))", workflow)


if __name__ == "__main__":
    unittest.main()
