"""只在隔离 GitHub runner 上做真实浏览器缩放和交互检查。"""
from pathlib import Path
from playwright.sync_api import sync_playwright
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
import hashlib, json, os, tempfile, threading, time, re, base64, io
from PIL import Image

QA=Path(__file__).resolve().parent
HTML=(QA/'QuietTide_G01_R4.html').read_bytes()
assert hashlib.sha256(HTML).hexdigest()=='2d7d3f0f0ca50a2bb3b23221cfade0b5d96640bfc8541ad80f956b03f924651c'
OUT=Path(os.environ.get('RUNNER_TEMP','/tmp'))/'quiet-tide-device-evidence'
OUT.mkdir(parents=True,exist_ok=True)
results=[]
def record(x):
    results.append(x)
    (OUT/'results.json').write_text(json.dumps(results,ensure_ascii=False,indent=2))
    print(json.dumps(x,ensure_ascii=False),flush=True)
class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path.split('?')[0]=='/':
            self.send_response(200);self.send_header('Content-Type','text/html; charset=utf-8');self.send_header('Content-Length',str(len(HTML)));self.end_headers();self.wfile.write(HTML)
        else:self.send_response(404);self.end_headers()
    def log_message(self,*args):pass

server=ThreadingHTTPServer(('127.0.0.1',0),Handler)
threading.Thread(target=server.serve_forever,daemon=True).start()
url=f'http://127.0.0.1:{server.server_port}/'
def local_only(c):
    c.route(re.compile(r'^https?://'),lambda r:r.continue_() if r.request.url.startswith(url) else r.abort())
