"""Real Chromium + IndexedDB with mocked upstream API, no live backend or accounts."""
from pathlib import Path
import tempfile, os
from playwright.sync_api import sync_playwright
ROOT = Path(__file__).resolve().parents[1]
base = 'https://lfml.test'
url = base + '/lfml-tests/browser.html'

def track(i):
    return {'id': i, 'title': f'Song {i}', 'artist': 'Artist', 'album':'A', 'duration': 120,
            'url': 'https://invalid/private?ticket=secret', 'playable': True, 'filename': '/private/token',
            'password': 'NEVER_STORE'}
users = {'token-A': {'id': 101, 'favorites': [1,2,3], 'owned': [10], 'saved': [11]},
         'token-B': {'id': 202, 'favorites': [4,5], 'owned': [20], 'saved': []}}
playlist = {10: [1,2,1], 11:[3], 20:[4,5]}
fail = set(); held = []; hold_once = {'enabled': False}; requests = []

def route_handler(route):
    path = route.request.url.removeprefix(base)
    token = route.request.headers.get('authorization', '').removeprefix('Bearer ')
    requests.append((path, token))
    u = users.get(token)
    if not u:
        route.fulfill(status=401, json={'success':False}); return
    if path in fail:
        route.fulfill(status=500, json={'success':False}); return
    if path == '/api/user/info': body = {'success':True,'data':{'user':{'id':u['id'],'email':'private@example.invalid','isVip':True}}}
    elif path == '/api/user/favorites':
        body = {'success':True, 'favorites': [track(i) for i in u['favorites']]}
        if hold_once['enabled']:
            hold_once['enabled'] = False; held.append((route,body)); return
    elif path in ('/api/user/playlists','/api/user/favorite-playlists'):
        ids = u['owned'] if path.endswith('/playlists') else u['saved']
        body = {'success':True, 'playlists':[{'id':i,'name':f'List {i}','description':'Example','musicCount':len(playlist[i])} for i in ids]}
    elif path.startswith('/api/user/playlist/music/'):
        i = int(path.rsplit('/',1)[1]); body = {'success':True,'musicList':[track(n) for n in playlist[i]],'total':len(playlist[i])}
    elif path.startswith('/api/user/favorite-playlists/'):
        i = int(path.rsplit('/',1)[1]); body = {'success':True,'music':[track(n) for n in playlist[i]]}
    else:
        route.fulfill(status=404, json={'success':False}); return
    route.fulfill(status=200, json=body)

passed = []
def check(name, condition):
    assert condition, name
    passed.append(name); print('PASS', name, flush=True)
def wait(page, mode, ids=None):
    page.wait_for_function("([m, ids]) => window.state && state().mode===m && !state().busy && (ids===null || JSON.stringify(state().data.favorites.map(x=>x.id))===JSON.stringify(ids))", arg=[mode,ids], timeout=15000)
def open_page(ctx):
    p=ctx.new_page(); p.goto(url); p.wait_for_function('window.controller !== undefined'); p.evaluate('window.ready'); return p

