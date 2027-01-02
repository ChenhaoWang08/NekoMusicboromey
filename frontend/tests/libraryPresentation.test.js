import { test } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { setImmediate as flush } from 'node:timers/promises'
import { parse, compileScript } from 'vue/compiler-sfc'
import { createSSRApp } from 'vue'
import { renderToString } from 'vue/server-renderer'
import { ownsPlaylist, playbackSelection, visiblePlaylists } from '../src/utils/libraryPresentation.js'

const rows = [{ id: 1, userId: 7, name: 'Zoo' }, { id: 2, userId: 8, name: 'Apple' }]
test('所有者、非所有者与未确认账号的操作范围不同', () => {
  assert.equal(ownsPlaylist({ id: 7 }, rows[0]), true)
  for (const user of [null, {}, { id: 8 }, { id: 0 }]) assert.equal(ownsPlaylist(user, rows[0]), false)
  assert.equal(ownsPlaylist({}, {}), false)
})
test('只筛选已加载名称，排序不影响原列表或导入顺序', () => {
  assert.deepEqual(visiblePlaylists(rows, ' ａｐ ', false, 'en'), [rows[1]])
  assert.deepEqual(visiblePlaylists(rows, '', true, 'en').map(p => p.id), [2, 1])
  assert.deepEqual(rows.map(p => p.id), [1, 2])
})
test('重复曲目按实际点击位置起播，受限项不入队', () => {
  const same = { id: 1 }
  const list = [same, { id: 2, playable: false }, { id: 3 }, same]
  assert.equal(playbackSelection(list, 1), null)
  assert.deepEqual(playbackSelection(list, 3), { tracks: [same, list[2], same], index: 2 })
  assert.equal(playbackSelection([], 0), null)
})
test('六种语言提供网格、列表、身份与筛选范围文案', async () => {
  for (const tag of ['en', 'ja', 'ko', 'zh-CN', 'zh-HK', 'zh-TW']) {
    const { default: messages } = await import('../src/i18n/locales/' + tag + '.js')
    for (const key of ['cloud', 'device', 'grid', 'list', 'checking', 'blocked', 'scope', 'importHere']) {
      assert.ok(messages.libraryUi[key], tag + ' ' + key)
    }
  }
})

// 编译真实视图，外部账号、网络和原子控件仅在测试中替换。
const url = code => 'data:text/javascript;base64,' + Buffer.from(code).toString('base64')
async function view(name, fixture, inlineTemplate = true) {
  const filename = name + '.vue'
  const source = readFileSync(new URL('../src/' + filename, import.meta.url), 'utf8')
  const { descriptor } = parse(source, { filename })
  const mock = url(fixture)
  const code = compileScript(descriptor, { id: name, inlineTemplate }).content
    .replace(/from ['"]([^'"]+)['"]/g, (_, key) => {
      if (key === 'vue') return 'from "' + import.meta.resolve('vue') + '"'
      if (['@/utils/libraryPresentation.js', '@/utils/playlistImport.js'].includes(key)) {
        return 'from "' + new URL('../src/' + key.slice(2), import.meta.url).href + '"'
      }
      return 'from "' + mock + '"'
    })
  return (await import(url(code))).default
}

