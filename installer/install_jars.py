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
    allowed_library = p.parts[0] == "libs" and p.suffix.lower() == ".jar"
    allowed_game_core = p.as_posix() == "game/GameServer.jar"
    allowed_companion_data = p.as_posix() == "game/data/L2HubPhantoms.xml"
    if not (allowed_library or allowed_game_core or allowed_companion_data):
        raise InstallError(f"Разрешены только JAR внутри libs/, game/GameServer.jar и game/data/L2HubPhantoms.xml: {value}")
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


def install(home: Path, package: Path, confirm: bool = False) -> str:
    meta, payload = load_package(package)
    server = resolve_server(home)
    state = server / STATE_FILE
    if state.exists():
        raise InstallError(
            "Уже есть запись предыдущей установки. Сначала выполните откат предыдущего пакета; "
            "автоматическое наложение версий запрещено."
        )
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
            f"Пакет: {meta['version']} ({len(payload)} JAR-файлов).\n"
            "Будет создана резервная копия каждого заменяемого файла. "
            "Обновятся GameServer.jar и L2HubPhantoms.xml; база данных, конфигурации, геоданные и персонажи не затрагиваются."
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
    return f"Установлено: {meta['version']} ({len(payload)} JAR-файлов). Резервная копия: {backup}"


def rollback(home: Path, confirm: bool = False) -> str:
    server = resolve_server(home)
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
    for item in data.get("files", []):
        rel = safe_rel(item["path"])
        current = server / rel
        saved = backup / rel
        if item.get("existed"):
            if not saved.is_file() or digest(saved.read_bytes()) != item.get("old_sha256"):
                raise InstallError(f"Резервная копия повреждена: {rel.as_posix()}")
        if not current.is_file() or digest(current.read_bytes()) != item.get("new_sha256"):
            raise InstallError(f"Файл изменён после установки; он не будет перезаписан: {rel.as_posix()}")
    if not confirm:
        return f"Проверка отката пройдена. Будут восстановлены {len(data['files'])} JAR-файлов из {backup}."
    for item in data["files"]:
        rel = safe_rel(item["path"])
        if item.get("existed"):
            shutil.copy2(backup / rel, server / rel)
        else:
            (server / rel).unlink()
    state.unlink()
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
                "Будут обновлены libs/GameServer.jar и game/data/L2HubPhantoms.xml.\n"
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
        if not messagebox.askyesno("Проверка отката", preview + "\n\nВосстановить исходный JAR?"):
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
