set -e
P=app.amado.relogio
visivel() { adb shell dumpsys window windows | grep -q "$1"; }
foto() { adb exec-out screencap -p > "$1.png"; }
quadro() { adb shell dumpsys window windows | grep -A40 "$1" | grep -oE 'frame=\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]' | head -1 | grep -oE '[0-9]+' | tr '\n' ' '; }
largura() { set -- $(quadro "Relogio na tela"); echo $(($3-$1)); }
altura() { set -- $(quadro "Relogio na tela"); echo $(($4-$2)); }
guardado() { adb shell cat /data/data/$P/shared_prefs/salao.xml; }
passa() { # adianta o relógio do Android simulado
  adb shell date "@$(($(adb shell date +%s | tr -d '\r')+$1*60))" > /dev/null; sleep 3
}
toca() { # espera a tela de teste dizer onde está o botão
  for i in $(seq 1 30); do
    A=$(adb logcat -d -s FALSO | grep "$1=" | tail -1 | sed "s/.*$1=//" | tr -d '\r' || true)
    if [ -n "$A" ]; then adb shell input tap $A; return; fi
    sleep 1
  done
  foto 99-parou; adb shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp|mTopFullscreen" || true; adb logcat -d -s FALSO RELOGIO | tail -15; adb logcat -d | grep -E "ANR in|Displayed|FATAL" | tail -10 || true; uptime
  echo "não achei $1 na tela de teste"; exit 1
}
if [ -f antiga/relogio.apk ]; then
  adb install antiga/relogio.apk
  if adb install -r relogio.apk; then echo "OK instala por cima da versão publicada"; else echo "AVISO: assinatura diferente, precisa desinstalar a antiga"; adb uninstall $P; fi
fi
adb install -r relogio.apk; adb install -r falso.apk
adb shell appops set $P SYSTEM_ALERT_WINDOW allow
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1
adb shell am start -W -n $P/.MainActivity; sleep 4; foto 1-ajustes
visivel "Relogio na tela"; echo "OK relógio na tela"
adb shell settings put secure enabled_accessibility_services $P/$P.Leitor; adb shell settings put secure accessibility_enabled 1; sleep 3
adb shell am start -W -n $P/.MainActivity; sleep 2; foto 2-analista-ligado
adb shell settings put global hide_error_dialogs 1 # aviso de sistema lento não pode cobrir a tela
for i in 1 2 3 4 5; do adb root || true; sleep 4; adb wait-for-device; if [ "$(adb shell id -u | tr -d '\r')" = 0 ]; then break; fi; done
 adb shell settings put global auto_time 0
adb shell am start -W -n app.amado.falso/.Tela; sleep 5
for i in 1 2 3; do if adb logcat -d -s FALSO | grep -q "pedido="; then break; fi; adb shell am start -W -S -n app.amado.falso/.Tela; sleep 8; done

# lançar um pedido, como no vídeo
for i in 1 2 3; do toca pedido; sleep 3; if adb logcat -d -s FALSO | grep -q "tecla="; then break; fi; done
toca tecla; toca tecla; toca avancar; sleep 1
toca digito; toca digito; toca entrar; sleep 2; toca grupo; sleep 1; toca produto; sleep 2
toca finalizar; toca enviar; sleep 3; foto 3-enviado
adb shell input keyevent BACK; sleep 2
adb logcat -d -s RELOGIO | tail -40
foto 3b-inicio; guardado > salao.txt || true; cat salao.txt
grep -q "22.*Picanha argentina na chapa p/3" salao.txt; grep -q "22.*Lasanha bolonhesa" salao.txt; echo "OK leu o pedido lançado na mesa 22"
[ "$(grep -c 'Picanha' salao.txt)" = 1 ]; echo "OK sem repetir o prato"
if visivel "Analista dos pratos"; then echo "painel apareceu sozinho"; exit 1; fi

