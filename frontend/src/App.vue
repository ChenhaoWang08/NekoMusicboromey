<script setup>
/**
 * App —— 应用外壳
 * ------------------------------------------------------------
 * 编排：顶栏（顶） + 路由内容 + 底栏（底） + 全局播放条（底，停靠式）。
 *
 * 播放条策略（决策见 docs/UI重构开发文档.md §5.4）：
 *  - 停靠底部，不做悬浮；
 *  - 无当前曲目时视觉隐藏（下移 + 淡出），不占底部空间；
 *  - 有曲目时滑入；因 GlobalPlayer 挂着 hash / 事件 / MediaSession 监听，
 *    只能视觉隐藏，不能 v-if 卸载。
 */
import { ref, computed, onMounted, onUnmounted, watch, defineAsyncComponent } from 'vue'
import { RouterView, useRoute, useRouter } from 'vue-router'
import { shellFor, layoutMode, historySteps } from './router/workspace.js'
import { NButton, NCard, NSpinner } from '@/ui'
import { useAuthDialog } from './composables/useAuthDialog'
import SiteHeader from './layouts/SiteHeader.vue'
import SiteFooter from './layouts/SiteFooter.vue'
import SiteNav from './components/SiteNav.vue'
import GlobalPlayer from './components/GlobalPlayer.vue'
import MobileAppBanner from './components/MobileAppBanner.vue'
import AuthDialog from './components/AuthDialog.vue'
import PwaUpdateBanner from './components/PwaUpdateBanner.vue'
import { isMobileDevice } from './utils/mobile.js'
import { usePlaybackBridge } from './composables/usePlaybackBridge'
import { useAuth } from './composables/useAuth'
import { verifiedUser, loadUserInfo as checkLibraryUser } from './utils/userStore.js'
import { localLibraryIdentityVersion } from './localLibrary/runtime.js'

import { usePreviewConnection } from './composables/usePreviewConnection.js'
const connectionRevision = usePreviewConnection()
const LocalLibraryView = defineAsyncComponent(() => import('./views/LocalLibraryView.vue'))
const route = useRoute()
const { token: libraryAuthToken } = useAuth()
const showLocalLibrary = computed(() => !libraryAuthToken.value && ['favorites', 'playlists'].includes(route.name))

const { openAuthDialog, redirecting } = useAuthDialog()
const accountPage = computed(() => ['account', 'notifications', 'vip'].includes(route.name))
const servicePage = computed(() => [
  'account', 'notifications', 'vip', 'upload', 'tools-lyr', 'lyrics-report', 'lxmusic',
  'about', 'privacy', 'terms', 'download', 'together-launch', 'not-found',
  'forgot-password', 'oauth-native-complete',
].includes(route.name))
const accountTitle = computed(() => ({ account: 'nav.account', notifications: 'nav.messages', vip: 'vip.heading' })[route.name])
const privateLibrary = computed(() => accountPage.value ||
  (route.name === 'lyrics-report' && !!libraryAuthToken.value) ||
  ['favorites', 'playlists', 'create-playlist'].includes(route.name))
const libraryUser = computed(() => libraryAuthToken.value && verifiedUser())
const checkingLibrary = ref(false)
let verification = 0
async function verifyLibrary() {
  const round = ++verification
  checkingLibrary.value = false
  if (!privateLibrary.value || !libraryAuthToken.value || libraryUser.value) return
  checkingLibrary.value = true
  try { await checkLibraryUser() }
  finally { if (round === verification) checkingLibrary.value = false }
}
watch([privateLibrary, libraryAuthToken], verifyLibrary, { immediate: true })

/**
 * 全局挂载播放状态桥：让任意页面都能读到统一的「正在播放」快照
 * （列表高亮、播放条等共用同一数据源），而不再只在播放页才接线。
 */
const { sendPlayerCommand } = usePlaybackBridge()

const router = useRouter()
// 只重建依赖路径或身份的业务页面，不改变播放器的挂载键。
const pageKey = computed(() => {
  const prefix = localLibraryIdentityVersion.value + ':'
  if (['lyrics-report', 'together-launch'].includes(route.name)) return prefix + route.path
  if (privateLibrary.value) return prefix + libraryUser.value?.id
  const reconnect = ['/', '/search', '/ranking', '/latest', '/playlists'].includes(route.path)
    || /^\/(detail|playlist)\//.test(route.path)
  return prefix + (reconnect ? connectionRevision.value : 0)
})
const shell = computed(() => shellFor(route.name))
const isAdminPage = computed(() => shell.value.admin)
const showSiteNavigation = computed(() => shell.value.workspace)
const workspace = ref(null)
const nav = ref(null)
const mode = ref(layoutMode(document.documentElement.clientWidth))
const collapsed = ref(false)
const menuOpen = ref(false)
const expanded = computed(() => mode.value === 'wide' && !collapsed.value)
const steps = ref(historySteps(router.options.history.state))
const removeHistoryHook = router.afterEach(() => {
  steps.value = historySteps(router.options.history.state)
  menuOpen.value = false
})
function toggleNavigation() {
  if (mode.value === 'wide') collapsed.value = !collapsed.value
  else {
    nav.value.open()
    menuOpen.value = true
  }
}

