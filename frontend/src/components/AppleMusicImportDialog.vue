<script setup>
import { computed, ref, watch, onBeforeUnmount } from 'vue'
import { NButton, NInput, NModal, NSelect } from '@/ui'
import API_CONFIG from '@/config/apiConfig.js'
import { captureMutationSession, refreshPlaylistsAfterImport } from '@/localLibrary/runtime.js'
import { getToken, getUser, loadUserInfo } from '@/utils/userStore.js'
import { disconnectMusic, loadMusicKit, ownsMusicSession, rememberMusicSession } from '@/utils/appleMusicKit.js'

const open = defineModel({ type: Boolean, default: false })
const props = defineProps({
  playlists: { type: Array, default: () => [] },
  consumeSse: { type: Function, required: true }
})
const emit = defineEmits(['complete'])
const mode = ref('catalog')
const url = ref('')
const library = ref([])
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

const sourceOptions = computed(() => library.value.map(p => ({ value: p.id, label: p.name })))
const targetOptions = computed(() => [{ value: '', label: '创建新歌单' },
  ...props.playlists.map(p => ({ value: String(p.id), label: p.name }))])
const canStart = computed(() => !busy.value && !summary.value &&
  (mode.value === 'catalog' ? !!url.value.trim() : !!sourceId.value && connected.value) &&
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
    mode.value = 'catalog'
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

async function post(endpoint, fields, signal) {
  const token = getToken()
  if (!token) throw new Error('请先登录 NekoMusic')
  const response = await fetch(API_CONFIG.BASE_URL + '/loser/apple/' + endpoint, {
    method: 'POST', headers: { Authorization: 'Bearer ' + token },
    body: new URLSearchParams(fields), cache: 'no-store', signal
  })
  if (!response.ok) {
    const body = await response.json().catch(() => ({}))
    const failure = new Error(body.message || 'Apple Music 请求失败，请稍后重试')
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
    finished.value = 0
    completed.clear()
    const target = targetId.value ? { targetPlaylistId: targetId.value } : { targetPlaylistName: targetName.value.trim() }
    const response = await post('pull', mode.value === 'catalog'
      ? { mode: 'catalog', playlistUrl: url.value.trim(), ...target }
      : { mode: 'library', playlistId: sourceId.value, musicUserToken: musicToken(), ...target }, signal)
    if (!response.body || !(response.headers.get('Content-Type') || '').includes('text/event-stream')) {
      throw new Error('导入进度流不可用')
    }
    await props.consumeSse(response.body, (event, data) => {
      if (signal.aborted) return
      if (event === 'start') total.value = Number(data.total) || 0
      if (event === 'track') {
        current.value = [data.title, data.artist, data.message].filter(Boolean).join(' · ')
        if (['imported', 'existed', 'failed'].includes(data.status)) {
          completed.add(data.index)
          finished.value = completed.size
        }
      }
      if (event === 'done') {
        summary.value = data
        finished.value = Number(data.total) || finished.value
      }
      if (event === 'error') error.value = data.message || '导入失败'
    })
    signal.throwIfAborted()
    if (!summary.value && !error.value) throw new Error('导入连接已断开，请查看站内通知')
    if (summary.value) {
      void refreshPlaylistsAfterImport(session)
      emit('complete')
    }
  })
}
</script>

<template>
  <NModal v-model="open" title="导入 Apple Music 歌单" :mask-closable="!importing" :esc-closable="!importing" :show-close="!importing">
    <div class="apple-import">
      <div class="apple-import__choices" role="group" aria-label="导入来源">
        <NButton v-for="item in ['catalog', 'library']" :key="item"
          :variant="mode === item ? 'primary' : 'secondary'" :aria-pressed="mode === item"
          :disabled="importing || !!summary" @click="switchMode(item)">
          {{ item === 'catalog' ? '公开分享链接' : '我的 Apple Music' }}
        </NButton>
      </div>
      <template v-if="mode === 'catalog'">
        <label for="apple-playlist-url">歌单分享链接</label>
        <NInput id="apple-playlist-url" v-model="url" placeholder="https://music.apple.com/..." maxlength="2048" :disabled="busy || !!summary" />
      </template>
      <template v-else>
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
      <template v-if="mode === 'catalog' || sourceId">
        <label>导入到</label>
        <NSelect v-model="targetId" :options="targetOptions" aria-label="导入到" :disabled="busy || !!summary" />
        <NInput v-if="!targetId" v-model="targetName" placeholder="新歌单名称" aria-label="新歌单名称" maxlength="255" :disabled="busy || !!summary" />
      </template>
      <div v-if="importing || summary" role="status">
        <p>{{ finished }} / {{ total || '…' }}</p>
        <progress v-if="total" :value="finished" :max="total" />
        <p>{{ current }}</p>
      </div>
      <p v-if="summary">导入完成。曲库已有 {{ summary.existed }} 首，新入库 {{ summary.imported }} 首，失败 {{ summary.failed }} 首。</p>
      <p v-if="error" role="alert" class="apple-import__error">{{ error }}</p>
    </div>
    <template #footer>
      <NButton variant="ghost" :disabled="importing" @click="open = false">关闭</NButton>
      <NButton v-if="!summary && (mode === 'catalog' || sourceId)" variant="primary" :loading="importing" :disabled="!canStart" @click="start">开始导入</NButton>
    </template>
  </NModal>
</template>

<style scoped>
.apple-import { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--n-space-3); }
.apple-import__choices { display: grid; grid-template-columns: repeat(auto-fit, minmax(145px, 1fr)); gap: var(--n-space-2); }
.apple-import__choices :deep(.n-btn) { padding-inline: var(--n-space-2); }
.apple-import__connection { display: flex; align-items: center; flex-wrap: wrap; justify-content: space-between; gap: var(--n-space-1); }
.apple-import p { margin: 0; color: var(--n-text-muted); overflow-wrap: anywhere; }
.apple-import progress { width: 100%; }
.apple-import .apple-import__error { color: var(--n-danger); }
</style>
