@echo off
setlocal
cd /d "%~dp0"
py -3 install_jars.py
if errorlevel 1 (
  echo.
  echo Installation was stopped. No automatic retry was performed.
  pause
)
endlocal
