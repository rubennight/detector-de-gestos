# Detector de gestos

Controla Windows con gestos de mano usando una webcam (o la cámara de tu celular como webcam).
Es un programa de escritorio: un **botón flotante** siempre visible en una esquina indica si el
detector está activo, y un ícono en la bandeja del sistema ofrece el mismo menú.

```
Webcam -> detector.py (MediaPipe) --socket 127.0.0.1:5005--> App Java
                ^                                            |- clasificador de gestos
                |                                            |- máquina de estados
                +------ estado / teclas multimedia ----------|- ejecutor (java.awt.Robot)
                                                             '- botón flotante + bandeja
```

La app Java arranca y vigila el detector de Python por ti: no hay que abrir dos programas.

## Requisitos
- Windows 10/11 y una webcam (o celular como webcam: DroidCam, Iriun, Camo...).
- **Python 3.10, 3.11 o 3.12** (con el lanzador `py`). mediapipe 0.10.21 no soporta 3.13.
- **JDK 17+** (`javac -version`). No necesitas Maven.

## Instalación paso a paso (una sola vez)

### 1. Instala Python 3.12
Abre **PowerShell** o **Símbolo del sistema** y ejecuta:
```
winget install Python.Python.3.12
```
(O descárgalo de [python.org](https://www.python.org/downloads/) y marca **"Add python.exe to PATH"** y
**"py launcher"** durante la instalación.) No uses Python 3.13: mediapipe 0.10.21 no lo soporta.

Cierra la ventana, abre una nueva y comprueba:
```
py -3.12 --version
```

### 2. Instala un JDK 17 o superior
```
winget install EclipseAdoptium.Temurin.21.JDK
```
Cierra la ventana, abre una nueva y comprueba que aparezca la versión:
```
javac -version
```
Si dice que `javac` no se reconoce, agrega la carpeta `bin` del JDK (p. ej.
`C:\Program Files\Eclipse Adoptium\jdk-21...\bin`) a la variable de entorno `PATH`.

### 3. Descarga el proyecto
Con Git:
```
git clone https://github.com/rubennight/detector-de-gestos.git
cd detector-de-gestos
```
O en GitHub: **Code > Download ZIP** y descomprímelo en una carpeta (de preferencia sin espacios raros ni
acentos en la ruta).

### 4. Ejecuta el instalador
Doble clic en **`instalar.bat`** (o ejecútalo desde la consola dentro de la carpeta). Hace dos cosas:
1. Crea el entorno virtual de Python en `detector\.venv` e instala `mediapipe` (tarda unos minutos la
   primera vez; descarga ~100 MB).
2. Compila el código Java y genera `target\detector-de-gestos.jar`.

Al final debe decir **"Listo. Abre la aplicacion con iniciar.bat"**.

### 5. Conecta la cámara
Conecta tu webcam. Si usas el celular, instala la app de webcam (DroidCam, Iriun, Camo...) en el
teléfono y en la PC, y ábrela antes de iniciar el detector.

### 6. Pruébalo (opcional, recomendado)
- `probar.bat`: corre las pruebas del motor sin cámara; deben pasar todas.
- `iniciar-consola.bat`: arranca con consola para ver qué detecta. Si quieres probar sin que toque tu PC,
  pon `dry.run=true` en `config.properties`.

### 7. Inícialo
Doble clic en **`iniciar.bat`**. Aparece el botón flotante en una esquina (gris = apagado). Haz
**cuernos** con la mano frente a la cámara o un clic en el botón para activarlo.

### Problemas comunes en la instalación
| Mensaje | Solución |
|---|---|
| `No encontre Python 3.10, 3.11 ni 3.12` | Repite el paso 1 y abre una ventana **nueva** antes de volver a ejecutar `instalar.bat`. |
| `No encontre javac` | Repite el paso 2; revisa que `javac -version` funcione en una ventana nueva. |
| `Fallo la instalacion de dependencias de Python` | Revisa tu conexión a internet/proxy. Si tenías un entorno roto, borra la carpeta `detector\.venv` y vuelve a ejecutar `instalar.bat`. |
| Botón rojo al iniciar | El detector no abre la cámara: cierra otras apps que la usen (Teams, Zoom), revisa `camera.index` o prueba `camera.backend=msmf`. Mira `logs\detector.log`. |

Si cambias el código Java después, basta con `compilar.bat` (no hace falta reinstalar Python).

## Uso
- `iniciar.bat`: arranca sin consola (queda el botón flotante). Registros en `logs/`.
- `iniciar-consola.bat`: con consola, para depurar y calibrar.
- `probar.bat`: pruebas del motor con manos sintéticas (no necesita cámara).

### El botón flotante
| Color | Significado |
|---|---|
| Verde | Detector **activo**: los gestos funcionan |
| Ámbar | Activado **en espera**: muestra la palma abierta para armarlo |
| Gris tachado | Detector **apagado** |
| Rojo | Sin conexión con la cámara / el detector (reintenta solo) |

Un anillo blanco breve indica que se ejecutó una acción. **Clic** = activar/desactivar,
**arrastrar** = moverlo (recuerda su posición), **clic derecho** = menú (vista de cámara, ocultar,
salir). No roba el foco del teclado: puedes seguir escribiendo.

## Gestos
| Gesto | Efecto |
|---|---|
| **Cuernos** (índice + meñique) sostenidos 0.8 s | **Activa / desactiva** el detector (el pulgar da igual) |
| Palma abierta sostenida 0.6 s | Arma el sistema (si estaba en espera) |
| Dos dedos (índice + medio) y mover la mano | **Scroll táctil**: la página sigue a tu mano; si sueltas con un empujón sigue con inercia y se frena sola. Tocar de nuevo la detiene. El primer movimiento fija el sentido: **regresar la mano a su lugar no mueve la página**, así puedes "remar" varias veces. Para cambiar de sentido, cierra la mano un instante |
| **Tres dedos** (índice + medio + anular) **quietos 0.5 s** | Abre **ALT+TAB y lo mantiene**. Luego **abre la palma** y muévela a los lados para mover el selector; **cierra el puño para elegir** la ventana. Como en el scroll, el primer paso fija el sentido: si llegas al borde del cuadro puedes **regresar la mano sin que la selección regrese** y seguir avanzando. Para ir al otro sentido, haz tres dedos un instante y vuelve a abrir la palma. Si la mano sale de cuadro, se cancela. No se abre si hiciste scroll hace menos de 1 s, y con el selector abierto el scroll no hace nada |
| **Palma abierta → cerrar a puño** | **Minimiza** la ventana activa |
| **Puño → abrir la palma** | **Restaura** la última ventana minimizada con gestos (sostén el puño ~1 s antes de abrir) |
| **Índice y deslizar** a la derecha / izquierda | `CTRL+TAB` / `CTRL+SHIFT+TAB` (siguiente / anterior pestaña del navegador). El regreso de la mano no cuenta |
| **Pulgar arriba / abajo** (puño con el pulgar) | Sube / baja el volumen; repite mientras lo sostienes |
| Puño sostenido (sin venir de la palma) | `WIN+D` (mostrar escritorio) |
| Solo índice sostenido y quieto | `WIN+TAB` (vista de tareas) |

Con el detector apagado solo los cuernos hacen algo. En espera solo la palma (y los cuernos). Así
puedes teclear con las manos en cuadro sin disparar nada. El sistema se desarma solo tras 8 s sin
actividad o 1.5 s sin mano.

## Calibración
Clic derecho en el botón flotante (o en el ícono de la bandeja) > **Calibrar...** abre una ventana con:
- **En vivo:** el gesto que se está reconociendo, el esqueleto de tu mano sobre el cuadro de la cámara con la
  zona del teclado marcada, y una barra por dedo contra su umbral (la barra debe pasar la marca cuando el dedo
  está estirado y quedar antes cuando está doblado: así se ajustan `finger.margin` y `thumb.margin`).
- **Ajustes por sección** (Scroll, Selector de ventanas, Swipe, Palma y puño, Activación, Reconocimiento,
  Cámara, Atajos). Los cambios **se aplican al momento**; **Guardar** los escribe en `config.properties`
  (conservando los comentarios). La flecha circular de cada ajuste lo vuelve a su valor de fábrica, y la
  rayita bajo cada deslizador marca dónde está ese valor.
- **Modo prueba:** reconoce los gestos sin tocar tu PC (la "Última acción" muestra qué habría hecho).
  Se desactiva al cerrar la ventana.
- Los ajustes de **Cámara** se aplican con el botón **Reiniciar detector**.

## Configuración
Todo está en `config.properties` (lo que no aparece usa el valor por defecto); reinicia la app
tras editarlo. Lo más útil:
- `dry.run=true`: solo imprime las acciones, no toca tu PC (para calibrar con `iniciar-consola.bat`).
- `camera.index` / `camera.backend`: qué cámara y con qué API (`dshow`, `msmf`; prueba `msmf` si ves imagen negra).
- `camera.mirror=false` si el scroll o el cambio de ventanas salen invertidos.
- `scroll.natural`, `scroll.sensitivity`, `scroll.inertia`, `scroll.friction.ms`: el tacto del scroll.
  `scroll.direction.lock=false` vuelve al scroll libre (el regreso de la mano también mueve la página).
- `switch.hold.ms`, `switch.after.scroll.ms`, `switch.step`, `switch.idle.ms`: el selector de ventanas (cuánto sostener los tres dedos, cuánto esperar tras un scroll, cuánto mover la palma por ventana, y si elige sola con la mano quieta).
- `transition.hold.ms`: cuánto sostener la palma / el puño antes de la transición que minimiza / restaura.
- `swipe.distance`, `swipe.return.ms`: el swipe con el índice.
- `action.*`: atajos por gesto (`WIN+D`, `ALT+F4`, `MEDIA:VOLUME_MUTE`, `MEDIA:PLAY_PAUSE`,
  `WINDOW:MINIMIZE`, `WINDOW:RESTORE`...). Incluye `action.PALM_TO_FIST`, `action.FIST_TO_PALM`,
  `action.SWIPE_RIGHT` y `action.SWIPE_LEFT`.
- `start.enabled=false` (por defecto): arranca apagado; se enciende con cuernos o clic en el boton.
- `typing.guard.ms` y `zone.max.y`: proteccion al teclear (ver abajo).

## Apagar el programa
Pasa el mouse sobre el boton flotante: aparece una **X roja** arriba a la derecha; un clic apaga todo
(tambien: clic derecho > "Apagar el programa", o icono de la bandeja > Salir).

## Proteccion al teclear
Al escribir, los dedos juntos parecen un gesto (p. ej. "asd" = tres dedos). Dos defensas:
1. El detector consulta si hay teclas pulsadas y, mientras escribes (+`typing.guard.ms`), ignora los gestos.
2. Solo se leen gestos con la mano por encima de `zone.max.y` (la mano sobre el teclado queda fuera).

## Ajustes si algo falla
- Cuenta dedos de más o de menos: sube/baja `finger.margin` (1.05 – 1.25); igual `thumb.margin` para el pulgar.
- El pulgar arriba/abajo no se reconoce: debe verse claramente separado del puño y apuntando hacia arriba o abajo en la imagen.
- Se activa solo: sube `horns.hold.ms` o `hold.activate.ms`.
- Scroll muy rápido o lento: `scroll.sensitivity`. Sin inercia: `scroll.inertia=0`.
- Mala detección: más luz frontal, sin contraluz, `camera.width=1280` / `camera.height=720`.

## Optimización
Ya incluido:
- **Apagado = casi sin consumo:** el detector sigue leyendo la cámara pero solo procesa `fps.idle` (8) fotogramas por segundo, suficiente para que los cuernos lo reactiven. Activo procesa `fps.active` (30).
- **`grab()` / `retrieve()`:** los fotogramas que se descartan nunca se decodifican; buffer de cámara de 1 para no acumular retraso.
- Modelo de mano ligero (`model_complexity=0`), vista previa **apagada** por defecto (dibujar ventana cuesta CPU), protocolo de texto de ~700 bytes por fotograma por `127.0.0.1`.
- Anti-parpadeo de gestos (3 fotogramas), *cooldowns* y comprobación de saltos para evitar falsos positivos.

Siguientes pasos posibles, de mayor a menor efecto:
1. Bajar la resolución (`camera.width=320`, `camera.height=240`): con la mano cerca de la cámara basta y reduce mucho el trabajo.
2. **Recorte de zona:** procesar solo la franja de la imagen sobre el teclado.
3. Pasar al API nuevo `HandLandmarker` de MediaPipe en modo `LIVE_STREAM` (asíncrono) cuando haya una versión estable compatible.
4. Entrenar un clasificador propio con tus manos (más robusto que las reglas geométricas) y gestos de dos manos.
5. Iniciar con Windows (acceso directo de `iniciar.bat` en `shell:startup`).

## Estructura
```
detector-de-gestos/
  config.properties        configuración
  instalar.bat  compilar.bat  iniciar.bat  iniciar-consola.bat  probar.bat
  detector/                detector.py (MediaPipe) + requirements.txt
  src/main/java/gestos/    motor: GestureEngine, GestureClassifier, ActionExecutor, EventServer, DetectorProcess, App...
  src/main/java/gestos/ui/ Overlay (botón flotante), Tray (bandeja), StatusIcon,
                           CalibrationWindow + LivePanel + Settings (ventana de calibración)
  src/test/java/gestos/    GestureEngineTest (manos sintéticas + reloj simulado)
  pom.xml                  opcional (Maven); compilar.bat usa javac
  logs/                    app.log y detector.log (se crea al ejecutar)
```

## Límites conocidos
- Una sola mano a la vez. Los gestos asumen la mano más o menos derecha en la imagen.
- Programas ejecutados como administrador ignoran teclas inyectadas por un proceso sin privilegios (ejecuta la app como administrador si lo necesitas).
- Las teclas de volumen las pulsa el detector de Python (Java no puede con `Robot`).
- Probado con manos sintéticas y una pantalla virtual; la calibración con tu cámara real puede requerir ajustar `config.properties`.
