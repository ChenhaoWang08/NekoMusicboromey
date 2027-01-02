<script setup>
/**
 * SiteHeader —— 全站顶栏（由旧 SearchHeader 改造）
 * ------------------------------------------------------------
 * 组成：Logo + 搜索（联想下拉）+ 用户区。
 * 设计：黑偏青 + 圆角矩形；不使用高亮条。
 * 行为契约（保持与旧实现一致，勿随意改动）：
 *  - localStorage：userToken（用户资料只在内存中，不落盘）
 *  - window 事件：storage、USER_VIP_SYNC_EVENT
 *  - 选中搜索结果：直接播放（经 usePlaybackBridge），不再自动跳播放页
 *  - 回车：跳 /search?q=...（查询词走查询串，避免 / 被编码成 %2F 被 Jetty 400）
 */
import { ref, computed, watch, onMounted, onUnmounted } from 'vue'
import { openAuthDialog } from '@/composables/useAuthDialog'
import { nextSuggestion } from '@/utils/searchDisplay.js'
import { useRouter } from 'vue-router'
import { fallbackCover } from '@/utils/coverFallback.js'
import SearchText from '@/components/SearchText.vue'
import { useSearchSuggestions } from '@/composables/useSearchSuggestions.js'
import NIcon from '@/icons/NIcon.vue'
import { NInput, NButton, NSkeleton, NModal } from '@/ui'
import { readAuthSessionHint, markSigningOut } from '@/utils/sessionGuard.js'
import { locale, t } from '@/i18n'
import { beginLocalLibraryLogout, finishLocalLibraryLogout, refreshLocalLibraryIdentity, localLibraryIdentityVersion, localLibraryState } from '@/localLibrary/runtime.js'
import LocaleSwitcher from '@/components/LocaleSwitcher.vue'
import { playTrack, playTracks, isCurrentMusic } from '@/composables/usePlaybackBridge'
import { logoutUserGlobally } from '@/api/session.js'
import NowPlayingTag from '@/components/NowPlayingTag.vue'
import { syncUserVipFromPlaylistsApi, USER_VIP_SYNC_EVENT } from '@/utils/userVip.js'
import { avatarUrl, useAvatarVersion } from '@/utils/userAvatar.js'
import { getUser, clearUser, loadUserInfo } from '@/utils/userStore.js'
import { musicCoverUrl } from '@/utils/coverImage'
import {
  NOTIFICATION_SYNC_EVENT,
  reconnectNotificationStream,
  subscribeNotifications,
  syncNotificationStream,
} from '@/api/notifications.js'

defineProps({ workspace: Boolean, compact: Boolean })
const router = useRouter()
const showLocalLogout = ref(false)
const logoutLabel = (zh, en) => String(locale.value).toLowerCase().startsWith('en') ? en : zh

const searchQuery = ref('')
const searchRoot = ref(null)
const searchPanel = ref(null)
const { suggestionState, suggestions, displayedQuery, beginRefresh, cancelSuggestions, onSearchInput } =
  useSearchSuggestions(() => localStorage.getItem('userToken'))

watch(localLibraryIdentityVersion, () => {
  cancelSuggestions()
  searchQuery.value = ''
}, { flush: 'sync' })

const activeIndex = ref(-1)
watch([suggestionState, suggestions], () => { activeIndex.value = -1 }, { flush: 'sync' })
watch(() => router.currentRoute.value.fullPath, () => {
  cancelSuggestions()
  const route = router.currentRoute.value
  if (route.name === 'search') {
    const q = route.query.q
    searchQuery.value = (Array.isArray(q) ? q[0] : q) || ''
  }
}, { immediate: true })

function moveSuggestion(event, step) {
  if (event.isComposing || event.keyCode === 229 || suggestionState.value !== 'done') return
  event.preventDefault()
  activeIndex.value = nextSuggestion(suggestions.value, activeIndex.value, step)
  searchPanel.value?.querySelectorAll('.search-panel__item')[activeIndex.value]?.scrollIntoView({ block: 'nearest' })
}

