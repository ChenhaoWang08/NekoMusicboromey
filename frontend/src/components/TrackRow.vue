<script setup>
import { computed, nextTick, ref } from 'vue'
import NIcon from '@/icons/NIcon.vue'
import { NButton } from '@/ui'
import { coverSrcset, musicCoverUrl } from '@/utils/coverImage'
import NowPlayingTag from './NowPlayingTag.vue'
import QualityBadge from './QualityBadge.vue'
import SearchText from './SearchText.vue'

const props = defineProps({
  track: { type: Object, required: true },
  active: Boolean,
  rank: Number,
  position: Number,
  downloadable: { type: Boolean, default: true },
  removable: Boolean,
  query: String,
  caption: String,
  versions: Number,
  expanded: Boolean,
  favorite: { type: Boolean, default: undefined },
})
const emit = defineEmits(['play', 'download', 'favorite', 'versions', 'remove'])
const details = ref(null)
const showDetails = ref(false)
async function openDetails() {
  showDetails.value = true
  await nextTick()
  details.value?.showModal()
}
const failedCover = ref('')
const cover = computed(() => musicCoverUrl(props.track))
const restricted = computed(() => props.track.playable === false)
const duration = computed(() => {
  const seconds = Math.floor(Number(props.track.duration))
  if (!Number.isFinite(seconds) || seconds <= 0) return ''
  return Math.floor(seconds / 60) + ':' + String(seconds % 60).padStart(2, '0')
})

function act(action) {
  if (action === 'remove' && !props.removable) return
  if (action === 'download' && !props.downloadable) return
  if (restricted.value && (action === 'play' || action === 'download')) return
  if (details.value?.open) details.value.close()
  emit(action, props.track)
}
</script>

<template>
  <article class="track" :class="{ 'track--active': active }">
    <span v-if="rank" class="rank">{{ rank }}</span>
    <span v-if="position" class="rank desktop">{{ position }}</span>
    <component :is="position ? 'button' : 'span'" class="cover"
      v-bind="position ? { type: 'button', disabled: restricted, 'aria-label': $t('home.playAria', { title: track.title }) } : {}"
      @click="position && act('play')">
      <img :src="failedCover === cover ? musicCoverUrl(0) : cover"
      :srcset="failedCover === cover ? undefined : coverSrcset(cover)"
      sizes="40px" width="40" height="40" alt="" loading="lazy" decoding="async"
      @error="failedCover = cover" />
    </component>
    <button type="button" class="info" :disabled="restricted" @click="act('play')"
      :aria-label="restricted ? track.title + ' · ' + $t('player.notPlayable') : $t('home.playAria', { title: track.title })">
      <span class="identity">
        <span class="title">
          <SearchText class="truncate" :text="track.title" :query="query || ''" :initials="track.matchKind === 'initials'" />
          <small v-if="versions > 1" class="mobile">×{{ versions }}</small>
          <NowPlayingTag v-if="active" />
          <NIcon v-if="track.lrc" name="file-text" :size="13" />
        </span>
        <span class="subtitle truncate">
          <template v-if="restricted">{{ $t('player.notPlayable') }} · </template>
          <span class="mobile">{{ track.artist }}</span>
          <span class="desktop">
            <template v-if="query && track.matchKind">{{ $t('search.reason.' + track.matchKind) }} · </template>
            <SearchText v-if="query && track.excerpt" :text="track.excerpt" :query="query" />
            <template v-else>{{ caption || track.album || $t('common.unknownAlbum') }}</template>
          </span>
        </span>
      </span>
      <SearchText class="artist truncate desktop" :text="track.artist" :query="query || ''" />
      <span class="duration desktop">{{ duration }}</span>
      <span class="quality desktop"><QualityBadge :quality="track.maxQuality" /></span>
    </button>
    <div class="actions desktop">
      <NButton v-if="versions > 1" variant="secondary" :aria-expanded="expanded" @click="act('versions')">
        {{ expanded ? $t('search.collapse') : $t('search.versions', { count: versions }) }}
      </NButton>
      <NButton :icon="active ? 'volume-2' : 'play'" variant="ghost" :disabled="restricted"
        :aria-label="active ? $t('nowPlaying.label') : $t('track.play')" @click="act('play')" />
      <NButton v-if="favorite !== undefined" icon="heart" :variant="favorite ? 'primary' : 'ghost'"
        :aria-label="favorite ? $t('track.unfavorite') : $t('track.favorite')" @click="act('favorite')" />
      <NButton v-if="downloadable" icon="download" variant="ghost" :disabled="restricted" :aria-label="$t('track.download')" @click="act('download')" />
      <NButton v-if="removable" variant="danger" icon="trash-2" :aria-label="$t('playlistDetail.removeFromPlaylist')" @click="act('remove')" />
    </div>
    <NButton variant="ghost" icon="more-h" aria-haspopup="dialog"
      :aria-label="$t('common.more') + ' · ' + track.title" @click="openDetails" />
    <dialog v-if="showDetails" ref="details" @close="showDetails = false" :aria-label="track.title">
      <header>
        <strong>{{ track.title }}</strong>
        <NButton variant="ghost" icon="close" :aria-label="$t('common.close')" @click="details.close()" />
      </header>
      <p>{{ track.artist }} · {{ track.album || $t('common.unknownAlbum') }}</p>
      <p>#{{ track.id }} · {{ duration }} <QualityBadge :quality="track.maxQuality" /></p>
      <p v-if="caption">{{ caption }}</p>
      <p v-if="query && track.matchKind">{{ $t('search.reason.' + track.matchKind) }}</p>
      <p v-if="query && track.excerpt"><SearchText :text="track.excerpt" :query="query" /></p>
      <p v-if="restricted">{{ $t('player.notPlayable') }}</p>
      <div class="actions">
        <NButton v-if="versions > 1" variant="secondary" :aria-expanded="expanded" @click="act('versions')">
          {{ expanded ? $t('search.collapse') : $t('search.versions', { count: versions }) }}
        </NButton>
        <NButton icon="play" :disabled="restricted" @click="act('play')">{{ $t('track.play') }}</NButton>
        <NButton v-if="favorite !== undefined" icon="heart" variant="secondary" @click="act('favorite')">
          {{ favorite ? $t('track.unfavorite') : $t('track.favorite') }}
        </NButton>
        <NButton v-if="downloadable" icon="download" variant="secondary" :disabled="restricted" @click="act('download')">{{ $t('track.download') }}</NButton>
        <NButton v-if="removable" variant="danger" icon="trash-2" @click="act('remove')">{{ $t('playlistDetail.removeFromPlaylist') }}</NButton>
      </div>
    </dialog>
  </article>
