"""
Detector de manos (MediaPipe) -> envia los 21 landmarks al motor Java por socket.

Protocolo (texto, una linea por mensaje):

  Detector -> Java
      H,x0,y0,...,x20,y20     mano detectada (coordenadas normalizadas 0..1)
      N                       sin mano
      T                       se esta tecleando (los gestos se ignoran un rato)
  Java -> Detector
      S,<estado>,<gesto>      estado actual (DISABLED/IDLE/ARMED)
      A,<texto>               accion ejecutada
      P,<0|1>                 mostrar/ocultar la vista previa
      X,<TECLA>               pulsar una tecla multimedia (VOLUME_UP, VOLUME_DOWN, ...)
      Q                       salir

Optimizacion: la camara se lee siempre (grab, barato) pero solo se decodifica y
procesa a `--fps` cuando el sistema esta activo y a `--idle-fps` cuando esta
apagado (DISABLED). Asi, apagado, casi no consume CPU y los cuernos siguen
pudiendo reactivarlo.
"""
import argparse
import socket
import sys
import threading
import time

import cv2
import mediapipe as mp

# Codigos de tecla virtual de Windows (VK_*)
MEDIA_KEYS = {
    "VOLUME_UP": 0xAF,
    "VOLUME_DOWN": 0xAE,
    "VOLUME_MUTE": 0xAD,
    "PLAY_PAUSE": 0xB3,
    "NEXT": 0xB0,
    "PREV": 0xB1,
}


def press_media(name):
    """Pulsa una tecla multimedia (Windows). En otros sistemas solo avisa."""
    vk = MEDIA_KEYS.get(name)
    if vk is None:
        print(f"Tecla multimedia desconocida: {name}", flush=True)
        return
    if sys.platform != "win32":
        print(f"[simulado] tecla multimedia {name}", flush=True)
        return
    import ctypes
    user32 = ctypes.windll.user32
    KEYEVENTF_EXTENDEDKEY = 0x0001
    KEYEVENTF_KEYUP = 0x0002
    user32.keybd_event(vk, 0, KEYEVENTF_EXTENDEDKEY, 0)
    user32.keybd_event(vk, 0, KEYEVENTF_EXTENDEDKEY | KEYEVENTF_KEYUP, 0)


# Ventanas minimizadas con gestos (la ultima al final), para poder restaurarlas.
_minimized = []
# El escritorio y la barra de tareas no se minimizan.
_SHELL_CLASSES = {"Progman", "WorkerW", "Shell_TrayWnd", "Shell_SecondaryTrayWnd"}


def window_action(name):
    """MINIMIZE: minimiza la ventana activa. RESTORE: restaura la ultima minimizada asi."""
    if sys.platform != "win32":
        print(f"[simulado] ventana {name}", flush=True)
        return
    import ctypes
    from ctypes import wintypes
    user32 = ctypes.windll.user32
    user32.GetForegroundWindow.restype = wintypes.HWND
    user32.ShowWindowAsync.argtypes = [wintypes.HWND, ctypes.c_int]
    user32.IsWindow.argtypes = [wintypes.HWND]
    user32.IsIconic.argtypes = [wintypes.HWND]
    user32.SetForegroundWindow.argtypes = [wintypes.HWND]
    user32.GetClassNameW.argtypes = [wintypes.HWND, wintypes.LPWSTR, ctypes.c_int]
    SW_MINIMIZE, SW_RESTORE = 6, 9

    if name == "MINIMIZE":
        hwnd = user32.GetForegroundWindow()
        if not hwnd:
            return
        cls = ctypes.create_unicode_buffer(64)
        user32.GetClassNameW(hwnd, cls, 64)
        if cls.value in _SHELL_CLASSES:
            return
        user32.ShowWindowAsync(hwnd, SW_MINIMIZE)
        if hwnd in _minimized:
            _minimized.remove(hwnd)
        _minimized.append(hwnd)
        del _minimized[:-20]
    elif name == "RESTORE":
        # La ultima que siga existiendo y siga minimizada (el usuario pudo abrirla a mano).
        while _minimized:
            hwnd = _minimized.pop()
            if user32.IsWindow(hwnd) and user32.IsIconic(hwnd):
                user32.ShowWindowAsync(hwnd, SW_RESTORE)
                user32.SetForegroundWindow(hwnd)
                return
    else:
        print(f"Accion de ventana desconocida: {name}", flush=True)


