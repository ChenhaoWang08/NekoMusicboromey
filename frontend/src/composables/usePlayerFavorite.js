import { computed, ref, watch } from 'vue'
import { remoteFavoritesVersion } from '@/localLibrary/runtime.js'
import { useAuth } from './useAuth.js'
import API_CONFIG from '@/config/apiConfig.js'
import { t } from '@/i18n'
import { requestDeadline } from '@/utils/requestDeadline.js'

// 底栏和全屏共用同一份账号快照，同一首歌只允许一个写操作。
const { token } = useAuth()
const ids = ref(new Set())
const pending = ref(new Set())
const changed = ref(null)
let revision = 0
let loading = null
let ready = false
let refreshPending = false
watch(token, () => {
  revision++
  ids.value = new Set()
  pending.value = new Set()
  refreshPending = false
  changed.value = null
  loading = null
  ready = false
}, { flush: 'sync' })

function current(owner) {
  return owner && owner === token.value && owner === localStorage.getItem('userToken')
}

async function refresh(owner) {
  if (!current(owner) || pending.value.size) return
  if (loading) return loading
  // 旧快照只能用于显示，最近一次读取完整成功后才允许决定添加或取消。
  ready = false
  const seq = ++revision
  const deadline = requestDeadline(10000)
  loading = (async () => {
    try {
      const response = await fetch(API_CONFIG.BASE_URL + '/api/user/favorites', {
        headers: { Authorization: owner }, signal: deadline.signal
      })
      const data = await response.json()
      if (seq !== revision || !current(owner)) return
      if (response.ok && data.success === true && Array.isArray(data.favorites)
        && !data.hasMore && data.nextPage == null && data.nextCursor == null
        && (data.total == null || data.total === data.favorites.length)
        && data.favorites.every(item => /^[1-9]\d*$/.test(String(item?.id)))) {
        ids.value = new Set(data.favorites.map(item => String(item.id)))
        ready = true
      }
    } catch {
      // 保留上一次成功读取的列表，读取失败时禁止猜测写入方向。
    } finally {
      deadline.dispose()
    }
  })()
  try { await loading } finally { if (seq === revision) loading = null }
}

// 其他标签的写入不能改变本页尚未结束的请求；最后一个写入结束后再确认收藏状态。
function flushRemoteChange() {
  if (!refreshPending || pending.value.size || !current(token.value)) return
  refreshPending = false
  void refresh(token.value)
}
watch(remoteFavoritesVersion, () => {
  revision++
  loading = null
  ready = false
  refreshPending = true
  flushRemoteChange()
}, { flush: 'sync' })

// 收藏页与底栏共用同一账号的待写集合，避免对同一首歌重复提交。
export function beginFavoriteRemoval(owner, musicId) {
  const key = String(musicId)
  const writes = pending.value
  if (!current(owner) || writes.has(key)) return null
  writes.add(key)
  return (confirmed) => {
    if (!writes.delete(key) || !current(owner) || writes !== pending.value) return
    // 列表操作之前发出的读取不能再把这首歌恢复为已收藏。
    revision++
    loading = null
    ready = false
    if (confirmed) {
      ids.value.delete(key)
      changed.value = { key, delta: -1, fromList: true }
    }
    flushRemoteChange()
  }
}

export function onPlayerFavoriteChange(callback) {
  return watch(changed, event => {
    if (event && !event.fromList) callback()
  })
}

export function usePlayerFavorite(track, count, toast) {
  const id = computed(() => String(track.value?.id ?? ''))
  const isFavorite = computed(() => ids.value.has(id.value))
  const favoriteBusy = computed(() => pending.value.has(id.value))
  watch([token, id], ([owner, key]) => {
    if (owner && key) void refresh(owner)
  }, { immediate: true })
  watch(changed, event => {
    if (event?.key === id.value && count.value != null) {
      count.value = Math.max(0, count.value + event.delta)
    }
  }, { flush: 'sync' })

  async function toggleFavorite() {
    const owner = token.value
    const musicId = track.value?.id
    const key = id.value
    const writes = pending.value
    if (!key || writes.has(key)) return
    if (!current(owner)) return toast.error(t('common.needLogin'))
    if (!ready || loading) await refresh(owner)
    if (!current(owner) || pending.value !== writes || key !== id.value || writes.has(key)) return
    if (!ready) return toast.error(t('player.favoriteFailed'))
    const remove = ids.value.has(key)
    writes.add(key)
    const deadline = requestDeadline(10000)
    try {
      const response = await fetch(API_CONFIG.BASE_URL + '/api/user/favorites' + (remove ? '/' + key : ''), {
        method: remove ? 'DELETE' : 'POST',
        headers: remove ? { Authorization: owner } : { Authorization: owner, 'Content-Type': 'application/json' },
        body: remove ? undefined : JSON.stringify({ musicId }),
        signal: deadline.signal
      })
      const data = await response.json()
      if (!current(owner) || writes !== pending.value) return
      if (!response.ok || !data.success) throw new Error()
      if (remove) ids.value.delete(key)
      else ids.value.add(key)
      changed.value = { key, delta: remove ? -1 : 1 }
      if (id.value === key) toast.success(t(remove ? 'player.unfavoriteSuccess' : 'player.favoriteSuccess'))
    } catch {
      if (current(owner) && writes === pending.value) {
        ready = false
        toast.error(t(remove ? 'player.unfavoriteFailed' : 'player.favoriteFailed'))
      }
    } finally {
      deadline.dispose()
      writes.delete(key)
      if (writes === pending.value) flushRemoteChange()
    }
  }
  return { isFavorite, favoriteBusy, toggleFavorite }
}
