// Offline Chrome test. All navigation, assets and search calls are intercepted.
const { chromium } = require(process.env.PW_MODULE || 'playwright-core')
const fs = require('node:fs')
const path = require('node:path')
const os = require('node:os')
const assert = require('node:assert/strict')
const site = fs.realpathSync(process.env.SITE || 'backend/src/main/resources/site')
const origin = 'https://test.invalid'
const delay = 20
const words = ['R', 'Ra', 'Rag', 'Rage', 'Rage Your', 'Rage Your Dream']
const samples = [...words, '小', '小苹', '小苹果', 'Sunflower']
const songs = ['小苹果', 'Rage Your Dream', '5:20', 'Sunflower']
const lookup = (q) => songs.find((t) => t.startsWith(q))
const output = path.resolve(__dirname, '../../evidence/ui')
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
const pct = (arr, p) => arr.slice().sort((a, b) => a - b)[Math.ceil((arr.length * p) / 100) - 1]
const row = (name, input, expected, actual) => ({
  name,
  input,
  expected,
  actual,
  status: JSON.stringify(expected) === JSON.stringify(actual) ? 'PASS' : 'FAIL',
})
const elapsed = (ms) => Math.round(ms * 10) / 10
const profile = process.argv[2]
const checkImeEnter = profile === 'ime-repro' || profile === 'ime-final'
assert(
  ['baseline', 'sweep', 'final', 'ime', 'fixed', 'hybrid', 'ime-repro', 'ime-final', 'header-final'].includes(profile),
  'Specify baseline | sweep | final | ime | fixed | hybrid | ime-repro | ime-final | header-final',
)
async function run(browser, debounce) {
  const c = await browser.newContext({
    locale: 'en-US',
    serviceWorkers: 'block',
    viewport: { width: 1440, height: 900 },
  })
  const posts = [],
    blocked = [],
    tests = [],
    durations = [],
    traffic = [],
    errors = []
  let hold,
    fault,
    patched = 0
  const page = await c.newPage()
  page.setDefaultTimeout(4000)
  page.on('pageerror', (e) => errors.push(e.name))
  if (c.routeWebSocket) await c.routeWebSocket('**/*', (ws) => ws.close())
  await c.route('**/*', async (route) => {
    const req = route.request(),
      u = new URL(req.url()),
      p = u.pathname
    if (u.origin !== origin) {
      blocked.push(u.hostname)
      return route.abort('blockedbyclient')
    }
    const api = p.match(/^\/api\/(music|playlists|artists)\/search$/)?.[1]
    if (api && req.method() === 'POST') {
      const q = req.postDataJSON().query
      posts.push({ api, q })
      if (api !== 'music')
        return route.fulfill({
          json: { success: true, results: [], artist: { name: '', musicCount: 0, musicList: [] } },
        })
      if (hold?.q === q) {
        const gate = hold
        gate.ready()
        await gate.wait
      }
      await sleep(delay)
      if (fault === 'network') return route.abort('failed')
      if (fault === 'http') return route.fulfill({ status: 503, json: { success: false } })
      if (fault === 'json') return route.fulfill({ body: '{invalid', contentType: 'application/json' })
      const title = lookup(q)
      const results = title
        ? [{ id: songs.indexOf(title) + 1, title, artist: 'Fixture', album: 'Local' }]
        : null
      return route.fulfill({ json: { success: !!results, results } })
    }
    if (p.startsWith('/api/') || p === '/version')
      return route.fulfill({ json: { success: true, data: [], results: [] } })
    if (p === '/search' || p === '/') return route.fulfill({ path: path.join(site, 'index.html') })
    const file = path.join(site, p)
    if (
      !fs.existsSync(file) ||
      !fs.statSync(file).isFile() ||
      !fs.realpathSync(file).startsWith(site + path.sep)
    )
      return route.fulfill({ status: 404, body: '' })
    // The sweep changes only the header's 500 ms timeout in the in-memory baseline bundle.
    if (profile === 'sweep' && /^\/assets\/js\/index-[^/]+\.js$/.test(p)) {
      const js = fs.readFileSync(file, 'utf8')
      const pattern = /(\/api\/music\/search.{0,700}?\}\([\w$]+\.value\),)500\)/g
      const body = js.replace(pattern, (_, prefix) => {
        patched++
        return prefix + debounce + ')'
      })
      return route.fulfill({ body, contentType: 'application/javascript' })
    }
    return route.fulfill({ path: file })
  })
  await page.addInitScript(() => {
    const f = window.fetch.bind(window)
    window.aborts = 0
    window.fetch = (input, init = {}) => {
      const url = typeof input === 'string' ? input : input.url
      if (url.includes('/api/music/search')) {
        const signal = init.signal || input.signal
        signal?.addEventListener('abort', () => window.aborts++, { once: true })
        if (window.ignoreAbort) return f(input, { ...init, signal: null })
      }
      return f(input, init)
    }
    document.addEventListener(
      'input',
      (e) => {
        if (e.target.matches('.site-header__search input')) window.lastKey = performance.now()
      },
      true,
    )
  })
  await page.goto(origin + '/search', { waitUntil: 'domcontentloaded' })
  const input = page.locator('.site-header__search input:visible').first()
  await input.waitFor()
  if (profile === 'sweep') assert.equal(patched, 1, 'Expected one baseline timeout to be replaced')
  const title = () => page.locator('.search-panel__title-text').first().textContent({ timeout: 1800 })
  const state = () =>
    page.evaluate(() => document.querySelector('.search-panel__title-text')?.innerText.trim() || null)
  const clear = async () => {
    await input.fill('')
    await page.waitForTimeout(18)
  }
  const play = async (seq, gap) =>
    page.evaluate(
      async ({ seq, gap }) => {
        const box = document.querySelector('.site-header__search input')
        const times = []
        for (const q of seq) {
          if (times.length) await new Promise((r) => setTimeout(r, gap))
          box.value = q
          box.dispatchEvent(new InputEvent('input', { bubbles: true, inputType: 'insertText', data: q }))
          times.push(window.lastKey)
        }
        return times.slice(1).map((t, i) => Math.round(t - times[i]))
      },
      { seq, gap },
    )
  const observe = async () =>
    page.evaluate(async () => {
      const end = performance.now() + 2200
      do {
        await new Promise((r) => requestAnimationFrame(r))
        const e = document.querySelector('.search-panel__title-text')
        if (e?.getBoundingClientRect().height && getComputedStyle(e).visibility === 'visible')
          return { label: e.innerText.trim(), ms: performance.now() - window.lastKey }
      } while (performance.now() < end)
      return { label: null, ms: null }
    })
  if (profile === 'ime' || checkImeEnter) {
    await input.fill('Rage')
    await title()
    const from = posts.length
    await input.evaluate((el) => {
      el.dispatchEvent(new CompositionEvent('compositionstart', { bubbles: true }))
      el.value = 'xiao'
      el.dispatchEvent(new InputEvent('input', { isComposing: true, bubbles: true }))
      el.dispatchEvent(new KeyboardEvent('keyup', { key: 'Enter', isComposing: true, bubbles: true }))
    })
    await page.waitForTimeout(debounce + 90)
    tests.push(row('ime-in-progress', 'Rage → xiao', [0, null], [posts.length - from, await state()]))
    await input.evaluate((el) => {
      el.value = '小苹果'
      el.dispatchEvent(new CompositionEvent('compositionend', { data: '小苹果', bubbles: true }))
    })
    await page.waitForTimeout(debounce + 90)
    tests.push(
      row(
        'ime-confirm',
        '小苹果',
        [['小苹果'], '小苹果'],
        [posts.slice(from).map((item) => item.q), await state()],
      ),
    )
    await input.press('Backspace')
    await page.waitForTimeout(debounce + 90)
    tests.push(
      row('keyboard-backspace', '小苹果 → 小苹', ['小苹', '小苹果'], [posts.at(-1)?.q, await state()]),
    )
    const previous = posts.length
    await input.fill('Rage')
    await page.locator('h1').first().click()
    await page.waitForTimeout(debounce + 90)
    tests.push(
      row('outside-before-start', 'Rage → outside', [0, null], [posts.length - previous, await state()]),
    )
    if (checkImeEnter) {
      // 选字的 Enter 在按下时仍属输入法，松开时浏览器可能已结束合成。
      for (const [keyCode, text] of [[13, '小苹果'], [229, '小苹']]) {
        await clear()
        const start = posts.length
        const url = page.url()
        await input.evaluate((el, { keyCode, text }) => {
          el.dispatchEvent(new CompositionEvent('compositionstart', { bubbles: true }))
          el.value = 'xiao'
          el.dispatchEvent(new InputEvent('input', { bubbles: true, isComposing: true }))
          el.dispatchEvent(new KeyboardEvent('keydown', {
            key: 'Enter', code: 'Enter', bubbles: true, keyCode, isComposing: keyCode !== 229,
          }))
          el.value = text
          el.dispatchEvent(new CompositionEvent('compositionend', { bubbles: true, data: text }))
          el.dispatchEvent(new KeyboardEvent('keyup', {
            key: 'Enter', code: 'Enter', bubbles: true, keyCode: 13, isComposing: false,
          }))
        }, { keyCode, text })
        await page.waitForTimeout(debounce + 140)
        tests.push(
          row(
            'ime-enter-release',
            { text, keyCode, composingOnKeyDown: keyCode !== 229, composingOnKeyUp: false },
            { unchangedRoute: true, posts: [{ api: 'music', q: text }], title: '小苹果' },
            { unchangedRoute: page.url() === url, posts: posts.slice(start), title: await state() },
          ),
        )
      }
      const before = posts.length
      await input.press('Enter')
      await page.waitForTimeout(debounce + 140)
      tests.push(row(
        'enter-after-composition',
        '小苹 → Enter',
        ['小苹', ['artists', 'music', 'playlists'], null],
        [new URL(page.url()).searchParams.get('q'), posts.slice(before).map((p) => p.api).sort(), await state()],
      ))
      tests.push(row('runtime', 'page errors and blocked external attempts', [], [...errors, ...blocked]))
    }
    await c.close()
    fs.mkdirSync(output, { recursive: true })
    const name = !checkImeEnter ? 'ime.json'
      : profile === 'ime-repro' ? 'before-ime-final.json' : 'header-ime-final.json'
    fs.writeFileSync(
      path.join(output, name),
      JSON.stringify({ profile, debounce, delay, tests }, null, 2) + '\n',
    )
    console.log(JSON.stringify(tests))
    if (tests.some((t) => t.status !== 'PASS')) process.exitCode = 1
    return
  }
  if (profile === 'fixed' || profile === 'hybrid') {
    // Controlled policy experiment. Change just the 500 ms timer scheduled synchronously
    // by one input event in this browser. Native IME completion emits a plain Event.
    await page.evaluate((fast) => {
      const box = document.querySelector('.site-header__search input')
      const timer = window.setTimeout.bind(window)
      let prior = '',
        useFast = false
      window.shortened = 0
      box.addEventListener(
        'input',
        (e) => {
          useFast =
            fast &&
            !prior &&
            !e.isComposing &&
            ['insertText', 'insertFromPaste'].includes(e.inputType) &&
            [...box.value.trim()].length >= 2
          prior = box.value
          queueMicrotask(() => {
            useFast = false
          })
        },
        true,
      )
      window.setTimeout = (f, ms, ...args) => {
        if (useFast && ms === 500) {
          window.shortened++
          ms = 50
        }
        return timer(f, ms, ...args)
      }
    }, profile === 'hybrid')
    const paste = (q) =>
      input.evaluate((box, q) => {
        box.value = q
        box.dispatchEvent(new InputEvent('input', { bubbles: true, inputType: 'insertFromPaste', data: q }))
      }, q)
    const measurements = {}
    await play(['R'], 0)
    await observe()
    await clear()
    for (const group of ['paste', 'typing']) {
      const values = []
      for (let n = 0; n < 20; n++) {
        const start = posts.length
        const seq = n % 2 === 0 ? words : ['小', '小苹', '小苹果']
        const q = seq.at(-1)
        if (group === 'paste') await paste(q)
        else await play(seq, 80)
        const out = await observe()
        if (out.ms !== null) values.push(elapsed(out.ms))
        tests.push({
          ...row(group, group === 'paste' ? q : seq, [lookup(q), 1], [out.label, posts.length - start]),
          ms: elapsed(out.ms),
        })
        await clear()
      }
      measurements[group] = {
        n: values.length,
        p50: pct(values, 50),
        p95: pct(values, 95),
        p99: pct(values, 99),
      }
      tests.push(
        row(
          'target-' + group,
          measurements[group],
          'p95<=100',
          values.length === 20 && measurements[group].p95 <= 100 ? 'p95<=100' : 'miss',
        ),
      )
    }
    const bulk = posts.length
    await play(['Rage'], 0)
    const word = await observe()
    tests.push({
      ...row('multi-character-first', 'Rage', ['Rage Your Dream', 1], [word.label, posts.length - bulk]),
      ms: elapsed(word.ms),
    })
    await clear()
    const edit = posts.length
    await paste('Rage')
    await page.waitForTimeout(120)
    await play(['Rage Your'], 0)
    await page.waitForTimeout(120)
    await play(['Rage Your Dream'], 0)
    const label = await observe()
    tests.push(
      row(
        'paste-then-edit',
        'Rage → +120ms → Rage Your → +120ms → Rage Your Dream',
        [['Rage Your Dream'], 'Rage Your Dream'],
        [posts.slice(edit).map((p) => p.q), label.label],
      ),
    )
    await clear()
    const erase = posts.length
    await paste('小苹果')
    await page.waitForTimeout(120)
    await input.press('Backspace')
    const shortened = await observe()
    tests.push({
      ...row(
        'paste-then-backspace',
        '小苹果 → +120ms → 小苹',
        [['小苹'], '小苹果'],
        [posts.slice(erase).map((p) => p.q), shortened.label],
      ),
      ms: elapsed(shortened.ms),
    })
    await clear()
    const ime = posts.length
    await input.evaluate((box) => {
      box.dispatchEvent(new CompositionEvent('compositionstart', { bubbles: true }))
      box.value = 'xiao'
      box.dispatchEvent(
        new InputEvent('input', { inputType: 'insertCompositionText', isComposing: true, bubbles: true }),
      )
    })
    await page.waitForTimeout(550)
    await input.evaluate((box) => {
      box.value = '小苹果'
      box.dispatchEvent(new CompositionEvent('compositionend', { data: '小苹果', bubbles: true }))
    })
    const composed = await observe()
    tests.push({
      ...row(
        'ime-sequence',
        'xiao → 小苹果',
        [['小苹果'], '小苹果'],
        [posts.slice(ime).map((p) => p.q), composed.label],
      ),
      ms: elapsed(composed.ms),
    })
    await clear()
    const enter = posts.length
    await paste('Rage Your Dream')
    await page.waitForTimeout(120)
    await input.press('Enter')
    await page.waitForTimeout(620)
    const requests = posts
      .slice(enter)
      .map((p) => p.api)
      .sort()
    tests.push(
      row(
        'paste-then-enter',
        'Rage Your Dream → +120ms → Enter',
        [['artists', 'music', 'playlists'], 'Rage Your Dream'],
        [requests, await page.locator('article.row .row__title-text').first().textContent()],
      ),
    )
    const overrides = await page.evaluate(() => window.shortened)
    assert.equal(overrides, profile === 'hybrid' ? 24 : 0)
    tests.push(row('runtime', 'page errors and blocked external attempts', [], [...errors, ...blocked]))
    fs.mkdirSync(output, { recursive: true })
    fs.writeFileSync(
      path.join(output, profile + '.json'),
      JSON.stringify({ profile, overrides, delay, measurements, tests }, null, 2) + '\n',
    )
    console.log(JSON.stringify({ profile, measurements, failed: tests.filter((t) => t.status === 'FAIL') }))
    await c.close()
    return
  }
  // Cold component interaction, then two fresh passes over ten queries.
  await input.fill('Sunflower')
  const cold = await observe()
  await clear()
  assert.equal(cold.label, 'Sunflower')
  for (const q of [...samples, ...samples]) {
    const i = posts.length
    await play([q], 0)
    const out = await observe()
    tests.push({ ...row('isolated', q, [lookup(q), 1], [out.label, posts.length - i]), ms: elapsed(out.ms) })
    if (out.ms !== null) durations.push(elapsed(out.ms))
    await clear()
  }
  const metrics = {
    n: durations.length,
    coldMs: elapsed(cold.ms),
    p50: pct(durations, 50),
    p95: pct(durations, 95),
    p99: pct(durations, 99),
  }
  tests.push(row('target', metrics, 'p95<=100', metrics.n === 20 && metrics.p95 <= 100 ? 'p95<=100' : 'miss'))
  for (const [seq, gap] of [
    ...[35, 120, 260, 450, 620].map((t) => [words, t]),
    [['小', '小苹', '小苹果'], 120],
    [['Rage', 'Rag', 'Ra', 'R'], 120],
  ]) {
    const i = posts.length
    const gaps = await play(seq, gap)
    // Require an answer for the final word, not the still visible earlier answer.
    await page.waitForTimeout(debounce + 95)
    const sent = posts.slice(i).map((p) => p.q)
    const visible = await state()
    traffic.push({ seq, gap, gaps, sent, count: sent.length })
    tests.push(
      row(
        'burst',
        { seq, gap },
        [seq.at(-1), lookup(seq.at(-1)), gap < 500 ? 1 : seq.length],
        [sent.at(-1), visible, sent.length],
      ),
    )
    await clear()
  }
  if (profile !== 'sweep') {
    function gate(q) {
      let release, ready
      const wait = new Promise((r) => {
        release = r
      })
      const started = new Promise((resolve, reject) => {
        const timer = setTimeout(() => reject(new Error('Missing controlled POST for ' + q)), 4000)
        ready = () => {
          clearTimeout(timer)
          resolve()
        }
      })
      hold = { q, wait, ready }
      return { release, started }
    }
    await input.fill('小')
    await title()
    await input.fill('Rage')
    tests.push(row('stale-visible', ['小', 'Rage'], null, await state()))
    await clear()
    for (const ignore of [false, true]) {
      const g = gate('R')
      await page.evaluate((flag) => {
        window.ignoreAbort = flag
        window.aborts = 0
      }, ignore)
      await input.fill('R')
      await g.started
      await input.fill('小苹')
      g.release()
      hold = null
      await page.waitForTimeout(80)
      tests.push(
        row(
          'old-during-debounce',
          { ignore },
          [null, 1],
          [await state(), await page.evaluate(() => window.aborts)],
        ),
      )
      await page.waitForTimeout(debounce + 90)
      tests.push(row('new-after-old', { ignore }, '小苹果', await state()))
      await clear()
    }
    const old = gate('R')
    await input.fill('R')
    await old.started
    await input.fill('小苹果')
    await page.waitForTimeout(debounce + 90)
    old.release()
    hold = null
    await page.waitForTimeout(70)
    tests.push(row('late-old', 'R→小苹果', '小苹果', await state()))
    await clear()
    await page.evaluate(() => {
      window.ignoreAbort = false
    })
    const load = gate('R')
    await input.fill('R')
    await load.started
    await page.locator('h1').first().click()
    load.release()
    hold = null
    await page.waitForTimeout(90)
    tests.push(row('outside-during-flight', 'R→click outside', null, await state()))
    await clear()
    for (const mode of ['network', 'http', 'json', 'missing']) {
      const i = posts.length
      fault = mode
      await input.fill(mode === 'missing' ? 'unmatched' : 'Rage')
      await page.waitForTimeout(debounce + 100)
      tests.push(row('failure-or-empty', mode, [1, null], [posts.length - i, await state()]))
      await clear()
    }
    fault = null
    const from = posts.length
    await input.fill('Ra')
    await clear()
    await page.waitForTimeout(debounce + 90)
    tests.push(row('clear-before-start', 'Ra→∅', [0, null], [posts.length - from, await state()]))
    const before = posts.length
    await input.fill('Rage')
    await input.press('Enter')
    await page.waitForTimeout(debounce + 140)
    const final = posts.slice(before)
    tests.push(
      row(
        'enter',
        'Rage',
        [['artists', 'music', 'playlists'], true, null, 'Rage Your Dream'],
        [
          final.map((p) => p.api).sort(),
          final.every((p) => p.q === 'Rage'),
          await state(),
          await page.locator('article.row .row__title-text').first().textContent(),
        ],
      ),
    )
  }
  tests.push(row('runtime', 'page errors and blocked external attempts', [], [...errors, ...blocked]))
  await c.close()
  const report = {
    mode: profile,
    debounce,
    delay,
    environment: {
      chrome: browser.version(),
      node: process.version,
      os: os.type(),
      release: os.release(),
      cpu: os.cpus()[0].model,
    },
    metrics,
    traffic,
    tests,
  }
  fs.mkdirSync(output, { recursive: true })
  fs.writeFileSync(
    path.join(output, profile === 'header-final' ? 'header-final.json' : profile + '-' + debounce + '.json'),
    JSON.stringify(report, null, 2) + '\n',
  )
  const failed = tests.filter((t) => t.status === 'FAIL')
  console.log(
    JSON.stringify({
      profile,
      debounce,
      metrics,
      traffic: traffic.map((t) => t.count),
      failed: failed.map((t) => t.name),
    }),
  )
  if (['final', 'header-final'].includes(profile) && failed.some((t) => t.name !== 'target')) process.exitCode = 1
}
;(async () => {
  const browser = await chromium.launch({
    ...(process.env.CHROME_PATH ? { executablePath: process.env.CHROME_PATH } : { channel: 'chrome' }),
    headless: true,
    args: ['--disable-background-networking', '--host-resolver-rules=MAP * ~NOTFOUND'],
  })
  try {
    for (const ms of profile === 'sweep' ? [50, 180, 320] : [500]) await run(browser, ms)
  } finally {
    await browser.close()
  }
})().catch((e) => {
  console.error(e)
  process.exitCode = 1
})
