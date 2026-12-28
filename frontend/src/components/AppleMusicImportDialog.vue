<script setup>
import { computed, ref, shallowRef, watch, onBeforeUnmount } from 'vue'
import { NButton, NInput, NModal, NSelect } from '@/ui'
import API_CONFIG from '@/config/apiConfig.js'
import { captureMutationSession, refreshPlaylistsAfterImport } from '@/localLibrary/runtime.js'
import { getToken, getUser, loadUserInfo } from '@/utils/userStore.js'
import { disconnectMusic, loadMusicKit, ownsMusicSession, rememberMusicSession } from '@/utils/appleMusicKit.js'
import { readAppleFiles, parseSongText } from '@/utils/appleLibrary.js'

const open = defineModel({ type: Boolean, default: false })
const props = defineProps({
  playlists: { type: Array, default: () => [] },
  consumeSse: { type: Function, required: true }
})
const emit = defineEmits(['complete'])
const modes = { local: '本地资料库', catalog: '分享链接', library: '在线授权' }
const mode = ref('local')
const fileInput = ref(null)
const inputText = ref('')
const local = computed(() => mode.value === 'local')
const selectedList = computed(() => local.value && library.value.find(p => p.id === sourceId.value))
const unmatched = ref([])
const added = ref(0)
const resume = shallowRef(null)
const url = ref('')
const library = shallowRef([])
const sourceId = ref('')
const targetId = ref('')
const targetName = ref('')
const phase = ref('')
const busy = computed(() => !!phase.value)
const importing = computed(() => phase.value === 'import')
const ready = ref(false)
const connected = ref(false)
const error = ref('')
const current = ref('')
const total = ref(0)
const finished = ref(0)
const summary = ref(null)
const completed = new Set()
let kit = null
let active = null
let refreshTimer
let refreshAt = 0

const sourceOptions = computed(() => library.value.map(p => ({ value: p.id, label: p.tracks ? p.name + ' · ' + p.tracks.length + ' 首' : p.name })))
const targetOptions = computed(() => [{ value: '', label: '创建新歌单' },
  ...props.playlists.map(p => ({ value: String(p.id), label: p.name }))])
const canStart = computed(() => !busy.value && !summary.value &&
  (mode.value === 'catalog' ? !!url.value.trim() : !!sourceId.value && (local.value || connected.value)) &&
  (!!targetId.value || !!targetName.value.trim()))

watch(sourceId, (id, previous) => {
  const oldName = library.value.find(p => p.id === previous)?.name
  if (id && (!targetName.value.trim() || targetName.value === oldName?.slice(0, 255))) {
    targetName.value = (library.value.find(p => p.id === id)?.name || '').slice(0, 255)
  }
})

function clearLibrary() {
  library.value = []
  sourceId.value = ''
  connected.value = false
}

function reset() {
  active?.abort()
  active = null
  clearTimeout(refreshTimer)
  kit = null
  ready.value = false
  phase.value = ''
  error.value = ''
  current.value = ''
  url.value = ''
  inputText.value = ''
  resume.value = null
  unmatched.value = []
  added.value = 0
  targetId.value = ''
  targetName.value = ''
  total.value = 0
  finished.value = 0
  summary.value = null
  completed.clear()
  clearLibrary()
}
watch(open, value => {
  if (!value) {
    reset()
    mode.value = 'local'
  }
})
watch(() => getUser()?.id, (id, previous) => {
  if (previous && previous !== id) open.value = false
})
onBeforeUnmount(reset)

function switchMode(next) {
  if (mode.value === next) return
  reset()
  mode.value = next
  if (next === 'library') prepare()
}

function loadLocal(files) {
  if (busy.value || summary.value) return
  if (files && !files.length) return
  return run('parse', async signal => {
    const result = files ? await readAppleFiles(Array.from(files), signal) : parseSongText(inputText.value)
    signal.throwIfAborted()
    library.value = result.map((list, i) => ({ ...list, id: String(i + 1) }))
    sourceId.value = '1'
    targetName.value = result[0].name
    targetId.value = ''
    inputText.value = ''
  })
}

