<script setup>
import TideSettings from '@/components/tide/TideSettings.vue'
import { tide } from '@/components/tide/tide'
import { computed, defineAsyncComponent, ref } from 'vue'
import { useRoute } from 'vue-router'
import { NButton, NModal, NSkeleton } from '@/ui'
import NIcon from '@/icons/NIcon.vue'
import { PageShell } from '@/layouts'
import QualityBadge from '@/components/QualityBadge.vue'
import NowPlayingTag from '@/components/NowPlayingTag.vue'
import HomeCover from '@/components/home/HomeCover.vue'
import CoverRail from '@/components/home/CoverRail.vue'
import { durationText } from '@/components/home/discovery.js'
import { useDiscovery } from '@/components/home/useDiscovery.js'
import { isCurrentMusic } from '@/composables/usePlaybackBridge'
import { user } from '@/utils/userStore.js'

const route = useRoute()
const isMusicSite = window.location.origin === 'https://music.nekocore.cn'
const CatRipple = defineAsyncComponent(() => import('@/components/home/CatRipple.vue'))
const {
  hot, recent, hero, hasDaily, playlists, personalized, pending, failed, playingId,
  loadPublic, loadPlaylists, playSong, playHero, playPlaylist,
} = useDiscovery()
const heroLoading = computed(() => !hero.value && (pending.value.ranking || pending.value.daily))
const details = ref(null)
const showDetails = ref(false)
function info(song, list) {
  details.value = { song, list }
  showDetails.value = true
}
</script>

