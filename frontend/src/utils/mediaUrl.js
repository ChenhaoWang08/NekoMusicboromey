// 播放地址解析
// ------------------------------------------------------------
// 后端 GET /api/music/file/{id} 返回 JSON：
//   {"success":true,"data":{"url":"/media/music/..."}}
// 该接口直接返回可播放地址，由前端按普通 JSON 请求处理。
//
// 返回的 /media/music/... 是固定地址、由 CDN 共享缓存，缓存语义不变。
import API_CONFIG from '@/config/apiConfig.js'
import { t } from '@/i18n'

/**
 * 解析指定音乐的可用媒体地址。
 * @param {number|string} musicId 音乐 ID
 * @param {{ quality?: string }} [options]
 * @returns {Promise<string>} 媒体地址（绝对 URL）
 */
export async function resolveMediaUrl(musicId, options = {}) {
  if (musicId == null || musicId === '') {
    throw new Error(t('api.musicIdRequired'))
  }
  const query = options.quality ? `?quality=${encodeURIComponent(options.quality)}` : ''
  const response = await fetch(
    `${API_CONFIG.BASE_URL}/api/music/file/${musicId}${query}`,
    { cache: 'no-store', signal: options.signal }
  )
  if (!response.ok) {
    throw Object.assign(new Error(t('api.playUrlFailed', { status: response.status })), { status: response.status })
  }
  const json = await response.json()
  const url = json?.data?.url
  const missing = () => new Error(t('api.playUrlMissing'))
  if (json?.success === false || typeof url !== 'string' || /[\s\\]/.test(url)) throw missing()
  // 保留原始签名串，允许同源绝对路径和完整的 HTTP(S) CDN 地址。
  if (/^\/(?!\/)/.test(url) && url.length > 1) return `${API_CONFIG.BASE_URL}${url}`
  if (!/^https?:\/\/[^/]/i.test(url)) throw missing()
  let parsed
  try { parsed = new URL(url) } catch { throw missing() }
  if (parsed.username || parsed.password) throw missing()
  return url
}

export default resolveMediaUrl
