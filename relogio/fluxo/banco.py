"""Faz o papel do segundo tablet e confere o banco de mentira. Uso: banco.py conta | outro | cheio AGORA | tem TEXTO | nao TEXTO | regras"""
import datetime,json,sys,urllib.error,urllib.request
E='tablet@example.com';S='senha-de-teste'
A='http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts:';R='projects/demo-relogio/databases/(default)/documents';F='http://127.0.0.1:8080/v1/'+R
def http(m,u,d=None,t=None):
    q=urllib.request.Request(u,method=m,data=None if d is None else json.dumps(d).encode(),headers={'Content-Type':'application/json',**({'Authorization':'Bearer '+t} if t else {})})
    try:return 200,json.load(urllib.request.urlopen(q,timeout=20))
    except urllib.error.HTTPError as e:return e.code,e.read().decode()[:300]
def token():return http('POST',A+'signInWithPassword?key=x',{'email':E,'password':S,'returnSecureToken':True})[1]['idToken']
def prato(i,c,t,hora=True):
    f={k:{'integerValue':str(v)} if isinstance(v,int) else {'stringValue':v} for k,v in c.items()}
    w={'update':{'name':R+'/pratos/'+i,'fields':f}}
    if hora:w['updateTransforms']=[{'fieldPath':'em','setToServerValue':'REQUEST_TIME'}]
    else:f['em']={'timestampValue':'2026-01-01T00:00:00Z'}
    return http('POST',F+':commit',{'writes':[w]},t)[0]
def tudo():return http('GET',F+'/pratos?pageSize=300',t='owner')[1].get('documents',[])
q=sys.argv[1]
if q=='conta':print(http('POST',A+'signUp?key=x',{'email':E,'password':S})[0])
elif q=='outro':
    h=datetime.datetime.now(datetime.timezone(datetime.timedelta(hours=-3))).strftime('%Y-%m-%dT%H:%M')
    assert prato('outro',{'mesa':'14','nome':'Moqueca de camarao p/2','hora':h,'base':60},token())==200
elif q=='cheio': # AGORA do tablet, em minutos desde 1970: pratos de várias mesas, fora de ordem
    n=datetime.datetime.fromtimestamp(int(sys.argv[2]),datetime.timezone(datetime.timedelta(hours=-3)))
    for m,p,a in [('1','Moqueca de peixe p/2',3),('2','Risoto de camarao',54),('3','Bobo de camarao p/2',20),('4','Peixada p/3',75),('5','Moqueca de polvo p/2',8),('6','Camarao a grega p/2',56),('8','Arroz de polvo p/2',63),('9','Paella p/2',35)]:
        assert prato('cheio'+m,{'mesa':m,'nome':p,'hora':(n-datetime.timedelta(minutes=a)).strftime('%Y-%m-%dT%H:%M'),'base':60},token())==200
elif q in('tem','nao'):
    s=json.dumps(tudo(),ensure_ascii=False);assert (sys.argv[2] in s)==(q=='tem'),s[:1500]
elif q=='campos':
    for d in tudo():assert set(d['fields'])<={'mesa','nome','hora','base','abertas','em'},d
    print(len(tudo()),'registros')
elif q=='regras':
    t=token();p={'mesa':'1','nome':'x','hora':'2026-01-01T10:00','base':60}
    assert prato('r',p,None)==403,'sem login'
    assert prato('r',{**p,'cliente':'Fulano'},t)==403,'campo a mais'
    assert prato('r',p,t,False)==403,'hora inventada'
    assert http('GET',F+'/pratos')[0]==403,'leitura sem login'
    assert http('DELETE',F+'/pratos/outro',t=t)[0]==403,'apagar prato novo'
    assert http('PATCH',F+'/config/equipe',{'fields':{}},t)[0]==403,'mexer no Em falta'
