# Parquinho

App do parquinho de um restaurante: a moça toca na mesa, escreve o nome da criança e o cronômetro começa; pode pausar, continuar e encerrar. O dono não é programador e usa o celular: fale em português simples, um passo de cada vez.

## Como é feito
- `index.html`: o app inteiro. O mapa de mesas é o texto `MAPA`, no começo do script: cada linha é uma mesa (número, coluna, fileira, formato), copiada do desenho do dono. As paredes e os nomes das praças estão no `#salao`.
- `sw.js`: faz o app abrir sem internet. `manifest.webmanifest` e `icone.png`: ícone na tela inicial.
- Publicado pelo GitHub Pages, direto do ramo `main`, pasta raiz.
- `testes/telas.py`: rode depois de mexer. Tudo tem de dar OK.

## Regras
- Os nomes das crianças ficam só no aparelho (`localStorage`, chave `parquinho.v1`). O repositório é público: nunca coloque nomes aqui. Não mude a chave nem os campos sem converter o que já está salvo.
- Precisa funcionar em iPhone antigo (iOS 15.4 em diante): nada de `light-dark()`, `:has()` ou CSS aninhado.
- Cores: chão azul, mesa branca brincando, amarela em pausa, vermelha com o tempo acabado.