watch(suggestions, () => {
  if (searchPanel.value) searchPanel.value.scrollTop = 0
}, { flush: 'post' })

function onCompositionEnd(event) {
  // 选字取消时 v-model 可能没有变化，仍需退出等待状态。
  if (suggestionState.value === 'loading') onSearchInput(event.target.value)
}

function onSearchEscape(event) {
  if (!event.isComposing && event.keyCode !== 229) cancelSuggestions()
}

const isLoggedIn = ref(false)
const user = ref(null)
const nickname = ref('')

function initializeUserState() {
  const token = localStorage.getItem('userToken')
  isLoggedIn.value = !!token
  if (showLocalLogout.value && !sameLogoutSession()) showLocalLogout.value = false

  // 用户资料只放在内存里（不落盘），由 main.js 启动时用 /api/user/info 拉取
  const cached = getUser()
  user.value = cached
  nickname.value = cached?.nickname || ''
}

function handleStorageChange(event) {
  if (!event.key || event.key === 'userToken') {
    cancelSuggestions()
    // 登录 / 登出 / 换账号：资料只在内存里，Token 变了就重新拉一次
    initializeUserState()
    loadUserInfo()
    // 连接跟着身份走：登出即断开，换账号重连（未登录时下面的回调不会触发）
    syncNotificationStream()
    if (!isLoggedIn.value) unreadCount.value = 0
    return
  }
  if (event.key === 'user') initializeUserState()
}

// ── 站内消息红点 ──────────────────────────────────────────────
// 未读数全部来自 SSE：连上的 `ready` 帧给一次准确值，之后每来一条新消息自增；
// 消息中心标记已读时广播事件，这里直接采用。没有任何轮询请求。
const unreadCount = ref(0)
let notificationSubscription = null

function applyUnread(count) {
  const value = Number(count)
  if (Number.isFinite(value) && value >= 0) unreadCount.value = value
}

function handleNotificationReady(data) {
  applyUnread(data.unread)
}

function handleNotificationMessage(item) {
  if (!item.read) unreadCount.value += 1
}

function handleNotificationSync(event) {
  applyUnread(event?.detail?.unread)
}

function handleVisibilityChange() {
  // 切回前台时重建连接，顺便用新的 `ready` 帧校准红点，避免长时间挂后台后计数漂移
  if (!document.hidden) {
    reconnectNotificationStream()
    // 用户可能在 NekoAuth 页面改了昵称；回到站内时从 Auth 拉取最新展示资料。
    loadUserInfo({ force: true })
  }
}

const avatarVersion = useAvatarVersion()

const userAvatar = computed(() => {
  const userId = user.value ? user.value.id : 'default'
  return avatarUrl(userId, avatarVersion.value)
})

const getCoverUrl = (music) => musicCoverUrl(music)

function handleAvatarError(event) {
  event.target.src =
    'data:image/svg+xml;utf8,<svg xmlns="http://www.w3.org/2000/svg" width="40" height="40" viewBox="0 0 40 40"><rect width="40" height="40" fill="%235fd0e0"/><text x="20" y="25" font-family="Arial" font-size="16" fill="%2304191d" text-anchor="middle">N</text></svg>'
}

function handleImageError(event) {
  fallbackCover(event.target)
}

function performSearch(event) {
  // 选字时松开 Enter 可能已结束合成，在按下时识别输入法（部分浏览器只标记 229）。
  if (event.isComposing || event.keyCode === 229 || event.repeat || !searchQuery.value.trim()) return
  if (activeIndex.value >= 0) return selectResult(suggestions.value[activeIndex.value])
  showAllResults()
}

function showAllResults() {
  const query = searchQuery.value.trim()
  if (!query) return
  cancelSuggestions()
  // 查询串形式：查询词里的 / 编码成 %2F 在 path 里会被 Jetty 拒绝
  router.push({ name: 'search', query: { q: query } })
}

