import { renderToString } from 'vue/server-renderer'
import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { parse, compileScript } from 'vue/compiler-sfc'
import { createSSRApp, createRenderer, nextTick, markRaw, reactive } from 'vue'
import { isPlaybackShortcut, playerGain, cycleFocus } from '../src/utils/playerControls.js'

const source = name => readFileSync(new URL('../src/' + name + '.vue', import.meta.url), 'utf8')
const url = code => 'data:text/javascript;base64,' + Buffer.from(code).toString('base64')
const track = id => ({ id, title: String(id), lyrics: '', duration: 100 })

// 直接运行真实组件的 setup 和命令处理器。用可控的签发顺序与媒体对象验证竞态，不联网。
async function engine(previewSite, storage = new Map()) {
  const requests = []
  const messages = []
  const media = markRaw({
    paused: true, currentTime: 0, readyState: 2, duration: 35, seekable: { length: 1 },
    starts: 0, pause() { this.paused = true }, getAttribute() { return 'src' },
    async play() { this.paused = false; this.starts++ },
  })
  globalThis.localStorage = { getItem: k => storage.get(k) ?? null, setItem: (k,v) => storage.set(k,v), removeItem: k => storage.delete(k) }
  globalThis.window = new EventTarget()
  globalThis.location = { origin: 'https://test.invalid' }
  globalThis.fetch = async () => ({ json: async () => ({ success:false }) })
  globalThis.playerFixture = {
    resolveMediaUrl(id) {
      return new Promise(resolve => requests.push(() => resolve(location.origin + '/media/music/' + id + '/hq.mp3')))
    },
    toast: { warning: m => messages.push(m), error: m => messages.push(m), info: m => messages.push(m) },
  }
  const mock = url(`
    export default { BASE_URL: '' }
    export const usePlayerFavorite = () => ({})
    export const NButton = 'button', NModal = 'aside', previewSite = ${previewSite}, previewOffline = {value:false}
    export const useRouter = () => ({currentRoute: {value:{path:'/'}}}), t = k => k, useToast = () => globalThis.playerFixture.toast
    export const resolveMediaUrl = id => globalThis.playerFixture.resolveMediaUrl(id), parseLyricsPayload = () => []
    export const requestStemSeparation = (...args) => globalThis.separate(...args), attachAudioElement = null, unlockAudioAnalyser = () => {}, clearUrlHash = null
    export const fetchComments = async () => ({}), musicCoverUrl = () => ''
  `)
  const { descriptor } = parse(source('components/GlobalPlayer'))
  const code = compileScript(descriptor, { id: 'player' }).content.replace(/from ['"]([^'"]+)['"]/g, (_, key) => {
    const target = key === 'vue' ? url(`export * from '${import.meta.resolve('vue')}'; export function onMounted() {}`) : key.startsWith('@/utils/playerControls') ||
      key.startsWith('@/utils/coverFallback') ? new URL('../src/' + key.slice(2), import.meta.url).href : mock
    return 'from "' + target + '"'
  })
  const component = (await import(url(code))).default
  let player
  // 客户端渲染器保留 Vue 的 watch 调度，但不挂载浏览器媒体会话和心跳。
  const renderer = createRenderer({ createComment: () => ({}), insert() {} })
  const app = renderer.createApp({ ...component, setup(props, ctx) {
    player = component.setup(props, ctx)
    return () => null
  } })
  app.mount({})
  player.audioPlayer.value = media
  return { player, requests, media, messages }
}

