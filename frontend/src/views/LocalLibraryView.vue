<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { localLibraryState, getLocalLibrary, initLocalLibrary } from '@/localLibrary/runtime.js'
import PlaylistShelf from '@/components/PlaylistShelf.vue'
import TrackRow from '@/components/TrackRow.vue'
import NIcon from '@/icons/NIcon.vue'
import { NButton } from '@/ui'
import { playbackSelection } from '@/utils/libraryPresentation.js'
import { playTracks, isCurrentMusic } from '@/composables/usePlaybackBridge'
import { openAuthDialog } from '@/composables/useAuthDialog'
import { PageShell } from '@/layouts'
import { locale } from '@/i18n'

const route = useRoute(), router = useRouter()
const state = computed(() => localLibraryState.value)
const sections = ['favorites', 'playlists', 'downloads']
const section = computed(() => {
  if (['favorites', 'playlists'].includes(route.name)) return route.name
  return sections.includes(route.query.section) ? route.query.section : 'favorites'
})
const currentPlaylist = ref(null)
const playlist = computed(() => available.value && state.value.data.playlists.find(p => p.id === currentPlaylist.value))
const en = computed(() => String(locale.value).toLowerCase().startsWith('en'))
const label = (zh, english) => en.value ? english : zh
const date = (n) => n ? new Date(n).toLocaleString() : label('未同步', 'Not synced')
watch([() => state.value.version, () => state.value.mode, section], () => { currentPlaylist.value = null })
const available = computed(() => ['guest', 'retained', 'online'].includes(state.value.mode) &&
  getLocalLibrary()?.canUseDisplayedLibrary())
