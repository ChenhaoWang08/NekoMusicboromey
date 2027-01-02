import { readAuthSessionHint } from '@/utils/sessionGuard.js'
import { requestDeadline } from '@/utils/requestDeadline.js'
import API_CONFIG from '@/config/apiConfig.js'
import { patchUser } from '@/utils/userStore.js'

/** 全站会员相关时间统一按东八区展示与编辑 */
export const VIP_TIMEZONE = 'Asia/Shanghai'

/** 与 SearchHeader / Profile 等同步：合并 VIP 后派发 */
export const USER_VIP_SYNC_EVENT = 'neko-user-vip-sync'

// 顶栏、播放器和歌单页共用同一返回契约。只在有效响应落地时推进顺序，
// 避免后发请求失败时把仍然有效的结果一并丢弃。
let nextRead = 0
let lastApplied = 0

export function beginPlaylistRead(token) {
  const hint = readAuthSessionHint()
  const order = ++nextRead
  const isCurrent = () => !!token && token === localStorage.getItem('userToken') &&
    readAuthSessionHint() === hint
  function applyVip(data) {
    if (!isCurrent() || order <= lastApplied || data?.success !== true || typeof data.isVip !== 'boolean') return
    lastApplied = order
    patchUser({ isVip: data.isVip, vipExpiresAt: data.vipExpiresAt ?? null })
    window.dispatchEvent(new Event(USER_VIP_SYNC_EVENT))
  }
  return { isCurrent, applyVip }
}

/** 已登录时拉歌单接口，用于刷新 VIP（与「我的歌单」页复用同一 API） */
export async function syncUserVipFromPlaylistsApi() {
  const token = localStorage.getItem('userToken')
  if (!token) return
  const request = beginPlaylistRead(token)
  const deadline = requestDeadline(10000)
  try {
    const response = await fetch(`${API_CONFIG.BASE_URL}/api/user/playlists`, {
      method: 'GET',
      signal: deadline.signal,
      headers: { Authorization: token }
    })
    const data = await response.json()
    if (response.ok) request.applyVip(data)
  } catch {
    /* ignore */
  } finally {
    deadline.dispose()
  }
}

/** 东八区格式化展示 */
export function formatVipExpiresAt(iso) {
  if (!iso) return '-'
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return String(iso)
  return d.toLocaleString('zh-CN', {
    timeZone: VIP_TIMEZONE,
    dateStyle: 'medium',
    timeStyle: 'short'
  })
}

/**
 * 将绝对时间转为在东八区日历下的 datetime-local 字符串（供 input 使用）
 */
export function isoToDatetimeLocalValue(iso) {
  if (!iso) return ''
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return ''
  const fmt = new Intl.DateTimeFormat('en-CA', {
    timeZone: VIP_TIMEZONE,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false
  })
  const parts = fmt.formatToParts(d)
  const get = (t) => parts.find((p) => p.type === t)?.value ?? ''
  return `${get('year')}-${get('month')}-${get('day')}T${get('hour')}:${get('minute')}`
}

/**
 * datetime-local 的字符串视为东八区墙上时间，转为带 +08:00 的 ISO 给后端
 * @param {string} localStr 如 2026-06-01T15:30
 */
export function datetimeLocalShanghaiToIso(localStr) {
  if (!localStr || !String(localStr).trim()) return null
  const s = String(localStr).trim()
  const m = s.match(/^(\d{4}-\d{2}-\d{2})T(\d{2}):(\d{2})(?::(\d{2}))?$/)
  if (!m) return null
  const [, date, hh, mm, ss] = m
  const sec = ss ?? '00'
  return `${date}T${hh}:${mm}:${sec}+08:00`
}
