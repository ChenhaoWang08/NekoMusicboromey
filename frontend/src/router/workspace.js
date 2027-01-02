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
  if (to.name === 'search' && from.name === 'search' && !to.hash && to.query?.q !== from.query?.q) {
    return { top: 0, left: 0, behavior: 'instant' }
  }
  if (!shellFor(to.name).workspace || to.hash || to.path === from.path) return false
  return { top: 0, left: 0 }
}

// 返回长列表时等待异步内容撑开页面。用户接管、离开页面或超时即停止等待。
export function createScrollRestorer(env) {
  let cancel
  return (to, from, saved) => {
    cancel?.()
    const position = workspaceScroll(to, from, saved)
    if (!saved?.top || !['home','search','ranking','latest','favorites','playlists','playlist-detail','local-library','privacy','terms'].includes(to.name)) return position
    const { document, ResizeObserver } = env
    const main = document.querySelector('main')
    // 骨架可能比正文更高，不能仅凭高度判定页面已准备好。
    const enough = () => !main?.querySelector?.('[data-scroll-pending]') &&
      document.documentElement.scrollHeight - env.innerHeight >= saved.top
    if (!ResizeObserver || !main || enough()) return { ...saved, behavior:'instant' }
    return new Promise(resolve => {
      const inputs = ['wheel','touchstart','pointerdown','keydown']
      const check = () => { if (enough()) finish(true) }
      const observer = new ResizeObserver(check)
      // 占位与正文等高时不会触发 ResizeObserver。
      const pending = env.MutationObserver && new env.MutationObserver(check)
      const timeout = env.setTimeout(() => finish(true), 3500)
      const stop = () => finish(false)
      function finish(restore) {
        if (cancel !== stop) return
        observer.disconnect()
        pending?.disconnect()
        env.clearTimeout(timeout)
        for (const event of inputs) env.removeEventListener(event, stop, true)
        cancel = undefined
        resolve(restore ? { ...saved, behavior:'instant' } : false)
      }
      cancel = stop
      for (const event of inputs) env.addEventListener(event, stop, { capture:true, passive:true })
      observer.observe(main)
      pending?.observe(main, { subtree: true, attributes: true, attributeFilter: ['data-scroll-pending'] })
    })
  }
}
