package gestos.ui;

import java.util.List;

/** Que ajustes muestra la ventana de calibracion, agrupados por seccion. */
final class Settings {

    enum Kind { NUM, BOOL, CHOICE, TEXT, RESOLUTION }

    record Setting(String key, String label, String help, Kind kind,
                   double min, double max, double step, String unit, String[] options) {

        static Setting num(String key, String label, String help, double min, double max, double step, String unit) {
            return new Setting(key, label, help, Kind.NUM, min, max, step, unit, null);
        }

        static Setting bool(String key, String label, String help) {
            return new Setting(key, label, help, Kind.BOOL, 0, 0, 0, "", null);
        }

        static Setting choice(String key, String label, String help, String... options) {
            return new Setting(key, label, help, Kind.CHOICE, 0, 0, 0, "", options);
        }

        static Setting text(String key, String label, String help) {
            return new Setting(key, label, help, Kind.TEXT, 0, 0, 0, "", null);
        }
    }

    /** needsRestart = los cambios se aplican al reiniciar el detector de Python (camara). */
    record Section(String title, String intro, boolean needsRestart, List<Setting> settings) { }

    static final String RES_KEY = "camera.resolution";   // clave virtual: camera.width x camera.height

    private Settings() { }

    static List<Section> all() {
        return List.of(
                new Section("Scroll",
                        "Dos dedos (índice + medio) y mover la mano. La página sigue a tu mano y, si "
                                + "sueltas con un empujón, sigue sola con inercia.",
                        false, List.of(
                        Setting.num("scroll.sensitivity", "Velocidad",
                                "Cuánto se desplaza la página por cada recorrido de la mano. Más alto = más rápido.",
                                5, 120, 1, ""),
                        Setting.bool("scroll.natural", "Scroll natural",
                                "Como en el celular: la página sigue a la mano. Apágalo para el estilo rueda del mouse."),
                        Setting.bool("scroll.direction.lock", "Fijar el sentido (remar)",
                                "El primer movimiento fija el sentido y regresar la mano no mueve la página. "
                                        + "Para cambiar de sentido, cierra la mano un instante."),
                        Setting.num("scroll.lock.distance", "Recorrido para fijar el sentido",
                                "Cuánto debe moverse la mano antes de decidir hacia dónde va el scroll "
                                        + "(fracción del alto de la imagen). Súbelo si arranca hacia el lado equivocado.",
                                0.005, 0.08, 0.005, ""),
                        Setting.num("scroll.inertia", "Inercia",
                                "Qué tan lejos llega el empujón al soltar. 0 = sin inercia.",
                                0, 3, 0.1, "×"),
                        Setting.num("scroll.friction.ms", "Frenado de la inercia",
                                "Cuánto tarda en frenarse. Mayor = desliza más tiempo.",
                                100, 1500, 10, "ms"),
                        Setting.num("scroll.flick.min", "Fuerza mínima del empujón",
                                "Velocidad mínima al soltar para que haya inercia. Súbelo si a veces sigue sola sin querer.",
                                1, 30, 0.5, ""))),

                new Section("Selector de ventanas",
                        "Tres dedos quietos abren ALT+TAB. Luego abre la palma y muévela a los lados para "
                                + "mover el selector; cierra el puño para elegir.",
                        false, List.of(
                        Setting.bool("switch.enabled", "Selector activado", "Apágalo para desactivar este gesto."),
                        Setting.num("switch.hold.ms", "Tiempo con tres dedos",
                                "Cuánto sostener los tres dedos (quietos) para abrirlo.",
                                200, 1500, 50, "ms"),
                        Setting.num("switch.after.scroll.ms", "Espera después del scroll",
                                "No se abre si hiciste scroll hace menos de este tiempo. Evita que se abra a media remada.",
                                0, 3000, 100, "ms"),
                        Setting.num("switch.step", "Recorrido por ventana",
                                "Cuánto mover la palma para pasar a la siguiente ventana (fracción del ancho). "
                                        + "Más bajo = más sensible.",
                                0.04, 0.30, 0.01, ""),
                        Setting.bool("switch.direction.lock", "Fijar el sentido",
                                "Puedes regresar la mano (p. ej. al llegar al borde del cuadro) sin que la selección "
                                        + "regrese. Para cambiar de sentido, haz tres dedos un instante."),
                        Setting.num("switch.idle.ms", "Elegir solo con la mano quieta",
                                "0 = espera a que cierres el puño. Si es mayor, elige solo tras ese tiempo sin moverte.",
                                0, 5000, 100, "ms"))),

                new Section("Swipe con el índice",
                        "Solo el índice y deslizar a un lado: siguiente / anterior pestaña del navegador.",
                        false, List.of(
                        Setting.num("swipe.distance", "Distancia del swipe",
                                "Cuánto debe recorrer el índice de lado a lado (fracción del ancho). "
                                        + "Súbelo si se dispara solo; bájalo si cuesta.",
                                0.05, 0.40, 0.01, ""),
                        Setting.num("swipe.window.ms", "Rapidez del swipe",
                                "El recorrido debe hacerse en menos de este tiempo.",
                                150, 1000, 25, "ms"),
                        Setting.num("swipe.return.ms", "Ignorar el regreso",
                                "Tras un swipe, el movimiento contrario se ignora este tiempo (es la mano regresando).",
                                0, 2000, 50, "ms"),
                        Setting.num("swipe.repeat.ms", "Pausa entre swipes",
                                "Tiempo mínimo entre dos swipes hacia el mismo lado.",
                                0, 1500, 50, "ms"))),

                new Section("Palma y puño",
                        "Palma → puño minimiza la ventana activa; puño → palma la restaura. "
                                + "El puño sostenido muestra el escritorio y el índice quieto, la vista de tareas.",
                        false, List.of(
                        Setting.num("transition.hold.ms", "Sostener antes de la transición",
                                "La palma (o el puño) debe verse este tiempo antes de cerrarla (o abrirla). "
                                        + "Evita disparos al mover la mano.",
                                100, 1500, 50, "ms"),
                        Setting.num("transition.window.ms", "Rapidez de la transición",
                                "Tiempo máximo para pasar de una postura a la otra.",
                                200, 1500, 50, "ms"),
                        Setting.num("hold.action.ms", "Sostener puño / índice",
                                "Cuánto sostener el puño (WIN+D) o el índice (WIN+TAB) quietos.",
                                200, 2000, 50, "ms"),
                        Setting.num("hold.still.distance", "Tolerancia de \"quieto\"",
                                "Cuánto puede moverse la mano y seguir contando como quieta.",
                                0.01, 0.20, 0.01, ""),
                        Setting.num("cooldown.ms", "Pausa entre acciones",
                                "Tiempo mínimo entre dos acciones (también entre minimizar y restaurar).",
                                0, 3000, 100, "ms"))),

                new Section("Activación",
                        "Cuernos (índice + meñique) encienden y apagan el detector; la palma abierta lo arma.",
                        false, List.of(
                        Setting.num("horns.hold.ms", "Sostener los cuernos",
                                "Súbelo si se enciende o apaga solo.", 300, 2500, 50, "ms"),
                        Setting.num("horns.cooldown.ms", "Pausa entre encendidos", "",
                                500, 4000, 100, "ms"),
                        Setting.bool("horns.enable.arms", "Cuernos dejan listo",
                                "Al encender con cuernos, quedar listo de inmediato (si no, pide la palma abierta)."),
                        Setting.num("hold.activate.ms", "Sostener la palma para armar", "",
                                200, 2000, 50, "ms"),
                        Setting.num("armed.timeout.ms", "Desarmar sin actividad",
                                "Tras este tiempo sin gestos queda en espera.", 2000, 30000, 500, "ms"),
                        Setting.num("hand.lost.ms", "Desarmar sin mano",
                                "Tras este tiempo sin ver la mano queda en espera.", 300, 5000, 100, "ms"),
                        Setting.num("thumb.hold.ms", "Pulgar: primer paso de volumen", "",
                                100, 1500, 50, "ms"),
                        Setting.num("volume.repeat.ms", "Pulgar: ritmo de repetición", "",
                                80, 1000, 10, "ms"),
                        Setting.bool("start.enabled", "Arrancar encendido",
                                "Se aplica la próxima vez que abras el programa."))),

                new Section("Reconocimiento",
                        "Cómo se cuentan los dedos. Usa el panel \"En vivo\": cada barra debe pasar la "
                                + "marca cuando el dedo está estirado y quedar antes cuando está doblado.",
                        false, List.of(
                        Setting.num("finger.margin", "Umbral de los dedos",
                                "Súbelo si cuenta dedos doblados como estirados; bájalo si no reconoce dedos estirados.",
                                0.90, 1.50, 0.01, ""),
                        Setting.num("thumb.margin", "Umbral del pulgar",
                                "Lo mismo para el pulgar (afuera vs. doblado sobre la palma).",
                                0.90, 1.50, 0.01, ""),
                        Setting.num("smooth.frames", "Anti-parpadeo",
                                "Fotogramas seguidos iguales para aceptar un gesto. Más = más estable pero más lento.",
                                1, 8, 1, "fot."),
                        Setting.num("zone.max.y", "Zona del teclado",
                                "La mano debe estar por encima de esta altura (0 = arriba, 1 = abajo). "
                                        + "En el panel \"En vivo\" es la línea punteada. 1.00 = sin zona.",
                                0.30, 1.00, 0.01, ""),
                        Setting.num("typing.guard.ms", "Pausa al teclear",
                                "Tras cada tecla, los gestos se ignoran este tiempo.",
                                0, 4000, 100, "ms"))),

                new Section("Cámara",
                        "Estos ajustes se aplican al reiniciar el detector (botón de abajo).",
                        true, List.of(
                        Setting.num("camera.index", "Cámara",
                                "0 = la primera cámara. Prueba 1, 2... si tienes varias (o el celular como webcam).",
                                0, 5, 1, ""),
                        Setting.choice("camera.backend", "Controlador",
                                "Si ves la imagen negra, prueba msmf.", "dshow", "msmf", "any"),
                        Setting.choice(RES_KEY, "Resolución",
                                "Más baja = menos CPU. Con la mano cerca de la cámara, 640×480 o menos basta.",
                                "320x240", "640x480", "960x540", "1280x720"),
                        Setting.bool("camera.mirror", "Efecto espejo",
                                "Apágalo si el scroll o el selector salen invertidos."),
                        Setting.bool("camera.mjpg", "Pedir MJPG",
                                "Más fps en algunas webcams; en otras da imagen negra."),
                        Setting.num("fps.active", "Fotogramas por segundo (activo)", "",
                                5, 60, 1, "fps"),
                        Setting.num("fps.idle", "Fotogramas por segundo (apagado)",
                                "Con el detector apagado basta poco para ver los cuernos; ahorra CPU.",
                                2, 30, 1, "fps"))),

                new Section("Atajos",
                        "Qué hace cada gesto. Formato: WIN+D, ALT+F4, CTRL+SHIFT+ESC, F5... "
                                + "Teclas multimedia: MEDIA:VOLUME_UP, MEDIA:PLAY_PAUSE, MEDIA:NEXT... "
                                + "Ventanas: WINDOW:MINIMIZE, WINDOW:RESTORE. Vacío = desactivado.",
                        false, List.of(
                        Setting.text("action.FIST", "Puño sostenido", ""),
                        Setting.text("action.POINT", "Índice sostenido", ""),
                        Setting.text("action.PALM_TO_FIST", "Palma → puño", ""),
                        Setting.text("action.FIST_TO_PALM", "Puño → palma", ""),
                        Setting.text("action.SWIPE_RIGHT", "Swipe a la derecha", ""),
                        Setting.text("action.SWIPE_LEFT", "Swipe a la izquierda", ""),
                        Setting.text("action.THUMB_UP", "Pulgar arriba", ""),
                        Setting.text("action.THUMB_DOWN", "Pulgar abajo", "")))
        );
    }
}
