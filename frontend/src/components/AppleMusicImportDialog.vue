<script setup>
import { computed, ref, watch, onBeforeUnmount } from 'vue'
import { NButton, NInput, NModal, NSelect } from '@/ui'
import API_CONFIG from '@/config/apiConfig.js'
import { captureMutationSession, refreshPlaylistsAfterImport } from '@/localLibrary/runtime.js'

const open = defineModel({ type: Boolean, default: false })
const props = defineProps({
  playlists: { type: Array, default: () => [] },
  consumeSse: { type: Function, required: true }
})
const emit = defineEmits(['complete'])
const mode = ref('catalog')
const url = ref('')
const userToken = ref('')
const library = ref([])
const sourceId = ref('')
const targetId = ref('')
const targetName = ref('')
const busy = ref(false)
const error = ref('')
const current = ref('')
const total = ref(0)
const finished = ref(0)
const summary = ref(null)
const completed = new Set()
let active = null
const sourceOptions = computed(() => library.value.map(p => ({ value: p.id, label: p.name })))
const targetOptions = computed(() => [{ value: '', label: '创建新歌单' },
  ...props.playlists.map(p => ({ value: String(p.id), label: p.name }))])
const canStart = computed(() => !busy.value && !summary.value &&
  (mode.value === 'catalog' ? !!url.value.trim() : !!sourceId.value && !!userToken.value.trim()) &&
  (!!targetId.value || !!targetName.value.trim()))
function clearSource() {
  library.value = []; sourceId.value = ''; userToken.value = ''
}
function reset() {
  active?.abort(); active = null; busy.value = false; error.value = ''; current.value = ''
  mode.value = 'catalog'; url.value = ''; targetId.value = ''; targetName.value = ''
  total.value = 0; finished.value = 0; summary.value = null; completed.clear(); clearSource()
}
watch(open, value => { if (!value) reset() })
watch(mode, clearSource)
watch(userToken, () => { library.value = []; sourceId.value = '' })
onBeforeUnmount(reset)
async function post(path, fields, controller) {
  const token = localStorage.getItem('userToken')
  if (!token) throw new Error('请先登录 NekoMusic')
  const response = await fetch(API_CONFIG.BASE_URL + path, {
    method: 'POST', headers: { Authorization: token },
    body: new URLSearchParams(fields), cache: 'no-store', signal: controller.signal
  })
  if (!response.ok) {
    const body = await response.json().catch(() => ({}))
    throw new Error(body.message || 'Apple Music 导入请求失败')
  }
  return response
}
async function loadLibrary() {
  if (busy.value || !userToken.value.trim()) return
  const controller = new AbortController(); active = controller
  error.value = ''; busy.value = true; library.value = []; sourceId.value = ''
  try {
    const response = await post('/loser/apple/library', { musicUserToken: userToken.value.trim() }, controller)
    const body = await response.json()
    if (active !== controller) return
    if (!body.success || !Array.isArray(body.data?.playlists)) throw new Error('无法读取 Apple Music 歌单')
    library.value = body.data.playlists
    if (!library.value.length) error.value = '当前授权资料库没有可读取的歌单'
  } catch (e) {
    if (active === controller && e.name !== 'AbortError') error.value = e.message
  } finally {
    if (active === controller) { busy.value = false; active = null }
  }
}
async function start() {
  if (!canStart.value) return
  const controller = new AbortController(); active = controller
  const session = captureMutationSession()
  busy.value = true; error.value = ''; current.value = ''; total.value = 0; finished.value = 0; completed.clear()
  try {
    const fields = { mode: mode.value }
    if (mode.value === 'catalog') fields.playlistUrl = url.value.trim()
    else { fields.playlistId = sourceId.value; fields.musicUserToken = userToken.value.trim() }
    if (targetId.value) fields.targetPlaylistId = targetId.value
    else fields.targetPlaylistName = targetName.value.trim()
    const pending = post('/loser/apple/pull', fields, controller)
    // 凭据只用于本次请求；不得保存到 localStorage 或歌单。
    delete fields.musicUserToken
    clearSource()
    const response = await pending
    if (!response.body || !(response.headers.get('Content-Type') || '').includes('text/event-stream')) {
      throw new Error('导入进度流不可用')
    }
    await props.consumeSse(response.body, (event, data) => {
      if (active !== controller) return
      if (event === 'start') total.value = Number(data.total) || 0
      if (event === 'track') {
        current.value = [data.title, data.artist, data.message].filter(Boolean).join(' · ')
        if (['imported', 'existed', 'failed'].includes(data.status) && !completed.has(data.index)) {
          completed.add(data.index); finished.value = completed.size
        }
      }
      if (event === 'done') { summary.value = data; finished.value = Number(data.total) || finished.value }
      if (event === 'error') error.value = data.message || '导入失败'
    })
    if (active !== controller) return
    if (!summary.value && !error.value) throw new Error('导入连接已断开，请查看站内通知')
    if (summary.value) {
      void refreshPlaylistsAfterImport(session)
      emit('complete')
    }
  } catch (e) {
    if (active === controller && e.name !== 'AbortError') error.value = e.message
  } finally {
    if (active === controller) { busy.value = false; active = null }
  }
}
</script>

