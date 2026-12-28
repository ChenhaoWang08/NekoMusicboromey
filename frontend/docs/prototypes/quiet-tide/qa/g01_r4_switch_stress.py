"""同一 runner 上交错进行 R2/R4 反复切歌与关闭特效对照。
不是线上 CPU/GPU 保证。使用真实浏览器媒体与原型固定哈希。
"""
import json,hashlib,statistics
from pathlib import Path
from playwright.sync_api import sync_playwright
Q=Path(__file__).resolve().parent
R2=Q/'QuietTide_G01_R2.html';R4=Q/'QuietTide_G01_R4.html'
assert hashlib.sha256(R2.read_bytes()).hexdigest()=='0ba02f6668752c1c4a6f71debfa6df8390dd640b857b6fdb4dab9587958384a7'
assert hashlib.sha256(R4.read_bytes()).hexdigest()=='2d7d3f0f0ca50a2bb3b23221cfade0b5d96640bfc8541ad80f956b03f924651c'
rows=[]
with sync_playwright() as pw:
    b=pw.chromium.launch()
    for i in range(5):
        for name,path,enabled in [('R2-P0',R2,True),('R4-off',R4,False),('R4-P0',R4,True)]:
            c=b.new_context(viewport={'width':1440,'height':900},device_scale_factor=1,service_workers='block')
            p=c.new_page();p.set_default_timeout(6000);err=[]
            p.on('pageerror',lambda e:err.append(str(e)))
            p.add_init_script("""(()=>{window.__long=[];try{new PerformanceObserver(l=>l.getEntries().forEach(e=>__long.push(e.duration))).observe({type:'longtask',buffered:true})}catch{}})()""")
            p.goto(path.resolve().as_uri())
            p.evaluate("""on=>{for(let i=1;i<=6;i++)document.getElementById('f'+i).checked=on&&i!==5;syncEffects()}""",enabled)
            p.locator('#hero-play').click();p.wait_for_function('!audio.paused&&audio.currentTime>.1&&!audio.error')
            p.evaluate('window.__ref=audio;__long.length=0')
            for _ in range(6):
                p.locator('#open-player').click();p.wait_for_timeout(180)
                p.locator('#player-next').click();p.wait_for_timeout(180)
                p.locator('#close-player').click();p.wait_for_timeout(120)
            p.locator('#open-player').click();p.wait_for_timeout(1100)
            state=p.evaluate("({current,albumIndex,active:document.querySelectorAll('.album-wash.active').length,same:audio===window.__ref&&!audio.paused&&!audio.error,count:document.querySelectorAll('audio').length,longtasks:__long})")
            assert state['current']==state['albumIndex']==0 and state['active']==1 and state['same'] and state['count']==1 and not err,state
            row={'type':'switch_stress','version':name,'iteration':i+1,**state,'page_errors':err}
            rows.append(row);print(json.dumps(row,ensure_ascii=False),flush=True);c.close()
    b.close()
print(json.dumps({'type':'switch_summary','groups':[{ 'version':name,'samples':len([r for r in rows if r['version']==name]),'longtask_count':sum(len(r['longtasks']) for r in rows if r['version']==name),'max_ms':max([0]+[v for r in rows if r['version']==name for v in r['longtasks']])} for name in ('R2-P0','R4-off','R4-P0')]},ensure_ascii=False),flush=True)
