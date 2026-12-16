# L2Hub AI Companions Alpha 0.1.0 — установка

Первая альфа предназначена для исходного репозитория L2Hub и профиля High Five (ct26_highfive). Это не готовый JAR и не патч к уже развёрнутой папке игрового сервера.

## Что входит

Устанавливается один небольшой патч в штатный каталог patches/ct26_highfive/. Он исправляет определение опасности для личных саппортов: вместо потенциально устаревшего Monster.getTarget() использует уже существующий в L2Hub helper PhantomHunterOutfit.victimOf().

Установщик:
- проверяет структуру L2Hub и точный исходник PhantomSupport.java;
- загружает штатный движок патчей самого L2Hub и проверяет патч в памяти;
- учитывает LF и CRLF исходника;
- не редактирует Java-файлы, glue.patch, servers/, базы данных или готовые серверные файлы;
- не перезаписывает чужой файл патча;
- записывает контрольный манифест для безопасного удаления;
- отказывается удалять патч, если он изменился после установки.

## Требования

- Python 3.10 или новее.
- Полный checkout L2Hub с папками launcher/, phantoms/core/ и phantoms/ct26_highfive/.
- Сборка High Five выполняется штатным L2Hub builder.

## Windows

Самый простой вариант: запустите installer/install_windows.bat двойным щелчком. Он попросит путь к исходникам L2Hub, выполнит проверку и запросит подтверждение установки. Для ручного запуска откройте PowerShell в папке репозитория дополнения:

```powershell
py -3 installer/install.py check --l2hub "D:\путь\к\L2Hub"
py -3 installer/install.py install --l2hub "D:\путь\к\L2Hub" --dry-run
py -3 installer/install.py install --l2hub "D:\путь\к\L2Hub"
```

## Linux / macOS

```bash
python3 installer/install.py check --l2hub "/path/to/L2Hub"
python3 installer/install.py install --l2hub "/path/to/L2Hub" --dry-run
python3 installer/install.py install --l2hub "/path/to/L2Hub"
```

После успешной установки пересоберите профиль ct26_highfive обычным способом через L2Hub. Не копируйте патч в папку запущенного игрового сервера и не устанавливайте непроверенный JAR.

## Откат

Windows: можно запустить installer/uninstall_windows.bat двойным щелчком либо выполнить команды вручную:

```powershell
py -3 installer/install.py uninstall --l2hub "D:\путь\к\L2Hub" --dry-run
py -3 installer/install.py uninstall --l2hub "D:\путь\к\L2Hub"
```

Linux / macOS:

```bash
python3 installer/install.py uninstall --l2hub "/path/to/L2Hub" --dry-run
python3 installer/install.py uninstall --l2hub "/path/to/L2Hub"
```

Затем пересоберите ct26_highfive штатным сборщиком. Откат удаляет только патч, установленный этим инструментом. Если файл был изменён вручную, инструмент остановится и сохранит его.

## Ограничения Alpha 0.1.0

- Изменение одно и узкое: корректное обнаружение угрозы для саппорта.
- Активное перетягивание агро личным танком пока не включено.
- Shadow observer остаётся исследовательским прототипом и не входит в устанавливаемую альфу: его API ещё не прошли компиляционную проверку.
- Полный игровой runtime-тест на собранном High Five сервере не заявляется. После сборки нужны сценарии из tests/SHADOW_MODE_TEST_PLAN.md.