test('歌单网格编辑删除只给所有者，操作按钮独立于打开按钮', async () => {
  const shelf = await view('components/PlaylistShelf', `
    export default 'i'
    export const NButton = 'button', NInput = 'input', locale = { value: 'en' }
  `)
  const app = createSSRApp(shelf, { rows, owner: row => ownsPlaylist({ id: 7 }, row) })
  app.config.globalProperties.$t = key => key
  const html = await renderToString(app)
  assert.match(html, /playlists.edit · Zoo/)
  assert.match(html, /playlists.delete · Zoo/)
  assert.doesNotMatch(html, /playlists.(edit|delete) · Apple/)
  assert.equal(html.match(/class="open"/g).length, 2)
})
test('待确认和过期副本均隐藏旧歌名、数量、时间和封面', async () => {
  for (const [mode, allowed] of [['pending', true], ['retained', false], ['retained', true]]) {
    const local = await view('views/LocalLibraryView', `
      export default 'article'
      export const NButton = 'button', PageShell = 'section', locale = { value: 'zh-CN' }
      export const useRoute = () => ({ name: 'favorites' }), useRouter = () => ({})
      export const initLocalLibrary = () => {}, getLocalLibrary = () => ({ canUseDisplayedLibrary: () => ${allowed} })
      export const openAuthDialog = () => {}, playTracks = () => {}, isCurrentMusic = () => false
      export const localLibraryState = { value: { mode: '${mode}', data: {
        favorites: [{ id: 42, title: '私人收藏' }], playlists: [], downloads: [], favoritesAt: 123
      } } }
    `)
    const app = createSSRApp(local)
    app.config.globalProperties.$t = key => key
    const html = await renderToString(app)
    if (mode === 'retained' && allowed) {
      assert.match(html, /清除本机副本/)
      assert.match(html, /<article/)
    } else {
      assert.match(html, /libraryUi.checking/)
      assert.doesNotMatch(html, /<article|<img|私人收藏|收藏同步|清除本机副本/)
    }
  }
})
test('导入仅限本人目标，转入后台后继续消费 SSE，完成仅同步一次', async t => {
  const component = await view('views/UserPlaylistsView', `
    export default { BASE_URL: '' }
    export const NButton = 'button', NCard = 'div', NInput = 'input', NModal = 'div', NSelect = 'select',
      NSpinner = 'div', NTag = 'div', PageShell = 'section'
    export const useRoute = () => ({ query: { target: '1' } }), useRouter = () => ({})
    export const verifiedUser = () => ({ id: 7 }), useToast = () => ({ success() {}, error() {} })
    export const t = key => key, openAuthDialog = () => {}
    export const beginPlaylistRead = () => ({ isCurrent: () => true, applyVip() {} })
    import { ref } from '${import.meta.resolve('vue')}'
    export const remotePlaylistsVersion = ref(0)
    export const captureMutationSession = () => ({}), refreshPlaylistsAfterImport = () => globalThis.syncCount++
    export const avatarUrl = () => '', musicCoverUrl = () => ''
  `, false)
  const oldStorage = Object.getOwnPropertyDescriptor(globalThis, 'localStorage')
  Object.defineProperty(globalThis, 'localStorage', { value: { getItem: () => 'test' }, configurable: true })
  globalThis.syncCount = 0
  t.after(() => {
    delete globalThis.syncCount
    if (oldStorage) Object.defineProperty(globalThis, 'localStorage', oldStorage)
    else delete globalThis.localStorage
  })
  let controller, signal, target, vm
  t.mock.method(globalThis, 'fetch', async (path, options) => {
    if (path === '/api/user/playlists') return Response.json({ success: true, playlists: rows })
    signal = options.signal
    target = options.body.get('targetPlaylistId')
    return new Response(new ReadableStream({ start(c) { controller = c } }), { headers: { 'Content-Type': 'text/event-stream' } })
  })
  await renderToString(createSSRApp({ setup() { vm = component.setup({}, { expose() {} }); return () => null } }))
  await vm.fetchPlaylists()
  vm.openImportDialog('netease')
  vm.sourceInput.value = '12345'
  assert.deepEqual(vm.targetPlaylistOptions.value.map(item => item.value), ['1'])
  vm.importForm.value.targetPlaylistId = '2'
  assert.equal(vm.canStartImport.value, false)
  vm.importForm.value.targetPlaylistId = '1'
  const result = vm.startImport()
  await flush()
  vm.closeImportDialog()
  assert.equal(target, '1')
  assert.equal(signal.aborted, false)
  assert.equal(vm.showImport.value, false)
  const send = (event, data) => controller.enqueue(new TextEncoder().encode('event: ' + event + '\ndata: ' + JSON.stringify(data) + '\n\n'))
  controller.enqueue(new TextEncoder().encode('event: start\r'))
  controller.enqueue(new TextEncoder().encode('\ndata: {"total":2}\r\n\r\n'))
  send('track', { index: 1, status: 'imported' })
  send('track', { index: 1, status: 'imported' })
  await flush()
  assert.equal(vm.importPercent.value, 50)
  vm.openImportDialog('netease')
  assert.equal(vm.showImport.value, true)
  send('done', { total: 2, imported: 1, existed: 1, failed: 0 })
  controller.close()
  await result
  assert.equal(vm.importPercent.value, 100)
  assert.equal(globalThis.syncCount, 1)
})

