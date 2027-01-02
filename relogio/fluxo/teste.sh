set -e
P=app.amado.relogio
visivel() { adb shell dumpsys window windows | grep -q "$1"; }
foto() { adb exec-out screencap -p > "$1.png"; }
quadro() { adb shell dumpsys window windows | grep -A40 "$1" | grep -oE '[fF]rame=\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]' | head -1 | grep -oE '[0-9]+' | tr '\n' ' '; }
peca() { if visivel "Aviso do prato"; then echo "Aviso do prato"; else echo "Relogio na tela"; fi; }
largura() { set -- $(quadro "$(peca)"); echo $(($3-$1)); }
altura() { set -- $(quadro "$(peca)"); echo $(($4-$2)); }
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
clica() { local B; # toca no que tem este texto na tela de ajustes, rolando até achar
  for i in 1 2 3 4 5 6 7 8 9 10; do
    adb shell uiautomator dump /sdcard/t.xml > /dev/null 2>&1 || true; adb pull /sdcard/t.xml t.xml > /dev/null 2>&1 || true
    B=$(python3 -c "import re,sys;m=re.search(r'<node[^>]*'+sys.argv[1]+r'[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',open('t.xml').read());g=m and list(map(int,m.groups()));print((g[0]+g[2])//2,(g[1]+g[3])//2) if g and g[3]-g[1]>40 else None" "$1" || true)
    if [ -n "$B" ] && [ "$B" != None ]; then adb shell input tap $B; return; fi
    adb shell input swipe 800 1700 800 1000 300; sleep 1
  done
  foto 99-parou; echo "não achei $1 nos ajustes"; exit 1
}
naTela() { for i in 1 2 3 4 5 6 7 8; do adb shell uiautomator dump /sdcard/t.xml > /dev/null 2>&1 || true; if adb shell cat /sdcard/t.xml | grep -q "$1"; then return 0; fi; sleep 2; done; foto 99-parou; echo "não apareceu: $1"; return 1; }
abre() { set -- $(quadro "Relogio na tela"); adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); sleep 2; }
# onde está este texto, também nas janelas por cima dos aplicativos
vidro() { adb shell rm -f /sdcard/v.xml; rm -f v.xml; adb shell uiautomator dump --windows /sdcard/v.xml > /dev/null 2>&1 || true; adb pull /sdcard/v.xml v.xml > /dev/null 2>&1 || true; [ -f v.xml ] && python3 -c "t=open('v.xml',encoding='utf-8').read();open('v.xml','w',encoding='utf-8').write(t.replace(chr(0x2060),'').replace('&#8288;','').replace(chr(0xa0),' '))"; } # o nome do prato leva um sinal invisível que não deixa "p/2" quebrar no meio
noVidro() { local B; for k in 1 2 3 4; do
    if vidro; then B=$(python3 -c "import re,sys;m=re.search(r'<node[^>]*text=\"'+sys.argv[1]+r'\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',open('v.xml',encoding='utf-8').read());g=m and list(map(int,m.groups()));print((g[0]+g[2])//2,(g[1]+g[3])//2) if g else None" "$1" || true); if [ -n "$B" ] && [ "$B" != None ]; then echo $B; return 0; fi; fi; sleep 1
  done; echo "não achei por cima da tela: $1" >&2; return 1; }
