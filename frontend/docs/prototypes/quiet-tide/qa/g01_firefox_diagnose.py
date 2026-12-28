"""区分 WAV 编码、浏览器媒体后端与测试网络拦截器，保留实际错误码。"""
import json, math, io, wave, struct, threading, hashlib, re
from pathlib import Path
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
from playwright.sync_api import sync_playwright
Q=Path(__file__).resolve().parent
H={v:(Q/f'QuietTide_G01_{v}.html').read_bytes() for v in ('R2','R4')}
def wav(rate):
    buf=io.BytesIO()
    with wave.open(buf,'wb') as w:
        w.setnchannels(1);w.setsampwidth(2);w.setframerate(rate)
        w.writeframes(b''.join(struct.pack('<h',int(1400*math.sin(n*440*math.tau/rate))) for n in range(rate*24)))
    return buf.getvalue()
A={r:wav(r) for r in (8000,12000,16000,22050,44100,48000)}
class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path.startswith('/R'):
            v=self.path[1:3];b=H[v];typ='text/html; charset=utf-8'
        elif self.path.startswith('/tone-'):
            b=A[int(self.path.split('-')[1].split('.')[0])];typ='audio/wav'
        else:self.send_response(404);self.end_headers();return
        rng=self.headers.get('Range','');m=re.fullmatch(r'bytes=(\d+)-(\d*)',rng)
        if m:
            start=int(m[1]);end=min(int(m[2]) if m[2] else len(b)-1,len(b)-1)
            if start>=len(b) or end<start:self.send_response(416);self.end_headers();return
            self.send_response(206);self.send_header('Content-Range',f'bytes {start}-{end}/{len(b)}');b=b[start:end+1]
        else:self.send_response(200)
        self.send_header('Content-Type',typ);self.send_header('Content-Length',str(len(b)));self.send_header('Accept-Ranges','bytes');self.end_headers();self.wfile.write(b)
    def log_message(self,*a):pass
server=ThreadingHTTPServer(('127.0.0.1',0),Handler);threading.Thread(target=server.serve_forever,daemon=True).start()
url=f'http://127.0.0.1:{server.server_port}'
hook="""(()=>{window.__events=[];for(const name of ['loadstart','loadedmetadata','canplay','playing','waiting','stalled','error','pause','abort','ended'])document.addEventListener(name,e=>{let a=e.target;if(a instanceof HTMLMediaElement)__events.push({event:name,time:a.currentTime,code:a.error?.code,message:a.error?.message,ready:a.readyState})},true)})()"""
snap="""()=>{const a=document.querySelector('audio');return {paused:a.paused,time:a.currentTime,ready:a.readyState,duration:a.duration,error:a.error?{code:a.error.code,message:a.error.message}:null,events:__events.slice(-15),src:a.currentSrc.slice(0,80)}}"""
def emit(x):print(json.dumps(x,ensure_ascii=False),flush=True)
def test(b,source,version='R4',mode='http'):
    c=b.new_context(service_workers='block')
    # 仅拦截真实网络请求；本地 Blob/data 不拦截。
    c.route(re.compile(r'^https?://'),lambda r:r.continue_() if r.request.url.startswith(url+'/') else r.abort())
    c.add_init_script(hook);p=c.new_page();p.set_default_timeout(5000)
    p.goto(url+'/'+version if mode=='http' else (Q/f'QuietTide_G01_{version}.html').resolve().as_uri())
    if source!='original':
        p.evaluate("""async({source,rate})=>{
            const a=document.querySelector('audio'),r=await fetch('/tone-'+rate+'.wav'),blob=await r.blob();let src='/tone-'+rate+'.wav';
            if(source==='blob')src=URL.createObjectURL(blob);
            if(source==='data')src=await new Promise((res,rej)=>{let fr=new FileReader();fr.onload=()=>res(fr.result);fr.onerror=rej;fr.readAsDataURL(blob)});
            document.getElementById('hero-play').onclick=()=>{a.src=src;a.play().catch(()=>{})}
        }""",{'source':source.split(':')[0],'rate':int(source.split(':')[1])})
    p.locator('#hero-play').click()
    p.wait_for_timeout(700)
    emit({'source':source,'version':version,'mode':mode,'state':p.evaluate(snap)})
    c.close()
try:
    with sync_playwright() as p:
        b=p.firefox.launch()
        emit({'browser':b.version})
        for version in ('R2','R4'):
            for mode in ('http','offline'):test(b,'original',version,mode)
        for rate in (8000,12000,16000,22050,44100,48000):
            for source in ('http','blob','data'):test(b,f'{source}:{rate}')
        b.close()
finally:server.shutdown();server.server_close()
