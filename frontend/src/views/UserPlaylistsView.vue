<template>
  <PageShell width="default">
    <header class="head">
      <div>
        <NButton variant="ghost" :to="{ name: 'local-library', query: { section: 'playlists' } }">
          {{ $t('libraryUi.cloud') }} · {{ $t('libraryUi.device') }} →
        </NButton>
        <h1 class="head__title">{{ $t('playlists.title') }}</h1>
        <p class="head__sub">{{ $t('playlists.sub') }}</p>
      </div>
      <div class="head__actions">
        <NButton variant="primary" icon="plus" @click="goToCreatePlaylist">{{ $t('playlists.create') }}</NButton>
      </div>
    </header>

    <p v-if="preferredTarget" role="status">{{ $t('libraryUi.importHere') }} · {{ preferredTarget.name }}</p>
    <div class="imports" role="group" aria-labelledby="imports-label">
      <span id="imports-label" class="imports__label">
        <NIcon name="file-up" :size="16" />{{ $t('playlists.importFrom') }}
      </span>
      <NButton
        v-for="source in importSources"
        :key="source"
        :disabled="loading || (importing && importSource !== source)"
        variant="secondary"
        :aria-label="importTitle(source)"
        @click="openImportDialog(source)"
      >
        {{ $t(`playlists.sources.${source}`) }}
      </NButton>
    </div>

    <NButton v-if="background && !showImport" variant="secondary" @click="showImport = true">
      {{ importTitle(importSource) }} · {{ importSummary ? $t('playlists.lxmc.done') : importError || importPercent + '%' }}
    </NButton>
    <UserPlaylistSkeleton v-if="loading" :count="8" />
    <NCard v-else-if="failed" pad="lg" role="alert">
      {{ $t('playlists.loadFailed') }}
      <NButton @click="fetchPlaylists">{{ $t('common.retry') }}</NButton>
    </NCard>
    <PlaylistShelf v-else-if="playlists.length" :rows="playlists" :cover="getPlaylistCover"
      :owner="isPlaylistOwner" @open="goToPlaylistDetail($event.id)" @edit="showEditDialog" @delete="confirmDelete" />

    <NCard v-else pad="lg" class="empty">
      <span class="empty__icon"><NIcon name="list-music" :size="26" /></span>
      <h2 class="empty__title">{{ $t('playlists.emptyTitle') }}</h2>
      <p class="empty__text">{{ $t('playlists.emptyText') }}</p>
      <NButton variant="primary" icon="plus" @click="goToCreatePlaylist">{{ $t('playlists.create') }}</NButton>
    </NCard>

    <!-- 编辑歌单 -->
    <NModal v-model="showEdit" :title="$t('playlists.editTitle')">
      <div class="field">
        <label class="field__label" for="edit-name">{{ $t('playlists.nameLabel') }}</label>
        <NInput id="edit-name" v-model="editForm.name" maxlength="255" required />
      </div>
      <div class="field field--last">
        <label class="field__label" for="edit-desc">{{ $t('playlists.descLabel') }}</label>
        <NInput id="edit-desc" v-model="editForm.description" textarea :rows="4" maxlength="500" />
      </div>
      <template #footer>
        <NButton variant="ghost" @click="closeEditDialog">{{ $t('common.cancel') }}</NButton>
        <NButton variant="primary" :loading="writing" @click="handleEditPlaylist">{{ $t('playlists.save') }}</NButton>
      </template>
    </NModal>

    <!-- 删除确认 -->
    <NModal v-model="showDeleteConfirm" :title="$t('playlists.deleteConfirmTitle')" size="sm">
      <p class="del-text">{{ $t('playlists.deleteConfirmText', { name: playlistToDelete?.name }) }}</p>
      <p class="del-warn">{{ $t('playlists.deleteWarn') }}</p>
      <template #footer>
        <NButton variant="ghost" @click="closeDeleteConfirm">{{ $t('common.cancel') }}</NButton>
        <NButton variant="danger" :loading="writing" @click="handleDeletePlaylist">{{ $t('playlists.delete') }}</NButton>
      </template>
    </NModal>

    <!-- 分享链接、歌单 ID 或落雪文件导入 -->
    <NModal
      v-model="showImport"
      :title="importTitle(importSource)"
      :size="isLxmc ? 'lg' : 'md'"
      :mask-closable="!importing"
      :esc-closable="!importing"
      :show-close="!importing"
      @close="resetImportFlow"
    >
      <div v-if="!isLxmc" class="field">
        <label class="field__label" for="playlist-source">{{ $t('playlists.linkOrId') }}</label>
        <NInput
          id="playlist-source"
          v-model="sourceInput"
          :placeholder="$t('playlists.linkOrId')"
          :disabled="importing || !!importSummary"
          :invalid="invalidSource"
          :aria-describedby="invalidSource ? 'source-error' : undefined"
          @update:model-value="resetImportResult"
        />
        <p v-if="invalidSource" id="source-error" class="lxmc-progress__error" role="alert">
          {{ $t('playlists.invalidSource', { source: $t(`playlists.sources.${importSource}`) }) }}
        </p>
      </div>

      <p v-if="isLxmc" class="lxmc__lede">{{ $t('playlists.lxmc.lede') }}</p>

      <div
        v-if="isLxmc"
        class="lxmc-drop"
        :class="{ 'lxmc-drop--over': importDragging, 'lxmc-drop--ready': importFile }"
        @dragenter.prevent="importDragging = true"
        @dragover.prevent="importDragging = true"
        @dragleave.prevent="importDragging = false"
        @drop.prevent="handleImportDrop"
      >
        <input
          ref="importFileInput"
          class="lxmc-drop__input"
          type="file"
          accept=".lxmc,application/gzip,application/json"
          @change="handleImportFileChange"
        />
        <button type="button" class="lxmc-drop__hit" :disabled="parsingFile || importing" @click="selectImportFile">
          <span class="lxmc-drop__icon">
            <NSpinner v-if="parsingFile" :size="24" />
            <NIcon v-else name="file-up" :size="28" />
          </span>
          <span class="lxmc-drop__title">
            {{ parsingFile ? $t('playlists.lxmc.parsing') : $t('playlists.lxmc.chooseFile') }}
          </span>
          <span class="lxmc-drop__hint">
            {{ importFile ? importFile.name : $t('playlists.lxmc.chooseFileHint') }}
          </span>
        </button>
      </div>

      <template v-if="!isLxmc || lxmcPlaylists.length">
        <div v-if="isLxmc" class="field">
          <span class="field__label">{{ $t('playlists.lxmc.sourcePlaylist') }}</span>
          <NSelect
            v-model="importForm.playlistId"
            :options="sourcePlaylistOptions"
            :aria-label="$t('playlists.lxmc.sourcePlaylist')"
            :disabled="importing"
            @change="handleSourcePlaylistChange"
          />
          <div v-if="selectedSourceSummary" class="lxmc-sources">
            <span class="lxmc-sources__label">{{ $t('playlists.lxmc.sources') }}</span>
            <NTag
              v-for="(count, source) in selectedSourceSummary.sources"
              :key="source"
        :disabled="loading || (importing && importSource !== source)"
              size="sm"
              variant="default"
            >
              {{ sourceLabel(source) }} {{ count }}
            </NTag>
          </div>
        </div>

        <div class="field field--last">
          <span class="field__label">{{ $t('playlists.lxmc.target') }}</span>
          <div class="lxmc-targets">
            <label class="lxmc-target" :class="{ 'lxmc-target--active': importForm.targetMode === 'new' }">
              <input v-model="importForm.targetMode" type="radio" value="new" :disabled="importing" />
              <span>
                <strong>{{ $t('playlists.lxmc.targetNew') }}</strong>
                <small>{{ $t('playlists.lxmc.targetNewHint') }}</small>
              </span>
            </label>
            <label
              v-if="owned.length"
              class="lxmc-target"
              :class="{ 'lxmc-target--active': importForm.targetMode === 'existing' }"
            >
              <input v-model="importForm.targetMode" type="radio" value="existing" :disabled="importing" />
              <span>
                <strong>{{ $t('playlists.lxmc.targetExisting') }}</strong>
                <small>{{ $t('playlists.lxmc.targetExistingHint') }}</small>
              </span>
            </label>
          </div>

          <NInput
            v-if="importForm.targetMode === 'new'"
            id="lxmc-target-name"
            v-model="importForm.targetPlaylistName"
            class="lxmc-target-name"
            maxlength="255"
            :placeholder="$t('playlists.lxmc.targetNamePlaceholder')"
            :disabled="importing"
          />
          <NSelect
            v-else
            v-model="importForm.targetPlaylistId"
            class="lxmc-target-name"
            :options="targetPlaylistOptions"
            :placeholder="$t('playlists.lxmc.selectTarget')"
            :aria-label="$t('playlists.lxmc.targetExisting')"
            :disabled="importing"
          />
        </div>
      </template>

      <div v-if="importing || importSummary || importError" class="lxmc-progress">
        <div class="lxmc-progress__head">
          <span>{{ importError ? $t('playlists.lxmc.failed') : importSummary ? $t('playlists.lxmc.done') : $t('playlists.lxmc.importing') }}</span>
          <span>{{ importProgress.finished }} / {{ importProgress.total || selectedTrackCount }}</span>
        </div>
        <div class="lxmc-progress__bar" role="progressbar" :aria-valuenow="importPercent" aria-valuemin="0" aria-valuemax="100">
          <span :style="{ width: `${importPercent}%` }" />
        </div>
        <p v-if="importCurrent && !importSummary && !importError" class="lxmc-progress__current">
          <strong>{{ importCurrent.title || $t('playlists.lxmc.unknownTrack') }}</strong>
          <span>{{ importCurrent.artist }}</span>
          <NTag size="sm" variant="default">{{ statusLabel(importCurrent.status) }}</NTag>
        </p>
        <div v-if="importSummary" class="lxmc-stats">
          <span>{{ $t('playlists.lxmc.statImported', { count: importSummary.imported }) }}</span>
          <span>{{ $t('playlists.lxmc.statExisted', { count: importSummary.existed }) }}</span>
          <span>{{ $t('playlists.lxmc.statFailed', { count: importSummary.failed }) }}</span>
        </div>
        <p v-if="importError" class="lxmc-progress__error">{{ importError }}</p>
        <p v-if="importing" class="lxmc-progress__hint">{{ $t('playlists.lxmc.backgroundHint') }}</p>
      </div>

      <template #footer>
        <NButton variant="ghost" @click="closeImportDialog">
          {{ importing ? $t('playlists.lxmc.runInBackground') : importSummary ? $t('common.close') : $t('common.cancel') }}
        </NButton>
        <NButton
          v-if="importSummary"
          variant="secondary"
          icon="refresh"
          @click="resetImportFlow"
        >
          {{ $t('playlists.lxmc.importAnother') }}
        </NButton>
        <NButton
          v-if="!importSummary"
          variant="primary"
          icon="sparkles"
          :loading="importing"
          :disabled="!canStartImport"
          @click="startImport"
        >
          {{ $t('playlists.lxmc.start') }}
        </NButton>
      </template>
    </NModal>
  </PageShell>