aperta() { local B; B=$(noVidro "$1") || { foto 99-parou; exit 1; }; adb shell input tap $B; sleep ${2:-2}; }
ordem() { vidro || { sleep 2; vidro; }; python3 -c "
import re
l=[]
for m in re.finditer(r'text=\"([^\"]* p/[23]|Risoto de camarão)\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',open('v.xml',encoding='utf-8').read()):
    x=list(map(int,m.groups()[1:])); l.append(((x[1]+x[3])//2,(x[0]+x[2])//2,m.group(1)))
for y,x,n in sorted(l): print(x,y,n,sep='|')"; }
lanca() { # o pedido inteiro, como no vídeo
  for i in $(seq 1 15); do if visivel "Aviso do prato"; then sleep 3; else break; fi; done # o aviso cobre o botão
  for i in 1 2 3; do if visivel "Analista dos pratos"; then abre; fi; toca pedido; sleep 3; if adb logcat -d -s FALSO | grep -q "tecla="; then break; fi; done
  toca tecla; toca tecla; toca avancar; sleep 1
  toca digito; toca digito; toca entrar; sleep 2; toca grupo; sleep 1; toca produto; sleep 2
  toca finalizar; toca enviar; sleep 3
}
adb shell settings put global hide_error_dialogs 1 # aviso de sistema lento não pode cobrir a tela
if [ -f antiga/relogio.apk ]; then
  adb install antiga/relogio.apk
  if adb install -r relogio.apk; then echo "OK instala por cima da versão publicada"; else echo "AVISO: assinatura diferente, precisa desinstalar a antiga"; adb uninstall $P; fi
fi
adb install -r relogio.apk; adb install -r relogio-teste.apk; adb install -r falso.apk
adb shell appops set $P SYSTEM_ALERT_WINDOW allow
adb shell pm grant $P android.permission.POST_NOTIFICATIONS || true # não existe antes do Android 13
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1
adb shell am start -W -n $P/.TelaAjustes; sleep 4; foto 1-ajustes
if visivel "Relogio na tela"; then echo "ERRO o relógio apareceu num tablet de garçom"; exit 1; fi; echo "OK sem ligar, nada aparece por cima da tela"
clica 'text="Relógio por cima da tela: desligado"'; sleep 4; visivel "Relogio na tela"; echo "OK no tablet do gerente, o relógio aparece"

# juntar os tablets
clica 'class="android.widget.EditText"'; sleep 1; adb shell input text errada; adb shell input keyevent BACK; sleep 1
clica 'text="Juntar com os outros tablets"'; naTela "Senha errada"; echo "OK senha errada não entra"
clica 'class="android.widget.EditText"'; sleep 1; adb shell input keyevent MOVE_END; for i in 1 2 3 4 5 6 7 8; do adb shell input keyevent DEL; done
adb shell input text senha-de-teste; adb shell input keyevent BACK; sleep 1
clica 'text="Juntar com os outros tablets"'; naTela "Junto com os outros tablets"; foto 1b-junto; echo "OK juntou"
adb shell settings put secure enabled_accessibility_services $P/$P.Leitor; adb shell settings put secure accessibility_enabled 1; sleep 3
adb shell am start -W -n $P/.TelaAjustes; sleep 2; foto 2-analista-ligado
for i in 1 2 3 4 5; do adb root || true; sleep 4; adb wait-for-device; if [ "$(adb shell id -u | tr -d '\r')" = 0 ]; then break; fi; done
 adb shell settings put global auto_time 0
adb shell am start -W -n app.amado.falso/.Tela; sleep 5
for i in 1 2 3; do if adb logcat -d -s FALSO | grep -q "pedido="; then break; fi; adb shell am start -W -S -n app.amado.falso/.Tela; sleep 8; done

# SO: modo rápido, só os dedos rápidos cujo nome combina com ele ("." para todos)
if [ -z "$SO" ]; then
# lançar um pedido, como no vídeo
lanca; foto 3-enviado
adb shell input keyevent BACK; sleep 2
adb logcat -d -s RELOGIO | tail -40
foto 3b-inicio; guardado > salao.txt || true; cat salao.txt
grep -q "22.*Picanha argentina na chapa p/3" salao.txt; grep -q "22.*Lasanha bolonhesa" salao.txt; echo "OK leu o pedido lançado na mesa 22"
[ "$(grep -c 'Picanha' salao.txt)" = 1 ]; echo "OK sem repetir o prato"
if visivel "Analista dos pratos"; then echo "painel apareceu sozinho"; exit 1; fi

# teia: o que foi lançado aqui chega ao banco, e o do outro tablet chega aqui
sleep 6; B=relogio/fluxo/banco.py
python3 $B tem "Picanha argentina na chapa p/3"; python3 $B tem "Lasanha bolonhesa"; echo "OK o lançamento foi para os outros tablets"
python3 $B nao Agua; python3 $B campos; echo "OK só vão mesa, prato e hora"
python3 $B outro; for i in $(seq 1 12); do if guardado | grep -q "14.*Moqueca"; then break; fi; sleep 4; done
guardado | grep -q "14.*Moqueca"; echo "OK o pedido do outro tablet apareceu aqui"
python3 $B regras; echo "OK o banco recusa quem não é da equipe"

# Mesas Abertas: 4 do salão, 1 de viagem
toca conta; sleep 4; foto 4-mesas
python3 $B tem abertas; python3 $B nao INVENTADO; guardado | grep -q "14.*Moqueca"; echo "OK a contagem de mesas é dividida, e a lista não tira prato novo de outro tablet"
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
adb shell am start -W -n $P/.TelaAjustes; sleep 1; adb shell input swipe 800 2000 800 900 300; sleep 2; foto 12-ajustes
adb shell input keyevent HOME; sleep 6; foto 13-casa
if visivel "Analista dos pratos"; then echo "painel ficou aberto na tela inicial"; exit 1; fi
adb shell settings put system user_rotation 0; sleep 3; visivel "Relogio na tela"; echo "OK continua ao girar"
adb shell input keyevent SLEEP; sleep 2; adb shell input keyevent WAKEUP; sleep 2; visivel "Relogio na tela"; echo "OK volta com a tela"
if adb logcat -d | grep -A3 "FATAL EXCEPTION" | grep -q $P; then echo "o app caiu"; adb logcat -d | grep -A25 "FATAL EXCEPTION"; exit 1; fi

# o outro jeito de lançar: Mapa de mesas, a mesa, "+" e a senha. Antes, um pedido abandonado na mesa 22
adb logcat -c; adb shell am start -W -S -n app.amado.falso/.Tela; sleep 6
toca pedido; sleep 2; toca tecla; toca tecla; toca avancar; sleep 1; toca digito; toca entrar; sleep 2; toca grupo; sleep 1; toca produto; sleep 2
adb logcat -c; adb shell am start -W -S -n app.amado.falso/.Tela; sleep 6
toca mapa; sleep 3; toca dez; sleep 3; toca mais; sleep 2; toca digito; toca digito; toca entrar; sleep 2; toca finalizar; toca enviar; sleep 3; foto 15-pelo-mapa
adb shell input keyevent BACK; sleep 2; guardado > salao.txt; grep ">10" salao.txt || true
grep -q ">10.*File a parmegiana p/3" salao.txt; echo "OK leu o pedido lançado pelo mapa de mesas, na mesa 10"
if grep -q ">10.*Picanha" salao.txt; then echo "ERRO item do pedido abandonado foi para a mesa 10"; exit 1; fi; echo "OK pedido abandonado não passa para outra mesa"

# lista cheia: vermelhos em cima, amarelos, brancos; e sempre abre no começo, mesmo depois de alguém rolar
python3 $B cheio "$(adb shell date +%s | tr -d '\r')"; for i in $(seq 1 12); do if guardado | grep -q "Paella"; then break; fi; sleep 4; done; guardado | grep -q "Paella"; sleep 22
abre; foto 16-lista-cheia; set -- $(quadro "Analista dos pratos"); adb shell input swipe $((($1+$3)/2)) $(($4-150)) $((($1+$3)/2)) $(($2+350)) 400; sleep 2; foto 16b-rolada
abre; abre; foto 16c-abriu-de-novo; visivel "Analista dos pratos"; abre; adb shell settings put system user_rotation 1; sleep 3 # em pé cabem mais linhas
# tirar da lista vale só para aquele prato daquela mesa
# mudar de mesa: a 2 vai para a 23, que está vazia; a 4 e a 6 trocam de lugar. No banco, o registro é o mesmo, com a mesa nova
abre; aperta "Risoto de camarão"; foto 21-tocou; aperta "Mudar de mesa"; foto 21b-para-qual; aperta 23; foto 21c-mudou
guardado | grep -q ">23&#9;Risoto de camarao"; aperta "Peixada p/3"; aperta "Mudar de mesa"; aperta 6; foto 21d-trocar; aperta "Trocar a 4 com a 6"; foto 21e-trocou
guardado > salao.txt; grep -q ">6&#9;Peixada p/3" salao.txt; grep -q ">4&#9;Camarao a grega p/2" salao.txt; echo "OK muda uma mesa de lugar e troca duas"
sleep 5; python3 $B onde 2_risoto 23; python3 $B onde 4_peixada 6; python3 $B onde 6_camarao 4; echo "OK a troca vai para os outros tablets"
# a troca feita em outro tablet vale aqui; e um tablet atrasado não desfaz
python3 $B mudou 1; for i in $(seq 1 12); do if guardado | grep -q ">39&#9;Moqueca de camarao"; then break; fi; sleep 3; done; guardado | grep -q ">39&#9;Moqueca de camarao"
if guardado | grep -q ">14&#9;Moqueca de camarao"; then echo "ERRO o prato ficou nas duas mesas"; exit 1; fi
python3 $B mudou 0; sleep 25; guardado | grep -q ">39&#9;Moqueca de camarao"; python3 $B onde 14_moqueca 39; echo "OK recebe a troca de outro tablet, e um atrasado não desfaz"
# segurar e arrastar: a terceira da lista vai para cima da primeira
ordem > antes.txt; cat antes.txt; A=$(sed -n 3p antes.txt); C=$(sed -n 1p antes.txt)
X=$(echo "$A" | cut -d'|' -f1); Y=$(echo "$A" | cut -d'|' -f2); Y1=$(($(echo "$C" | cut -d'|' -f2)-60))
adb shell input motionevent DOWN $X $Y; sleep 1; for k in 1 2 3 4 5; do adb shell input motionevent MOVE $X $((Y+(Y1-Y)*k/5)); done; foto 22-arrastando; adb shell input motionevent UP $X $Y1; sleep 3; foto 22-arrastou; ordem > depois.txt; cat depois.txt
[ "$(head -1 depois.txt | cut -d'|' -f3)" = "$(echo "$A" | cut -d'|' -f3)" ]; guardado | grep 'name="ordem"'; echo "OK segurar e arrastar põe a mesa na frente"
# tirar da lista vale só para aquele prato daquela mesa
tirados() { guardado | grep -c "&#9;9&#9;" || true; }
N0=$(tirados); aperta "$(sed -n 2p depois.txt | cut -d'|' -f3)"; foto 17-tirar; aperta "Tirar da lista"; foto 17b-tirou
guardado | grep "&#9;9&#9;"; [ "$(tirados)" = $((N0+1)) ]; echo "OK tirar da lista vale só para aquele prato"; abre
# separar por praça: só neste tablet, e só se a pessoa quiser
adb shell settings put system user_rotation 1; sleep 2; adb shell am start -W -n $P/.TelaAjustes; sleep 1; for i in 1 2; do adb shell input swipe 800 900 800 2100 300; sleep 1; done
clica 'content-desc="Praça 2"'; sleep 1; clica 'content-desc="Praça 2"'; sleep 1; clica 'content-desc="Praça 1"'; sleep 1; foto 18-praca-ajustes
adb shell cat /data/data/$P/shared_prefs/relogio.xml | grep -q 'name="pracas" value="1"'; abre; foto 18b-praca-lista; abre
clica 'content-desc="Todas as praças"'; sleep 3; adb shell cat /data/data/$P/shared_prefs/relogio.xml | grep -q 'name="pracas" value="0"'; echo "OK separa por praça e volta para todas"; adb shell input keyevent HOME; sleep 2; adb shell settings put system user_rotation 0; sleep 2
# atualizar com a leitura ligada não pode desligar a leitura
adb install -r relogio-teste.apk; sleep 8; adb logcat -c; adb shell am start -W -S -n app.amado.falso/.Tela; sleep 5
adb logcat -d -s RELOGIO | grep -q " ms"; echo "OK a leitura continua depois de atualizar"

# banco: um registro recusado na fila não segura os outros nem impede de receber; e um tablet com a hora errada não perde o prato
ag() { adb shell date +%s | tr -d '\r'; }
R=/data/data/$P/shared_prefs/rede.xml; adb shell cat $R > rede.xml; python3 $B fila "$(ag)" rede.xml; adb push rede.xml /data/local/tmp/rede.xml > /dev/null
adb shell "kill $(adb shell pidof $P | tr -d '\r'); cat /data/local/tmp/rede.xml > $R"; sleep 2; adb shell am start -W -n $P/.TelaAjustes; python3 $B adiantado "$(ag)"
for i in $(seq 1 20); do if guardado | grep -q "Bobo adiantado"; then break; fi; sleep 4; done; guardado | grep -q "71.*Bobo adiantado"; echo "OK recebe mesmo com um envio recusado, e de tablet com a hora adiantada"
python3 $B tem "Bobo da fila"; python3 $B nao "Ruim p/2"; echo "OK o registro recusado não segura os outros"
adb shell cat $R | grep -q "Ruim" && { echo "ERRO o registro recusado ficou na fila"; exit 1; }; echo "OK a fila esvaziou"

# o app reinicia e a internet cai: o pedido espera e vai depois
adb shell kill $(adb shell pidof $P | tr -d '\r'); sleep 3; adb shell am start -W -n $P/.TelaAjustes; sleep 8
adb shell cmd connectivity airplane-mode enable; sleep 4
H=$(adb shell TZ=UTC+3 date +%H:%M | tr -d '\r'); adb logcat -c
adb shell am start -W -S -n app.amado.falso/.Tela; sleep 6; lanca; adb shell input keyevent BACK; sleep 3; foto 14-sem-internet
adb shell cat /data/data/$P/shared_prefs/rede.xml | grep -q Picanha; echo "OK sem internet, o pedido espera na fila"
adb shell cmd connectivity airplane-mode disable
for i in $(seq 1 25); do if ! adb shell cat /data/data/$P/shared_prefs/rede.xml | grep -q Picanha; then break; fi; sleep 5; done
N=$(python3 $B campos | cut -d' ' -f1); [ "$N" -ge 6 ]; echo "OK a fila foi embora quando a internet voltou ($N registros)"

# a tela fica apagada e o Android corta a internet de todos os aplicativos: ao acender, o pedido do outro tablet entra na hora, sem dizer "Sem conexão"
rede() { adb logcat -d -s RELOGIO | grep "rede: " | tail -1 | tr -d '\r'; }
adb logcat -c; adb shell dumpsys battery unplug; adb shell input keyevent SLEEP; sleep 3; adb shell dumpsys deviceidle force-idle || true; sleep 100
python3 $B acordou "$(ag)"; adb logcat -c; adb shell input keyevent WAKEUP; S0=$(date +%s)
for i in $(seq 1 40); do if guardado | grep -q "Peixada da volta"; then break; fi; sleep 0.5; done; S1=$(($(date +%s)-S0)); guardado | grep -q "33.*Peixada da volta"; echo "ao acender: $S1 s; $(rede)"
adb shell dumpsys deviceidle unforce || true; adb shell dumpsys battery reset; adb shell wm dismiss-keyguard; sleep 1
[ $S1 -le 9 ]; if adb logcat -d -s RELOGIO | grep -q "rede: Sem conex"; then echo "ERRO disse sem conexão ao acender"; exit 1; fi; echo "OK ao acender a tela, busca na hora"
# sem internet de verdade: avisa, e volta logo que ela volta
adb logcat -c; adb shell cmd connectivity airplane-mode enable; for i in $(seq 1 40); do if rede | grep -q "Sem conex"; then break; fi; sleep 5; done; rede; rede | grep -q "Sem conex"; echo "OK avisa quando a internet cai de verdade"
adb logcat -c; adb shell cmd connectivity airplane-mode disable; S0=$(date +%s); for i in $(seq 1 40); do if rede | grep -q "Junto com"; then break; fi; sleep 1; done; rede | grep -q "Junto com"; S1=$(($(date +%s)-S0)); echo "de volta em $S1 s"; [ $S1 -le 25 ]; echo "OK volta sozinho quando a internet volta"
if adb logcat -d | grep -A3 "FATAL EXCEPTION" | grep -q $P; then echo "o app caiu"; adb logcat -d | grep -A25 "FATAL EXCEPTION"; exit 1; fi

# dedos rápidos. Num vídeo do restaurante, quem lança rápido leva 130 milésimos entre um toque e outro
fi
ruim=0
conta() { guardado > salao.txt; t=0; q=0; for m in $(echo "$1" | tr , ' '); do for p in "Moqueca de polvo p/2" "File ao funghi p/3" "Lasanha de camarao"; do t=$((t+1)); if grep -q ">$m&#9;$p" salao.txt; then q=$((q+1)); fi; done; done; }
corre() { # nome, mesas, intervalo, jeito do aplicativo, em quantos segundos fechar o relógio à força
  if [ -n "$SO" ] && ! echo "$1" | grep -qE "$SO"; then return 0; fi
  adb shell am force-stop app.amado.falso; sleep 1; adb logcat -c; adb shell am start -W -S -n app.amado.falso/.Tela --es mesas "$2" --ei passo $3 $4 > /dev/null
  for s in $5; do sleep $s; adb shell kill $(adb shell pidof $P | tr -d '\r') || true; done
  for i in $(seq 1 240); do if adb logcat -d -s FALSO | grep -q "acabou="; then break; fi; sleep 1; done; adb logcat -d -s FALSO | grep -q "acabou=" || echo "AVISO o teste acabou antes dos toques"; sleep 3; for i in $(seq 1 7); do conta "$2"; if [ $q = $t ]; then break; fi; sleep 3; done; adb logcat -d -b crash -t 60 | grep -A18 "FATAL" | sed 's/^/CAIU /' || true; adb logcat -d | grep -E "RELOGIO.*ERRO|ANR in $P|Killing .*$P|Process $P .*died" | cut -c1-220 | sed 's/^/CAIU /' || true; adb logcat -b crash -c; # sem ver o "Sucesso", o pedido entra em 12 s
  adb logcat -d -s FALSO | grep travou || true
  echo "RAPIDO $1, $3 ms: $q de $t pratos na mesa certa"; echo "RAPIDO telas: $(adb logcat -d -s RELOGIO | grep -oE '[A-Z]+ [0-9]+ ms' | cut -d' ' -f1 | sort | uniq -c | tr -s ' ' | tr '\n' ';')"
  if [ $q -lt $t ]; then ruim=1; echo "TRACO $1, $3 ms"; grep -oE ">[0-9?]*&#9;[^&]*" salao.txt | tr '\n' ' ' || true; echo; adb logcat -d -v time -s RELOGIO | grep -E "passo|[A-Z] [0-9]+ ms" | cut -c7-18,40-110 | tail -450 | sed 's/^/TR /'; adb shell cat /data/data/$P/files/diario.txt | tail -90 | sed 's/^/DIARIO /'; fi
}
# o Android simulado vem com as animações desligadas; os tablets não
for k in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $k 1; done
# senha dos ajustes: o gerente define; no tablet do garçom ela é pedida, e a que vem de outro tablet vale
senha() {
  B=relogio/fluxo/banco.py; adb shell settings put system user_rotation 1; sleep 2; adb shell am start -W -n $P/.TelaAjustes; sleep 2
  clica 'text="Senha nova, só números"'; sleep 1; adb shell input text 4826; adb shell input keyevent BACK; sleep 1; clica 'text="Definir a senha"'; naTela "Definida"; foto 24-senha
  sleep 5; python3 $B tem '"senha"'; python3 $B nao 4826; echo "OK a senha vai embaralhada para os outros tablets"
  for i in 1 2 3 4 5; do adb shell input swipe 800 900 800 2100 300; sleep 1; done; clica 'text="Relógio por cima da tela: ligado"'; sleep 3; adb shell input keyevent BACK; sleep 2
  pede() { adb shell am start -W -n $P/.TelaAjustes; naTela "$1"; if grep -q "" t.xml 2>/dev/null; then adb pull /sdcard/t.xml t.xml > /dev/null 2>&1; fi; if grep -q 'text="Desligar"' t.xml; then echo "ERRO os ajustes apareceram sem a senha"; exit 1; fi; }
  pede "Senha dos ajustes"; foto 24b-pede; adb shell input text 1111; sleep 1; clica 'text="(?:Entrar|ENTRAR)"'; naTela "Senha errada"; adb shell input text 4826; sleep 1; clica 'text="(?:Entrar|ENTRAR)"'; naTela 'text="Desligar"'; foto 24c-entrou; echo "OK no tablet do garçom, os ajustes pedem a senha"
  python3 $B trava 5555; adb shell input keyevent BACK; sleep 1; adb shell am start -W -n $P/.MainActivity; sleep 25; adb shell input keyevent BACK; sleep 1
  pede "Senha dos ajustes"; adb shell input text 4826; sleep 1; clica 'text="(?:Entrar|ENTRAR)"'; naTela "Senha errada"; adb shell input text 5555; sleep 1; clica 'text="(?:Entrar|ENTRAR)"'; naTela 'text="Desligar"'; echo "OK a senha nova do gerente chega sozinha"
  python3 $B campos; if adb logcat -d | grep -A3 "FATAL EXCEPTION" | grep -q $P; then echo "o app caiu"; adb logcat -d | grep -A25 "FATAL EXCEPTION"; exit 1; fi
}
if [ "$SO" = senha ]; then corre "antes da senha" 31,32,33 300; [ $ruim = 0 ]; senha; exit 0; fi
corre "telas que deslizam" 31,32,33 700; corre "telas que deslizam" 27,28,29 300; corre "telas que deslizam" 36,37,39 130
corre "sem avisar os toques" 40,42,43 700 "--ez surdo true"; corre "sem avisar os toques" 25,16,17 400 "--ez surdo true"
corre "lerdo" 41,44,47 300 "--ez lerdo true"; corre "lerdo sem avisar os toques" 2,6,7 700 "--ez lerdo true --ez surdo true"
corre "mesma janela" 18,19,20 300 "--ez uma true"; corre "mesma janela" 24,26,30 130 "--ez uma true"
# o Android fecha o relógio no meio do pedido, duas vezes: ele continua de onde parou
r0=$ruim; q=9; t=9; corre "fechado no meio" 11,12,14 700 "" "9 20"; ruim=$r0
# se fechou bem na hora de digitar a mesa, os pratos ficam como "Mesa ?", mas não somem
if [ $q -lt $t ] && [ $((q + $(grep -cE ">&#9;(Moqueca de polvo|File ao funghi|Lasanha de camarao)" salao.txt || true))) -lt $t ]; then echo "ERRO fechado no meio: prato sumiu"; ruim=1; fi
if [ -z "$SO" ] || echo "fechado no meio" | grep -qE "$SO"; then if grep -qE ">1&#9;(Moqueca de polvo|File ao funghi|Lasanha de camarao)" salao.txt && [ $q -lt $t ]; then echo "ERRO fechado no meio: prato na mesa errada"; ruim=1; fi; fi
# só deu para ler o "1": a 15 é a única que começa com 1 e ainda não pediu. Um toque confirma
if [ -z "$SO" ]; then
  r0=$ruim; corre "número pela metade" 1 400 > metade.txt; ruim=$r0; cat metade.txt | grep RAPIDO
  guardado > salao.txt; if grep -qE ">1&#9;(Moqueca de polvo|Lasanha de camarao)" salao.txt; then echo "ERRO prato na mesa 1, que não existe"; ruim=1; fi
  python3 $B tem '"stringValue": "1?"'; echo "OK o pedido sem a mesa também vai para o tablet do gerente"
  adb shell am force-stop app.amado.falso; adb shell input keyevent HOME; sleep 2; abre; foto 19-qual-mesa
  adb shell input tap $(noVidro "É outra"); sleep 2; foto 19b-escolher
  adb shell input tap $(noVidro "É a mesa 15"); sleep 2; foto 19c-disse; abre
  guardado > salao.txt; [ "$(grep -cE ">15&#9;(Moqueca de polvo|File ao funghi|Lasanha de camarao)" salao.txt)" = 3 ]; python3 $B tem '"stringValue": "15"'; echo "OK deduz a mesa, confirma com um toque e manda para os outros"
  # relatório de uma mesa: pelos números e pela voz, que só existe onde foi ligada
  abre; if noVidro "Falar" 2>/dev/null; then echo "ERRO o botão Falar apareceu sem ser ligado"; exit 1; fi
  adb shell input tap $(noVidro "Ver mesa"); sleep 2; foto 20-numeros; adb shell input tap $(noVidro "16"); sleep 2; foto 20b-relatorio; noVidro "Mesa 16, praça 2"; abre
  adb shell settings put system user_rotation 1; sleep 2; adb shell am start -W -n $P/.TelaAjustes; sleep 1; clica 'text="Comando de voz: desligado"'; sleep 1; adb shell input keyevent HOME; sleep 2; adb shell settings put system user_rotation 0; sleep 3
  adb shell am start -n $P/.VozActivity --es texto "'quanto tempo esta a mesa quinze'"; sleep 3; foto 20c-voz; noVidro "Mesa 15, praça 2"; echo "OK relatório da mesa pelos números e pela fala"
  abre; sleep 1; abre; adb shell input tap $(noVidro "Falar"); sleep 4; foto 20d-falar; adb shell dumpsys activity activities | grep -m3 -iE "mResumedActivity|ResumedActivity" || true; adb shell input keyevent BACK; sleep 1; adb shell input keyevent BACK; sleep 1; adb shell input keyevent HOME; sleep 1
fi
# o servidor do iMenu está 17 min na frente: a Detalhada não pode duplicar o prato nem mudar a hora
corre "servidor adiantado" 4 700 "--ei adianta 17"
if [ -z "$SO" ] || echo "servidor adiantado" | grep -qE "$SO"; then
  sleep 4; guardado > salao.txt; grep "adianto" salao.txt || true; grep -oE ">4&#9;[^<]*" salao.txt || true
  [ "$(grep -cE ">4&#9;(Moqueca de polvo|File ao funghi|Lasanha de camarao)" salao.txt)" = 3 ] && grep -qE 'name="adianto" value="1[678]"' salao.txt && echo "OK desconta o relógio adiantado do servidor" || { echo "ERRO servidor adiantado"; ruim=1; }
fi
# os títulos das telas não aparecem para o app, ou vêm diferentes
corre "sem títulos" 51,52,53 300 "--ez semTitulo true"; corre "sem títulos e sem os toques" 54,55,56 700 "--ez semTitulo true --ez surdo true"
corre "lerdo e sem títulos" 65,66,67 300 "--ez semTitulo true --ez lerdo true"
# o "Sucesso" nunca é visto: depois da espera, o pedido entra assim mesmo
corre "sem Sucesso" 57,58,59 300 "--ez calado true"; corre "sem Sucesso e sem os toques" 60,61,62 700 "--ez calado true --ez surdo true"
grep -E ">(\?|)&#9;" salao.txt || true
# o envio deu erro: nada entra na lista
r0=$ruim; q=0; corre "envio com erro" 63,64 400 "--ez falha true"; ruim=$r0; if [ $q -gt 0 ]; then echo "ERRO pedido que não foi entrou na lista"; ruim=1; fi
if [ -n "$SO" ]; then [ $ruim = 0 ]; exit; fi
if grep -qE ">(63|64)&#9;(Moqueca de polvo|File ao funghi|Lasanha de camarao)" salao.txt; then echo "ERRO pedido que não foi entrou na lista"; exit 1; fi; echo "OK envio com erro não entra na lista"
adb shell cat /data/data/$P/files/diario.txt | tail -60 | sed "s/^/DIARIO /"
[ $ruim = 0 ]; echo "OK lê quem lança rápido"
# depois de 10 palpites certos, decide sozinho quando ninguém corrige em 5 minutos
python3 $B aprendeu "$(ag)" aprendeu.xml; adb push aprendeu.xml /data/local/tmp/aprendeu.xml > /dev/null
adb shell "kill $(adb shell pidof $P | tr -d '\r'); cat /data/local/tmp/aprendeu.xml > /data/data/$P/shared_prefs/salao.xml"; sleep 2; adb shell am start -W -n $P/.TelaAjustes
for i in $(seq 1 30); do if guardado | grep -q ">15&#9;Moqueca de siri"; then break; fi; sleep 3; done; guardado | grep -q ">15&#9;Moqueca de siri"; echo "OK aprendeu e decidiu sozinho"
# tablet de garçom: nada por cima da tela, continua lendo e mandando, e a lista aparece dentro do aplicativo
adb shell settings put system user_rotation 1; sleep 2; adb shell am start -W -n $P/.TelaAjustes; sleep 1; for i in 1 2 3; do adb shell input swipe 800 900 800 2100 300; sleep 1; done
clica 'text="Relógio por cima da tela: ligado"'; sleep 3; foto 23-garcom-ajustes; adb shell input keyevent HOME; sleep 2; adb shell settings put system user_rotation 0; sleep 2
corre "no tablet do garçom" 34,35,38 300; [ $q = 9 ]; foto 23b-garcom-imenu
for w in "Relogio na tela" "Analista dos pratos" "Aviso do prato"; do if visivel "$w"; then echo "ERRO no tablet do garçom apareceu: $w"; exit 1; fi; done
python3 $B onde 35_moqueca 35; echo "OK o tablet do garçom lê e manda, sem mostrar nada"
adb shell am start -W -n $P/.MainActivity; naTela "Moqueca de polvo"; sleep 1; foto 23c-garcom-lista; adb shell settings put system user_rotation 1; sleep 3; foto 23d-garcom-em-pe; naTela "Ver mesa"
if adb logcat -d | grep -A3 "FATAL EXCEPTION" | grep -q $P; then echo "o app caiu"; adb logcat -d | grep -A25 "FATAL EXCEPTION"; exit 1; fi; echo "OK a lista aparece dentro do aplicativo"
adb shell input keyevent BACK; adb shell am start -W -n $P/.TelaAjustes; sleep 1; clica 'text="Relógio por cima da tela: desligado"'; sleep 2; senha