# Teclas "de escritura": digitos, letras, espacio, enter, borrar y signos de puntuacion.
# Se excluyen a proposito modificadores, TAB, flechas y teclas multimedia, que usa el propio
# programa al ejecutar gestos.
TYPING_VKS = (list(range(0x30, 0x3A)) + list(range(0x41, 0x5B)) + [0x08, 0x0D, 0x20]
              + list(range(0xBA, 0xC1)) + list(range(0xDB, 0xDF)))

_get_key_state = None


def typing_active():
    """True si hay una tecla de escritura pulsada (o recien pulsada). Solo Windows."""
    global _get_key_state
    if sys.platform != "win32":
        return False
    if _get_key_state is None:
        import ctypes
        _get_key_state = ctypes.windll.user32.GetAsyncKeyState
        _get_key_state.restype = ctypes.c_short
    for vk in TYPING_VKS:
        if _get_key_state(vk) & 0x8001:     # pulsada ahora, o pulsada desde la ultima consulta
            return True
    return False


def parse_args():
    ap = argparse.ArgumentParser(description="Detector de gestos de mano")
    ap.add_argument("--camera", type=int, default=0, help="indice de la camara (0, 1, ...)")
    ap.add_argument("--backend", choices=["dshow", "msmf", "any"], default="dshow",
                    help="API de captura en Windows (prueba msmf si dshow da imagen negra)")
    ap.add_argument("--host", default="127.0.0.1")
    ap.add_argument("--port", type=int, default=5005)
    ap.add_argument("--width", type=int, default=640)
    ap.add_argument("--height", type=int, default=480)
    ap.add_argument("--fps", type=float, default=30, help="fotogramas/s procesados con el sistema activo")
    ap.add_argument("--idle-fps", type=float, default=8, help="fotogramas/s procesados con el sistema apagado")
    ap.add_argument("--mjpg", action="store_true", help="pedir MJPG a la camara (mas fps en algunas webcams)")
    ap.add_argument("--no-mirror", action="store_true",
                    help="no voltear la imagen (usalo si el scroll/cambio de ventanas sale invertido)")
    ap.add_argument("--no-preview", action="store_true", help="iniciar sin ventana de vista previa")
    return ap.parse_args()


def open_camera(args):
    backends = {"dshow": cv2.CAP_DSHOW, "msmf": cv2.CAP_MSMF, "any": cv2.CAP_ANY}
    backend = backends[args.backend] if sys.platform == "win32" else cv2.CAP_ANY
    cap = cv2.VideoCapture(args.camera, backend)
    if args.mjpg:
        cap.set(cv2.CAP_PROP_FOURCC, cv2.VideoWriter_fourcc(*"MJPG"))
    cap.set(cv2.CAP_PROP_FRAME_WIDTH, args.width)
    cap.set(cv2.CAP_PROP_FRAME_HEIGHT, args.height)
    cap.set(cv2.CAP_PROP_BUFFERSIZE, 1)   # no acumular fotogramas viejos (menos latencia)
    return cap


def connect(host, port, should_stop=lambda: False):
    while not should_stop():
        try:
            s = socket.create_connection((host, port), timeout=3)
            s.settimeout(None)
            s.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
            return s
        except OSError:
            print(f"Esperando al motor Java en {host}:{port} ...", flush=True)
            time.sleep(1.5)
    return None


class Link:
    """Lee en segundo plano lo que manda Java."""

    def __init__(self, sock, preview):
        self.state = "?"
        self.gesture = "?"
        self.last_action = ""
        self.action_time = 0.0
        self.preview = preview
        self.quit = False
        self.alive = True
        threading.Thread(target=self._read, args=(sock,), daemon=True).start()

    def _read(self, sock):
        try:
            for line in sock.makefile("r", encoding="utf-8"):
                p = line.strip().split(",", 2)
                tag = p[0]
                if tag == "S" and len(p) == 3:
                    self.state, self.gesture = p[1], p[2]
                elif tag == "A" and len(p) >= 2:
                    self.last_action = p[1]
                    self.action_time = time.time()
                elif tag == "P" and len(p) >= 2:
                    self.preview = p[1] == "1"
                elif tag == "X" and len(p) >= 2:
                    press_media(p[1])
                elif tag == "W" and len(p) >= 2:
                    window_action(p[1])
                elif tag == "Q":
                    self.quit = True
        except OSError:
            pass
        self.alive = False


