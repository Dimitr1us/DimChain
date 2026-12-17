@echo off
setlocal
cd /d "%~dp0"
if not defined MPJ_HOME (
  echo Set MPJ_HOME to the MPJ Express 0.44 directory.
  exit /b 1
)
if not exist out\dimcoin\Main.class (
  call build.bat
  if errorlevel 1 exit /b 1
)
if not exist "%MPJ_HOME%\bin\mpjrun.bat" (
  echo Missing mpjrun.bat
  exit /b 1
)
set "RANKS=%~1"
if not defined RANKS set "RANKS=4"
call "%MPJ_HOME%\bin\mpjrun.bat" -np %RANKS% -dev multicore -cp "%CD%\out" dimcoin.Main %2 %3 %4
exit /b %errorlevel%
