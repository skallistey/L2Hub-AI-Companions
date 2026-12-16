@echo off
setlocal
chcp 65001 >nul
echo L2Hub AI Companions Alpha 0.1.0 — откат
echo.
set /p "L2HUB=Укажите папку исходников L2Hub: "
py -3 "%~dp0install.py" uninstall --l2hub "%L2HUB%" --dry-run
if errorlevel 1 (
  pause
  exit /b 2
)
echo.
choice /M "Удалить патч дополнения"
if errorlevel 2 exit /b 0
py -3 "%~dp0install.py" uninstall --l2hub "%L2HUB%"
echo.
echo Для возврата исходного поведения пересоберите ct26_highfive штатным сборщиком.
pause