function anotherList() {
  const next = library.value.findIndex(p => p.id === sourceId.value) + 1
  sourceId.value = library.value[next % library.value.length].id
  targetId.value = ''
  targetName.value = selectedList.value.name
  summary.value = null
  unmatched.value = []
  error.value = ''
}

async function post(endpoint, fields, signal) {
  const token = getToken()
  if (!token) throw new Error('请先登录 NekoMusic')
  const headers = { Authorization: 'Bearer ' + token }
  if (fields.tracks) headers['Content-Type'] = 'application/json'
  const response = await fetch(API_CONFIG.BASE_URL + '/loser/apple/' + endpoint, {
    method: 'POST', headers,
    body: fields.tracks ? JSON.stringify(fields) : new URLSearchParams(fields), cache: 'no-store', signal
  })
  if (!response.ok) {
    const body = await response.json().catch(() => ({}))
    const failure = new Error(body.message || body.msg || 'Apple Music 请求失败，请稍后重试')
    failure.code = body.code
    throw failure
  }
  return response
}

async function run(action, task) {
  if (busy.value) return
  const controller = new AbortController()
  active = controller
  phase.value = action
  error.value = ''
  try {
    await task(controller.signal)
  } catch (e) {
    if (controller.signal.aborted) return
    if (e.code === 'APPLE_AUTH_REQUIRED') {
      clearLibrary()
      try {
        await disconnectMusic(kit)
      } catch {
        if (controller.signal.aborted) return
        ready.value = false
        error.value = '清除旧授权失败，请重试'
        return
      }
    }
    if (!controller.signal.aborted) {
      error.value = phase.value === 'authorize'
        ? '未完成授权。请允许浏览器打开 Apple 登录窗口，然后重试。'
        : e.message || '连接失败，请稍后重试'
    }
  } finally {
    if (active === controller) {
      phase.value = ''
      active = null
    }
  }
}

// 预先配置 SDK，让 authorize() 能在点击事件内立即打开 Apple 窗口。
function prepare() {
  return run('prepare', async signal => {
    ready.value = false
    const user = getUser() || await loadUserInfo()
    signal.throwIfAborted()
    if (!user?.id) throw new Error('请先登录 NekoMusic')
    const response = await post('web-token', {}, signal)
    const { data } = await response.json()
    signal.throwIfAborted()
    if (!data?.developerToken || !(data.expiresIn > 0)) throw new Error('网页授权暂不可用，请稍后重试')
    refreshAt = Date.now() + data.expiresIn * 1000
    const sdk = await loadMusicKit()
    signal.throwIfAborted()
    const instance = await sdk.configure({
      developerToken: data.developerToken,
      app: { name: 'NekoMusic', build: '1.0' },
    }).catch(() => { throw new Error('暂时无法连接 Apple Music，请稍后重试') })
    signal.throwIfAborted()
    kit = instance
    if (kit.musicUserToken && !ownsMusicSession(user.id)) {
      await disconnectMusic(kit)
      signal.throwIfAborted()
    }
    ready.value = true
    clearTimeout(refreshTimer)
    refreshTimer = setTimeout(() => {
      if (open.value && mode.value === 'library' && !connected.value && !busy.value) prepare()
    }, Math.max(1000, refreshAt - Date.now() - 60000))
    if (kit.isAuthorized && ownsMusicSession(user.id)) await readLibrary(signal)
  })
}

async function readLibrary(signal) {
  phase.value = 'library'
  const response = await post('library', { musicUserToken: musicToken() }, signal)
  const body = await response.json()
  signal.throwIfAborted()
  if (!Array.isArray(body.data?.playlists)) throw new Error('无法读取 Apple Music 歌单')
  library.value = body.data.playlists
  sourceId.value = library.value[0]?.id || ''
  if (!library.value.length) error.value = '资料库中暂时没有可导入的歌单。'
}

