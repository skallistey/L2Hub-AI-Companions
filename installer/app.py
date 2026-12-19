#!/usr/bin/env python3
"""Portable Windows updater and High Five component installer."""
from __future__ import annotations

import hashlib
import json
import os
import re
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path
try:
    from tkinter import filedialog, messagebox, ttk
    import tkinter as tk
except ImportError:  # Allows the updater core tests to run on headless build agents.
    filedialog = messagebox = ttk = tk = None

from install_jars import InstallError, install, rollback, resolve_server, STATE_FILE

PRODUCT = "L2Hub AI Companions"
REPOSITORY = "skallistey/L2Hub-AI-Companions"
APP_VERSION = "1.0.1-alpha"
LATEST_MANIFEST_URL = (
    "https://github.com/skallistey/L2Hub-AI-Companions/releases/download/latest/latest.json"
)
APP_EXE_NAME = "L2Hub-AI-Companions.exe"
MAX_DOWNLOAD_BYTES = 300 * 1024 * 1024


def app_directory() -> Path:
    if getattr(sys, "frozen", False):
        return Path(sys.executable).resolve().parent
    return Path(__file__).resolve().parent.parent


def version_key(value: str) -> tuple:
    """Compare simple semver versions, including alpha/beta prereleases."""
    match = re.fullmatch(r"\s*v?(\d+(?:\.\d+)*)(?:[-+]([0-9A-Za-z.-]+))?\s*", value or "")
    if not match:
        raise ValueError(f"Некорректный номер версии: {value!r}")
    numbers = tuple(int(part) for part in match.group(1).split("."))
    prerelease = match.group(2)
    # A final release sorts after every prerelease of the same numeric version.
    return numbers, (1, "") if prerelease is None else (0, prerelease.lower())


def validate_manifest(data: object) -> dict:
    if not isinstance(data, dict) or data.get("product") != PRODUCT:
        raise ValueError("Файл обновлений относится к другому продукту.")
    required = ("app_version", "app_url", "app_sha256",
                "component_version", "component_url", "component_sha256")
    for key in required:
        if not isinstance(data.get(key), str) or not data[key].strip():
            raise ValueError(f"В манифесте обновлений отсутствует {key}.")
    for key in ("app_sha256", "component_sha256"):
        if not re.fullmatch(r"[0-9a-fA-F]{64}", data[key]):
            raise ValueError(f"Некорректная SHA-256 в {key}.")
    for key in ("app_url", "component_url"):
        parsed = urllib.parse.urlparse(data[key])
        if parsed.scheme != "https" or not parsed.hostname:
            raise ValueError(f"Разрешены только HTTPS-ссылки: {key}.")
    version_key(data["app_version"])
    version_key(data["component_version"])
    return data


def fetch_manifest(url: str = LATEST_MANIFEST_URL) -> dict:
    request = urllib.request.Request(
        url, headers={"User-Agent": "L2Hub-AI-Companions-Updater/1"}
    )
    with urllib.request.urlopen(request, timeout=20) as response:
        raw = response.read(1024 * 1024 + 1)
    if len(raw) > 1024 * 1024:
        raise ValueError("Манифест обновлений превышает допустимый размер.")
    return validate_manifest(json.loads(raw.decode("utf-8-sig")))


def download_verified(url: str, expected_sha256: str, destination: Path) -> Path:
    parsed = urllib.parse.urlparse(url)
    if parsed.scheme != "https" or not parsed.hostname:
        raise ValueError("Скачивание разрешено только по HTTPS.")
    destination.parent.mkdir(parents=True, exist_ok=True)
    temp = destination.with_suffix(destination.suffix + ".part")
    request = urllib.request.Request(
        url, headers={"User-Agent": "L2Hub-AI-Companions-Updater/1"}
    )
    sha = hashlib.sha256()
    total = 0
    try:
        with urllib.request.urlopen(request, timeout=60) as response, temp.open("wb") as out:
            while True:
                chunk = response.read(1024 * 1024)
                if not chunk:
                    break
                total += len(chunk)
                if total > MAX_DOWNLOAD_BYTES:
                    raise ValueError("Размер обновления превышает допустимый лимит.")
                sha.update(chunk)
                out.write(chunk)
        if sha.hexdigest().lower() != expected_sha256.lower():
            raise ValueError("SHA-256 скачанного файла не совпадает. Установка отменена.")
        os.replace(temp, destination)
        return destination
    except Exception:
        temp.unlink(missing_ok=True)
        raise


