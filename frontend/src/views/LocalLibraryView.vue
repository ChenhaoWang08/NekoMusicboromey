<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { localLibraryState, getLocalLibrary } from '@/localLibrary/runtime.js'
import { playTrack } from '@/composables/usePlaybackBridge'
import { openAuthDialog } from '@/composables/useAuthDialog'
import { PageShell, AmbientBackdrop } from '@/layouts'
import { locale } from '@/i18n'

const route = useRoute(), router = useRouter()
const state = computed(() => localLibraryState.value)
const section = computed(() => route.name === 'favorites' ? 'favorites' : route.name === 'playlists' ? 'playlists' : String(route.query.section || 'favorites'))
const currentPlaylist = ref(null)
const playlist = computed(() => state.value.data.playlists.find(p => p.id === currentPlaylist.value))
const en = computed(() => String(locale.value).toLowerCase().startsWith('en'))
const label = (zh, english) => en.value ? english : zh
const date = (n) => n ? new Date(n).toLocaleString() : label('未同步', 'Not synced')
watch([() => state.value.version, () => state.value.mode, section], () => { currentPlaylist.value = null })
const available = computed(() => ['guest', 'retained', 'online'].includes(state.value.mode))
function navigate(s) { currentPlaylist.value = null; router.push({ name: 'local-library', query: { section: s } }) }
function play(track) {
  if (!available.value || !getLocalLibrary()?.canUseDisplayedLibrary()) return
  const d = state.value.data
  if (!d.favorites.includes(track) && !d.playlists.some(p => p.tracks.includes(track)) && !d.downloads.some(r => r.track === track)) return
  // Only clean metadata reaches the existing player, whose media resolver requests current access.
  playTrack(track)
}
async function forget() {
  if (state.value.mode !== 'retained') return
  if (!window.confirm(label('清除本机保留的音乐库？不会删除云端收藏。', 'Forget this device copy? Cloud favorites are not deleted.'))) return
  await getLocalLibrary()?.forgetRetained()
}
</script>
<template>
  <AmbientBackdrop />
  <PageShell width="default">
    <section class="lfml">
      <header>
        <h1>{{ label('本机音乐库', 'Local music library') }}</h1>
        <p v-if="state.mode === 'retained'">{{ label('未登录 · 已授权保留的本机副本 · 只读', 'Signed out · Retained device copy · Read only') }}</p>
        <p v-else-if="state.mode === 'online'">{{ label('已登录 · 本机同步副本 · 修改请使用原收藏/歌单页面', 'Signed in · Local copy · Edit in your cloud library') }}</p>
        <p v-else-if="state.mode === 'guest'">{{ label('独立游客音乐库', 'Independent guest library') }}</p>
        <p v-else>{{ label('正在确认本机身份，暂不显示个人数据', 'Checking identity; personal data is hidden') }}</p>
        <p>{{ label('收藏同步', 'Favorites synced') }}: {{ date(state.data.favoritesAt) }} · {{ label('歌单同步', 'Playlists synced') }}: {{ date(state.data.playlistsAt) }}</p>
        <p v-if="state.busy" role="status">{{ label('同步中…', 'Syncing…') }}</p>
        <p v-if="state.error" role="alert">{{ label('本机库暂不可用或同步未完成；原有云端功能不受影响。', 'Local storage or sync is incomplete; cloud functionality remains available.') }}</p>
      </header>
      <nav aria-label="Local library">
        <button type="button" @click="navigate('favorites')">{{ label('收藏', 'Favorites') }}</button>
        <button type="button" @click="navigate('playlists')">{{ label('歌单', 'Playlists') }}</button>
        <button type="button" @click="navigate('downloads')">{{ label('下载记录', 'Download history') }}</button>
        <button v-if="state.mode==='retained'" type="button" @click="forget">{{ label('清除本机副本', 'Forget device copy') }}</button>
        <button v-if="state.mode==='guest'||state.mode==='retained'" type="button" @click="openAuthDialog('login')">{{ label('登录', 'Sign in') }}</button>
        <button v-if="state.mode==='online'" type="button" @click="getLocalLibrary()?.syncAll()">{{ label('重新同步', 'Sync now') }}</button>
      </nav>
      <template v-if="available">
        <ul v-if="section==='favorites'">
          <li v-for="track in state.data.favorites" :key="track.id"><span>{{ track.title }} · {{ track.artist }}</span><button @click="play(track)">{{ label('播放', 'Play') }}</button></li>
          <li v-if="!state.data.favorites.length">{{ label('暂无本机收藏', 'No local favorites') }}</li>
        </ul>
        <template v-else-if="section==='playlists'">
          <template v-if="playlist">
            <button @click="currentPlaylist=null">{{ label('返回歌单', 'Back to playlists') }}</button>
            <h2>{{ playlist.name }}</h2>
            <ul><li v-for="(track,i) in playlist.tracks" :key="i"><span>{{ i+1 }}. {{ track.title }} · {{ track.artist }}</span><button @click="play(track)">{{ label('播放', 'Play') }}</button></li></ul>
          </template>
          <ul v-else>
            <li v-for="p in state.data.playlists" :key="p.id"><span>{{ p.name }} · {{ p.tracks.length }} {{ label('首', 'tracks') }}</span><button @click="currentPlaylist=p.id">{{ label('查看', 'Open') }}</button></li>
            <li v-if="!state.data.playlists.length">{{ label('暂无本机歌单', 'No local playlists') }}</li>
          </ul>
        </template>
        <ul v-else-if="section==='downloads'">
          <li v-for="record in state.data.downloads" :key="record.downloadId"><span>{{ record.track.title }} · {{ date(record.startedAt) }} · {{ label('已发起，未验证文件保存', 'Initiated; file not verified') }}</span><button @click="play(record.track)">{{ label('在线播放', 'Play online') }}</button></li>
          <li v-if="!state.data.downloads.length">{{ label('暂无下载记录', 'No download history') }}</li>
        </ul>
      </template>
      <p>{{ label('本机库不保存音频；播放仍需符合当前服务端权限。', 'This library stores metadata, not audio. Playback is subject to current server access.') }}</p>
    </section>
  </PageShell>
</template>
<style scoped>
.lfml { display:grid; gap:1rem; color:var(--n-text); }
.lfml header p { color:var(--n-text-muted); margin:.35rem 0; }
.lfml nav { display:flex; flex-wrap:wrap; gap:.5rem; }
.lfml button { border:1px solid var(--n-line-subtle); color:inherit; background:transparent; border-radius:8px; padding:.45rem .75rem; cursor:pointer; }
.lfml button:focus-visible { outline:2px solid currentColor; }
.lfml ul { list-style:none; margin:0; padding:0; }
.lfml li { display:flex; align-items:center; justify-content:space-between; gap:1rem; padding:.65rem .2rem; border-bottom:1px solid var(--n-line-subtle); }
.lfml li span { overflow-wrap:anywhere; }
</style>
