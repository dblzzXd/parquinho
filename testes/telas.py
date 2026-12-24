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
    mesa=lambda n:p.click('#salao button[aria-label^="Mesa %s:"],#salao button[aria-label^="Mesa %s,"]'%(n,n))
    def poe(m,nome,t=None):
        mesa(m);p.fill('#nome',nome)
        if t:p.click('#tempos >> text="%s"'%t)
        p.click('#nova .vai-bt')
    fecha=lambda:p.click('#mesaFecha')
    ok('32 mesas no mapa',p.locator('#salao button').count()==32)
    mesa(12);foto('1-mesa-vazia');ok('mesa vazia já abre pronta para o nome',p.evaluate('document.activeElement.id')=='nome')
    p.click('#nova .vai-bt');ok('sem nome não começa',p.locator('.ficha').count()==0);fecha()
    poe(12,'Criança A','1 hora');p.clock.run_for(65300);ok('conta o tempo',p.inner_text('.ficha .tempo')=='1:05')
    p.click('.ficha >> text="Pausar"');p.clock.run_for(600000);ok('pausa segura o tempo',p.inner_text('.ficha .tempo')=='1:05')
    p.click('.ficha >> text="Continuar"');p.clock.run_for(10000);ok('continua de onde parou',p.inner_text('.ficha .tempo')=='1:15')
    fecha();poe(12,'Criança B','1 hora');ok('duas crianças na mesma mesa',p.locator('.ficha').count()==2);foto('2-mesa');fecha()
    poe(7,'<b>Zé</b>','30 min');ok('nome é só texto',p.inner_text('.ficha h3')=='<b>Zé</b>');p.click('.ficha >> text="Pausar"');fecha()
    mesa(24);p.fill('#nome','Criança C');ok('só 30 minutos ou 1 hora',p.locator('#tempos button').all_inner_texts()==['30 min','1 hora']);p.click('#tempos >> text="30 min"');p.click('#nova .vai-bt');fecha()
    ok('mesa em pausa fica amarela',p.locator('#salao button.pausa').count()==1)
    p.reload();p.wait_for_selector('#salao .vai');ok('fechar e abrir não perde nada',p.locator('#salao [aria-label*="Criança A"]').count()==1 and p.locator('#salao [aria-label*="Criança C"]').count()==1)
    p.clock.run_for(1801000);ok('avisa quando o tempo acaba',p.locator('#acabou').is_visible() and 'Criança C' in p.inner_text('#acabou'));foto('3-acabou')
    p.click('#acabouOk');p.clock.run_for(3000);ok('avisa uma vez só',not p.locator('#acabou').is_visible());ok('mesa fica vermelha',p.locator('#salao button.fim').count()==1);foto('4-mapa')
    mesa(24);foto('2b-fim');p.click('text="Mais 30 min"');ok('mais 30 min vira 1 hora',p.locator('.ficha.vai').count()==1 and 'de 1 hora' in p.inner_text('.ficha'))
    p.click('.ficha >> text="Corrigir"');foto('2c-corrige');p.fill('#corrNome','Criança D');p.select_option('#corrMesa','47');p.click('#formCorr .vai-bt');ok('corrige nome e mesa',p.inner_text('#mesaTit')=='Mesa 47' and p.inner_text('.ficha h3')=='Criança D')
    p.click('.ficha >> text="Encerrar"');ok('encerra',p.locator('.ficha').count()==0);p.click('#recadoBt');ok('desfaz',p.locator('.ficha.vai').count()==1)
    p.click('.ficha >> text="Encerrar"');fecha();p.click('#abaCriancas');ok('lista: 3 dentro, 1 saiu',p.locator('#ativas li').count()==3 and p.locator('#saidas li').count()==1);foto('5-lista')
    p.locator('#ativas li',has_text='Criança A').locator('button').last.click();ok('pausa pela lista','Continuar' in p.locator('#ativas li',has_text='Criança A').inner_text())
    p.clock.run_for(3700000);ok('passa de uma hora sem quebrar',p.locator('#acabou').is_visible());p.click('#acabouOk')
    JUNTAS='''()=>{const l=[...document.querySelectorAll('#salao button')].map(b=>[b.innerText.split('\\n')[0],b.querySelector('.bola').getBoundingClientRect(),b.querySelector('small')?.getBoundingClientRect()]),r=[];
      const bate=(a,b)=>a&&b&&a.left<b.right-1&&b.left<a.right-1&&a.top<b.bottom-1&&b.top<a.bottom-1;
      for(const [n,a,s] of l)for(const [m,b] of l)if(n!==m&&(bate(a,b)||bate(s,b)))r.push(n+' x '+m);return r}'''
    p.click('#abaMesas');p.evaluate('''()=>{const t=Date.now();localStorage.setItem('parquinho.v1',JSON.stringify({escolha:0,criancas:[...document.querySelectorAll('#salao .bola b')].map((b,i)=>({id:'x'+i,mesa:b.textContent,nome:['Valentina','Theo','Maria Eduarda'][i%3],inicio:t,soma:3500000,desde:i%4?t:0,limite:0,avisado:false,fim:0}))}))}''');p.reload();p.wait_for_selector('#salao .vai');foto('6-cheio')
    ok('nome embaixo de todas as mesas',p.evaluate("[...document.querySelectorAll('#salao button')].every(b=>b.querySelector('small').textContent&&b.querySelector('small').getBoundingClientRect().top>=b.querySelector('.bola').getBoundingClientRect().bottom)"))
    ok('nome comprido não corta',p.evaluate("[...document.querySelectorAll('#salao small span')].every(e=>e.scrollWidth<=e.clientWidth+1)"))
    for w in (320,390,768):
        p.set_viewport_size({'width':w,'height':800});ok('cabe em %d'%w,p.evaluate('document.documentElement.scrollWidth')<=w and p.evaluate('innerWidth')==w);j=p.evaluate(JUNTAS);ok('com tudo cheio nada encosta em %d %s'%(w,j),not j)
    p.set_viewport_size({'width':390,'height':844});p.evaluate('''()=>{const d=JSON.parse(localStorage.getItem('parquinho.v1'));d.criancas.push(...d.criancas.map((c,i)=>({...c,id:'y'+i,nome:['Ana','Guilherme','Davi'][i%3]})));d.criancas.push({...d.criancas[0],id:'z'});localStorage.setItem('parquinho.v1',JSON.stringify(d))}''');p.reload();p.wait_for_selector('#salao .dois');foto('7-duas')
    for w in (320,390,768):
        p.set_viewport_size({'width':w,'height':844});j=p.evaluate(JUNTAS);ok('duas crianças em cada mesa, nada encosta em %d %s'%(w,j),not j)
    p.clock.resume();p.wait_for_function('navigator.serviceWorker.controller');p.reload();c.set_offline(True);p.reload();ok('abre sem internet',p.locator('#salao h1').inner_text()=='Parquinho')
    ok('sem erros: '+str(erros),not erros);b.close()
print('\nTUDO OK' if not ruins else '\nFALHOU: '+', '.join(ruins));sys.exit(bool(ruins))
