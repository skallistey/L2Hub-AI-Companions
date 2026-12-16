import importlib.util
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parents[1] / "installer" / "install.py"
SPEC = importlib.util.spec_from_file_location("l2hub_ai_companions_installer", SCRIPT)
INSTALLER = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(INSTALLER)


class InstallerTests(unittest.TestCase):
    def make_l2hub(self, root: Path):
        (root / "launcher" / "l2hub").mkdir(parents=True)
        fixture = Path(__file__).resolve().parent / "fixtures" / "patching.py"
        (root / "launcher" / "l2hub" / "patching.py").write_bytes(fixture.read_bytes())
        (root / "phantoms" / "core").mkdir(parents=True)
        (root / "phantoms" / "ct26_highfive").mkdir(parents=True)
        source = (
            b"package org.l2jmobius.gameserver.managers.phantom;\n"
            b"class PhantomSupport {\n"
            b"\t\t\tfinal WorldObject target = monster.getTarget();\n"
            b"}\n"
        )
        (root / INSTALLER.SOURCE_RELATIVE).parent.mkdir(parents=True, exist_ok=True)
        (root / INSTALLER.SOURCE_RELATIVE).write_bytes(source)
        (root / "launcher" / "l2hub" / "builder.py").write_text("# fixture\n", encoding="utf-8")

    def test_install_and_uninstall(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self.make_l2hub(root)
            self.assertIn("Установлено", INSTALLER.install(root))
            self.assertTrue((root / INSTALLER.PATCH_RELATIVE).is_file())
            self.assertIn("удалён", INSTALLER.uninstall(root))
            self.assertFalse((root / INSTALLER.PATCH_RELATIVE).exists())

    def test_existing_different_patch_is_never_overwritten(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self.make_l2hub(root)
            target = root / INSTALLER.PATCH_RELATIVE
            target.parent.mkdir(parents=True)
            target.write_text("third-party patch", encoding="utf-8")
            with self.assertRaises(INSTALLER.InstallError):
                INSTALLER.install(root)
            self.assertEqual(target.read_text(encoding="utf-8"), "third-party patch")

    def test_modified_patch_is_not_removed(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self.make_l2hub(root)
            INSTALLER.install(root)
            target = root / INSTALLER.PATCH_RELATIVE
            target.write_bytes(target.read_bytes() + b"# local edit\n")
            with self.assertRaises(INSTALLER.InstallError):
                INSTALLER.uninstall(root)
            self.assertTrue(target.exists())

    def test_crlf_source_is_supported(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self.make_l2hub(root)
            source_path = root / INSTALLER.SOURCE_RELATIVE
            source_path.write_bytes(source_path.read_bytes().replace(b"\\n", b"\\r\\n"))
            self.assertIn("Проверка пройдена", INSTALLER.install(root, dry_run=True))
            self.assertFalse((root / INSTALLER.PATCH_RELATIVE).exists())

    def test_dry_run_does_not_write_files(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self.make_l2hub(root)
            self.assertIn("Проверка пройдена", INSTALLER.install(root, dry_run=True))
            self.assertFalse((root / INSTALLER.PATCH_RELATIVE).exists())
            self.assertFalse((root / INSTALLER.MANIFEST_RELATIVE).exists())

    def test_incompatible_source_is_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self.make_l2hub(root)
            (root / INSTALLER.SOURCE_RELATIVE).write_text("different version", encoding="utf-8")
            with self.assertRaises(INSTALLER.InstallError):
                INSTALLER.install(root)
            self.assertFalse((root / INSTALLER.PATCH_RELATIVE).exists())


if __name__ == "__main__":
    unittest.main()
