<template>
  <div class="pl-detail">
    <PageShell width="default">
      <!-- 歌单头 -->
      <section class="hero">
        <NButton
          class="hero__back"
          variant="ghost"
          icon="arrow-left"
          @click="goBack"
        >
          {{ $t('playlistDetail.back') }}
        </NButton>

        <div class="hero__main">
          <div class="hero__cover">
            <img
              :key="getPlaylistCover()"
              :src="getPlaylistCover()"
              :srcset="coverSrcset(getPlaylistCover())"
              sizes="(max-width: 900px) 150px, 200px"
              width="200"
              height="200"
              alt=""
              @error="handlePlaylistCoverError"
            />
          </div>
          <div class="hero__text">
            <h1 class="hero__title">{{ playlist?.name || $t('playlistDetail.fallbackName') }}</h1>
            <div v-if="playlist?.description">
              <p id="playlist-description" class="hero__desc" :class="{ expanded }">{{ playlist.description }}</p>
              <NButton variant="ghost" :aria-expanded="expanded" aria-controls="playlist-description" @click="expanded = !expanded">
                {{ $t(expanded ? 'search.collapse' : 'libraryUi.expand') }}
              </NButton>
            </div>
            <p v-if="playlist" class="hero__meta">
              <span>{{ playlist.creator?.nickname || $t('common.unknownUser') }}</span>
              <NIcon name="music" :size="14" />
              {{ $t('track.songCount', { count: playlist.musicCount ?? musicList.length }) }}
            </p>
          </div>
        </div>

        <div class="hero__actions">
          <NButton
            v-if="musicList.length > 0"
            variant="primary"
            icon="play"
            :disabled="!musicList.some(item => item.playable !== false)"
            @click="playAll"
          >
            {{ $t('track.playAll') }}
          </NButton>
          <NButton v-if="isOwner" variant="secondary" icon="plus" @click="showAddMusicDialog">
            {{ $t('playlistDetail.addMusic') }}
          </NButton>
          <NButton v-if="isOwner" variant="secondary" icon="edit" @click="editPlaylist">{{ $t('playlists.edit') }}</NButton>
          <NButton v-if="isOwner" variant="secondary" icon="file-up" :to="{ name: 'playlists', query: { target: playlistId } }">
            {{ $t('libraryUi.importHere') }}
          </NButton>
        </div>
      </section>

      <!-- 加载 -->
      <TrackListSkeleton
        v-if="loading"
        :rows="6"
        :show-index="true"
        :cover="40" compact
        :show-duration="true"
        :actions="1"
        icon-actions
        dense
      />

      <NCard v-else-if="failed" role="alert">
        {{ $t('playlistDetail.loadFailed') }}
        <NButton @click="fetchPlaylistDetail">{{ $t('common.retry') }}</NButton>
      </NCard>
      <!-- 曲目列表 -->
      <div v-else-if="musicList.length > 0" class="list">
        <TrackRow v-for="(music, index) in musicList" :key="music.id + '-' + index"
          :track="music" :position="index + 1" :active="isCurrentMusic(music.id)"
          :removable="isOwner && !writing" :downloadable="false" @play="playMusic(index)" @remove="removeMusic(music.id)" />
      </div>

      <!-- 空状态 -->
      <NCard v-else pad="lg" class="empty">
        <span class="empty__icon"><NIcon name="list-music" :size="26" /></span>
        <h2 class="empty__title">{{ $t('playlistDetail.emptyTitle') }}</h2>
        <p class="empty__text">
          <template v-if="isOwner">{{ $t('playlistDetail.emptyOwner') }}</template>
          <template v-else>{{ $t('playlistDetail.emptyOther') }}</template>
        </p>
        <NButton v-if="isOwner" variant="primary" icon="plus" @click="showAddMusicDialog">
          {{ $t('playlistDetail.addMusic') }}
        </NButton>
      </NCard>
    </PageShell>

    <!-- 添加音乐 -->
    <NModal v-model="showAddMusic" :title="$t('playlistDetail.addMusic')" size="md" @close="closeAddMusicDialog">
      <NInput
        v-model="searchQuery"
        icon="search"
        :placeholder="$t('playlistDetail.searchPlaceholder')"
        autocomplete="off"
        clearable
        @update:model-value="handleSearch"
      />

      <div v-if="searchResults.length > 0" class="results">
        <button
          v-for="music in searchResults"
          :key="music.id"
          type="button"
          class="results__row"
          :class="{ 'results__row--disabled': music.playable === false }"
          :disabled="writing || !isOwner || music.playable === false"
          @click="addMusicToPlaylist(music)"
        >
          <img
            class="results__cover"
            :src="getCoverUrl(music)"
            :srcset="coverSrcset(getCoverUrl(music))"
            sizes="44px"
            width="44"
            height="44"
            alt=""
            loading="lazy"
            @error="handleCoverError"
          />
          <span class="results__text">
            <span class="results__title">
              <span class="results__title-text">{{ music.title }}</span>
              <QualityBadge :quality="music.maxQuality" />
              <span v-if="music.playable === false" class="results__restricted">{{ $t('player.notPlayable') }}</span>
            </span>
            <span class="results__artist">{{ music.artist }}</span>
          </span>
          <span class="results__add"><NIcon name="plus" :size="14" />{{ $t('playlistDetail.join') }}</span>
        </button>
      </div>
      <p v-else-if="searchQuery.trim()" class="results__empty">{{ $t('playlistDetail.noResults') }}</p>
      <p v-else class="results__empty">{{ $t('playlistDetail.searchHint') }}</p>
    </NModal>
  </div>
