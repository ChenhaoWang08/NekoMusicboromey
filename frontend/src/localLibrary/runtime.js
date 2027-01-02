/** Vue adapter for the LFML core. Does not replace NekoAuth or the existing cloud API. */
import { shallowRef } from 'vue'
import API_CONFIG from '@/config/apiConfig.js'
import { getUser } from '@/utils/userStore.js'
import { LocalLibraryStore, emptySnapshot } from './store.js'
import { createLibraryApi } from './api.js'
import { LocalProfileController } from './controller.js'

export const localLibraryState = shallowRef({ mode: 'pending', data: emptySnapshot(), busy: false, error: '', version: 0 })
export const localLibraryIdentityVersion = shallowRef(0)
export const remoteFavoritesVersion = shallowRef(0)
export const remotePlaylistsVersion = shallowRef(0)
let runtime = null
let previousAuthToken
let playbackScope = null
const PLAYBACK_SCOPE_KEY = 'neko.lfml.playbackScope.v1'
const token = () => localStorage.getItem('userToken')
const authHint = () => document.cookie.split(';').some(s => s.trim().startsWith('nekoauth_session_hint=') && s.trim().split('=').slice(1).join('='))
const safeToken = () => { try { return token() } catch { return null } }
function baseUrl() { return new URL(API_CONFIG.BASE_URL || window.location.origin, window.location.href).href.replace(/\/+$/, '') }
export function getLocalLibrary() { return runtime }
export function initLocalLibrary() {
  if (runtime) return runtime
  try {
    const base = baseUrl()
    runtime = new LocalProfileController({ serverKey: base, api: createLibraryApi(base), store: new LocalLibraryStore(),
      storage: localStorage, getToken: safeToken, hasAuthHint: authHint,
      onRemoteSync: section => {
        if (section === 'favorites') remoteFavoritesVersion.value++
        if (section === 'playlists') remotePlaylistsVersion.value++
      },
      onChange: state => { localLibraryState.value = state; observePlaybackScope(state) } })
    previousAuthToken = safeToken()
    // Bootstrap has already attempted the real authenticated user-info call. A missing
    // or different verified identity must not rehydrate a previous account's shared queue.
    const id = previousAuthToken ? getUser()?.id : null
    const initialScope = previousAuthToken ? (id ? String(id) : null) : 'guest'
    assignPlaybackScope(initialScope, false)
    window.addEventListener('storage', event => {
      if (!event.key || event.key === 'userToken') handleIdentityEvent()
      else if (event.key === runtime.pointerKey) void runtime.refreshIdentity()
      else if (event.key === runtime.revisionKey('downloads')) {
        if (runtime.capture()) void runtime.refreshDownloads()
        else if (runtime.state.mode === 'guest') void runtime.refreshIdentity()
      }
      else if (event.key === runtime.revisionKey('favorites') || event.key === runtime.revisionKey('playlists')) {
        const section = event.key.endsWith(':favorites') ? 'favorites' : 'playlists'
        if (runtime.capture()) void runtime.sync(section)
      }
    })
    window.addEventListener('neko-user-info-changed', handleIdentityEvent)
    // 后退缓存恢复时可能错过其他标签的退出或换号通知。
    window.addEventListener('pageshow', event => {
      if (event.persisted) {
        handleIdentityEvent()
        if (runtime.capture()) void runtime.refreshIfStale()
      }
    })
    window.addEventListener('online', () => { void runtime.refreshIfStale() })
    window.addEventListener('focus', () => { void runtime.refreshIfStale() })
    document.addEventListener('visibilitychange', () => {
      if (document.visibilityState === 'visible') void runtime.refreshIfStale()
    })
    void runtime.start()
  } catch { localLibraryState.value = { ...localLibraryState.value, mode: 'blocked', error: 'storage' } }
  return runtime
}
function clearPlaybackCache() {
  window.dispatchEvent(new CustomEvent('neko-lfml-identity-changed'))
  try {
    localStorage.removeItem('currentPlayingMusic')
    localStorage.removeItem('globalPlayerState')
    localStorage.setItem('globalPlaylist', '[]')
    localStorage.removeItem('stemMixerSettings')
  } catch { /* existing cloud player remains available */ }
  window.dispatchEvent(new CustomEvent('playlistUpdated', { detail: { playlist: [] } }))
  window.dispatchEvent(new CustomEvent('playerStateChange', { detail: { source: 'lfml', currentMusic: null, isPlaying: false, currentTime: 0, duration: 0 } }))
}
function assignPlaybackScope(owner, force = false) {
  const next = owner && runtime ? JSON.stringify([runtime.serverKey, owner]) : null
  let saved = null
  try { saved = localStorage.getItem(PLAYBACK_SCOPE_KEY) } catch {}
  if (force || !next || saved !== next || (playbackScope && playbackScope !== next)) {
    clearPlaybackCache(); localLibraryIdentityVersion.value++
  }
  playbackScope = next
  try { if (next) localStorage.setItem(PLAYBACK_SCOPE_KEY, next); else localStorage.removeItem(PLAYBACK_SCOPE_KEY) } catch {}
}
function observePlaybackScope(state) {
  if (!runtime) return
  let owner = null
  if (state.mode === 'online') owner = runtime.capture()?.scope.ownerId
  else if (state.mode === 'retained') {
    try { owner = JSON.parse(runtime.displayedPointer)?.ownerId } catch {}
  } else if (state.mode === 'guest') owner = 'guest'
  if (!owner) return
  const next = JSON.stringify([runtime.serverKey, owner])
  if (next !== playbackScope) assignPlaybackScope(owner)
}
function handleIdentityEvent() {
  if (!runtime) return
  const now = safeToken()
  if (now !== previousAuthToken) {
    previousAuthToken = now
    // Synchronously invalidate private page and playback state at an account boundary.
    assignPlaybackScope(null, true)
  }
  void runtime.refreshIdentity()
}
export function beginLocalLibraryLogout(keep) { return runtime?.beginLogout(keep) || null }
export async function finishLocalLibraryLogout(ticket) {
  if (!ticket || !runtime) return false
  return runtime.finishLogout(ticket)
}
export function refreshLocalLibraryIdentity() { if (runtime) void runtime.refreshIdentity() }
export function downloadTicket() { return runtime?.captureDownload() || { token: safeToken(), uninitialized: true } }
export function downloadStillCurrent(ticket) {
  return !!ticket && (ticket.uninitialized ? safeToken() === ticket.token : !!runtime?.downloadCurrent(ticket))
}
export function rememberDownload(ticket, track, filename) { if (runtime) void runtime.recordDownload(ticket, track, filename) }
export function captureMutationSession() { return runtime?.captureRequest() || null }
export function refreshPlaylistsAfterImport(session) { if (runtime && session) return runtime.confirmedMutation('playlists', session) }

