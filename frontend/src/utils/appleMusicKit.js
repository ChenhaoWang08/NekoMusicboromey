// 仅在用户进入私人资料库时加载 Apple 官方脚本，公开链接导入不依赖 MusicKit。
const scriptUrl = 'https://js-cdn.music.apple.com/musickit/v3/musickit.js'
let loading

export function loadMusicKit() {
  if (window.MusicKit?.configure) return Promise.resolve(window.MusicKit)
  if (loading) return loading
  loading = new Promise((resolve, reject) => {
    const script = document.createElement('script')
    const timer = window.setTimeout(fail, 20000)
    function fail() {
      clearTimeout(timer)
      script.remove()
      loading = null
      reject(new Error('无法加载 Apple Music，请检查网络后重试'))
    }
    script.async = true
    script.src = scriptUrl
    script.onerror = fail
    script.onload = () => {
      if (!window.MusicKit?.configure) return fail()
      clearTimeout(timer)
      resolve(window.MusicKit)
    }
    document.head.appendChild(script)
  })
  return loading
}

// Apple 负责维护授权。这里只标记对应的本站账号，避免共用浏览器时跨账号自动读取资料库。
const ownerKey = 'nekoAppleMusicOwner'
export function ownsMusicSession(id) {
  return !!id && localStorage.getItem(ownerKey) === String(id)
}

export function rememberMusicSession(id) {
  localStorage.setItem(ownerKey, String(id))
}

export async function disconnectMusic(kit) {
  localStorage.removeItem(ownerKey)
  await kit.unauthorize()
}