</template>

<script setup>
import { previewSite } from '@/composables/usePreviewConnection.js'
import { remotePlaylistsVersion } from '@/localLibrary/runtime.js'
import { ref, onMounted, computed, watch, onBeforeUnmount } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import API_CONFIG from '@/config/apiConfig.js'
import { useToast } from '@/composables/useToast'
import NIcon from '@/icons/NIcon.vue'
import QualityBadge from '@/components/QualityBadge.vue'
import { NButton, NCard, NInput, NModal } from '@/ui'
import TrackListSkeleton from '@/components/TrackListSkeleton.vue'
import { PageShell } from '@/layouts'
import { playTracks, isCurrentMusic } from '@/composables/usePlaybackBridge'
import TrackRow from '@/components/TrackRow.vue'
import { ownsPlaylist, playbackSelection } from '@/utils/libraryPresentation.js'
import { useAuth } from '@/composables/useAuth'
import { tryOpenPlaylistInApp } from '@/utils/nativeAppOpen.js'
import { verifiedUser } from '@/utils/userStore.js'
import { coverSrcset, musicCoverUrl } from '@/utils/coverImage'
import { fallbackCover } from '@/utils/coverFallback.js'
import { t } from '@/i18n'
import { avatarUrl } from '@/utils/userAvatar.js'
import { applyPageSeo, DEFAULT_ROBOTS, PRIVATE_ROBOTS, SITE_ORIGIN } from '@/utils/seoMeta'

const toast = useToast()
const router = useRouter()
const route = useRoute()

const playlist = ref(null)
const musicList = ref([])
const loading = ref(true)
const writing = ref(false)
const showAddMusic = ref(false)
const searchQuery = ref('')
const searchResults = ref([])

const playlistId = computed(() => route.params.id)

const { token: authToken } = useAuth()
const isOwner = computed(() => !!authToken.value && ownsPlaylist(verifiedUser(), playlist.value))
const canEdit = () => ownsPlaylist(verifiedUser(), playlist.value) && String(playlist.value.id) === String(playlistId.value)
const expanded = ref(false)
const failed = ref(false)
let revision = 0
let searchRound = 0

const getToken = () => {
  return localStorage.getItem('userToken')
}

const fetchPlaylistDetail = async () => {
  const request = ++revision
  const token = getToken()
  const valid = () => request === revision && token === getToken()
  loading.value = true
  failed.value = false
  try {
    // 先获取歌单的基本信息
    await fetchPlaylistInfo(valid)
    if (!valid()) return
    if (!playlist.value) {
      failed.value = true
      return
    }

    // 然后获取歌单的音乐列表；携带 token 时高权限账号可获得正确的 playable 状态
    const response = await fetch(`${API_CONFIG.BASE_URL}/api/user/playlist/music/${playlistId.value}`, {
      method: 'GET',
      headers: getToken() ? { Authorization: getToken() } : {},
    })
    
    const data = await response.json()
    if (!valid()) return
    if (response.ok && data.success && Array.isArray(data.musicList) &&
        (data.playlistId == null || String(data.playlistId) === String(playlistId.value))) {
      musicList.value = data.musicList
      // 更新歌单的音乐数量
      if (playlist.value && data.total !== undefined) {
        playlist.value.musicCount = data.total
      }
      if (playlist.value) applyPlaylistSeo()
    } else {
      failed.value = true
      toast.error(data.message || t('playlistDetail.loadFailed'))
    }
  } catch (error) {
    if (!valid()) return
    failed.value = true
    console.error('获取歌单详情失败:', error)
    toast.error(t('playlistDetail.loadFailed'))
  } finally {
    if (valid()) loading.value = false
  }
}

