package gestos;

import gestos.GestureEngine.State;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;

/**
 * Pruebas del motor sin camara ni Robot: manos sinteticas + reloj simulado.
 * Ejecutar con probar.bat (o java -cp target/classes:target/test-classes gestos.GestureEngineTest).
 */
public class GestureEngineTest {

    static int checks = 0;
    static int failures = 0;

    static void check(String name, boolean ok) {
        checks++;
        if (!ok) failures++;
        System.out.println((ok ? "  ok   " : "  FALLO ") + name);
    }

    // ------------------------------------------------------------ utilidades

    /** Registra lo que el motor intenta hacer. */
    static class Rec implements ActionSink {
        final List<String> log = new ArrayList<>();

        public void scroll(int n) { log.add("scroll:" + n); }
        public void combo(String s) { log.add("combo:" + s); }
        public void keyDown(String k) { log.add("down:" + k); }
        public void keyUp(String k) { log.add("up:" + k); }

        long count(String prefix) {
            return log.stream().filter(s -> s.startsWith(prefix)).count();
        }

        int scrollSum() {
            return log.stream().filter(s -> s.startsWith("scroll:"))
                    .mapToInt(s -> Integer.parseInt(s.substring(7))).sum();
        }

        int lastIndex(String exact) { return log.lastIndexOf(exact); }
    }

    enum Thumb { TUCKED, UP, DOWN, SIDE }

    static final boolean[] PALM = {true, true, true, true};
    static final boolean[] FIST = {false, false, false, false};
    static final boolean[] POINT = {true, false, false, false};
    static final boolean[] TWO = {true, true, false, false};
    static final boolean[] THREE = {true, true, true, false};
    static final boolean[] HORNS = {true, false, false, true};

    /** Mano sintetica. Muneca en (0.5, 0.9); los dedos apuntan hacia arriba en la imagen. */
    static Hand hand(boolean[] ext, Thumb thumb, double ox, double oy) {
        double[] x = new double[21];
        double[] y = new double[21];
        x[0] = 0.5;
        y[0] = 0.9;
        for (int f = 0; f < 4; f++) {
            int b = 5 + 4 * f;
            double px = 0.42 + 0.06 * f;
            for (int k = 0; k < 4; k++) x[b + k] = px;
            y[b] = 0.6;
            y[b + 1] = 0.5;
            y[b + 2] = ext[f] ? 0.4 : 0.6;
            y[b + 3] = ext[f] ? 0.3 : 0.65;
        }
        double[][] t = switch (thumb) {   // landmarks 1..4
            case TUCKED -> new double[][]{{0.44, 0.82}, {0.40, 0.80}, {0.43, 0.70}, {0.45, 0.62}};
            case UP -> new double[][]{{0.43, 0.85}, {0.40, 0.80}, {0.37, 0.65}, {0.34, 0.50}};
            case DOWN -> new double[][]{{0.43, 0.75}, {0.40, 0.80}, {0.37, 0.90}, {0.34, 0.99}};
            case SIDE -> new double[][]{{0.43, 0.85}, {0.40, 0.80}, {0.27, 0.79}, {0.15, 0.78}};
        };
        for (int i = 0; i < 4; i++) {
            x[1 + i] = t[i][0];
            y[1 + i] = t[i][1];
        }
        for (int i = 0; i < 21; i++) {
            x[i] += ox;
            y[i] += oy;
        }
        return new Hand(x, y);
    }

    static Hand hand(boolean[] ext) {
        return hand(ext, Thumb.TUCKED, 0, 0);
    }

    /** Motor + reloj simulado a ~30 fps. */
    static class Sim {
        final Rec rec = new Rec();
        final GestureEngine e;
        long t = 100_000;

        Sim(Config cfg) {
            e = new GestureEngine(cfg, rec);
        }

        void hold(Hand h, double seconds) {
            for (int i = 0, n = (int) (seconds * 30); i < n; i++) {
                e.onHand(h, t);
                t += 33;
            }
        }

        void move(IntFunction<Hand> f, int frames) {
            for (int i = 0; i < frames; i++) {
                e.onHand(f.apply(i), t);
                t += 33;
            }
        }

        void none(double seconds) {
            for (int i = 0, n = (int) (seconds * 30); i < n; i++) {
                e.onNoHand(t);
                t += 33;
            }
        }

        State state() { return e.status().state(); }
    }

    // ----------------------------------------------------------------- pruebas

