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
 *   - Dos dedos + mover la mano       -> scroll "tactil" con inercia. El sentido se fija con
 *                                        el primer movimiento: regresar la mano no deshace
 *                                        el scroll (como "remar"). Para invertirlo, cierra la mano.
 *   - Tres dedos quietos              -> abre ALT+TAB y lo mantiene; abrir la palma y moverla
 *                                        a los lados mueve el selector; cerrar el puno elige.
 *   - Palma -> puno                   -> action.PALM_TO_FIST (minimizar la ventana).
 *   - Puno -> palma                   -> action.FIST_TO_PALM (restaurar la ultima minimizada).
 *   - Indice + deslizar a un lado     -> action.SWIPE_RIGHT / SWIPE_LEFT (CTRL+TAB en el navegador).
 *   - Pulgar arriba / abajo           -> volumen, repitiendo mientras se sostiene.
 *   - Puno / indice quietos           -> action.<GESTO> sostenido (ver config).
 */
public class GestureEngine {

    public enum State { DISABLED, IDLE, ARMED }

    public record Status(State state, Gesture gesture, boolean connected) { }

    /**
     * Lo que ve el motor en un fotograma (para la ventana de calibracion).
     * hand == null si no hay mano. ratios: pulgar, indice, medio, anular, menique.
     */
    public record Frame(Hand hand, Gesture raw, Gesture stable, double[] ratios,
                        double fingerMargin, double thumbMargin, boolean blocked, long time) { }

    public interface Listener {
        void onStatus(Status status);

        default void onAction(String description) { }

        /** Cada fotograma (con o sin mano). Debe ser rapido: se llama desde el hilo del detector. */
        default void onFrame(Frame frame) { }
    }

    private final Config cfg;
    private final ActionSink sink;
    private GestureClassifier classifier;
    private GestureSmoother smoother;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();

    // --- Parametros ---
    private long activateMs, holdMs, cooldownMs, armedTimeoutMs, handLostMs;
    private long hornsHoldMs, hornsCooldownMs, thumbHoldMs, repeatMs;
    private long typingGuardMs;
    private double zoneMaxY;
    private boolean hornsArms;
    private double scrollSens, inertiaGain, frictionMs, flickMin, stopVel, maxVel;
    private boolean scrollLock;
    private double scrollLockDist;
    private long scrollLockKeepMs;
    private boolean switchEnabled, switchLock;
    private double switchStep;
    private long switchHoldMs, switchAfterScrollMs, switchIdleMs;
    private long transHoldMs, transWindowMs;
    private double swipeDist, holdStill;
    private long swipeWindowMs, swipeReturnMs, swipeRepeatMs;

    // --- Estado ---
    private State state;
    private Gesture current = Gesture.NONE;
    private boolean connected = false;
    private long since, lastActivity, lastAction, lastSeen, lastToggle, lastRepeat, lastTick;
    private long typingUntil, lastInjected;
    private boolean fired;
    // La postura ya se uso (armar, WIN+D, elegir ventana...) y no sirve como inicio de
    // transicion. Minimizar/restaurar NO la consumen: asi cerrar = minimizar y, si sostienes
    // el puno y vuelves a abrir, restaura.
    private boolean consumed;

    // transiciones palma <-> puno: ultima postura "real" que se abandono
    private Gesture prevPosture = Gesture.NONE;
    private long prevHeld, prevLeft;

    // acciones sostenidas: la mano debe estar quieta
    private long holdStart;
    private double holdX, holdY;

    // swipe con el indice
    private long lastSwipe, lastReturn;
    private int lastSwipeDir;

    // scroll
    private Double prevY;
    private long prevScrollT, lastScrollMove, lastScrollSeen;
    private double scrollAcc, scrollVel;     // notches y notches/s
    private double inertiaVel, inertiaAcc;
    private int lockDir;                     // sentido fijado del scroll (0 = aun libre)
    private double lockAcc;

    // cambio de ventanas
    private boolean switching;
    private double switchAnchor;
    private boolean anchorValid;
    private int switchDir;                   // sentido fijado del selector (0 = aun libre)
    private long lastSwitchMove;
    private final Deque<double[]> trail = new ArrayDeque<>(); // {ts, x, y}

    public GestureEngine(Config cfg, ActionSink sink) {
        this.cfg = cfg;
        this.sink = sink;
        loadParams();
        this.state = cfg.bool("start.enabled") ? State.IDLE : State.DISABLED;
    }

