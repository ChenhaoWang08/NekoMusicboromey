from pathlib import Path
from urllib.parse import urlparse
from playwright.sync_api import sync_playwright

root = Path('backend/src/main/resources/site').resolve()
origin = 'http://localhost:48512'

def respond(route):
    url = urlparse(route.request.url)
    if url.netloc != 'localhost:48512':
        return route.abort()
    file = root / ('index.html' if route.request.is_navigation_request() else url.path.lstrip('/'))
    if file.resolve().is_relative_to(root) and file.is_file():
        return route.fulfill(path=file)
    return route.fulfill(status=404, body='{}')

with sync_playwright() as p:
    for engine in [p.chromium, p.firefox, p.webkit]:
        browser = engine.launch()
        page = browser.new_page(service_workers='block')
        page.set_default_timeout(6000)
        page.route('**/*', respond)
        page.on('pageerror', lambda e: print('pageerror', e))
        page.goto(origin + '/')
        nav = page.locator('#workspace-nav')
        nav.wait_for()
        for w in [320, 390, 560, 768, 900, 901, 1200, 1440, 1920, 2560]:
            page.set_viewport_size({'width': w, 'height': 740})
            page.wait_for_function("""() => {
              const el = document.querySelector('[data-layout]')
              return el.dataset.layout === (el.clientWidth <= 900 ? 'bottom' : el.clientWidth >= 1440 ? 'wide' : 'rail')
            }""")
            print(engine.name, w, nav.bounding_box(), flush=True)
            assert page.evaluate('document.documentElement.scrollWidth <= innerWidth')
            assert nav.locator('a').count() == (5 if w <= 900 else 10)
            assert page.locator('.global-player').count() == 1
            assert page.locator('.app-player[inert]').count() == 1
            if w in [320, 901]:
                page.locator('[aria-controls=workspace-menu]').click()
                page.locator('#workspace-menu[open]').wait_for()
                page.keyboard.press('Escape')
                page.locator('#workspace-menu').wait_for(state='hidden')
        page.locator('[aria-controls=workspace-nav]').click()
        page.wait_for_function("document.getElementById('workspace-nav').offsetWidth === 72")
        player = page.locator('.global-player').element_handle()
        nav.locator('a[href="/ranking"]').click()
        page.wait_for_url(origin + '/ranking')
        assert player.evaluate("el => el === document.querySelector('.global-player')")
        page.go_back()
        page.wait_for_url(origin + '/')
        page.goto(origin + '/search?q=a%2Fb')
        nav.wait_for()
        assert 'a%2Fb' in page.url
        page.goto(origin + '/download')
        page.locator('.app-chrome-header--hidden').wait_for(state='attached')
        assert not nav.count()
        browser.close()
