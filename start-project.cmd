@echo off
setlocal
cd /d "%~dp0"
powershell.exe -NoProfile -File "%~dp0start-project.ps1" %*
if errorlevel 1 (
  echo.
  echo Project startup failed. See the message above.
  pause
  exit /b 1
)
echo.
echo Press any key to close this window. The project will keep running.
pause >nul
endlocal
