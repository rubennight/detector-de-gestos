package gestos;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Maquina de estados que convierte posturas y movimientos en acciones.
 *
 *   DISABLED --(cuernos sostenidos)--> ARMED    (o IDLE si horns.enable.arms=false)
 *   ARMED/IDLE --(cuernos sostenidos)--> DISABLED
 *   IDLE  --(palma abierta sostenida)--> ARMED
 *   ARMED --(sin actividad / sin mano)--> IDLE
 *
 * En DISABLED solo los cuernos hacen algo; en IDLE solo la palma (y los cuernos).
 * Asi puedes teclear con las manos en cuadro sin disparar nada.
 *
 * Mientras esta ARMED:
 *   - Dos dedos + mover la mano      -> scroll "tactil": la pagina sigue a la mano y,
 *                                       si sueltas con un empujon, sigue con inercia.
 *   - Palma abierta + deslizar       -> cambio de ventanas tipo carrusel (ALT mantenido,
 *                                       un TAB por cada tramo recorrido; al cerrar la
 *                                       mano o dejarla quieta se suelta ALT y se elige).
 *   - Pulgar arriba / abajo          -> volumen, repitiendo mientras se sostiene.
 *   - Puno / 3 dedos / indice        -> action.<GESTO> sostenido (ver config).
 */
public class GestureEngine {

    public enum State { DISABLED, IDLE, ARMED }

    public record Status(State state, Gesture gesture, boolean connected) { }

    public interface Listener {
        void onStatus(Status status);

        default void onAction(String description) { }
    }

    private final Config cfg;
    private final ActionSink sink;
    private final GestureClassifier classifier;
    private final GestureSmoother smoother;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();

    // --- Parametros ---
    private final long activateMs, holdMs, cooldownMs, armedTimeoutMs, handLostMs;
    private final long hornsHoldMs, hornsCooldownMs, thumbHoldMs, repeatMs;
    private final long typingGuardMs;
    private final double zoneMaxY;
    private final boolean hornsArms;
    private final double scrollSens, inertiaGain, frictionMs, flickMin, stopVel, maxVel;
    private final boolean switchEnabled;
    private final double switchStart, switchStep;
    private final long switchIdleMs, switchWindowMs;

    // --- Estado ---
    private State state;
    private Gesture current = Gesture.NONE;
    private boolean connected = false;
    private long since, lastActivity, lastAction, lastSeen, lastToggle, lastRepeat, lastTick;
    private long typingUntil, lastInjected;
    private boolean fired;

    // scroll
    private Double prevY;
    private long prevScrollT, lastScrollMove;
    private double scrollAcc, scrollVel;     // notches y notches/s
    private double inertiaVel, inertiaAcc;

    // cambio de ventanas
    private boolean switching;
    private double switchAnchor;
    private long lastSwitchMove;
    private final Deque<double[]> trail = new ArrayDeque<>(); // {ts, x, y}

    public GestureEngine(Config cfg, ActionSink sink) {
        this.cfg = cfg;
        this.sink = sink;
        this.classifier = new GestureClassifier(cfg.num("finger.margin"), cfg.num("thumb.margin"));
        this.smoother = new GestureSmoother(cfg.integer("smooth.frames"));

        this.activateMs = cfg.lng("hold.activate.ms");
        this.holdMs = cfg.lng("hold.action.ms");
        this.cooldownMs = cfg.lng("cooldown.ms");
        this.armedTimeoutMs = cfg.lng("armed.timeout.ms");
        this.handLostMs = cfg.lng("hand.lost.ms");
        this.hornsHoldMs = cfg.lng("horns.hold.ms");
        this.hornsCooldownMs = cfg.lng("horns.cooldown.ms");
        this.hornsArms = cfg.bool("horns.enable.arms");
        this.thumbHoldMs = cfg.lng("thumb.hold.ms");
        this.repeatMs = cfg.lng("volume.repeat.ms");
        this.typingGuardMs = cfg.lng("typing.guard.ms");
        this.zoneMaxY = cfg.num("zone.max.y");

        double sens = Math.abs(cfg.num("scroll.sensitivity"));
        // "Natural" (como el celular): la pagina sigue a la mano. Mano arriba -> contenido sube.
        this.scrollSens = cfg.bool("scroll.natural") ? -sens : sens;
        this.inertiaGain = cfg.num("scroll.inertia");
        this.frictionMs = cfg.num("scroll.friction.ms");
        this.flickMin = cfg.num("scroll.flick.min");
        this.stopVel = cfg.num("scroll.stop.velocity");
        this.maxVel = cfg.num("scroll.max.velocity");

        this.switchEnabled = cfg.bool("switch.enabled");
        this.switchStart = cfg.num("switch.start.distance");
        this.switchStep = cfg.num("switch.step");
        this.switchIdleMs = cfg.lng("switch.idle.ms");
        this.switchWindowMs = cfg.lng("switch.window.ms");

        this.state = cfg.bool("start.enabled") ? State.IDLE : State.DISABLED;
    }