def capture(page,name):page.screenshot(path=str(OUT/name),scale='css',animations='disabled')
try:
    with sync_playwright() as pw:
        with tempfile.TemporaryDirectory() as tmp:
            d=Path(tmp);ext=d/'extension';ext.mkdir()
            (ext/'manifest.json').write_text(json.dumps({'manifest_version':3,'name':'Quiet Tide isolated zoom check','version':'1.0','permissions':['tabs'],'background':{'service_worker':'zoom.js'}}))
            (ext/'zoom.js').write_text('chrome.runtime.onInstalled.addListener(()=>{});')
            c=pw.chromium.launch_persistent_context(str(d/'profile'),headless=False,channel='chromium',viewport=None,args=['--window-size=1440,1000',f'--disable-extensions-except={ext}',f'--load-extension={ext}'],ignore_default_args=['--disable-backgrounding-occluded-windows','--disable-renderer-backgrounding','--disable-background-timer-throttling'])
            try:
                local_only(c);p=c.pages[0] if c.pages else c.new_page();p.set_default_timeout(6000);p.goto(url)
                worker=c.service_workers[0] if c.service_workers else c.wait_for_event('serviceworker',timeout=10000)
                def zoom(z):
                    return worker.evaluate("""async({url,z})=>{const t=(await chrome.tabs.query({})).find(x=>x.url?.startsWith(url));if(!t)throw Error('QA tab missing');await chrome.tabs.setZoom(t.id,z);return await chrome.tabs.getZoom(t.id)}""",{'url':url,'z':z})
                allpages=[]
                for z in [1,2]:
                    got=zoom(z);p.wait_for_timeout(250);pages=[]
                    for route in ['home','search','library','player']:
                        p.evaluate('(r)=>location.hash=r',route);p.wait_for_timeout(120)
                        v=p.evaluate('''()=>({w:innerWidth,h:innerHeight,dpr:devicePixelRatio,scroll:document.documentElement.scrollWidth})''')
                        if route=='player':
                            p.locator('#player-toggle').scroll_into_view_if_needed()
                            assert p.locator('#player-toggle').is_visible()
                            p.locator('#close-player').scroll_into_view_if_needed()
                            assert p.locator('#close-player').is_visible()
                        pages.append({'route':route,**v,'overflow':v['scroll']>v['w']+1})
                    allpages.append({'requested':z,'actual':got,'pages':pages});capture(p,f'zoom-{z}.png')
                assert all(x['requested']==x['actual'] and all(not v['overflow'] for v in x['pages']) for x in allpages),allpages
                assert allpages[1]['pages'][0]['w'] < allpages[0]['pages'][0]['w']*.6,allpages
                record({'test':'browser_zoom_100_200','status':'PASS','measurements':allpages})
                zoom(1);p.evaluate("location.hash='home'");p.wait_for_timeout(150)
                p.locator('#hero-play').focus();p.keyboard.press('Enter');p.wait_for_function('!audio.paused&&audio.currentTime>0')
                p.locator('#more').focus();p.keyboard.press('Enter');assert p.locator('#settings').is_visible()
                p.keyboard.press('Escape');assert p.evaluate("document.activeElement.id==='more'")
                record({'test':'keyboard','status':'PASS'})
                p.locator('#query').fill('雨后');p.keyboard.press('Enter');p.locator('#rows [data-play]').first.wait_for()
                p.go_back(wait_until='commit');p.wait_for_timeout(120);home=p.locator('#home').is_visible()
                p.go_forward(wait_until='commit');p.wait_for_timeout(120);search=p.locator('#list').is_visible()
                record({'test':'browser_history','status':'PASS' if home and search else 'FAIL','home':home,'search':search})
                # Playwright crPage.js 初始化时默认开启焦点模拟，这会令后台页持续 visible。
                # 关闭测试框架的焦点模拟；不修改网页 visibility API，也不伪造事件。
                native_cdp=c.new_cdp_session(p)
                native_cdp.send('Emulation.setFocusEmulationEnabled',{'enabled':False})
                print(json.dumps({'focus_emulation':False,'scope':'test browser only'}),flush=True)
                # 后台页的 rAF 正是待停用资源，不能再用 Playwright 默认 rAF 轮询它。
                # 通过有界 wall-clock 轮询实际可见性，不覆写 document.hidden。
                def snapshot():
                    return p.evaluate("({hidden:document.hidden,visibility:document.visibilityState,cat:!!catDispose,signal:!!signalFrame,route,innerWidth,lite:lite.matches,paused:audio.paused,error:audio.error?.code||null,canvasHidden:document.querySelector('.cat-ripples canvas').hidden})")
                def wait_state(stage,expr):
                    print(json.dumps({'visibility_stage':stage,'before':snapshot()},ensure_ascii=False),flush=True)
                    try:p.wait_for_function(expr,polling=100,timeout=8000)
                    except Exception as e:raise RuntimeError(stage+': '+str(snapshot())+' '+str(e))
                    print(json.dumps({'visibility_stage':stage,'after':snapshot()},ensure_ascii=False),flush=True)
                p.evaluate("location.hash='home'");wait_state('home_ready','!document.hidden&&!!catDispose')
                # Use browser's own tabs API to guarantee two tabs in ONE window.
                first=worker.evaluate("""async url=>{const t=(await chrome.tabs.query({})).find(x=>x.url?.startsWith(url));if(!t)throw Error('QA tab missing');return {id:t.id,windowId:t.windowId}}""",url)
                other=worker.evaluate("""async w=>{const t=await chrome.tabs.create({windowId:w,url:'about:blank',active:true});return t.id}""",first['windowId'])
                def activate(tab):
                    active=worker.evaluate("""async({tab,w})=>{await chrome.tabs.update(tab,{active:true});return (await chrome.tabs.query({windowId:w})).map(t=>({id:t.id,active:t.active,windowId:t.windowId}))}""",{'tab':tab,'w':first['windowId']})
                    print(json.dumps({'active_tab':tab,'tabs':active},ensure_ascii=False),flush=True)
                    assert [t['id'] for t in active if t['active']]==[tab],active
                activate(other)
                wait_state('home_hidden','document.hidden&&!catDispose&&!signalFrame')
                assert p.evaluate("document.querySelector('.cat-ripples canvas').hidden")
                activate(first['id']);wait_state('home_restored','!document.hidden&&!!catDispose')
                p.locator('#hero-play').click();wait_state('audio_started','!audio.paused&&audio.currentTime>.1&&!audio.error')
                p.locator('#open-player').click();p.locator('#player-more').click();p.locator('#f5').check();p.keyboard.press('Escape')
                wait_state('signal_started','!!signalFrame')
                activate(other);wait_state('player_hidden','document.hidden&&!signalFrame&&!catDispose')
                assert not p.evaluate('audio.paused')
                activate(first['id']);wait_state('player_restored','!document.hidden&&!!signalFrame')
                p.locator('#player-toggle').click();wait_state('player_paused','audio.paused&&!signalFrame')
                worker.evaluate('async id=>await chrome.tabs.remove(id)',other)
                record({'test':'real_background_tab_visibility','status':'PASS','cat_stop':True,'signal_stop':True,'audio_preserved':True})
            except Exception as e:record({'test':'headful_zoom_or_keyboard','status':'FAIL','error':str(e)})
            finally:c.close()
        b=pw.chromium.launch()
        try:
            for d in [1,2,3]:
                c=b.new_context(viewport={'width':1440,'height':900},device_scale_factor=d,service_workers='block');local_only(c);p=c.new_page();p.goto(url);p.wait_for_timeout(100)
                actual=p.evaluate('devicePixelRatio');assert actual==d
                p.screenshot(path=str(OUT/f'grain-dpr-{d}.png'),clip={'x':700,'y':200,'width':200,'height':100},scale='device')
                raw=base64.b64decode(p.evaluate("document.documentElement.style.getPropertyValue('--grain').split(',')[1].split(')')[0]"));im=Image.open(io.BytesIO(raw)).convert('RGBA')
                alpha=im.getchannel('A').getextrema()
                assert im.size==(128,128) and alpha==(11,11) and len(raw)<=24576
                record({'test':'desktop_dpr','status':'PASS','requested':d,'actual':actual,'tile_bytes':len(raw),'alpha':alpha,'effective_opacity':11/255})
                c.close()
            c=b.new_context(viewport={'width':1440,'height':900},service_workers='block');local_only(c);p=c.new_page()
            p.add_init_script("""(()=>{window.audit={draws:0,overlaps:0,peak:0};let n=0;const r=requestAnimationFrame.bind(window);window.requestAnimationFrame=f=>r(t=>{n=0;f(t);audit.peak=Math.max(audit.peak,n)});const d=CanvasRenderingContext2D.prototype.drawImage;CanvasRenderingContext2D.prototype.drawImage=function(...a){if(this.canvas.parentElement?.classList.contains('cat-ripples')&&a.length===9){audit.draws++;n++;const [x,y,w,h]=a.slice(5);for(const e of document.querySelectorAll('.hero,.card,.track,.top,.nav,.dock:not([hidden]),.panel:not([hidden]),.heading>div,.section-head h2,.section-head a')){if(!e.getClientRects().length||getComputedStyle(e).visibility==='hidden')continue;const b=e.getBoundingClientRect();if(x+w>b.left&&x<b.right&&y+h>b.top&&y<b.bottom){audit.overlaps++;break}}}return d.apply(this,a)}})()""")
            p.goto(url)
            for mode,step,pause in [('fast',50,8),('slow',12,35)]:
                p.evaluate("Object.assign(audit,{draws:0,overlaps:0,peak:0})")
                for x in range(255,1380,step):p.mouse.move(x,402);p.wait_for_timeout(pause)
                p.wait_for_timeout(2050)
                m=p.evaluate("""()=>({...audit,idle:document.querySelector('.cat-ripples canvas').hidden,pixels:document.querySelector('.cat-ripples canvas').width*document.querySelector('.cat-ripples canvas').height})""")
                ok=m['draws']>0 and m['overlaps']==0 and m['peak']<=40 and m['pixels']<=1500000 and m['idle']
                record({'test':'pointer_'+mode,'status':'PASS' if ok else 'FAIL',**m})
            c.close()
        finally:b.close()
finally:server.shutdown();server.server_close()
assert not any(x['status']=='FAIL' for x in results),results