    static void classifier() {
        System.out.println("Clasificador");
        GestureClassifier c = new GestureClassifier(1.1, 1.1);
        check("palma abierta", c.classify(hand(PALM)) == Gesture.OPEN_PALM);
        check("puno (pulgar doblado)", c.classify(hand(FIST)) == Gesture.FIST);
        check("indice", c.classify(hand(POINT)) == Gesture.POINT);
        check("dos dedos", c.classify(hand(TWO)) == Gesture.TWO_FINGERS);
        check("tres dedos", c.classify(hand(THREE)) == Gesture.THREE_FINGERS);
        check("cuernos", c.classify(hand(HORNS)) == Gesture.HORNS);
        check("cuernos con pulgar afuera (te quiero)", c.classify(hand(HORNS, Thumb.UP, 0, 0)) == Gesture.HORNS);
        check("pulgar arriba", c.classify(hand(FIST, Thumb.UP, 0, 0)) == Gesture.THUMB_UP);
        check("pulgar abajo", c.classify(hand(FIST, Thumb.DOWN, 0, 0)) == Gesture.THUMB_DOWN);
        check("pulgar hacia un lado se ignora", c.classify(hand(FIST, Thumb.SIDE, 0, 0)) == Gesture.NONE);
    }

    static void flujoCompleto() {
        System.out.println("Flujo completo");
        Sim s = new Sim(Config.defaults().with("start.enabled", "true"));
        check("arranca ACTIVADO en espera (IDLE)", s.state() == State.IDLE);

        s.hold(hand(FIST), 1.0);
        s.hold(hand(FIST, Thumb.UP, 0, 0), 1.0);
        check("en IDLE se ignora puno y pulgar", s.rec.log.isEmpty());

        s.hold(hand(PALM), 0.8);
        check("palma sostenida arma el sistema", s.state() == State.ARMED);

        // --- volumen ---
        s.rec.log.clear();
        s.hold(hand(FIST, Thumb.UP, 0, 0), 1.2);
        long up = s.rec.count("combo:MEDIA:VOLUME_UP");
        check("pulgar arriba repite volumen (" + up + " pasos)", up >= 3 && up <= 5);
        s.rec.log.clear();
        s.hold(hand(FIST, Thumb.DOWN, 0, 0), 1.0);
        long down = s.rec.count("combo:MEDIA:VOLUME_DOWN");
        check("pulgar abajo baja volumen (" + down + " pasos)", down >= 2 && down <= 4);

        // --- scroll con inercia ---
        s.rec.log.clear();
        s.move(i -> hand(TWO, Thumb.TUCKED, 0, -0.20 + i * 0.01), 30);
        int dragged = s.rec.scrollSum();
        check("dos dedos bajando: la pagina sigue a la mano (natural, suma " + dragged + ")", dragged < 0);
        s.move(i -> hand(FIST, Thumb.TUCKED, 0, 0.10 + i * 0.01), 8);   // suelta en movimiento
        long before = s.rec.count("scroll:");
        s.none(1.5);
        long after = s.rec.count("scroll:");
        check("soltar con empujon deja inercia (" + (after - before) + " pasos extra)", after - before >= 2);
        int sign = Integer.signum(dragged);
        boolean mismoSentido = s.rec.log.subList((int) before, (int) after).stream()
                .allMatch(x -> Integer.signum(Integer.parseInt(x.substring(7))) == sign);
        check("la inercia sigue el mismo sentido", mismoSentido);
        s.none(1.0);
        check("la inercia se frena sola", s.rec.count("scroll:") == after);

        // --- selector de ventanas: tres dedos, mover la palma, cerrar el puno ---
        s.hold(hand(PALM), 0.8);
        check("se vuelve a armar", s.state() == State.ARMED);
        s.hold(hand(PALM), 1.4);                     // espera el cooldown (mano quieta no dispara)
        s.rec.log.clear();
        s.move(i -> hand(PALM, Thumb.TUCKED, -0.2 + i * 0.025, 0), 25);
        s.move(i -> hand(PALM, Thumb.TUCKED, 0.4, -i * 0.02), 10);
        check("mover o subir la palma ya no abre ALT+TAB", !s.rec.log.contains("down:ALT"));
        s.hold(hand(THREE, Thumb.TUCKED, 0, -0.18), 0.4);
        check("tres dedos un instante aun no lo abre", !s.rec.log.contains("down:ALT"));
        s.hold(hand(THREE, Thumb.TUCKED, 0, -0.18), 0.5);
        check("tres dedos quietos abren ALT+TAB y mantienen ALT",
                s.rec.log.contains("down:ALT") && s.rec.count("combo:TAB") == 1);
        check("tres dedos ya no abren el menu de inicio", s.rec.count("combo:WIN") == 0);
        s.move(i -> hand(PALM, Thumb.TUCKED, i * 0.025, -0.18), 17);
        long tabs = s.rec.count("combo:TAB");
        check("mover la palma a la derecha avanza el selector (" + tabs + " TAB)", tabs >= 4);
        s.hold(hand(PALM, Thumb.TUCKED, 0.4, -0.18), 2.0);
        check("con la palma quieta el selector sigue abierto", !s.rec.log.contains("up:ALT"));
        s.move(i -> hand(PALM, Thumb.TUCKED, 0.4 - i * 0.025, -0.18), 10);
        check("regresar la mano no regresa la seleccion", s.rec.count("combo:SHIFT+TAB") == 0);
        s.move(i -> hand(PALM, Thumb.TUCKED, 0.175 + i * 0.025, -0.18), 10);
        long tabs2 = s.rec.count("combo:TAB");
        check("y al volver a avanzar sigue desde ahi (" + (tabs2 - tabs) + " TAB mas)", tabs2 - tabs >= 2);
        s.none(0.1);                                                    // parpadeo sin mano
        s.move(i -> hand(PALM, Thumb.TUCKED, 0.4 - i * 0.025, -0.18), 10);
        check("un parpadeo no libera el sentido", s.rec.count("combo:SHIFT+TAB") == 0);
        s.hold(hand(THREE, Thumb.TUCKED, 0.4, -0.18), 0.3);             // tres dedos un instante
        s.move(i -> hand(PALM, Thumb.TUCKED, 0.4 - i * 0.025, -0.18), 10);
        check("tras tres dedos un instante, a la izquierda retrocede (SHIFT+TAB)",
                s.rec.count("combo:SHIFT+TAB") >= 1);
        check("el selector sigue abierto", !s.rec.log.contains("up:ALT"));
        s.hold(hand(FIST, Thumb.TUCKED, 0.15, -0.18), 1.2);
        check("cerrar el puno elige la ventana (suelta ALT)", s.rec.log.contains("up:ALT"));
        check("ALT se suelta despues del ultimo TAB", s.rec.lastIndex("up:ALT") > s.rec.lastIndex("combo:SHIFT+TAB"));
        check("ese puno no minimiza ni dispara WIN+D",
                s.rec.count("combo:WINDOW") == 0 && s.rec.count("combo:WIN+D") == 0);

        // --- interruptor con cuernos ---
        s.hold(hand(PALM), 0.8);
        check("armado otra vez", s.state() == State.ARMED);
        s.hold(hand(HORNS), 1.2);
        check("cuernos sostenidos DESACTIVAN el detector", s.state() == State.DISABLED);
        s.rec.log.clear();
        s.hold(hand(FIST), 1.0);
        s.hold(hand(PALM), 1.5);
        s.hold(hand(FIST, Thumb.UP, 0, 0), 1.0);
        check("apagado: no hace nada (ni palma, ni puno, ni pulgar)", s.state() == State.DISABLED && s.rec.log.isEmpty());
        s.hold(hand(HORNS), 3.0);
        check("cuernos otra vez ACTIVAN (y no rebota aunque se sostengan 3 s)", s.state() == State.ARMED);
    }

