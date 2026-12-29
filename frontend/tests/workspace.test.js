import { test } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { layoutMode, shellFor, activeEntry, primaryLinks, libraryLinks, accountLinks,
  historySteps, workspaceScroll } from '../src/router/workspace.js'

test('工作区按可用宽度切换，手机保留五个入口', () => {
  assert.deepEqual([320,560,900,901,1200,1439,1440,2560].map(layoutMode),
    ['bottom','bottom','bottom','rail','rail','rail','wide','wide'])
  assert.deepEqual(primaryLinks.map(([name]) => name), ['home','ranking','latest','playlists','favorites'])
  assert.equal(activeEntry('playlist-detail'), 'playlists')
  assert.equal(activeEntry('create-playlist'), 'playlists')
  assert.equal(activeEntry('local-library'), 'local-library')
})

test('所有导航项有真实的命名路由和注册图标', () => {
  const read = path => readFileSync(new URL('../src/' + path, import.meta.url), 'utf8')
  const router = read('router/index.js')
  const icons = read('icons/registry.js')
  for (const [name, icon] of [...primaryLinks, ...libraryLinks, ...accountLinks]) {
    assert.ok(router.includes("name: '" + name + "'"), name)
    assert.ok(new RegExp("^  '?" + icon + "'?:", 'm').test(icons), icon)
  }
})

test('独立流程不挂工作区，歌词工具保持暂停规则', () => {
  for (const name of ['detail','download','together-launch','admin','admin-login',
    'admin-plugin-page','oauth-native-complete','forgot-password']) {
    assert.equal(shellFor(name).workspace, false, name)
  }
  for (const name of ['tools-lyr','lyrics-report']) {
    assert.equal(shellFor(name).lyrics, true)
    assert.equal(shellFor(name).hidePlayer, true)
  }
  assert.equal(shellFor('detail').hidePlayer, true)
  assert.equal(shellFor('admin').hideHeader, true)
  assert.equal(shellFor('favorites').hidePlayer, false)
  assert.equal(shellFor('not-found').workspace, true)
})

test('站内历史、深链和滚动恢复', () => {
  assert.deepEqual(historySteps(null), { back: false, forward: false })
  assert.deepEqual(historySteps({ back: '/search?q=a%2Fb', forward: '/latest' }), { back: true, forward: true })
  assert.deepEqual(historySteps({ back: '//example.org', forward: 'https://example.org' }), { back: false, forward: false })
  const home = { name: 'home', path: '/' }
  const ranking = { name: 'ranking', path: '/ranking' }
  assert.deepEqual(workspaceScroll(home, ranking, { top: 153 }), { top: 153 })
  assert.deepEqual(workspaceScroll(ranking, home), { top: 0, left: 0 })
  assert.equal(workspaceScroll({ ...ranking, hash: '#section' }, home), false)
  assert.equal(workspaceScroll(home, home), false)
})
