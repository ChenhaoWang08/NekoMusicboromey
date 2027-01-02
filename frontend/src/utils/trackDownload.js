import { resolveMediaUrl } from '@/utils/mediaUrl.js'
import { downloadTicket, downloadStillCurrent, rememberDownload } from '@/localLibrary/runtime.js'
import { previewSite } from '@/composables/usePreviewConnection.js'
import { t } from '@/i18n'

const pending = new Set()

function extension(type) {
  if (/m4a|mp4/.test(type)) return 'm4a'
  if (type === 'audio/x-matroska') return 'mka'
  if (type === 'audio/wavpack') return 'wv'
  return type.match(/flac|wav|ogg|aac|wma|ape|opus|webm|aiff|eac3|ac3|truehd|dts|caf/)?.[0] || 'mp3'
}

// 四处入口共享同曲下载锁。试听片段、错误正文和已失效身份不能写入下载记录。
export async function downloadTrack(track, toast, withArtist = false) {
  if (!track?.id || track.playable === false || previewSite) {
    toast.error(t('player.notPlayable'))
    return
  }
  const key = String(track.id)
  if (pending.has(key)) return
  const ticket = downloadTicket()
  pending.add(key)
  try {
    const url = await resolveMediaUrl(track.id)
    if (!downloadStillCurrent(ticket)) return
    const response = await fetch(url)
    const type = (response.headers.get('content-type') || '').split(';')[0].trim().toLowerCase()
    if (response.status !== 200 || response.headers.has('content-range') ||
        !/^(audio\/[^/]+|application\/(octet-stream|ogg|flac)|video\/(mp4|webm))$/.test(type)) {
      await response.body?.cancel()
      throw new Error(t('track.downloadFailed'))
    }
    const blob = await response.blob()
    if (!downloadStillCurrent(ticket)) return
    if (!blob.size) throw new Error(t('track.downloadFailed'))
    const link = document.createElement('a')
    const objectUrl = URL.createObjectURL(blob)
    try {
      link.href = objectUrl
      const name = withArtist ? track.title + '-' + track.artist : track.title
      link.download = name + '.' + extension(type)
      document.body.appendChild(link)
      link.click()
      rememberDownload(ticket, track, link.download)
      if (withArtist) toast.success(t('track.downloadStarted', {title:track.title}))
    } finally {
      link.remove()
      URL.revokeObjectURL(objectUrl)
    }
  } catch {
    if (downloadStillCurrent(ticket)) toast.error(t('track.downloadFailed'))
  } finally {
    pending.delete(key)
  }
}
