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

    def test_new_version_automatically_restores_previous_base_then_installs(self):
        original = b"pristine server jar"
        first = b"version one"
        second = b"version two"
        target = self.server / "libs/example.jar"
        target.write_bytes(original)

        def make_package(path, version, payload):
            manifest = {
                "product": MOD.PROJECT, "target": MOD.CHRONICLE, "version": version,
                "files": [{
                    "path": "libs/example.jar", "size": len(payload),
                    "sha256": hashlib.sha256(payload).hexdigest(),
                    "expected_original_sha256": hashlib.sha256(original).hexdigest(),
                }],
            }
            with zipfile.ZipFile(path, "w") as z:
                z.writestr("manifest.json", json.dumps(manifest))
                z.writestr("libs/example.jar", payload)

        first_package = self.home / "v1.zip"
        second_package = self.home / "v2.zip"
        make_package(first_package, "1.0", first)
        make_package(second_package, "2.0", second)

        MOD.install(self.home, first_package, confirm=True)
        self.assertEqual(target.read_bytes(), first)
        preview = MOD.install(self.home, second_package, confirm=False)
        self.assertIn("автоматически восстановит", preview)
        self.assertEqual(target.read_bytes(), first)
        result = MOD.install(self.home, second_package, confirm=True)
        self.assertIn("Установлено: 2.0", result)
        self.assertEqual(target.read_bytes(), second)
        self.assertEqual(json.loads((self.server / MOD.STATE_FILE).read_text())["version"], "2.0")

        # The ordinary manual rollback remains available after an automatic upgrade.
        MOD.rollback(self.home, confirm=True)
        self.assertEqual(target.read_bytes(), original)

    def test_upgrade_refuses_modified_previous_install(self):
        original = b"pristine"
        first = b"installed v1"
        target = self.server / "libs/example.jar"
        target.write_bytes(original)

        def package(path, version, payload):
            manifest = {
                "product": MOD.PROJECT, "target": MOD.CHRONICLE, "version": version,
                "files": [{
                    "path": "libs/example.jar", "size": len(payload),
                    "sha256": hashlib.sha256(payload).hexdigest(),
                    "expected_original_sha256": hashlib.sha256(original).hexdigest(),
                }],
            }
            with zipfile.ZipFile(path, "w") as z:
                z.writestr("manifest.json", json.dumps(manifest))
                z.writestr("libs/example.jar", payload)

        v1 = self.home / "v1.zip"
        v2 = self.home / "v2.zip"
        package(v1, "1.0", first)
        package(v2, "2.0", b"installed v2")
        MOD.install(self.home, v1, confirm=True)
        target.write_bytes(b"manual user change")
        with self.assertRaises(MOD.InstallError):
            MOD.install(self.home, v2, confirm=True)
        self.assertEqual(target.read_bytes(), b"manual user change")

    def test_only_approved_package_paths_allowed(self):
        self.assertEqual(MOD.safe_rel("libs/GameServer.jar").as_posix(), "libs/GameServer.jar")
        self.assertEqual(MOD.safe_rel("libs/example.jar").as_posix(), "libs/example.jar")
        self.assertEqual(MOD.safe_rel("game/data/L2HubPhantoms.xml").as_posix(), "game/data/L2HubPhantoms.xml")
        with self.assertRaises(MOD.InstallError):
            MOD.safe_rel("../config/server.ini")
        with self.assertRaises(MOD.InstallError):
            MOD.safe_rel("game/LoginServer.jar")
        with self.assertRaises(MOD.InstallError):
            MOD.safe_rel("game/data/server.ini")


    def test_companion_data_is_installed_and_rolled_back_with_game_server(self):
        data_dir = self.server / "game/data"
        data_dir.mkdir(parents=True)
        original_jar = b"original GameServer.jar"
        patched_jar = b"patched GameServer.jar"
        original_xml = b"<list><phantom name='old'/></list>"
        patched_xml = b"<list><phantom name='new' profile='new_class'/></list>"
        jar_target = self.server / "libs/GameServer.jar"
        xml_target = data_dir / "L2HubPhantoms.xml"
        jar_target.write_bytes(original_jar)
        xml_target.write_bytes(original_xml)
        package = self.home / "all-professions.zip"
        files = [
            {"path": "libs/GameServer.jar", "size": len(patched_jar),
             "sha256": hashlib.sha256(patched_jar).hexdigest(),
             "expected_original_sha256": hashlib.sha256(original_jar).hexdigest()},
            {"path": "game/data/L2HubPhantoms.xml", "size": len(patched_xml),
             "sha256": hashlib.sha256(patched_xml).hexdigest(),
             "expected_original_sha256": hashlib.sha256(original_xml).hexdigest()},
        ]
        with zipfile.ZipFile(package, "w") as z:
            z.writestr("manifest.json", json.dumps({
                "product": MOD.PROJECT, "target": MOD.CHRONICLE,
                "version": "all-professions-test", "files": files}))
            z.writestr("libs/GameServer.jar", patched_jar)
            z.writestr("game/data/L2HubPhantoms.xml", patched_xml)

        self.assertIn("Проверка пройдена", MOD.install(self.home, package))
        self.assertEqual(jar_target.read_bytes(), original_jar)
        self.assertEqual(xml_target.read_bytes(), original_xml)
        self.assertIn("Установлено", MOD.install(self.home, package, confirm=True))
        self.assertEqual(jar_target.read_bytes(), patched_jar)
        self.assertEqual(xml_target.read_bytes(), patched_xml)
        self.assertIn("Проверка отката", MOD.rollback(self.home))
        self.assertIn("Откат выполнен", MOD.rollback(self.home, confirm=True))
        self.assertEqual(jar_target.read_bytes(), original_jar)
        self.assertEqual(xml_target.read_bytes(), original_xml)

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


    def test_community_board_memo_script_is_installed_and_rolled_back(self):
        relative = "game/data/scripts/handlers/bypass/communityboard/MemoBoard.java"
        target = self.server / relative
        target.parent.mkdir(parents=True)
        original = b"original MemoBoard handler"
        replacement = b"personal companions MemoBoard handler"
        target.write_bytes(original)
        package = self.home / "memo-board.zip"
        manifest = {
            "product": MOD.PROJECT,
            "target": MOD.CHRONICLE,
            "version": "memo-board-test",
            "files": [{
                "path": relative,
                "size": len(replacement),
                "sha256": hashlib.sha256(replacement).hexdigest(),
                "expected_original_sha256": None,
            }],
        }
        with zipfile.ZipFile(package, "w") as z:
            z.writestr("manifest.json", json.dumps(manifest))
            z.writestr(relative, replacement)

        self.assertIn("Проверка пройдена", MOD.install(self.home, package))
        self.assertEqual(target.read_bytes(), original)
        MOD.install(self.home, package, confirm=True)
        self.assertEqual(target.read_bytes(), replacement)
        self.assertIn("Проверка отката", MOD.rollback(self.home))
        MOD.rollback(self.home, confirm=True)
        self.assertEqual(target.read_bytes(), original)


if __name__ == "__main__":
    unittest.main()
