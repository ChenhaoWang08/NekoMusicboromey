<script setup>
import { computed, ref, watch, onBeforeUnmount } from 'vue'
import { NButton, NInput, NModal, NSelect } from '@/ui'
import API_CONFIG from '@/config/apiConfig.js'
import { locale, t } from '@/i18n'
import { useAuth } from '@/composables/useAuth'
import { captureMutationSession, refreshPlaylistsAfterImport } from '@/localLibrary/runtime.js'

const open = defineModel({ type: Boolean, default: false })
const props = defineProps({ playlists: { type: Array, default: () => [] } })
const emit = defineEmits(['imported'])
const { token: authToken } = useAuth()
const zh = computed(() => String(locale.value).startsWith('zh'))
const label = (cn, en) => zh.value ? cn : en
const mode = ref('public')
const share = ref('')
const storefront = ref('us')
const appleToken = ref('')
const library = ref([])
const libraryId = ref('')
const preview = ref(null)
const targetMode = ref('new')
const targetName = ref('')
const targetId = ref('')
const busy = ref('')
const error = ref('')
const progress = ref(null)
const results = ref([])
const summary = ref(null)
let operation = null

const sourceOptions = computed(() => [
  { value: 'public', label: label('分享链接或歌单 ID', 'Share link or playlist ID') },
  { value: 'library', label: label('已授权的 Apple Music 资料库', 'Authorized Apple Music library') },
])
const libraryOptions = computed(() => library.value.map(p => ({ value: p.id, label: p.name })))
const destinationOptions = computed(() => [
  { value: 'new', label: label('创建新歌单', 'Create a playlist') },
  { value: 'existing', label: label('加入已有歌单', 'Add to existing playlist'), disabled: !props.playlists.length },
])
const playlistOptions = computed(() => props.playlists.map(p => ({ value: String(p.id), label: p.name })))
const sourceReady = computed(() => mode.value === 'public' ? !!share.value.trim()
  : !!appleToken.value.trim() && !!libraryId.value)
const canImport = computed(() => !!preview.value?.tracks?.length && !busy.value && !summary.value &&
  (targetMode.value === 'new' ? !!targetName.value.trim() : !!targetId.value))

function clearPreview() {
  preview.value = null
  summary.value = null
  progress.value = null
  results.value = []
  error.value = ''
}

watch([share, storefront, libraryId], clearPreview)
watch(appleToken, () => {
  library.value = []
  libraryId.value = ''
  clearPreview()
})
watch(mode, () => {
  appleToken.value = ''
  library.value = []
  libraryId.value = ''
  clearPreview()
})

function cancelOperation() {
  const old = operation
  operation = null
  old?.controller.abort()
  busy.value = ''
}

watch(authToken, () => {
  cancelOperation()
  appleToken.value = ''
  library.value = []
  libraryId.value = ''
  clearPreview()
  open.value = false
}, { flush: 'sync' })
onBeforeUnmount(() => {
  cancelOperation()
  // Apple authorization is never written to localStorage, IndexedDB, URLs or logs by this dialog.
  appleToken.value = ''
})

