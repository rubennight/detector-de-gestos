@echo off
REM Igual que iniciar.bat pero con consola visible: util para depurar y calibrar.
REM Cierra con Ctrl+C o con "Salir" en el menu del boton flotante.
cd /d "%~dp0"
if not exist "target\detector-de-gestos.jar" (
    echo Falta compilar. Ejecuta instalar.bat primero.
    pause
    exit /b 1
)
java -jar "target\detector-de-gestos.jar" config.properties
pause