</template>

<script setup>
import { computed, ref, onMounted, onBeforeUnmount, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import API_CONFIG from '@/config/apiConfig.js'
import { openAuthDialog } from '@/composables/useAuthDialog'
import { beginPlaylistRead } from '@/utils/userVip.js'
import PlaylistShelf from '@/components/PlaylistShelf.vue'
import { ownsPlaylist } from '@/utils/libraryPresentation.js'
import { verifiedUser } from '@/utils/userStore.js'
import { remotePlaylistsVersion, captureMutationSession, refreshPlaylistsAfterImport } from '@/localLibrary/runtime.js'
import { avatarUrl } from '@/utils/userAvatar.js'
import { useToast } from '@/composables/useToast'
import NIcon from '@/icons/NIcon.vue'
import { NButton, NCard, NInput, NModal, NSelect, NSpinner, NTag } from '@/ui'
import UserPlaylistSkeleton from '@/components/UserPlaylistSkeleton.vue'
import { PageShell } from '@/layouts'
import { t } from '@/i18n'
import { parsePlaylistSource, playlistSourceFields } from '@/utils/playlistImport.js'
import { musicCoverUrl } from '@/utils/coverImage'

const toast = useToast()
const router = useRouter()
const route = useRoute()

// 响应式数据
const playlists = ref([])
const loading = ref(true)
const failed = ref(false)
const background = ref(false)
const sessionToken = localStorage.getItem('userToken')
let mounted = true
let revision = 0
const currentSession = () => mounted && !!sessionToken && sessionToken === getToken() && !!verifiedUser()
const isPlaylistOwner = row => ownsPlaylist(verifiedUser(), row)
const owned = computed(() => playlists.value.filter(isPlaylistOwner))
const preferredTarget = computed(() => owned.value.find(row => String(row.id) === route.query.target))
onBeforeUnmount(() => {
  mounted = false
  importAbortController?.abort()
  importAbortController = null
})
const writing = ref(false)
const showEdit = ref(false)
const showDeleteConfirm = ref(false)
const currentPlaylist = ref(null)
const playlistToDelete = ref(null)
const editForm = ref({
  id: null,
  name: '',
  description: ''
})

const importSources = [...Object.keys(playlistSourceFields), 'lxmc']
const importSource = ref('lxmc')
const isLxmc = computed(() => importSource.value === 'lxmc')
const sourceInput = ref('')
const sourceValue = computed(() => parsePlaylistSource(importSource.value, sourceInput.value))
const invalidSource = computed(() => !!sourceInput.value.trim() && !sourceValue.value)
const importTitle = source => source === 'lxmc'
  ? t('playlists.importLxmc')
  : t('playlists.importTitle', { source: t(`playlists.sources.${source}`) })
const showImport = ref(false)
const importFileInput = ref(null)
const importFile = ref(null)
const parsingFile = ref(false)
const importDragging = ref(false)
const lxmcPlaylists = ref([])
const importing = ref(false)
const importSummary = ref(null)
const importError = ref('')
const importCurrent = ref(null)
const importProgress = ref(emptyImportProgress())
const importForm = ref({
  playlistId: '',
  targetMode: 'new',
  targetPlaylistId: '',
  targetPlaylistName: ''
})
const importFinishedIndexes = new Set()
let importAbortController = null
const ALL_PLAYLISTS = 'all'

const selectedSourcePlaylist = computed(() =>
  lxmcPlaylists.value.find((playlist) => playlist.id === importForm.value.playlistId) || null
)

const sourcePlaylistOptions = computed(() => {
  const totalTracks = lxmcPlaylists.value.reduce((sum, playlist) => sum + Number(playlist.trackCount || 0), 0)
  return [
    {
      value: ALL_PLAYLISTS,
      label: t('playlists.lxmc.allPlaylists'),
      description: t('playlists.lxmc.allPlaylistsMeta', {
        count: lxmcPlaylists.value.length,
        tracks: totalTracks,
      }),
    },
    ...lxmcPlaylists.value.map((playlist) => ({
      value: playlist.id,
      label: playlist.name || playlist.id,
      description: t('track.songCount', { count: playlist.trackCount }),
    })),
  ]
})

const targetPlaylistOptions = computed(() =>
  owned.value.map((playlist) => ({
    value: String(playlist.id),
    label: playlist.name,
    description: t('track.songCount', { count: playlist.musicCount || 0 }),
  })),
)

const selectedSourceSummary = computed(() => {
  if (importForm.value.playlistId === ALL_PLAYLISTS) {
    const sources = {}
    let trackCount = 0
    for (const playlist of lxmcPlaylists.value) {
      trackCount += Number(playlist.trackCount || 0)
      for (const [source, count] of Object.entries(playlist.sources || {})) {
        sources[source] = (sources[source] || 0) + Number(count || 0)
      }
    }
    return { trackCount, sources }
  }
  return selectedSourcePlaylist.value
})

const selectedTrackCount = computed(() => Number(selectedSourceSummary.value?.trackCount || 0))

const importPercent = computed(() => {
  const total = Number(importProgress.value.total || selectedTrackCount.value || 0)
  if (!total) return importSummary.value ? 100 : 0
  return Math.min(100, Math.round((importProgress.value.finished * 100) / total))
})

const canStartImport = computed(() => {
  if (parsingFile.value || importing.value || importSummary.value) return false
  if (isLxmc.value ? !importFile.value || !selectedSourceSummary.value : !sourceValue.value) return false
  if (importForm.value.targetMode === 'existing') {
    return owned.value.some(row => String(row.id) === importForm.value.targetPlaylistId)
  }
  return !!importForm.value.targetPlaylistName.trim()
})

// 获取Token
const getToken = () => {
  return localStorage.getItem('userToken')
}

// 获取歌单列表
const fetchPlaylists = async () => {
  if (!currentSession()) return
  const request = ++revision
  const read = beginPlaylistRead(sessionToken)
  failed.value = false
  loading.value = true
  try {
    const token = getToken()
    const response = await fetch(`${API_CONFIG.BASE_URL}/api/user/playlists`, {
      method: 'GET',
      headers: {
        'Authorization': token
      }
    })
    
    const data = await response.json()
    if (!currentSession() || request !== revision || !read.isCurrent()) return
    if (response.ok && data.success && Array.isArray(data.playlists)) {
      playlists.value = data.playlists
      read.applyVip(data)

      // 为每个有音乐的歌单异步获取第一首音乐的封面
      playlists.value.forEach(playlist => {
        if (playlist.musicCount > 0 && !playlist.firstMusicCover) {
          fetchPlaylistFirstMusicCover(playlist, request, read)
        }
      })
      
    } else {
      failed.value = true
      toast.error(data.message || t('playlists.loadFailed'))
    }
  } catch (error) {
    if (!currentSession() || request !== revision || !read.isCurrent()) return
    failed.value = true
    console.error('获取歌单列表失败:', error)
    toast.error(t('playlists.loadFailed'))
  } finally {
    if (request === revision) loading.value = false
  }
}

watch(remotePlaylistsVersion, () => {
  if (currentSession()) void fetchPlaylists()
})

// 跳转到创建歌单页面
const goToCreatePlaylist = () => {
  router.push('/playlist/create')
}

// 跳转到歌单详情页
const goToPlaylistDetail = (playlistId) => {
  router.push(`/playlist/${playlistId}`)
}

// 显示编辑对话框
const showEditDialog = (playlist) => {
  currentPlaylist.value = playlist
  editForm.value = {
    id: playlist.id,
    name: playlist.name,
    description: playlist.description || ''
  }
  showEdit.value = true
}

// 关闭编辑对话框
const closeEditDialog = () => {
  showEdit.value = false
  currentPlaylist.value = null
  editForm.value = { id: null, name: '', description: '' }
}

// 处理编辑歌单
const handleEditPlaylist = async () => {
  if (writing.value || !currentSession() || !isPlaylistOwner(currentPlaylist.value) || currentPlaylist.value.id !== editForm.value.id) return
  const target = editForm.value
  writing.value = true
  try {
    const token = getToken()
    const response = await fetch(`${API_CONFIG.BASE_URL}/api/user/playlist/update`, {
      method: 'POST',
      headers: {
        'Authorization': token,
        'Content-Type': 'application/json'
      },
      body: JSON.stringify({
        id: editForm.value.id,
        name: editForm.value.name,
        description: editForm.value.description
      })
    })
    
    const data = await response.json()
    if (!currentSession()) return
    if (response.ok && data.success === true) {
      toast.success(t('playlists.updateSuccess'))
      if (editForm.value === target) closeEditDialog()
      await fetchPlaylists()
    } else {
      toast.error(data.message || t('playlists.updateFailed'))
    }
  } catch (error) {
    if (!currentSession()) return
    console.error('歌单更新失败:', error)
    toast.error(t('playlists.updateFailed'))
  } finally {
    writing.value = false
  }
}

// 显示删除确认对话框
const confirmDelete = (playlist) => {
  playlistToDelete.value = playlist
  showDeleteConfirm.value = true
}

// 关闭删除确认对话框
const closeDeleteConfirm = () => {
  showDeleteConfirm.value = false
  playlistToDelete.value = null
}

// 处理删除歌单
const handleDeletePlaylist = async () => {
  if (writing.value || !currentSession() || !isPlaylistOwner(playlistToDelete.value)) return
  const target = playlistToDelete.value
  writing.value = true
  try {
    const token = getToken()
    const response = await fetch(`${API_CONFIG.BASE_URL}/api/user/playlist/delete`, {
      method: 'POST',
      headers: {
        'Authorization': token,
        'Content-Type': 'application/json'
      },
      body: JSON.stringify({
        id: playlistToDelete.value.id
      })
    })
    
    const data = await response.json()
    if (!currentSession()) return
    if (response.ok && data.success === true) {
      toast.success(t('playlists.deleteSuccess'))
      if (playlistToDelete.value === target) closeDeleteConfirm()
      await fetchPlaylists()
    } else {
      toast.error(data.message || t('playlists.deleteFailed'))
    }
  } catch (error) {
    if (!currentSession()) return
    console.error('歌单删除失败:', error)
    toast.error(t('playlists.deleteFailed'))
  } finally {
    writing.value = false
  }
}

// 获取歌单封面
const getPlaylistCover = (playlist) => {
  if (playlist.firstMusicId || playlist.firstMusicCover) {
    return musicCoverUrl({
      id: playlist.firstMusicId,
      coverPath: playlist.firstMusicCover,
    })
  }
  const u = verifiedUser()
  const userId = u ? u.id : 'default'
  return avatarUrl(userId)
}

// 异步获取歌单第一首音乐的封面
const fetchPlaylistFirstMusicCover = async (row, request, read) => {
  const playlistId = row.id
  try {
    const token = getToken()
    const response = await fetch(`${API_CONFIG.BASE_URL}/api/user/playlist/music/${playlistId}`, {
      method: 'GET',
      headers: {
        'Authorization': token
      }
    })
    
    const data = await response.json()
    if (data.success && data.musicList && data.musicList.length > 0) {
      const firstMusic = data.musicList[0]
      if (!currentSession() || request !== revision || !read.isCurrent()) return
      const playlist = row
      if (playlist) {
        playlist.firstMusicId = firstMusic.id
        playlist.firstMusicCover = firstMusic.coverPath
      }
    }
  } catch (error) {
    console.error('获取歌单第一首音乐封面失败:', error)
  }
}

function emptyImportProgress() {
  return {
    total: 0,
    finished: 0,
    imported: 0,
    existed: 0,
    failed: 0
  }
}

function resetImportResult() {
  importSummary.value = null
  importError.value = ''
  importCurrent.value = null
  importProgress.value = emptyImportProgress()
  importFinishedIndexes.clear()
}

function resetImportFlow() {
  background.value = false
  importAbortController?.abort()
  importAbortController = null
  sourceInput.value = ''
  importFile.value = null
  parsingFile.value = false
  importDragging.value = false
  lxmcPlaylists.value = []
  importing.value = false
  importForm.value = {
    playlistId: '',
    targetMode: 'new',
    targetPlaylistId: '',
    targetPlaylistName: ''
  }
  resetImportResult()
  if (importFileInput.value) {
    importFileInput.value.value = ''
  }
}

function openImportDialog(source) {
  if (importing.value) {
    showImport.value = true
    return
  }
  if (!currentSession()) {
    openAuthDialog('login')
    return
  }
  importSource.value = source
  resetImportFlow()
  if (preferredTarget.value) {
    importForm.value.targetMode = 'existing'
    importForm.value.targetPlaylistId = String(preferredTarget.value.id)
  }
  showImport.value = true
}

function closeImportDialog() {
  showImport.value = false
  if (importing.value) background.value = true
  else resetImportFlow()
}

const selectImportFile = () => {
  if (parsingFile.value || importing.value) return
  importFileInput.value?.click()
}

const handleImportFileChange = (event) => {
  const file = event.target.files?.[0]
  if (file) inspectImportFile(file)
}

const handleImportDrop = (event) => {
  importDragging.value = false
  if (parsingFile.value || importing.value) return
  const file = event.dataTransfer?.files?.[0]
  if (file) inspectImportFile(file)
}

const inspectImportFile = async (file) => {
  if (!currentSession()) return
  if (!file.name.toLowerCase().endsWith('.lxmc')) {
    toast.error(t('playlists.lxmc.invalidExtension'))
    return
  }
  importAbortController?.abort()
  const controller = new AbortController()
  importAbortController = controller
  const active = () => currentSession() && importAbortController === controller && !controller.signal.aborted
  importFile.value = file
  lxmcPlaylists.value = []
  resetImportResult()
  parsingFile.value = true

  try {
    const formData = new FormData()
    formData.append('file', file, file.name)
    const response = await fetch(`${API_CONFIG.BASE_URL}/loser/lxmc/inspect`, {
      method: 'POST',
      body: formData,
      cache: 'no-store',
      signal: controller.signal
    })
    const data = await response.json().catch(() => ({}))
    if (!active()) return
    if (response.status === 401) {
      closeImportDialog()
      openAuthDialog('login')
      return
    }
    if (!response.ok || !data.success) {
      throw new Error(data.message || t('playlists.lxmc.parseFailed'))
    }

    lxmcPlaylists.value = Array.isArray(data.data?.playlists) ? data.data.playlists : []
    if (!lxmcPlaylists.value.length) {
      importError.value = t('playlists.lxmc.emptyFile')
      return
    }
    importForm.value.playlistId = lxmcPlaylists.value[0].id
    importForm.value.targetMode = owned.value.length ? 'existing' : 'new'
    importForm.value.targetPlaylistId = String(preferredTarget.value?.id ?? owned.value[0]?.id ?? '')
    importForm.value.targetPlaylistName = sourcePlaylistName(lxmcPlaylists.value[0])
  } catch (error) {
    if (!active() || error.name === 'AbortError') return
    console.error('落雪歌单解析失败:', error)
    importError.value = error.message || t('playlists.lxmc.parseFailed')
  } finally {
    if (importAbortController === controller) {
      parsingFile.value = false
    }
  }
}

const handleSourcePlaylistChange = () => {
  if (importForm.value.targetMode === 'new') {
    importForm.value.targetPlaylistName = importForm.value.playlistId === ALL_PLAYLISTS
      ? t('playlists.lxmc.allTargetName')
      : sourcePlaylistName(selectedSourcePlaylist.value)
  }
  importProgress.value = emptyImportProgress()
}

function sourcePlaylistName(playlist) {
  return playlist?.name?.trim() || t('playlists.lxmc.defaultName')
}

function sourceLabel(source) {
  return String(source || 'unknown').toUpperCase()
}

function statusLabel(status) {
  const key = {
    matching: 'statusMatching',
    downloading: 'statusDownloading',
    imported: 'statusImported',
    existed: 'statusExisted',
    failed: 'statusFailed'
  }[status]
  return key ? t(`playlists.lxmc.${key}`) : status
}

const startImport = async () => {
  if (!currentSession() || !canStartImport.value) return

  const localImportSession = captureMutationSession()
  resetImportResult()
  importing.value = true
  importProgress.value = {
    ...emptyImportProgress(),
    total: selectedTrackCount.value
  }
  const controller = new AbortController()
  importAbortController = controller
  const active = () => currentSession() && importAbortController === controller && !controller.signal.aborted

  try {
    const formData = isLxmc.value ? new FormData() : new URLSearchParams()
    if (isLxmc.value) {
      formData.append('file', importFile.value, importFile.value.name)
      formData.append('playlistId', importForm.value.playlistId)
    } else {
      formData.append(playlistSourceFields[importSource.value], sourceValue.value)
    }
    if (importForm.value.targetMode === 'existing') {
      formData.append('targetPlaylistId', importForm.value.targetPlaylistId)
    } else {
      formData.append('targetPlaylistName', importForm.value.targetPlaylistName.trim())
    }

    const response = await fetch(`${API_CONFIG.BASE_URL}/loser/${importSource.value}/pull`, {
      method: 'POST',
      body: formData,
      cache: 'no-store',
      signal: controller.signal
    })
    const contentType = response.headers.get('Content-Type') || ''
    if (!response.ok || !contentType.includes('text/event-stream')) {
      const data = await response.json().catch(() => ({}))
      if (!active()) return
      if (response.status === 401) {
        importing.value = false
        closeImportDialog()
        openAuthDialog('login')
        return
      }
      throw new Error(data.message || data.msg || t('playlists.lxmc.failed'))
    }
    if (!response.body) {
      throw new Error(t('playlists.lxmc.failed'))
    }

    await consumeSseStream(response.body, (event, data) => {
      if (active()) handleImportEvent(event, data)
    })
    if (!active()) return
    if (!importSummary.value && !importError.value) {
      throw new Error(t('playlists.lxmc.connectionClosed'))
    }
  } catch (error) {
    if (!active() || error.name === 'AbortError') return
    console.error('歌单导入失败:', error)
    importError.value = error.message || t('playlists.lxmc.failed')
    toast.error(importError.value)
  } finally {
    const refresh = active() && !!importSummary.value
    if (importAbortController === controller) {
      importAbortController = null
      importing.value = false
    }
    if (refresh) {
      void refreshPlaylistsAfterImport(localImportSession)
      await fetchPlaylists()
    }
  }
}

const handleImportEvent = (event, data) => {
  if (event === 'start') {
    importProgress.value = {
      ...importProgress.value,
      total: Number(data.total) || importProgress.value.total
    }
    return
  }
  if (event === 'track') {
    importCurrent.value = data
    const index = Number(data.index)
    const finished = ['imported', 'existed', 'failed'].includes(data.status)
    if (finished && !importFinishedIndexes.has(index)) {
      importFinishedIndexes.add(index)
      const next = {
        ...importProgress.value,
        finished: importProgress.value.finished + 1
      }
      if (data.status === 'imported') next.imported++
      if (data.status === 'existed') next.existed++
      if (data.status === 'failed') next.failed++
      importProgress.value = next
    }
    return
  }
  if (event === 'done') {
    // 只有服务端汇总自洽才允许刷新资料库，空回执不能算作成功。
    if (![data.total, data.imported, data.existed, data.failed].every(n => Number.isSafeInteger(n) && n >= 0) ||
        data.imported + data.existed + data.failed !== data.total) {
      importError.value = t('playlists.lxmc.failed')
      toast.error(importError.value)
      return
    }
    importProgress.value = {
      ...importProgress.value,
      total: data.total,
      finished: data.total,
      imported: Number(data.imported) || 0,
      existed: Number(data.existed) || 0,
      failed: Number(data.failed) || 0
    }
    importSummary.value = { ...data }
    toast.success(t('playlists.lxmc.done'))
    return
  }
  if (event === 'error') {
    importError.value = data.message || data.msg || t('playlists.lxmc.failed')
    toast.error(importError.value)
  }
}

async function consumeSseStream(stream, onEvent) {
  const reader = stream.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  try {
    while (true) {
      const { done, value } = await reader.read()
      buffer += decoder.decode(value || new Uint8Array(), { stream: !done })
      // 分片可能刚好停在 CR 与 LF 之间，暂存末尾的 CR，避免误切事件。
      buffer = buffer.replace(/\r\n|\r(?=.)/g, '\n')
      if (done) buffer = buffer.replace(/\r$/, '\n')
      let boundary
      while ((boundary = buffer.indexOf('\n\n')) >= 0) {
        const block = buffer.slice(0, boundary)
        buffer = buffer.slice(boundary + 2)
        if (emitSseBlock(block, onEvent)) return
      }
      if (done) break
    }
    if (buffer.trim()) emitSseBlock(buffer, onEvent)
  } finally {
    reader.cancel().catch(() => {})
    reader.releaseLock()
  }
}

function emitSseBlock(block, onEvent) {
  let event = 'message'
  const dataLines = []
  for (const line of block.split('\n')) {
    if (!line || line.startsWith(':')) continue
    const separator = line.indexOf(':')
    const field = separator < 0 ? line : line.slice(0, separator)
    let value = separator < 0 ? '' : line.slice(separator + 1)
    if (value.startsWith(' ')) value = value.slice(1)
    if (field === 'event') event = value
    if (field === 'data') dataLines.push(value)
  }
  if (!dataLines.length) return
  let data
  try {
    data = JSON.parse(dataLines.join('\n'))
  } catch {
    throw new Error(t('playlists.lxmc.failed'))
  }
  onEvent(event, data)
  return event === 'done' || event === 'error'
}

onMounted(async () => {
  const source = route.query.import
  if (importSources.includes(source) && !getToken()) {
    openAuthDialog('login')
    return
  }
  await fetchPlaylists()
  if (!currentSession()) return
  const edit = owned.value.find(row => String(row.id) === route.query.edit)
  if (edit) {
    showEditDialog(edit)
    router.replace({ path: '/playlists' })
    return
  }
  if (!importSources.includes(source)) return
  router.replace({ path: '/playlists' })
  openImportDialog(source)
})
</script>

<style scoped>
.head {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  justify-content: space-between;
  gap: var(--n-space-4);
  margin-bottom: var(--n-space-6);
}

.head__title {
  margin: 0 0 var(--n-space-1);
  font-size: clamp(1.45rem, 3vw, 1.85rem);
  font-weight: var(--n-weight-bold);
  letter-spacing: -0.03em;
}

.head__sub {
  margin: 0;
  color: var(--n-text-muted);
  font-size: var(--n-text-sm);
}

.head__actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--n-space-3);
}

