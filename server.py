import socket
import sys

try:
    import vgamepad as vg
    BTN = vg.XUSB_BUTTON
    pad = vg.VX360Gamepad()
except Exception as exc:  # pacote ausente ou driver ViGEmBus não instalado
    print("ERRO: não foi possível criar o controle virtual.")
    print("1) py -m pip install -r requirements.txt")
    print("2) Instale o ViGEmBus: https://github.com/nefarius/ViGEmBus/releases")
    print("3) Reinicie o PC e rode de novo.")
    print(f"Detalhe: {exc}")
    input("Pressione Enter para sair...")
    sys.exit(1)

PORT = 5555
TIMEOUT = 0.5  # s sem pacotes = solta tudo e libera o travamento de IP

BUTTONS = {
    "A": BTN.XUSB_GAMEPAD_A,
    "B": BTN.XUSB_GAMEPAD_B,
    "X": BTN.XUSB_GAMEPAD_X,
    "Y": BTN.XUSB_GAMEPAD_Y,
    "LB": BTN.XUSB_GAMEPAD_LEFT_SHOULDER,
    "RB": BTN.XUSB_GAMEPAD_RIGHT_SHOULDER,
    "LS": BTN.XUSB_GAMEPAD_LEFT_THUMB,
    "RS": BTN.XUSB_GAMEPAD_RIGHT_THUMB,
}

# Marcha +, Marcha -, Freio de mão, Buzina

button_map = ["RB", "LB", "Y", "B"]
last_state = None

def clamp(v, lo, hi):
    return lo if v < lo else hi if v > hi else v

def apply(angle, acc, brk, up, down, extras):
    """Atualiza o controle virtual somente se o estado mudou."""
    global last_state
    state = (angle, acc, brk, bool(up), bool(down), extras & 3, tuple(button_map))
    if state == last_state:
        return
    last_state = state

    pad.left_joystick_float(x_value_float=angle, y_value_float=0.0)  # direção
    pad.right_trigger_float(value_float=acc)                         # RT = acelerador
    pad.left_trigger_float(value_float=brk)                          # LT = freio

    active = set()
    if up:
        active.add(button_map[0])
    if down:
        active.add(button_map[1])
    if extras & 1:
        active.add(button_map[2])
    if extras & 2:
        active.add(button_map[3])

    for name, button in BUTTONS.items():
        if name in active:
            pad.press_button(button=button)
        else:
            pad.release_button(button=button)
    pad.update()

def release_all():
    global last_state
    pad.reset()
    pad.update()
    last_state = None

def handle_map(data):
    global button_map, last_state
    try:
        names = data.decode("ascii").strip().split("|")[1:]
    except UnicodeDecodeError:
        return
    if len(names) == 4 and all(n in BUTTONS for n in names):
        if names == button_map:
            return  # reenvio repetido do app; nada a fazer
        button_map = names
        last_state = None  # força reaplicar com o novo mapa
        print(
            f"Mapeamento atualizado: Marcha + {names[0]} | Marcha - {names[1]} | "
            f"Freio de mão {names[2]} | Buzina {names[3]}"
        )

def drain(sock):
    """Lê todos os pacotes pendentes. Retorna (remetente, último pacote de controle).
    Pacotes MAP| nunca são descartados; só os de controle antigos."""
    packets = []
    data, addr = sock.recvfrom(128)  # bloqueia até TIMEOUT (levanta socket.timeout)
    packets.append((data, addr))
    sock.setblocking(False)
    try:
        while True:
            packets.append(sock.recvfrom(128))
    except (BlockingIOError, OSError):
        pass
    finally:
        sock.settimeout(TIMEOUT)
    return packets

def local_ips():
    ips = []
    try:  # IP da interface principal (não envia nada de fato)
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("10.255.255.255", 1))
        ips.append(s.getsockname()[0])
        s.close()
    except OSError:
        pass
    try:
        for ip in socket.gethostbyname_ex(socket.gethostname())[2]:
            if not ip.startswith("127.") and ip not in ips:
                ips.append(ip)
    except OSError:
        pass
    return ips

def main():
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.bind(("0.0.0.0", PORT))
    sock.settimeout(TIMEOUT)
    ips = local_ips()
    print(f"Escutando UDP {PORT}.")
    print(f"IP principal deste PC: {ips[0] if ips else '?'}  (outros: {ips[1:]})")
    print("Mapa padrão: Marcha + RB | Marcha - LB | Freio de mão Y | Buzina B")

    owner = None  # IP do celular travado
    active = False
    try:
        while True:
            try:
                packets = drain(sock)
            except socket.timeout:
                if active:
                    release_all()
                    active = False
                    print("Sem sinal - controle zerado")
                owner = None
                continue

            latest = None
            for data, addr in packets:
                if owner is not None and addr[0] != owner:
                    continue  # ignora outros aparelhos da rede
                if data.startswith(b"MAP|"):
                    if owner is None:
                        owner = addr[0]
                    handle_map(data)
                    continue
                try:
                    values = [int(x) for x in data.split(b"|")]
                except ValueError:
                    continue
                if len(values) != 6:
                    continue
                if owner is None:
                    owner = addr[0]
                latest = values

            if latest is None:
                continue
            if not active:
                active = True
                print(f"Celular conectado: {owner}")
            a, c, f, u, d, e = latest
            apply(
                clamp(a / 1000.0, -1.0, 1.0),
                clamp(c / 1000.0, 0.0, 1.0),
                clamp(f / 1000.0, 0.0, 1.0),
                u, d, e,
            )
    except KeyboardInterrupt:
        pass
    finally:
        release_all()
        sock.close()

if __name__ == "__main__":
    main()
