# Relógio na tela

APK para tablet Android: mostra a hora de Brasília por cima dos outros apps, com marcas de minutos ("30 min atrás: 18:36").

- Código em `app/src/main/java/app/amado/relogio`. Sem internet e sem bibliotecas de fora.
- `.github/workflows/relogio.yml` monta, testa num Android simulado (`fluxo/teste.sh`) e, na `main`, publica em Releases.
- Assinado com a chave de teste de cada montagem: para trocar de versão é preciso desinstalar a antiga.