function selectResult(result) {
  // 只播放，不自动打开播放页：选中搜索结果的预期是「听这首」，
  // 而不是被强制切走当前页面。需要看详情时点播放条封面即可。
  // 把下拉里的整份结果作为播放队列，从被点的位置开始，
  // 这样「下一首 / 上一首」能在这批搜索结果里正常切换。
  if (suggestionState.value !== 'done' || result.playable === false) return
  const list = suggestions.value.filter(row => row.playable !== false)
  const index = list.findIndex((item) => String(item?.id) === String(result?.id))
  if (list.length) playTracks(list, index >= 0 ? index : 0)
  else playTrack(result)
  cancelSuggestions()
}

function goHome() {
  cancelSuggestions()
  searchQuery.value = ''
  router.push('/')
}

function goToLogin() {
  openAuthDialog('login')
}

// 确认只对打开弹窗时的身份有效。焦点恢复不重新签发或触发退出。
const logoutTrigger = ref(null)
const logoutCancel = ref(null)
let logoutOwner = null
let logoutHint = ''
function sameLogoutSession() {
  return !!logoutOwner && logoutOwner === localStorage.getItem('userToken') &&
    logoutHint === readAuthSessionHint()
}
function requestLogout() {
  initializeUserState()
  if (!isLoggedIn.value || showLocalLogout.value) return
  logoutOwner = localStorage.getItem('userToken')
  logoutHint = readAuthSessionHint()
  showLocalLogout.value = true
}
function confirmLogout(keepLocal) {
  if (!showLocalLogout.value) return
  if (!sameLogoutSession()) {
    showLocalLogout.value = false
    initializeUserState()
    return
  }
  return logout(keepLocal)
}
watch(showLocalLogout, open => {
  if (!open) {
    logoutOwner = null
    logoutHint = ''
  }
  const target = open ? logoutCancel : logoutTrigger
  target.value?.$el?.focus?.({ preventScroll: true })
}, { flush: 'post' })

async function logout(keepLocal = false) {
  showLocalLogout.value = false
  const previousToken = localStorage.getItem('userToken')
  const localTicket = beginLocalLibraryLogout(keepLocal)
  markSigningOut()
  localStorage.removeItem('userToken')
  localStorage.removeItem('userIdToken')
  clearUser()
  if (previousToken) {
    window.dispatchEvent(
      new StorageEvent('storage', { key: 'userToken', oldValue: previousToken, newValue: null })
    )
  }
  // 先阻止旧会话自动兑换，再等待服务端撤销和本机库操作的独立结果。
  const [revoked, localOK] = await Promise.all([logoutUserGlobally(previousToken), finishLocalLibraryLogout(localTicket)])
  refreshLocalLibraryIdentity()
  if (localTicket && !localOK) window.alert(logoutLabel('本机登录已清除，但本机库操作未能确认完成。个人数据默认隐藏；如需彻底清除请清理站点数据。', 'Local session cleared, but the device-library operation could not be confirmed. Personal data stays hidden; clear site data if needed.'))
  if (!revoked) window.alert(t('nav.logoutUnconfirmed'))
  if (!localStorage.getItem('userToken')) router.push('/')
}

function handleClickOutside(event) {
  if (searchRoot.value && !searchRoot.value.contains(event.target)) {
    cancelSuggestions()
  }
}

onMounted(async () => {
  initializeUserState()
  window.addEventListener('storage', handleStorageChange)
  window.addEventListener('focus', initializeUserState)
  window.addEventListener('pageshow', initializeUserState)
  window.addEventListener(USER_VIP_SYNC_EVENT, initializeUserState)
  document.addEventListener('click', handleClickOutside)
  document.addEventListener('focusin', handleClickOutside)
  // 刷新页面时 Token 仍在 localStorage，但用户资料只存在内存；必须先补拉，
  // 否则顶栏会短暂或长期显示为“已登录但没有头像、昵称”。
  await loadUserInfo()
  initializeUserState()
  await syncUserVipFromPlaylistsApi()
  initializeUserState()
  notificationSubscription = subscribeNotifications({
    onReady: handleNotificationReady,
    onMessage: handleNotificationMessage,
  })
  window.addEventListener(NOTIFICATION_SYNC_EVENT, handleNotificationSync)
  document.addEventListener('visibilitychange', handleVisibilityChange)
})

