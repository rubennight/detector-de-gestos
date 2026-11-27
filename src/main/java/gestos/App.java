package gestos;

import gestos.ui.CalibrationWindow;
import gestos.ui.Overlay;
import gestos.ui.Tray;

import java.awt.GraphicsEnvironment;
import java.io.IOException;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

/**
 * Une todas las piezas: motor de gestos, servidor del detector, proceso de
 * Python y la interfaz (boton flotante + icono de bandeja).
 */
public final class App {

    private final Config cfg;
    private final ActionExecutor executor;
    private final GestureEngine engine;
    private final EventServer server;
    private final DetectorProcess detector;
    private final boolean ui;

    private volatile boolean preview;
    private Overlay overlay;
    private Tray tray;
    private CalibrationWindow calibration;

    public App(Config cfg) {
        this.cfg = cfg;
        this.preview = cfg.bool("camera.preview");
        this.ui = cfg.bool("ui.enabled") && !GraphicsEnvironment.isHeadless();
        this.executor = new ActionExecutor(cfg.bool("dry.run"));
        this.engine = new GestureEngine(cfg, executor);
        this.server = new EventServer(cfg.integer("port"), engine, preview);
        this.executor.setMediaSink(server::send);
        this.detector = new DetectorProcess(cfg);
    }

    public void start() {
        try {
            server.bind();
        } catch (IOException e) {
            String msg = "No pude abrir el puerto " + cfg.str("port")
                    + ". Probablemente ya hay otro Detector de gestos abierto.\n(" + e.getMessage() + ")";
            System.err.println("[App] " + msg);
            if (ui) JOptionPane.showMessageDialog(null, msg, "Detector de gestos", JOptionPane.ERROR_MESSAGE);
            System.exit(1);
        }

        Thread t = new Thread(server::serve, "event-server");
        t.start();

        if (cfg.bool("detector.autostart")) detector.start();

        Runtime.getRuntime().addShutdownHook(new Thread(this::shutdown, "shutdown"));

        if (ui) {
            SwingUtilities.invokeLater(() -> {
                overlay = new Overlay(this);
                overlay.setVisible(true);
                tray = Tray.create(this);
            });
        } else {
            System.out.println("[App] Sin interfaz grafica (modo consola).");
        }
    }

    // --- Acciones que usa la interfaz ---

    public GestureEngine engine() {
        return engine;
    }

    public void toggleEnabled() {
        engine.toggleEnabled();
    }

    public boolean previewOn() {
        return preview;
    }

    public void setPreview(boolean on) {
        preview = on;
        server.setPreview(on);
        detector.setPreview(on);
    }

    public Config config() {
        return cfg;
    }

    /** Aplica en vivo los cambios de configuracion (ventana de calibracion). */
    public void applyConfig() {
        engine.reload();
    }

    public boolean testMode() {
        return executor.isDryRun();
    }

    /** Modo prueba: los gestos se reconocen pero no tocan la PC. Devuelve el modo que quedo. */
    public boolean setTestMode(boolean on) {
        engine.shutdown();          // suelta ALT si el selector estaba abierto
        return executor.setDryRun(on);
    }

    /** Reinicia el detector de Python (para aplicar los ajustes de camara). */
    public void restartDetector() {
        detector.restart();
    }

    /** Abre (o trae al frente) la ventana de calibracion. Llamar en el hilo de Swing. */
    public void openCalibration() {
        if (calibration == null) calibration = new CalibrationWindow(this);
        calibration.open();
    }

    public boolean overlayVisible() {
        return overlay != null && overlay.isVisible();
    }

    public void setOverlayVisible(boolean on) {
        if (overlay != null) overlay.setVisible(on);
    }

    public void quit() {
        shutdown();
        System.exit(0);
    }

    private void shutdown() {
        engine.shutdown();
        executor.releaseAll();
        server.close();
        detector.stop();
    }
}