<template>
  <NModal v-model="open" title="导入 Apple Music 歌单" :mask-closable="!busy" :esc-closable="!busy" :show-close="!busy">
    <div class="apple-import">
      <p>读取 Apple Music 歌曲名单，优先匹配站内曲库。未命中由已安装的 Fetch 插件按其配置处理。</p>
      <label>来源</label>
      <NSelect v-model="mode" :options="[{ value: 'catalog', label: '公开分享链接' }, { value: 'library', label: '私人资料库 / 收藏歌曲歌单' }]" :disabled="busy" />
      <template v-if="mode === 'catalog'">
        <label for="apple-playlist-url">Apple Music 歌单分享链接</label>
        <NInput id="apple-playlist-url" v-model="url" placeholder="https://music.apple.com/..." maxlength="2048" :disabled="busy" />
      </template>
      <template v-else>
        <label for="apple-user-token">已授权的 Music User Token</label>
        <NInput id="apple-user-token" v-model="userToken" type="password" autocomplete="off" maxlength="8192" :disabled="busy" />
        <p>仅使用 Apple MusicKit 合法授权的令牌，不填写 Apple ID 密码。若资料库返回「收藏歌曲」歌单，可在下方选择它。</p>
        <NButton :disabled="busy || !userToken.trim()" @click="loadLibrary">读取我的歌单</NButton>
        <NSelect v-if="library.length" v-model="sourceId" :options="sourceOptions" placeholder="选择源歌单" :disabled="busy" />
      </template>
      <label>导入目标</label>
      <NSelect v-model="targetId" :options="targetOptions" :disabled="busy" />
      <NInput v-if="!targetId" v-model="targetName" placeholder="新歌单名称" maxlength="255" :disabled="busy" />
      <div v-if="busy || summary" role="status">
        <p>{{ finished }} / {{ total || '…' }}</p>
        <progress v-if="total" :value="finished" :max="total" />
        <p>{{ current }}</p>
      </div>
      <p v-if="summary">完成：站内命中 {{ summary.existed }}，插件入库 {{ summary.imported }}，失败 {{ summary.failed }}。</p>
      <p v-if="error" role="alert" class="apple-import__error">{{ error }}</p>
    </div>
    <template #footer>
      <NButton variant="ghost" :disabled="busy" @click="open = false">关闭</NButton>
      <NButton variant="primary" :loading="busy" :disabled="!canStart" @click="start">开始导入</NButton>
    </template>
  </NModal>
</template>

<style scoped>
.apple-import { display: grid; gap: var(--n-space-3); }
.apple-import p { margin: 0; color: var(--n-text-muted); overflow-wrap: anywhere; }
.apple-import progress { width: 100%; }
.apple-import .apple-import__error { color: var(--n-text); }
</style>
