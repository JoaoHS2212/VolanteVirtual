import socket
import vgamepad as vg

PORT = 5555
TIMEOUT = 0.5  # s sem pacotes = solta tudo

BTN = vg.XUSB_BUTTON
pad = vg.VX360Gamepad()

# Mapeamento padrão: mantém exatamente os botões usados atualmente.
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
button_map = ["RB", "LB", "Y", "B"]


def clamp(v, lo, hi):
    return lo if v < lo else hi if v > hi else v


def apply(angle, acc, brk, up, down, extras):
    pad.left_joystick_float(x_value_float=angle, y_value_float=0.0)  # direção
    pad.right_trigger_float(value_float=acc)                         # RT = acelerador
    pad.left_trigger_float(value_float=brk)                          # LT = freio

    # Cada controle físico do celular pode acionar qualquer botão Xbox configurado.
    active_names = set()
    if up:
        active_names.add(button_map[0])
    if down:
        active_names.add(button_map[1])
    if extras & 1:
        active_names.add(button_map[2])
    if extras & 2:
        active_names.add(button_map[3])

    # Atualiza todos os botões possíveis; também permite mapear dois comandos
    # para o mesmo botão sem um deles soltar o outro indevidamente.
    for name, button in BUTTONS.items():
        if name in active_names:
            pad.press_button(button=button)
        else:
            pad.release_button(button=button)
    pad.update()


def main():
    global button_map
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.bind(("0.0.0.0", PORT))
    sock.settimeout(TIMEOUT)
    try:
        ips = socket.gethostbyname_ex(socket.gethostname())[2]
    except OSError:
        ips = []
    print(f"Escutando UDP {PORT}. IPs deste PC: {ips}")
    print("Mapa padrão: Marcha + RB | Marcha - LB | Freio de mão Y | Buzina B")
    active = False
    try:
        while True:
            try:
                data, _ = sock.recvfrom(128)
            except socket.timeout:
                if active:
                    pad.reset()
                    pad.update()
                    active = False
                    print("Sem sinal - controle zerado")
                continue

            # Pacote de configuração enviado pelo app; não altera o formato
            # dos pacotes normais de direção/pedais.
            if data.startswith(b"MAP|"):
                try:
                    names = data.decode("ascii").strip().split("|")[1:]
                    if len(names) == 4 and all(name in BUTTONS for name in names):
                        button_map = names
                        print(
                            "Mapeamento atualizado: "
                            f"Marcha + {names[0]} | Marcha - {names[1]} | "
                            f"Freio de mão {names[2]} | Buzina {names[3]}"
                        )
                except (UnicodeDecodeError, ValueError):
                    pass
                continue

            try:
                a, c, f, u, d, e = (int(x) for x in data.split(b"|"))
            except ValueError:
                continue
            if not active:
                active = True
                print("Celular conectado")
            apply(
                clamp(a / 1000.0, -1.0, 1.0),
                clamp(c / 1000.0, 0.0, 1.0),
                clamp(f / 1000.0, 0.0, 1.0),
                u, d, e,
            )
    except KeyboardInterrupt:
        pass
    finally:
        pad.reset()
        pad.update()
        sock.close()


if __name__ == "__main__":
    main()
