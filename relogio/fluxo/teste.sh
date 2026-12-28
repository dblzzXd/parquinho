set -e
P=app.amado.relogio
visivel() { adb shell dumpsys window windows | grep -q "Relogio na tela"; }
adb install -r relogio.apk
adb shell appops set $P SYSTEM_ALERT_WINDOW allow
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
adb shell am start -W -n $P/.MainActivity; sleep 4
adb exec-out screencap -p > 1-ajustes.png
visivel; echo "OK relógio na tela"
adb shell input keyevent HOME; sleep 2; visivel; echo "OK continua fora do app"
adb exec-out screencap -p > 2-fora.png
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 3
visivel; echo "OK continua ao girar"; adb exec-out screencap -p > 3-girado.png
adb shell settings put system user_rotation 0; sleep 3
L=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); W=${L%x*}
adb shell input swipe $((W/2)) 170 $((W/2)) 900 600; sleep 1; adb exec-out screencap -p > 4-arrastado.png
adb shell input tap $((W/2)) 900; sleep 1; adb exec-out screencap -p > 5-tocado.png
adb shell input swipe $((W/2)) 900 $((W/2)) 900 1200; sleep 2; adb exec-out screencap -p > 6-segurado.png
adb shell dumpsys activity activities | grep -E "ResumedActivity.*$P" && echo "OK segurar abre os ajustes"
adb shell input keyevent SLEEP; sleep 2; adb shell input keyevent WAKEUP; sleep 2; visivel; echo "OK volta com a tela"
if adb logcat -d | grep -A3 "FATAL EXCEPTION" | grep -q $P; then echo "o app caiu"; adb logcat -d | grep -A25 "FATAL EXCEPTION"; exit 1; fi
