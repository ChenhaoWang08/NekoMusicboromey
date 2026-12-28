"""只在隔离 GitHub runner 上做真实浏览器缩放和交互检查。"""
from pathlib import Path
from playwright.sync_api import sync_playwright
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
import hashlib, json, os, tempfile, threading, time

QA=Path(__file__).resolve().parent
HTML=(QA/'QuietTide_G01_R2.html').read_bytes()
assert hashlib.sha256(HTML).hexdigest()=='0ba02f6668752c1c4a6f71debfa6df8390dd640b857b6fdb4dab9587958384a7'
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
    c.route('**/*',lambda r:r.continue_() if r.request.url.startswith(url) else r.abort())
def capture(page,name):page.screenshot(path=str(OUT/name),scale='css',animations='disabled')
try:
    with sync_playwright() as pw:
        with tempfile.TemporaryDirectory() as tmp:
            d=Path(tmp);ext=d/'extension';ext.mkdir()
            (ext/'manifest.json').write_text(json.dumps({'manifest_version':3,'name':'Quiet Tide isolated zoom check','version':'1.0','permissions':['tabs'],'background':{'service_worker':'zoom.js'}}))
            (ext/'zoom.js').write_text('chrome.runtime.onInstalled.addListener(()=>{});')
            c=pw.chromium.launch_persistent_context(str(d/'profile'),headless=False,channel='chromium',viewport=None,args=['--window-size=1440,1000',f'--disable-extensions-except={ext}',f'--load-extension={ext}'])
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
            except Exception as e:record({'test':'headful_zoom_or_keyboard','status':'FAIL','error':str(e)})
            finally:c.close()
        b=pw.chromium.launch()
        try:
            for d in [1,2,3]:
                c=b.new_context(viewport={'width':1440,'height':900},device_scale_factor=d,service_workers='block');local_only(c);p=c.new_page();p.goto(url);p.wait_for_timeout(100)
                actual=p.evaluate('devicePixelRatio');assert actual==d
                p.screenshot(path=str(OUT/f'grain-dpr-{d}.png'),clip={'x':700,'y':200,'width':200,'height':100},scale='device')
                record({'test':'desktop_dpr','status':'PASS_MEASUREMENT_ONLY','requested':d,'actual':actual,'grainOpacity':p.locator('.hero').evaluate("(e)=>getComputedStyle(e,'::after').opacity")})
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