def main():
    args = parse_args()

    if not hasattr(mp, "solutions"):
        sys.exit("Tu mediapipe es demasiado nuevo (sin mp.solutions). "
                 "Ejecuta: pip install mediapipe==0.10.21  (Python 3.9-3.12)")

    cap = open_camera(args)
    if not cap.isOpened():
        sys.exit(f"No pude abrir la camara {args.camera}. Prueba otro indice (camera.index) "
                 f"u otro backend (camera.backend=msmf).")

    mp_hands = mp.solutions.hands
    mp_draw = mp.solutions.drawing_utils
    hands = mp_hands.Hands(
        max_num_hands=1,
        model_complexity=0,            # 0 = rapido (suficiente), 1 = mas preciso
        min_detection_confidence=0.6,
        min_tracking_confidence=0.5,
    )

    sock = connect(args.host, args.port)
    link = Link(sock, preview=not args.no_preview)
    print("Conectado al motor.", flush=True)

    period_active = 1.0 / max(args.fps, 1)
    period_idle = 1.0 / max(args.idle_fps, 1)
    next_t = 0.0
    window_open = False
    grab_failures = 0
    last_typing_sent = 0.0

    try:
        while not link.quit:
            if not link.alive:
                print("Se perdio la conexion con Java. Reconectando...", flush=True)
                try:
                    sock.close()
                except OSError:
                    pass
                sock = connect(args.host, args.port)
                link = Link(sock, preview=link.preview)
                continue

            # grab() es barato (no decodifica) y mantiene la camara "al dia".
            if not cap.grab():
                grab_failures += 1
                if grab_failures > 60:
                    sys.exit("La camara dejo de entregar imagen.")
                time.sleep(0.02)
                continue
            grab_failures = 0

            now = time.time()

            # Aviso de tecleo: se consulta en cada vuelta (es barato) para no perder pulsaciones
            # cortas, pero se manda como mucho cada 100 ms.
            if now - last_typing_sent > 0.1 and typing_active():
                try:
                    sock.sendall(b"T\n")
                except OSError:
                    link.alive = False
                    continue
                last_typing_sent = now

            if now < next_t:
                continue
            period = period_idle if link.state == "DISABLED" else period_active
            next_t = now + period * 0.85     # 0.85: tolera el jitter de la camara

            ok, frame = cap.retrieve()
            if not ok:
                continue
            if not args.no_mirror:
                frame = cv2.flip(frame, 1)   # efecto espejo: mover la mano a la derecha = derecha

            result = hands.process(cv2.cvtColor(frame, cv2.COLOR_BGR2RGB))

            if result.multi_hand_landmarks:
                lm = result.multi_hand_landmarks[0]
                vals = []
                for p in lm.landmark:
                    vals.append(f"{p.x:.4f}")
                    vals.append(f"{p.y:.4f}")
                line = "H," + ",".join(vals)
            else:
                lm = None
                line = "N"

            try:
                sock.sendall((line + "\n").encode())
            except OSError:
                link.alive = False
                continue

            if link.preview:
                if lm is not None:
                    mp_draw.draw_landmarks(frame, lm, mp_hands.HAND_CONNECTIONS)
                color = (0, 200, 0) if link.state == "ARMED" else (0, 140, 255)
                if link.state == "DISABLED":
                    color = (160, 160, 160)
                cv2.putText(frame, f"{link.state} | {link.gesture}", (10, 28),
                            cv2.FONT_HERSHEY_SIMPLEX, 0.8, color, 2)
                if time.time() - link.action_time < 1.5:
                    cv2.putText(frame, f"-> {link.last_action}", (10, 60),
                                cv2.FONT_HERSHEY_SIMPLEX, 0.8, (255, 255, 0), 2)
                cv2.imshow("Detector de gestos", frame)
                window_open = True
                if cv2.waitKey(1) & 0xFF in (ord("q"), 27):
                    link.preview = False       # q/ESC solo cierra la vista previa
            elif window_open:
                cv2.destroyAllWindows()
                window_open = False
    finally:
        cap.release()
        cv2.destroyAllWindows()
        hands.close()
        try:
            sock.close()
        except OSError:
            pass


if __name__ == "__main__":
    main()