<template>
  <CatRipple v-if="tide.motion && isMusicSite && route.name === 'home' && route.path === '/'" />
  <PageShell width="wide" class="home-page"
    :data-scroll-pending="heroLoading || pending.ranking || pending.latest || pending.playlists || undefined">
    <header class="home-head">
      <div>
        <p>Neko Resonance</p>
        <h1>{{ $t('home.discover') }}</h1>
      </div>
      <TideSettings />
    </header>

    <section class="feature-panel" :aria-busy="heroLoading">
      <div class="copy">
        <small>{{ hasDaily ? $t('home.dailyBadge') : $t('home.picked') }}</small>
        <h2>{{ $t('home.quietTitle') }}</h2>
        <template v-if="hero">
          <p :title="[hero.title, hero.artist].filter(Boolean).join(' · ')">
            {{ hero.title }}<template v-if="hero.artist"> · {{ hero.artist }}</template>
          </p>
          <NButton variant="primary" icon="play" @click="playHero">
            {{ $t(hasDaily ? 'home.playRecommended' : 'home.playHot') }}
          </NButton>
        </template>
        <template v-else-if="heroLoading">
          <NSkeleton width="75%" height="24" />
          <NSkeleton width="120" height="44" />
        </template>
        <NButton v-else-if="failed.ranking" icon="refresh" @click="loadPublic('ranking')">{{ $t('common.retry') }}</NButton>
        <NButton v-else to="/latest">{{ $t('home.newSongs') }}</NButton>
      </div>
      <div v-if="hero || heroLoading" class="hero-art">
        <HomeCover v-if="hero" :src="hero.coverUrl" eager sizes="(max-width:560px) 96px, (max-width:900px) 120px, 176px" />
        <NSkeleton v-else height="100%" />
      </div>
    </section>

    <CoverRail :title="$t(personalized ? 'home.playlistTitle' : 'home.featured')">
      <template #actions>
        <NButton variant="ghost" icon="refresh" :loading="pending.playlists && !!playlists.length"
                 :disabled="pending.playlists" :aria-label="$t('home.playlistRefresh')" :title="$t('home.playlistRefresh')"
                 @click="loadPlaylists()" />
        <NButton variant="ghost" icon-after="chevron-right" to="/playlists">{{ $t('workspace.playlists') }}</NButton>
      </template>
      <template v-if="pending.playlists && !playlists.length">
        <div v-for="i in 7" :key="i" class="cover-card" aria-hidden="true">
          <div class="art"><NSkeleton height="100%" /></div>
          <NSkeleton width="82%" height="22" /><NSkeleton width="62%" height="20" />
        </div>
      </template>
      <article v-for="(p, index) in playlists" :key="p.id" class="cover-card">
        <RouterLink :to="'/playlist/' + p.id" :title="p.name">
          <div class="art" :class="{ mosaic: p.covers.length === 4 }">
            <HomeCover v-for="(url, tile) in p.covers" :eager="index === 0 && tile === 0" :key="url" :src="url" :sizes="p.covers.length === 4 ? '96px' : '192px'" />
          </div>
          <strong>{{ p.name }}</strong>
          <small v-if="p.description" :title="p.description">{{ p.description }}</small>
        </RouterLink>
        <div class="overlay">
          <NButton class="cover-card__play" variant="primary" round icon="play" :loading="playingId === p.id"
                   :aria-label="$t('home.playAria', { title: p.name })" @click="playPlaylist(p.id)" />
        </div>
      </article>
    </CoverRail>
    <p v-if="failed.playlists || (!pending.playlists && !playlists.length)" class="state" role="status">
      {{ $t(failed.playlists ? 'home.playlistLoadFailed' : 'home.playlistEmpty') }}
      <NButton variant="ghost" @click="loadPlaylists()">{{ $t('common.retry') }}</NButton>
    </p>

    <section class="section-block" :aria-label="$t('home.popular')">
      <header class="section-head">
        <h2>{{ $t('home.popular') }}</h2>
        <NButton variant="ghost" icon-after="chevron-right" to="/ranking">{{ $t('home.quickRanking') }}</NButton>
      </header>
      <div v-if="pending.ranking" :aria-label="$t('common.loading')" role="status">
        <div v-for="i in 6" :key="i" class="track" aria-hidden="true">
          <span class="idx" /><NSkeleton width="44" height="44" radius="6" /><NSkeleton width="68%" height="20" />
        </div>
      </div>
      <p v-else-if="!hot.length" class="state" role="status">
        {{ $t(failed.ranking ? 'home.loadRankingFailed' : 'ranking.empty') }}
        <NButton variant="ghost" @click="loadPublic('ranking')">{{ $t('common.retry') }}</NButton>
      </p>
      <article v-for="(song, i) in hot" :key="song.id" class="track">
        <span class="idx">{{ String(i+1).padStart(2, '0') }}</span>
        <button class="thumb" type="button" :aria-label="$t('home.playAria', { title: song.title })" @click="playSong(song, hot)">
          <HomeCover :src="song.coverUrl" sizes="44px" />
          <NIcon name="play" :size="18" />
        </button>
        <button type="button" class="track-title" :title="song.title" @click="playSong(song, hot)">
          <span><strong>{{ song.title }}</strong><NowPlayingTag v-if="isCurrentMusic(song.id)" />
            <QualityBadge :quality="song.maxQuality" /></span>
          <small>{{ song.artist }}</small>
        </button>
        <span class="artist">{{ song.artist }}</span>
        <span class="time">{{ durationText(song.duration) }}</span>
        <NButton icon="more-h" variant="ghost" :aria-label="$t('common.more') + ' · ' + song.title" @click="info(song, hot)" />
      </article>
    </section>

    <CoverRail :title="$t('home.newSongs')">
      <template #actions>
        <NButton variant="ghost" icon-after="chevron-right" to="/latest">{{ $t('common.more') }}</NButton>
      </template>
      <template v-if="pending.latest">
        <div v-for="i in 7" :key="i" class="cover-card" aria-hidden="true">
          <div class="art"><NSkeleton height="100%" /></div>
          <NSkeleton width="82%" height="22" /><NSkeleton width="62%" height="20" />
          <span class="meta"><NSkeleton width="42%" height="18" /></span>
        </div>
      </template>
      <article v-for="song in recent" :key="song.id" class="cover-card">
        <button class="song" type="button" :aria-label="$t('home.playAria', { title: song.title })"
                :title="song.title + ' · ' + song.artist" @click="playSong(song, recent)">
          <span class="art">
            <HomeCover :src="song.coverUrl" />
            <span class="cover-card__play"><NIcon :name="isCurrentMusic(song.id) ? 'volume-2' : 'play'" :size="18" /></span>
          </span>
          <strong>{{ song.title }}</strong>
          <small>{{ song.artist }}</small>
          <span class="meta"><QualityBadge :quality="song.maxQuality" />{{ durationText(song.duration) }}</span>
        </button>
        <NButton class="mobile-more" icon="more-h" variant="ghost" :aria-label="$t('common.more') + ' · ' + song.title" @click="info(song, recent)" />
      </article>
    </CoverRail>
    <p v-if="!pending.latest && !recent.length" class="state" role="status">
      {{ $t(failed.latest ? 'home.loadLatestFailed' : 'latest.empty') }}
      <NButton variant="ghost" @click="loadPublic('latest')">{{ $t('common.retry') }}</NButton>
    </p>

    <nav class="links" :aria-label="$t('home.quickAria')">
      <NButton variant="ghost" icon="file-up" to="/playlists?import=lxmc">{{ $t('home.lxmcImport') }}</NButton>
      <NButton variant="ghost" icon="download" to="/download">{{ $t('home.downloadClient') }}</NButton>
      <NButton v-if="user" variant="ghost" icon="upload" to="/upload">{{ $t('home.quickUpload') }}</NButton>
      <NButton v-else variant="ghost" icon="heart" to="/favorites">{{ $t('home.quickFavorites') }}</NButton>
    </nav>

    <NModal v-if="details" v-model="showDetails" :title="details?.song.title" size="sm">
      <template v-if="details">
        <p>{{ details.song.artist }}</p>
        <p>{{ details.song.album }}</p>
        <p class="meta">{{ durationText(details.song.duration) }} <QualityBadge :quality="details.song.maxQuality" /></p>
        <NButton variant="primary" icon="play" @click="playSong(details.song, details.list); showDetails = false">{{ $t('common.play') }}</NButton>
      </template>
    </NModal>
  </PageShell>
