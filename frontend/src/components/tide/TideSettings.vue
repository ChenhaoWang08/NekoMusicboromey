<script setup>
import { nextTick, ref, watch } from 'vue'
import { NButton, NModal } from '@/ui'
import { scenes, tide } from './tide'
defineProps({ compact: Boolean })
const emit = defineEmits(['panel', 'mode'])
const open = ref(false)
const grid = ref(null)
let trigger
watch(open, async value => {
  emit('panel', value)
  if (value) trigger = document.activeElement
  await nextTick()
  if (value) {
    grid.value?.closest('.n-modal')?.addEventListener('keydown', handleTab)
    grid.value?.querySelector('[aria-pressed=true]')?.focus()
  }
  else trigger?.focus?.({ preventScroll: true })
})
function handleTab(event) {
  if (event.key !== 'Tab') return
  const items = grid.value?.closest('.n-modal')?.querySelectorAll('button:enabled,input:enabled')
  if (!items?.length) return
  const first = items[0], last = items[items.length-1]
  if ((event.shiftKey && event.target === first) || (!event.shiftKey && event.target === last)) {
    event.preventDefault()
    const next = event.shiftKey ? last : first
    next.focus()
  }
}
watch(() => [tide.scene, tide.motion], ([scene, motion]) => emit('mode', scene, motion), { immediate: true })
</script>

<template>
  <NButton variant="ghost" icon="sparkles" :round="compact" :title="$t('tide.title')"
           :aria-label="$t('tide.title')" @click="open = true">
    <template v-if="!compact">{{ $t('tide.title') }}</template>
  </NButton>
  <NModal v-if="open" v-model="open" size="sm" :title="$t('tide.title')">
    <div ref="grid" class="scenes">
      <NButton v-for="id in scenes" :key="id" :data-tide-scene="id" :aria-pressed="tide.scene === id"
               :variant="tide.scene === id ? 'outline' : 'ghost'" @click="tide.scene = id">
        <span class="swatch" aria-hidden="true" />{{ $t('tide.' + id) }}
      </NButton>
    </div>
    <p>{{ $t('tide.hint') }}</p>
    <label v-for="key in ['motion','drops','glass']" :key="key">
      {{ $t('tide.' + key) }}
      <input v-model="tide[key]" type="checkbox" />
    </label>
  </NModal>
</template>

<style scoped>
.scenes { display:grid; grid-template-columns:repeat(2,minmax(0,1fr)); gap:8px; }
.scenes [aria-pressed=true] { box-shadow:inset 0 0 0 2px var(--n-accent); }
.swatch { width:16px; height:16px; border-radius:50%; background:linear-gradient(145deg,var(--tide-light),var(--tide-deep)); }
p { color:var(--n-text-muted); margin:16px 0; }
label { display:flex; gap:12px; min-height:44px; align-items:center; justify-content:space-between; cursor:pointer; }
input { width:20px; height:20px; accent-color:var(--n-accent); flex:none; }
</style>
