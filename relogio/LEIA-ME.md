# Relógio na tela e analista dos pratos

APK para o tablet do salão. Mostra a hora de Brasília por cima dos outros apps, com marcas de minutos ("30 min atrás: 18:36"), e lê a tela do iMenu para dizer o que está em atraso.

- Sem internet e sem bibliotecas de fora. Código em `app/src/main/java/app/amado/relogio`.
- `Servico`: o relógio flutuante. `Painel`: a janelinha do analista, com o botão "Saiu" (o iMenu não informa o que já saiu).
- `Leitor`: serviço de acessibilidade. Lê só o aplicativo escolhido, nunca toca nem digita, e espera 1,2 s entre leituras para não pesar no iMenu.
- `Regras`: transforma os textos em item + hora. Java puro; mudou, rode `testes/RegrasTeste.java`. O formato principal é a tela Parcial com o botão Detalhada.
- Só pratos contam, com limite de 1 hora. Bebida fica fora, por decisão do dono: sai na hora. `Regras.bebida` decide pelo nome, e um toque no painel corrige.
- A tela Parcial não mostra o número da mesa: vale o da linha tocada em Mesas Abertas.
- `falso/`: imita o iMenu para o teste no Android simulado (`fluxo/teste.sh`). Não é publicado. Só nomes inventados.
- `.github/workflows/relogio.yml` monta, testa e, na `main`, publica em Releases. A assinatura fica guardada no cache do GitHub; se ele for apagado (7 dias sem uso), é preciso desinstalar a versão antiga antes.