.imports {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--n-space-2);
  margin-bottom: var(--n-space-6);
}

.imports__label {
  display: flex;
  align-items: center;
  gap: var(--n-space-2);
  margin-right: var(--n-space-2);
  color: var(--n-text-muted);
  font-size: var(--n-text-sm);
  font-weight: var(--n-weight-medium);
}

.imports :deep(.n-btn) {
  padding-inline: var(--n-space-3);
  font-size: var(--n-text-sm);
}

/* ==================== 空状态 ==================== */
.empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  gap: var(--n-space-3);
  padding: var(--n-space-12) var(--n-space-6);
}

.empty__icon {
  display: grid;
  place-items: center;
  width: 56px;
  height: 56px;
  border-radius: var(--n-radius);
  background: var(--n-accent-soft);
  color: var(--n-accent-strong);
}

.empty__title {
  margin: 0;
  font-size: var(--n-text-lg);
  font-weight: var(--n-weight-semibold);
}

.empty__text {
  margin: 0 0 var(--n-space-2);
  color: var(--n-text-muted);
  font-size: var(--n-text-sm);
}

/* ==================== 弹窗字段 ==================== */
.field {
  margin-bottom: var(--n-space-5);
}

.field--last {
  margin-bottom: 0;
}

.field__label {
  display: block;
  margin-bottom: var(--n-space-2);
  color: var(--n-text);
  font-size: var(--n-text-sm);
  font-weight: var(--n-weight-semibold);
}

