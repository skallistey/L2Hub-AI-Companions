import hashlib
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "installer"))
import app


class UpdaterTests(unittest.TestCase):
    def test_current_updater_version_is_1_0_2_1(self):
        self.assertEqual(app.APP_VERSION, "1.0.2.1")
        self.assertGreater(app.version_key("1.0.2.1"), app.version_key("1.0.2"))

    def test_semver_orders_prerelease_before_final(self):
        self.assertLess(app.version_key("1.0.0-alpha"), app.version_key("1.0.0"))
        self.assertLess(app.version_key("1.0.0"), app.version_key("1.0.1"))
        self.assertLess(app.version_key("0.9.9"), app.version_key("1.0.0-alpha"))

    def test_manifest_requires_product_versions_urls_and_hashes(self):
        digest = "a" * 64
        manifest = {
            "product": app.PRODUCT,
            "app_version": "1.0.1-alpha",
            "app_url": "https://github.com/example/app.exe",
            "app_sha256": digest,
            "component_version": "0.4.3-alpha",
            "component_url": "https://github.com/example/components.zip",
            "component_sha256": digest,
        }
        self.assertEqual(app.validate_manifest(manifest), manifest)

    def test_manifest_rejects_non_https_asset(self):
        digest = "a" * 64
        manifest = {
            "product": app.PRODUCT,
            "app_version": "1.0.1-alpha",
            "app_url": "http://example/app.exe",
            "app_sha256": digest,
            "component_version": "0.4.3-alpha",
            "component_url": "https://example/components.zip",
            "component_sha256": digest,
        }
        with self.assertRaises(ValueError):
            app.validate_manifest(manifest)

    def test_manifest_rejects_wrong_product_and_bad_hash(self):
        digest = "a" * 64
        manifest = {
            "product": "Other app",
            "app_version": "1.0.1",
            "app_url": "https://example/app.exe",
            "app_sha256": digest,
            "component_version": "0.4.3",
            "component_url": "https://example/components.zip",
            "component_sha256": "bad",
        }
        with self.assertRaises(ValueError):
            app.validate_manifest(manifest)


if __name__ == "__main__":
    unittest.main()