    static void arranqueApagado() {
        System.out.println("Arranque apagado");
        Sim s = new Sim(Config.defaults().with("start.enabled", "false"));
        check("start.enabled=false arranca DISABLED", s.state() == State.DISABLED);
        s.hold(hand(PALM), 1.5);
        check("palma no lo enciende", s.state() == State.DISABLED);
        s.e.toggleEnabled();
        check("el boton flotante (toggleEnabled) lo enciende", s.state() == State.ARMED);
        s.e.toggleEnabled();
        check("y lo apaga", s.state() == State.DISABLED);
    }

    static void sinHorns() {
        System.out.println("Cuernos sin armar");
        Sim s = new Sim(Config.defaults().with("start.enabled", "false").with("horns.enable.arms", "false"));
        s.hold(hand(HORNS), 1.2);
        check("horns.enable.arms=false: cuernos dejan en espera (IDLE)", s.state() == State.IDLE);
    }

    static void cortarAltAlApagar() {
        System.out.println("Seguridad");
        Sim s = new Sim(Config.defaults().with("start.enabled", "true"));
        s.hold(hand(PALM), 0.8);
        s.hold(hand(PALM), 1.4);
        s.hold(hand(THREE), 1.0);
        check("hay sesion de ALT abierta", s.rec.log.contains("down:ALT") && !s.rec.log.contains("up:ALT"));
        s.e.toggleEnabled();
        check("apagar con el boton suelta ALT", s.rec.log.contains("up:ALT"));

        Sim c = new Sim(Config.defaults().with("start.enabled", "true"));
        c.hold(hand(PALM), 0.8);
        c.hold(hand(PALM), 1.4);
        c.hold(hand(THREE), 1.0);
        c.none(2.0);
        check("si la mano sale de cuadro, el selector se cancela (ESC y suelta ALT)",
                c.rec.lastIndex("combo:ESC") >= 0 && c.rec.lastIndex("up:ALT") > c.rec.lastIndex("combo:ESC"));
    }

