"""G01 专用隔离 QA：不读取生产数据，不进行任何网络请求。
固定 R4 HTML 与现有 Vite 构建；记录失败，不将模拟视为真实账号验收。
"""
import base64, hashlib, json, math, mimetypes, os, re, statistics, sys, time, subprocess, array
from pathlib import Path
from urllib.parse import urlparse
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parents[5]
QA = Path(__file__).resolve().parent
HTML = QA / 'QuietTide_G01_R4.html'
SITE = ROOT / 'backend/src/main/resources/site'
OUT = Path(os.environ.get('RUNNER_TEMP', '/tmp')) / 'quiet-tide-g01-evidence'
OUT.mkdir(parents=True, exist_ok=True)
assert hashlib.sha256(HTML.read_bytes()).hexdigest() == '2d7d3f0f0ca50a2bb3b23221cfade0b5d96640bfc8541ad80f956b03f924651c'
ORIGIN = 'https://music.nekocore.cn'
PROTOTYPE = ORIGIN + '/__qa__/prototype'
records = []
def record(item):
    records.append(item)
    (OUT / 'results.json').write_text(json.dumps(records, ensure_ascii=False, indent=2))
    print(json.dumps(item,ensure_ascii=False), flush=True)

def audit(p):
    p.add_init_script("""(() => {
      const a=window.__qt={raf:[],longs:[],lcp:[],draws:0,peak:0,shifts:[]};let drawn=0;
      const raf=requestAnimationFrame.bind(window);
      window.requestAnimationFrame=f=>raf(now=>{const t=performance.now();drawn=0;try{f(now)}finally{a.raf.push({ms:performance.now()-t,draws:drawn});a.peak=Math.max(a.peak,drawn)}});
      const draw=CanvasRenderingContext2D.prototype.drawImage;
      CanvasRenderingContext2D.prototype.drawImage=function(...args){if(this.canvas.parentElement?.classList.contains('cat-ripples')){drawn++;a.draws++}return draw.apply(this,args)};
      for(const [type,key] of [['longtask','longs'],['largest-contentful-paint','lcp'],['layout-shift','shifts']]){
        try{new PerformanceObserver(l=>l.getEntries().forEach(e=>a[key].push({start:e.startTime,duration:e.duration,value:e.value,hadRecentInput:e.hadRecentInput}))).observe({type,buffered:true})}catch{}
      }
    })()""")

def proto_context(browser, viewport=None, **kw):
    c=browser.new_context(viewport=viewport or {'width':1440,'height':900},service_workers='block', **kw)
    blocked=[]
    def handle(route):
        if route.request.url.split('#')[0] == PROTOTYPE:
            route.fulfill(status=200,content_type='text/html; charset=utf-8',body=HTML.read_bytes())
        else:
            blocked.append(route.request.url)
            route.abort()
    c.route(re.compile(r'^https?://'),handle)
    return c,blocked

def fixture(browser):
    c,blocked=proto_context(browser)
    p=c.new_page();p.goto(PROTOTYPE,wait_until='load')
    arr=p.evaluate("""async()=>{const out=[];for(let i=0;i<songs.length;i++){const bytes=new Uint8Array(await(await fetch(wave(i))).arrayBuffer());let b='';for(let n=0;n<bytes.length;n+=8192)b+=String.fromCharCode(...bytes.subarray(n,n+8192));out.push({song:songs[i],cover:art(i),wav:btoa(b)})}return out}""")
    c.close()
    tracks=[{'id':101+i,'title':x['song'][0],'artist':x['song'][1],'album':'Quiet Tide QA','duration':24,'playable':True,'coverPath':f'/api/music/cover/{101+i}','lyrics':'[00:00.00]微风越过沉静的水面\n[00:08.00]让旋律慢慢流淌\n[00:16.00]夜色在此刻轻轻回响','lrc':True,'maxQuality':'standard','favoriteCount':0} for i,x in enumerate(arr)]
    return tracks,{101+i:x['cover'] for i,x in enumerate(arr)},{101+i:base64.b64decode(x['wav']) for i,x in enumerate(arr)}