def schedule_self_update(new_exe: Path, current_exe: Path, pid: int) -> None:
    """Replace a running Windows EXE, verify relaunch, then remove temporary files."""
    if os.name != "nt":
        raise RuntimeError("Автоматическая замена EXE сейчас поддерживается в Windows-сборке.")

    def ps_quote(value: str) -> str:
        return "'" + value.replace("'", "''") + "'"

    backup = current_exe.with_suffix(".previous.exe")
    script = current_exe.parent / "apply-program-update.ps1"
    body = f"""$ErrorActionPreference = 'Stop'
$pidToWait = {int(pid)}
$current = {ps_quote(str(current_exe))}
$newFile = {ps_quote(str(new_exe))}
$backup = {ps_quote(str(backup))}
$scriptFile = $PSCommandPath
$log = Join-Path (Split-Path $current) 'updater.log'
try {{
  while (Get-Process -Id $pidToWait -ErrorAction SilentlyContinue) {{ Start-Sleep -Milliseconds 400 }}
  if (Test-Path $backup) {{ Remove-Item -LiteralPath $backup -Force }}
  Move-Item -LiteralPath $current -Destination $backup -Force
  try {{
    Move-Item -LiteralPath $newFile -Destination $current -Force
  }} catch {{
    Move-Item -LiteralPath $backup -Destination $current -Force
    throw
  }}

  # Keep the old EXE until the replacement has actually stayed running.
  $started = Start-Process -FilePath $current -PassThru
  Start-Sleep -Seconds 3
  if (!(Get-Process -Id $started.Id -ErrorAction SilentlyContinue)) {{
    throw 'The updated updater exited immediately after launch.'
  }}

  # The new program is running: these files are no longer needed.
  Remove-Item -LiteralPath $backup -Force -ErrorAction SilentlyContinue
  if (Test-Path $newFile) {{ Remove-Item -LiteralPath $newFile -Force -ErrorAction SilentlyContinue }}
  Remove-Item -LiteralPath $scriptFile -Force -ErrorAction SilentlyContinue
}} catch {{
  Add-Content -LiteralPath $log -Value ("Self-update failed: " + $_)
  # If the replacement failed, restore the previous executable.
  if (Test-Path $backup) {{
    if (Test-Path $current) {{ Remove-Item -LiteralPath $current -Force -ErrorAction SilentlyContinue }}
    Move-Item -LiteralPath $backup -Destination $current -Force
    Start-Process -FilePath $current
  }}
  exit 1
}}
"""
    script.write_text(body, encoding="utf-8")
    flags = getattr(subprocess, "CREATE_NO_WINDOW", 0) | getattr(subprocess, "DETACHED_PROCESS", 0)
    subprocess.Popen(
        ["powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", str(script)],
        cwd=str(current_exe.parent), creationflags=flags,
        stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
        close_fds=True,
    )

