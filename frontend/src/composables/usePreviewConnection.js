import { onMounted, onUnmounted, ref } from 'vue'
import { useToast } from './useToast'
import { isPreviewHost } from '../previewHost.js'

export const previewSite = isPreviewHost(location.host)
export const previewOffline = ref(false)

// 浏览器的 online 事件不反映 SSH 隧道状态。可见页面仅探测公开元数据。
export function usePreviewConnection() {
  const revision = ref(0)
  const toast = useToast()
  let timer, pending, last = Date.now(), stopped = false
  function transition(offline, woke = false) {
    if (offline && !previewOffline.value) {
      toast.warning('连接已断开，正在等待测试站恢复', { id: 'qt-connection', timeout: false })
      window.dispatchEvent(new Event('qt-disconnected'))
    }
    if (!offline && (previewOffline.value || woke)) {
      toast.raw.dismiss('qt-connection')
      revision.value++
      window.dispatchEvent(new Event('qt-reconnected'))
    }
    previewOffline.value = offline
  }
  async function check() {
    if (stopped || pending || document.hidden) return
    clearTimeout(timer)
    const woke = Date.now() - last > 75000
    pending = new AbortController()
    const timeout = setTimeout(() => pending.abort(), 6000)
    try {
      const r = await fetch('/api/music/info/4855', { signal: pending.signal, credentials: 'omit', cache: 'no-store' })
      if (!r.ok || !r.headers.get('content-type')?.includes('application/json')) throw Error()
      const j = await r.json()
      if (!j.success || String(j.data?.id) !== '4855') throw Error()
      if (!stopped) transition(false, woke)
    } catch {
      if (!stopped) transition(true)
    } finally {
      clearTimeout(timeout)
      last = Date.now()
      pending = null
      if (!stopped) timer = setTimeout(check, previewOffline.value ? 10000 : 30000)
    }
  }
  const lost = () => { pending?.abort(); transition(true) }
  onMounted(() => {
    if (!previewSite) return
    window.addEventListener('online', check)
    window.addEventListener('offline', lost)
    window.addEventListener('pageshow', check)
    document.addEventListener('visibilitychange', check)
    check()
  })
  onUnmounted(() => {
    stopped = true
    clearTimeout(timer)
    pending?.abort()
    window.removeEventListener('online', check)
    window.removeEventListener('offline', lost)
    window.removeEventListener('pageshow', check)
    document.removeEventListener('visibilitychange', check)
  })
  return revision
}