    // ------------------------------------------------------------------ API

    public void addListener(Listener l) {
        listeners.add(l);
    }

    public synchronized Status status() {
        return new Status(state, current, connected);
    }

    public synchronized void setConnected(boolean c) {
        if (connected == c) return;
        connected = c;
        notifyStatus();
    }

    public synchronized void toggleEnabled() {
        applyToggle(System.currentTimeMillis());
    }

    public synchronized void setEnabled(boolean on) {
        if ((state != State.DISABLED) != on) applyToggle(System.currentTimeMillis());
    }

    /** Suelta teclas y cancela inercia (al cerrar la app o perder la conexion). */
    public synchronized void shutdown() {
        long now = System.currentTimeMillis();
        endSwitch(now);
        inertiaVel = 0;
    }

    /** Un fotograma sin mano. */
    public synchronized void onNoHand(long now) {
        tick(now);
        if (current != Gesture.NONE) {
            leaveGesture(current, now);
            smoother.reset();
            current = Gesture.NONE;
            since = now;
            resetGestureTracking();
            notifyStatus();
        }
        if (state == State.ARMED && now - lastSeen > handLostMs && inertiaVel == 0) {
            setState(State.IDLE, now);
        }
    }

    /**
     * El detector avisa que se esta tecleando en el teclado fisico. Mientras dure la
     * guarda, los gestos se ignoran y el sistema se desarma: las manos sobre el teclado
     * se parecen mucho a los gestos (p. ej. "asd" son tres dedos seguidos).
     * Se ignoran los avisos que provoca el propio programa al inyectar teclas.
     */
    public synchronized void onTyping(long now) {
        if (now - lastInjected < 400) return;
        typingUntil = now + typingGuardMs;
        if (state == State.ARMED) setState(State.IDLE, now);
    }

    /** Un fotograma con mano. */
    public synchronized void onHand(Hand h, long now) {
        tick(now);
        lastSeen = now;
        // Se ignora la mano mientras se teclea o si esta en la zona del teclado (parte baja de la imagen).
        boolean blocked = now < typingUntil || (zoneMaxY < 1.0 && h.palmY() > zoneMaxY);
        Gesture g = smoother.update(blocked ? Gesture.NONE : classifier.classify(h));

        if (g != current) {
            leaveGesture(current, now);
            current = g;
            since = now;
            resetGestureTracking();
            notifyStatus();
        }
        long held = now - since;

        // Interruptor general: funciona en cualquier estado.
        if (g == Gesture.HORNS && !fired && held >= hornsHoldMs && now - lastToggle >= hornsCooldownMs) {
            fired = true;
            lastToggle = now;
            applyToggle(now);
            return;
        }

        switch (state) {
            case DISABLED -> { }
            case IDLE -> {
                if (g == Gesture.OPEN_PALM && held >= activateMs) {
                    setState(State.ARMED, now);
                    lastAction = now;   // el gesto de activacion no debe disparar un cambio de ventana
                    fired = true;
                }
            }
            case ARMED -> armed(g, h, held, now);
        }
    }

    // ------------------------------------------------------------ internals

    private void armed(Gesture g, Hand h, long held, long now) {
        if (now - lastActivity > armedTimeoutMs) {
            setState(State.IDLE, now);
            return;
        }
        switch (g) {
            case TWO_FINGERS -> handleScroll(h, now);
            case OPEN_PALM -> handleSwitcher(h, now);
            case THUMB_UP, THUMB_DOWN -> handleRepeat(g, held, now);
            case FIST, THREE_FINGERS, POINT -> handleHold(g, held, now);
            default -> { }
        }
    }

    private void resetGestureTracking() {
        fired = false;
        prevY = null;
        scrollAcc = 0;
        lastRepeat = 0;
        trail.clear();
    }

    /** Se llama al abandonar una postura: aqui nace la inercia y termina el carrusel. */
    private void leaveGesture(Gesture prev, long now) {
        if (prev == Gesture.TWO_FINGERS) releaseScroll(now);
        if (prev == Gesture.OPEN_PALM) endSwitch(now);
    }

    private void applyToggle(long now) {
        if (state == State.DISABLED) {
            setState(hornsArms ? State.ARMED : State.IDLE, now);
            announce("Detector ACTIVADO");
        } else {
            setState(State.DISABLED, now);
            announce("Detector DESACTIVADO");
        }
    }

    private void setState(State s, long now) {
        if (state == s) return;
        endSwitch(now);
        state = s;
        lastActivity = now;
        if (s == State.ARMED) lastSeen = now;
        inertiaVel = 0;
        inertiaAcc = 0;
        scrollVel = 0;
        trail.clear();
        prevY = null;
        scrollAcc = 0;
        System.out.println("[Estado] " + s);
        notifyStatus();
    }

    private void notifyStatus() {
        Status s = new Status(state, current, connected);
        for (Listener l : listeners) l.onStatus(s);
    }

    private void announce(String text) {
        System.out.println("[Gesto] " + text);
        for (Listener l : listeners) l.onAction(text);
    }