</template>

<style scoped>
.home-head, .section-head, .feature-panel, .state, .links {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--n-space-4);
}
.home-head { flex-wrap:wrap; align-items: end; margin-bottom: 20px; }
.home-head p, small, .artist, .time, .state, .meta, .copy p, .idx { color: var(--n-text-muted); }
small { font: var(--n-type-caption); }
h1 { font: var(--n-type-page); }
h2 { font: var(--n-type-section); }
.section-block, .links { margin-top: var(--n-space-8); }
.section-head { margin-bottom: 12px; flex-wrap: wrap; }
.links, .state { justify-content: flex-start; flex-wrap: wrap; }
.links { border-top: 1px solid var(--n-line); padding-top: var(--n-space-4); }

.feature-panel {
  position: relative;
  isolation: isolate;
  border-radius: var(--n-radius-lg);
  min-height: 224px;
  padding: 24px 32px;
  gap: 20px;
  background:
    radial-gradient(ellipse at 86% 20%, var(--n-atmosphere-teal), transparent 52%),
    linear-gradient(115deg, var(--n-atmosphere-base), var(--n-atmosphere-deep));
}
/* 静态水滴与颗粒共用一个局部装饰层，不在正文和按钮上叠加滤镜。 */
@media (min-width: 901px) and (prefers-reduced-motion: no-preference) and (forced-colors: none) {
  .feature-panel::before {
    content: '';
    pointer-events: none;
    position: absolute;
    inset: 0;
    z-index: -1;
    border-radius: inherit;
    --shine: var(--n-atmosphere-mist);
    background:
      radial-gradient(circle at right 243px top 46px, transparent 7px, var(--shine) 8px, transparent 10px),
      radial-gradient(circle at right 274px bottom 39px, transparent 11px, var(--shine) 12px, transparent 14px),
      url('../components/home/grain.png');
    opacity: var(--n-grain-opacity);
  }
}
.copy { min-width: 0; max-width: 65%; overflow-wrap: anywhere; }
.copy h2 { font: var(--n-type-hero); text-wrap: balance; margin: 5px 0 10px; }
.copy h2:lang(zh) { word-break: keep-all; }
.copy p { margin-bottom: 18px; overflow: hidden; white-space: nowrap; text-overflow: ellipsis; }
.copy :deep(.n-btn) { white-space: normal; min-height: 44px; height: auto; padding-block: 8px; line-height: 1.3; }
.copy .n-skeleton + .n-skeleton { margin-top: 18px; }
.hero-art { position: relative; width: 176px; flex: none; aspect-ratio: 1; border-radius: var(--n-radius-control); overflow: hidden; }
/* 即使没有歌单简介，也保留第二行高度，避免榜单在加载完成后上移。 */
.cover-card > a strong:last-child { padding-bottom: 1.25rem; }
.cover-card { position: relative; min-width: 0; }
.cover-card a, .song { display: block; text-align: left; width: 100%; color: var(--n-text); }
.cover-card :is(a, .song):focus-visible { outline-offset: -3px; border-radius: var(--n-radius-control); }
.cover-card .cover-card__play:focus-visible { outline-color: var(--n-text-inverse); outline-offset: -4px; }
.art, .overlay { display: block; position: relative; width: 100%; aspect-ratio: 1; }
.art { border-radius: var(--n-radius-control); overflow: hidden; background: var(--n-bg-elevated); }
.mosaic { display: grid; grid-template: repeat(2, minmax(0,1fr)) / repeat(2, minmax(0,1fr)); }
.overlay { position: absolute; inset: 0 0 auto; pointer-events: none; }
.cover-card__play {
  position: absolute;
  right: 8px;
  bottom: 8px;
  display: grid;
  place-items: center;
  pointer-events: auto;
  width: 44px;
  height: 44px;
  border-radius: 50%;
  background: var(--n-accent);
  color: var(--n-text-inverse);
  transition: opacity var(--n-duration-fast) var(--n-ease);
  opacity: 0;
}
.cover-card:hover .cover-card__play, .cover-card__play[aria-busy] { opacity: 1; }
.cover-card:focus-within .cover-card__play { opacity: 1; }
@media (hover: none) {
  .cover-card__play { opacity: 1; }
}
.cover-card strong, .cover-card small, .track strong, .track small {
  display: block;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
strong { font: var(--n-type-title); }
.cover-card strong, .cover-card > .art + .n-skeleton { margin-top: 8px; }
.meta { display: flex; gap: 8px; align-items: center; font: var(--n-type-label); margin-top: 4px; }
.track {
  display: grid;
  grid-template-columns: 28px 44px minmax(0,1fr) minmax(100px,.65fr) 56px 44px;
  gap: 12px;
  min-height: 56px;
  align-items: center;
  padding: 6px 8px;
  border-radius: var(--n-radius-xs);
  border-bottom: 1px solid var(--n-line);
}
.track:hover, .track:focus-within { background: var(--n-surface-hover); }
.thumb { width: 44px; height: 44px; position: relative; border-radius: 6px; overflow: hidden; }
.thumb > :deep(svg) { position: absolute; inset: 0; margin: auto; opacity: 0; }
.thumb:hover :deep(img), .thumb:focus-visible :deep(img) { opacity: .4; }
.thumb:hover > :deep(svg), .thumb:focus-visible > :deep(svg) { opacity: 1; }
.track-title { min-width: 0; min-height: 44px; text-align: left; }
.track-title > span { display: flex; gap: 8px; align-items: center; }
.artist { overflow-wrap: anywhere; }
.idx, .meta { font-variant-numeric: tabular-nums; }
.time { text-align: right; font: var(--n-type-label); font-variant-numeric: tabular-nums; }
.mobile-more, .track small { display: none; }
@media (max-width: 900px) {
  .feature-panel { padding: 20px; min-height: 200px; }
  .hero-art { width: 120px; }
  .copy h2 { font-size: 1.75rem; line-height: 2.25rem; }
  .track { grid-template-columns: 44px minmax(0,1fr) 44px; gap: 10px; min-height: 64px; }
  .track small { display: block; }
  .idx, .artist, .time, .cover-card .meta, .track-title :deep(.quality-badge) { display: none; }
  .song strong, .song small { margin-right: 44px; }
  .mobile-more { display: inline-flex; position: absolute; bottom: 0; right: 0; }
}
@media (max-width: 560px) {
  .home-head small { font: var(--n-type-label); }
  .feature-panel { padding: 18px; gap: 12px; min-height: 184px; }
  .hero-art { width: 96px; }
  .copy { max-width: 100%; }
  .copy h2 { font-size: 1.5625rem; line-height: 1.25; }
  .copy p { font: var(--n-type-caption); margin-bottom: 12px; }
  .links { gap: 4px; }
}
@media (max-width: 360px) {
  .hero-art, .home-head small { display: none; }
}
@media (prefers-reduced-motion: reduce), (forced-colors: active) {
  .feature-panel { background: var(--n-bg-elevated); }
  .cover-card__play { opacity: 1; }
}
</style>
