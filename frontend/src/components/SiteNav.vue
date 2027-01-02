<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import NIcon from '@/icons/NIcon.vue'
import { NButton } from '@/ui'
import { t } from '@/i18n'
import { primaryLinks, libraryLinks, accountLinks, activeEntry } from '@/router/workspace.js'

const props = defineProps({ mode: String, expanded: Boolean, signedIn: Boolean })
const emit = defineEmits(['closed'])
const route = useRoute()
const drawer = ref(null)
const groups = computed(() => props.signedIn
  ? [primaryLinks, libraryLinks, accountLinks]
  : [primaryLinks, libraryLinks])
const label = key => key === 'VIP' ? key : t(key)
function close() {
  if (drawer.value?.open) drawer.value.close()
}
watch([() => route.fullPath, () => props.mode], close)
defineExpose({ open: () => drawer.value.showModal() })
</script>

<template>
  <nav id="workspace-nav" class="site-nav" :class="{ expanded, bottom: mode === 'bottom' }"
       :aria-label="t('workspace.navigation')">
    <div v-for="(links, i) in (mode === 'bottom' ? [primaryLinks] : groups)" :key="i" class="nav-group">
      <RouterLink v-for="[name, icon, key] in links" :key="name" :to="{ name }"
                  class="nav-link" :class="{ current: activeEntry(route.name) === name }"
                  :aria-label="label(key)" :title="label(key)">
        <NIcon :name="icon" :size="20" />
        <span v-if="expanded || mode === 'bottom'">{{ label(key) }}</span>
      </RouterLink>
    </div>
  </nav>

  <!-- 原生模态对话框负责键盘焦点、Esc 与关闭时的焦点恢复。 -->
  <dialog ref="drawer" id="workspace-menu" :aria-label="t('workspace.navigation')"
          @click.self="close" @close="emit('closed')">
    <div class="drawer-body">
      <div class="drawer-heading">
        {{ t('workspace.navigation') }}
        <NButton variant="ghost" icon="close" :aria-label="t('common.close')" autofocus @click="close" />
      </div>
      <nav :aria-label="t('workspace.navigation')">
        <div v-for="(links, i) in groups" :key="i" class="nav-group">
          <RouterLink v-for="[name, icon, key] in links" :key="name" :to="{ name }"
                      class="nav-link" :class="{ current: activeEntry(route.name) === name }" @click="close">
            <NIcon :name="icon" :size="20" />
            {{ label(key) }}
          </RouterLink>
        </div>
      </nav>
    </div>
  </dialog>
</template>

<style scoped>
.site-nav {
  position: fixed;
  inset: var(--app-header-h, var(--n-header-height)) auto var(--dock-height) 0;
  width: var(--nav-width);
  z-index: var(--n-z-sticky);
  background: var(--n-bg);
  border-right: 1px solid var(--n-line-subtle);
  padding: .75rem .5rem .75rem max(.5rem, var(--n-safe-left));
  overflow-y: auto;
  overscroll-behavior: contain;
  scrollbar-width: thin;
}
.site-nav.expanded { padding: var(--n-space-6) 12px var(--n-space-6) max(12px, var(--n-safe-left)); }
.nav-group { display: grid; gap: .25rem; }
.nav-group + .nav-group {
  margin-top: .75rem;
  border-top: 1px solid var(--n-line-subtle);
  padding-top: .75rem;
}
.nav-link {
  display: flex;
  align-items: center;
  gap: .75rem;
  min-width: 44px;
  min-height: 44px;
  padding: 10px 12px;
  color: var(--n-text-muted);
  font-size: var(--n-text-base);
  border-radius: var(--n-radius-xs);
  overflow-wrap: anywhere;
}
.site-nav:not(.expanded) .nav-link { justify-content: center; padding: 0; }
.nav-link:hover { background: var(--n-surface-hover); color: var(--n-text); }
.nav-link.current {
  background: var(--n-surface-hover);
  color: var(--n-accent);
  font-weight: 600;
  box-shadow: inset 3px 0 currentColor;
}
.bottom .nav-link.current { box-shadow: inset 0 3px currentColor; }
@media (forced-colors: active) {
  .nav-link.current { text-decoration: underline; border: 1px solid Highlight; }
}
.nav-link:focus-visible { outline: var(--n-focus-ring); outline-offset: -2px; }
/* 抽屉锁滚动时保持滚动条占位，避免临界宽度反复切换导航。 */
:global(html:has(.app--workspace)) { scrollbar-gutter: stable; }
:global(html:has(#workspace-menu[open])) { overflow: hidden; }
dialog {
  position: fixed;
  inset: 0 auto 0 0;
  margin: 0;
  border: 0;
  padding: 0;
  width: min(20rem, 92vw);
  height: 100dvh;
  max-height: none;
  background: var(--n-bg);
  color: var(--n-text);
  overscroll-behavior: contain;
}
dialog::backdrop { background: rgb(0 0 0 / 55%); }
.drawer-body {
  min-height: 100%;
  padding: var(--n-safe-top) 1rem calc(1rem + var(--n-safe-bottom)) max(1rem, var(--n-safe-left));
}
.drawer-heading {
  position: sticky;
  top: 0;
  background: var(--n-bg);
  display: flex;
  justify-content: space-between;
  align-items: center;
  min-height: 56px;
}
.drawer-heading button { min-width: 44px; min-height: 44px; }
.site-nav.bottom {
  inset: auto 0 0;
  width: auto;
  height: var(--bottom-nav);
  padding: 0 var(--n-safe-right) var(--n-safe-bottom) var(--n-safe-left);
  border: 0;
  box-shadow: inset 0 1px var(--n-line-subtle);
}
.bottom .nav-group { grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 0; height: 100%; }
.bottom .nav-link { flex-direction: column; gap: .125rem; font-size: var(--n-text-xs); }
.nav-link span { max-width: 100%; overflow: hidden; white-space: nowrap; text-overflow: ellipsis; }
</style>
