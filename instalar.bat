@echo off
REM Instalacion unica: entorno virtual de Python + dependencias + compilacion de Java
setlocal
cd /d "%~dp0"

echo === 1/2  Entorno virtual de Python ===
if exist "detector\.venv\Scripts\python.exe" (
    echo Ya existe detector\.venv, lo reutilizo.
) else (
    py -3.12 -m venv detector\.venv 2>nul || py -3.11 -m venv detector\.venv 2>nul || py -3.10 -m venv detector\.venv 2>nul
    if not exist "detector\.venv\Scripts\python.exe" (
        echo No encontre Python 3.10, 3.11 ni 3.12. Instalalo: winget install Python.Python.3.12
        echo Luego cierra y vuelve a abrir esta ventana.
        pause
        exit /b 1
    )
)
"detector\.venv\Scripts\python.exe" -m pip install --upgrade pip
"detector\.venv\Scripts\python.exe" -m pip install -r detector\requirements.txt
if errorlevel 1 (
    echo Fallo la instalacion de dependencias de Python.
    pause
    exit /b 1
)

echo.
echo === 2/2  Compilando Java ===
call compilar.bat nopause
if errorlevel 1 (
    pause
    exit /b 1
)

echo.
echo Listo. Abre la aplicacion con iniciar.bat
pause