/**
 * 手机端「下载 APP」软引导横幅。
 * 原先手机访问首页/搜索/收藏等会被路由守卫【硬重定向】到 /download，
 * 整站手机端不可用；改为可关闭的横幅后导流仍在但不阻断浏览。
 *
 * UA 在应用生命周期内不会变，因此在 setup 里【取一次】再进 computed ——
 * 把非响应式的 isMobileDevice() 直接写进 computed 会让人误以为它会跟着变。
 */
const isMobileUA = isMobileDevice()
const showAppBanner = computed(
  () => isMobileUA && showSiteNavigation.value
)

/** 深色 chrome：管理后台除外 */
const isChromeDarkShell = computed(() => !isAdminPage.value)

// 让挂载到 body 的共用控件跟随路由主题，不改管理端样式。
watch(isChromeDarkShell, enabled => {
  document.documentElement.toggleAttribute('data-quiet-tide', enabled)
}, { immediate: true })

/**
 * 顶栏是否收起。
 *
 * 下载页与后台都自带布局：下载页是独立落地页，后台有侧栏 + 自己的页头，再把全站顶栏（搜索 /
 * 用户区）压在上面既占高度又和后台导航打架。这里复用下载页的「视觉收起」而不是 v-if 卸载——
 * SiteHeader 挂着搜索防抖、通知流与顶栏高度观测（--app-header-h），卸载会连带把观测目标弄丢。
 */
const isChromeHeaderHidden = computed(
  () => shell.value.hideHeader
)

/** 是否存在当前曲目（决定播放条显隐） */
const hasTrack = ref(false)
const playerVisible = computed(() => hasTrack.value && !shell.value.hidePlayer)

/** 顶栏高度（用于「收起」时精确收拢布局，避免硬编码） */
const headerRef = ref(null)
const headerHeight = ref(0)
let headerResizeObserver = null

// 弹层锁定滚动后 WebKit 会临时释放滚动条宽度，不用这段临时宽度切换布局。
let measureFrame = 0
function scheduleMeasure() {
  if (measureFrame) return
  measureFrame = requestAnimationFrame(() => {
    measureFrame = 0
    measureHeader()
  })
}
function onMenuClosed() {
  menuOpen.value = false
  scheduleMeasure()
}
function measureHeader() {
  if (workspace.value && !menuOpen.value) mode.value = layoutMode(workspace.value.clientWidth)
  const el = headerRef.value?.$el
  if (el) headerHeight.value = el.offsetHeight
}

function refreshTrackPresence() {
  const raw = localStorage.getItem('currentPlayingMusic')
  hasTrack.value = !!raw && raw !== 'null' && raw !== 'undefined'
}

/** GlobalPlayer 的状态广播里带 currentMusic，一旦出现即视为有曲目 */
function onPlayerState(event) {
  const music = event?.detail?.currentMusic
  if (music) {
    hasTrack.value = true
    return
  }
  // 广播里明确带了 currentMusic 却为空 → 曲目已被清空（如「清空播放列表」），
  // 重新读一次存储，让播放条收回
  if (event?.detail && 'currentMusic' in event.detail) refreshTrackPresence()
}

onMounted(() => {
  refreshTrackPresence()
  window.addEventListener('storage', refreshTrackPresence)
  window.addEventListener('forcePlay', refreshTrackPresence)
  window.addEventListener('playerStateChange', onPlayerState)

  // 顶栏高度跟随渲染/尺寸变化，保证收起动效收拢准确
  measureHeader()
  const el = headerRef.value?.$el
  if (el && typeof ResizeObserver !== 'undefined') {
    headerResizeObserver = new ResizeObserver(scheduleMeasure)
    headerResizeObserver.observe(el)
    headerResizeObserver.observe(workspace.value, { box: 'border-box' })
  }
  window.addEventListener('resize', scheduleMeasure)
})

