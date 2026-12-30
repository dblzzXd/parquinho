# Relógio na tela e analista dos pratos

APK para o tablet do salão. Mostra a hora de Brasília por cima dos outros apps e lê a tela do iMenu para avisar o que está demorando.

- Sem internet e sem bibliotecas de fora. Código em `app/src/main/java/app/amado/relogio`.
- `Servico`: o relógio flutuante, em cima, no centro. Cresce por 20 s quando há aviso novo e troca de aviso a cada 3 s. `Painel`: a lista (toque no relógio, ou a Detalhada aberta).
- `Leitor`: serviço de acessibilidade. Lê só o aplicativo escolhido, nunca toca nem digita, não usa nem guarda telas que pedem senha. O intervalo entre leituras cresce com a demora, e ele para por 3 min se o iMenu travar. Deixar o iMenu lento é o pior erro possível, segundo o dono.
- Caminho do pedido: Número da Mesa, Itens e "Envio de Pedido: Sucesso", que marca a hora. A Detalhada também vale.
- `Regras`: transforma os textos em dados. Java puro; mudou, rode `testes/RegrasTeste.java`.
- `Memoria`: pratos, movimento e quais avisos já foram dados.
- Decisões do dono: só prato principal conta; não existe botão "Saiu", o prato some 30 min depois do limite; limite de 40 min (7 ou mais mesas vagas), 1 h (3 a 6) ou 1h30 (0 a 2), com 30 min a mais para lasanhas e tilápia crocante; aviso 10 min antes, no limite e 15 min depois; não existe aviso de mesa sem atendimento (ele mandou tirar em 30/12/2026: na temporada piscaria demais); mesas de 100 em diante são viagem e ficam fora. São 32 mesas no salão.
- Nome de cliente nunca é guardado.
- `falso/`: imita o iMenu para o teste no Android simulado (`fluxo/teste.sh`). Não é publicado. Só nomes inventados.
- `.github/workflows/relogio.yml` monta, testa e, na `main`, publica em Releases. A assinatura fica guardada no cache do GitHub; se ele for apagado (7 dias sem uso), é preciso desinstalar a versão antiga antes.
- `Visual`: a cara do app. Comanda de papel que muda de cor (branca no tempo, amarela perto do limite, vermelha para conferir), com texto sempre preto. Número da mesa, tempo e hora usam a letra escolhida nos ajustes (Gibi, Pincel ou Letreiro: Bangers, Knewave e Bungee); o resto usa Londrina Solid. Todas são livres; as licenças estão em `letras/`. O dono achou a letra comum do Android sem graça.