const tracks = computed(() => {
  if (!available.value) return []
  if (section.value === 'downloads') return state.value.data.downloads.map(item => item.track)
  if (section.value === 'playlists') return playlist.value?.tracks ?? []
  return state.value.data.favorites
})
function retryIdentity() {
  const runtime = getLocalLibrary()
  if (runtime) runtime.refreshIdentity()
  else initLocalLibrary()
}
function navigate(s) { currentPlaylist.value = null; router.push({ name: 'local-library', query: { section: s } }) }
function play(track, position) {
  if (!available.value || !getLocalLibrary()?.canUseDisplayedLibrary()) return
  if (tracks.value[position] !== track) return
  const selection = playbackSelection(tracks.value, position)
  if (selection) playTracks(selection.tracks, selection.index)
}
async function forget() {
  if (state.value.mode !== 'retained') return
  if (!window.confirm(label('清除本机保留的音乐库？不会删除云端收藏。', 'Forget this device copy? Cloud favorites are not deleted.'))) return
  await getLocalLibrary()?.forgetRetained()
}
</script>
<template>
  <PageShell width="default">
    <section class="lfml">
      <header>
        <h1>{{ label('本机音乐库', 'Local music library') }}</h1>
        <p v-if="!available" role="status">{{ $t(state.error ? 'libraryUi.blocked' : 'libraryUi.checking') }}</p>
        <p v-else-if="state.mode === 'retained'">{{ label('未登录 · 已授权保留的本机副本 · 只读', 'Signed out · Retained device copy · Read only') }}</p>
        <p v-else-if="state.mode === 'online'">{{ label('已登录 · 本机同步副本 · 修改请使用原收藏/歌单页面', 'Signed in · Local copy · Edit in your cloud library') }}</p>
        <p v-else-if="state.mode === 'guest'">{{ label('独立游客音乐库', 'Independent guest library') }}</p>

        <p v-if="available && state.mode !== 'guest'">{{ label('收藏同步', 'Favorites synced') }}: {{ date(state.data.favoritesAt) }} · {{ label('歌单同步', 'Playlists synced') }}: {{ date(state.data.playlistsAt) }}</p>
        <p v-if="state.busy" role="status">{{ label('同步中…', 'Syncing…') }}</p>
        <p v-if="state.error" role="alert">{{ label('本机库暂不可用或同步未完成；原有云端功能不受影响。', 'Local storage or sync is incomplete; cloud functionality remains available.') }}</p>
      </header>
      <nav v-if="available" :aria-label="label('本机音乐库', 'Local music library')">
        <NButton v-for="key in sections" :key="key" :variant="section === key ? 'primary' : 'secondary'"
          :aria-pressed="section === key" @click="navigate(key)">
          {{ key === 'favorites' ? label('收藏', 'Favorites') : key === 'playlists' ? label('歌单', 'Playlists') : label('下载记录', 'Download history') }}
        </NButton>
        <NButton v-if="state.mode === 'retained'" variant="danger" @click="forget">{{ label('清除本机副本', 'Forget device copy') }}</NButton>
        <NButton v-if="state.mode !== 'online'" variant="secondary" @click="openAuthDialog('login')">{{ label('登录', 'Sign in') }}</NButton>
        <template v-else>
          <NButton variant="secondary" :disabled="state.busy" @click="getLocalLibrary()?.syncAll()">{{ label('重新同步', 'Sync now') }}</NButton>
          <NButton v-if="section !== 'downloads'" variant="ghost" :to="{ name: section }">{{ $t('libraryUi.cloud') }} →</NButton>
        </template>
      </nav>
      <NButton v-else-if="state.error" :disabled="state.busy" @click="retryIdentity">{{ $t('common.retry') }}</NButton>
      <template v-if="available">
        <template v-if="section === 'playlists' && !playlist">
          <PlaylistShelf v-if="state.data.playlists.length" :rows="state.data.playlists" @open="currentPlaylist = $event.id" />
          <div v-else class="blank">
            <NIcon name="list-music" :size="28" />
            {{ label('暂无本机歌单', 'No local playlists') }}
          </div>
        </template>
        <div v-else class="tracks">
          <template v-if="playlist">
            <NButton variant="ghost" icon="arrow-left" @click="currentPlaylist = null">{{ label('返回歌单', 'Back to playlists') }}</NButton>
            <h2>{{ playlist.name }}</h2>
            <p v-if="playlist.description">{{ playlist.description }}</p>
          </template>
          <p v-if="section === 'downloads' && tracks.length">{{ label('已发起下载，未验证文件是否已保存', 'Downloads initiated. File saving is unverified.') }}</p>
          <TrackRow v-for="(track, index) in tracks" :key="section + '-' + track.id + '-' + index"
            :track="track" :position="playlist ? index + 1 : undefined" :active="isCurrentMusic(track.id)"
            :caption="section === 'downloads' ? date(state.data.downloads[index].startedAt) : ''"
            :downloadable="false" @play="play(track, index)" />
          <div v-if="!tracks.length" class="blank">
            <NIcon :name="section === 'downloads' ? 'download' : playlist ? 'list-music' : 'heart'" :size="28" />
            {{ section === 'downloads' ? label('暂无下载记录', 'No download history')
            : playlist ? $t('playlistDetail.emptyTitle') : label('暂无本机收藏', 'No local favorites') }}
          </div>
        </div>
      </template>
      <p class="note">{{ label('本机库不保存音频；播放仍需符合当前服务端权限。', 'This library stores metadata, not audio. Playback is subject to current server access.') }}</p>
    </section>
  </PageShell>
</template>
<style scoped>
.lfml {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: var(--n-space-4);
  color: var(--n-text);
  overflow-wrap: anywhere;
}
.lfml h1 { font-size: clamp(24px, 3vw, 30px); }
.lfml header p, .note { margin-block: var(--n-space-1); color: var(--n-text-muted); }
.lfml nav { display: flex; flex-wrap: wrap; gap: var(--n-space-2); }
.lfml nav :deep(.n-btn) { min-height: 44px; }
.tracks { container-type: inline-size; }
.blank {
  display: grid;
  justify-items: center;
  gap: var(--n-space-3);
  padding-block: var(--n-space-8);
  border-block: 1px solid var(--n-line);
  color: var(--n-text-muted);
}
.note { font-size: var(--n-text-sm); }
@media (max-width: 560px) {
  .lfml nav { display: grid; grid-template-columns: repeat(2, minmax(0,1fr)); }
  .lfml nav :deep(.n-btn) { padding-inline: var(--n-space-1); white-space: normal; height: auto; }
  .lfml nav :deep(.n-btn:last-child:nth-child(odd)) { grid-column: 1 / -1; }
}
</style>
