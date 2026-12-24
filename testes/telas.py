"""Testa o app num celular simulado. Precisa de: pip install playwright && playwright install chromium"""
import pathlib,sys,functools,threading,http.server
from playwright.sync_api import sync_playwright
R=pathlib.Path(__file__).resolve().parent.parent;F=pathlib.Path(sys.argv[1]) if len(sys.argv)>1 else None
class H(http.server.SimpleHTTPRequestHandler):
    def log_message(s,*a):pass
srv=http.server.ThreadingHTTPServer(('127.0.0.1',0),functools.partial(H,directory=str(R)));threading.Thread(target=srv.serve_forever,daemon=True).start()
U='http://localhost:%d/'%srv.server_port;ruins=[]
def ok(n,v):
    print(('OK  ' if v else 'XX  ')+n)
    if not v:ruins.append(n)
with sync_playwright() as pw:
    b=pw.chromium.launch();c=b.new_context(viewport={'width':390,'height':844},device_scale_factor=2,has_touch=True,is_mobile=True,locale='pt-BR',timezone_id='America/Maceio')
    p=c.new_page();erros=[];p.on('pageerror',lambda e:erros.append(str(e)))
    p.clock.install(time=1798120000);p.goto(U)
    foto=lambda n:F and p.screenshot(path=str(F/(n+'.png')))
    mesa=lambda n:p.click('#mapa button[aria-label^="Mesa %s:"],#mapa button[aria-label^="Mesa %s,"]'%(n,n))
    def poe(m,nome,t=None):
        mesa(m);p.fill('#nome',nome)
        if t:p.click('#tempos >> text="%s"'%t)
        p.click('#nova .vai-bt')
    fecha=lambda:p.click('#mesaFecha')
    ok('46 mesas no mapa',p.locator('#mapa button').count()==46)
    mesa(12);foto('1-mesa-vazia');ok('mesa vazia já abre pronta para o nome',p.evaluate('document.activeElement.id')=='nome')
    p.click('#nova .vai-bt');ok('sem nome não começa',p.locator('.ficha').count()==0);fecha()
    poe(12,'Criança A','Livre');p.clock.run_for(65300);ok('conta o tempo',p.inner_text('.ficha .tempo')=='1:05')
    p.click('.ficha >> text="Pausar"');p.clock.run_for(600000);ok('pausa segura o tempo',p.inner_text('.ficha .tempo')=='1:05')
    p.click('.ficha >> text="Continuar"');p.clock.run_for(10000);ok('continua de onde parou',p.inner_text('.ficha .tempo')=='1:15')
    fecha();poe(12,'Criança B','30 min');ok('duas crianças na mesma mesa',p.locator('.ficha').count()==2);foto('2-mesa');fecha()
    poe(7,'<b>Zé</b>','15 min');ok('nome é só texto',p.inner_text('.ficha h3')=='<b>Zé</b>');p.click('.ficha >> text="Pausar"');fecha()
    mesa(3);p.fill('#nome','Criança C');p.click('#tempos >> text="Outro"');p.fill('#outro','5');p.click('#nova .vai-bt');fecha()
    ok('mesa em pausa fica amarela',p.locator('#mapa .pausa').count()==1)
    p.reload();ok('fechar e abrir não perde nada','Criança A' in p.inner_text('#mapa') and 'Criança C' in p.inner_text('#mapa'))
    p.clock.run_for(301000);ok('avisa quando o tempo acaba',p.locator('#acabou').is_visible() and 'Criança C' in p.inner_text('#acabou'));foto('3-acabou')
    p.click('#acabouOk');p.clock.run_for(3000);ok('avisa uma vez só',not p.locator('#acabou').is_visible());ok('mesa fica vermelha',p.locator('#mapa .fim').count()==1);foto('4-mapa')
    mesa(3);p.click('text="Dar mais 15 min"');ok('mais 15 min',p.locator('.ficha.vai').count()==1)
    p.click('.ficha >> text="Corrigir"');p.fill('#corrNome','Criança D');p.select_option('#corrMesa','46');p.click('#formCorr .vai-bt');ok('corrige nome e mesa',p.inner_text('#mesaTit')=='Mesa 46' and p.inner_text('.ficha h3')=='Criança D')
    p.click('.ficha >> text="Encerrar"');ok('encerra',p.locator('.ficha').count()==0);p.click('#recadoBt');ok('desfaz',p.locator('.ficha.vai').count()==1)
    p.click('.ficha >> text="Encerrar"');fecha();p.click('#abaCriancas');ok('lista: 3 dentro, 1 saiu',p.locator('#ativas li').count()==3 and p.locator('#saidas li').count()==1);foto('5-lista')
    p.locator('#ativas li',has_text='Criança A').locator('button').last.click();ok('pausa pela lista','Continuar' in p.locator('#ativas li',has_text='Criança A').inner_text())
    p.clock.run_for(3700000);ok('passa de uma hora sem quebrar',p.locator('#acabou').is_visible());p.click('#acabouOk')
    for w in (320,390,768):
        p.set_viewport_size({'width':w,'height':800});ok('cabe em %d'%w,p.evaluate('document.documentElement.scrollWidth<=innerWidth'))
    p.clock.resume();p.wait_for_function('navigator.serviceWorker.controller');p.reload();c.set_offline(True);p.reload();ok('abre sem internet',p.locator('h1').inner_text()=='Parquinho')
    ok('sem erros: '+str(erros),not erros);b.close()
print('\nTUDO OK' if not ruins else '\nFALHOU: '+', '.join(ruins));sys.exit(bool(ruins))
