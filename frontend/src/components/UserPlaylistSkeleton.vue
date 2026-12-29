<script setup>
/**
 * UserPlaylistSkeleton —— 「我的歌单」卡片骨架屏
 * ------------------------------------------------------------
 * 对齐真实歌单卡：方形封面、标题、带图标的歌曲数、两行简介、
 * 底部编辑 / 删除操作条（仅自己的歌单会显示，这里统一占位）。
 */
import NSkeleton from '@/ui/NSkeleton.vue'

defineProps({
  count: { type: Number, default: 8 },
})
</script>

<template>
  <div
    class="user-pl-skeleton"
    role="status"
    aria-busy="true"
    :aria-label="$t('common.loading')"
  >
    <div v-for="i in count" :key="i" class="user-pl-skeleton__card">
      <div class="user-pl-skeleton__cover">
        <NSkeleton width="100%" height="100%" :radius="0" />
      </div>
      <div class="user-pl-skeleton__body">
        <NSkeleton :width="i % 2 ? '72%' : '58%'" height="24" />
        <div class="user-pl-skeleton__meta">
          <NSkeleton circle width="13" height="13" />
          <NSkeleton width="88" height="18" />
        </div>
        <NSkeleton width="100%" height="21" />
        <NSkeleton :width="i % 3 ? '64%' : '48%'" height="21" />
      </div>
      <div class="user-pl-skeleton__actions">
        <NSkeleton width="44" height="44" radius="10" />
        <NSkeleton width="44" height="44" radius="10" />
      </div>
    </div>
    <span class="n-visually-hidden">{{ $t('common.loading') }}</span>
  </div>
</template>

<style scoped>
.user-pl-skeleton {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 180px), 1fr));
  gap: var(--n-space-4);
}

.user-pl-skeleton__card {
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border: 1px solid var(--n-line);
  border-radius: var(--n-radius-lg);
  background: var(--n-surface);
}

.user-pl-skeleton__cover {
  aspect-ratio: 1;
  overflow: hidden;
  border-bottom: 1px solid var(--n-line-subtle);
  background: var(--n-surface-soft);
}

.user-pl-skeleton__body {
  display: flex;
  flex-direction: column;
  gap: var(--n-space-2);
  flex: 1;
  padding: var(--n-space-4);
}

.user-pl-skeleton__meta {
  display: flex;
  align-items: center;
  gap: 4px;
}

.user-pl-skeleton__actions {
  display: flex;
  gap: var(--n-space-2);
  padding-block: var(--n-space-1);
  border-top: 1px solid var(--n-line-subtle);
}
@media (min-width: 320px) and (max-width: 560px) {
  .user-pl-skeleton { grid-template-columns: repeat(2, minmax(0,1fr)); gap: var(--n-space-2); }
  .user-pl-skeleton__body { padding: var(--n-space-1); }
}
</style>