    static void selectorVsScroll() {
        System.out.println("Selector vs scroll");
        Sim s = new Sim(Config.defaults().with("start.enabled", "true"));
        s.hold(hand(PALM), 0.8);
        s.hold(hand(PALM), 1.4);
        s.rec.log.clear();
        // remada de scroll en la que el anular "se abre" (tres dedos) y luego la palma
        s.move(i -> hand(TWO, Thumb.TUCKED, 0, 0.1 - i * 0.01), 12);
        s.move(i -> hand(PALM, Thumb.TUCKED, 0, -0.02 - i * 0.01), 6);
        s.hold(hand(THREE, Thumb.TUCKED, 0, -0.08), 0.8);
        check("tres dedos justo despues del scroll no abren ALT+TAB", !s.rec.log.contains("down:ALT"));
        s.hold(hand(THREE, Thumb.TUCKED, 0, -0.08), 0.8);
        check("pasado un momento si lo abren", s.rec.log.contains("down:ALT"));
        int antes = s.rec.scrollSum();
        s.move(i -> hand(TWO, Thumb.TUCKED, 0, -0.08 + i * 0.01), 15);
        check("con el selector abierto no se manda scroll", s.rec.scrollSum() == antes);
        s.move(i -> hand(THREE, Thumb.TUCKED, i * 0.03, -0.08), 10);
        check("tres dedos moviendose no mueven el selector", s.rec.count("combo:TAB") == 1);
    }

    static void configEnVivo() throws Exception {
        System.out.println("Configuracion en vivo");
        java.nio.file.Path tmp = java.nio.file.Files.createTempFile("gestos", ".properties");
        java.nio.file.Files.writeString(tmp, String.join("\n",
                "# comentario de arriba",
                "swipe.distance=0.15",
                "",
                "# otro comentario",
                "dry.run = false",
                ""));
        Config c = Config.load(tmp);
        c.set("swipe.distance", "0.25");
        c.set("scroll.inertia", "0");
        c.save();
        String saved = java.nio.file.Files.readString(tmp);
        check("guardar conserva los comentarios", saved.contains("# comentario de arriba") && saved.contains("# otro comentario"));
        check("guardar reescribe la clave en su linea", saved.contains("swipe.distance=0.25") && !saved.contains("0.15"));
        check("guardar agrega las claves nuevas al final", saved.trim().endsWith("scroll.inertia=0"));
        check("y deja intactas las demas", saved.contains("dry.run=false"));
        Config back = Config.load(tmp);
        check("se vuelve a leer igual", back.str("swipe.distance").equals("0.25") && back.str("scroll.inertia").equals("0"));
        c.set("swipe.distance", "0.40");
        c.reloadFromFile();
        check("descartar vuelve a lo guardado", c.str("swipe.distance").equals("0.25"));
        java.nio.file.Files.deleteIfExists(tmp);

        // reload(): el motor toma los valores nuevos sin reiniciar
        Config live = Config.defaults().with("start.enabled", "true").with("swipe.distance", "0.40");
        Sim s = new Sim(live);
        s.hold(hand(PALM), 0.8);
        s.hold(hand(POINT), 0.2);
        s.move(i -> hand(POINT, Thumb.TUCKED, i * 0.03, 0), 8);
        check("con swipe.distance=0.40 un swipe corto no cuenta", s.rec.count("combo:CTRL+TAB") == 0);
        live.set("swipe.distance", "0.15");
        s.e.reload();
        s.hold(hand(POINT, Thumb.TUCKED, 0.21, 0), 0.3);
        s.move(i -> hand(POINT, Thumb.TUCKED, 0.21 + i * 0.03, 0), 8);
        check("tras reload() el mismo swipe ya cuenta", s.rec.count("combo:CTRL+TAB") == 1);
        check("reload() conserva el estado (sigue activo)", s.state() == State.ARMED);

        // los fotogramas llegan a los oyentes (ventana de calibracion)
        List<GestureEngine.Frame> frames = new ArrayList<>();
        s.e.addListener(new GestureEngine.Listener() {
            public void onStatus(GestureEngine.Status st) { }
            public void onFrame(GestureEngine.Frame f) { frames.add(f); }
        });
        s.hold(hand(TWO), 0.2);
        s.none(0.1);
        GestureEngine.Frame withHand = frames.get(0);
        check("cada fotograma informa gesto y proporciones",
                withHand.raw() == Gesture.TWO_FINGERS && withHand.ratios().length == 5
                        && withHand.ratios()[1] > withHand.fingerMargin() && withHand.ratios()[3] < withHand.fingerMargin());
        check("y los fotogramas sin mano tambien", frames.get(frames.size() - 1).hand() == null);
    }