def base_context(browser, data):
    tracks, covers, waves=data; blocked=[]; unknown=[]
    c=browser.new_context(viewport={'width':1440,'height':900},device_scale_factor=1,service_workers='block')
    playlist={'id':501,'name':'Quiet Tide QA','description':'原创测试曲库','musicCount':6,'userId':1,'firstMusicCover':'/api/music/cover/101','coverUrls':['/api/music/cover/101']}
    def handle(route):
        u=urlparse(route.request.url);path=u.path
        if u.scheme!='https' or u.netloc!='music.nekocore.cn':
            blocked.append(route.request.url);route.abort();return
        def body(data,status=200):route.fulfill(status=status,json=data)
        if path in ('/api/music/ranking','/api/music/latest'):
            return body({'success':True,'data':tracks})
        if path=='/api/playlists/recommended':
            return body({'success':True,'data':[playlist],'personalized':False})
        if path=='/api/user/sso/shared-session' or path=='/api/user/info':
            return body({'success':False,'message':'QA guest'},401)
        if path=='/api/user/avatar/default':return route.fulfill(status=200,content_type='image/svg+xml',body=covers[101])
        if path.startswith('/api/music/cover/'):
            i=int(path.rsplit('/',1)[-1]);return route.fulfill(status=200,content_type='image/svg+xml',body=covers.get(i,covers[101]))
        if path.startswith('/api/music/info/'):
            i=int(path.rsplit('/',1)[-1]);return body({'success':True,'data':next(t for t in tracks if t['id']==i)})
        if path.startswith('/api/music/file/'):
            i=int(path.rsplit('/',1)[-1]);return body({'success':True,'data':{'url':f'/media/music/qa-{i}.wav'}})
        if path.startswith('/media/music/qa-'):
            i=int(path.split('qa-')[-1].split('.')[0]);buf=waves[i];headers=route.request.headers
            m=re.fullmatch(r'bytes=(\d+)-(\d*)',headers.get('range',''))
            if m:
                start=int(m[1]);end=min(int(m[2]) if m[2] else len(buf)-1,len(buf)-1)
                if start>=len(buf) or end<start:return route.fulfill(status=416,headers={'Content-Range':f'bytes */{len(buf)}'})
                return route.fulfill(status=206,headers={'Content-Type':'audio/wav','Accept-Ranges':'bytes','Content-Range':f'bytes {start}-{end}/{len(buf)}'},body=buf[start:end+1])
            return route.fulfill(status=200,headers={'Content-Type':'audio/wav','Accept-Ranges':'bytes'},body=buf)
        if path in ('/api/music/search','/api/playlists/search'):
            q=route.request.post_data_json or {};results=([t for t in tracks if q.get('query','') in t['title'] or q.get('query','') in t['artist']] if path=='/api/music/search' and q.get('view') in ('tracks','suggest','more') else [])
            return body({'success':True,'results':results,'next':None})
        if path=='/api/playlist/501':return body({'success':True,'playlist':playlist})
        if path=='/api/user/playlist/music/501':return body({'success':True,'musicList':tracks,'total':6})
        if path=='/api/comments':return body({'success':True,'data':{'comments':[],'total':0},'comments':[],'total':0})
        if path.startswith('/api/') or path.startswith('/loser/'):
            unknown.append(path);return body({'success':False,'message':'QA fixture not implemented'},404)
        if path=='/version':return route.fulfill(status=200,content_type='text/plain',body='QA')
        target=(SITE/path.lstrip('/')).resolve()
        if target.is_relative_to(SITE.resolve()) and target.is_file():
            return route.fulfill(path=str(target),content_type=mimetypes.guess_type(str(target))[0] or 'application/octet-stream')
        if route.request.resource_type=='document':return route.fulfill(path=str(SITE/'index.html'),content_type='text/html; charset=utf-8')
        unknown.append(path);return route.fulfill(status=404,body='QA fixture not implemented')
    c.route(re.compile(r'^https?://'),handle)
    return c,blocked,unknown