function begin(kind) {
  if (busy.value || !authToken.value || localStorage.getItem('userToken') !== authToken.value) return null
  const op = { token: authToken.value, controller: new AbortController() }
  operation = op
  busy.value = kind
  error.value = ''
  return op
}
function current(op) {
  return operation === op && !op.controller.signal.aborted && authToken.value === op.token &&
    localStorage.getItem('userToken') === op.token
}
function end(op) {
  if (operation === op) { operation = null; busy.value = '' }
}
function headers(op, personal) {
  const h = { Authorization: 'Bearer ' + op.token }
  if (personal) h['Music-User-Token'] = appleToken.value.trim()
  return h
}
function params() {
  const p = new URLSearchParams()
  if (mode.value === 'library') p.set('libraryPlaylistId', libraryId.value)
  else if (share.value.trim().startsWith('pl.')) {
    p.set('playlistId', share.value.trim())
    p.set('storefront', storefront.value.trim())
  } else p.set('url', share.value.trim())
  return p
}
async function request(op, endpoint, { personal = false, body = null } = {}) {
  if (!current(op)) throw new DOMException('Session changed', 'AbortError')
  const response = await fetch(API_CONFIG.BASE_URL + '/loser/applemusic/' + endpoint, {
    method: body ? 'POST' : 'GET', body, headers: headers(op, personal),
    cache: 'no-store', redirect: 'error', signal: op.controller.signal,
  })
  if (!current(op)) throw new DOMException('Session changed', 'AbortError')
  if (!response.ok) {
    const data = await response.json().catch(() => ({}))
    throw new Error(data.message || label('Apple Music 请求失败', 'Apple Music request failed') + ' (' + response.status + ')')
  }
  return response
}
function report(op, e) {
  if (current(op) && e.name !== 'AbortError') error.value = e.message ||
    label('导入失败', 'Import failed')
}

async function loadLibrary() {
  if (!appleToken.value.trim()) return
  const op = begin('library')
  if (!op) return
  library.value = []
  libraryId.value = ''
  try {
    const response = await request(op, 'library', { personal: true })
    const body = await response.json()
    if (!current(op)) return
    if (!body.success || !Array.isArray(body.data?.playlists)) throw new Error(body.message || 'Invalid playlist response')
    library.value = body.data.playlists
    if (!library.value.length) error.value = label('Apple Music 未返回可用歌单。', 'Apple Music returned no available playlists.')
  } catch (e) { report(op, e) }
  finally { end(op) }
}
async function inspect() {
  if (!sourceReady.value) return
  const op = begin('preview')
  if (!op) return
  clearPreview()
  try {
    const response = await request(op, 'getSongListDetail?' + params().toString(), { personal: mode.value === 'library' })
    const body = await response.json()
    if (!current(op)) return
    if (!body.success || !Array.isArray(body.data?.tracks)) throw new Error(body.message || 'Invalid playlist response')
    preview.value = body.data
    targetName.value = String(body.data.name || 'Apple Music').slice(0, 255)
    targetMode.value = 'new'
    targetId.value = ''
  } catch (e) { report(op, e) }
  finally { end(op) }
}

async function readEvents(response, op) {
  if (!response.body || !String(response.headers.get('Content-Type')).includes('text/event-stream')) {
    throw new Error(label('导入服务未返回进度流', 'Import service did not return an event stream'))
  }
  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  let terminal = false
  const completed = new Set()
  let added = 0
  const frame = (raw) => {
    let event = ''
    const data = []
    for (const line of raw.split('\n')) {
      if (line.startsWith('event:')) event = line.slice(6).trim()
      else if (line.startsWith('data:')) data.push(line.slice(5).trimStart())
    }
    if (!event || !data.length || terminal || !current(op)) return
    const value = JSON.parse(data.join('\n'))
    if (event === 'start') {
      progress.value = { total: Number(value.total) || 0, completed: 0, added: 0 }
    } else if (event === 'track' && ['existed', 'imported', 'failed'].includes(value.status)) {
      if (completed.has(value.index)) return
      completed.add(value.index)
      if (value.playlistAdded === true) added++
      if (value.status === 'failed') {
        // Limit UI rendering, not the reported failure count.
        if (results.value.length < 30) results.value.push({ title: value.title, artist: value.artist, message: value.message })
      }
      progress.value = { total: Number(value.total) || 0, completed: completed.size, added }
    } else if (event === 'done') {
      terminal = true
      summary.value = { ...value, added }
    } else if (event === 'error') {
      terminal = true
      throw new Error(value.message || label('导入失败', 'Import failed'))
    }
  }
  try {
    while (!terminal && current(op)) {
      const { done, value } = await reader.read()
      if (done) { buffer += decoder.decode(); break }
      buffer += decoder.decode(value, { stream: true })
      buffer = buffer.replace(/\r\n/g, '\n')
      let boundary
      while ((boundary = buffer.indexOf('\n\n')) !== -1) {
        frame(buffer.slice(0, boundary))
        buffer = buffer.slice(boundary + 2)
      }
      if (buffer.length > 1024 * 1024) throw new Error('Import response frame is too large')
    }
    if (buffer.trim() && !terminal && current(op)) frame(buffer)
    if (!terminal && current(op)) throw new Error(label('连接中断；请检查目标歌单，不要重复提交。', 'Connection interrupted; inspect the target playlist before retrying.'))
  } finally { try { await reader.cancel() } catch {} }
}

