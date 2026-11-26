package gestos;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Servidor TCP local (solo 127.0.0.1) que habla con el detector de Python.
 *
 * Detector -> Java (una linea por fotograma):
 *   H,x0,y0,...,x20,y20   mano detectada (42 numeros normalizados 0..1)
 *   N                     sin mano
 *   T                     se esta tecleando en el teclado fisico (los gestos se ignoran un rato)
 *
 * Java -> Detector:
 *   S,<estado>,<gesto>    estado actual (el detector baja los fps si DISABLED)
 *   A,<texto>             accion ejecutada (para la vista previa)
 *   P,<0|1>               mostrar u ocultar la vista previa de la camara
 *   X,<TECLA_MULTIMEDIA>  pulsar VOLUME_UP, VOLUME_DOWN, ...
 *   W,<MINIMIZE|RESTORE>  minimizar la ventana activa / restaurar la ultima minimizada
 *   Q                     cerrar
 */
public class EventServer {

    private final int port;
    private final GestureEngine engine;
    private final Object writeLock = new Object();

    private volatile PrintWriter out;
    private volatile boolean previewWanted;
    private volatile boolean closed;
    private ServerSocket server;

    public EventServer(int port, GestureEngine engine, boolean previewAtStart) {
        this.port = port;
        this.engine = engine;
        this.previewWanted = previewAtStart;
        engine.addListener(new GestureEngine.Listener() {
            @Override
            public void onStatus(GestureEngine.Status s) {
                send("S," + s.state() + "," + s.gesture());
            }

            @Override
            public void onAction(String description) {
                send("A," + description);
            }
        });
    }

    /** Abre el puerto. Falla si otra instancia ya lo tiene. */
    public void bind() throws IOException {
        server = new ServerSocket(port, 1, InetAddress.getLoopbackAddress());
    }

    public void send(String line) {
        PrintWriter w = out;
        if (w == null) return;
        synchronized (writeLock) {
            w.println(line);
        }
    }

    public void setPreview(boolean on) {
        previewWanted = on;
        send("P," + (on ? 1 : 0));
    }

    /** Bucle principal: atiende al detector y vuelve a esperar si se desconecta. */
    public void serve() {
        System.out.println("[Servidor] Escuchando en 127.0.0.1:" + port);
        while (!closed) {
            try (Socket s = server.accept();
                 BufferedReader in = new BufferedReader(
                         new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                 PrintWriter w = new PrintWriter(s.getOutputStream(), true, StandardCharsets.UTF_8)) {

                System.out.println("[Servidor] Detector conectado.");
                out = w;
                engine.setConnected(true);
                send("P," + (previewWanted ? 1 : 0));
                GestureEngine.Status st = engine.status();
                send("S," + st.state() + "," + st.gesture());

                String line;
                while ((line = in.readLine()) != null) {
                    handle(line);
                }
            } catch (IOException e) {
                if (!closed) System.out.println("[Servidor] Conexion cerrada: " + e.getMessage());
            }
            out = null;
            engine.onNoHand(System.currentTimeMillis());
            engine.shutdown();
            engine.setConnected(false);
            if (!closed) System.out.println("[Servidor] Esperando al detector...");
        }
    }

    public void close() {
        closed = true;
        send("Q");
        try {
            if (server != null) server.close();
        } catch (IOException ignored) {
        }
    }

    private void handle(String line) {
        long now = System.currentTimeMillis();
        if (line.startsWith("H,")) {
            String[] p = line.split(",");
            if (p.length != 43) return;   // "H" + 42 valores
            double[] x = new double[21];
            double[] y = new double[21];
            try {
                for (int i = 0; i < 21; i++) {
                    x[i] = Double.parseDouble(p[1 + 2 * i]);
                    y[i] = Double.parseDouble(p[2 + 2 * i]);
                }
            } catch (NumberFormatException e) {
                return;
            }
            engine.onHand(new Hand(x, y), now);
        } else if (line.startsWith("N")) {
            engine.onNoHand(now);
        } else if (line.startsWith("T")) {
            engine.onTyping(now);
        }
    }
}
