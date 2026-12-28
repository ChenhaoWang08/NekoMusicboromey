// 网易云和 QQ 只接收数字 ID，酷狗和汽水由服务端解析分享链接。
export const playlistSourceFields = {
  netease: 'playlistId',
  qq: 'disstid',
  kugou: 'listid',
  qishui: 'playlist_id',
}

function numericId(source, id) {
  if (!/^\d+$/.test(id) || /^0+$/.test(id)) return ''
  if (source === 'netease') {
    return id.length <= 19 && BigInt(id) <= 9223372036854775807n ? id : ''
  }
  return id.length <= (source === 'qq' ? 19 : 20) ? id : ''
}

export function parsePlaylistSource(source, input) {
  const text = input.trim()
  if (!Object.hasOwn(playlistSourceFields, source) || !text) return ''
  if (/^\d+$/.test(text)) return numericId(source, text)
  if (source === 'kugou' && /^(?:collection_[a-zA-Z0-9_]+|gcid_[a-zA-Z0-9]+)$/.test(text)) {
    return text.length <= 255 ? text : ''
  }

  const link = text.match(/https?:\/\/[^\s，。；！？、）】」<>"]+/i)?.[0]
  if (!link) return ''
  let url
  try {
    url = new URL(link)
  } catch {
    return ''
  }
  const host = url.hostname
  if (source === 'kugou') return /(^|\.)kugou\.com$/.test(host) && link.length <= 255 ? link : ''
  if (source === 'qishui') return /(^|\.)(qishui|douyin)\.com$/.test(host) && link.length <= 2048 ? link : ''

  // 保留长 ID 的原始字符串，兼顾网页的哈希路由和移动端分享文案。
  if (source === 'netease' && !/(^|\.)music\.163\.com$/.test(host)) return ''
  if (source === 'qq' && !/(^|\.)qq\.com$/.test(host)) return ''
  const path = url.hash.startsWith('#/') ? url.hash.slice(1) : url.pathname + url.search
  const pathId = path.match(/\/(?:playlist|playsquare)\/(\d+)(?:\.html)?(?:[/?#]|$)/i)?.[1]
  const queryId = path.match(/[?&](?:disstid|playlistid|id)=(\d+)(?:[&#]|$)/i)?.[1]
  if (!/\/(?:playlist|playsquare|taoge|diss)(?:[./?]|$)/i.test(path) && !/[?&]disstid=/i.test(path)) return ''
  return numericId(source, pathId || queryId || '')
}