    static void scrollSinRegreso() {
        System.out.println("Scroll sin regreso");
        Sim s = new Sim(Config.defaults().with("start.enabled", "true").with("scroll.inertia", "0"));
        s.hold(hand(PALM), 0.8);
        s.rec.log.clear();
        s.move(i -> hand(TWO, Thumb.TUCKED, 0, -0.15 + i * 0.01), 20);    // baja
        int bajada = s.rec.scrollSum();
        check("primer movimiento hace scroll (" + bajada + ")", bajada < -3);
        s.move(i -> hand(TWO, Thumb.TUCKED, 0, 0.04 - i * 0.01), 20);     // regresa
        check("regresar la mano no deshace el scroll", s.rec.scrollSum() == bajada);
        s.move(i -> hand(TWO, Thumb.TUCKED, 0, -0.15 + i * 0.01), 20);    // otra "remada"
        int dos = s.rec.scrollSum();
        check("la segunda remada sigue en el mismo sentido (" + dos + ")", dos < bajada);
        s.none(0.2);                                                       // parpadeo sin mano
        s.move(i -> hand(TWO, Thumb.TUCKED, 0, 0.04 - i * 0.01), 20);
        check("perder la mano un instante no invierte el sentido", s.rec.scrollSum() == dos);
        s.hold(hand(FIST), 0.4);                                           // cerrar la mano libera
        s.move(i -> hand(TWO, Thumb.TUCKED, 0, 0.04 - i * 0.01), 20);
        check("tras cerrar la mano se puede ir al otro sentido", s.rec.scrollSum() > dos);
    }

    static void minimizarRestaurar() {
        System.out.println("Minimizar / restaurar");
        Sim s = new Sim(Config.defaults().with("start.enabled", "true"));
        s.hold(hand(PALM), 0.8);
        s.hold(hand(PALM), 0.5);
        s.hold(hand(FIST), 0.5);
        check("la palma que armo el sistema no minimiza al cerrarse", s.rec.count("combo:WINDOW") == 0);
        s.hold(hand(FIST), 1.0);       // se pasa de 0.7 s: WIN+D
        s.rec.log.clear();
        s.hold(hand(PALM), 1.0);
        check("un puno ya usado (WIN+D) no restaura al abrirse", s.rec.count("combo:WINDOW") == 0);
        s.hold(hand(FIST), 1.4);
        check("palma -> puno minimiza", s.rec.count("combo:WINDOW:MINIMIZE") == 1);
        check("ese puno no dispara WIN+D", s.rec.count("combo:WIN+D") == 0);
        s.hold(hand(PALM), 0.5);
        check("puno -> palma restaura", s.rec.count("combo:WINDOW:RESTORE") == 1);

        Sim q = new Sim(Config.defaults().with("start.enabled", "true"));
        q.hold(hand(PALM), 0.8);
        q.hold(hand(FIST), 0.4);
        q.hold(hand(PALM), 1.0);
        q.hold(hand(FIST), 0.3);
        q.hold(hand(PALM), 0.5);
        check("abrir enseguida tras minimizar no restaura (pausa minima)",
                q.rec.count("combo:WINDOW:MINIMIZE") == 1 && q.rec.count("combo:WINDOW:RESTORE") == 0);
        q.hold(hand(PALM, Thumb.TUCKED, 0, 0), 0.1);
        q.move(i -> hand(i % 2 == 0 ? PALM : THREE), 4);   // ruido: no es una postura sostenida
        check("parpadeos de postura no disparan transiciones", q.rec.count("combo:WINDOW") == 1);
    }

