"""不使用 Playwright 页面控制层。启动真实 Chrome，由浏览器 CDP 直接切换同窗口标签。
不设置焦点/页面可见性模拟，不修改原型，不产生生产流量。
"""
import json,hashlib,os,tempfile,time,subprocess,threading,urllib.request
from pathlib import Path
from http.server import ThreadingHTTPServer,BaseHTTPRequestHandler
from playwright.sync_api import sync_playwright
import websocket
Q=Path(__file__).resolve().parent
H=(Q/'QuietTide_G01_R4.html').read_bytes()
assert hashlib.sha256(H).hexdigest()=='2d7d3f0f0ca50a2bb3b23221cfade0b5d96640bfc8541ad80f956b03f924651c'
OUT=Path(os.environ.get('RUNNER_TEMP','/tmp'))/'quiet-tide-native-evidence'
OUT.mkdir(parents=True,exist_ok=True)
rows=[]
def log(x):
    print(json.dumps(x,ensure_ascii=False),flush=True)
    rows.append(x);(OUT/'results.json').write_text(json.dumps(rows,ensure_ascii=False,indent=2))
class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path=='/':
            self.send_response(200);self.send_header('Content-Type','text/html; charset=utf-8');self.send_header('Content-Length',str(len(H)));self.end_headers();self.wfile.write(H)
        else:self.send_response(404);self.end_headers()
    def log_message(self,*args):pass
server=ThreadingHTTPServer(('127.0.0.1',0),Handler)
threading.Thread(target=server.serve_forever,daemon=True).start()
url=f'http://127.0.0.1:{server.server_port}/'
with sync_playwright() as p: executable=p.chromium.executable_path
# sync_playwright is used ONLY to locate the installed browser executable. It never connects to the browser below.
class CDP:
    def __init__(self,ws):
        self.ws=websocket.create_connection(ws,timeout=8,suppress_origin=True);self.seq=0;self.events=[]
    def call(self,method,params=None,session=None):
        self.seq+=1;i=self.seq;data={'id':i,'method':method,'params':params or {}}
        if session:data['sessionId']=session
        self.ws.send(json.dumps(data))
        while True:
            m=json.loads(self.ws.recv())
            if m.get('id')==i:
                if 'error' in m:raise RuntimeError(str(m['error']))
                return m.get('result',{})
            if 'method'in m:self.events.append(m)
    def evaluate(self,expression,session):
        r=self.call('Runtime.evaluate',{'expression':expression,'returnByValue':True,'awaitPromise':True},session)
        if 'exceptionDetails'in r:raise RuntimeError(str(r['exceptionDetails']))
        return r['result'].get('value')
