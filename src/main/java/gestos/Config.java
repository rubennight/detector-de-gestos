package gestos;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

/**
 * Configuracion con valores por defecto centralizados: el archivo
 * config.properties es opcional y solo hace falta para cambiar algo.
 * Una clave presente pero vacia (action.POINT=) significa "desactivado".
 */
public final class Config {

    private static final Map<String, String> DEFAULTS = new HashMap<>();

    private static void d(String key, String value) {
        DEFAULTS.put(key, value);
    }

    static {
        // --- Aplicacion ---
        d("port", "5005");
        d("dry.run", "false");
        d("ui.enabled", "true");
        d("start.enabled", "false");
        d("horns.enable.arms", "true");

        // --- Detector (Python) ---
        d("detector.autostart", "true");
        d("detector.script", "detector/detector.py");
        d("python.path", "");
        d("camera.index", "0");
        d("camera.backend", "dshow");
        d("camera.width", "640");
        d("camera.height", "480");
        d("camera.mirror", "true");
        d("camera.mjpg", "false");
        d("camera.preview", "false");
        d("fps.active", "30");
        d("fps.idle", "8");

        // --- Tiempos (ms) ---
        d("hold.activate.ms", "600");
        d("hold.action.ms", "700");
        d("cooldown.ms", "1200");
        d("armed.timeout.ms", "8000");
        d("hand.lost.ms", "1500");
        d("horns.hold.ms", "800");
        d("horns.cooldown.ms", "1500");
        d("thumb.hold.ms", "300");
        d("volume.repeat.ms", "250");

        // --- Scroll tactil con inercia ---
        d("scroll.sensitivity", "40");      // notches de rueda por "alto de imagen" recorrido
        d("scroll.natural", "true");        // true = como el celular (la pagina sigue a la mano)
        d("scroll.inertia", "1.0");         // 0 = sin inercia; 1.5 = empuje mas largo
        d("scroll.friction.ms", "450");     // cuanto tarda en frenarse (mayor = desliza mas)
        d("scroll.flick.min", "6");         // velocidad minima (notches/s) para que haya inercia
        d("scroll.stop.velocity", "1.5");
        d("scroll.max.velocity", "60");
        d("scroll.direction.lock", "true"); // el regreso de la mano no deshace el scroll
        d("scroll.lock.distance", "0.02");  // recorrido que fija el sentido
        d("scroll.lock.keep.ms", "1000");   // sin dos dedos este tiempo = sentido libre otra vez

        // --- Selector de ventanas (ALT+TAB mantenido) ---
        d("switch.enabled", "true");
        d("switch.hold.ms", "500");         // tres dedos quietos este tiempo para abrirlo
        d("switch.after.scroll.ms", "1000"); // no se abre si hubo scroll hace menos de esto
        d("switch.step", "0.10");           // recorrido lateral por cada ventana
        d("switch.direction.lock", "true"); // regresar la mano no deshace la seleccion
        d("switch.idle.ms", "0");           // >0: elegir sola tras la mano quieta este tiempo

        // --- Transiciones palma <-> puno ---
        d("transition.hold.ms", "300");     // la postura inicial debe sostenerse este tiempo
        d("transition.window.ms", "600");   // tiempo maximo para llegar a la postura final

        // --- Swipe con el indice ---
        d("swipe.distance", "0.15");        // recorrido horizontal del indice
        d("swipe.window.ms", "400");        // en este tiempo
        d("swipe.return.ms", "900");        // tras un swipe, el regreso de la mano se ignora
        d("swipe.repeat.ms", "350");        // pausa minima entre swipes iguales

        d("hold.still.distance", "0.05");   // gestos sostenidos: la mano debe estar quieta

        // --- Proteccion contra falsos positivos ---
        d("typing.guard.ms", "1500");   // sin gestos mientras se teclea y este tiempo despues
        d("zone.max.y", "0.78");        // la mano debe estar sobre esta altura (0 arriba, 1 abajo; 1 = sin zona)

        // --- Reconocimiento ---
        d("smooth.frames", "3");
        d("finger.margin", "1.1");
        d("thumb.margin", "1.1");

        // --- Acciones por gesto ---
        d("action.FIST", "WIN+D");
        d("action.POINT", "WIN+TAB");
        d("action.THUMB_UP", "MEDIA:VOLUME_UP");
        d("action.THUMB_DOWN", "MEDIA:VOLUME_DOWN");
        d("action.PALM_TO_FIST", "WINDOW:MINIMIZE");
        d("action.FIST_TO_PALM", "WINDOW:RESTORE");
        d("action.SWIPE_RIGHT", "CTRL+TAB");
        d("action.SWIPE_LEFT", "CTRL+SHIFT+TAB");
    }

    private final Properties props = new Properties();
    private final Path baseDir;

    private Config(Path baseDir) {
        this.baseDir = baseDir;
    }

    /** Solo valores por defecto (pruebas). */
    public static Config defaults() {
        return new Config(Path.of("").toAbsolutePath());
    }

    /** Carga el archivo si existe; si no, usa los valores por defecto. */
    public static Config load(Path file) throws IOException {
        Path abs = file.toAbsolutePath();
        Path base = abs.getParent() != null ? abs.getParent() : Path.of("").toAbsolutePath();
        Config c = new Config(base);
        if (Files.exists(abs)) {
            try (InputStream in = Files.newInputStream(abs)) {
                c.props.load(in);
            }
            System.out.println("[Config] Cargada: " + abs);
        } else {
            System.out.println("[Config] No existe " + abs + ": uso valores por defecto.");
        }
        return c;
    }

    public Config with(String key, String value) {
        props.setProperty(key, value);
        return this;
    }

    public Path baseDir() {
        return baseDir;
    }

    public String str(String key) {
        String v = props.getProperty(key);
        if (v == null) v = DEFAULTS.getOrDefault(key, "");
        return v.trim();
    }

    public double num(String key) {
        return Double.parseDouble(str(key));
    }

    public long lng(String key) {
        return (long) Double.parseDouble(str(key));
    }

    public int integer(String key) {
        return (int) Double.parseDouble(str(key));
    }

    public boolean bool(String key) {
        return Boolean.parseBoolean(str(key));
    }
}