    // ---- Scroll tactil con inercia ----

    private void handleScroll(Hand h, long now) {
        double y = h.palmY();
        inertiaVel = 0;      // tocar detiene la inercia, como en el celular
        inertiaAcc = 0;
        // Un salto enorme entre fotogramas no es movimiento real (cambio de gesto, mano nueva).
        if (prevY != null && Math.abs(y - prevY) < 0.15) {
            double notches = (y - prevY) * scrollSens;
            scrollAcc += notches;
            int n = (int) scrollAcc;
            if (n != 0) {
                sink.scroll(n);
                scrollAcc -= n;
                lastActivity = now;
            }
            long dt = now - prevScrollT;
            if (dt > 0 && dt < 200) {
                double inst = notches / (dt / 1000.0);
                scrollVel = 0.6 * scrollVel + 0.4 * inst;   // velocidad suavizada
                if (Math.abs(inst) >= flickMin * 0.5) lastScrollMove = now;
            }
        }
        prevY = y;
        prevScrollT = now;
    }

    /** Al soltar el scroll con un empujon reciente, la pagina sigue y se frena sola. */
    private void releaseScroll(long now) {
        if (state == State.ARMED && now - lastScrollMove <= 150 && Math.abs(scrollVel) >= flickMin) {
            double v = scrollVel * inertiaGain;
            inertiaVel = Math.max(-maxVel, Math.min(maxVel, v));
            inertiaAcc = 0;
            lastTick = now;
        }
        scrollVel = 0;
    }

    /** Avanza la inercia; se llama en cada fotograma (con o sin mano). */
    private void tick(long now) {
        long dt = lastTick == 0 ? 0 : Math.min(now - lastTick, 100);
        lastTick = now;
        if (inertiaVel == 0 || dt <= 0 || state != State.ARMED) return;
        inertiaAcc += inertiaVel * dt / 1000.0;
        int n = (int) inertiaAcc;
        if (n != 0) {
            sink.scroll(n);
            inertiaAcc -= n;
            lastActivity = now;
        }
        inertiaVel *= Math.exp(-dt / frictionMs);
        if (Math.abs(inertiaVel) < stopVel) {
            inertiaVel = 0;
            inertiaAcc = 0;
        }
    }

    // ---- Cambio de ventanas tipo carrusel ----

    private void handleSwitcher(Hand h, long now) {
        if (!switchEnabled) return;
        double x = h.palmX();

        if (!switching) {
            trail.addLast(new double[]{now, x, h.palmY()});
            while (!trail.isEmpty() && now - trail.peekFirst()[0] > switchWindowMs) trail.removeFirst();
            if (trail.size() < 3 || now - lastAction < cooldownMs) return;

            double[] first = trail.peekFirst();
            double[] last = trail.peekLast();
            double dx = last[1] - first[1];
            double dy = last[2] - first[2];
            if (Math.abs(dx) >= switchStart && Math.abs(dy) < Math.abs(dx) * 0.5) {
                switching = true;
                lastInjected = now;
                sink.keyDown("ALT");
                switchStepKey(dx > 0 ? 1 : -1, now);
                switchAnchor = x;
                lastSwitchMove = now;
                lastActivity = now;
                trail.clear();
                announce("ALT+TAB");
            }
            return;
        }

        // Sesion activa: un paso por cada tramo recorrido desde el ancla.
        lastActivity = now;
        double d = x - switchAnchor;
        int guard = 0;
        while (Math.abs(d) >= switchStep && guard++ < 3) {
            int dir = d > 0 ? 1 : -1;
            switchStepKey(dir, now);
            switchAnchor += dir * switchStep;
            d = x - switchAnchor;
            lastSwitchMove = now;
        }
        if (now - lastSwitchMove > switchIdleMs) endSwitch(now);
    }

    private void switchStepKey(int dir, long now) {
        lastInjected = now;
        sink.combo(dir > 0 ? "TAB" : "SHIFT+TAB");
    }

    private void endSwitch(long now) {
        if (!switching) return;
        switching = false;
        lastInjected = now;
        sink.keyUp("ALT");      // al soltar ALT, Windows activa la ventana elegida
        lastAction = now;
        trail.clear();
    }

    // ---- Acciones sostenidas ----

    private void handleHold(Gesture g, long held, long now) {
        if (fired || held < holdMs || now - lastAction < cooldownMs) return;
        fire("action." + g.name(), now);
        fired = true;
    }

    /** Volumen: primer paso al sostener un instante, luego repite mientras dure el gesto. */
    private void handleRepeat(Gesture g, long held, long now) {
        if (held < thumbHoldMs) return;
        if (lastRepeat != 0 && now - lastRepeat < repeatMs) return;
        lastRepeat = now;
        fire("action." + g.name(), now);
    }

    private void fire(String key, long now) {
        String combo = cfg.str(key);
        if (combo.isEmpty()) return;
        lastInjected = now;
        sink.combo(combo);
        lastAction = now;
        lastActivity = now;
        announce(combo);
    }
}
