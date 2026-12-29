set -e
P=app.amado.relogio
visivel() { adb shell dumpsys window windows | grep -q "$1"; }
foto() { adb exec-out screencap -p > "$1.png"; }
toca() { # espera a tela de teste dizer onde está o botão
  for i in $(seq 1 30); do
    A=$(adb logcat -d -s FALSO | grep "$1=" | tail -1 | sed "s/.*$1=//" | tr -d '\r' || true)
    if [ -n "$A" ]; then adb shell input tap $A; return; fi
    sleep 1
  done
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
adb shell am start -W -n app.amado.falso/.Tela; sleep 4; foto 3-mesas
if visivel "Analista dos pratos"; then echo "painel apareceu sem mesa aberta"; exit 1; fi
toca mesa; sleep 4; foto 4-agrupada
if visivel "Analista dos pratos"; then echo "painel apareceu sem hora na tela"; exit 1; fi
toca detalhada; sleep 5; foto 5-detalhada
visivel "Analista dos pratos"; echo "OK o painel abre na Detalhada"
Y=$(adb shell dumpsys window windows | grep -A40 "Analista dos pratos" | grep -oE 'frame=\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]' | head -1); echo "painel $Y"
set -- $(echo "$Y" | grep -oE '[0-9]+')
adb shell input tap $(($3-70)) $(($2+160)); sleep 2; foto 6-saiu
adb shell input tap $((($1+$3)/2)) $(($2+268)); sleep 2; foto 6b-bebidas
toca voltar; sleep 4; foto 7-fora
if visivel "Analista dos pratos"; then echo "painel ficou aberto fora da mesa"; exit 1; fi
echo "OK o painel fecha ao voltar"
toca mesa; sleep 3; toca detalhada; sleep 4; foto 8-de-novo
adb shell am start -W -n $P/.MainActivity; sleep 1; adb shell input swipe 800 2000 800 900 300; sleep 2; foto 9-ajustes
adb shell input keyevent HOME; sleep 6; foto 10-casa
if visivel "Analista dos pratos"; then echo "painel ficou aberto na tela inicial"; exit 1; fi
adb shell settings put system user_rotation 0; sleep 3; visivel "Relogio na tela"; echo "OK continua ao girar"
adb shell input keyevent SLEEP; sleep 2; adb shell input keyevent WAKEUP; sleep 2; visivel "Relogio na tela"; echo "OK volta com a tela"
if adb logcat -d | grep -A3 "FATAL EXCEPTION" | grep -q $P; then echo "o app caiu"; adb logcat -d | grep -A25 "FATAL EXCEPTION"; exit 1; fi