onUnmounted(() => {
  cancelSuggestions()
  window.removeEventListener('storage', handleStorageChange)
  window.removeEventListener('focus', initializeUserState)
  window.removeEventListener('pageshow', initializeUserState)
  window.removeEventListener(USER_VIP_SYNC_EVENT, initializeUserState)
  window.removeEventListener(NOTIFICATION_SYNC_EVENT, handleNotificationSync)
  document.removeEventListener('visibilitychange', handleVisibilityChange)
  document.removeEventListener('click', handleClickOutside)
  document.removeEventListener('focusin', handleClickOutside)
  if (notificationSubscription) notificationSubscription.close()
})
</script>

<template>
  <header class="site-header" :class="{ workspace, compact }">
    <div class="site-header__inner">
      <!-- Logo -->
      <a class="site-header__logo" :aria-label="$t('common.appName')" href="/" @click.prevent="goHome">
        <img src="/logo.svg" alt="" width="34" height="37" />
        <span>{{ $t('common.appName') }}</span>
      </a>

      <slot name="navigation" />

      <!-- 搜索 -->
      <div ref="searchRoot" class="site-header__search">
        <NInput
          v-model="searchQuery"
          icon="search"
          :placeholder="$t('nav.searchPlaceholder')"
          clearable
          role="combobox"
          enterkeyhint="search"
          autocomplete="off"
          aria-autocomplete="list"
          :aria-label="$t('nav.searchPlaceholder')"
          :aria-expanded="suggestionState !== 'idle'"
          :aria-controls="suggestionState !== 'idle' ? 'search-options' : undefined"
          :aria-activedescendant="activeIndex >= 0 ? 'suggestion-' + activeIndex : undefined"
          @keydown.down="moveSuggestion($event, 1)"
          @keydown.up="moveSuggestion($event, -1)"
          @update:model-value="onSearchInput"
          @compositionstart="beginRefresh"
          @compositionend="onCompositionEnd"
          @keydown.enter="performSearch"
          @keydown.esc="onSearchEscape"
        />

        <div v-if="suggestionState !== 'idle'" ref="searchPanel" class="search-panel"
          :aria-busy="suggestionState === 'loading'" @keydown.esc="onSearchEscape">
          <div v-if="suggestionState !== 'done'" class="search-feedback"
            :class="{ 'search-feedback--refresh': suggestions.length && suggestionState === 'loading' }"
            role="status">
            <span v-if="suggestionState === 'loading'">{{ $t('common.loading') }}</span>
            <span v-else-if="suggestionState === 'empty'">{{ $t('search.noTracks') }}</span>
            <template v-else>
              {{ $t('search.failed') }}
              <NButton size="sm" @click="onSearchInput(searchQuery)">{{ $t('search.retry') }}</NButton>
            </template>
          </div>
          <NButton v-if="searchQuery.trim()" class="search-all" variant="secondary" @click="showAllResults">
            <NIcon name="search" :size="16" />
            <span>{{ $t('search.title') }} · {{ searchQuery.trim() }}</span>
          </NButton>
          <div id="search-options" role="listbox" :aria-label="$t('search.tabTracks')">
            <button
              v-for="(result, index) in suggestions"
              :id="'suggestion-' + index"
              role="option"
              tabindex="-1"
              :aria-selected="activeIndex === index"
              :disabled="suggestionState !== 'done' || result.playable === false"
              :key="result.id"
              type="button"
              class="search-panel__item"
              @click="selectResult(result)"
            >
              <img
                :src="getCoverUrl(result)"
                :alt="result.title"
                class="search-panel__cover"
                loading="lazy"
                @error="handleImageError"
              />
              <span class="search-panel__info">
                <span class="search-panel__title">
                  <SearchText class="search-panel__title-text" :text="result.title" :query="displayedQuery" :initials="result.matchKind === 'initials'" />
                  <small v-if="result.versionCount > 1">×{{ result.versionCount }}</small>
                  <NowPlayingTag v-if="isCurrentMusic(result.id)" />
                  <NIcon v-if="result.lrc" name="file-text" :size="13" class="search-panel__lyric" />
                </span>
                <small v-if="result.playable === false">{{ $t('player.notPlayable') }}</small>
                <small v-if="result.matchKind" class="match-kind">{{ $t('search.reason.' + result.matchKind) }}</small>
                <span class="search-panel__artist">{{ $t('nav.searchArtist', { artist: result.artist }) }}</span>
                <span class="search-panel__album">{{ $t('nav.searchAlbum', { album: result.album || $t('common.unknownAlbum') }) }}</span>
              </span>
            </button>
          </div>
        </div>
      </div>

      <!-- 用户区 -->
      <div class="site-header__auth">
        <LocaleSwitcher />
        <NButton
          class="site-header__download"
          variant="secondary"
          size="sm"
          icon="download"
          to="/download"
          :title="$t('nav.downloadClient')"
        >
          {{ $t('nav.downloadClient') }}
        </NButton>
        <template v-if="isLoggedIn && user">
          <RouterLink to="/account" class="site-header__user" :title="$t('nav.account')">
            <img :src="userAvatar" :alt="$t('nav.avatarAlt')" class="site-header__avatar" @error="handleAvatarError" />
            <span class="site-header__nickname">{{ nickname }}</span>
          </RouterLink>

          <RouterLink
            to="/vip"
            class="site-header__vip"
            :class="{ 'site-header__vip--active': user?.isVip }"
            :title="user?.isVip ? $t('nav.vipActive') : $t('nav.vipInactive')"
          >
            VIP
          </RouterLink>

          <RouterLink
            to="/notifications"
            class="site-header__notice"
            :title="unreadCount > 0 ? $t('nav.messagesUnread', { count: unreadCount }) : $t('nav.messages')"
          >
            <NIcon name="bell" :size="18" />
            <span v-if="unreadCount > 0" class="site-header__notice-badge">
              {{ unreadCount > 99 ? '99+' : unreadCount }}
            </span>
          </RouterLink>

          <NButton size="sm" variant="ghost" icon="list-music" to="/playlists" :title="$t('nav.myPlaylists')" />
          <NButton size="sm" variant="ghost" icon="heart" to="/favorites" :title="$t('nav.myFavorites')" />
        </template>

        <span v-else-if="isLoggedIn" class="site-header__user-skeleton" aria-hidden="true">
          <span class="site-header__user-skeleton-chip">
            <NSkeleton width="28" height="28" radius="var(--n-radius-xs)" />
            <NSkeleton width="72" height="10" radius="var(--n-radius-pill)" />
          </span>
          <NSkeleton width="34" height="24" radius="6" />
          <NSkeleton width="34" height="34" radius="8" />
          <NSkeleton width="34" height="34" radius="8" />
          <NSkeleton width="34" height="34" radius="8" />
          <NSkeleton width="76" height="34" radius="8" />
        </span>

        <!-- 资料接口暂不可用时仍须允许用户主动退出。 -->
        <NButton v-if="isLoggedIn" ref="logoutTrigger" aria-haspopup="dialog" size="sm" variant="danger" icon="logout" :aria-label="$t('nav.logout')" @click="requestLogout">{{ $t('nav.logout') }}</NButton>
        <NButton v-else variant="primary" icon="login" :aria-label="$t('nav.login')" @click="goToLogin">{{ $t('nav.login') }}</NButton>
      </div>
    </div>
    <NModal v-model="showLocalLogout" :title="logoutLabel('退出账号', 'Sign out')" size="sm">
      <p>{{ logoutLabel('保留本机库后，同一浏览器配置的其他操作者也可能看到它；公共设备请选择安全退出。仅保留已完成的同步副本。', 'Anyone using this browser profile may see a retained copy. Use secure sign-out on shared devices. Only completed snapshots are retained.') }}</p>
      <p v-if="localLibraryState.busy || localLibraryState.error">{{ logoutLabel('本机同步可能尚未完成，保留内容可能不是最新。', 'Local sync may be incomplete; the retained copy may be stale.') }}</p>
      <template #footer>
        <NButton ref="logoutCancel" variant="ghost" @click="showLocalLogout = false">{{ $t('common.cancel') }}</NButton>
        <NButton variant="secondary" @click="confirmLogout(true)">{{ logoutLabel('退出并保留', 'Sign out and retain') }}</NButton>
        <NButton variant="danger" @click="confirmLogout(false)">{{ logoutLabel('安全退出并清除', 'Secure sign-out and clear') }}</NButton>
      </template>
    </NModal>
  </header>
