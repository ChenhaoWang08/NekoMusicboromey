<script setup>
import { computed, ref } from 'vue'
import { NButton, NInput } from '@/ui'
import NIcon from '@/icons/NIcon.vue'
import { locale } from '@/i18n'
import { visiblePlaylists } from '@/utils/libraryPresentation.js'

const props = defineProps({
  rows: { type: Array, required: true },
  cover: Function,
  owner: Function,
})
defineEmits(['open', 'edit', 'delete'])
const filter = ref('')
const list = ref(false)
const byName = ref(false)
const visible = computed(() => visiblePlaylists(props.rows, filter.value, byName.value, locale.value))
</script>

<template>
  <section class="shelf">
    <div class="controls">
      <NInput v-model="filter" class="filter" icon="search" clearable
        :aria-label="$t('libraryUi.filter')" :placeholder="$t('libraryUi.filter')" />
      <NButton variant="secondary" icon="arrow-up-down" :aria-pressed="byName" @click="byName = !byName">
        {{ $t('libraryUi.sort') }}
      </NButton>
      <NButton v-for="item in [false, true]" :key="String(item)"
        :variant="list === item ? 'primary' : 'secondary'" :icon="item ? 'list-music' : 'layout-grid'"
        :aria-pressed="list === item" :aria-label="$t(item ? 'libraryUi.list' : 'libraryUi.grid')" @click="list = item" />
    </div>
    <p role="status">{{ $t('libraryUi.scope') }} · {{ visible.length }} / {{ rows.length }}</p>
    <div class="collection" :class="{ linear: list }">
      <article v-for="row in visible" :key="row.id">
        <button type="button" class="open" @click="$emit('open', row)">
          <span class="art">
            <NIcon name="list-music" :size="26" />
            <img v-if="cover" :key="cover(row)" :src="cover(row)" alt="" loading="lazy" decoding="async"
              @error="$event.target.hidden = true" />
          </span>
          <span class="body">
            <strong>{{ row.name }}</strong>
            <span>{{ $t('track.songCount', { count: row.musicCount ?? row.tracks?.length ?? 0 }) }}</span>
            <span v-if="row.description" class="description">{{ row.description }}</span>
          </span>
        </button>
        <div v-if="owner?.(row)" class="actions">
          <NButton variant="ghost" icon="edit" :aria-label="$t('playlists.edit') + ' · ' + row.name" @click="$emit('edit', row)" />
          <NButton variant="ghost" icon="trash-2" :aria-label="$t('playlists.delete') + ' · ' + row.name" @click="$emit('delete', row)" />
        </div>
      </article>
    </div>
    <p v-if="!visible.length">{{ $t('libraryUi.noMatch') }}</p>
  </section>
</template>

<style scoped>
.shelf { container-type: inline-size; min-width: 0; }
.controls, .actions { display: flex; align-items: center; gap: var(--n-space-2); flex-wrap: wrap; }
.filter { flex: 1 1 16rem; min-width: 0; }
.shelf :deep(.n-btn) { min-width: 44px; min-height: 44px; }
.controls [aria-pressed="true"] { color: var(--n-text-inverse); background: var(--n-accent); }
p, .body { font-size: 13px; color: var(--n-text-muted); }
.collection { display: grid; gap: var(--n-space-4); grid-template-columns: repeat(auto-fill, minmax(min(100%, 180px), 1fr)); }
article, .open, .body { display: flex; flex-direction: column; min-width: 0; }
article { border-bottom: 1px solid var(--n-line); }
.open { gap: var(--n-space-3); text-align: left; flex: 1; padding-block: var(--n-space-2); }
.open:focus-visible { outline: var(--n-focus-ring); }
.art { width: 100%; aspect-ratio: 1; display: grid; place-items: center; position: relative; overflow: hidden;
  color: var(--n-accent-strong); background: var(--n-accent-soft); border-radius: var(--n-radius); }
.art img { position: absolute; inset: 0; width: 100%; height: 100%; object-fit: cover; }
.art img[hidden] { display: none; }
.body { gap: var(--n-space-1); width: 100%; overflow-wrap: anywhere; }
strong { font-size: 15px; color: var(--n-text); overflow: hidden; white-space: nowrap; text-overflow: ellipsis; }
.description { display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; }
.linear { grid-template-columns: minmax(0,1fr); gap: 0; }
.linear article, .linear .open { flex-direction: row; align-items: center; }
.linear .art { width: 48px; flex: none; }
.linear .body { flex: 1; }
@container (max-width: 540px) {
  .filter { flex-basis: 100%; }
  .collection:not(.linear) { grid-template-columns: repeat(2, minmax(0,1fr)); gap: var(--n-space-2); }
  .linear .description { display: none; }
}
@container (max-width: 255px) {
  .collection:not(.linear) { grid-template-columns: minmax(0,1fr); }
  .linear article { flex-direction: column; align-items: stretch; }
}
@media (hover:hover) { .open:hover strong { color: var(--n-accent-strong); } }
@media (prefers-reduced-motion:no-preference) {
  .open { transition: opacity 140ms var(--n-ease); }
  .open:active { opacity: .75; }
}
</style>
