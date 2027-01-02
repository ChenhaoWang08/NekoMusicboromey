<script setup>
import { onMounted, ref } from 'vue'
import NIcon from '@/icons/NIcon.vue'
defineProps({ tracks: { type: Array, required: true }, currentId: [Number, String] })
defineEmits(['select'])
const list = ref(null)
onMounted(() => list.value?.querySelector('[aria-current]')?.scrollIntoView({ block: 'nearest' }))
</script>

<template>
  <div ref="list" class="qt-queue">
    <p v-if="!tracks.length">{{ $t('player.playlistEmpty') }}</p>
    <button v-for="(item, index) in tracks" :key="item.id + ':' + index" type="button"
      :aria-current="String(currentId) === String(item.id) ? 'true' : undefined"
      :disabled="item.playable === false" @click="$emit('select', index)">
      <NIcon v-if="String(currentId) === String(item.id)" name="music-2" :size="16" />
      <span v-else>{{ index + 1 }}</span>
      <span><strong>{{ item.title }}</strong><small>{{ item.artist }}</small></span>
    </button>
  </div>
</template>

<style scoped>
.qt-queue { overflow-y:auto; overscroll-behavior:contain; min-height:0; padding:var(--n-space-2); color:var(--n-text-muted); }
button { display:grid; width:100%; grid-template-columns:3em minmax(0,1fr); align-items:center; justify-items:center;
  padding:10px 6px; border:0; background:transparent; color:inherit; font:inherit; font-size:var(--n-text-sm);
  cursor:pointer; border-radius:var(--n-radius-sm); font-variant-numeric:tabular-nums; }
button:enabled:hover { background:var(--n-surface-hover); }
button:focus-visible { outline:2px solid var(--n-accent); outline-offset:-2px; }
button:disabled { opacity:.55; cursor:default; }
button[aria-current] { color:var(--n-accent); background:var(--n-accent-soft); }
button span:last-child { width:100%; text-align:start; }
strong, small { display:block; white-space:nowrap; text-overflow:ellipsis; overflow:hidden; }
strong { color:var(--n-text); font-weight:600; }
[aria-current] strong { color:inherit; }
small { margin-top:3px; color:var(--n-text-muted); }
</style>
