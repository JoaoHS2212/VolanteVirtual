# Volante Virtual

Transforma um celular Android em volante e controles para jogos de PC. O app lê a inclinação (acelerômetro) e os toques e envia por UDP (~60 Hz) ao `server.py`, que cria um controle Xbox 360 virtual no Windows.

## Requisitos

- Android 8.0 (API 26) ou superior com acelerômetro.
- Windows na mesma rede do celular (Wi-Fi ou ancoragem USB).
- Python 3, `vgamepad` e o driver ViGEmBus.
- Para compilar o app: Android Studio atualizado (compile/target SDK 37).

## Servidor no PC

1. Instale o Python 3 (marque "Add to PATH").
2. Na pasta do projeto, instale as dependências:

   ```powershell
   py -m pip install -r requirements.txt
   ```

   O `vgamepad` depende do driver ViGEmBus. Se o driver não estiver instalado, instale-o manualmente em https://github.com/nefarius/ViGEmBus/releases e reinicie o PC.
3. Se o Windows Firewall bloquear a conexão, permita UDP na porta `5555` em rede privada. No PowerShell como administrador:

   ```powershell
   netsh advfirewall firewall add rule name="Volante UDP" dir=in action=allow protocol=UDP localport=5555 profile=private
   ```
4. Rode o servidor:

   ```powershell
   py server.py
   ```

   O terminal mostra o IP do PC. O servidor aceita o primeiro celular que enviar um pacote e libera a conexão após 0,5 s sem sinal. **Não encaminhe a porta 5555 para a Internet.**

## App no celular

1. Abra a pasta do projeto no Android Studio e aguarde a sincronização do Gradle.
2. Use **Build > Build APK(s)**. O APK de depuração fica em `app/build/outputs/apk/debug/app-debug.apk`.
3. Instale no celular e permita a instalação da fonte escolhida, se solicitado.

O projeto não inclui chave de assinatura. Para gerar um release assinado, use sua própria chave fora do repositório.

## Uso

1. Conecte PC e celular à mesma rede Wi-Fi. Para usar USB, conecte o cabo e ative **Ancoragem USB** no celular; use o IP do adaptador mostrado pelo servidor ou por `ipconfig`.
2. Rode `server.py` e anote o IP exibido.
3. No app, digite o IP e a porta `5555` e toque em **Conectar**.
4. Segure o celular na horizontal e incline para dirigir. Use **ACELERA**, **FREIO**, **MARCHA +/-**, **FREIO MÃO** e **BUZINA**. **CALIBRAR** define o centro do volante.
5. **Mapear botões** permite trocar Marcha +, Marcha -, Freio de mão e Buzina entre A, B, X, Y, LB, RB, LS e RS. O padrão é RB, LB, Y e B. O mapa é salvo no celular e enviado ao servidor ao conectar; se alterado enquanto conectado, é enviado imediatamente.
6. Toque em **Desconectar** ao terminar.

## Protocolo UDP

- Controle: `ANGULO|ACEL|FREIO|UP|DOWN|EXTRAS` (inteiros: ângulo -1000..1000, pedais 0..1000, UP/DOWN 0/1; EXTRAS bit 0 = freio de mão, bit 1 = buzina).
- Mapeamento: `MAP|b1|b2|b3|b4`.

## Solução de problemas

- **Não conecta:** confirme que os dispositivos estão na mesma rede, que o IP está correto e que o firewall permite UDP 5555 em rede privada.
- **Controle não aparece no Windows:** instale ou reinstale o ViGEmBus e reinicie o PC.
- **Não responde à inclinação:** confirme que o celular tem acelerômetro e toque em **CALIBRAR**.
- **O jogo não reconhece:** o jogo precisa aceitar controles Xbox/XInput.
- **Outro celular não conecta:** o servidor permanece com o primeiro celular até ficar 0,5 s sem sinal; aguarde ou reinicie o servidor.

## Licença

MIT — veja o arquivo `LICENSE`.

## Créditos

Criado por JoaoHS2212 com auxílio de IA (Claude). Dúvidas: Discord `joao.hs2`.