</template>

<style scoped>
.site-header {
  position: sticky;
  top: 0;
  z-index: var(--n-z-header);
  /* 刘海屏：内容不下沉到状态栏下面 */
  padding-top: var(--n-safe-top);
  border-bottom: 1px solid var(--n-line-subtle);
  background: var(--n-bg-elevated);
}

.site-header__inner {
  width: min(1500px, calc(100% - 2 * var(--n-content-gutter)));
  margin: 0 auto;
  min-height: var(--n-header-height);
  display: grid;
  grid-template-columns: minmax(190px, auto) minmax(220px, 1fr) auto;
  align-items: center;
  gap: var(--n-space-6);
  padding: var(--n-space-2) 0;
}

/* ===== Logo ===== */
.site-header__logo {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  font-size: 1.1875rem;
  font-weight: var(--n-weight-bold);
  color: var(--n-text);
  white-space: nowrap;
}

.site-header__logo img {
  display: block;
  flex: none;
  width: 34px;
  height: 37px;
  object-fit: contain;
}
@media (hover: hover) {
  .site-header__logo:hover {
    color: var(--n-accent-strong);
  }
}

/* ===== 站内消息红点 ===== */
.site-header__notice {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: var(--n-radius-sm);
  color: var(--n-text-muted);
}
@media (hover: hover) {
  .site-header__notice:hover {
    color: var(--n-text);
    background: var(--n-surface-hover);
  }
}
.site-header__notice-badge {
  position: absolute;
  top: 2px;
  right: 0;
  min-width: 16px;
  height: 16px;
  padding: 0 4px;
  border-radius: var(--n-radius-pill);
  background: var(--n-danger);
  color: var(--n-text-inverse);
  font-size: 0.6875rem;
  font-weight: var(--n-weight-bold);
  line-height: 16px;
  text-align: center;
}