.del-text {
  margin: 0 0 var(--n-space-2);
  color: var(--n-text);
  line-height: var(--n-leading-normal);
}

.del-warn {
  margin: 0;
  color: var(--n-warning);
  font-size: var(--n-text-sm);
  line-height: var(--n-leading-normal);
}

/* ==================== 落雪歌单导入 ==================== */
.lxmc__lede {
  margin: 0 0 var(--n-space-5);
  color: var(--n-text-muted);
  font-size: var(--n-text-sm);
  line-height: var(--n-leading-normal);
}

.lxmc-drop {
  position: relative;
  margin-bottom: var(--n-space-5);
  border: 1px dashed var(--n-line-strong);
  border-radius: var(--n-radius-lg);
  background: var(--n-surface-soft);
  overflow: hidden;
  transition:
    border-color var(--n-duration-fast) var(--n-ease),
    background var(--n-duration-fast) var(--n-ease),
    box-shadow var(--n-duration-fast) var(--n-ease);
}

.lxmc-drop--ready {
  border-color: var(--n-accent-line);
  background: var(--n-accent-soft);
}

.lxmc-drop--over {
  border-color: var(--n-accent);
  background: var(--n-accent-soft);
  box-shadow: 0 0 0 3px rgba(95, 208, 224, 0.12);
}