def smoke(name,browser,offline=False):
    if offline:
        c=browser.new_context(viewport={'width':1440,'height':900},service_workers='block');blocked=[]
        def deny(route):
            blocked.append(route.request.url);route.abort()
        c.route(re.compile(r'^https?://'),deny)
        url=HTML.resolve().as_uri()
    else:
        c,blocked=proto_context(browser);url=PROTOTYPE
    p=c.new_page();errors=[];p.on('pageerror',lambda e:errors.append(str(e)))
    p.set_default_timeout(8000)
    p.add_init_script("""(()=>{window.__media=[];let o=HTMLMediaElement.prototype.play;HTMLMediaElement.prototype.play=function(){let r=o.call(this);r.then(()=>__media.push('play resolved'),e=>__media.push(e.name+': '+e.message));return r};})()""")
    stage='load'
    try:
        p.goto(url,wait_until='load')
        assert not p.locator('.dock').is_visible()
        stage='initial_play'
        p.locator('#hero-play').click();p.wait_for_function("!audio.paused && audio.currentTime>.1 && audio.readyState>=2 && !audio.error")
        if name=='firefox':
            # 捕获虚拟扬声器 monitor 的实际 PCM，验证媒体输出；不静音或跳过 MediaError。
            capture=subprocess.Popen(['parec','--device=quiet_tide_qa.monitor','--format=s16le','--rate=48000','--channels=2','--raw'],stdout=subprocess.PIPE,stderr=subprocess.PIPE)
            try:
                p.wait_for_timeout(1400)
            finally:
                capture.terminate();pcm,stderr=capture.communicate(timeout=5)
            samples=array.array('h');samples.frombytes(pcm[:len(pcm)//2*2])
            rms=math.sqrt(sum(v*v for v in samples)/len(samples)) if samples else 0
            record({'type':'virtual_audio_output','browser':name,'offline':offline,'samples':len(samples),'rms':rms,'status':'PASS' if len(samples)>1000 and rms>1 else 'FAIL'})
            assert len(samples)>1000 and rms>1,('no real PCM output',len(samples),rms,stderr.decode(errors='replace'))
        p.evaluate("window.__audioRef=audio")
        stage='search_queue'
        p.locator('#open-player').click();p.locator('#close-player').click()
        p.locator('#query').fill('雨后');p.locator('#query').press('Enter')
        p.locator('#rows [data-play]').first.click();p.wait_for_function("activeList.join()==='1' && current===1 && !audio.paused && audio.currentTime>.1 && !audio.error")
        p.locator('#show-queue').click();p.keyboard.press('Escape')
        assert p.evaluate("document.activeElement.id==='show-queue'")
        stage='rapid_switch'
        p.evaluate("location.hash='home'");p.locator('#hero-play').click()
        p.locator('#open-player').click()
        p.locator('#player-next').click();p.locator('#player-next').click()
        p.wait_for_function("current===2&&albumIndex===2&&!audio.paused&&audio.currentTime>.1&&!audio.error")
        p.wait_for_timeout(1100)
        assert p.locator('#large-title').inner_text()=='夜航'
        assert p.evaluate("document.querySelectorAll('.album-wash.active').length===1")
        stage='layout'
        widths=[320,390,560,768,900,1024,1200,1440,1920,2560]
        for w in widths:
            p.set_viewport_size({'width':w,'height':844 if w<=560 else 900})
            for section in ('home','search','library','player'):
                p.evaluate('(r)=>location.hash=r',section);p.wait_for_timeout(70)
                assert p.evaluate("document.documentElement.scrollWidth<=innerWidth+1"),(name,w,section)
        stage='audio_lifecycle'
        p.set_viewport_size({'width':1440,'height':900});p.evaluate("location.hash='home'");p.locator('#hero-play').click()
        p.wait_for_function("current===0&&!audio.paused&&!audio.error&&audio.currentTime>.1")
        start=p.evaluate("audio.currentTime")
        for _ in range(20):
            for section in ('library','player','home'):
                p.evaluate('(r)=>location.hash=r',section);p.wait_for_timeout(55)
        assert p.evaluate("audio===window.__audioRef && document.querySelectorAll('audio').length===1 && !audio.paused && !audio.error")
        assert p.evaluate("audio.currentTime")>start
        assert not errors,errors
        assert not blocked,blocked
        p.screenshot(path=str(OUT/f'prototype-{name}-{offline}.png'),scale='css')
        record({'type':'cross_browser_smoke','browser':name,'version':browser.version,'offline':offline,'status':'PASS','page_errors':errors,'blocked_requests':blocked,'layout_combinations':40,'route_transitions':60,'audio_count':1,'media':p.evaluate("({ready:audio.readyState,time:audio.currentTime,error:audio.error?.code||null,transport:mediaTransport,events:__media.slice(-12)})")})
    except Exception as e:
        state=None
        try:state=p.evaluate("({current,paused:audio.paused,ready:audio.readyState,time:audio.currentTime,error:audio.error?.code,transport:mediaTransport,events:__media.slice(-12)})")
        except:pass
        record({'type':'cross_browser_smoke','browser':name,'offline':offline,'stage':stage,'status':'FAIL','error':str(e),'media':state,'page_errors':errors})
    finally:c.close()


def pct(a,q):return sorted(a)[max(0,math.ceil(len(a)*q)-1)] if a else None
def bench(browser,mode,iteration,data):
    old=mode=='baseline'
    if old:c,blocked,unknown=base_context(browser,data)
    else:c,blocked=proto_context(browser,device_scale_factor=1);unknown=[]
    p=c.new_page();p.set_default_timeout(6500);errors=[];p.on('pageerror',lambda e:errors.append(str(e)));audit(p)
    start=time.monotonic()
    p.goto(ORIGIN+'/' if old else PROTOTYPE,wait_until='load')
    play=p.locator('.feature-panel__art' if old else '#hero-play')
    play.wait_for(state='visible')
    if not old:p.evaluate("""mode=>{for(let i=1;i<=6;i++)document.getElementById('f'+i).checked=mode==='static'?[1,2,4].includes(i):i!==5;syncEffects()}""",mode)
    ready_ms=1000*(time.monotonic()-start)
    play.click()
    p.wait_for_function("document.querySelector('audio')&&!document.querySelector('audio').paused&&document.querySelector('audio').currentTime>0")
    # 同一测试曲库、同一合成音频，首页鼠标轨迹依据真实留白位置做等价映射。
    gaps=p.evaluate("""old=>{const main=document.querySelector('main');const selector=old?'.home-page,.home-head,.section-head,.home-layout,.home-main,.home-side,.section-block,.playlist-grid,.cover-rail':'#home,.home-page,.home-head,.section-head,.home-layout,.home-main,.home-side,.section-block,.playlist-grid,.cover-rail';const r=main.getBoundingClientRect();const points=[];for(let y=Math.max(100,r.top+15);y<Math.min(innerHeight-120,r.bottom-10);y+=8){let row=[];for(let x=Math.max(20,r.left+12);x<Math.min(innerWidth-20,r.right-12);x+=16){const e=document.elementFromPoint(x,y);if(e&&(e===main||main.contains(e)&&e.matches(selector)))row.push([x,y]);}if(row.length>points.length){points.length=0;points.push(...row)}}return points}""",old)
    assert len(gaps)>5,('no safe gap',mode,len(gaps))
    cdp=c.new_cdp_session(p);cdp.send('Performance.enable');before={x['name']:x['value'] for x in cdp.send('Performance.getMetrics')['metrics']}
    p.evaluate("Object.assign(__qt,{raf:[],longs:[],draws:0,peak:0,shifts:[]})")
    t=time.monotonic();phase=0;actions=0;switch=False
    while time.monotonic()-t<30:
        elapsed=time.monotonic()-t
        if elapsed<18:
            x,y=gaps[int(elapsed*20)%len(gaps)];p.mouse.move(x,y);actions+=1
        elif phase==0:
            query=p.locator('.site-header__search input' if old else '#query')
            query.fill('雨后');query.press('Enter')
            p.locator('.row__info' if old else '#rows [data-play]').first.wait_for()
            phase=1;actions+=1
        elif elapsed>=21.6 and phase==1:
            # 原站 SiteNav 没有模板，无法从该组件直接点入。用现有 Router 进入真实详情路由；
            # 记录此为测试导航，不冒充用户导航验收。
            if old:
                p.evaluate("document.querySelector('#app').__vue_app__.config.globalProperties.$router.push('/playlist/501')")
                p.locator('.hero__cover img').first.wait_for()
            else:p.evaluate("location.hash='library'");p.locator('#rows [data-play]').first.wait_for()
            phase=2;actions+=1
        elif elapsed>=25.2 and phase==2:
            p.locator('.gp-track__open' if old else '#open-player').click()
            p.locator('.np__controls' if old else '#player-toggle').wait_for()
            phase=3;actions+=1
        elif elapsed>=27.3 and phase==3 and not switch:
            (p.locator('.np__controls > button').nth(3) if old else p.locator('#player-next')).click()
            switch=True;actions+=1
        p.wait_for_timeout(35)
    wall=time.monotonic()-t
    assert phase==3 and switch,('incomplete interaction',mode,phase,switch)
    a=p.evaluate('__qt');after={x['name']:x['value'] for x in cdp.send('Performance.getMetrics')['metrics']}
    drawn=[f['ms'] for f in a['raf'] if f['draws']]
    result={'type':'benchmark','mode':mode,'iteration':iteration,'status':'PASS_MEASUREMENT_ONLY','browser':browser.version,'wall_seconds':wall,'actions':actions,'gap_points':len(gaps),'cold_ready_ms':ready_ms,'lcp_ms':a['lcp'][-1]['start'] if a['lcp'] else None,'cat_draws':a['draws'],'cat_p95_ms':pct(drawn,.95),'cat_max_ms':max(drawn) if drawn else None,'peak_cat_draws':a['peak'],'longtasks_ms':[x['duration'] for x in a['longs']],'task_ms':(after.get('TaskDuration',0)-before.get('TaskDuration',0))*1000,'heap_bytes':after.get('JSHeapUsedSize'),'blocked_requests':blocked,'unknown_fixture_routes':sorted(set(unknown)),'page_errors':errors,'note':'同一隔离测试曲库、实际旧版构建和R4；原站/原型布局不同，鼠标留白路径与资料库导航采用等价映射，不是线上CWV或真实业务验收。'}
    p.screenshot(path=str(OUT/f'{mode}-{iteration}.png'),scale='css')
    record(result);c.close()

def main():
    with sync_playwright() as pw:
        if os.environ.get('QA_MODE')=='compat':
            name=os.environ.get('QA_BROWSER','chromium');b=getattr(pw,name).launch()
            try:
                smoke(name,b);smoke(name,b,True)
            finally:b.close()
        else:
            b=pw.chromium.launch()
            try:
                data=fixture(b)
                for iteration in range(1,6):
                    for mode in ('baseline','static','p0'):
                        try:bench(b,mode,iteration,data)
                        except Exception as e:
                            record({'type':'benchmark','mode':mode,'iteration':iteration,'status':'FAIL','error':str(e)})
                            for c in list(b.contexts):c.close()
            finally:b.close()
    failures=[r for r in records if r.get('status')=='FAIL']
    assert not failures, f'{len(failures)} measured cases failed; inspect artifacts'
    if os.environ.get('QA_MODE')!='compat':
        for mode in ('baseline','static','p0'):
            rows=[r for r in records if r.get('mode')==mode]
            assert len(rows)==5 and all(r['wall_seconds']>=30 and not r['page_errors'] and not r['blocked_requests'] for r in rows)
        p0=[r for r in records if r.get('mode')=='p0']
        assert all(r['cat_draws']>0 and r['cat_p95_ms']<=12 and r['peak_cat_draws']<=40 for r in p0),p0
if __name__=='__main__':main()
