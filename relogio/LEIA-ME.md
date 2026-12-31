# Relógio na tela e analista dos pratos

APK para o tablet do salão. Mostra a hora de Brasília por cima dos outros apps e lê a tela do iMenu para avisar o que está demorando.

- Sem bibliotecas de fora. Código em `app/src/main/java/app/amado/relogio`.
- `Servico`: o relógio flutuante, em cima, no centro. Cresce por 20 s quando há aviso novo e troca de aviso a cada 3 s. `Painel`: a lista (toque no relógio, ou a Detalhada aberta).
- Visual escolhido pelo dono: preto e branco, o mais simples possível, letras grandes. Cor só no prato: branco no tempo, amarelo perto do limite, vermelho atrasado (na lista e no aviso). `Numero` desenha os algarismos no jeito da logo do Amado Camarão; o resto é Poppins (licença em `LICENCA-FONTE-POPPINS.txt`).
- `Leitor`: serviço de acessibilidade. Lê só o aplicativo escolhido, nunca toca nem digita, não usa nem guarda telas que pedem senha. O intervalo entre leituras cresce com a demora, e ele para por 3 min se o iMenu travar. Deixar o iMenu lento é o pior erro possível, segundo o dono.
- Caminho do pedido: Número da Mesa, Itens e "Envio de Pedido: Sucesso", que marca a hora. O outro jeito de lançar é Conta ou Mapa de mesas (as duas abrem Mesas Abertas), a mesa, "+" e a senha: aí a mesa vem da linha tocada. A mesa digitada vem da ordem dos toques (`Regras.Teclas`: PEDIDO, números, AVANÇAR; a senha vem depois e fica de fora), com a leitura da tela como reserva. Quem é rápido leva 130 ms entre toques e pode sair de Itens antes da leitura: por isso o toque no produto (linha com preço) também é anotado, e vale o que faltar se Itens não foi vista inteira. O recado "Item adicionado!" não serve: o Android enfileira e ele chega atrasado. A Detalhada também vale.
- `Rede`: a "teia de aranha". Cada tablet manda os pratos que leu e busca os dos outros a cada 20 s, por HTTPS comum, no mesmo Firebase e com a mesma conta de tablet do app Em falta. Nada de SDK do Firebase: em três tablets do restaurante ele nunca conectava. Só é ligada quando alguém digita a senha dos tablets nos ajustes; a senha não fica guardada.
- O que vai para o banco (coleção `pratos`): mesa, prato, hora, tempo previsto e quantas mesas estão abertas. Nunca nome de cliente, garçom ou texto da tela. Some em 30 dias. O plano grátis dá 50 mil leituras por dia, divididas com o Em falta: cada busca gasta pelo menos uma, então não diminua os 20 s sem fazer a conta.
- `firebase/firestore.rules`: as regras completas do banco, com as do Em falta. São coladas à mão no console do Firebase. Se o Em falta mudar as dele, junte as duas aqui.
- `Regras`: transforma os textos em dados. Java puro; mudou, rode `testes/RegrasTeste.java`.
- `Memoria`: pratos, movimento e quais avisos já foram dados.
- Decisões do dono: só prato principal conta; não existe botão "Saiu", o prato some 30 min depois do limite; limite de 40 min (7 ou mais mesas vagas), 1 h (3 a 6) ou 1h30 (0 a 2), com 30 min a mais para lasanhas e tilápia crocante; aviso 10 min antes, no limite e 15 min depois; não existe aviso de mesa sem atendimento (ele mandou tirar em 30/12/2026: na temporada piscaria demais); mesas de 100 em diante são viagem e ficam fora. São 32 mesas no salão.
- Mesa fechada: cada tablet tira da própria lista ao abrir Mesas Abertas; isso não é mandado para os outros, para uma leitura errada não apagar prato de todo mundo.
- Nome de cliente nunca é guardado.
- `falso/`: imita o iMenu para o teste no Android simulado (`fluxo/teste.sh`), com um Firebase de mentira (`BANCO_TESTE`). Nunca teste contra o banco de verdade. Não é publicado. Só nomes inventados.
- `.github/workflows/relogio.yml` monta, testa e, na `main`, publica em Releases. A assinatura fica guardada no cache do GitHub; se ele for apagado (7 dias sem uso), é preciso desinstalar a versão antiga antes.