    /**
     * Vuelve a leer todos los parametros de la configuracion (la ventana de calibracion los
     * cambia en vivo). El estado (activado, armado...) se conserva; lo que estaba en curso
     * (scroll, selector de ventanas) se termina limpiamente.
     */
    public synchronized void reload() {
        long now = System.currentTimeMillis();
        endSwitch(now);
        inertiaVel = 0;
        inertiaAcc = 0;
        loadParams();
        current = Gesture.NONE;
        since = now;
        resetGestureTracking();
        notifyStatus();
    }

    private void loadParams() {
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
        this.scrollLock = cfg.bool("scroll.direction.lock");
        this.scrollLockDist = cfg.num("scroll.lock.distance");
        this.scrollLockKeepMs = cfg.lng("scroll.lock.keep.ms");

        this.switchEnabled = cfg.bool("switch.enabled");
        this.switchLock = cfg.bool("switch.direction.lock");
        this.switchHoldMs = cfg.lng("switch.hold.ms");
        this.switchAfterScrollMs = cfg.lng("switch.after.scroll.ms");
        this.switchStep = cfg.num("switch.step");
        this.switchIdleMs = cfg.lng("switch.idle.ms");

        this.transHoldMs = cfg.lng("transition.hold.ms");
        this.transWindowMs = cfg.lng("transition.window.ms");
        this.swipeDist = cfg.num("swipe.distance");
        this.swipeWindowMs = cfg.lng("swipe.window.ms");
        this.swipeReturnMs = cfg.lng("swipe.return.ms");
        this.swipeRepeatMs = cfg.lng("swipe.repeat.ms");
        this.holdStill = cfg.num("hold.still.distance");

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
        notifyFrame(new Frame(null, Gesture.NONE, Gesture.NONE, null, classifier.fingerMargin(),
                classifier.thumbMargin(), false, now));
        if (current != Gesture.NONE) {
            smoother.reset();
            changeGesture(Gesture.NONE, now);
        }
        // Si la mano se va con el selector de ventanas abierto, se cancela (no se elige nada).
        if (switching && now - lastSeen > handLostMs) cancelSwitch(now);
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
        Gesture raw = classifier.classify(h);
        Gesture g = smoother.update(blocked ? Gesture.NONE : raw);
        notifyFrame(new Frame(h, raw, g, GestureClassifier.ratios(h), classifier.fingerMargin(),
                classifier.thumbMargin(), blocked, now));

        if (g != current) changeGesture(g, now);
        long held = now - since;

        // Interruptor general: funciona en cualquier estado.
        if (g == Gesture.HORNS && !fired && held >= hornsHoldMs && now - lastToggle >= hornsCooldownMs) {
            fired = true;
            consumed = true;
            lastToggle = now;
            applyToggle(now);
            return;
        }

        switch (state) {
            case DISABLED -> { }
            case IDLE -> {
                if (g == Gesture.OPEN_PALM && held >= activateMs) {
                    setState(State.ARMED, now);
                    lastAction = now;   // el gesto de activacion no debe disparar nada mas
                    fired = true;
                    consumed = true;
                }
            }
            case ARMED -> armed(g, h, held, now);
        }
    }

    // ------------------------------------------------------------ internals

    private void armed(Gesture g, Hand h, long held, long now) {
        if (now - lastActivity > armedTimeoutMs && !switching) {
            setState(State.IDLE, now);
            return;
        }
        if (switching) {
            handleSwitchSession(g, h, now);
            return;
        }
        // Transiciones: se disparan al llegar a la postura final.
        if (!fired && now - lastAction >= cooldownMs) {
            if (g == Gesture.FIST && takeTransition(Gesture.OPEN_PALM, now)) {
                fired = true;
                fire("action.PALM_TO_FIST", now);
                return;
            }
            if (g == Gesture.OPEN_PALM && takeTransition(Gesture.FIST, now)) {
                fired = true;
                fire("action.FIST_TO_PALM", now);
                return;
            }
        }
        switch (g) {
            case TWO_FINGERS -> handleScroll(h, now);
            case THREE_FINGERS -> handleSwitcherOpen(h, now);
            case POINT -> {
                if (!handleSwipe(h, now)) handleHold(g, h, now);
            }
            case THUMB_UP, THUMB_DOWN -> handleRepeat(g, held, now);
            case FIST -> handleHold(g, h, now);
            default -> { }
        }
    }

