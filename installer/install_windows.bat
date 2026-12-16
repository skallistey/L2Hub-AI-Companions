@echo off
setlocal
chcp 65001 >nul
echo L2Hub AI Companions Alpha 0.1.0
echo.
set /p "L2HUB=Укажите папку исходников L2Hub (где лежат launcher и phantoms): "
if not exist "%L2HUB%\launcher\l2hub\builder.py" (
  echo Не найдена структура L2Hub. Проверьте путь.
  pause
  exit /b 2
)
echo.
py -3 "%~dp0install.py" install --l2hub "%L2HUB%" --dry-run
if errorlevel 1 (
  pause
  exit /b 2
)
echo.
choice /M "Проверка пройдена. Установить патч"
if errorlevel 2 exit /b 0
py -3 "%~dp0install.py" install --l2hub "%L2HUB%"
if errorlevel 1 (
  echo Установка не завершена.
) else (
  echo.
  echo Готово. Теперь пересоберите ct26_highfive штатным сборщиком L2Hub.
)
pause