/* ===== 搜索 ===== */
.site-header__search {
  position: relative;
  min-width: 0;
  max-width: 560px;
  width: 100%;
  justify-self: center;
}

.search-feedback { padding: var(--n-space-3); color: var(--n-text-muted); }
.search-feedback--refresh {
  position: sticky;
  top: 0;
  height: 0;
  padding: 0;
  text-align: right;
  pointer-events: none;
  z-index: 1;
}
.search-feedback--refresh span {
  padding: var(--n-space-1) var(--n-space-2);
  background: var(--n-surface-strong);
  border-radius: var(--n-radius-sm);
  font-size: var(--n-text-xs);
}
.match-kind { color: var(--n-accent-strong); font-size: var(--n-text-xs); }
.search-all { width: 100%; margin-bottom: var(--n-space-1); }
.search-all :deep(.n-btn__label) { min-width: 0; overflow: hidden; }
.search-all span { display: block; overflow: hidden; white-space: nowrap; text-overflow: ellipsis; }
.search-panel__item:disabled { cursor: not-allowed; }
.search-panel[aria-busy="false"] .search-panel__item:disabled { opacity: 0.6; }

.search-panel__item[aria-selected="true"] {
  background: var(--n-accent-soft);
  outline: var(--n-focus-ring);
  outline-offset: -2px;
}