.lxmc-drop__input {
  position: absolute;
  width: 1px;
  height: 1px;
  opacity: 0;
  pointer-events: none;
}

.lxmc-drop__hit {
  display: flex;
  width: 100%;
  min-height: 148px;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--n-space-2);
  padding: var(--n-space-6);
  color: var(--n-text);
  text-align: center;
  cursor: pointer;
}

.lxmc-drop__hit:disabled {
  cursor: wait;
}

.lxmc-drop__icon {
  display: grid;
  place-items: center;
  width: 48px;
  height: 48px;
  margin-bottom: var(--n-space-1);
  border-radius: var(--n-radius-circle);
  background: var(--n-accent-soft);
  color: var(--n-accent-strong);
}

.lxmc-drop__title {
  font-size: var(--n-text-md);
  font-weight: var(--n-weight-semibold);
}

.lxmc-drop__hint {
  max-width: 100%;
  color: var(--n-text-muted);
  font-size: var(--n-text-sm);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.lxmc-sources {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--n-space-2);
  margin-top: var(--n-space-3);
}

.lxmc-sources__label {
  color: var(--n-text-faint);
  font-size: var(--n-text-xs);
}

.lxmc-targets {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--n-space-3);
  margin-bottom: var(--n-space-3);
}

.lxmc-target {
  display: flex;
  align-items: flex-start;
  gap: var(--n-space-2);
  padding: var(--n-space-3);
  border: 1px solid var(--n-line);
  border-radius: var(--n-radius-control);
  background: var(--n-surface-soft);
  cursor: pointer;
  transition:
    border-color var(--n-duration-fast) var(--n-ease),
    background var(--n-duration-fast) var(--n-ease);
}

