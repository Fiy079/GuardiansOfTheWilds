@echo off
rem Guardians of the Wilds - compile and run the Swing GUI (Windows)
cd /d "%~dp0"
if not exist out mkdir out
javac -encoding UTF-8 -d out src\*.java
if errorlevel 1 (
  echo Compilation failed.
  pause
  exit /b 1
)
java -cp out Main
