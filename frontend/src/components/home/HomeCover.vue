<script setup>
import { ref, watch } from 'vue'
import { coverSrcset } from '@/utils/coverImage'
import NIcon from '@/icons/NIcon.vue'

const props = defineProps({
  src: String,
  sizes: { type: String, default: '192px' },
  eager: Boolean,
})
const failed = ref(false)
const loaded = ref(false)
watch(() => props.src, () => { failed.value = false; loaded.value = false })
// 缺图直接显示内置图标，避免为每张失效封面再请求一张大图。
</script>

<template>
  <img v-if="src && !failed" :key="src" :class="{ pending: !loaded }"
       @load="loaded = true" :src="src" :srcset="coverSrcset(src)" :sizes="sizes"
       :fetchpriority="eager ? 'high' : 'auto'" :loading="eager ? 'eager' : 'lazy'"
       alt="" :decoding="eager ? 'auto' : 'async'" @error="failed = true" />
  <span v-else class="missing" aria-hidden="true"><NIcon name="music" :size="22" /></span>
</template>

<style scoped>
img, .missing { display: grid; width: 100%; height: 100%; min-width: 0; min-height: 0; object-fit: cover; }
.pending { background: linear-gradient(110deg, var(--n-surface-hover), var(--n-line), var(--n-surface-hover)); }
.missing { place-items: center; background: linear-gradient(145deg, var(--n-atmosphere-teal), var(--n-surface-hover)); color: var(--n-text-muted); }
</style>
