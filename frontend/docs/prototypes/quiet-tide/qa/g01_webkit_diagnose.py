"""G01：对真实 WebKit 媒体失败进行分阶段诊断。仅使用本机测试服务器。"""
import json, math, io, wave, struct, threading, hashlib
from pathlib import Path
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
from playwright.sync_api import sync_playwright
HTML=Path(__file__).with_name('QuietTide_G01_R2.html').read_bytes()
assert hashlib.sha256(HTML).hexdigest()=='0ba02f6668752c1c4a6f71debfa6df8390dd640b857b6fdb4dab9587958384a7'
def wav(rate):
    buf=io.BytesIO()
    with wave.open(buf,'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(rate)
        w.writeframes(b''.join(struct.pack('<h',int(1200*math.sin(n*440*math.tau/rate))) for n in range(rate*3)))
    return buf.getvalue()
A={12000:wav(12000),44100:wav(44100)}
class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path=='/':
            self.send_response(200);self.send_header('Content-Type','text/html; charset=utf-8');self.send_header('Content-Length',str(len(HTML)));self.end_headers();self.wfile.write(HTML)
        elif self.path.startswith('/tone-'):
            b=A[int(self.path.split('-')[1].split('.')[0])]
            self.send_response(200);self.send_header('Content-Type','audio/wav');self.send_header('Content-Length',str(len(b)));self.end_headers();self.wfile.write(b)
        else:self.send_response(404);self.end_headers()
    def log_message(self,*a):pass
server=ThreadingHTTPServer(('127.0.0.1',0),Handler)
threading.Thread(target=server.serve_forever,daemon=True).start()
url=f'http://127.0.0.1:{server.server_port}/'
fake='https://music.nekocore.cn/__qa__/prototype'
hook="""(() => {
window.__media=[];let orig=HTMLMediaElement.prototype.play;
HTMLMediaElement.prototype.play=function(){let a=this;try{let p=orig.call(a);p.then(()=>__media.push({event:'play resolved'}),e=>__media.push({event:'play rejected',name:e.name,message:e.message}));return p}catch(e){__media.push({event:'play threw',name:e.name,message:e.message});throw e}};
for(let name of ['loadstart','loadedmetadata','canplay','playing','waiting','stalled','error','pause','abort','ended']){
document.addEventListener(name,e=>{let a=e.target;if(a instanceof HTMLMediaElement)__media.push({event:name,time:a.currentTime,ready:a.readyState,network:a.networkState,code:a.error?.code,message:a.error?.message})},true)
}
})()"""
snapshot="""()=>{let a=document.querySelector('audio');return {paused:a.paused,time:a.currentTime,ready:a.readyState,network:a.networkState,error:a.error?{code:a.error.code,message:a.error.message}:null,src:a.currentSrc.slice(0,160),wav:a.canPlayType('audio/wav'),events:__media.slice(-30)}}"""
def emit(x):print(json.dumps(x,ensure_ascii=False),flush=True)
def test(b,source,transport):
    c=b.new_context(service_workers='block')
    def route(r):
        if transport=='http' and r.request.url.startswith(url):r.continue_()
        elif transport=='route' and r.request.url==fake:r.fulfill(status=200,body=HTML,content_type='text/html; charset=utf-8')
        else:r.abort()
    c.route('**/*',route)
    c.add_init_script(hook)
    p=c.new_page();p.on('pageerror',lambda e:emit({'pageerror':str(e)}))
    p.goto(url if transport=='http' else fake);p.set_default_timeout(5000)
    try:
        if source=='original':
            p.locator('#hero-play').click()
        else:
            p.evaluate("""async({source,rate})=>{
            const a=document.querySelector('audio');
            const resp=await fetch('/tone-'+rate+'.wav');const blob=await resp.blob();
            let src='/tone-'+rate+'.wav';
            if(source==='blob')src=URL.createObjectURL(blob);
            if(source==='data')src=await new Promise((res,rej)=>{const r=new FileReader();r.onload=()=>res(r.result);r.onerror=rej;r.readAsDataURL(blob)});
            document.getElementById('hero-play').onclick=()=>{a.src=src;a.play().catch(()=>{})};
            }""",{'source':source.split(':')[0],'rate':int(source.split(':')[1])})
            p.locator('#hero-play').click()
        p.wait_for_function('!document.querySelector("audio").paused&&document.querySelector("audio").currentTime>0.1',timeout=5000)
        emit({'source':source,'transport':transport,'stage':'initial','status':'PASS','state':p.evaluate(snapshot)})
        if source=='original':
            p.locator('#open-player').click();p.locator('#close-player').click()
            p.locator('#query').fill('雨后');p.locator('#query').press('Enter');p.locator('#rows [data-play]').first.click()
            p.wait_for_function("activeList.join()==='1' && !audio.paused && audio.currentTime>0.1",timeout=5000)
            emit({'source':source,'transport':transport,'stage':'search','status':'PASS','state':p.evaluate(snapshot)})
    except Exception as e:emit({'source':source,'transport':transport,'status':'FAIL','exception':str(e),'state':p.evaluate(snapshot)})
    finally:c.close()
try:
    with sync_playwright() as p:
        b=p.webkit.launch()
        emit({'browser':b.version})
        test(b,'original','route');test(b,'original','http')
        for rate in (12000,44100):
            for source in ('http','blob','data'):test(b,f'{source}:{rate}','http')
        b.close()
finally:server.shutdown();server.server_close()