const fetchPlaylistInfo = async (valid) => {
  try {
    // 直接获取歌单详情（不需要token）
    const response = await fetch(`${API_CONFIG.BASE_URL}/api/playlist/${playlistId.value}`, {
      method: 'GET'
    })
    
    const data = await response.json()
    if (!valid()) return
    if (response.ok && data.success && String(data.playlist?.id) === String(playlistId.value)) {
      playlist.value = data.playlist
      applyPlaylistSeo()
    } else {
      console.warn('未找到歌单:', playlistId.value)
      toast.error(t('playlistDetail.notFound'))
      applyPageSeo({
        title: '歌单不存在 - Neko歌姬计划',
        description: '该歌单不存在或已下架。',
        path: `/playlist/${playlistId.value}`,
        robots: PRIVATE_ROBOTS,
        jsonLd: null,
      })
    }
  } catch (error) {
    console.error('获取歌单信息失败:', error)
    // 不显示错误提示，因为可能只是未登录
  }
}

/** 把歌单里的曲目整理成全局播放器认识的曲目对象 */
const toTrack = (music) => ({
  id: music.id,
  title: music.title,
  artist: music.artist,
  album: music.album || '',
  duration: music.duration || 0,
  playable: music.playable !== false,
})

const playMusic = index => {
  const selection = playbackSelection(musicList.value, index)
  if (selection) playTracks(selection.tracks.map(toTrack), selection.index)
}

const playAll = () => {
  const playableTracks = musicList.value.filter((music) => music.playable !== false)
  if (playableTracks.length === 0) {
    toast.warning(t('playlistDetail.emptyWarning'))
    return
  }

  playTracks(playableTracks.map(toTrack), 0)
  if (!previewSite) toast.success(t('playlistDetail.playAllStarted', { count: playableTracks.length }))
}

const getCoverUrl = (music) => musicCoverUrl(music)

const getPlaylistCover = () => {
  // 如果歌单有音乐，使用第一首音乐的封面
  if (musicList.value && musicList.value.length > 0) {
    return getCoverUrl(musicList.value[0])
  }
  // 如果没有音乐，使用用户头像
  const userId = playlist.value?.userId ?? 'default'
  return avatarUrl(userId);
}

const applyPlaylistSeo = () => {
  const current = playlist.value
  if (!current) return
  const creator = current.creator?.nickname || 'Neko 用户'
  const count = current.musicCount ?? musicList.value.length
  const coverPath = musicList.value[0]?.coverPath || '/og-image.jpg'
  const pageUrl = `${SITE_ORIGIN}/playlist/${current.id}`
  const imageUrl = /^https?:\/\//i.test(coverPath) ? coverPath : `${SITE_ORIGIN}${coverPath}`
  const sample = musicList.value.slice(0, 5).map((music) => music.title).filter(Boolean).join('、')
  const description = `免费在线收听歌单《${current.name}》— ${creator} 创建，共 ${count} 首`
    + `${sample ? `，包含 ${sample} 等曲目` : ''}。Neko歌姬计划提供高品质流媒体、歌词与收藏，永久免费。`
  const title = `${current.name || '歌单'} - 歌单 Playlist | ${creator} | Neko歌姬计划`
  const tracks = musicList.value.slice(0, 100).map((music, index) => ({
    '@type': 'ListItem',
    position: index + 1,
    url: `${SITE_ORIGIN}/detail/${music.id}`,
    item: {
      '@type': 'MusicRecording',
      name: music.title || '',
      url: `${SITE_ORIGIN}/detail/${music.id}`,
      ...(music.artist ? { byArtist: { '@type': 'MusicGroup', name: music.artist } } : {}),
    },
  }))
  const playlistNode = {
    '@type': 'MusicPlaylist',
    '@id': `${pageUrl}#playlist`,
    name: current.name || '未命名歌单',
    url: pageUrl,
    image: imageUrl,
    description,
    creator: { '@type': 'Person', name: creator },
    numTracks: count,
    inLanguage: ['zh-CN', 'en'],
  }
  if (tracks.length > 0) {
    playlistNode.track = {
      '@type': 'ItemList',
      numberOfItems: count,
      itemListElement: tracks,
    }
  }

  applyPageSeo({
    title,
    description,
    keywords: `${current.name || ''},歌单,playlist,${creator},免费在线播放,在线听歌,Neko歌姬计划`,
    path: `/playlist/${current.id}`,
    image: coverPath,
    imageAlt: `${current.name || '歌单'} 封面`,
    type: 'music.playlist',
    robots: DEFAULT_ROBOTS,
    jsonLd: {
      '@context': 'https://schema.org',
      '@graph': [
        {
          '@type': 'WebPage',
          '@id': `${pageUrl}#webpage`,
          url: pageUrl,
          name: title,
          description,
          primaryImageOfPage: imageUrl,
          mainEntity: { '@id': `${pageUrl}#playlist` },
          inLanguage: ['zh-CN', 'en'],
        },
        playlistNode,
      ],
    },
  })
}

