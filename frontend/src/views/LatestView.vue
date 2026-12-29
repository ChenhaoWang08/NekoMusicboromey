<script setup>
/**
 * LatestView —— 最新音乐
 * ------------------------------------------------------------
 * 契约：GET /api/music/latest；播放经 usePlaybackBridge 统一入口。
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
import { playTracks, playTrackInList, isCurrentMusic } from '@/composables/usePlaybackBridge'
import { musicCoverUrl } from '@/utils/coverImage'
import { t, locale } from '@/i18n'

const toast = useToast()

const latestList = ref([])
const loading = ref(true)
const failed = ref(false)
const playable = computed(() => latestList.value.filter(item => item.playable !== false))

async function fetchLatest() {
  loading.value = true
  failed.value = false
  try {
    const response = await fetch(`${API_CONFIG.BASE_URL}/api/music/latest`)
    const data = await response.json()
    if (response.ok && data.success && Array.isArray(data.data)) {
      latestList.value = data.data.map((item) => ({
        ...item,
        coverUrl: musicCoverUrl(item),
      }))
    } else {
      failed.value = true
      console.error('获取最新音乐失败:', data.message)
    }
  } catch (error) {
    failed.value = true
    console.error('最新音乐请求失败:', error)
    toast.error(t('latest.loadFailed'))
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
    const downloadUrl = await resolveMediaUrl(music.id)
    const response = await fetch(downloadUrl)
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

function formatTime(timestamp) {
  if (!timestamp) return t('latest.unknownTime')
  const date = new Date(timestamp)
  const diff = Date.now() - date

  const seconds = Math.floor(diff / 1000)
  const minutes = Math.floor(seconds / 60)
  const hours = Math.floor(minutes / 60)
  const days = Math.floor(hours / 24)

  if (seconds < 60) return t('time.justNow')
  if (minutes < 60) return t('time.minutesAgo', { count: minutes })
  if (hours < 24) return t('time.hoursAgo', { count: hours })
  if (days < 7) return t('time.daysAgo', { count: days })

  return date.toLocaleDateString(locale.value, { year: 'numeric', month: '2-digit', day: '2-digit' })
}

onMounted(fetchLatest)
</script>

<template>

  <PageShell width="default">
    <header class="head">
      <div>
        <h1 class="head__title">{{ $t('latest.title') }}</h1>
        <p class="head__sub">{{ $t('latest.sub') }}</p>
      </div>
      <NButton
        v-if="latestList.length"
        variant="primary"
        icon="play"
        :disabled="!playable.length"
        @click="playAll"
      >
        {{ $t('track.playAll') }}
      </NButton>
    </header>

    <TrackListSkeleton v-if="loading" :rows="8" :show-index="false" :cover="40" :actions="3" compact dense icon-actions />
    <NCard v-else-if="failed" pad="lg" class="empty" role="alert">
      <p>{{ $t('latest.loadFailed') }}</p>
      <NButton @click="fetchLatest">{{ $t('common.retry') }}</NButton>
    </NCard>

    <NCard v-else-if="!latestList.length" pad="lg" class="empty">
      <span class="empty__icon"><NIcon name="sparkles" :size="26" /></span>
      <p class="empty__text">{{ $t('latest.empty') }}</p>
    </NCard>

    <div v-else class="list">
      <TrackRow
        v-for="item in latestList"
        :key="item.id"
        :track="item"
        :active="isCurrentMusic(item.id)"
        :caption="formatTime(item.createdAt)"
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