    static void swipeIndice() {
        System.out.println("Swipe con el indice");
        Sim s = new Sim(Config.defaults().with("start.enabled", "true"));
        s.hold(hand(PALM), 0.8);
        s.hold(hand(POINT), 0.2);
        s.rec.log.clear();
        s.move(i -> hand(POINT, Thumb.TUCKED, i * 0.03, 0), 8);           // a la derecha
        check("indice a la derecha = CTRL+TAB", s.rec.count("combo:CTRL+TAB") == 1);
        s.move(i -> hand(POINT, Thumb.TUCKED, 0.21 - i * 0.03, 0), 8);    // regresa
        check("regresar la mano no hace CTRL+SHIFT+TAB", s.rec.count("combo:CTRL+SHIFT+TAB") == 0);
        s.move(i -> hand(POINT, Thumb.TUCKED, i * 0.03, 0), 8);           // otra vez
        check("swipes seguidos al mismo lado avanzan otra pestana", s.rec.count("combo:CTRL+TAB") == 2);
        check("mover el indice no dispara WIN+TAB", s.rec.count("combo:WIN+TAB") == 0);

        s.hold(hand(POINT, Thumb.TUCKED, 0.21, 0), 1.2);
        s.rec.log.clear();
        s.move(i -> hand(POINT, Thumb.TUCKED, 0.21 - i * 0.03, 0), 8);    // a la izquierda
        check("indice a la izquierda = CTRL+SHIFT+TAB", s.rec.count("combo:CTRL+SHIFT+TAB") == 1);

        Sim w = new Sim(Config.defaults().with("start.enabled", "true"));
        w.hold(hand(PALM), 0.8);
        w.hold(hand(PALM), 1.4);
        w.rec.log.clear();
        w.hold(hand(POINT), 1.2);
        check("indice quieto sigue siendo WIN+TAB", w.rec.count("combo:WIN+TAB") == 1);
    }

    static void tecleando() {
        System.out.println("Escribiendo en el teclado");
        Sim s = new Sim(Config.defaults().with("start.enabled", "true"));
        // el usuario teclea "asd": tres dedos juntos + senal T cada 100 ms
        for (int i = 0; i < 60; i++) {
            s.e.onTyping(s.t);
            s.e.onHand(hand(THREE), s.t);
            s.t += 33;
        }
        check("teclear no dispara nada", s.rec.log.isEmpty());
        s.e.onTyping(s.t);
        s.hold(hand(FIST), 1.5);
        check("puno mientras se teclea no dispara WIN+D", !s.rec.log.stream().anyMatch(x -> x.contains("WIN+D")));
        // pasado el tiempo de guarda, el gesto vuelve a funcionar
        s.none(2.0);
        s.hold(hand(PALM), 0.8);
        s.hold(hand(PALM), 1.4);
        s.hold(hand(FIST), 1.0);
        check("tras dejar de teclear, vuelve a funcionar", s.rec.log.stream().anyMatch(x -> x.contains("WIN+D")));
        // zona: mano muy abajo (sobre el teclado) se ignora
        Sim z = new Sim(Config.defaults().with("start.enabled", "true"));
        z.hold(hand(THREE, Thumb.TUCKED, 0, 0.3), 1.5);
        check("mano sobre el teclado (zona baja) se ignora", z.rec.log.isEmpty());
        // las teclas que inyecta el propio programa no cuentan como tecleo
        Sim k = new Sim(Config.defaults().with("start.enabled", "true"));
        k.hold(hand(PALM), 0.8);
        k.hold(hand(FIST), 1.0);
        k.e.onTyping(k.t);   // eco de la tecla inyectada
        check("eco de teclas propias no bloquea", k.e.status().state() != GestureEngine.State.DISABLED);
    }

    public static void main(String[] args) throws Exception {
        classifier();
        flujoCompleto();
        arranqueApagado();
        sinHorns();
        cortarAltAlApagar();
        configEnVivo();
        selectorVsScroll();
        scrollSinRegreso();
        minimizarRestaurar();
        swipeIndice();
        tecleando();
        System.out.println();
        System.out.println(checks + " comprobaciones, " + failures + " fallos");
        if (failures > 0) System.exit(1);
    }
}
