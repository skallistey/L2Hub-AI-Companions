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
        with zipfile.ZipFile(self.package, "a") as z:
            z.writestr("libs/other.jar", b"tampered")
        with self.assertRaises(MOD.InstallError):
            MOD.load_package(self.package)

    def test_only_libs_jar_allowed(self):
        with self.assertRaises(MOD.InstallError):
            MOD.safe_rel("../config/server.ini")
        with self.assertRaises(MOD.InstallError):
            MOD.safe_rel("game/GameServer.jar")


if __name__ == "__main__":
    unittest.main()
