import { test } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { parse, compileScript } from 'vue/compiler-sfc'
import { createRenderer, createSSRApp } from 'vue'
import { renderToString } from 'vue/server-renderer'

// 直接编译曲目行与匹配高亮。仅替换图标、翻译、封面地址和原子控件。
function component(name, imports) {
  const filename = name + '.vue'
  const { descriptor } = parse(readFileSync(new URL('../src/components/' + filename, import.meta.url), 'utf8'), { filename })
  const code = compileScript(descriptor, { id: name, inlineTemplate: true }).content
    .replace(/from ['"]([^'"]+)['"]/g, (_, key) => 'from "' + (key === 'vue' ? import.meta.resolve('vue') : imports[key]) + '"')
  return moduleUrl(code)
}
function moduleUrl(code) {
  return 'data:text/javascript;base64,' + Buffer.from(code).toString('base64')
}
const icon = moduleUrl("export default 'i'")
const { default: TrackRow } = await import(component('TrackRow', {
  '@/icons/NIcon.vue': icon,
  './NowPlayingTag.vue': icon,
  './QualityBadge.vue': moduleUrl("export default 'small'"),
  '@/ui': moduleUrl("export const NButton = 'button'"),
  '@/utils/coverImage': moduleUrl("export const musicCoverUrl = () => '/cover', coverSrcset = () => undefined"),
  './SearchText.vue': component('SearchText', {
    '@/utils/searchDisplay.js': new URL('../src/utils/searchDisplay.js', import.meta.url).href,
  }),
}))
const track = { id: 12, title: 'Rage Your Dream', matchKind: 'initials', artist: 'm.o.v.e', duration: 306 }
function render(props) {
  const app = createSSRApp(TrackRow, { track, ...props })
  app.config.globalProperties.$t = key => key
  return renderToString(app)
}

test('搜索行保留首字母、版本、收藏和播放高亮，不伪造排名', async () => {
  const html = await render({ query: 'RYD', versions: 2, active: true, favorite: false })
  assert.deepEqual([...html.matchAll(/<mark>(.*?)<\/mark>/g)].map(m => m[1]), ['R', 'Y', 'D'])
  for (const text of ['5:06', 'track--active', 'search.reason.initials', 'track.favorite', 'aria-expanded="false"']) {
    assert.ok(html.includes(text), text)
  }
  assert.doesNotMatch(html, /class="rank"|<dialog/)
})

test('真实排名与发布时间分开显示，受限曲目禁用播放和下载，详情仍可打开', async () => {
  const ranking = await render({ rank: 4, caption: '123 次播放' })
  assert.match(ranking, /class="rank">4</)
  assert.match(ranking, /123 次播放/)
  const latest = await render({ track: { ...track, playable: false }, caption: '刚刚' })
  assert.match(latest, /刚刚/)
  assert.doesNotMatch(latest, /class="rank"|track.favorite/)
  assert.match(latest, /player.notPlayable/)
  const buttons = latest.match(/<button[^>]*>/g)
  assert.equal(buttons.filter(b => b.includes('disabled')).length, 3)
  assert.ok(buttons.some(b => b.includes('aria-haspopup="dialog"') && !b.includes('disabled')))
})

test('标题和操作按钮各触发一次对应事件，受限项即使直接调用也不播放或下载', () => {
  // 内存渲染器保留 Vue 的事件绑定，避免依赖浏览器和网络。
  const controls = []
  const renderer = createRenderer({
    createElement(tag) {
      const el = { tag }
      if (tag === 'button') controls.push(el)
      return el
    },
    patchProp(el, key, _, value) { el[key] = value },
    createText: () => ({}), createComment: () => ({}),
    insert() {}, setElementText() {}, remove() {},
  })
  for (const playable of [true, false]) {
    controls.length = 0
    const calls = []
    const item = { ...track, playable }
    const app = renderer.createApp(TrackRow, {
      track: item, favorite: false, versions: 3,
      onPlay: row => calls.push(['play', row.id]),
      onDownload: row => calls.push(['download', row.id]),
      onFavorite: row => calls.push(['favorite', row.id]),
      onVersions: row => calls.push(['versions', row.id]),
    })
    app.config.globalProperties.$t = key => key
    app.mount({})
    for (const el of controls.filter(el => !el['aria-haspopup'])) el.onClick()
    assert.deepEqual(calls, playable
      ? [['play', 12], ['versions', 12], ['play', 12], ['favorite', 12], ['download', 12]]
      : [['versions', 12], ['favorite', 12]])
    app.unmount()
  }
})