.search-panel {
  position: absolute;
  top: calc(100% + 8px);
  left: 0;
  right: 0;
  z-index: var(--n-z-overlay);
  max-height: min(340px, 55dvh);
  overflow-y: auto;
  padding: var(--n-space-1);
  border: 1px solid var(--n-line);
  border-radius: var(--n-radius);
  background: var(--n-bg-elevated);
  overscroll-behavior: contain;
  box-shadow: var(--n-shadow-lg);
}

.search-panel__item {
  display: flex;
  align-items: center;
  gap: var(--n-space-3);
  width: 100%;
  padding: var(--n-space-2);
  border-radius: var(--n-radius-sm);
  text-align: left;
  transition: background var(--n-duration-fast) var(--n-ease);
}

@media (hover: hover) {
  .search-panel__item:hover {
    background: var(--n-surface-hover);
  }
}

.search-panel__cover {
  width: 42px;
  height: 42px;
  border-radius: var(--n-radius-xs);
  object-fit: cover;
  flex: none;
  border: 1px solid var(--n-line-subtle);
}

.search-panel__info {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  flex: 1;
}

.search-panel__title {
  display: flex;
  align-items: center;
  gap: var(--n-space-1);
  min-width: 0;
  color: var(--n-text);
  font-size: var(--n-text-base);
  font-weight: var(--n-weight-semibold);
}

