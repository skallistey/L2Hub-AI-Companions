#!/usr/bin/env python3
"""Install a verified, prebuilt High Five JAR package into an existing L2Hub HOME."""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import shutil
import sys
import zipfile
from datetime import datetime
from pathlib import Path, PurePosixPath

PROJECT = "L2Hub AI Companions"
CHRONICLE = "ct26_highfive"
STATE_DIR = Path(".l2hub-ai-companions")
STATE_FILE = STATE_DIR / "installed-jars.json"


class InstallError(RuntimeError):
    pass


def digest(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def safe_rel(value: str) -> Path:
    p = PurePosixPath(value)
    if p.is_absolute() or not p.parts or any(x in ("", ".", "..") for x in p.parts):
        raise InstallError(f"Недопустимый путь в пакете: {value!r}")
    normalized = p.as_posix()
    allowed_library = p.parts[0] == "libs" and p.suffix.lower() == ".jar"
    allowed_game_core = normalized == "game/GameServer.jar"
    allowed_companion_data = normalized == "game/data/L2HubPhantoms.xml"
    # Permit verified resource overlays without opening server configs, databases,
    # geodata, logs or arbitrary files elsewhere in the server installation.
    allowed_html_resource = normalized.startswith("game/data/html/") and len(p.parts) >= 4
    allowed_script_resource = normalized.startswith("game/data/scripts/") and len(p.parts) >= 4
    allowed_companion_web = normalized.startswith("web/companion-control/") and len(p.parts) >= 3
    if not (allowed_library or allowed_game_core or allowed_companion_data
            or allowed_html_resource or allowed_script_resource or allowed_companion_web):
        raise InstallError(
            f"Разрешены JAR в libs/, GameServer.jar, companion XML, ресурсы "
            f"game/data/html/, game/data/scripts/ и сайт web/companion-control/: {value}"
        )
    return Path(*p.parts)


def load_package(package: Path) -> tuple[dict, dict[str, bytes]]:
    if not package.is_file():
        raise InstallError(f"Не найден пакет: {package}")
    try:
        with zipfile.ZipFile(package) as z:
            try:
                meta = json.loads(z.read("manifest.json").decode("utf-8"))
            except (KeyError, UnicodeDecodeError, ValueError) as exc:
                raise InstallError("В архиве нет корректного manifest.json.") from exc
            if meta.get("product") != PROJECT or meta.get("target") != CHRONICLE:
                raise InstallError("Пакет предназначен не для L2Hub AI Companions / High Five.")
            if not isinstance(meta.get("version"), str) or not meta["version"]:
                raise InstallError("В манифесте не указана версия пакета.")
            entries = meta.get("files")
            if not isinstance(entries, list) or not entries:
                raise InstallError("В манифесте нет списка файлов.")
            payload: dict[str, bytes] = {}
            for item in entries:
                if not isinstance(item, dict) or not isinstance(item.get("path"), str):
                    raise InstallError("Повреждён список файлов в manifest.json.")
                rel = safe_rel(item["path"])
                key = rel.as_posix()
                if key in payload:
                    raise InstallError(f"Повторяющийся файл в манифесте: {key}")
                try:
                    data = z.read(key)
                except KeyError as exc:
                    raise InstallError(f"В архиве отсутствует файл из манифеста: {key}") from exc
                if digest(data) != item.get("sha256"):
                    raise InstallError(f"Контрольная сумма не совпала: {key}")
                if item.get("size") != len(data):
                    raise InstallError(f"Размер не совпал: {key}")
                expected_original = item.get("expected_original_sha256")
                if expected_original is not None and (
                    not isinstance(expected_original, str)
                    or len(expected_original) != 64
                    or any(c not in "0123456789abcdef" for c in expected_original.lower())
                ):
                    raise InstallError(f"Некорректная исходная контрольная сумма: {key}")
                payload[key] = data
            return meta, payload
    except zipfile.BadZipFile as exc:
        raise InstallError("Файл пакета повреждён: это не ZIP-архив.") from exc


def resolve_server(home: Path) -> Path:
    home = home.expanduser().resolve()
    profile = home / "profiles" / f"{CHRONICLE}.json"
    if not profile.is_file():
        raise InstallError(
            f"Не найден профиль {profile}. Выберите именно папку данных L2Hub (HOME), "
            "в которой находятся profiles и servers."
        )
    try:
        data = json.loads(profile.read_text(encoding="utf-8-sig"))
    except (OSError, ValueError) as exc:
        raise InstallError("Не удалось прочитать профиль High Five.") from exc
    if data.get("id") != CHRONICLE or not isinstance(data.get("server"), str):
        raise InstallError("Профиль High Five имеет неожиданный формат.")
    rel = Path(data["server"])
    if rel.is_absolute() or ".." in rel.parts:
        raise InstallError("Путь сервера в профиле выходит за пределы папки L2Hub.")
    server = (home / rel).resolve()
    if not server.is_relative_to(home):
        raise InstallError("Путь сервера в профиле выходит за пределы папки L2Hub.")
    if not (server / "libs").is_dir():
        raise InstallError(f"Не найдена папка libs в сервере: {server}")
    if not (server / "game").is_dir() or not (server / "login").is_dir():
        raise InstallError("Выбранная папка не похожа на развёрнутый Mobius High Five сервер.")
    return server


def _validated_install_state(server: Path) -> tuple[dict, Path]:
    state = server / STATE_FILE
    if not state.is_file():
        raise InstallError("Не найдена запись установки дополнения — откатывать нечего.")
    try:
        data = json.loads(state.read_text(encoding="utf-8"))
    except (OSError, ValueError) as exc:
        raise InstallError("Запись установки повреждена. Автоматический откат остановлен.") from exc
    if data.get("product") != PROJECT or data.get("target") != CHRONICLE:
        raise InstallError("Запись установки принадлежит другому продукту.")
    backup = (server / STATE_DIR / data.get("backup", "")).resolve()
    base = (server / STATE_DIR / "backups").resolve()
    if not backup.is_relative_to(base) or not backup.is_dir():
        raise InstallError("Резервная копия не найдена или путь в записи некорректен.")
    files = data.get("files")
    if not isinstance(files, list) or not files:
        raise InstallError("В записи установки нет корректного списка файлов.")
    for item in files:
        if not isinstance(item, dict) or not isinstance(item.get("path"), str):
            raise InstallError("Повреждён список файлов предыдущей установки.")
        rel = safe_rel(item["path"])
        current = server / rel
        saved = backup / rel
        if item.get("existed"):
            if not saved.is_file() or digest(saved.read_bytes()) != item.get("old_sha256"):
                raise InstallError(f"Резервная копия повреждена: {rel.as_posix()}")
        if not current.is_file() or digest(current.read_bytes()) != item.get("new_sha256"):
            raise InstallError(f"Файл изменён после установки; он не будет перезаписан: {rel.as_posix()}")
    return data, backup


def _check_upgrade_base(server: Path, payload: dict[str, bytes], meta: dict,
                        previous: dict, backup: Path) -> None:
    previous_files = {item["path"]: item for item in previous["files"]}
    manifest_files = {item["path"]: item for item in meta["files"]}
    for name in payload:
        expected = manifest_files[name].get("expected_original_sha256")
        prior = previous_files.get(name)
        if prior is not None:
            if prior.get("existed"):
                baseline = backup / safe_rel(name)
                actual = digest(baseline.read_bytes())
            else:
                actual = None
        else:
            target = server / safe_rel(name)
            actual = digest(target.read_bytes()) if target.is_file() else None
        if expected is not None and actual != expected:
            raise InstallError(
                f"Новая версия собрана для другой исходной версии файла {name}. "
                "Резервная копия предыдущей установки не совпадает с ожидаемой базой. "
                "Ничего не изменено."
            )
        if expected is None and prior is not None and prior.get("existed"):
            # The new package deliberately has no base hash, so retain the usual
            # protection against silently replacing an unrelated pre-existing file.
            continue


def _matches_expected_base(server: Path, payload: dict[str, bytes], meta: dict) -> bool:
    """True only when every packaged target is already the exact pristine base for this build."""
    manifest_files = {item["path"]: item for item in meta["files"]}
    for name in payload:
        expected = manifest_files[name].get("expected_original_sha256")
        target = server / safe_rel(name)
        if (not expected) or (not target.is_file()) or (digest(target.read_bytes()) != expected):
            return False
    return True


def install(home: Path, package: Path, confirm: bool = False) -> str:
    meta, payload = load_package(package)
    server = resolve_server(home)
    state = server / STATE_FILE
    previous = None
    previous_backup = None
    if state.exists():
        try:
            previous, previous_backup = _validated_install_state(server)
        except InstallError:
            # L2Hub itself may have been upgraded after the previous overlay was installed.
            # Adopt the new upstream files only when every target exactly matches this
            # package's expected pristine hash; otherwise preserve the normal hard stop.
            if not _matches_expected_base(server, payload, meta):
                raise
            archive = server / STATE_DIR / "superseded" / (
                "installed-jars-" + datetime.now().strftime("%Y%m%d-%H%M%S-%f") + ".json"
            )
            if not confirm:
                return (
                    f"Обнаружена новая чистая основа L2Hub для пакета {meta['version']}: {server}.\n"
                    "Текущие GameServer.jar и данные точно совпадают с исходными контрольными суммами нового пакета.\n"
                    "Старая запись дополнения будет перенесена в .l2hub-ai-companions/superseded; старые резервные копии останутся на месте. "
                    "Новая резервная копия будет создана уже для L2Hub 1.3.7.\n"
                    "Продолжить можно только после остановки LoginServer и GameServer. "
                    "База данных, конфигурации, геоданные и персонажи не затрагиваются."
                )
            archive.parent.mkdir(parents=True, exist_ok=True)
            shutil.move(str(state), str(archive))
            return install(home, package, confirm=True)

        _check_upgrade_base(server, payload, meta, previous, previous_backup)
        if not confirm:
            return (
                f"Проверка обновления пройдена. Сервер: {server}\n"
                f"Установлена версия: {previous.get('version', 'неизвестно')}; новая версия: {meta['version']}.\n"
                "Установщик автоматически восстановит исходные файлы предыдущей версии из проверенной резервной копии, "
                "затем создаст новую резервную копию и установит пакет. "
                "Ручной откат останется доступен через отдельный пункт меню.\n"
                f"Новый пакет: {len(payload)} файлов. База данных, конфигурации, геоданные и персонажи не затрагиваются."
            )
        # Restore the pristine pre-addon files first. This removes the old install
        # state only after every installed file and every backup has been verified.
        rollback(home, confirm=True)
        return install(home, package, confirm=True)

    # A newer build may introduce an additional library JAR. New files are tracked too,
    # so rollback can remove them only if they still match the installed hash.
    stamp = datetime.now().strftime("%Y%m%d-%H%M%S-%f")
    backup = server / STATE_DIR / "backups" / stamp
    state_data = {
        "product": PROJECT, "target": CHRONICLE, "version": meta["version"],
        "backup": (Path("backups") / stamp).as_posix(),
        "files": []
    }
    for name, new_data in payload.items():
        target = server / name
        existed = target.is_file()
        old_data = target.read_bytes() if existed else None
        expected_original = next(
            item.get("expected_original_sha256")
            for item in meta["files"] if item["path"] == name
        )
        if expected_original is not None and (
            not existed or digest(old_data) != expected_original
        ):
            raise InstallError(
                f"Исходный файл {name} не совпадает с версией, для которой собран пакет. "
                "Ничего не заменено."
            )
        state_data["files"].append({
            "path": name, "existed": existed,
            "old_sha256": digest(old_data) if old_data is not None else None,
            "new_sha256": digest(new_data)
        })
    if not confirm:
        return (
            f"Проверка пройдена. Сервер: {server}\n"
            f"Пакет: {meta['version']} ({len(payload)} файлов).\n"
            "Будет создана резервная копия каждого заменяемого файла. "
            "База данных, конфигурации, геоданные и персонажи не затрагиваются."
        )
    backup.mkdir(parents=True, exist_ok=False)
    try:
        for item in state_data["files"]:
            name = item["path"]
            if item["existed"]:
                saved = backup / name
                saved.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(server / name, saved)
        for name, data in payload.items():
            target = server / name
            target.parent.mkdir(parents=True, exist_ok=True)
            temp = target.with_name(target.name + ".ai-companions.tmp")
            temp.write_bytes(data)
            os.replace(temp, target)
        state.parent.mkdir(parents=True, exist_ok=True)
        temp_state = state.with_suffix(".tmp")
        temp_state.write_text(json.dumps(state_data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        os.replace(temp_state, state)
    except Exception:
        # Best-effort immediate rollback from the copies made before replacement.
        for item in state_data["files"]:
            name = item["path"]
            saved = backup / name
            if item["existed"] and saved.is_file():
                shutil.copy2(saved, server / name)
            elif not item["existed"]:
                (server / name).unlink(missing_ok=True)
        raise
    return f"Установлено: {meta['version']} ({len(payload)} файлов). Резервная копия: {backup}"


def rollback(home: Path, confirm: bool = False) -> str:
    server = resolve_server(home)
    data, backup = _validated_install_state(server)
    if not confirm:
        return f"Проверка отката пройдена. Будут восстановлены {len(data['files'])} файлов из {backup}."
    for item in data["files"]:
        rel = safe_rel(item["path"])
        if item.get("existed"):
            shutil.copy2(backup / rel, server / rel)
        else:
            (server / rel).unlink()
    (server / STATE_FILE).unlink()
    return "Откат выполнен. Исходные файлы сервера восстановлены."

def gui() -> int:
    import tkinter as tk
    from tkinter import filedialog, messagebox

    root = tk.Tk()
    root.withdraw()
    try:
        install_mode = messagebox.askyesnocancel(
            "L2Hub AI Companions",
            "Да — установить или обновить пакет High Five.\n"
            "Нет — откатить установленный пакет.\n"
            "Отмена — выйти."
        )
        if install_mode is None:
            return 0

        home = filedialog.askdirectory(title="Выберите папку данных L2Hub (HOME)")
        if not home:
            return 0

        if install_mode:
            messagebox.showinfo(
                "Перед установкой",
                "Сервер High Five должен быть полностью остановлен.\n"
                "Будут обновлены GameServer.jar, L2HubPhantoms.xml и обработчик вкладки Memo (Community Board).\n"
                "Исходники и второй L2Hub не нужны."
            )
            package = filedialog.askopenfilename(
                title="Выберите готовый пакет High Five",
                filetypes=[("Пакет JAR для High Five", "*.zip"), ("Все файлы", "*.*")]
            )
            if not package:
                return 0
            preview = install(Path(home), Path(package), confirm=False)
            if not messagebox.askyesno("Проверка пакета", preview + "\n\nПродолжить установку?"):
                return 0
            result = install(Path(home), Path(package), confirm=True)
            messagebox.showinfo("Готово", result)
            return 0

        preview = rollback(Path(home), confirm=False)
        if not messagebox.askyesno("Проверка отката", preview + "\n\nВосстановить исходные файлы?"):
            return 0
        result = rollback(Path(home), confirm=True)
        messagebox.showinfo("Откат выполнен", result)
        return 0
    except Exception as exc:
        messagebox.showerror("Операция остановлена", str(exc))
        return 2
    finally:
        root.destroy()


def main() -> int:
    parser = argparse.ArgumentParser(description="Установка готового JAR-пакета L2Hub High Five")
    parser.add_argument("action", choices=("install", "rollback"), nargs="?", default="install")
    parser.add_argument("--home", type=Path, help="Папка данных L2Hub (HOME)")
    parser.add_argument("--package", type=Path, help="Готовый ZIP-пакет JAR")
    parser.add_argument("--yes", action="store_true", help="Подтвердить запись после проверки")
    args = parser.parse_args()
    if not args.home and not args.package and len(sys.argv) == 1:
        return gui()
    if not args.home:
        parser.error("Нужно указать --home")
    try:
        if args.action == "install":
            if not args.package:
                parser.error("Для install нужно указать --package")
            print(install(args.home, args.package, args.yes))
        else:
            print(rollback(args.home, args.yes))
        return 0
    except InstallError as exc:
        print("ОШИБКА: " + str(exc), file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