# Mesas Abertas: 4 do salão, 1 de viagem
toca conta; sleep 4; foto 4-mesas
if guardado | grep -q INVENTADO; then echo "ERRO guardou nome de cliente"; exit 1; fi
A0=$(altura); L0=$(largura)
passa 41; foto 5-sem-aviso; [ "$(altura)" = "$A0" ]; echo "OK mesa parada não avisa nada"
passa 11; foto 7-perto; A1=$(altura); [ "$A1" -gt $((A0+60)) ]; echo "OK a janelinha cresce ($A0 para $A1)"; [ "$(largura)" -gt $((L0+150)) ]; echo "OK o aviso cabe inteiro"; echo "OK avisa 10 min antes"
sleep 21; foto 8-encolheu; [ "$(altura)" -lt "$A1" ]; echo "OK volta a ser pequena depois de 20 s"
passa 10; foto 9-passou; sleep 3; foto 9b-segundo
sleep 20; set -- $(quadro "Relogio na tela"); adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); sleep 2; foto 10-lista
visivel "Analista dos pratos"; echo "OK o toque abre a lista"
set -- $(quadro "Relogio na tela"); adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); sleep 2

# a Detalhada continua valendo
toca mesa; sleep 4; if visivel "Analista dos pratos"; then echo "painel apareceu sem hora na tela"; exit 1; fi
toca detalhada; sleep 5; foto 11-detalhada
visivel "Analista dos pratos"; echo "OK o painel abre na Detalhada"
toca voltar; sleep 4
if visivel "Analista dos pratos"; then echo "painel ficou aberto fora da mesa"; exit 1; fi
echo "OK o painel fecha ao voltar"
adb shell am start -W -n $P/.MainActivity; sleep 1; adb shell input swipe 800 2000 800 900 300; sleep 2; foto 12-ajustes
adb shell input keyevent HOME; sleep 6; foto 13-casa
if visivel "Analista dos pratos"; then echo "painel ficou aberto na tela inicial"; exit 1; fi
adb shell settings put system user_rotation 0; sleep 3; visivel "Relogio na tela"; echo "OK continua ao girar"
adb shell input keyevent SLEEP; sleep 2; adb shell input keyevent WAKEUP; sleep 2; visivel "Relogio na tela"; echo "OK volta com a tela"

# as outras duas letras, em aparelho estreito e em pé, do tamanho de um celular
adb shell wm size 1080x2460; adb shell wm density 440; sleep 4
letra() {
  adb shell am force-stop $P; sleep 1
  adb shell "cd /data/data/$P/shared_prefs && sed 's#<int name=.letra. value=.[0-9]. />##; s#</map>#<int name=\"letra\" value=\"$1\" /></map>#' relogio.xml > /data/local/tmp/r.xml && cat /data/local/tmp/r.xml > relogio.xml && grep letra relogio.xml"
  adb shell am start -W -n $P/.MainActivity; sleep 4
}
letra 1; foto 14-ajustes-pincel; adb shell am start -W -S -n app.amado.falso/.Tela; sleep 3
passa 14; foto 15-aviso-pincel; [ "$(altura)" -gt 400 ]; echo "OK avisa em aparelho estreito"
set -- $(quadro "Relogio na tela"); [ "$3" -le 1080 ]; echo "OK o aviso cabe no aparelho estreito ($1 a $3 de 1080)"
adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); sleep 3; foto 16-lista-pincel
letra 2; adb shell am start -W -S -n app.amado.falso/.Tela; sleep 3
passa 5; foto 17-aviso-letreiro
set -- $(quadro "Relogio na tela"); [ "$3" -le 1080 ]; echo "OK o aviso cabe com a letra larga ($1 a $3 de 1080)"
adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); sleep 3; foto 18-lista-letreiro
if adb logcat -d | grep -A3 "FATAL EXCEPTION" | grep -q $P; then echo "o app caiu"; adb logcat -d | grep -A25 "FATAL EXCEPTION"; exit 1; fi