async function importPlaylist() {
  if (!canImport.value) return
  const op = begin('import')
  if (!op) return
  const session = captureMutationSession()
  try {
    summary.value = null
    results.value = []
    progress.value = { total: preview.value.tracks.length, completed: 0, added: 0 }
    const body = params()
    if (targetMode.value === 'new') body.set('targetPlaylistName', targetName.value.trim())
    else body.set('targetPlaylistId', targetId.value)
    const response = await request(op, 'pull', { personal: mode.value === 'library', body })
    await readEvents(response, op)
    if (current(op) && summary.value) {
      void refreshPlaylistsAfterImport(session)
      emit('imported')
    }
  } catch (e) { report(op, e) }
  finally { end(op) }
}
</script>

<template>
  <NModal v-model="open" :title="label('导入 Apple Music 歌单', 'Import Apple Music playlist')" size="lg"
    :mask-closable="!busy" :esc-closable="!busy" :show-close="!busy">
    <div class="am-import">
      <p class="am-import__hint">
        {{ label('读取 Apple Music 曲目名单并匹配本站曲库。不直接下载 Apple Music 音频。', 'Read Apple Music track metadata and match the NekoMusic catalog. No direct Apple Music audio downloads.') }}
      </p>
      <label>{{ label('来源', 'Source') }}</label>
      <NSelect v-model="mode" :options="sourceOptions" :disabled="!!busy" />
      <template v-if="mode === 'public'">
        <label for="am-share">{{ label('Apple Music 分享链接或 pl. 歌单 ID', 'Apple Music share link or pl. playlist ID') }}</label>
        <NInput id="am-share" v-model="share" maxlength="2048" :disabled="!!busy" placeholder="https://music.apple.com/..." />
        <template v-if="share.trim().startsWith('pl.')">
          <label for="am-region">{{ label('地区（两位 storefront 代码）', 'Storefront (two-letter region)') }}</label>
          <NInput id="am-region" v-model="storefront" maxlength="2" :disabled="!!busy" placeholder="us" />
        </template>
      </template>
      <template v-else>
        <p class="am-import__hint">
          {{ label('仅使用通过与本站配置对应的 MusicKit 应用正式授权取得的 Music User Token，不是 Apple ID 密码。本站不保存此令牌。选择 Apple 返回的收藏歌曲（Favorite Songs）或任意歌单；若收藏歌单未返回，请在 Apple Music 中将收藏曲目复制到可读取的普通歌单。', 'Use a Music User Token obtained by authorizing a MusicKit app associated with this site's Apple Music developer configuration, not your Apple ID password. NekoMusic does not persist this token. Select Favorite Songs if Apple exposes it, or another playlist; if absent, copy favorites into a readable playlist in Apple Music.') }}
        </p>
        <label for="am-user-token">Music User Token</label>
        <NInput id="am-user-token" v-model="appleToken" type="password" autocomplete="off" maxlength="8192" :disabled="!!busy" />
        <NButton variant="secondary" :disabled="!!busy || !appleToken.trim()" @click="loadLibrary">
          {{ label('读取我的 Apple Music 歌单', 'Load my Apple Music playlists') }}
        </NButton>
        <NSelect v-if="library.length" v-model="libraryId" :options="libraryOptions" :disabled="!!busy"
          :placeholder="label('选择歌单（包括 Apple 返回的收藏歌单）', 'Choose a playlist (including favorites if available)')" />
      </template>
      <NButton variant="secondary" :disabled="!!busy || !sourceReady" @click="inspect">
        {{ label('读取歌曲名单', 'Read track list') }}
      </NButton>
      <p v-if="busy && busy !== 'import'" role="status">{{ label('读取中…', 'Loading…') }}</p>
      <template v-if="preview">
        <strong>{{ preview.name }} · {{ preview.tracks.length }} {{ label('首可解析歌曲', 'importable songs') }}</strong>
        <p v-if="preview.skipped" class="am-import__hint">
          {{ label('跳过不支持或元数据不完整的条目：', 'Unsupported or incomplete entries skipped: ') }}{{ preview.skipped }}
        </p>
        <ol class="am-import__tracks">
          <li v-for="(track, index) in preview.tracks.slice(0, 10)" :key="index">{{ track.title }} · {{ track.artist }}</li>
        </ol>
        <p v-if="preview.tracks.length > 10" class="am-import__hint">{{ label('以上仅为预览，导入处理完整可解析名单。', 'Preview only; import processes the complete parsed list.') }}</p>
        <label>{{ label('导入目标', 'Destination') }}</label>
        <NSelect v-model="targetMode" :options="destinationOptions" :disabled="!!busy" />
        <NInput v-if="targetMode === 'new'" v-model="targetName" maxlength="255" :disabled="!!busy"
          :placeholder="label('新歌单名称', 'New playlist name')" />
        <NSelect v-else v-model="targetId" :options="playlistOptions" :disabled="!!busy"
          :placeholder="label('选择已有歌单', 'Choose an existing playlist')" />
      </template>
      <template v-if="progress">
        <p role="status">{{ label('已处理', 'Processed') }} {{ progress.completed }}/{{ progress.total }}
          · {{ label('实际加入', 'Added') }} {{ progress.added }}</p>
        <progress :max="Math.max(1, progress.total)" :value="progress.completed" />
      </template>
      <p v-if="summary" role="status">
        {{ label('导入结束：实际新增', 'Import complete: added') }} {{ summary.added }}
        · {{ label('站内命中', 'Local matches') }} {{ summary.existed }}
        · {{ label('插件入库', 'Plugin imports') }} {{ summary.imported }}
        · {{ label('未匹配或失败', 'Unmatched or failed') }} {{ summary.failed }}
      </p>
      <details v-if="results.length">
        <summary>{{ label('未匹配或失败的曲目（最多展示 30 首）', 'Unmatched or failed tracks (up to 30)') }}</summary>
        <ul><li v-for="(row, index) in results" :key="index">{{ row.title }} · {{ row.artist }} — {{ row.message }}</li></ul>
      </details>
      <p v-if="error" role="alert" class="am-import__error">{{ error }}</p>
    </div>
    <template #footer>
      <NButton variant="ghost" :disabled="!!busy" @click="open = false">{{ t('common.cancel') }}</NButton>
      <NButton variant="primary" :disabled="!canImport" @click="importPlaylist">
        {{ label('开始站内匹配并导入', 'Match and import') }}
      </NButton>
    </template>
  </NModal>
</template>

<style scoped>
.am-import { display: grid; gap: var(--n-space-3, 12px); }
.am-import__hint { color: var(--n-text-muted); font-size: var(--n-text-sm); margin: 0; }
.am-import__tracks { max-height: 12rem; overflow: auto; margin: 0; padding-left: 1.5rem; }
.am-import__tracks li { overflow-wrap: anywhere; }
.am-import__error { color: var(--n-danger, #d65a5a); overflow-wrap: anywhere; }
.am-import progress { width: 100%; }
</style>
