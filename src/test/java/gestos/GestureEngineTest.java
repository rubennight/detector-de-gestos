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

        // --- cambio de ventanas tipo carrusel ---
        s.hold(hand(PALM), 0.8);
        check("se vuelve a armar", s.state() == State.ARMED);
        s.hold(hand(PALM), 1.4);                     // espera el cooldown (mano quieta no dispara)
        s.rec.log.clear();
        s.move(i -> hand(PALM, Thumb.TUCKED, -0.2 + i * 0.025, 0), 25);
        check("deslizar la palma mantiene ALT", s.rec.log.contains("down:ALT"));
        long tabs = s.rec.count("combo:TAB");
        check("avanza una ventana por tramo recorrido (" + tabs + " TAB)", tabs >= 3);
        check("aun no se suelta ALT mientras se mueve", !s.rec.log.contains("up:ALT"));
        s.hold(hand(PALM, Thumb.TUCKED, -0.2 + 24 * 0.025, 0), 1.5);
        check("mano quieta suelta ALT y elige", s.rec.log.contains("up:ALT"));
        check("ALT se suelta despues del ultimo TAB", s.rec.lastIndex("up:ALT") > s.rec.lastIndex("combo:TAB"));

        s.hold(hand(PALM, Thumb.TUCKED, 0.68, 0), 1.4);
        s.rec.log.clear();
        s.move(i -> hand(PALM, Thumb.TUCKED, 0.68 - i * 0.025, 0), 20);
        check("deslizar a la izquierda retrocede (SHIFT+TAB)", s.rec.count("combo:SHIFT+TAB") >= 1);
        s.move(i -> hand(FIST, Thumb.TUCKED, 0.18, 0), 6);
        check("cerrar la mano elige la ventana (suelta ALT)", s.rec.log.contains("up:ALT"));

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
        s.move(i -> hand(PALM, Thumb.TUCKED, -0.2 + i * 0.025, 0), 15);
        check("hay sesion de ALT abierta", s.rec.log.contains("down:ALT") && !s.rec.log.contains("up:ALT"));
        s.e.toggleEnabled();
        check("apagar con el boton suelta ALT", s.rec.log.contains("up:ALT"));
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
        check("teclear no dispara WIN", !s.rec.log.stream().anyMatch(x -> x.contains("WIN")));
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
        check("mano sobre el teclado (zona baja) se ignora", !z.rec.log.stream().anyMatch(x -> x.contains("WIN")));
        // las teclas que inyecta el propio programa no cuentan como tecleo
        Sim k = new Sim(Config.defaults().with("start.enabled", "true"));
        k.hold(hand(PALM), 0.8);
        k.hold(hand(FIST), 1.0);
        k.e.onTyping(k.t);   // eco de la tecla inyectada
        check("eco de teclas propias no bloquea", k.e.status().state() != GestureEngine.State.DISABLED);
    }

    public static void main(String[] args) {
        classifier();
        flujoCompleto();
        arranqueApagado();
        sinHorns();
        cortarAltAlApagar();
        tecleando();
        System.out.println();
        System.out.println(checks + " comprobaciones, " + failures + " fallos");
        if (failures > 0) System.exit(1);
    }
}