</template>

<style scoped>
.track, .info, .title, .actions, header { display: flex; align-items: center; }
.track {
  box-sizing: border-box;
  min-height: 56px;
  gap: var(--n-space-3);
  border-bottom: 1px solid var(--n-line);
  color: var(--n-text);
  font-variant-numeric: tabular-nums;
}
.track--active { background: var(--n-accent-soft); }
.track--active .title { color: var(--n-accent-strong); }
.rank { width: 3ch; text-align: center; color: var(--n-text-muted); }
.cover { display: grid; place-items: center; width: 44px; height: 44px; flex: none; }
.cover:focus-visible { outline: var(--n-focus-ring); }
img { flex: none; object-fit: cover; border-radius: var(--n-radius-sm); }
.info { min-height: 44px; gap: var(--n-space-3); text-align: left; color: inherit; }
.info, .identity { flex: 1; min-width: 0; }
.info:focus-visible { outline: var(--n-focus-ring); }
.info:disabled { cursor: not-allowed; }
.title { gap: var(--n-space-1); font-size: 15px; line-height: 21px; font-weight: 600; }
.title > :not(.truncate) { flex: none; }
.truncate { display: block; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.subtitle, .artist, .duration { font-size: 13px; line-height: 19px; color: var(--n-text-muted); }
.artist { width: 23%; }
.duration { width: 6ch; text-align: right; }
.quality { width: 4rem; text-align: center; }
.track :deep(.n-btn) { min-height: 44px; min-width: 44px; }
.mobile { display: none; }
dialog {
  margin: auto;
  width: min(26rem, 100% - 2rem);
  max-height: 85dvh;
  padding: var(--n-space-4);
  color: var(--n-text);
  background: var(--n-bg-elevated);
  border: 1px solid var(--n-line);
  border-radius: var(--n-radius);
  overflow-wrap: anywhere;
}
dialog:not([open]) { display: none; }
header { justify-content: space-between; }
dialog p { margin-block: var(--n-space-3); }
dialog .actions { flex-wrap: wrap; gap: var(--n-space-2); }
@media (prefers-reduced-motion: no-preference) {
  .info { transition: opacity 140ms var(--n-ease); }
  .info:enabled:active { opacity: .75; }
}
@media (hover: hover) {
  .track:not(.track--active):hover { background: var(--n-surface-hover); }
}
@container (max-width: 760px) {
  .track { gap: var(--n-space-2); }
  .desktop { display: none; }
  .mobile { display: inline; }
}
@media (max-width: 900px) {
  .track { min-height: 64px; gap: var(--n-space-2); }
  .desktop { display: none; }
  .mobile { display: inline; }
}
</style>