watch(
  () => route.name,
  () => {
    if (shell.value.lyrics) sendPlayerCommand('pause')
  },
  { immediate: true },
)

onUnmounted(() => {
  window.removeEventListener('storage', refreshTrackPresence)
  window.removeEventListener('forcePlay', refreshTrackPresence)
  window.removeEventListener('playerStateChange', onPlayerState)
  document.documentElement.removeAttribute('data-quiet-tide')
  removeHistoryHook()
  cancelAnimationFrame(measureFrame)
  headerResizeObserver?.disconnect()
  headerResizeObserver = null
  window.removeEventListener('resize', scheduleMeasure)
})
</script>

<template>
  <div
    id="app"
    ref="workspace"
    :data-layout="showSiteNavigation ? mode : undefined"
    :data-tide-area="route.name === 'home' ? 'home' : ['ranking','latest','playlists','favorites','playlist-detail','local-library','search'].includes(route.name) ? 'library' : undefined"
    :data-expanded="expanded || undefined"
    :class="{
      'app--home': isChromeDarkShell,
      'app--player-visible': playerVisible,
      'app--workspace': showSiteNavigation,
    }"
    :style="{ '--app-header-h': headerHeight ? headerHeight + 'px' : undefined }"
  >
    <AuthDialog />

    <!-- 新版本 Service Worker 就绪时的刷新提示 -->
    <PwaUpdateBanner />

    <SiteHeader
      ref="headerRef"
      class="app-chrome-header"
      :class="{ 'app-chrome-header--hidden': isChromeHeaderHidden }"
      :inert="isChromeHeaderHidden || null"
      :aria-hidden="isChromeHeaderHidden || undefined"
      :workspace="showSiteNavigation"
      :compact="showSiteNavigation && mode === 'bottom'"
    >
      <template v-if="showSiteNavigation" #navigation>
        <div class="nav-controls">
          <NButton variant="ghost" :icon="mode === 'bottom' ? 'menu' : 'panel-left'"
                   :aria-label="$t('workspace.navigation')" :aria-expanded="expanded || menuOpen"
                   :aria-controls="mode === 'wide' ? 'workspace-nav' : 'workspace-menu'"
                   @click="toggleNavigation" />
          <template v-if="mode !== 'bottom'">
            <NButton variant="ghost" icon="chevron-left" :aria-label="$t('workspace.back')"
                     :disabled="!steps.back" @click="router.back()" />
            <NButton variant="ghost" icon="chevron-right" :aria-label="$t('workspace.forward')"
                     :disabled="!steps.forward" @click="router.forward()" />
          </template>
        </div>
      </template>
    </SiteHeader>

    <div class="app-header-space" aria-hidden="true"></div>

    <SiteNav v-if="showSiteNavigation" ref="nav" :mode="mode" :expanded="expanded"
             :signed-in="!!libraryAuthToken" @closed="onMenuClosed" />

    <MobileAppBanner v-if="showAppBanner" />

    <main :data-page="servicePage ? route.name : undefined" :class="{ 'main--flush': !isAdminPage }">
      <LocalLibraryView v-if="showLocalLibrary" :key="localLibraryIdentityVersion" />
      <section v-else-if="accountPage && !libraryUser" class="account-access">
        <NCard pad="lg">
          <h1>{{ $t(accountTitle) }}</h1>
          <p role="status">
            <NSpinner v-if="checkingLibrary" />
            {{ $t(!libraryAuthToken ? 'common.needLogin' : checkingLibrary ? 'libraryUi.checking' : 'libraryUi.blocked') }}
          </p>
          <NButton v-if="libraryAuthToken" icon="refresh" :loading="checkingLibrary" @click="verifyLibrary">{{ $t('common.retry') }}</NButton>
          <NButton v-else variant="primary" icon="login" :loading="redirecting" @click="openAuthDialog('login')">{{ $t('nav.login') }}</NButton>
          <NButton variant="ghost" to="/">{{ $t('common.backHome') }}</NButton>
        </NCard>
      </section>
      <section v-else-if="privateLibrary && !libraryUser" class="identity-check" role="status">
        <p>{{ $t(checkingLibrary ? 'libraryUi.checking' : 'libraryUi.blocked') }}</p>
        <NButton v-if="libraryAuthToken" :disabled="checkingLibrary" @click="verifyLibrary">{{ $t('common.retry') }}</NButton>
        <NButton v-else to="/playlists">{{ $t('playlists.title') }}</NButton>
      </section>
      <RouterView v-else :key="pageKey" />
    </main>

    <div
      class="app-footer"
      :class="{
        'app-footer--raised': playerVisible,
      }"
    >
      <SiteFooter v-if="!isChromeHeaderHidden" />
    </div>

    <div
      class="app-player"
      :inert="!playerVisible || null"
      :class="{ 'app-player--hidden': !playerVisible }"
    >
      <!-- 不能 v-if 卸载：<audio> 是唯一播放源，卸载即打断播放（含下载页） -->
      <GlobalPlayer :key="localLibraryIdentityVersion" :chrome-dark="isChromeDarkShell" />
    </div>
  </div>