function musicToken() {
  if (!kit?.musicUserToken || !ownsMusicSession(getUser()?.id)) {
    throw Object.assign(new Error('请重新连接 Apple Music'), { code: 'APPLE_AUTH_REQUIRED' })
  }
  connected.value = true
  return kit.musicUserToken
}

function connect() {
  // 页面在后台暂停计时后，先换取有效的网页令牌，再由用户点击打开授权窗口。
  if (Date.now() >= refreshAt) return prepare()
  return run('authorize', async signal => {
    const owner = getUser()?.id
    await kit.authorize()
    signal.throwIfAborted()
    if (!owner || owner !== getUser()?.id || !kit.musicUserToken) throw new Error()
    rememberMusicSession(owner)
    await readLibrary(signal)
  })
}

function disconnect() {
  return run('disconnect', async signal => {
    clearLibrary()
    targetName.value = ''
    ready.value = false
    await disconnectMusic(kit)
    signal.throwIfAborted()
    ready.value = true
  })
}

function start() {
  if (!canStart.value) return
  return run('import', async signal => {
    const session = captureMutationSession()
    current.value = ''
    total.value = 0
    finished.value = resume.value?.stats.total || 0
    completed.clear()
    const tracks = selectedList.value?.tracks
    added.value = resume.value?.added || 0
    unmatched.value = unmatched.value.slice(0, resume.value?.missing || 0)
    const owner = getUser()?.id
    const stats = resume.value ? { ...resume.value.stats } : { total: 0, existed: 0, imported: 0, failed: 0 }
    if (tracks) total.value = tracks.length
    let destination = resume.value?.destination || Number(targetId.value)
    do {
      signal.throwIfAborted()
      if (owner !== getUser()?.id) throw new Error('登录状态已变更，请重新导入')
      const target = destination ? { targetPlaylistId: destination } : { targetPlaylistName: targetName.value.trim() }
      const offset = stats.total
      completed.clear()
      const fields = tracks
        ? { tracks: tracks.slice(offset, offset + 500), ...target }
        : mode.value === 'catalog'
          ? { mode: 'catalog', playlistUrl: url.value.trim(), ...target }
          : { mode: 'library', playlistId: sourceId.value, musicUserToken: musicToken(), ...target }
      const response = await post('pull', fields, signal)
      if (!response.body || !(response.headers.get('Content-Type') || '').includes('text/event-stream')) {
        throw new Error('导入进度流不可用')
      }
      let done = false
      await props.consumeSse(response.body, (event, data) => {
        if (signal.aborted) return
        if (event === 'start') {
          if (!tracks) total.value = Number(data.total) || 0
          else if (data.targetPlaylistId > 0) {
            destination = data.targetPlaylistId
            // 首批创建歌单后即记下目标。重试从上个完整批次继续，同一批已加入的歌曲由服务端去重。
            resume.value = { destination, stats: { ...stats }, added: added.value, missing: unmatched.value.length }
          }
        }
        if (event === 'track') {
          current.value = [data.title, data.artist, data.message].filter(Boolean).join(' · ')
          const index = offset + data.index
          if (['imported', 'existed', 'failed'].includes(data.status) && !completed.has(index)) {
            completed.add(index)
            finished.value = offset + completed.size
            if (data.playlistAdded) added.value++
            if (data.status === 'failed') unmatched.value.push(data.title + ' - ' + data.artist)
          }
        }
        if (event === 'done') {
          if (tracks && (data.total !== fields.tracks.length || !destination)) return
          done = true
          for (const key of Object.keys(stats)) stats[key] += Number(data[key]) || 0
          finished.value = stats.total
        }
        if (event === 'error') error.value = data.message || '导入失败'
      })
      signal.throwIfAborted()
      if (!done || error.value) throw new Error(error.value || '导入连接已断开，请查看站内通知')
      if (tracks) resume.value = { destination, stats: { ...stats }, added: added.value, missing: unmatched.value.length }
    } while (tracks && stats.total < tracks.length)
    resume.value = null
    summary.value = stats
    void refreshPlaylistsAfterImport(session)
    emit('complete')
  })
}
</script>