    private void changeGesture(Gesture g, long now) {
        Gesture prev = current;
        long held = now - since;
        leaveGesture(prev, now);
        // Recuerda la ultima postura sostenida de verdad (las de paso, breves, no cuentan).
        // Si ya disparo algo (armar, WIN+D, minimizar...) no sirve como inicio de transicion.
        if (prev != Gesture.NONE && held >= transHoldMs) {
            prevPosture = consumed ? Gesture.NONE : prev;
            prevHeld = held;
            prevLeft = now;
        }
        // Una postura real distinta de dos dedos libera el sentido del scroll.
        if (g != Gesture.NONE && g != Gesture.TWO_FINGERS) lockDir = 0;
        current = g;
        since = now;
        resetGestureTracking();
        notifyStatus();
    }

    private boolean takeTransition(Gesture from, long now) {
        if (prevPosture != from || prevHeld < transHoldMs || now - prevLeft > transWindowMs) return false;
        prevPosture = Gesture.NONE;
        return true;
    }

    private void resetGestureTracking() {
        fired = false;
        consumed = false;
        prevY = null;
        scrollAcc = 0;
        lockAcc = 0;
        lastRepeat = 0;
        holdStart = 0;
        trail.clear();
    }

    /** Se llama al abandonar una postura: aqui nace la inercia del scroll. */
    private void leaveGesture(Gesture prev, long now) {
        if (prev == Gesture.TWO_FINGERS) releaseScroll(now);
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
        lockDir = 0;
        System.out.println("[Estado] " + s);
        notifyStatus();
    }

    private void notifyStatus() {
        Status s = new Status(state, current, connected);
        for (Listener l : listeners) l.onStatus(s);
    }

