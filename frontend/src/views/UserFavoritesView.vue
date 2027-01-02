<script setup>
import { previewSite } from '@/composables/usePreviewConnection.js'
/**
 * UserFavoritesView —— 我的收藏
 * ------------------------------------------------------------
 * 契约（保持与旧实现一致，勿改）：
 *  - GET /api/user/favorites（Authorization: 裸 userToken）
 *  - DELETE /api/user/favorites/{id}
 *  - 播放：经 usePlaybackBridge.playTrack / playTracks 统一驱动 GlobalPlayer
 */
import { ref, computed, onBeforeUnmount, onMounted, watch } from 'vue'
import API_CONFIG from '@/config/apiConfig.js'
import NIcon from '@/icons/NIcon.vue'
import TrackRow from '@/components/TrackRow.vue'
import { playbackSelection } from '@/utils/libraryPresentation.js'
import { NButton, NCard, NModal } from '@/ui'
import TrackListSkeleton from '@/components/TrackListSkeleton.vue'
import { PageShell } from '@/layouts'
import { useToast } from '@/composables/useToast'
import { openAuthDialog } from '@/composables/useAuthDialog'
import { useAuth } from '@/composables/useAuth'
import { playTracks, isCurrentMusic } from '@/composables/usePlaybackBridge'
import { t } from '@/i18n'
import { beginFavoriteRemoval, onPlayerFavoriteChange } from '@/composables/usePlayerFavorite.js'
import { remoteFavoritesVersion } from '@/localLibrary/runtime.js'
import { verifiedUser } from '@/utils/userStore.js'

const toast = useToast()
const { token: authToken, syncFromStorage } = useAuth()

const favorites = ref([])
const loading = ref(true)
const confirmOpen = ref(false)
const pendingRemove = ref(null)

const getToken = () => localStorage.getItem('userToken')

const failed = ref(false)
const playable = computed(() => favorites.value.filter(item => item.playable !== false))
let request = 0
let loadedFor = null
let mounted = true
onBeforeUnmount(() => { mounted = false; request++ })
async function fetchFavorites() {
  const round = ++request
  const token = getToken()
  failed.value = false
  favorites.value = []
  pendingRemove.value = null
  confirmOpen.value = false
  if (!getToken()) {
    loading.value = false
    openAuthDialog('login')
    return
  }
  loading.value = true
  try {
    const response = await fetch(`${API_CONFIG.BASE_URL}/api/user/favorites`, {
      method: 'GET',
      headers: { Authorization: getToken() },
    })
    const data = await response.json()
    if (round !== request || getToken() !== token || !verifiedUser()) return
    if (response.ok && data.success && Array.isArray(data.favorites)) {
      loadedFor = token
      favorites.value = data.favorites
    } else {
      failed.value = true
      console.error('获取收藏列表失败:', data.message)
      if (response.status === 401) {
        localStorage.removeItem('userToken')
        localStorage.removeItem('userInfo')
        syncFromStorage()
        openAuthDialog('login')
      }
    }
  } catch (error) {
    if (round !== request) return
    failed.value = true
    console.error('获取收藏列表失败:', error)
  } finally {
    if (round === request) loading.value = false
  }
}

/** 播放单曲：以收藏列表为播放队列，保证「下一首」能接着播放 */
function playMusic(index) {
  if (loadedFor !== getToken()) return
  const selection = playbackSelection(favorites.value, index)
  if (selection) playTracks(selection.tracks, selection.index)
}

function playAllFavorites() {
  if (loadedFor !== getToken() || !playable.value.length) {
    toast.warning(t('favorites.emptyWarning'))
    return
  }
  playTracks(playable.value, 0)
  if (!previewSite) toast.success(t('favorites.playAllStarted', { count: playable.value.length }))
}

function askRemove(music) {
  pendingRemove.value = music
  confirmOpen.value = true
}

async function confirmRemove() {
  const music = pendingRemove.value
  confirmOpen.value = false
  pendingRemove.value = null
  if (music) await removeFavorite(music.id)
}

