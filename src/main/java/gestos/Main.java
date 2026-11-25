package gestos;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Uso:  java -jar detector-de-gestos.jar [ruta/config.properties] [--log]
 *
 *   --log   escribe la salida en logs/app.log (para ejecutar sin consola con javaw)
 */
public class Main {

    public static void main(String[] args) throws IOException {
        Path configPath = Path.of("config.properties");
        boolean log = false;
        for (String a : args) {
            if (a.equals("--log")) log = true;
            else configPath = Path.of(a);
        }

        Config cfg = Config.load(configPath);

        if (log) {
            Path dir = cfg.baseDir().resolve("logs");
            Files.createDirectories(dir);
            PrintStream ps = new PrintStream(new FileOutputStream(dir.resolve("app.log").toFile(), true), true);
            System.setOut(ps);
            System.setErr(ps);
        }

        new App(cfg).start();
    }
}