.lxmc-target--active {
  border-color: var(--n-accent-line);
  background: var(--n-accent-soft);
}

.lxmc-target input {
  margin-top: 3px;
  accent-color: var(--n-accent);
}

.lxmc-target span {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 2px;
}

.lxmc-target strong {
  font-size: var(--n-text-sm);
  font-weight: var(--n-weight-semibold);
}

.lxmc-target small {
  color: var(--n-text-muted);
  font-size: var(--n-text-xs);
  line-height: var(--n-leading-normal);
}

.lxmc-target-name {
  margin-top: var(--n-space-2);
}

.lxmc-progress {
  margin-top: var(--n-space-5);
  padding: var(--n-space-4);
  border: 1px solid var(--n-line-subtle);
  border-radius: var(--n-radius);
  background: var(--n-surface-soft);
}

.lxmc-progress__head {
  display: flex;
  justify-content: space-between;
  gap: var(--n-space-3);
  margin-bottom: var(--n-space-2);
  font-size: var(--n-text-sm);
  font-weight: var(--n-weight-semibold);
}

.lxmc-progress__head span:last-child {
  color: var(--n-text-muted);
  font-variant-numeric: tabular-nums;
}

.lxmc-progress__bar {
  height: 8px;
  overflow: hidden;
  border-radius: var(--n-radius-circle);
  background: var(--n-surface-active);
}

