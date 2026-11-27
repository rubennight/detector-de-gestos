package gestos;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Lanza y vigila el detector de Python como proceso hijo. Si se cae (camara
 * ocupada, error, etc.) lo reinicia con una espera creciente. Su salida va a
 * logs/detector.log.
 */
public class DetectorProcess {

    private final Config cfg;
    private final Path baseDir;
    private final Path logFile;
    private volatile Process process;
    private volatile boolean stopping;
    private volatile boolean restarting;
    private volatile boolean previewOn;

    public DetectorProcess(Config cfg) {
        this.cfg = cfg;
        this.baseDir = cfg.baseDir();
        this.logFile = baseDir.resolve("logs").resolve("detector.log");
        this.previewOn = cfg.bool("camera.preview");
    }

    /** Se arma en cada arranque: asi un reinicio toma los ajustes de camara nuevos. */
    private List<String> command() {
        List<String> command = new ArrayList<>();
        command.add(resolvePython(cfg));
        command.add("-u");   // salida sin buffer: el log se ve en tiempo real
        command.add(baseDir.resolve(cfg.str("detector.script")).toString());
        command.add("--port");
        command.add(cfg.str("port"));
        command.add("--camera");
        command.add(String.valueOf(cfg.integer("camera.index")));
        command.add("--backend");
        command.add(cfg.str("camera.backend"));
        command.add("--width");
        command.add(String.valueOf(cfg.integer("camera.width")));
        command.add("--height");
        command.add(String.valueOf(cfg.integer("camera.height")));
        command.add("--fps");
        command.add(String.valueOf(cfg.integer("fps.active")));
        command.add("--idle-fps");
        command.add(String.valueOf(cfg.integer("fps.idle")));
        if (!cfg.bool("camera.mirror")) command.add("--no-mirror");
        if (cfg.bool("camera.mjpg")) command.add("--mjpg");
        if (!previewOn) command.add("--no-preview");
        return command;
    }

    /** Recuerda si la vista previa esta abierta, para conservarla al reiniciar. */
    public void setPreview(boolean on) {
        previewOn = on;
    }

    /** Cierra el detector y lo vuelve a abrir enseguida con la configuracion actual. */
    public void restart() {
        Process p = process;
        if (p == null) return;
        restarting = true;
        p.destroy();
    }

    private static String resolvePython(Config cfg) {
        String custom = cfg.str("python.path");
        if (!custom.isEmpty()) return custom;
        Path win = cfg.baseDir().resolve("detector/.venv/Scripts/python.exe");
        if (Files.exists(win)) return win.toString();
        Path nix = cfg.baseDir().resolve("detector/.venv/bin/python");
        if (Files.exists(nix)) return nix.toString();
        return "python";
    }

    public void start() {
        Thread t = new Thread(this::loop, "detector-process");
        t.setDaemon(true);
        t.start();
    }

    private void loop() {
        long backoff = 2000;
        try {
            Files.createDirectories(logFile.getParent());
        } catch (IOException e) {
            System.err.println("[Detector] No pude crear logs/: " + e.getMessage());
        }
        while (!stopping) {
            long started = System.currentTimeMillis();
            try {
                List<String> command = command();
                System.out.println("[Detector] Iniciando: " + String.join(" ", command));
                ProcessBuilder pb = new ProcessBuilder(command)
                        .directory(baseDir.toFile())
                        .redirectErrorStream(true)
                        .redirectOutput(ProcessBuilder.Redirect.appendTo(logFile.toFile()));
                process = pb.start();
                int code = process.waitFor();
                if (stopping) break;
                System.out.println("[Detector] Termino con codigo " + code + " (ver logs/detector.log).");
            } catch (IOException e) {
                System.out.println("[Detector] No se pudo iniciar: " + e.getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            // Si vivio un buen rato, el proximo reintento es rapido; si cae al instante, espera mas.
            backoff = System.currentTimeMillis() - started > 30_000 ? 2000 : Math.min(backoff * 2, 20_000);
            long wait = backoff;
            if (restarting) {           // reinicio pedido: sin espera larga
                restarting = false;
                backoff = 2000;
                wait = 500;
            }
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    public void stop() {
        stopping = true;
        Process p = process;
        if (p == null) return;
        p.destroy();
        try {
            if (!p.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) p.destroyForcibly();
        } catch (InterruptedException e) {
            p.destroyForcibly();
            Thread.currentThread().interrupt();
        }
    }

    public File logFile() {
        return logFile.toFile();
    }
}