</template>

<style scoped>
#app {
  min-height: 100dvh;
  display: flex;
  flex-direction: column;
}

#app.app--home {
  background: var(--n-bg);
}

main {
  flex: 1;
  padding: 20px;
  position: relative;
}

/* 页面自行控制内边距（非管理端） */
main.main--flush {
  padding: 0;
}

/* 文档滚动保留现有 sticky 和歌词定位。壳统一计算播放条、导航及安全区。 */
.app--workspace {
  --nav-width: calc(4.5rem + var(--n-safe-left));
  --bottom-nav: 0px;
  --dock-height: var(--n-safe-bottom);
}
/* 旧版全局 #app 会清空内边距，必须按实际导航宽度为正文让位。 */
#app.app--workspace {
  padding-inline: var(--nav-width) var(--n-safe-right);
}
.app--workspace[data-expanded] { --nav-width: calc(14rem + var(--n-safe-left)); }
.app--workspace[data-layout="bottom"] {
  --nav-width: var(--n-safe-left);
  --bottom-nav: calc(3.5rem + var(--n-safe-bottom));
  --dock-height: var(--bottom-nav);
  --n-player-height: 4rem; /* 依实际宽度处理恰好跨过断点的滚动条 */
  --n-header-height: 3.5rem;
  --n-content-gutter: 1rem;
}
.app--workspace.app--player-visible {
  --dock-height: calc(var(--n-player-height) + max(var(--bottom-nav), var(--n-safe-bottom)));
}
.app--workspace main {
  min-width: 0;
  width: min(100%, 100rem);
  margin-inline: auto;
}
.app--workspace .app-footer { padding-bottom: var(--dock-height); }
.app--workspace .app-player :deep(.global-player) {
  bottom: var(--bottom-nav);
  height: calc(var(--n-player-height) + var(--n-safe-bottom));
}
.app--workspace[data-layout="bottom"] .app-player :deep(.global-player) {
  padding-bottom: 0;
  height: var(--n-player-height);
}
.app--workspace :deep(.pwa-up) { bottom: calc(var(--dock-height) + var(--n-space-3)); }
.nav-controls { display: flex; }
.nav-controls button { min-width: 44px; min-height: 44px; }

/* 固定在视口顶部，滚动和回弹时不跟随正文移动。 */
#app > .app-chrome-header {
  position: fixed;
  inset: 0 0 auto;
}

.app-chrome-header {
  transition:
    transform var(--n-duration) var(--n-ease),
    opacity var(--n-duration) var(--n-ease);
}

.app-chrome-header--hidden {
  transform: translateY(-100%);
  opacity: 0;
  pointer-events: none;
}

/* 用顶栏实测高度为导航和正文留位，首次测量前不从 0 播放展开动画。 */
.app-header-space {
  flex: none;
  height: var(--app-header-h, auto);
}

.app-chrome-header--hidden + .app-header-space {
  height: 0;
}

/* ===== 页脚：为播放条预留空间，随播放条显隐收放 ===== */
.app-footer--raised {
  /* 播放条高度 + 手机底部安全区（手势条），避免最后一行被遮住 */
  padding-bottom: calc(var(--n-player-height) + var(--n-safe-bottom));
}

/* ===== 播放条：停靠底部，空闲时下移淡出 ===== */
.app-player :deep(.global-player) {
  transition:
    transform var(--n-duration) var(--n-ease),
    opacity var(--n-duration) var(--n-ease);
}

.app-player--hidden :deep(.global-player) {
  transform: translateY(100%);
  opacity: 0;
  pointer-events: none;
}

@media (prefers-reduced-motion: reduce) {
  .app-footer,
  .app-chrome-header,
  .app-header-space,
  .app-player :deep(.global-player) {
    transition: none;
  }
}
</style>

<style scoped>
.identity-check { padding: var(--n-space-6); text-align: center; color: var(--n-text-muted); }

@media (max-width: 900px) {
  .app--workspace.app--player-visible { --n-player-height: max(96px, 6rem); }
}
</style>
