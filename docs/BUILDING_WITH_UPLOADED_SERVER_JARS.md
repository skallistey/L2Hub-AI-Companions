# Сборка High Five без второй копии L2Hub

## Исходные JAR

В репозитории уже лежат JAR из готового High Five сервера:

- `libs/GameServer.jar` — базовый серверный JAR;
- `libs/HikariCP-7.0.2.jar`;
- `libs/mysql-connector-j-9.5.0.jar`;
- `libs/slf4j-api-2.0.17.jar`;
- `libs/slf4j-simple-2.0.17.jar`.

Второй L2Hub, полный серверный архив и повторная сборка всех хроник не нужны.

## Что собирает Alpha 0.2.0

Workflow: `.github/workflows/compile-support-overlay.yml`.

1. Берёт исходные JAR из `libs/` и проверяет необходимые классы/API.
2. Скачивает только три исходных файла из закреплённого коммита оригинального L2Hub `ddadfcafcb86967faf83b7c487e2fc681543f81a`: `PhantomSupport.java`, `PhantomTactics.java`, `PhantomCompanionManager.java`.
3. Исправляет проверку опасности саппорта: вместо потенциально устаревшего `monster.getTarget()` используется `PhantomHunterOutfit.victimOf(monster)`.
4. Добавляет узкий вызов существующей танковой логики в цикл личного напарника. Личный TANK использует Aggression/Aura of Hate в режимах ASSIST/FOLLOW/HUNT. STAY, LEAD и автономные охотники исключены.
5. Компилирует только три затронутых Java-класса против загруженного `GameServer.jar` и внешних библиотек.
6. Сравнивает публичный бинарный API исходных и скомпилированных классов.
7. Объединяет изменённые классы с исходным JAR и загружает все собранные классы через JVM с `-Xverify:all`.
8. Создаёт ZIP с `manifest.json`, SHA-256 исходного и нового JAR. Установщик не заменит серверный JAR другой базовой версии.

## Результат

GitHub → `L2Hub-AI-Companions` → Actions → последний успешный запуск `Compile High Five Companion Overlay` → Artifacts.

Основной артефакт Windows: `highfive-ready-to-download-windows`. Внутри — автономный EXE, готовый ZIP High Five и инструкция. Python на компьютере пользователя не требуется.

## Что подтверждено и что ещё нет

Alpha 0.1.0 уже запускалась на сервере пользователя. Это подтвердило, что базовый изменённый GameServer.jar загружается сервером.

Для Alpha 0.2.0 CI отдельно проверяет компиляцию трёх изменённых классов, сохранение публичного API и JVM bytecode verification. Это ещё не доказывает, что новый вызов taunt правильно работает в реальном бою. Нужна проверка на отдельной копии High Five.

Установщик меняет только `servers/ct26_highfive/server/libs/GameServer.jar`, проверяет исходный SHA-256 и создаёт резервную копию. Конфиги, базу данных, игровые данные, геодату и LoginServer он не трогает.
