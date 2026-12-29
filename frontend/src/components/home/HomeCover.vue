<script setup>
import { computed, ref, watch } from 'vue'
import { coverSrcset, resolveCoverPath } from '@/utils/coverImage'
import NIcon from '@/icons/NIcon.vue'

const props = defineProps({
  src: String,
  sizes: { type: String, default: '192px' },
  eager: Boolean,
})
const fallback = resolveCoverPath('')
const failed = ref(0)
watch(() => props.src, () => { failed.value = 0 })
const url = computed(() => failed.value ? fallback : props.src || fallback)
// 失败时同时移除 srcset，默认封面也失败则停止请求。
function recover() {
  failed.value = url.value === fallback ? 2 : 1
}
</script>

<template>
  <img v-if="failed < 2" :key="url" :src="url" :srcset="failed ? undefined : coverSrcset(url)"
       :sizes="sizes" :loading="eager ? 'eager' : 'lazy'" alt="" decoding="async" @error="recover" />
  <span v-else class="missing" aria-hidden="true"><NIcon name="music" :size="22" /></span>
</template>

<style scoped>
img, .missing { display: grid; width: 100%; height: 100%; min-width: 0; min-height: 0; object-fit: cover; }
.missing { place-items: center; background: var(--n-surface-hover); color: var(--n-text-muted); }
</style>
