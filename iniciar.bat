@echo off
REM Inicia el Detector de gestos SIN ventana de consola (queda el boton flotante y la bandeja).
REM Los mensajes se guardan en logs\app.log y logs\detector.log
cd /d "%~dp0"
if not exist "target\detector-de-gestos.jar" (
    echo Falta compilar. Ejecuta instalar.bat primero.
    pause
    exit /b 1
)
start "" javaw -jar "target\detector-de-gestos.jar" config.properties --log