.search-panel__title-text,
.search-panel__artist,
.search-panel__album {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.search-panel__lyric {
  flex: none;
  color: var(--n-accent);
}

.search-panel__artist {
  color: var(--n-accent-strong);
  font-size: var(--n-text-sm);
}

.search-panel__album {
  color: var(--n-text-faint);
  font-size: var(--n-text-xs);
}

/* ===== 用户区 ===== */
.site-header__auth {
  display: flex;
  align-items: center;
  gap: var(--n-space-2);
  justify-content: flex-end;
}

.site-header__user {
  display: flex;
  align-items: center;
  gap: var(--n-space-2);
  min-width: 0;
  padding: 4px 10px 4px 4px;
  border: 1px solid var(--n-line);
  border-radius: var(--n-radius-control);
  background: var(--n-surface-soft);
  transition: border-color var(--n-duration-fast) var(--n-ease), background var(--n-duration-fast) var(--n-ease);
}

.site-header__user-skeleton {
  display: flex;
  align-items: center;
  gap: var(--n-space-2);
  height: 36px;
}

.site-header__user-skeleton-chip {
  display: flex;
  align-items: center;
  gap: var(--n-space-2);
  height: 36px;
  padding: 4px 10px 4px 4px;
  border: 1px solid var(--n-line);
  border-radius: var(--n-radius-control);
  background: var(--n-surface-soft);
}
@media (hover: hover) {
  .site-header__user:hover {
    border-color: var(--n-line-strong);
    background: var(--n-surface-hover);
  }
}

.site-header__avatar {
  width: 28px;
  height: 28px;
  border-radius: var(--n-radius-xs);
  object-fit: cover;
  flex: none;
}

.site-header__nickname {
  max-width: 110px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  color: var(--n-text-muted);
  font-size: var(--n-text-sm);
  font-weight: var(--n-weight-medium);
}

.site-header__vip {
  flex: none;
  padding: 5px 10px;
  border-radius: var(--n-radius-xs);
  font-size: 0.66rem;
  font-weight: var(--n-weight-bold);
  letter-spacing: 0.1em;
  color: var(--n-text-muted);
  background: var(--n-surface-soft);
  border: 1px solid var(--n-line);
}

.site-header__vip--active {
  color: var(--n-text-inverse);
  background: linear-gradient(135deg, var(--n-accent-strong), var(--n-accent));
  border-color: transparent;
}

/* ===== 响应式 =====
   断点约定见 design/tokens.css：560 手机竖屏 / 900 平板 / 1200 桌面 */
@media (max-width: 900px) {
  .site-header__inner {
    /* 两行：上行「Logo + 用户区」，下行整宽搜索框。
       三行堆叠会吃掉手机上宝贵的首屏高度。 */
    grid-template-columns: minmax(0, 1fr) auto;
    grid-template-areas:
      'logo auth'
      'search search';
    gap: var(--n-space-2) var(--n-space-3);
    padding: var(--n-space-2) 0 var(--n-space-3);
  }

  .site-header__logo {
    grid-area: logo;
  }

  .site-header__search {
    grid-area: search;
  }

  .site-header__auth {
    grid-area: auth;
    gap: var(--n-space-1);
  }
}

@media (max-width: 560px) {
  .site-header__logo {
    font-size: 1rem;
  }

  /* 下载入口在窄屏只留图标，给用户区腾地方 */
  .site-header__download :deep(.n-btn__label) {
    display: none;
  }

  /* 用户名与 VIP 入口收进个人中心：一行放不下 5 个元素，
     且这两项在 /account 里都能看到 */
  .site-header__nickname,
  .site-header__vip {
    display: none;
  }

  /* 触摸目标抬到 32px（视觉仍是 28px 的圆角方块观感） */
  .site-header__user {
    padding: 2px;
  }

  /* 独立回跳页没有工作区的紧凑布局，优先给退出操作保留可点击空间。 */
  .site-header:not(.workspace) .site-header__user-skeleton,
  .site-header:not(.workspace) .site-header__logo span,
  .site-header:not(.workspace) .site-header__auth :deep(.n-btn--ghost) {
    display: none;
  }
  .site-header:not(.workspace) .site-header__auth :deep(.n-btn--danger) {
    min-height: 44px;
    min-width: 44px;
  }
}

/* 只调整工作区顶栏；独立流程沿用原布局。 */
.workspace .site-header__inner {
  width: min(100rem, 100% - 2 * var(--n-content-gutter) - var(--n-safe-left) - var(--n-safe-right));
  grid-template-columns: auto auto minmax(0, 1fr) auto;
  grid-template-areas: none;
  gap: var(--n-space-4);
  padding: 0;
  min-height: calc(var(--n-header-height) - 1px);
}
.workspace .site-header__logo,
.workspace .site-header__auth,
.workspace .site-header__search { grid-area: auto; }
.workspace .site-header__logo { min-width: 44px; min-height: 44px; }
.workspace .site-header__auth :deep(.n-btn),
.workspace .site-header__auth :deep(.locale-switcher__trigger),
.workspace .site-header__auth > a {
  min-height: 44px;
  min-width: 44px;
  justify-content: center;
}
.workspace .site-header__auth :deep(.n-btn--ghost) { display: none; }
@media (max-width: 1200px) {
  .workspace .site-header__logo span,
  .workspace .site-header__nickname,
  .workspace .site-header__auth .site-header__download,
  .workspace .site-header__vip { display: none; }
  .workspace .site-header__inner { gap: .25rem; }
  .workspace .site-header__user-skeleton { max-width: 44px; overflow: hidden; }
}
.workspace.compact .site-header__inner {
  grid-template-columns: 44px 44px minmax(0, 1fr) auto;
  gap: 0;
}
.workspace .site-header__search :deep(input) { font-size: 1rem; }
.workspace.compact .site-header__auth { gap: 0; }
.workspace.compact .site-header__auth .site-header__notice,
.workspace.compact .site-header__auth .site-header__user,
.workspace.compact .site-header__auth .site-header__user-skeleton,
.workspace.compact .site-header__auth :deep(.n-btn__label) { display: none; }
.workspace.compact .site-header__auth :deep(.n-btn) { width: 44px; padding-inline: 0; }
.workspace:not(.compact) .site-header__search { min-width: min(360px, 100%); }
.workspace.compact .site-header__search { max-width: none; }
.workspace.compact .search-panel__item { gap: var(--n-space-1); padding-inline: var(--n-space-1); }
@media (max-width: 440px) {
  .workspace.compact .search-panel__cover { display: none; }
  .workspace.compact .search-panel__title { flex-wrap: wrap; }
  .workspace.compact .search-feedback { overflow-wrap: anywhere; padding-inline: var(--n-space-1); }
}

@media (max-width: 900px) {
  .workspace .site-header__search :deep(input) { min-height: 44px; }
}
</style>