async function removeFavorite(musicId) {
  if (!verifiedUser() || loadedFor !== getToken()) return
  const finish = beginFavoriteRemoval(loadedFor, musicId)
  if (!finish) return
  let confirmed = false
  const round = request
  const owner = loadedFor
  try {
    const response = await fetch(`${API_CONFIG.BASE_URL}/api/user/favorites/${musicId}`, {
      method: 'DELETE',
      headers: { Authorization: getToken() },
    })
    const data = await response.json()
    confirmed = response.ok && data.success === true
    if (round !== request || loadedFor !== getToken() || !verifiedUser()) return
    if (confirmed) {
      favorites.value = favorites.value.filter((m) => m.id !== musicId)
      toast.success(t('player.unfavoriteSuccess'))
    } else {
      console.error('取消收藏失败:', data.message)
      toast.error(t('player.unfavoriteFailed') + ': ' + data.message)
    }
  } catch (error) {
    if (round !== request || loadedFor !== getToken() || !verifiedUser()) return
    console.error('取消收藏失败:', error)
    toast.error(t('player.unfavoriteFailed'))
  } finally {
    finish(confirmed)
    // 不同曲目的操作交错时，以最后一次写入确认后的列表为准。
    if (confirmed && mounted && round !== request && owner === getToken() && verifiedUser()) {
      void fetchFavorites()
    }
  }
}

onMounted(fetchFavorites)
watch(remoteFavoritesVersion, () => {
  if (mounted && verifiedUser() && getToken()) void fetchFavorites()
})
onPlayerFavoriteChange(() => {
  if (verifiedUser() && getToken()) void fetchFavorites()
})

// 在弹窗里登录成功后自动加载收藏
watch(authToken, (token) => {
  if (token) fetchFavorites()
  else { request++; favorites.value = []; confirmOpen.value = false }
})
</script>

<template>
  <PageShell width="default">
    <!-- 页头 -->
    <header class="head">
      <div class="head__main">
        <NButton variant="ghost" to="/local-library?section=favorites">
          {{ $t('libraryUi.cloud') }} · {{ $t('libraryUi.device') }} →
        </NButton>
        <h1 class="head__title">{{ $t('favorites.title') }}</h1>
        <p class="head__sub">
          <template v-if="favorites.length">{{ $t('favorites.count', { count: favorites.length }) }}</template>
          <template v-else>{{ $t('favorites.subEmpty') }}</template>
        </p>
      </div>
      <NButton
        v-if="favorites.length"
        variant="primary"
        icon="play"
        :disabled="!playable.length"
        @click="playAllFavorites"
      >
        {{ $t('track.playAll') }}
      </NButton>
    </header>

    <!-- 加载 -->
    <TrackListSkeleton v-if="loading" :rows="8" :cover="40" compact dense icon-actions :show-index="false" />
    <NCard v-else-if="failed" role="alert">
      {{ $t('libraryUi.failed') }}
      <NButton @click="fetchFavorites">{{ $t('common.retry') }}</NButton>
    </NCard>

    <!-- 空状态 -->
    <NCard v-else-if="!favorites.length" pad="lg" class="empty">
      <span class="empty__icon"><NIcon name="heart" :size="28" /></span>
      <h2 class="empty__title">{{ $t('favorites.emptyTitle') }}</h2>
      <p class="empty__text">{{ $t('favorites.emptyText') }}</p>
      <NButton variant="primary" icon="home" to="/">{{ $t('favorites.discover') }}</NButton>
    </NCard>

    <!-- 列表 -->
    <div v-else class="list">
      <TrackRow v-for="(music, index) in favorites" :key="music.id" :track="music"
        :active="isCurrentMusic(music.id)" favorite :downloadable="false"
        @play="playMusic(index)" @favorite="askRemove" />
    </div>

    <NModal v-model="confirmOpen" :title="$t('favorites.confirmTitle')" size="sm">
      <p class="confirm-text">
        {{ $t('favorites.confirmText', { title: pendingRemove?.title }) }}
      </p>
      <template #footer>
        <NButton variant="ghost" @click="confirmOpen = false">{{ $t('common.cancel') }}</NButton>
        <NButton variant="danger" @click="confirmRemove">{{ $t('favorites.confirmRemove') }}</NButton>
      </template>
    </NModal>
  </PageShell>
</template>

<style scoped>
.head {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  justify-content: space-between;
  gap: var(--n-space-4);
  margin-bottom: var(--n-space-6);
}

.head__main {
  min-width: 0;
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

/* ===== 空状态 ===== */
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

.list { container-type: inline-size; }
.confirm-text { overflow-wrap: anywhere; }
</style>