const handleCoverError = (event) => {
  fallbackCover(event.target)
}

const handlePlaylistCoverError = (event) => {
  event.target.dataset.fallback = 'true'
  const userId = playlist.value?.userId ?? 'default'
  fallbackCover(event.target, avatarUrl(userId))
}

const showAddMusicDialog = () => {
  if (!canEdit()) return
  showAddMusic.value = true
}

const closeAddMusicDialog = () => {
  searchRound++
  showAddMusic.value = false
  searchQuery.value = ''
  searchResults.value = []
}

const handleSearch = async () => {
  const round = ++searchRound
  if (!canEdit()) return
  if (!searchQuery.value.trim()) {
    searchResults.value = []
    return
  }
  
  try {
    const response = await fetch(`${API_CONFIG.BASE_URL}/api/music/search`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        ...(getToken() ? { Authorization: getToken() } : {}),
      },
      body: JSON.stringify({
        query: searchQuery.value.trim()
      })
    })
    
    const data = await response.json()
    if (round !== searchRound || !canEdit()) return
    if (data.success && Array.isArray(data.results)) {
      searchResults.value = data.results
    } else {
      searchResults.value = []
    }
  } catch (error) {
    console.error('搜索失败:', error)
  }
}

const addMusicToPlaylist = async (music) => {
  if (writing.value || !canEdit()) return
  const request = revision
  if (music?.playable === false) {
    toast.error(t('player.notPlayable'))
    return
  }
  const token = getToken()
  writing.value = true
  try {
    const response = await fetch(`${API_CONFIG.BASE_URL}/api/user/playlist/music/add`, {
      method: 'POST',
      headers: {
        'Authorization': token,
        'Content-Type': 'application/json'
      },
      body: JSON.stringify({
        playlistId: playlistId.value,
        musicId: music.id
      })
    })
    
    const data = await response.json()
    if (request !== revision || token !== getToken() || !canEdit()) return
    if (response.ok && data.success === true) {
      toast.success(t('playlistDetail.addSuccess'))
      closeAddMusicDialog()
      await fetchPlaylistDetail()
    } else {
      toast.error(data.message || t('playlistDetail.addFailed'))
    }
  } catch (error) {
    if (request !== revision || token !== getToken() || !canEdit()) return
    console.error('添加音乐失败:', error)
    toast.error(t('playlistDetail.addFailed'))
  } finally {
    writing.value = false
  }
}

const removeMusic = async (musicId) => {
  if (writing.value || !canEdit()) return
  const request = revision
  if (!confirm(t('playlistDetail.removeConfirm'))) return
  
  const token = getToken()
  writing.value = true
  try {
    const response = await fetch(`${API_CONFIG.BASE_URL}/api/user/playlist/music/remove`, {
      method: 'POST',
      headers: {
        'Authorization': token,
        'Content-Type': 'application/json'
      },
      body: JSON.stringify({
        playlistId: playlistId.value,
        musicId: musicId
      })
    })
    
    const data = await response.json()
    if (request !== revision || token !== getToken() || !canEdit()) return
    if (response.ok && data.success === true) {
      toast.success(t('playlistDetail.removeSuccess'))
      await fetchPlaylistDetail()
    } else {
      toast.error(data.message || t('playlistDetail.removeFailed'))
    }
  } catch (error) {
    if (request !== revision || token !== getToken() || !canEdit()) return
    console.error('移除音乐失败:', error)
    toast.error(t('playlistDetail.removeFailed'))
  } finally {
    writing.value = false
  }
}

const editPlaylist = () => {
  if (canEdit()) router.push({ name: 'playlists', query: { edit: playlistId.value } })
}

const goBack = () => {
  router.back()
}

