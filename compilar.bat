@echo off
REM Compila el motor Java con javac (no necesita Maven) y crea target\detector-de-gestos.jar
setlocal
cd /d "%~dp0"

where javac >nul 2>&1
if errorlevel 1 (
    echo No encontre javac. Instala un JDK 17 o superior: winget install EclipseAdoptium.Temurin.21.JDK
    if "%1"=="" pause
    exit /b 1
)

if exist target rmdir /s /q target
mkdir target\classes

javac -encoding UTF-8 -sourcepath "src\main\java" -d "target\classes" "src\main\java\gestos\Main.java"
if errorlevel 1 (
    echo Fallo la compilacion.
    if "%1"=="" pause
    exit /b 1
)

jar cfe "target\detector-de-gestos.jar" gestos.Main -C "target\classes" .
if errorlevel 1 (
    echo Fallo al crear el JAR.
    if "%1"=="" pause
    exit /b 1
)

echo Compilado: target\detector-de-gestos.jar
if "%1"=="" pause
exit /b 0