for (const preview of [false, true]) {
  const label = preview ? '试听' : '普通'
  test(label + '：首个地址未返回时暂停，迟到结果不能起播', async () => {
    const {player, requests, media} = await engine(preview)
    const pending = player.switchToTrack(track(4855))
    player.togglePlayPause()
    requests[0]()
    await pending
    assert.equal(media.starts, 0)
    assert.equal(player.isPlaying.value, false)
  })
  test(label + '：快速切歌反序返回，只允许最后一次播放，暂停后复用原音频', async () => {
    const { player, requests, media } = await engine(preview)
    const first = player.switchToTrack(track(4855))
    const second = player.switchToTrack(track(69465))
    requests[1]()
    await second
    requests[0]()
    await first
    assert.equal(media.starts, 1)
    assert.match(player.audioSrc.value, /69465/)
    player.handlePlayerCommand({detail:{action:'pause'}})
    assert.ok(media.paused)
    assert.equal(player.audioPlayer.value, media)
    player.updateSeekable()
    player.seekTo(9)
    assert.equal(media.currentTime, 9)
    player.volume.value = .4
    await nextTick()
    assert.equal(media.volume,.4)
  })
}
test('试听：白名单以外不签发，35 秒结束后不循环、不自动重连', async () => {
  const {player, requests, media, messages} = await engine(true)
  await player.switchToTrack(track(1))
  assert.equal(requests.length, 0)
  assert.match(messages[0], /指定曲目/)
  const pending = player.switchToTrack(track(4855))
  requests[0]()
  await pending
  media.currentTime = 35
  player.onTimeUpdate()
  player.onAudioEnded()
  player.reconnected()
  assert.ok(media.paused)
  assert.equal(requests.length, 1)
  assert.equal(messages.filter(m => m.includes('结束')).length,1)
})
test('主音量与分轨音量相乘，静音和音量上限有效', () => {
  assert.equal(playerGain(.5,.4),.2)
  assert.equal(playerGain(0,1),0)
  assert.equal(playerGain(2),1)
})
test('空格不抢表单、按钮、输入法与组合键', () => {
  const event = { code:'Space', target:{closest:()=>null} }
  assert.ok(isPlaybackShortcut(event))
  for (const key of ['repeat','altKey','isComposing','defaultPrevented','metaKey','ctrlKey','shiftKey'])
    assert.ok(!isPlaybackShortcut({...event,[key]:true}))
  assert.ok(!isPlaybackShortcut({...event,target:{closest:()=>({})}}))
})
test('焦点在首尾循环，跳过禁用项', () => {
  const button = () => ({tabIndex:0, closest:()=>null, getClientRects:()=>[1], focus(){document.activeElement=this}})
  const first = button(), last = button()
  const root = { querySelectorAll:()=>[{...button(),disabled:true},first,last], contains:()=>true }
  globalThis.document = {activeElement:last}
  const tab = {key:'Tab',preventDefault(){}}
  cycleFocus(tab,root)
  assert.equal(document.activeElement,first)
  cycleFocus({...tab,shiftKey:true},root)
  assert.equal(document.activeElement,last)
})

test('断线取消未完成的签发，恢复网络不自动请求媒体', async () => {
  const {player,requests,media} = await engine(true)
  const task = player.switchToTrack(track(4855))
  player.disconnected()
  requests[0]()
  await task
  player.reconnected()
  assert.equal(media.starts,0)
  assert.equal(requests.length,1)
  assert.equal(player.isPlaying.value,false)
})

test('切换账号后，旧签发不能写回', async () => {
  const {player,requests,media} = await engine(true)
  const task = player.switchToTrack(track(4855))
  player.invalidateLfmlPlayer()
  requests[0]()
  await task
  assert.equal(media.starts,0)
  assert.equal(player.currentMusic.value,null)
  assert.equal(player.audioSrc.value,'')
})

test('播放桥只回传真实媒体时间，未就绪禁止定位，解码失败停止重试', async () => {
  const {player,requests,media,messages} = await engine(false)
  let state
  window.addEventListener('playerStateChange',event => { state = event.detail })
  const task = player.switchToTrack(track(4855))
  requests[0]()
  await task
  player.seekTo(17)
  assert.notEqual(media.currentTime,17)
  media.currentTime = 6
  player.onTimeUpdate()
  assert.equal(state.currentTime,6)
  media.error = {code:3}
  await player.onAudioError()
  assert.equal(requests.length,1)
  assert.equal(state.isPlaying,false)
  assert.equal(messages.at(-1),'player.decodeError')
})

