<script setup>
/**
 * RankingView —— 热门音乐排行榜
 * ------------------------------------------------------------
 * 契约：GET /api/music/ranking；播放经 usePlaybackBridge 统一入口。
 */
import { computed, ref, onMounted } from 'vue'
import API_CONFIG from '@/config/apiConfig.js'
import { resolveMediaUrl } from '@/utils/mediaUrl.js'
import { downloadTicket, downloadStillCurrent, rememberDownload } from '@/localLibrary/runtime.js'
import NIcon from '@/icons/NIcon.vue'
import TrackRow from '@/components/TrackRow.vue'
import { NButton, NCard } from '@/ui'
import TrackListSkeleton from '@/components/TrackListSkeleton.vue'
import { PageShell } from '@/layouts'
import { useToast } from '@/composables/useToast'
import { t } from '@/i18n'
import { playTracks, playTrackInList, isCurrentMusic } from '@/composables/usePlaybackBridge'
import { musicCoverUrl } from '@/utils/coverImage'

const toast = useToast()

const rankingList = ref([])
const loading = ref(true)
const failed = ref(false)
const playable = computed(() => rankingList.value.filter(item => item.playable !== false))

async function fetchRanking() {
  loading.value = true
  failed.value = false
  try {
    const response = await fetch(`${API_CONFIG.BASE_URL}/api/music/ranking`)
    const data = await response.json()
    if (response.ok && data.success && Array.isArray(data.data)) {
      rankingList.value = data.data.map((item) => ({
        ...item,
        coverUrl: musicCoverUrl(item),
      }))
    } else {
      failed.value = true
      console.error('获取排行榜失败:', data.message)
    }
  } catch (error) {
    failed.value = true
    console.error('排行榜请求失败:', error)
    toast.error(t('ranking.loadFailed'))
  } finally {
    loading.value = false
  }
}

const toTrack = (music) => ({
  id: music.id,
  title: music.title,
  artist: music.artist,
  album: music.album,
  duration: music.duration,
  coverPath: music.coverPath || music.coverUrl,
})

function playMusic(music) {
  if (music.playable === false) return
  // 以当前列表为播放队列，保证「下一首」能接着播放
  playTrackInList(toTrack(music), playable.value.map(toTrack))
  toast.success(t('track.playStarted', { title: music.title }))
}

function playAll() {
  if (!playable.value.length) return
  playTracks(playable.value.map(toTrack), 0)
  toast.success(t('track.playAllStarted', { count: playable.value.length }))
}

async function downloadMusic(music) {
  if (music.playable === false) return
  const localTicket = downloadTicket()
  try {
    const mediaUrl = await resolveMediaUrl(music.id)
    const response = await fetch(mediaUrl)
    if (!response.ok) throw new Error(t('track.downloadError'))
    const blob = await response.blob()
    if (!downloadStillCurrent(localTicket)) return
    const blobUrl = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = blobUrl
    link.download = `${music.title}-${music.artist}.mp3`
    document.body.appendChild(link)
    link.click()
    rememberDownload(localTicket, music, link.download)
    document.body.removeChild(link)
    URL.revokeObjectURL(blobUrl)
    toast.success(t('track.downloadStarted', { title: music.title }))
  } catch (error) {
    console.error('下载失败:', error)
    toast.error(t('track.downloadFailed'))
  }
}

onMounted(fetchRanking)
</script>

<template>

  <PageShell width="default">
    <header class="head">
      <div>
        <h1 class="head__title">{{ $t('ranking.title') }}</h1>
        <p class="head__sub">{{ $t('ranking.sub') }}</p>
      </div>
      <NButton
        v-if="rankingList.length"
        variant="primary"
        icon="play"
        :disabled="!playable.length"
        @click="playAll"
      >
        {{ $t('track.playAll') }}
      </NButton>
    </header>

    <TrackListSkeleton v-if="loading" :rows="8" :show-index="true" :cover="40" :actions="3" compact dense icon-actions />
    <NCard v-else-if="failed" pad="lg" class="empty" role="alert">
      <p>{{ $t('ranking.loadFailed') }}</p>
      <NButton @click="fetchRanking">{{ $t('common.retry') }}</NButton>
    </NCard>

    <NCard v-else-if="!rankingList.length" pad="lg" class="empty">
      <span class="empty__icon"><NIcon name="trophy" :size="26" /></span>
      <p class="empty__text">{{ $t('ranking.empty') }}</p>
    </NCard>

    <div v-else class="list">
      <TrackRow
        v-for="(item, index) in rankingList"
        :key="item.id"
        :track="item"
        :active="isCurrentMusic(item.id)"
        :rank="index + 1"
        :caption="$t('ranking.playCount', { count: item.playCount })"
        @play="playMusic"
        @download="downloadMusic"
      />
    </div>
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

.empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--n-space-3);
  padding: var(--n-space-12) var(--n-space-6);
  text-align: center;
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

.empty__text {
  margin: 0;
  color: var(--n-text-muted);
  font-size: var(--n-text-sm);
}

.list { container-type: inline-size; }
</style>
