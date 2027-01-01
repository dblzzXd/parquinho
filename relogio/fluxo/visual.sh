# só para ver o visual: prints e gravação com as animações ligadas
sed '/^# lançar um pedido, como no vídeo/,$d' relogio/fluxo/teste.sh > /tmp/comeco.sh; . /tmp/comeco.sh
B=relogio/fluxo/banco.py
for k in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $k 1; done
adb shell am start -W -S -n $P/.MainActivity; adb shell am start -W -n app.amado.falso/.Tela; sleep 4; foto v1-relogio
centro() { set -- $(quadro "Relogio na tela"); echo $((($1+$3)/2)) $((($2+$4)/2)); }
adb shell screenrecord --time-limit 75 --bit-rate 12000000 /sdcard/v.mp4 & sleep 2
python3 $B cheio "$(adb shell date +%s | tr -d '\r')"; for i in $(seq 1 15); do if guardado | grep -q Paella; then break; fi; sleep 3; done; sleep 2; foto v2-relogio-conta
adb shell input tap $(centro); sleep 3; foto v3-lista
passa 3; sleep 2; foto v4-lista-mudou
adb shell input tap $(centro); sleep 3; foto v5-fechou
passa 8; sleep 1; foto v6-aviso; sleep 4; foto v7-aviso-dois; sleep 30; foto v8-voltou
wait; adb pull /sdcard/v.mp4 v.mp4
if adb logcat -d | grep -A3 "FATAL EXCEPTION" | grep -q $P; then echo "o app caiu"; adb logcat -d | grep -A25 "FATAL EXCEPTION"; fi
adb shell am start -W -n $P/.MainActivity; sleep 2; foto v9-ajustes; adb shell input swipe 800 2000 800 900 300; sleep 2; foto v10-ajustes
adb shell settings put system user_rotation 0; sleep 3; adb shell input keyevent HOME; sleep 2; foto v11-deitado; adb shell input tap $(centro); sleep 2; foto v12-deitado-lista
