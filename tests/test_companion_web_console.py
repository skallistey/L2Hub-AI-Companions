import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]


class CompanionWebConsoleTests(unittest.TestCase):
    def test_console_has_navigation_for_all_major_sections(self):
        html = (ROOT / "integration/ct26_highfive/web/index.html").read_text(encoding="utf-8")
        for section in ("dashboard", "companions", "economy", "gm"):
            self.assertIn(f'data-page="{section}"', html)
            self.assertIn(f'id="page-{section}"', html)
        self.assertNotIn('data-page="phantoms"', html)
        self.assertNotIn('id="page-phantoms"', html)

    def test_live_phantom_and_read_only_economy_views_use_server_api(self):
        html = (ROOT / "integration/ct26_highfive/web/index.html").read_text(encoding="utf-8")
        api = (ROOT / "integration/ct26_highfive/native/CompanionWebApi.java").read_text(encoding="utf-8")
        self.assertNotIn("api('/api/phantoms')", html)
        self.assertIn('Только текущая группа', html)
        self.assertIn('shopCompanion', html)
        self.assertIn('transferTarget', html)
        self.assertIn("api('/api/economy')", html)
        self.assertIn('"/api/phantoms"', api)
        self.assertIn('"/api/economy"', api)
        self.assertIn("ledgerAvailable", api)
        self.assertIn("purchasesAvailable", api)
        self.assertIn("p.getAdena()", api)

    def test_junk_sale_uses_live_owner_and_persists_a_transaction(self):
        html = (ROOT / "integration/ct26_highfive/web/index.html").read_text(encoding="utf-8")
        api = (ROOT / "integration/ct26_highfive/native/CompanionWebApi.java").read_text(encoding="utf-8")
        self.assertIn("/sell-junk", html)
        self.assertIn("api('/api/transactions')", html)
        self.assertIn('"/api/transactions"', api)
        self.assertIn('PersonalCompanionJunkSale.sell(owner, name)', api)
        self.assertIn("ownerOf(template)", api)
        self.assertIn("transactions.jsonl", api)
        self.assertIn(".l2hub-web-console", api)
        self.assertIn("adenaBefore", api)
        self.assertIn("adenaAfter", api)
        self.assertIn("transactions.archive.jsonl", api)
        self.assertIn("events.archive.jsonl", api)
        self.assertIn("records.size() > 50", api)
        self.assertIn("readRecentJournal", api)
        self.assertIn("Files.writeString(archive", api)

    def test_gm_shop_purchase_uses_native_multisell_transaction(self):
        api = (ROOT / "integration/ct26_highfive/native/CompanionWebApi.java").read_text(encoding="utf-8")
        shop = (ROOT / "integration/ct26_highfive/native/PersonalCompanionLiveShop.java").read_text(encoding="utf-8")
        economy = (ROOT / "integration/ct26_highfive/native/PersonalCompanionConsumableEconomy.java").read_text(encoding="utf-8")
        html = (ROOT / "integration/ct26_highfive/web/index.html").read_text(encoding="utf-8")
        self.assertIn("/api/shop/offers", api)
        self.assertIn("/buy", html)
        self.assertIn("new MultiSellChoose()", shop)
        self.assertIn("runImpl.invoke(packet)", shop)
        self.assertIn("new PreparedListContainer(list, false, player, null)", shop)
        self.assertIn("GmShopEnchantPolicy.filter(prepared, null)", shop)
        self.assertIn("PURCHASE_COOLDOWNS.get(cooldownKey)", shop)
        self.assertIn("PURCHASE_COOLDOWNS.put(cooldownKey, System.currentTimeMillis())", shop)
        self.assertIn("PersonalCompanionLiveShop.buy(player, itemId, packs)", economy)
        self.assertIn("totalAdenaSpent", api)
        self.assertIn("unitPrice", api)
        self.assertIn("adenaBefore", api)
        self.assertIn("adenaAfter", api)

    def test_gm_console_uses_native_handler_and_server_access_checks(self):
        html = (ROOT / "integration/ct26_highfive/web/index.html").read_text(encoding="utf-8")
        api = (ROOT / "integration/ct26_highfive/native/CompanionWebApi.java").read_text(encoding="utf-8")
        self.assertIn("/api/gm/execute", html)
        self.assertIn("/api/gm/online", html)
        self.assertIn("AdminCommandHandler.getInstance().onCommand(gm, normalizedCommand, true)", api)
        self.assertIn("AdminData.getInstance().hasAccess(commandKey, gm.getAccessLevel())", api)
        self.assertIn("gm.isGM()", api)
        self.assertIn("commandKey.startsWith(\"admin_\")", api)

    def test_sse_push_is_used_instead_of_browser_polling(self):
        html = (ROOT / "integration/ct26_highfive/web/index.html").read_text(encoding="utf-8")
        api = (ROOT / "integration/ct26_highfive/native/CompanionWebApi.java").read_text(encoding="utf-8")
        self.assertIn("new EventSource", html)
        self.assertIn('http.createContext("/api/events"', api)
        self.assertIn("publishEvent", api)
        self.assertIn("publishCompanionSnapshot", api)
        self.assertIn("phantom-status", api)
        self.assertNotIn("setInterval(load,30000)", html)


if __name__ == "__main__":
    unittest.main()