test('队列渲染复用传入顺序，字符串与数值编号对齐，禁播项不能点击', async () => {
  const {descriptor} = parse(source('components/PlayerQueue'))
  const code = compileScript(descriptor,{id:'queue',inlineTemplate:true}).content
    .replace(/from ['"]vue['"]/g,'from "' + import.meta.resolve('vue') + '"')
    .replace(/from ['"]@\/icons\/NIcon.vue['"]/g,'from "' + url("export default 'i'") + '"')
  const app = createSSRApp((await import(url(code))).default, {
    tracks:[track(4855),{...track(69465),playable:false}],currentId:'4855'
  })
  const html = await renderToString(app)
  assert.match(html,/aria-current="true"/)
  assert.match(html,/disabled/)
  assert.ok(html.indexOf('4855') < html.indexOf('69465'))
})

async function detailEngine() {
  const { descriptor } = parse(source('views/PlayerView'))
  const commands = []
  globalThis.document = { hidden:false, activeElement:null }
  globalThis.fullFixture = { playback:reactive({ currentMusic:track(4855), isPlaying:true, currentTime:8, duration:35, canSeek:true }),
    sendPlayerCommand:(...args) => commands.push(args) }
  const mock = url(`
    import { ref } from '${import.meta.resolve('vue')}'
    export default {}
    export const useRoute = () => ({ params:{id:'4855'},query:{} }), useRouter = () => ({}), useToast = () => ({success(){},error(){},info(){}})
    export const usePlaybackBridge = () => globalThis.fullFixture, useLiteMode = () => ({lite:ref(false)})
    export const tide={drops:true,glass:true}, analyserReady = ref(true), analyserFailed=ref(false), previewSite=true, t = k => k
    export const usePlayerFavorite = () => ({})
    export const NButton='button', NModal='aside', NSkeleton='i', parseLyricsPayload=null, musicCoverUrl=null
    export const resolveMediaUrl=()=>Promise.resolve("/mock"), downloadTrack=null
    export const createVideoRenderJob=()=>globalThis.createJob(), fetchVideoRenderStatus=()=>globalThis.readJob(), downloadVideoRenderFile=null
    export const syncUserVipFromPlaylistsApi=null, USER_VIP_SYNC_EVENT=null, tryOpenMusicDetailInApp=null
    export const verifiedUser=()=>null, getUser=()=>null, isMobileDevice=()=>false, applyPageSeo=null, DEFAULT_ROBOTS=null, PRIVATE_ROBOTS=null, SITE_ORIGIN=null
    export const cycleFocus=null, isPlaybackShortcut=null
  `)
  const code = compileScript(descriptor,{id:'detail'}).content.replace(/from ['"]([^'"]+)['"]/g,
    (_,key) => 'from "' + (key === 'vue' ? import.meta.resolve('vue') : mock) + '"')
  const component = (await import(url(code))).default
  let page
  await renderToString(createSSRApp({...component, setup(props,ctx) {
    page = component.setup(props,ctx)
    return () => null
  }}))
  page.currentMusic.value = track(4855)
  return { page, commands }
}

test('视频迟到的状态或提交结果不能覆盖新账号或新曲目', async () => {
  let owner = 'A', finish
  globalThis.localStorage = { getItem: key => key === 'userToken' ? owner : null }
  const { page } = await detailEngine()
  globalThis.readJob = () => new Promise(resolve => { finish = resolve })
  const query = page.checkVideoJobFromQuery('old')
  owner = 'B'
  finish({status:'done'})
  await query
  assert.equal(page.videoRenderReady.value, false)
  let calls = 0
  globalThis.createJob = () => new Promise(resolve => { calls++; finish = resolve })
  page.videoWatermarkChoice.value = true
  const submit = page.confirmVideoRender()
  await page.confirmVideoRender()
  assert.equal(calls,1)
  page.currentMusic.value = track(22)
  finish({jobId:'stale'})
  await submit
  assert.notEqual(page.videoRenderJobId.value,'stale')
  assert.equal(page.videoRenderSubmitted.value,false)
})

test('沉浸页：同曲详情加载时延续播放状态，异曲不借用进度', async () => {
  const { page, commands } = await detailEngine()
  page.currentMusic.value = null
  assert.equal(page.currentTime.value, 8)
  assert.equal(page.isPlaying.value, true)
  assert.equal(page.duration.value, 35)
  assert.equal(page.seekAllowed.value, true)
  page.currentMusic.value = track(69465)
  assert.equal(page.currentTime.value, 0)
  assert.equal(page.isPlaying.value, false)
  assert.equal(page.seekAllowed.value, false)
  assert.deepEqual(commands, [])
})

test('沉浸页：等待另一首歌的详情时不显示正在播放的曲目状态', async () => {
  const { page } = await detailEngine()
  page.currentMusic.value = null
  page.route.params.id = '69465'
  assert.equal(page.currentTime.value, 0)
  assert.equal(page.isPlaying.value, false)
  assert.equal(page.seekAllowed.value, false)
})

test('沉浸页：六种风格与频谱共享专辑背景，雨景仅叠加视频', async () => {
  const { page, commands } = await detailEngine()
  const view = source('views/PlayerView')
  const album = view.match(/<AlbumBackground[^]*?\/>/)[0]
  assert.match(album, /:active="albumEnabled"/)
  assert.match(album, /:playing="dynamicAllowed"/)
  assert.doesNotMatch(album, /scene|spectrum|:key=/)
  assert.match(view, /<TideWeather v-if="scene !== 'original' && !rainy && currentMusic"/)
  assert.equal(page.albumEnabled.value, false)
  page.backgroundReady.value = true
  for (const scene of ['original', 'rain', 'storm', 'lake', 'sun', 'dusk']) {
    page.settingsOpen.value = true
    page.chooseScene(scene, true)
    assert.equal(page.albumEnabled.value, true)
    assert.equal(page.dynamicAllowed.value, false)
    page.settingsOpen.value = false
    assert.equal(page.albumEnabled.value, true)
    assert.equal(page.dynamicAllowed.value, true)
    assert.equal(page.spectrumVisible.value, true)
    assert.equal(page.rainy.value, scene === 'rain' || scene === 'storm')
  }
  globalThis.fullFixture.playback.isPlaying = false
  assert.equal(page.albumEnabled.value, true)
  assert.equal(page.dynamicAllowed.value, false)
  assert.equal(page.spectrumVisible.value, true)
  globalThis.fullFixture.playback.isPlaying = true
  page.visible.value = false
  assert.equal(page.albumEnabled.value, true)
  assert.equal(page.dynamicAllowed.value, false)
  page.visible.value = true
  page.lite.value = true
  assert.equal(page.albumEnabled.value, false)
  page.lite.value = false
  page.chooseScene('rain', false)
  assert.equal(page.albumEnabled.value, false)
  assert.deepEqual(commands, [])
})

test('沉浸页：频谱自动跟随当前曲目，保留雨景和设置入口，不触发点播', async () => {
  const { page, commands } = await detailEngine()
  const view = source('views/PlayerView')
  assert.doesNotMatch(view, /player\.spectrum|audio-lines/)
  assert.match(view, /<SpectrumCanvas v-if="spectrumVisible"/)
  assert.match(view, /<TideSettings compact/)
  page.backgroundReady.value = true
  assert.equal(page.spectrumVisible.value, true)
  globalThis.fullFixture.playback.isPlaying = false
  await nextTick()
  assert.equal(page.isPlaying.value, false)
  assert.equal(page.dynamicAllowed.value, false)
  assert.equal(page.spectrumVisible.value, true, '暂停时保留画布，避免封面和歌词跳动')
  assert.match(view, /<SpectrumCanvas[^>]*:active="isPlaying"/)
  globalThis.fullFixture.playback.isPlaying = true
  await nextTick()
  assert.equal(page.isPlaying.value, true)
  assert.equal(page.spectrumVisible.value, true)
  page.chooseScene('rain', true)
  assert.equal(page.spectrumVisible.value, true)
  assert.doesNotMatch(view, /<RainFilm[^>]*spectrum/i)
  page.visible.value = false
  assert.equal(page.spectrumVisible.value, false)
  page.visible.value = true
  assert.equal(page.spectrumVisible.value, true)
  page.currentMusic.value = track(69465)
  assert.equal(page.spectrumVisible.value, false)
  assert.deepEqual(commands, [])
})

test('沉浸页：展开收起不重新点播，歌词定位与画面开关不会生成第二条媒体流', async () => {
  const { page, commands } = await detailEngine()
  page.playRouteMusic()
  page.backgroundReady.value = true
  assert.equal(page.currentTime.value,8)
  assert.equal(page.dynamicAllowed.value,true)
  page.visible.value = false
  assert.equal(page.dynamicAllowed.value,false)
  page.onLyricSeek(36)
  assert.deepEqual(commands,[])
  page.onLyricSeek(12)
  page.close()
  assert.deepEqual(commands,[['seek',{time:12}]])
})

test('普通：新标签只读取已有进度，不签发、不抢播，主动继续从保存位置播放', async () => {
  const { player, requests, media } = await engine(false)
  localStorage.setItem('currentPlayingMusic', JSON.stringify(track(12)))
  const saved = JSON.stringify({ currentTime: 16.5, isPlaying: true, duration: 35 })
  localStorage.setItem('globalPlayerState', saved)
  player.handleStorageChange({ key: 'globalPlayerState', newValue: saved })
  assert.equal(player.currentTime.value, 16.5)
  assert.equal(player.isPlaying.value, false)
  player.updateGlobalPlayerState()
  assert.equal(localStorage.getItem('globalPlayerState'), saved)
  assert.equal(requests.length, 0)
  player.togglePlayPause()
  requests[0]()
  await new Promise(resolve => setImmediate(resolve))
  assert.equal(media.starts, 1)
  assert.equal(media.currentTime, 16.5)
  const restart = player.switchToTrack(track(12))
  await restart
  assert.equal(media.currentTime, 0.1)
})

test('普通：恢复时忽略越界、非数值与上一首的进度', async () => {
  const { player, requests, media } = await engine(false)
  for (const value of [-1, 100, Infinity, 'bad']) assert.equal(player.resumePosition(value, 100), 0)
  const task = player.switchToTrack(track(8), 17)
  requests[0]()
  await task
  assert.equal(media.currentTime, 0.1)
})

test('普通：等待恢复时主动暂停，旧地址返回不能重新起播', async () => {
  const { player, requests, media } = await engine(false)
  localStorage.setItem('currentPlayingMusic', JSON.stringify(track(9)))
  localStorage.setItem('globalPlayerState', JSON.stringify({ currentTime: 13, duration: 35 }))
  player.restoreSnapshot()
  player.togglePlayPause()
  player.togglePlayPause()
  requests[0]()
  await new Promise(resolve => setImmediate(resolve))
  assert.equal(media.starts, 0)
  assert.equal(player.isPlaying.value, false)
})

test('普通：另一页面明确接手时停止旧音频，不回写或重复签发', async () => {
  const { player, requests, media } = await engine(false)
  const task = player.switchToTrack(track(10))
  requests[0]()
  await task
  const newer = JSON.stringify({ currentTime: 11, duration: 35, isPlaying: true })
  localStorage.setItem('globalPlayerState', newer)
  player.handleStorageChange({ key: 'globalPlayerState', newValue: '{}' })
  assert.equal(media.paused, false)
  player.handleStorageChange({ key: 'globalPlayerState', newValue: newer })
  assert.equal(media.paused, false)
  localStorage.setItem('neko.playback.claim', '123')
  player.handleStorageChange({ key: 'neko.playback.claim', newValue: '123' })
  assert.equal(media.paused, true)
  assert.equal(player.isPlaying.value, false)
  assert.equal(player.audioSrc.value, '')
  player.onTimeUpdate()
  await player.onAudioError()
  assert.equal(requests.length, 1)
  assert.equal(localStorage.getItem('globalPlayerState'), newer)
})

test('普通：接手信号只在实际播放后发送一次，不在签发或缓冲时抢占', async () => {
  const { player, requests, media } = await engine(false)
  const task = player.switchToTrack(track(4))
  player.syncActualPlayback()
  assert.equal(localStorage.getItem('neko.playback.claim'), null)
  requests[0]()
  await task
  player.syncActualPlayback()
  const signal = localStorage.getItem('neko.playback.claim')
  assert.ok(signal)
  player.syncActualPlayback()
  assert.equal(localStorage.getItem('neko.playback.claim'), signal)
  player.handleStorageChange({key:'neko.playback.claim', newValue:'过期'})
  assert.equal(media.paused, false)
})

test('试听：普通页面交接信号不触发试听签发和进度覆盖', async () => {
  const { player, requests } = await engine(true)
  localStorage.setItem('neko.playback.claim','123')
  player.handleStorageChange({key:'neko.playback.claim',newValue:'123'})
  assert.equal(requests.length, 0)
  assert.equal(player.currentTime.value, 0)
})

test('普通点播按失败原因提示，不保留假播放状态，不自动重复签发', async () => {
  for (const [status,key] of [[401,'common.needLogin'],[403,'player.playDenied'],[404,'player.notPlayable'],
    [429,'player.playLimited'],[500,'player.playUrlFailed'],[0,'common.networkError']]) {
    const {player,media,messages} = await engine(false)
    let calls = 0
    globalThis.playerFixture.resolveMediaUrl = async () => {
      calls++
      throw status ? Object.assign(new Error(), { status }) : new TypeError()
    }
    await player.switchToTrack(track(13))
    assert.equal(calls,1)
    assert.equal(player.isPlaying.value,false)
    assert.equal(media.starts,0)
    assert.deepEqual(messages,[key])
  }
})

test('关闭视频选段后取消尚未完成的音频请求，不创建播放器', async () => {
  const { page } = await detailEngine()
  const previous = globalThis.fetch
  let signal
  globalThis.fetch = (_, options) => new Promise((resolve, reject) => {
    signal = options.signal
    signal.addEventListener('abort', () => reject(new DOMException('', 'AbortError')))
  })
  try {
    const task = page.toggleClipPreview()
    await new Promise(resolve => setImmediate(resolve))
    page.closeVideoModal()
    assert.equal(signal.aborted,true)
    await task
    assert.equal(page.clipPreviewPlaying.value,false)
  } finally { globalThis.fetch = previous }
})

test('试听：获准曲目签发被拒时给出服务端拒绝提示，进度不虚增也不重试', async () => {
  const {player, media, messages} = await engine(true)
  let calls = 0
  globalThis.playerFixture.resolveMediaUrl = async () => {
    calls++
    throw Object.assign(new Error(), { status: 403 })
  }
  await player.switchToTrack(track(4855))
  assert.deepEqual(messages, ['player.previewDenied'])
  assert.equal(calls, 1)
  assert.equal(player.currentTime.value, 0)
  assert.equal(player.progress.value, 0)
  assert.equal(player.isPlaying.value, false)
  assert.equal(media.starts, 0)
  assert.equal(player.audioSrc.value, '')
})

test('试听：恢复旧起播标记时归零，保留中途及片段结束进度', async () => {
  const {player} = await engine(true)
  for (const [stored, expected] of [[0.1,0], ['0.1',0], [8.5,8.5], [35,35], [undefined,0]]) {
    player.restorePreviewPosition(stored)
    assert.equal(player.currentTime.value, expected)
    assert.equal(player.progress.value, expected)
  }
})

test('视频提交成功后即使请求已结束也不能重复创建', async () => {
  globalThis.localStorage = {getItem: () => 'A'}
  const {page} = await detailEngine()
  let posts = 0
  globalThis.createJob = async () => ({ jobId: String(++posts), remainingToday: 0 })
  await page.confirmVideoRender()
  await page.confirmVideoRender()
  assert.equal(posts, 1)
  assert.equal(page.videoRenderRemainingToday.value, 0)
  page.resetVideoContext()
})

test('旧成片链接必须与当前歌曲匹配', async () => {
  globalThis.localStorage = {getItem: () => 'A'}
  const {page} = await detailEngine()
  globalThis.readJob = async () => ({jobId:'old',musicId:99,status:'done'})
  await page.checkVideoJobFromQuery('old')
  assert.equal(page.videoRenderReady.value,false)
})

test('视频预览失败关闭时仅恢复原来播放的同一首曲目', async () => {
  globalThis.localStorage = {getItem: () => 'A'}
  globalThis.window = new EventTarget()
  globalThis.fetch = async () => { throw new DOMException('', 'AbortError') }
  const {page,commands} = await detailEngine()
  page.openVideoRenderDialog()
  await page.toggleClipPreview()
  globalThis.fullFixture.playback.isPlaying = false
  page.closeVideoModal()
  page.closeVideoModal()
  assert.equal(commands.filter(([key]) => key === 'play').length,1)
})

test('任务从等待到处理、查询故障、失败重试、成片查看及换号关闭', async () => {
  let owner = 'A'
  globalThis.localStorage = {getItem: () => owner}
  const {page} = await detailEngine()
  let posts = 0
  globalThis.createJob = async () => ({jobId:'demo'+(++posts)})
  const status = async phase => {
    const jobId = page.videoRenderJobId.value
    globalThis.readJob = async () => ({jobId,musicId:4855,status:phase})
    await page.checkVideoJobFromQuery(jobId,0)
  }
  await page.confirmVideoRender()
  await status('pending')
  assert.equal(page.videoRenderSubmitted.value,true)
  await status('processing')
  assert.equal(page.videoProcessing.value,true)
  globalThis.readJob = async () => { throw new Error('offline') }
  await page.checkVideoJobFromQuery('demo1')
  await page.confirmVideoRender()
  assert.equal(posts,1)
  await status('failed')
  await page.confirmVideoRender()
  assert.equal(posts,2)
  await status('done')
  page.openResult()
  assert.equal(page.resultOpen.value,true)
  assert.match(page.resultSource.value,/demo2\/download$/)
  owner = 'B'
  page.onVideoIdentityChange({key:'userToken'})
  assert.equal(page.resultSource.value,'')
  assert.equal(page.videoRenderReady.value,false)
})

test('游客禁止提交，普通账号使用水印及原截取长度，VIP 降级重置选段', async () => {
  let owner = null
  globalThis.localStorage = {getItem: () => owner}
  const {page} = await detailEngine()
  let posts = 0
  globalThis.createJob = async () => { posts++; return {} }
  page.openVideoRenderDialog()
  await page.confirmVideoRender()
  assert.equal(page.videoModalOpen.value,false)
  owner = 'A'
  page.userIsVip.value = true
  page.openVideoRenderDialog()
  page.clipStartSec.value = 80
  assert.equal(page.clipPreviewDurationSec.value,20)
  page.handleVipSync()
  assert.equal(page.clipStartSec.value,70)
  assert.equal(page.clipPreviewDurationSec.value,30)
  assert.equal(page.videoWatermarkChoice.value,true)
  page.videoWatermarkChoice.value = false
  await page.confirmVideoRender()
  assert.equal(posts,0)
})

const split = {vocalsUrl:'/derived/v',accompanimentUrl:'/derived/a'}
async function mixer() {
  const state = await engine(false)
  const {player,media} = state
  player.currentMusic.value = {...track(4855),language:'国语'}
  player.audioSrc.value = '/original'
  player.stemAccompanimentPlayer.value = markRaw({...media})
  media.currentTime = 8
  globalThis.separate = async () => split
  return state
}

test('分轨命中已有结果，调音量、校时、关闭后回到原声', async () => {
  const {player,media,requests} = await mixer()
  await player.toggleStemEnabled()
  assert.equal(player.stemPhase.value,'active')
  assert.equal(player.audioSrc.value,split.vocalsUrl)
  const backing = player.stemAccompanimentPlayer.value
  backing.currentTime = 2
  player.syncStemAccompaniment()
  assert.equal(backing.currentTime,8)
  player.stemInstrumental.value = 0
  player.applyStemGains()
  assert.equal(backing.volume,0)
  player.resetStemGains()
  assert.equal(player.stemInstrumental.value,1)
  const restore = player.toggleStemEnabled()
  requests[0]?.()
  await restore
  assert.match(player.audioSrc.value,/4855|original/)
  assert.equal(media.currentTime,8)
  assert.equal(backing.paused,true)
  assert.equal(player.stemAccompanimentSrc.value,'')
})

test('分轨关闭后迟到的元数据不能回拨新曲', async () => {
  const {player,media,requests} = await mixer()
  let late
  media.readyState = 0
  media.addEventListener = (_,callback) => { late = callback }
  await player.toggleStemEnabled()
  const previous = late
  media.readyState = 2
  const restore = player.toggleStemEnabled()
  requests[0]?.()
  await restore
  player.currentMusic.value = track(69464)
  media.currentTime = 2
  previous()
  assert.equal(media.currentTime,2)
})

test('分轨权限拒绝保持原声，取消后忽略状态流和结果', async () => {
  const {player} = await mixer()
  globalThis.separate = async () => {throw new Error('VIP')}
  await player.toggleStemEnabled()
  assert.equal(player.stemEnabled.value,false)
  assert.equal(player.audioSrc.value,'/original')
  let complete, options
  globalThis.separate = (_,opts) => new Promise(resolve => {options = opts; complete = resolve})
  const pending = player.toggleStemEnabled()
  await new Promise(resolve => setImmediate(resolve))
  options.onProgress('queued',{queuePosition:2})
  assert.equal(player.stemStatusMessage.value,'player.stemQueued')
  options.onProgress('chunk',{index:0,totalChunks:3})
  assert.equal(player.stemStatusMessage.value,'player.stemProgress')
  await player.toggleStemEnabled()
  assert.ok(options.signal.aborted)
  complete(split)
  await pending
  assert.equal(player.audioSrc.value,'/original')
  assert.equal(player.stemPhase.value,'idle')
})

test('伴奏加载失败只恢复一次，迟到的原声不能覆盖分轨', async () => {
  const {player,requests} = await mixer()
  const late = player.refreshAudioSrc(player.currentMusic.value)
  await player.toggleStemEnabled()
  requests[0]()
  await late
  assert.equal(player.audioSrc.value,split.vocalsUrl)
  const restore = player.onStemError()
  await player.onStemError()
  assert.equal(requests.length,2)
  requests[1]()
  await restore
  assert.equal(player.stemPhase.value,'error')
  assert.equal(player.stemActive.value,false)
  assert.match(player.audioSrc.value,/4855/)
})

test('纯音乐不启动分离',async()=>{
 const {player}=await mixer()
 player.currentMusic.value.language=' 纯音乐 '
 let calls=0
 globalThis.separate=async()=>{calls++;return split}
 await player.toggleStemEnabled()
 assert.equal(calls,0)
 assert.equal(player.audioSrc.value,'/original')
})
test('分离发现纯音乐时保持原声',async()=>{
 const {player}=await mixer()
 globalThis.separate=async()=>({instrumental:true})
 await player.toggleStemEnabled()
 assert.equal(player.currentMusic.value.language,'纯音乐')
 assert.equal(player.audioSrc.value,'/original')
})
test('换曲后迟到的纯音乐结果不改变新曲',async()=>{
 const {player}=await mixer()
 let done
 globalThis.separate=()=>new Promise(resolve=>{done=resolve})
 const pending=player.toggleStemEnabled()
 await new Promise(resolve => setImmediate(resolve))
 player.currentMusic.value={...track(69465),language:'英语'}
 done({instrumental:true})
 await pending
 assert.equal(player.currentMusic.value.language,'英语')
 assert.equal(player.audioSrc.value,'/original')
})

test('浏览器主音量保留静音和小数，越界及空值回退', async () => {
  const storage = new Map()
  for (const level of [0.37, 0, 0.94]) {
    const { player } = await engine(false, storage)
    player.volume.value = level
    await nextTick()
    assert.equal((await engine(false, storage)).player.volume.value, level)
  }
  for (const invalid of ['-1', '2', 'NaN', ' ']) {
    storage.set('neko:playerVolume', invalid)
    assert.equal((await engine(false, storage)).player.volume.value, 1)
  }
})

test('外部暂停更新底栏，恢复使用同一音频，忽略自然结束前的暂停', async () => {
  const { player, requests, media } = await engine(false)
  const started = player.switchToTrack(track(4))
  requests[0]()
  await started
  const sync = type => player.syncActualPlayback({type, currentTarget:media})
  sync('playing')
  media.pause()
  sync('pause')
  assert.equal(player.isPlaying.value, false)
  player.togglePlayPause()
  assert.equal(requests.length, 1)
  assert.equal(media.paused, false)
  sync('playing')
  media.ended = true
  media.pause()
  sync('pause')
  assert.equal(player.isPlaying.value, true)
})

test('语言未知且详情失败时保留原声，未发起计算', async () => {
  const {player} = await mixer()
  player.currentMusic.value.language = ''
  let calls = 0
  globalThis.separate = async () => { calls++; return split }
  await player.toggleStemEnabled()
  assert.equal(calls, 0)
  assert.equal(player.stemPhase.value, 'error')
  assert.equal(player.audioSrc.value, '/original')
})

test('语言核实与歌词共用在途请求，确认纯音乐后不分轨', async () => {
  const {player} = await mixer()
  delete player.currentMusic.value.language
  delete player.currentMusic.value.lyrics
  let calls = 0, splits = 0
  globalThis.fetch = async () => {
    calls++
    return {ok:true, json:async () => ({success:true,data:{language:'纯音乐',lyrics:'test'}})}
  }
  globalThis.separate = async () => { splits++; return split }
  await Promise.all([player.loadLyrics(4855), player.toggleStemEnabled()])
  assert.equal(calls, 1)
  assert.equal(splits, 0)
  assert.equal(player.currentMusic.value.language, '纯音乐')
  assert.equal(player.audioSrc.value, '/original')
})

test('切换身份后旧分轨的进度与拒绝不能改动当前设置', async () => {
  const {player,messages} = await mixer()
  let rejectJob, progress
  globalThis.separate = (_,opts) => new Promise((_,reject) => {
    rejectJob = reject
    progress = opts.onProgress
  })
  const task = player.toggleStemEnabled()
  await new Promise(resolve => setImmediate(resolve))
  localStorage.setItem('userToken','fixture-next')
  progress('queued',{queuePosition:1})
  rejectJob(new Error('old'))
  await task
  assert.equal(player.stemStatusMessage.value, '')
  assert.equal(messages.length, 0)
  assert.equal(player.audioSrc.value, '/original')
})

test('底栏只保留封面打开播放页，音量与分轨共享入口，纯音乐仍支持静音和恢复', async () => {
  const view = source('components/GlobalPlayer')
  assert.equal(view.match(/@click="goToDetails"/g)?.length, 1)
  assert.match(view, /class="gp-track__open"[^>]*@click="goToDetails"/)
  assert.equal(view.match(/v-model.number="volume"/g)?.length, 1)
  assert.match(view, /v-if="showStemMixer"[\s\S]*v-model.number="volume"[\s\S]*v-if="!instrumental"[\s\S]*@click="toggleStemEnabled"/)
  const { player, requests } = await engine(false)
  player.currentMusic.value = track(4855)
  player.toggleStemMixer()
  assert.equal(player.mixerTitle.value, 'player.volume · player.stemMixer')
  player.currentMusic.value.language = '纯音乐'
  assert.equal(player.mixerTitle.value, 'player.volume')
  assert.equal(player.showStemMixer.value, true)
  player.volume.value = 0.42
  player.toggleMute()
  assert.equal(player.volume.value, 0)
  player.toggleMute()
  assert.equal(player.volume.value, 0.42)
  player.togglePlaylist()
  assert.equal(player.showStemMixer.value, false)
  assert.equal(requests.length, 0)
})
