import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

const read = path => readFileSync(new URL('../src/' + path, import.meta.url), 'utf8')
const tokens = read('design/tokens.css')
const theme = tokens.split(':root[data-quiet-tide] {')[1].split('}')[0]
const values = Object.fromEntries(Array.from(theme.matchAll(/--n-([\w-]+):\s*([^;]+);/g), m => [m[1], m[2]]))

// 只计算实色组合。封面、渐变、透明叠层由浏览器验收。
function luminance(name) {
  const rgb = values[name].slice(1).match(/../g).map(hex => parseInt(hex, 16) / 255)
  const [r, g, b] = rgb.map(c => c <= .04045 ? c / 12.92 : ((c + .055) / 1.055) ** 2.4)
  return .2126 * r + .7152 * g + .0722 * b
}
function contrast(a, b, minimum) {
  const [x, y] = [luminance(a), luminance(b)].sort((x, y) => y - x)
  assert.ok((x + .05) / (y + .05) >= minimum, a + ' / ' + b)
}

test('静潮 R4 基础色与标题字号', () => {
  assert.deepEqual(['bg','bg-elevated','surface-hover','accent','text','text-inverse'].map(k => values[k]),
    ['#101318','#181d25','#242c37','#f0b56e','#f5f3ef','#20160c'])
  assert.match(values['type-page'], /1\.875rem\/2\.375rem/)
  assert.match(tokens, /max-width: 560px[^@]*--n-type-page: 700 1\.5rem\/2rem/)
})
test('正文、弱文字、焦点、控件边界与填色按钮对比度', () => {
  for (const bg of ['bg','bg-elevated','surface-hover']) {
    for (const fg of ['text','text-muted','text-faint','accent']) contrast(fg, bg, 4.5)
    contrast(bg === 'surface-hover' ? 'control-hover' : 'line-strong', bg, 3)
  }
  contrast('text-inverse', 'accent', 4.5)
})
test('静潮使用本地语言栈并保留减弱动画和强制色支持', () => {
  for (const lang of ['zh-CN','zh-TW','zh-HK','ja','ko']) assert.ok(tokens.includes(':lang(' + lang + ')'))
  assert.doesNotMatch(theme + read('design/quiet-tide.css'), /@font-face|url\(/)
  assert.match(read('design/reset.css'), /prefers-reduced-motion: reduce.*forced-colors: active/)
})
test('用户端切换主题，侧栏留白优先于旧版 #app 重置', () => {
  const app = read('App.vue')
  assert.match(app, /isChromeDarkShell = computed\(\(\) => !isAdminPage.value\)/)
  assert.match(app, /watch\(isChromeDarkShell,[^}]*toggleAttribute\('data-quiet-tide', enabled\)/)
  assert.match(app, /#app\.app--workspace\s*\{[^}]*padding-inline: var\(--nav-width\)/)
})

test('封面播放提示可通过键盘与触屏显示，强制色启用轻量渲染', () => {
  const home = read('views/HomeView.vue')
  assert.match(home, /\.cover-card:focus-within \.cover-card__play \{ opacity: 1;/)
  assert.match(home, /hover: none\) \{\s*\.cover-card__play \{ opacity: 1;/)
  assert.doesNotMatch(home, /:hover[^{}]*\{[^}]*transform: scale/)
  assert.match(read('composables/useLiteMode.js'), /forced-colors: active/)
})