<template>
  <NModal v-model="open" title="导入 Apple Music 歌单" :mask-closable="!importing" :esc-closable="!importing" :show-close="!importing">
    <div class="apple-import">
      <div class="apple-import__choices" role="group" aria-label="导入来源">
        <NButton v-for="(label, item) in modes" :key="item"
          :aria-label="item === 'library' ? '我的 Apple Music' : item === 'catalog' ? '公开分享链接' : label"
          :variant="mode === item ? 'primary' : 'secondary'" :aria-pressed="mode === item"
          :disabled="importing || !!summary" @click="switchMode(item)">
          {{ label }}
        </NButton>
      </div>
      <p v-if="resume && !importing" role="status">已完成 {{ resume.stats.total }} / {{ total }} 首。继续导入将使用同一个目标歌单。</p>
      <template v-else-if="local && !summary && !importing">
        <input ref="fileInput" hidden type="file" accept=".zip,.json,.xml,.txt,.tsv" multiple
          @change="loadLocal($event.target.files); $event.target.value = ''" />
        <template v-if="!sourceId">
          <button class="apple-import__drop" type="button" :disabled="busy" @click="fileInput.click()"
            @dragover.prevent @drop.prevent="loadLocal($event.dataTransfer.files)">
            <strong>{{ busy ? '正在本机读取…' : '选择或拖入资料库文件' }}</strong>
            <span>支持 Apple 原始 ZIP、JSON、iTunes XML 和 TXT</span>
          </button>
          <details>
            <summary>怎么获取资料库？</summary>
            <p>登录 <a href="https://privacy.apple.com/" target="_blank" rel="noopener noreferrer">Apple 数据和隐私</a>，选择「获取数据拷贝」，勾选 Apple 媒体服务信息。收到 Apple 通知后下载 ZIP，无需解压。准备数据可能需要几天。</p>
            <p>使用电脑上的 iTunes 也可以选择「文件 → 资料库 → 导出资料库」，保存为 XML。</p>
          </details>
          <details>
            <summary>已有歌曲清单？直接粘贴</summary>
            <NInput v-model="inputText" textarea :rows="3" placeholder="歌名 - 歌手，每行一首" aria-label="歌曲清单" />
            <NButton size="sm" :disabled="busy || !inputText.trim()" @click="loadLocal()">识别歌曲</NButton>
          </details>
        </template>
        <template v-else>
          <div class="apple-import__connection">
            <label>选择要导入的内容</label>
            <NButton size="sm" variant="ghost" :disabled="busy" @click="clearLibrary(); error = ''">重新选择文件</NButton>
          </div>
          <NSelect v-model="sourceId" :options="sourceOptions" aria-label="选择要导入的内容" :disabled="busy" />
          <p v-if="selectedList?.skipped">另有 {{ selectedList.skipped }} 条记录无法识别，已跳过。</p>
          <details v-if="selectedList">
            <summary>预览歌曲</summary>
            <p v-for="(track, i) in selectedList.tracks.slice(0, 5)" :key="i">{{ track.title }} · {{ track.artist }}</p>
          </details>
        </template>
        <p>文件只在本机读取。仅用所选歌曲的歌名和歌手匹配站内曲库。导入后的站内歌单可被其他人搜索到。</p>
      </template>
      <template v-else-if="mode === 'catalog'">
        <label for="apple-playlist-url">歌单分享链接</label>
        <NInput id="apple-playlist-url" v-model="url" placeholder="https://music.apple.com/..." maxlength="2048" :disabled="busy || !!summary" />
      </template>
      <template v-else-if="mode === 'library'">
        <p>授权后，NekoMusic 会读取你的歌单列表，并用所选歌单的歌曲信息匹配站内音乐。不会修改 Apple Music 资料库。</p>
        <p v-if="phase === 'prepare'" role="status">正在准备连接…</p>
        <NButton v-else-if="!ready" @click="prepare">重试</NButton>
        <NButton v-else-if="!connected" :loading="busy" @click="connect">
          {{ phase === 'authorize' ? '请在 Apple 窗口中允许访问' : '连接 Apple Music' }}
        </NButton>
        <div v-else class="apple-import__connection">
          <span role="status">{{ phase === 'library' ? '正在读取歌单…' : '已连接 Apple Music' }}</span>
          <NButton size="sm" variant="ghost" :disabled="busy" @click="disconnect">断开连接</NButton>
        </div>
        <NButton v-if="connected && !busy && !library.length" @click="run('library', readLibrary)">重新读取歌单</NButton>
        <template v-if="library.length">
          <label>选择要导入的歌单</label>
          <NSelect v-model="sourceId" :options="sourceOptions" aria-label="选择要导入的歌单" :disabled="busy || !!summary" />
        </template>
      </template>
      <template v-if="!summary && !importing && !resume && (mode === 'catalog' || sourceId)">
        <label>导入到</label>
        <NSelect v-model="targetId" :options="targetOptions" aria-label="导入到" :disabled="busy || !!summary" />
        <NInput v-if="!targetId" v-model="targetName" placeholder="新歌单名称" aria-label="新歌单名称" maxlength="255" :disabled="busy || !!summary" />
      </template>
      <div v-if="importing || summary" role="status">
        <p>{{ finished }} / {{ total || '…' }}</p>
        <progress v-if="total" :value="finished" :max="total" />
        <p>{{ current }}</p>
      </div>
      <p v-if="summary && local">导入完成。已添加 {{ added }} 首，重复或未加入 {{ summary.existed - added }} 首，未匹配 {{ summary.failed }} 首。</p>
      <p v-else-if="summary">导入完成。曲库已有 {{ summary.existed }} 首，新入库 {{ summary.imported }} 首，失败 {{ summary.failed }} 首。</p>
      <details v-if="summary && unmatched.length">
        <summary>查看未匹配的歌曲</summary>
        <NInput textarea readonly :model-value="unmatched.join('\n')" aria-label="未匹配歌曲" />
      </details>
      <p v-if="error" role="alert" class="apple-import__error">{{ error }}</p>
    </div>
    <template #footer>
      <NButton variant="ghost" :disabled="importing" @click="open = false">关闭</NButton>
      <NButton v-if="summary && local && library.length > 1" variant="primary" @click="anotherList">继续导入其他歌单</NButton>
      <NButton v-if="!summary && (mode === 'catalog' || sourceId)" variant="primary" :loading="importing" :disabled="!canStart" @click="start">{{ resume && !importing ? '继续导入' : '开始导入' }}</NButton>
    </template>
  </NModal>
</template>

<style scoped>
.apple-import { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--n-space-3); }
.apple-import__choices { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: var(--n-space-2); }
.apple-import__choices :deep(.n-btn) { padding-inline: 2px; font-size: clamp(12px, 3.5vw, 14px); }
.apple-import__connection { display: flex; align-items: center; flex-wrap: wrap; justify-content: space-between; gap: var(--n-space-1); }
.apple-import p { margin: 0; color: var(--n-text-muted); overflow-wrap: anywhere; }
.apple-import progress { width: 100%; }
.apple-import .apple-import__error { color: var(--n-danger); }
.apple-import__drop { display: grid; gap: 6px; cursor: pointer; font: inherit; color: var(--n-text); padding: 22px 12px; background: var(--n-surface-soft); border: 1px dashed var(--n-accent-line); border-radius: var(--n-radius-control); }
.apple-import__drop:hover { background: var(--n-surface-hover); }
.apple-import__drop span { font-size: 13px; color: var(--n-text-muted); }
.apple-import summary { cursor: pointer; color: var(--n-accent); }
.apple-import details[open] > * + * { margin-top: var(--n-space-2); }
.apple-import a { text-decoration: underline; color: inherit; }
</style>
