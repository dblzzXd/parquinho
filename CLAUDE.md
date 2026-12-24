# Parquinho

**DESATIVADO em 24/12/2026 a pedido do dono.** O link mostra só "App desativado". A última versão do app é o commit 8753ae2; para voltar, recupere dele `index.html` e `sw.js`. Só religue se o dono pedir.

App do parquinho de um restaurante: a moça toca na mesa, escreve o nome da criança e o cronômetro começa; pode pausar, continuar e encerrar. O dono não é programador e usa o celular: fale em português simples, um passo de cada vez.

## Como é feito
- `index.html`: o app inteiro. O mapa de mesas é o texto `MAPA`, no começo do script: cada linha é uma mesa (praça, número, coluna, fileira, formato). As quatro praças são os blocos `#p1` a `#p4`. A planta é vista do parquinho (faixa azul à esquerda, praça 3 em cima), como o dono pediu. Ele quer planta limpa e alinhada, não o rascunho dele copiado.
- `sw.js`: faz o app abrir sem internet. `manifest.webmanifest` e `icone.png`: ícone na tela inicial.
- Publicado pelo GitHub Pages, direto do ramo `main`, pasta raiz.
- `testes/telas.py`: rode depois de mexer. Tudo tem de dar OK.

## Regras
- O tempo é só 30 minutos ou 1 hora (lista `TEMPOS`), por decisão do dono.
- Os nomes das crianças ficam só no aparelho (`localStorage`, chave `parquinho.v1`). O repositório é público: nunca coloque nomes aqui. Não mude a chave nem os campos sem converter o que já está salvo.
- Precisa funcionar em iPhone antigo (iOS 15.4 em diante): nada de `light-dark()`, `:has()` ou CSS aninhado.
- Cores: fundo preto, mesa branca brincando, amarela em pausa, vermelha com o tempo acabado.
