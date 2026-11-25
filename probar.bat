@echo off
REM Compila y ejecuta las pruebas del motor (sin camara).
setlocal
cd /d "%~dp0"
call compilar.bat nopause
if errorlevel 1 (
    pause
    exit /b 1
)
if not exist "target\test-classes" mkdir "target\test-classes"
javac -encoding UTF-8 -cp "target\classes" -d "target\test-classes" "src\test\java\gestos\GestureEngineTest.java" "src\test\java\gestos\ui\IconPreview.java"
if errorlevel 1 (
    pause
    exit /b 1
)
java -cp "target\classes;target\test-classes" gestos.GestureEngineTest
pause