    private void notifyFrame(Frame f) {
        for (Listener l : listeners) l.onFrame(f);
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
        // Sin dos dedos un buen rato: el sentido fijado se olvida.
        if (lastScrollSeen != 0 && now - lastScrollSeen > scrollLockKeepMs) lockDir = 0;
        lastScrollSeen = now;
        // Un salto enorme entre fotogramas no es movimiento real (cambio de gesto, mano nueva).
        if (prevY != null && Math.abs(y - prevY) < 0.15) {
            double dy = y - prevY;
            if (scrollLock) {
                if (lockDir == 0) {
                    // El primer recorrido claro fija el sentido; hasta entonces no se mueve nada.
                    lockAcc += dy;
                    if (Math.abs(lockAcc) >= scrollLockDist) {
                        lockDir = (int) Math.signum(lockAcc);
                        dy = lockAcc;
                    } else {
                        dy = 0;
                    }
                } else if (Math.signum(dy) != lockDir) {
                    dy = 0;   // regresar la mano a su lugar no mueve la pagina
                }
            }
            double notches = dy * scrollSens;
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

    // ---- Selector de ventanas (ALT+TAB mantenido) ----

    /**
     * Tres dedos sostenidos y quietos: abre el selector de ventanas y mantiene ALT.
     * Es una postura fija (no un movimiento) para no confundirse con el scroll, y ademas
     * no se abre justo despues de hacer scroll.
     */
    private void handleSwitcherOpen(Hand h, long now) {
        if (!switchEnabled || fired) return;
        double x = h.palmX(), y = h.palmY();
        if (holdStart == 0 || Math.hypot(x - holdX, y - holdY) > holdStill) {
            holdStart = now;
            holdX = x;
            holdY = y;
        }
        if (now - holdStart < switchHoldMs || now - lastAction < cooldownMs) return;
        if (lastScrollSeen != 0 && now - lastScrollSeen < switchAfterScrollMs) return;
        switching = true;
        fired = true;
        consumed = true;
        inertiaVel = 0;            // nunca mandar ruedas del mouse con ALT presionado
        inertiaAcc = 0;
        lastInjected = now;
        sink.keyDown("ALT");
        switchStepKey(1, now);
        anchorValid = false;       // el ancla se toma al abrir la palma
        switchDir = 0;
        lastSwitchMove = now;
        lastActivity = now;
        announce("ALT+TAB");
    }

    /** Selector abierto: la palma lo mueve a los lados, el puno elige. */
    private void handleSwitchSession(Gesture g, Hand h, long now) {
        lastActivity = now;
        if (g == Gesture.FIST) {
            fired = true;              // ese puno no dispara WIN+D ni restaurar
            consumed = true;
            endSwitch(now);
            announce("Ventana elegida");
            return;
        }
        if (g == Gesture.OPEN_PALM) {
            double x = h.palmX();
            if (!anchorValid) {        // la palma vuelve tras perderse: sin saltos
                switchAnchor = x;
                anchorValid = true;
            }
            double d = x - switchAnchor;
            // Sentido fijado: regresar la mano (p. ej. al llegar al borde del cuadro) no mueve
            // la seleccion; el ancla acompana a la mano y el avance sigue desde ahi.
            if (switchLock && switchDir != 0 && d * switchDir < 0) {
                switchAnchor = x;
                d = 0;
            }
            int guard = 0;
            while (Math.abs(d) >= switchStep && guard++ < 3) {
                int dir = d > 0 ? 1 : -1;
                if (switchDir == 0) switchDir = dir;
                switchStepKey(dir, now);
                switchAnchor += dir * switchStep;
                d = x - switchAnchor;
                lastSwitchMove = now;
            }
        } else {
            anchorValid = false;       // postura de paso: el selector se queda quieto
            // Otra postura real (p. ej. tres dedos un instante) libera el sentido;
            // un parpadeo sin mano reconocida (NONE) no.
            if (g != Gesture.NONE) switchDir = 0;
        }
        if (switchIdleMs > 0 && now - lastSwitchMove > switchIdleMs) endSwitch(now);
    }

    private void switchStepKey(int dir, long now) {
        lastInjected = now;
        sink.combo(dir > 0 ? "TAB" : "SHIFT+TAB");
    }

    /** Suelta ALT: Windows activa la ventana elegida. */
    private void endSwitch(long now) {
        if (!switching) return;
        switching = false;
        lastInjected = now;
        sink.keyUp("ALT");
        lastAction = now;
        trail.clear();
    }

    /** Cierra el selector sin cambiar de ventana. */
    private void cancelSwitch(long now) {
        if (!switching) return;
        lastInjected = now;
        sink.combo("ESC");
        endSwitch(now);
        announce("ALT+TAB cancelado");
    }

    // ---- Swipe con el indice (pestanas del navegador) ----

    /** Devuelve true si hubo un swipe (entonces el indice no cuenta como sostenido). */
    private boolean handleSwipe(Hand h, long now) {
        trail.addLast(new double[]{now, h.x()[8], h.y()[8]});
        while (!trail.isEmpty() && now - trail.peekFirst()[0] > swipeWindowMs) trail.removeFirst();
        if (trail.size() < 3) return false;
        double[] first = trail.peekFirst();
        double[] last = trail.peekLast();
        double dx = last[1] - first[1];
        double dy = last[2] - first[2];
        if (Math.abs(dx) < swipeDist || Math.abs(dy) > Math.abs(dx) * 0.6) return false;

        int dir = dx > 0 ? 1 : -1;
        trail.clear();
        fired = true;                  // un swipe nunca termina en WIN+TAB
        // El regreso de la mano tras un swipe no cuenta como swipe contrario.
        if (dir == -lastSwipeDir && now - Math.max(lastSwipe, lastReturn) < swipeReturnMs) {
            lastReturn = now;          // sigue "regresando": extiende la ventana
            return true;
        }
        if (dir == lastSwipeDir && now - lastSwipe < swipeRepeatMs) return true;
        lastSwipe = now;
        lastSwipeDir = dir;
        fire(dir > 0 ? "action.SWIPE_RIGHT" : "action.SWIPE_LEFT", now);
        return true;
    }

    // ---- Acciones sostenidas ----

    /** Accion sostenida: la mano debe quedarse quieta hold.action.ms (moverla reinicia la cuenta). */
    private void handleHold(Gesture g, Hand h, long now) {
        if (fired) return;
        double x = h.palmX(), y = h.palmY();
        if (holdStart == 0 || Math.hypot(x - holdX, y - holdY) > holdStill) {
            holdStart = now;
            holdX = x;
            holdY = y;
        }
        if (now - holdStart < holdMs || now - lastAction < cooldownMs) return;
        fire("action." + g.name(), now);
        fired = true;
        consumed = true;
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
