import importlib.util
import json
import tempfile
import unittest
import zipfile
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
MODULE_PATH = ROOT / "installer" / "install_jars.py"
SPEC = importlib.util.spec_from_file_location("install_jars_upgrade", MODULE_PATH)
INSTALLER = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(INSTALLER)


class UpgradedL2HubBaseTests(unittest.TestCase):
    def make_home(self, root: Path):
        home = root / "home"
        server = home / "servers" / "ct26_highfive" / "server"
        (home / "profiles").mkdir(parents=True)
        (home / "profiles" / "ct26_highfive.json").write_text(
            json.dumps({"id": "ct26_highfive", "server": "servers/ct26_highfive/server"}),
            encoding="utf-8",
        )
        (server / "libs").mkdir(parents=True)
        (server / "game" / "data").mkdir(parents=True)
        (server / "login").mkdir(parents=True)
        return home, server

    def make_package(self, root: Path, base_jar: bytes, base_xml: bytes):
        new_jar = b"new-overlay-game-server"
        new_xml = b"new-companion-xml"
        entries = [
            ("libs/GameServer.jar", base_jar, new_jar),
            ("game/data/L2HubPhantoms.xml", base_xml, new_xml),
        ]
        manifest = {
            "product": INSTALLER.PROJECT,
            "target": INSTALLER.CHRONICLE,
            "version": "0.5.1-alpha",
            "files": [
                {
                    "path": name,
                    "sha256": INSTALLER.digest(patched),
                    "size": len(patched),
                    "expected_original_sha256": INSTALLER.digest(base),
                }
                for name, base, patched in entries
            ],
        }
        package = root / "companion-package.zip"
        with zipfile.ZipFile(package, "w", zipfile.ZIP_DEFLATED) as archive:
            archive.writestr("manifest.json", json.dumps(manifest))
            for name, _base, patched in entries:
                archive.writestr(name, patched)
        return package, new_jar, new_xml

    def make_stale_install_state(self, server: Path, current_jar: bytes, current_xml: bytes):
        old_base_jar = b"previous-l2hub-game-server"
        old_base_xml = b"previous-l2hub-phantom-xml"
        old_patched_jar = b"previous-overlay-game-server"
        old_patched_xml = b"previous-overlay-phantom-xml"
        backup = server / INSTALLER.STATE_DIR / "backups" / "previous-install"
        (backup / "libs").mkdir(parents=True)
        (backup / "game" / "data").mkdir(parents=True)
        (backup / "libs" / "GameServer.jar").write_bytes(old_base_jar)
        (backup / "game" / "data" / "L2HubPhantoms.xml").write_bytes(old_base_xml)

        (server / "libs" / "GameServer.jar").write_bytes(current_jar)
        (server / "game" / "data" / "L2HubPhantoms.xml").write_bytes(current_xml)
        state = {
            "product": INSTALLER.PROJECT,
            "target": INSTALLER.CHRONICLE,
            "version": "0.4.3-alpha",
            "backup": "backups/previous-install",
            "files": [
                {
                    "path": "libs/GameServer.jar",
                    "existed": True,
                    "old_sha256": INSTALLER.digest(old_base_jar),
                    "new_sha256": INSTALLER.digest(old_patched_jar),
                },
                {
                    "path": "game/data/L2HubPhantoms.xml",
                    "existed": True,
                    "old_sha256": INSTALLER.digest(old_base_xml),
                    "new_sha256": INSTALLER.digest(old_patched_xml),
                },
            ],
        }
        state_path = server / INSTALLER.STATE_FILE
        state_path.parent.mkdir(parents=True, exist_ok=True)
        state_path.write_text(json.dumps(state), encoding="utf-8")
        return state_path, backup

    def test_adopts_exact_new_l2hub_base_and_archives_old_overlay_state(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            home, server = self.make_home(root)
            new_base_jar = b"L2Hub-1.2.26-GameServer"
            new_base_xml = b"L2Hub-1.2.26-Phantoms"
            package, new_jar, new_xml = self.make_package(root, new_base_jar, new_base_xml)
            state_path, old_backup = self.make_stale_install_state(server, new_base_jar, new_base_xml)

            preview = INSTALLER.install(home, package, confirm=False)
            self.assertIn("новая чистая основа L2Hub", preview)
            self.assertTrue(state_path.exists())
            self.assertEqual((server / "libs" / "GameServer.jar").read_bytes(), new_base_jar)

            result = INSTALLER.install(home, package, confirm=True)
            self.assertIn("Установлено: 0.5.1-alpha", result)
            self.assertEqual((server / "libs" / "GameServer.jar").read_bytes(), new_jar)
            self.assertEqual((server / "game" / "data" / "L2HubPhantoms.xml").read_bytes(), new_xml)
            self.assertTrue(old_backup.exists())
            archived = list((server / INSTALLER.STATE_DIR / "superseded").glob("installed-jars-*.json"))
            self.assertEqual(len(archived), 1)
            active = json.loads(state_path.read_text(encoding="utf-8"))
            self.assertEqual(active["version"], "0.5.1-alpha")
            new_backup = server / INSTALLER.STATE_DIR / active["backup"]
            self.assertEqual((new_backup / "libs" / "GameServer.jar").read_bytes(), new_base_jar)
            self.assertEqual((new_backup / "game" / "data" / "L2HubPhantoms.xml").read_bytes(), new_base_xml)

    def test_refuses_to_adopt_unrecognized_or_modified_server_files(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            home, server = self.make_home(root)
            new_base_jar = b"L2Hub-1.2.26-GameServer"
            new_base_xml = b"L2Hub-1.2.26-Phantoms"
            package, _new_jar, _new_xml = self.make_package(root, new_base_jar, new_base_xml)
            state_path, _backup = self.make_stale_install_state(server, b"unrecognized-game-server", new_base_xml)

            with self.assertRaises(INSTALLER.InstallError):
                INSTALLER.install(home, package, confirm=True)
            self.assertTrue(state_path.exists())
            self.assertEqual((server / "libs" / "GameServer.jar").read_bytes(), b"unrecognized-game-server")


if __name__ == "__main__":
    unittest.main()