// Observe only known library writes; never cache private HTTP responses or change server authorization.
export function mutationSection(request, base = baseUrl()) {
  if (!['POST', 'PUT', 'PATCH', 'DELETE'].includes(request.method)) return null
  const target = new URL(request.url)
  const origin = new URL(base)
  if (target.origin !== origin.origin) return null
  const prefix = origin.pathname.replace(/\/+$/, '')
  if (prefix && !target.pathname.startsWith(prefix + '/')) return null
  const path = target.pathname.slice(prefix.length)
  if (/^\/api\/user\/favorites(?:\/\d+)?\/?$/.test(path)) return 'favorites'
  if (/^\/api\/user\/favorite-playlists(?:\/\d+)?\/?$/.test(path) ||
      /^\/api\/user\/playlist\/(?:create|update|delete|music\/(?:add|remove))\/?$/.test(path)) return 'playlists'
  return null
}
export async function observeLibraryMutation(request, send) {
  let section = null, captured = null
  try {
    section = runtime && mutationSection(request)
    captured = section && runtime.captureRequest()
    const supplied = request.headers.get('Authorization')?.replace(/^Bearer\s+/i, '')
    if (!captured || supplied !== captured.token) captured = null
  } catch { captured = null }
  // Never retry the mutation if the local observer fails.
  const response = await send(request)
  if (captured) {
    try {
      const json = await response.clone().json()
      if ((response.ok && json?.success === true) || Number(json?.addedCount) > 0) {
        // Invalidate any racing snapshot immediately. Preserve the original response and
        // don't block the established UI on a slow local sync.
        const syncing = runtime.confirmedMutation(section, captured)
        // Acknowledge normal mutations after local refresh when possible, but bound
        // UI latency; the logout handler never waits for network.
        let timer
        try { await Promise.race([syncing, new Promise(resolve => { timer = setTimeout(resolve, 2000) })]) }
        finally { clearTimeout(timer) }
      }
    } catch { /* cache failures cannot change cloud mutation semantics */ }
  }
  return response
}