class UpdaterWindow:
    def __init__(self, root):
        self.root = root
        self.base = app_directory()
        self.settings_path = self.base / "settings.json"
        self.download_dir = self.base / "downloads"
        self.settings = self._load_settings()
        self.manifest: dict | None = None
        self.busy = False

        root.title("L2Hub AI Companions")
        root.geometry("650x390")
        root.minsize(590, 350)
        root.columnconfigure(0, weight=1)

        frame = ttk.Frame(root, padding=18)
        frame.grid(sticky="nsew")
        frame.columnconfigure(0, weight=1)

        ttk.Label(frame, text="L2Hub AI Companions", font=("Segoe UI", 17, "bold")).grid(
            row=0, column=0, sticky="w"
        )
        self.status = tk.StringVar(value=f"Версия программы: {APP_VERSION} — проверка обновлений…")
        ttk.Label(frame, textvariable=self.status, wraplength=600).grid(
            row=1, column=0, sticky="w", pady=(8, 14)
        )

        ttk.Label(frame, text="Папка данных L2Hub (HOME)").grid(row=2, column=0, sticky="w")
        path_row = ttk.Frame(frame)
        path_row.grid(row=3, column=0, sticky="ew", pady=(4, 12))
        path_row.columnconfigure(0, weight=1)
        self.home_var = tk.StringVar(value=self.settings.get("l2hub_home", ""))
        ttk.Entry(path_row, textvariable=self.home_var).grid(row=0, column=0, sticky="ew")
        ttk.Button(path_row, text="Обзор…", command=self.choose_home).grid(row=0, column=1, padx=(8, 0))

        actions = ttk.Frame(frame)
        actions.grid(row=4, column=0, sticky="w")
        ttk.Button(actions, text="Проверить обновления", command=self.check_updates).grid(row=0, column=0, padx=(0, 8))
        ttk.Button(actions, text="Установить компоненты", command=self.update_components).grid(row=0, column=1, padx=(0, 8))
        ttk.Button(actions, text="Откатить компоненты", command=self.manual_rollback).grid(row=0, column=2)

        ttk.Separator(frame).grid(row=5, column=0, sticky="ew", pady=16)
        self.details = tk.StringVar(
            value="Настройки сохраняются рядом с программой. Для установки компонентов игровой сервер должен быть остановлен."
        )
        ttk.Label(frame, textvariable=self.details, wraplength=600).grid(row=6, column=0, sticky="w")
        ttk.Label(frame, text="Настройки: settings.json рядом с EXE", foreground="#666").grid(
            row=7, column=0, sticky="w", pady=(14, 0)
        )

        root.after(300, self.check_updates)

    def _load_settings(self) -> dict:
        try:
            data = json.loads(self.settings_path.read_text(encoding="utf-8-sig"))
            return data if isinstance(data, dict) else {}
        except FileNotFoundError:
            return {}
        except Exception:
            return {}

    def save_settings(self) -> None:
        self.settings["l2hub_home"] = self.home_var.get().strip()
        temp = self.settings_path.with_suffix(".tmp")
        temp.write_text(json.dumps(self.settings, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        os.replace(temp, self.settings_path)

    def log(self, message: str) -> None:
        try:
            with (self.base / "updater.log").open("a", encoding="utf-8") as stream:
                stream.write(message.rstrip() + "\n")
        except OSError:
            pass

    def set_status(self, message: str) -> None:
        self.status.set(message)
        self.root.update_idletasks()

    def choose_home(self) -> None:
        chosen = filedialog.askdirectory(title="Выберите L2Hub HOME (папка с profiles и servers)")
        if chosen:
            self.home_var.set(chosen)
            self.save_settings()

    def ensure_home(self) -> Path:
        value = self.home_var.get().strip()
        if value and Path(value).is_dir():
            home = Path(value)
        else:
            chosen = filedialog.askdirectory(title="Первичная настройка: выберите папку L2Hub HOME")
            if not chosen:
                raise InstallError("Папка L2Hub HOME не выбрана.")
            home = Path(chosen)
            self.home_var.set(str(home))
        resolve_server(home)
        self.save_settings()
        return home

    def check_updates(self) -> None:
        if self.busy:
            return
        self.busy = True
        try:
            self.set_status("Проверяю наличие обновлений…")
            self.manifest = fetch_manifest()
            latest_app = self.manifest["app_version"]
            if version_key(latest_app) > version_key(APP_VERSION):
                if messagebox.askyesno(
                    "Доступно обновление программы",
                    f"Установлена версия {APP_VERSION}.\nДоступна версия {latest_app}.\n\n"
                    "Скачать и установить обновление программы сейчас?"
                ):
                    self.install_app_update()
                    return
            self.set_status(f"Программа {APP_VERSION}. Последняя версия программы: {latest_app}.")
            # Allow the component-update action invoked by the next check.
            self.busy = False
            self.check_component_version()
        except Exception as exc:
            self.log(f"Update check failed: {exc}")
            self.set_status("Не удалось проверить обновления. Проверьте интернет и нажмите «Проверить обновления».")
            self.details.set(str(exc))
        finally:
            self.busy = False

    def install_app_update(self) -> None:
        current = Path(sys.executable).resolve() if getattr(sys, "frozen", False) else None
        if current is None:
            messagebox.showinfo("Обновление программы", "Автозамена доступна в собранной Windows EXE-версии.")
            return
        self.set_status("Скачиваю новую версию программы…")
        target = self.download_dir / (APP_EXE_NAME + ".new")
        download_verified(self.manifest["app_url"], self.manifest["app_sha256"], target)
        if target.stat().st_size < 100_000:
            raise ValueError("Скачанный EXE слишком мал и не похож на программу.")
        staged = current.parent / (APP_EXE_NAME + ".new")
        if target.resolve() != staged.resolve():
            os.replace(target, staged)
        schedule_self_update(staged, current, os.getpid())
        self.set_status("Обновление скачано. Программа сейчас перезапустится…")
        self.root.after(300, self.root.destroy)

    def check_component_version(self) -> None:
        home_text = self.home_var.get().strip()
        installed_version = None
        if home_text and Path(home_text).is_dir():
            try:
                server = resolve_server(Path(home_text))
                state = server / STATE_FILE
                if state.is_file():
                    installed_version = json.loads(state.read_text(encoding="utf-8")).get("version")
            except Exception as exc:
                self.log(f"Could not read installed component version: {exc}")
        latest = self.manifest["component_version"]
        if installed_version and version_key(latest) <= version_key(installed_version):
            self.set_status(f"Программа {APP_VERSION}. Компоненты напарников актуальны: {installed_version}.")
            self.details.set("Обновлений компонентов нет. Ручной откат доступен, если пакет установлен.")
            return
        current_label = installed_version or "не установлены"
        self.set_status(f"Программа {APP_VERSION}. Доступны компоненты {latest} (сейчас: {current_label}).")
        if messagebox.askyesno(
            "Доступно обновление компонентов",
            f"Установленная версия компонентов: {current_label}.\n"
            f"Доступна версия: {latest}.\n\n"
            "Скачать и установить компоненты напарников?"
        ):
            self.update_components()

    def update_components(self) -> None:
        if self.busy:
            return
        if self.manifest is None:
            try:
                self.manifest = fetch_manifest()
            except Exception as exc:
                messagebox.showerror("Проверка обновлений", str(exc))
                return
        self.busy = True
        try:
            home = self.ensure_home()
            if not messagebox.askyesno(
                "Остановите игровой сервер",
                "Перед заменой серверных файлов полностью остановите LoginServer и GameServer.\n\n"
                "Продолжить только если оба процесса остановлены?"
            ):
                return
            self.set_status("Скачиваю пакет компонентов…")
            package = self.download_dir / "HighFive-components.zip"
            download_verified(
                self.manifest["component_url"], self.manifest["component_sha256"], package
            )
            preview = install(home, package, confirm=False)
            if not messagebox.askyesno("Проверка пакета", preview + "\n\nУстановить компоненты?"):
                return
            self.set_status("Создаю резервную копию и устанавливаю компоненты…")
            result = install(home, package, confirm=True)
            self.set_status(f"Компоненты обновлены до {self.manifest['component_version']}.")
            self.details.set(result)
            messagebox.showinfo("Обновление завершено", result)
        except Exception as exc:
            self.log(f"Component update failed: {exc}")
            messagebox.showerror("Обновление компонентов остановлено", str(exc))
            self.set_status("Обновление компонентов не выполнено.")
        finally:
            self.busy = False

    def manual_rollback(self) -> None:
        try:
            home = self.ensure_home()
            preview = rollback(home, confirm=False)
            if not messagebox.askyesno("Ручной откат", preview + "\n\nВосстановить исходные файлы сервера?"):
                return
            if not messagebox.askyesno(
                "Подтверждение отката",
                "Сервер High Five должен быть остановлен. Выполнить ручной откат?"
            ):
                return
            result = rollback(home, confirm=True)
            self.set_status("Компоненты напарников возвращены к исходным файлам сервера.")
            self.details.set(result)
            messagebox.showinfo("Откат выполнен", result)
        except Exception as exc:
            self.log(f"Manual rollback failed: {exc}")
            messagebox.showerror("Откат остановлен", str(exc))


def main() -> int:
    if tk is None:
        raise RuntimeError("Для графического интерфейса требуется Python/Tk или готовая Windows EXE-сборка.")
    root = tk.Tk()
    UpdaterWindow(root)
    root.mainloop()
    return 0


def self_test() -> int:
    """Smoke-test the frozen runtime and Tk GUI without touching server files."""
    root = tk.Tk()
    root.withdraw()
    root.update_idletasks()
    root.destroy()
    print(f"{PRODUCT} {APP_VERSION}: embedded Python, imports and Tk runtime OK")
    return 0


if __name__ == "__main__":
    if "--self-test" in sys.argv:
        raise SystemExit(self_test())
    raise SystemExit(main())
