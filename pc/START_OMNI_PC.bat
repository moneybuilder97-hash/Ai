@echo off
title OMNI PC
cd /d "%~dp0"

rem Find a Python that really works (skips broken / deleted installs and the Microsoft Store stub)
set "PY="
call :try "py -3"
if not defined PY call :try "python"
if not defined PY call :try "python3"
if not defined PY call :try "py"
if not defined PY goto :install

%PY% -m omni_pc
if errorlevel 1 pause
exit /b

:try
%~1 -c "import sys; sys.exit(0 if sys.version_info >= (3, 9) else 1)" >nul 2>nul
if not errorlevel 1 set "PY=%~1"
exit /b

:install
echo No working Python found on this PC.
echo Installing Python 3.12 automatically (one time)...
winget install -e --id Python.Python.3.12 --silent --accept-package-agreements --accept-source-agreements
echo.
echo If it installed, close this window and double-click START_OMNI_PC.bat again.
echo If winget is not available, install Python from https://www.python.org/downloads/
echo (tick "Add python.exe to PATH") and run this file again.
pause
exit /b
