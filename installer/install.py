#!/usr/bin/env python3
"""Safe installer for the L2Hub AI Companions High Five alpha patch."""
from __future__ import annotations
import argparse
import hashlib
import importlib.util
import json
import sys
from pathlib import Path

PROJECT_ROOT = Path(__file__).resolve().parents[1]
PATCH_SOURCE = PROJECT_ROOT / "integration" / "ct26_highfive" / "patches" / "0001-support-danger.patch"
PATCH_NAME = "AICompanions-0001-support-danger.patch"
PATCH_RELATIVE = Path("patches") / "ct26_highfive" / PATCH_NAME
SOURCE_RELATIVE = Path("phantoms") / "core" / "java" / "org" / "l2jmobius" / "gameserver" / "managers" / "phantom" / "PhantomSupport.java"
OLD_LINE = b"final WorldObject target = monster.getTarget();"
NEW_LINE = b"final WorldObject target = PhantomHunterOutfit.victimOf(monster);"
PATCH_TARGET = Path("java") / "org" / "l2jmobius" / "gameserver" / "managers" / "phantom" / "PhantomSupport.java"
MANIFEST_RELATIVE = Path(".l2hub-ai-companions") / "install-manifest.json"


class InstallError(RuntimeError):
    pass


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def load_engine(root: Path):
    engine_path = root / "launcher" / "l2hub" / "patching.py"
    if not engine_path.is_file():
        raise InstallError("Не найден launcher/l2hub/patching.py. Укажите корень исходников L2Hub.")
    spec = importlib.util.spec_from_file_location("l2hub_ai_companions_patching", engine_path)
    if spec is None or spec.loader is None:
        raise InstallError("Не удалось загрузить штатный движок патчей L2Hub.")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def patch_bytes_for_source(source: bytes) -> bytes:
    if not PATCH_SOURCE.is_file():
        raise InstallError(f"В комплекте отсутствует патч: {PATCH_SOURCE}")
    patch = PATCH_SOURCE.read_bytes()
    newline = b"\r\n" if b"\r\n" in source else b"\n"
    return patch.replace(b"\r\n", b"\n").replace(b"\n", newline)


def validate(root: Path) -> tuple[bytes, dict]:
    required = [root / "launcher" / "l2hub" / "builder.py", root / "phantoms" / "core", root / "phantoms" / "ct26_highfive"]
    missing = [str(p.relative_to(root)) for p in required if not p.exists()]
    if missing:
        raise InstallError("Это не корень поддерживаемого L2Hub checkout. Не найдены: " + ", ".join(missing))
    override_path = root / "phantoms" / "ct26_highfive" / SOURCE_RELATIVE.relative_to(Path("phantoms") / "core")
    if override_path.exists():
        raise InstallError("Найден отдельный High Five override PhantomSupport.java. Текущая альфа не будет патчить неоднозначный исходник.")
    source_path = root / SOURCE_RELATIVE
    if not source_path.is_file():
        raise InstallError(f"Не найден исходник модуля: {SOURCE_RELATIVE.as_posix()}")
    source = source_path.read_bytes()
    if source.count(OLD_LINE) != 1:
        if source.count(NEW_LINE) == 1 and OLD_LINE not in source:
            raise InstallError("Исправление уже находится в исходнике PhantomSupport.java. Удалите дублирующий патч, если он есть.")
        raise InstallError("Версия PhantomSupport.java отличается от проверенной. Ничего не установлено.")
    patch = patch_bytes_for_source(source)
    engine = load_engine(root)
    parsed = engine.parse_patch(patch)
    if len(parsed) != 1 or parsed[0].path != PATCH_TARGET.as_posix():
        raise InstallError("Патч имеет неожиданный состав файлов.")
    try:
        changed = engine.apply_file(source, parsed[0])
    except engine.PatchError as exc:
        raise InstallError(f"Штатный движок патчей L2Hub не принимает патч: {exc}") from exc
    if changed is None or NEW_LINE not in changed or OLD_LINE in changed:
        raise InstallError("Проверка результата патча не пройдена.")
    return patch, {
        "project": "L2Hub AI Companions", "alpha": "0.1.0", "target": "ct26_highfive",
        "patch": PATCH_RELATIVE.as_posix(), "source": SOURCE_RELATIVE.as_posix(),
        "source_sha256": sha256(source), "patch_sha256": sha256(patch),
        "engine": "L2Hub launcher/l2hub/patching.py"
    }


def install(root: Path, dry_run: bool = False) -> str:
    root = root.resolve()
    patch, manifest = validate(root)
    destination, manifest_path = root / PATCH_RELATIVE, root / MANIFEST_RELATIVE
    if destination.exists():
        if destination.read_bytes() == patch:
            return "Дополнение уже установлено: патч совпадает с альфа-версией 0.1.0."
        raise InstallError(f"Файл уже существует и отличается; он не будет перезаписан: {PATCH_RELATIVE.as_posix()}")
    if manifest_path.exists():
        try:
            previous = json.loads(manifest_path.read_text(encoding="utf-8"))
        except (OSError, ValueError) as exc:
            raise InstallError("Найден повреждённый install-manifest.json; запись остановлена.") from exc
        if previous.get("patch") != PATCH_RELATIVE.as_posix():
            raise InstallError("В манифесте уже зарегистрирована другая установка.")
    if dry_run:
        return "Проверка пройдена. Будет добавлен только " + PATCH_RELATIVE.as_posix() + "; исходники и сервер не изменяются."
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_bytes(patch)
    manifest_path.parent.mkdir(parents=True, exist_ok=True)
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return "Установлено. Пересоберите профиль ct26_highfive штатным сборщиком L2Hub."


def uninstall(root: Path, dry_run: bool = False) -> str:
    root = root.resolve()
    destination, manifest_path = root / PATCH_RELATIVE, root / MANIFEST_RELATIVE
    if not destination.is_file():
        return "Патч дополнения не найден; удалять нечего."
    if not manifest_path.is_file():
        raise InstallError("Нет манифеста установки. Файл патча оставлен без изменений.")
    try:
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    except (OSError, ValueError) as exc:
        raise InstallError("Манифест повреждён. Файл патча оставлен без изменений.") from exc
    current = destination.read_bytes()
    if manifest.get("patch") != PATCH_RELATIVE.as_posix() or manifest.get("patch_sha256") != sha256(current):
        raise InstallError("Патч изменён после установки. Автоматическое удаление запрещено.")
    if dry_run:
        return "Проверка отката пройдена. Будет удалён только файл патча дополнения."
    destination.unlink()
    manifest_path.unlink()
    try:
        manifest_path.parent.rmdir()
    except OSError:
        pass
    return "Патч дополнения удалён. Выполните штатную пересборку ct26_highfive."


def main() -> int:
    parser = argparse.ArgumentParser(description="Безопасная установка L2Hub AI Companions Alpha для High Five")
    parser.add_argument("action", choices=("install", "uninstall", "check"), nargs="?", default="check")
    parser.add_argument("--l2hub", required=True, help="Путь к корню исходного репозитория L2Hub")
    parser.add_argument("--dry-run", action="store_true")
    args = parser.parse_args()
    try:
        if args.action == "install":
            print(install(Path(args.l2hub).expanduser(), args.dry_run))
        elif args.action == "uninstall":
            print(uninstall(Path(args.l2hub).expanduser(), args.dry_run))
        else:
            _, manifest = validate(Path(args.l2hub).expanduser().resolve())
            print("Совместимость подтверждена.")
            print(json.dumps(manifest, ensure_ascii=False, indent=2))
        return 0
    except InstallError as exc:
        print("ОШИБКА: " + str(exc), file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
