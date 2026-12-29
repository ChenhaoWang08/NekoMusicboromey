// 壳只引用现有路由名，路径、参数及访问控制由路由表负责。
export const primaryLinks = [
  ['home', 'home', 'workspace.discover'],
  ['ranking', 'chart', 'workspace.ranking'],
  ['latest', 'sparkles', 'workspace.latest'],
  ['playlists', 'list-music', 'workspace.playlists'],
  ['favorites', 'heart', 'workspace.favorites'],
]

export const libraryLinks = [
  ['local-library', 'download', 'workspace.local'],
  ['lxmusic', 'file-up', 'workspace.import'],
  ['tools-lyr', 'audio-lines', 'workspace.lyrics'],
  ['upload', 'cloud-upload', 'workspace.upload'],
  ['download', 'cloud-download', 'nav.downloadClient'],
]

export const accountLinks = [
  ['notifications', 'bell', 'nav.messages'],
  ['account', 'user', 'nav.account'],
  ['vip', 'crown', 'VIP'],
]

export function activeEntry(name) {
  return ['playlist-detail', 'create-playlist'].includes(name) ? 'playlists' : name
}

export function layoutMode(width) {
  if (width <= 900) return 'bottom'
  return width >= 1440 ? 'wide' : 'rail'
}

export function shellFor(name) {
  const admin = String(name).startsWith('admin')
  const landing = name === 'download' || name === 'together-launch'
  const detail = name === 'detail'
  const lyrics = name === 'lyrics-report' || name === 'tools-lyr'
  return {
    admin, lyrics,
    workspace: !admin && !landing && !detail &&
      !['oauth-native-complete', 'forgot-password'].includes(name),
    hideHeader: admin || landing,
    hidePlayer: landing || detail || lyrics,
  }
}

// 只使用 Vue Router 记录的站内相邻项，不根据 history.length 猜测来源。
export function historySteps(state) {
  const local = path => typeof path === 'string' && /^\/(?![\/\\])/.test(path)
  return { back: local(state?.back), forward: local(state?.forward) }
}

export function workspaceScroll(to, from, saved) {
  if (saved) return saved
  if (!shellFor(to.name).workspace || to.hash || to.path === from.path) return false
  return { top: 0, left: 0 }
}