.lxmc-progress__bar span {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--n-gradient-accent);
  transition: width var(--n-duration) var(--n-ease);
}

.lxmc-progress__current {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--n-space-2);
  margin: var(--n-space-3) 0 0;
  color: var(--n-text-muted);
  font-size: var(--n-text-sm);
}

.lxmc-progress__current strong {
  color: var(--n-text);
  font-weight: var(--n-weight-semibold);
}

.lxmc-stats {
  display: flex;
  flex-wrap: wrap;
  gap: var(--n-space-2);
  margin-top: var(--n-space-3);
}

.lxmc-stats span {
  padding: 4px var(--n-space-2);
  border-radius: var(--n-radius-xs);
  background: var(--n-surface-active);
  color: var(--n-text-muted);
  font-size: var(--n-text-xs);
}

.lxmc-progress__hint,
.lxmc-progress__error {
  margin: var(--n-space-3) 0 0;
  font-size: var(--n-text-xs);
  line-height: var(--n-leading-normal);
}

.lxmc-progress__hint {
  color: var(--n-text-faint);
}

.lxmc-progress__error {
  color: var(--n-danger);
}

@media (max-width: 560px) {
  .head__actions {
    width: 100%;
  }

  .head__actions :deep(.n-btn) {
    flex: 1;
  }

  .imports {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .imports__label {
    grid-column: 1 / -1;
  }

  .imports :deep(.n-btn) {
    white-space: normal;
    line-height: var(--n-leading-normal);
    padding-inline: var(--n-space-1);
  }

  .lxmc-targets {
    grid-template-columns: 1fr;
  }
}
</style>
