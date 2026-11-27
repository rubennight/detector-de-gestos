package gestos;

import java.awt.AWTException;
import java.awt.GraphicsEnvironment;
import java.awt.Robot;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Ejecuta acciones sobre el sistema operativo con java.awt.Robot.
 * Si Robot no esta disponible (o dry.run=true) solo imprime lo que haria.
 *
 * Atajos: "WIN+D", "ALT+TAB", "CTRL+SHIFT+ESC"...
 * Teclas multimedia: "MEDIA:VOLUME_UP" etc. Java no puede pulsarlas con Robot,
 * asi que se delegan al detector de Python (ver setMediaSink). Igual las acciones de
 * ventana: "WINDOW:MINIMIZE" (minimiza la ventana activa), "WINDOW:RESTORE" (restaura la
 * ultima que se minimizo con gestos).
 */
public class ActionExecutor implements ActionSink {

    private Robot robot;
    private volatile boolean dryRun;
    private final Set<Integer> held = new LinkedHashSet<>();
    private volatile Consumer<String> mediaSink =
            line -> System.out.println("[Accion] " + line + " (sin destino)");

    public ActionExecutor(boolean forceDryRun) {
        this.dryRun = forceDryRun || !ensureRobot();
        if (dryRun) {
            System.out.println("[Ejecutor] MODO SIMULACION: las acciones solo se imprimen.");
        }
    }

    private boolean ensureRobot() {
        if (robot != null) return true;
        try {
            if (GraphicsEnvironment.isHeadless()) return false;
            robot = new Robot();
            robot.setAutoDelay(15);
            return true;
        } catch (AWTException | SecurityException e) {
            return false;
        }
    }

    public boolean isDryRun() {
        return dryRun;
    }

    /**
     * Modo prueba en caliente (ventana de calibracion): true = las acciones solo se imprimen.
     * Devuelve el modo que quedo (si no hay Robot disponible, sigue en simulacion).
     */
    public synchronized boolean setDryRun(boolean on) {
        if (on) {
            releaseAll();
            dryRun = true;
        } else {
            dryRun = !ensureRobot();
        }
        System.out.println("[Ejecutor] " + (dryRun ? "MODO SIMULACION" : "Modo real") + ".");
        return dryRun;
    }

    /**
     * Destino de lo que Java no puede hacer solo (el detector de Python lo ejecuta):
     * recibe lineas del protocolo, "X,VOLUME_UP" (tecla multimedia) o "W,MINIMIZE" (ventana).
     */
    public void setMediaSink(Consumer<String> sink) {
        this.mediaSink = sink;
    }

    @Override
    public void scroll(int notches) {
        if (dryRun) {
            System.out.println("[Accion] scroll " + notches);
            return;
        }
        robot.mouseWheel(notches);
    }

    @Override
    public synchronized void keyDown(String key) {
        if (dryRun) {
            System.out.println("[Accion] mantener " + key);
            return;
        }
        int code = keyCode(key.trim().toUpperCase());
        if (code == -1) return;
        robot.keyPress(code);
        held.add(code);
    }

    @Override
    public synchronized void keyUp(String key) {
        if (dryRun) {
            System.out.println("[Accion] soltar " + key);
            return;
        }
        int code = keyCode(key.trim().toUpperCase());
        if (code == -1) return;
        robot.keyRelease(code);
        held.remove(code);
    }

    /** Suelta cualquier tecla que haya quedado mantenida (al cerrar la app). */
    public synchronized void releaseAll() {
        if (robot == null) return;
        for (int code : new ArrayList<>(held)) robot.keyRelease(code);
        held.clear();
    }

    @Override
    public synchronized void combo(String spec) {
        if (spec == null || spec.isBlank()) return;

        if (spec.regionMatches(true, 0, "MEDIA:", 0, 6)) {
            String name = spec.substring(6).trim().toUpperCase();
            if (dryRun) {
                System.out.println("[Accion] media " + name);
            } else {
                mediaSink.accept("X," + name);
            }
            return;
        }
        if (spec.regionMatches(true, 0, "WINDOW:", 0, 7)) {
            String name = spec.substring(7).trim().toUpperCase();
            if (dryRun) {
                System.out.println("[Accion] ventana " + name);
            } else {
                mediaSink.accept("W," + name);
            }
            return;
        }

        if (dryRun) {
            System.out.println("[Accion] " + spec);
            return;
        }
        List<Integer> keys = new ArrayList<>();
        for (String token : spec.split("\\+")) {
            int code = keyCode(token.trim().toUpperCase());
            if (code == -1) {
                System.err.println("[Ejecutor] Tecla desconocida: " + token);
                return;
            }
            keys.add(code);
        }
        for (int k : keys) robot.keyPress(k);
        for (int i = keys.size() - 1; i >= 0; i--) robot.keyRelease(keys.get(i));
    }

    private static int keyCode(String t) {
        switch (t) {
            case "WIN":   return KeyEvent.VK_WINDOWS;
            case "ALT":   return KeyEvent.VK_ALT;
            case "CTRL":  return KeyEvent.VK_CONTROL;
            case "SHIFT": return KeyEvent.VK_SHIFT;
            case "TAB":   return KeyEvent.VK_TAB;
            case "ESC":   return KeyEvent.VK_ESCAPE;
            case "ENTER": return KeyEvent.VK_ENTER;
            case "SPACE": return KeyEvent.VK_SPACE;
            case "LEFT":  return KeyEvent.VK_LEFT;
            case "RIGHT": return KeyEvent.VK_RIGHT;
            case "UP":    return KeyEvent.VK_UP;
            case "DOWN":  return KeyEvent.VK_DOWN;
            default:
        }
        // F1..F12 (VK_F1 + n - 1 son consecutivos)
        if (t.matches("F([1-9]|1[0-2])")) {
            return KeyEvent.VK_F1 + Integer.parseInt(t.substring(1)) - 1;
        }
        // Una sola letra o digito
        if (t.length() == 1) {
            return KeyEvent.getExtendedKeyCodeForChar(t.charAt(0));
        }
        return -1;
    }
}