test('换账号后，旧资料不能授权新会话，即使昵称和账号 ID 相同', async t => {
  let token = 'first'
  const previous = ['localStorage', 'window', 'StorageEvent'].map(k => [k, Object.getOwnPropertyDescriptor(globalThis, k)])
  t.after(() => {
    for (const [key, descriptor] of previous) {
      if (descriptor) Object.defineProperty(globalThis, key, descriptor)
      else delete globalThis[key]
    }
  })
  Object.defineProperty(globalThis, 'localStorage', { configurable: true, value: { getItem: () => token } })
  globalThis.window = { dispatchEvent() {} }
  globalThis.StorageEvent = class {}
  const source = readFileSync(new URL('../src/utils/userStore.js', import.meta.url), 'utf8')
    .replace("from 'vue'", 'from "' + import.meta.resolve('vue') + '"')
    .replace('@/utils/sessionGuard.js', new URL('../src/utils/sessionGuard.js', import.meta.url).href)
    .replace('@/utils/requestDeadline.js', new URL('../src/utils/requestDeadline.js', import.meta.url).href)
    .replace("import API_CONFIG from '@/config/apiConfig.js'", 'const API_CONFIG = { BASE_URL: "" }')
  const store = await import(url(source))
  store.setUser({ id: 7 })
  assert.equal(store.verifiedUser().id, 7)
  token = 'second'
  assert.equal(store.getUser(), null)
  assert.equal(store.verifiedUser(), null)
  store.setUser({ id: 7 })
  assert.equal(store.verifiedUser().id, 7)
  token = null
  assert.equal(store.verifiedUser(), null)
})

test('换号后旧资料请求未完成也能加载 B，B 断网不能读出 A', async () => {
  let token = 'A', finish
  globalThis.localStorage = { getItem: () => token }
  globalThis.window = { dispatchEvent() {} }
  globalThis.StorageEvent = class {}
  const code = readFileSync(new URL('../src/utils/userStore.js', import.meta.url), 'utf8')
    .replace("from 'vue'", 'from "' + import.meta.resolve('vue') + '"')
    .replace('@/utils/sessionGuard.js', new URL('../src/utils/sessionGuard.js', import.meta.url).href)
    .replace('@/utils/requestDeadline.js', new URL('../src/utils/requestDeadline.js', import.meta.url).href)
    .replace("import API_CONFIG from '@/config/apiConfig.js'", 'const API_CONFIG = { BASE_URL: "" }')
  const store = await import(url(code + '\n// 换号'))
  store.setUser({id:1})
  const calls = []
  globalThis.fetch = async (_, options) => {
    calls.push(options.headers.Authorization)
    if (token === 'A') return new Promise(r => { finish = r })
    throw new TypeError()
  }
  const pending = store.loadUserInfo({force:true})
  token = 'B'
  const b = store.loadUserInfo()
  const duplicate = store.loadUserInfo()
  assert.deepEqual(calls, ['A','B'])
  assert.equal(await b, null)
  assert.equal(await duplicate, null)
  finish(Response.json({success:true,data:{user:{id:1}}}))
  assert.equal(await pending, null)
  assert.equal(store.getUser(), null)
})