try:
    with tempfile.TemporaryDirectory() as tmp:
        profile=Path(tmp)/'chrome'
        proc=subprocess.Popen([executable,'--user-data-dir='+str(profile),'--remote-debugging-port=0','--no-first-run','--no-default-browser-check','--no-sandbox','--disable-dev-shm-usage','--disable-background-networking','--window-size=1440,1000','about:blank'],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
        try:
            for _ in range(100):
                if (profile/'DevToolsActivePort').exists():break
                if proc.poll() is not None:raise RuntimeError('Chrome exited')
                time.sleep(.1)
            port=(profile/'DevToolsActivePort').read_text().splitlines()[0]
            version=json.load(urllib.request.urlopen(f'http://127.0.0.1:{port}/json/version',timeout=5))
            log({'browser':version.get('Browser'),'protocol':version.get('Protocol-Version'),'focus_emulation':'never enabled'})
            c=CDP(version['webSocketDebuggerUrl'])
            targets=c.call('Target.getTargets')['targetInfos']
            first=next(t['targetId'] for t in targets if t['type']=='page')
            sid=c.call('Target.attachToTarget',{'targetId':first,'flatten':True})['sessionId']
            c.call('Page.enable',session=sid);c.call('Runtime.enable',session=sid)
            c.call('Page.navigate',{'url':url},sid);c.call('Target.activateTarget',{'targetId':first})
            def snap():
                return c.evaluate("""(()=>({hidden:document.hidden,visibility:document.visibilityState,cat:!!catDispose,signal:!!signalFrame,route,innerWidth,lite:lite.matches,paused:audio.paused,time:audio.currentTime,error:audio.error?.code||null,audio:document.querySelectorAll('audio').length,canvasHidden:document.querySelector('.cat-ripples canvas').hidden}))()""",sid)
            def wait(stage,expr):
                deadline=time.monotonic()+8
                while time.monotonic()<deadline:
                    try:
                        if c.evaluate(expr,sid):
                            log({'stage':stage,'status':'PASS',**snap()});return
                    except RuntimeError:pass
                    time.sleep(.1)
                try:x=snap()
                except Exception as e:x={'error':str(e)}
                log({'stage':stage,'status':'FAIL','snapshot':x});raise RuntimeError(stage+' '+str(x))
            def click(selector):
                r=c.evaluate("""(()=>{let e=document.querySelector(%s);e.scrollIntoView({block:'center'});let r=e.getBoundingClientRect();return {x:r.x+r.width/2,y:r.y+r.height/2}})()"""%json.dumps(selector),sid)
                for typ in ('mouseMoved','mousePressed','mouseReleased'):
                    params={'type':typ,'x':r['x'],'y':r['y']}
                    if typ!='mouseMoved':params.update(button='left',clickCount=1)
                    c.call('Input.dispatchMouseEvent',params,sid)
            wait('home_ready',"typeof catDispose!=='undefined'&&!document.hidden&&!!catDispose")
            click('#hero-play');wait('playing','!audio.paused&&audio.currentTime>.1&&!audio.error')
            # Make a real pointer sweep before hiding.
            for x in range(260,1320,50):c.call('Input.dispatchMouseEvent',{'type':'mouseMoved','x':x,'y':402},sid);time.sleep(.025)
            other=c.call('Target.createTarget',{'url':'about:blank','newWindow':False,'background':False})['targetId']
            w1=c.call('Browser.getWindowForTarget',{'targetId':first})['windowId']
            w2=c.call('Browser.getWindowForTarget',{'targetId':other})['windowId']
            log({'same_window':w1==w2,'window_ids':[w1,w2]})
            assert w1==w2
            c.call('Target.activateTarget',{'targetId':other})
            wait('home_hidden','document.hidden&&!catDispose&&!signalFrame&&document.querySelector(".cat-ripples canvas").hidden&&!audio.paused')
            t0=snap()['time'];time.sleep(.5);assert snap()['time']>t0
            c.call('Target.activateTarget',{'targetId':first})
            wait('home_restored','!document.hidden&&!!catDispose')
            click('#open-player');wait('player_ready',"route==='player'&&!catDispose")
            click('#player-more');click('#f5')
            c.call('Input.dispatchKeyEvent',{'type':'keyDown','key':'Escape','code':'Escape','windowsVirtualKeyCode':27},sid)
            c.call('Input.dispatchKeyEvent',{'type':'keyUp','key':'Escape','code':'Escape','windowsVirtualKeyCode':27},sid)
            wait('signal_started','!!signalFrame&&!audio.paused')
            c.call('Target.activateTarget',{'targetId':other})
            wait('player_hidden','document.hidden&&!signalFrame&&!catDispose&&!audio.paused')
            t0=snap()['time'];time.sleep(.5);assert snap()['time']>t0
            c.call('Target.activateTarget',{'targetId':first})
            wait('player_restored','!document.hidden&&!!signalFrame')
            click('#player-toggle');wait('player_paused','audio.paused&&!signalFrame')
            log({'test':'native_background_visibility','status':'PASS','audio_preserved':True,'prototype_modified':False})
            c.call('Browser.close')
        finally:
            if proc.poll() is None:
                proc.terminate()
                try:proc.wait(timeout=4)
                except subprocess.TimeoutExpired:proc.kill();proc.wait(timeout=4)
finally:server.shutdown();server.server_close()