with tempfile.TemporaryDirectory() as profile, sync_playwright() as p:
    browser_path=os.environ.get('CHROMIUM_EXECUTABLE')
    def context():
        kwargs = {'executable_path': browser_path} if browser_path else {}
        c=p.chromium.launch_persistent_context(profile,headless=True,**kwargs)
        def serve(route):
            path = route.request.url.removeprefix(base).split('?',1)[0]
            # Only serve fixture and authored modules. No repository or runner secrets.
            if path not in ('/lfml-tests/browser.html','/frontend/src/localLibrary/controller.js',
                            '/frontend/src/localLibrary/store.js','/frontend/src/localLibrary/api.js'):
                route.fulfill(status=404, body='not found'); return
            f = ROOT / path.lstrip('/')
            if f.is_file():
                content_type = 'text/javascript' if f.suffix == '.js' else 'text/html'
                route.fulfill(status=200, content_type=content_type, body=f.read_bytes())
            else: route.fulfill(status=404, body='not found')
        c.route(base+'/**',serve)
        c.route(base+'/api/**',route_handler); return c
    ctx=context(); a=open_page(ctx); wait(a,'guest',[])
    check('fresh guest is empty', a.evaluate('state().data.playlists.length')==0)
    a.evaluate("login('token-A')"); wait(a,'online',[1,2,3])
    check('A full authenticated snapshot', a.evaluate('state().data.playlists.map(p=>p.id)')==[10,11])
    check('playlist ordering and repeats', a.evaluate('state().data.playlists[0].tracks.map(t=>t.id)')==[1,2,1])
    check('whitelist strips private fields', a.evaluate("!JSON.stringify(state().data).includes('secret') && !JSON.stringify(state().data).includes('NEVER_STORE') && !JSON.stringify(state().data).includes('playable')"))
    a.evaluate("controller.recordDownload(controller.captureDownload(),{id:1,title:'Song 1'},'one.flac')")
    check('downloads only initiated', a.evaluate('state().data.downloads[0].state')=='initiated')
    b=open_page(ctx); wait(b,'online',[1,2,3]); check('second tab verified same A', True)
    count=len(requests); check('retain logout succeeds', a.evaluate('logout(true)'))
    wait(a,'retained',[1,2,3]); wait(b,'retained',[1,2,3]); a.reload(); a.wait_for_function('window.controller !== undefined'); a.evaluate('window.ready'); wait(a,'retained',[1,2,3])
    check('retained reload and second tab do not request private APIs', len(requests)==count)
    ctx.close(); ctx=context(); a=open_page(ctx); wait(a,'retained',[1,2,3]); check('persistent browser close and reopen',True)
    b=open_page(ctx); b.evaluate("login('token-B')"); wait(b,'online',[4,5]); wait(a,'online',[4,5])
    check('B isolated after account switch in two tabs', b.evaluate('state().data.downloads.length')==0 and b.evaluate('state().data.playlists.map(p=>p.id)')==[20])
    check('B retain logout succeeds',b.evaluate('logout(true)')); wait(a,'retained',[4,5]); wait(b,'retained',[4,5])
    a.evaluate("login('token-A')"); wait(a,'online',[1,2,3]); wait(b,'online',[1,2,3]); check('A restored, its download preserved',a.evaluate('state().data.downloads.length')==1)
    users['token-A']['favorites']=[1,3,6]
    a.evaluate("controller.confirmedMutation('favorites',controller.capture())"); wait(a,'online',[1,3,6]); check('confirmed favorite addition and removal',True)
    users['token-A']['owned']=[]; a.evaluate("controller.confirmedMutation('playlists',controller.capture())")
    check('confirmed playlist removal',a.evaluate('state().data.playlists.map(p=>p.id)')==[11])
    fail.add('/api/user/favorite-playlists/11'); a.evaluate("controller.sync('playlists')"); fail.clear()
    check('partial playlist error preserves previous snapshot',a.evaluate('state().data.playlists.map(p=>p.id)')==[11])
    fail.add('/api/user/favorites'); a.evaluate("controller.sync('favorites')"); fail.clear()
    check('failed favorites response never wipes snapshot',a.evaluate('state().data.favorites.map(t=>t.id)')==[1,3,6])
    hold_once['enabled']=True; a.evaluate("void controller.sync('favorites')")
    for _ in range(100):
        if held: break
        a.wait_for_timeout(20)
    check('delayed A request captured',bool(held))
    b.evaluate("login('token-B')"); wait(b,'online',[4,5]); wait(a,'online',[4,5])
    route,body=held.pop(0)
    try: route.fulfill(status=200,json=body)
    except Exception: pass
    a.wait_for_timeout(100)
    check('late A response cannot overwrite B',a.evaluate('state().data.favorites.map(t=>t.id)')==[4,5])
    a.evaluate('revoke()'); wait(a,'guest',[]); wait(b,'guest',[]); check('unexpected token removal fails closed',True)
    a.evaluate("login('token-A')"); wait(a,'online',[1,3,6]); wait(b,'online',[1,3,6])
    check('safe logout succeeds',a.evaluate('logout(false)')); wait(a,'guest',[]); wait(b,'guest',[])
    check('safe logout removes A records', a.evaluate("async () => { const db=await controller.store.open(); const tx=db.transaction(['profiles','snapshots','downloads'],'readonly'); return (await Promise.all(['profiles','snapshots','downloads'].map(n=>new Promise((r,j)=>{ const q=tx.objectStore(n).get([location.origin,'101']); q.onsuccess=()=>r(q.result); q.onerror=()=>j(q.error) })))).every(x=>x===undefined) }"))
    a.reload(); a.wait_for_function('window.controller !== undefined'); a.evaluate('window.ready'); wait(a,'guest',[]); check('safe logout survives refresh',True)
    a.evaluate("controller.recordDownload(controller.captureDownload(),{id:99,title:'Guest'},'guest.flac')")
    check('guest record independent',a.evaluate('state().data.downloads[0].track.id')==99)
    a.evaluate("login('token-B')"); wait(a,'online',[4,5]); check('guest record not merged into B',a.evaluate('state().data.downloads.length')==0)
    ctx.close()
print(f'\n{len(passed)} browser checks passed. Actual application E2E remains unrun.')
