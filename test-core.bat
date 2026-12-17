@echo off
setlocal
cd /d "%~dp0"
if not exist test-out mkdir test-out
set "JAVAC=javac"
set "JAVA=java"
if defined JAVA_HOME set "JAVAC=%JAVA_HOME%\bin\javac.exe"
if defined JAVA_HOME set "JAVA=%JAVA_HOME%\bin\java.exe"
rem The simulator is compiled to a separate directory and is never used by run.bat.
"%JAVAC%" -encoding UTF-8 -d test-out src\dimcoin\Crypto.java src\dimcoin\Ledger.java src\dimcoin\Storage.java src\dimcoin\Mining.java src\dimcoin\MpiMiner.java src\dimcoin\Main.java src\dimcoin\Dashboard.java tests\mpi\MPI.java tests\LedgerTest.java tests\MpiSimulationTest.java
if errorlevel 1 exit /b 1
"%JAVA%" -cp test-out dimcoin.LedgerTest
if errorlevel 1 exit /b 1
"%JAVA%" -cp test-out dimcoin.MpiSimulationTest
