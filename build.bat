@echo off
setlocal
cd /d "%~dp0"
if not defined MPJ_HOME (
  echo Set MPJ_HOME to the MPJ Express 0.44 directory.
  exit /b 1
)
if not exist "%MPJ_HOME%\lib\mpj.jar" (
  echo Missing "%MPJ_HOME%\lib\mpj.jar"
  exit /b 1
)
if not exist out mkdir out
set "JAVAC=javac"
if defined JAVA_HOME set "JAVAC=%JAVA_HOME%\bin\javac.exe"
"%JAVAC%" -encoding UTF-8 -cp "%MPJ_HOME%\lib\mpj.jar" -d out src\dimcoin\Crypto.java src\dimcoin\Ledger.java src\dimcoin\Storage.java src\dimcoin\Mining.java src\dimcoin\MpiMiner.java src\dimcoin\Main.java src\dimcoin\Dashboard.java
if errorlevel 1 exit /b 1
echo Build complete.