onMounted(() => {
  // 手机端尝试拉起原生 App（无 App 时会带 nekoweb=1 回到本页，不死循环）
  if (playlistId.value) {
    tryOpenPlaylistInApp(playlistId.value)
  }
})
watch(remotePlaylistsVersion, () => {
  if (!authToken.value || authToken.value !== getToken()) return
  // 其他标签可能已删除歌单，禁止沿用上一次加载的所有权和曲目。
  playlist.value = null
  musicList.value = []
  closeAddMusicDialog()
  void fetchPlaylistDetail()
})
watch([playlistId, authToken], () => {
  closeAddMusicDialog()
  expanded.value = false
  playlist.value = null
  musicList.value = []
  fetchPlaylistDetail()
}, { immediate: true })
onBeforeUnmount(() => { revision++; searchRound++ })
</script>

<style scoped>
.pl-detail {
  position: relative;
  min-height: 100dvh;
}

/* ==================== 移动下载横幅 ==================== */



/* ==================== 歌单头 ==================== */
.hero {
  margin-bottom: var(--n-space-6);
}

.hero__back {
  margin-bottom: var(--n-space-4);
}

.hero__main {
  display: flex;
  align-items: center;
  gap: clamp(18px, 3vw, 32px);
}

.hero__cover {
  position: relative;
  flex: none;
  width: clamp(180px, 20vw, 220px);
  aspect-ratio: 1;
  border-radius: var(--n-radius-lg);
  overflow: hidden;
  border: 1px solid var(--n-line-strong);
  background: var(--n-surface-soft);
  box-shadow: var(--n-shadow-lg);
}

.hero__cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.hero__text {
  min-width: 0;
}

.hero__title {
  margin: 0 0 var(--n-space-2);
  font-size: 30px;
  font-weight: var(--n-weight-bold);
  letter-spacing: -0.03em;
  line-height: 1.12;
  overflow-wrap: anywhere;
}

.hero__desc {
  margin: 0 0 var(--n-space-2);
  color: var(--n-text-muted);
  font-size: var(--n-text-base);
  line-height: var(--n-leading-normal);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.hero__desc.expanded { display: block; white-space: pre-wrap; }
.hero__desc, .hero__meta { overflow-wrap: anywhere; }
.hero__meta {
  flex-wrap: wrap;
  display: inline-flex;
  align-items: center;
  gap: var(--n-space-2);
  margin: 0;
  color: var(--n-text-faint);
  font-size: var(--n-text-sm);
}

.hero__actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--n-space-3);
  margin-top: var(--n-space-5);
}

.list { container-type: inline-size; }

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

/* ==================== 添加音乐弹窗 ==================== */
.results {
  display: flex;
  flex-direction: column;
  gap: var(--n-space-1);
  margin-top: var(--n-space-4);
  max-height: min(52vh, 420px);
  overflow-y: auto;
}

.results__row {
  display: flex;
  align-items: center;
  gap: var(--n-space-3);
  padding: var(--n-space-2);
  border-radius: var(--n-radius-sm);
  text-align: left;
  transition: background var(--n-duration-fast) var(--n-ease);
}

.results__row--disabled {
  opacity: 0.55;
}

.results__row--disabled .results__cover {
  filter: grayscale(1);
}

@media (hover: hover) {
  .results__row:hover {
    background: var(--n-surface-hover);
  }
}

.results__cover {
  width: 44px;
  height: 44px;
  border-radius: var(--n-radius-xs);
  object-fit: cover;
  flex: none;
  border: 1px solid var(--n-line-subtle);
}

.results__text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  flex: 1;
}

.results__title {
  display: flex;
  align-items: center;
  gap: var(--n-space-1);
  min-width: 0;
  color: var(--n-text);
  font-size: var(--n-text-base);
  font-weight: var(--n-weight-medium);
}

.results__title-text {
  min-width: 0;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.results__restricted {
  flex: none;
  color: var(--n-warning);
  font-size: var(--n-text-xs);
  font-weight: var(--n-weight-medium);
}

.results__artist {
  color: var(--n-text-muted);
  font-size: var(--n-text-sm);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.results__add {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  flex: none;
  padding: 5px 10px;
  border-radius: var(--n-radius-xs);
  background: var(--n-accent-soft);
  color: var(--n-accent-strong);
  font-size: var(--n-text-xs);
  font-weight: var(--n-weight-semibold);
}

.results__empty {
  margin: var(--n-space-6) 0 0;
  text-align: center;
  color: var(--n-text-faint);
  font-size: var(--n-text-sm);
}

@media (max-width: 900px) {
  .hero__cover { width: 150px; }
  .hero__title { font-size: 24px; }
}
@media (max-width: 560px) {
  .hero__main { flex-direction: column; align-items: flex-start; gap: var(--n-space-4); }
}
</style>
