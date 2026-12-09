# Volante Virtual

O Volante Virtual transforma um celular Android em um volante e controles virtuais para jogos de PC. O aplicativo lê a inclinação do aparelho e os toques na tela e envia os comandos pela rede local ao `server.py`, que os converte em um controle Xbox virtual.

O projeto mantém os controles e o protocolo UDP existentes. O aplicativo transmite ângulo, acelerador, freio, marchas, freio de mão e buzina a aproximadamente 60 Hz. O mapeamento inicial do controle virtual é: Marcha + = RB, Marcha - = LB, Freio de mão = Y e Buzina = B. Os quatro comandos podem ser remapeados no aplicativo para A, B, X, Y, LB, RB, LS ou RS; a configuração fica salva no celular.

## Requisitos

- Celular Android com Android 8.0 (API 26) ou superior e acelerômetro.
- Computador Windows conectado à mesma rede local do celular.
- Python 3 e o pacote `vgamepad` no computador. O `vgamepad` também depende do driver de controle virtual compatível instalado no Windows.
- Android Studio e Android SDK para compilar o aplicativo. O projeto configura compile/target SDK 37.

## Configuração do servidor no PC

1. Instale o Python 3, se necessário.
2. Na pasta do projeto, instale a dependência:

   ```powershell
   py -m pip install vgamepad
   ```

3. Execute o servidor:

   ```powershell
   py server.py
   ```

4. O servidor escuta na porta UDP `5555` em todas as interfaces e imprime os endereços IP detectados. Se o Windows Firewall solicitar, permita a comunicação em uma rede privada confiável. Não encaminhe essa porta para a Internet.

O servidor usa `vgamepad` para criar o controle Xbox virtual. Se o controle não aparecer no Windows, confira se o driver virtual exigido pelo `vgamepad` está instalado e funcionando.

## Instalação e compilação do aplicativo

1. Abra a pasta raiz deste repositório no Android Studio.
2. Aguarde a sincronização do Gradle e instale os componentes do Android SDK solicitados pelo IDE.
3. Para compilar um APK de depuração, use **Build > Build APK(s)**. O arquivo normalmente fica em `app/build/outputs/apk/debug/app-debug.apk`.
4. Instale esse APK no celular e permita a instalação da fonte escolhida, se o Android solicitar.

O projeto não inclui uma chave nem configuração de assinatura de release. Um APK release sem assinatura não está pronto para distribuição. Para publicar uma versão assinada, configure sua própria chave de assinatura fora do repositório; não inclua o arquivo de chave nem senhas no Git.

## Uso

1. Conecte o PC e o celular à mesma rede Wi-Fi.
2. Inicie `server.py` no PC e anote o IP local exibido no terminal.
3. Abra o Volante Virtual no celular, informe o IP local do PC e a porta `5555` e toque em **Conectar**. O campo de IP começa preenchido com `192.168.0.10`; substitua-o pelo endereço mostrado pelo servidor, se for diferente.
4. Segure o celular na orientação horizontal e incline-o para dirigir. Use as áreas **ACELERA**, **FREIO**, **MARCHA +**, **MARCHA -**, **FREIO MÃO** e **BUZINA** na tela. **CALIBRAR** define a inclinação atual como centro do volante.
5. Para alterar os botões do controle Xbox virtual, toque em **Mapear botões**, selecione cada comando e toque em **Salvar**. A configuração é enviada ao servidor quando conectado.
6. Toque em **Desconectar** ao terminar.

O endereço IP, a porta e o mapeamento dos botões são guardados localmente pelo aplicativo. O protocolo de controle e o mapeamento configurável são implementados pelo `server.py` incluído neste repositório; use essa versão atualizada junto ao aplicativo.

## Solução de problemas

- **O celular não conecta:** confirme que os dois dispositivos estão na mesma rede, que o IP informado é o endereço local do PC e que o firewall permite UDP na porta `5555` em rede privada.
- **O controle virtual não aparece:** confira a instalação do `vgamepad` e do driver virtual necessário no Windows.
- **O app não responde à inclinação:** confirme que o dispositivo tem acelerômetro e toque em **CALIBRAR** para redefinir o centro.
- **O jogo não reconhece os comandos:** confirme que o jogo aceita controles Xbox/XInput e que o mapeamento escolhido corresponde aos comandos desejados.

## Licença

Este repositório não especifica uma licença. É necessário decidir uma licença antes de conceder direitos de cópia, modificação ou redistribuição.

## Créditos

EU e Claude.

## Informações

Se estiver com dúvidas ou algum problema, pode me chamar no Discord! Meu nick é joao.hs2

Este projeto foi desenvolvido com auxílio de inteligência artificial (IA).
