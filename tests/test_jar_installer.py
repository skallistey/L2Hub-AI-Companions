import importlib.util
import json
import tempfile
import unittest
import zipfile
import hashlib
from pathlib import Path

SCRIPT = Path(__file__).resolve().parents[1] / "installer" / "install_jars.py"
SPEC = importlib.util.spec_from_file_location("jar_installer", SCRIPT)
MOD = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MOD)


class JarInstallerTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.home = Path(self.tmp.name)
        profile = self.home / "profiles" / "ct26_highfive.json"
        profile.parent.mkdir()
        profile.write_text(json.dumps({"id": "ct26_highfive", "server": "servers/ct26_highfive/server"}))
        self.server = self.home / "servers/ct26_highfive/server"
        (self.server / "libs").mkdir(parents=True)
        (self.server / "game").mkdir()
        (self.server / "login").mkdir()
        (self.server / "libs/example.jar").write_bytes(b"original jar")
        self.package = self.home / "package.zip"
        payload = b"new jar"
        manifest = {"product": MOD.PROJECT, "target": MOD.CHRONICLE, "version": "test",
                    "files": [{"path": "libs/example.jar", "size": len(payload), "sha256": hashlib.sha256(payload).hexdigest()}]}
        with zipfile.ZipFile(self.package, "w") as z:
            z.writestr("manifest.json", json.dumps(manifest))
            z.writestr("libs/example.jar", payload)

    def tearDown(self):
        self.tmp.cleanup()

    def test_dry_run_and_install_and_rollback(self):
        self.assertIn("Проверка пройдена", MOD.install(self.home, self.package))
        self.assertEqual((self.server / "libs/example.jar").read_bytes(), b"original jar")
        self.assertIn("Установлено", MOD.install(self.home, self.package, confirm=True))
        self.assertEqual((self.server / "libs/example.jar").read_bytes(), b"new jar")
        self.assertIn("Проверка отката", MOD.rollback(self.home))
        self.assertIn("Откат выполнен", MOD.rollback(self.home, confirm=True))
        self.assertEqual((self.server / "libs/example.jar").read_bytes(), b"original jar")

    def test_modified_jar_blocks_rollback(self):
        MOD.install(self.home, self.package, confirm=True)
        (self.server / "libs/example.jar").write_bytes(b"changed after install")
        with self.assertRaises(MOD.InstallError):
            MOD.rollback(self.home, confirm=True)

    def test_bad_hash_rejected(self):
        bad = self.home / "bad-package.zip"
        manifest = {"product": MOD.PROJECT, "target": MOD.CHRONICLE, "version": "bad",
                    "files": [{"path": "libs/example.jar", "size": 7, "sha256": "0" * 64}]}
        with zipfile.ZipFile(bad, "w") as z:
            z.writestr("manifest.json", json.dumps(manifest))
            z.writestr("libs/example.jar", b"new jar")
        with self.assertRaises(MOD.InstallError):
            MOD.load_package(bad)

    def test_new_jar_is_removed_by_rollback(self):
        payload = b"additional jar"
        package = self.home / "new-jar.zip"
        manifest = {"product": MOD.PROJECT, "target": MOD.CHRONICLE, "version": "test",
                    "files": [{"path": "libs/added.jar", "size": len(payload),
                               "sha256": hashlib.sha256(payload).hexdigest()}]}
        with zipfile.ZipFile(package, "w") as z:
            z.writestr("manifest.json", json.dumps(manifest))
            z.writestr("libs/added.jar", payload)
        MOD.install(self.home, package, confirm=True)
        self.assertTrue((self.server / "libs/added.jar").is_file())
        MOD.rollback(self.home, confirm=True)
        self.assertFalse((self.server / "libs/added.jar").exists())

    def test_only_approved_jar_paths_allowed(self):
        self.assertEqual(MOD.safe_rel("libs/GameServer.jar").as_posix(), "libs/GameServer.jar")
        self.assertEqual(MOD.safe_rel("libs/example.jar").as_posix(), "libs/example.jar")
        with self.assertRaises(MOD.InstallError):
            MOD.safe_rel("../config/server.ini")
        with self.assertRaises(MOD.InstallError):
            MOD.safe_rel("game/LoginServer.jar")
        with self.assertRaises(MOD.InstallError):
            MOD.safe_rel("game/data/server.ini")

    def test_game_server_core_install_requires_matching_original_and_rolls_back(self):
        original = b"original GameServer.jar"
        patched = b"patched GameServer.jar"
        target = self.server / "libs/GameServer.jar"
        target.write_bytes(original)
        package = self.home / "core-package.zip"
        manifest = {
            "product": MOD.PROJECT,
            "target": MOD.CHRONICLE,
            "version": "core-test",
            "files": [{
                "path": "libs/GameServer.jar",
                "size": len(patched),
                "sha256": hashlib.sha256(patched).hexdigest(),
                "expected_original_sha256": hashlib.sha256(original).hexdigest()
            }]
        }
        with zipfile.ZipFile(package, "w") as z:
            z.writestr("manifest.json", json.dumps(manifest))
            z.writestr("libs/GameServer.jar", patched)

        self.assertIn("Проверка пройдена", MOD.install(self.home, package))
        self.assertEqual(target.read_bytes(), original)
        self.assertIn("Установлено", MOD.install(self.home, package, confirm=True))
        self.assertEqual(target.read_bytes(), patched)
        self.assertIn("Откат выполнен", MOD.rollback(self.home, confirm=True))
        self.assertEqual(target.read_bytes(), original)

    def test_game_server_core_rejects_wrong_base_build(self):
        original = b"some other GameServer.jar"
        patched = b"patched GameServer.jar"
        (self.server / "libs/GameServer.jar").write_bytes(original)
        package = self.home / "wrong-base.zip"
        manifest = {
            "product": MOD.PROJECT,
            "target": MOD.CHRONICLE,
            "version": "core-test",
            "files": [{
                "path": "libs/GameServer.jar",
                "size": len(patched),
                "sha256": hashlib.sha256(patched).hexdigest(),
                "expected_original_sha256": hashlib.sha256(b"expected original").hexdigest()
            }]
        }
        with zipfile.ZipFile(package, "w") as z:
            z.writestr("manifest.json", json.dumps(manifest))
            z.writestr("libs/GameServer.jar", patched)
        with self.assertRaises(MOD.InstallError):
            MOD.install(self.home, package, confirm=True)
        self.assertEqual((self.server / "libs/GameServer.jar").read_bytes(), original)


if __name__ == "__main__":
    unittest.main()
