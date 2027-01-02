// 只记录已退出会话的公开提示值，不保存令牌或账号资料。各标签共用这一标记。
const signedOutHintKey = 'nekoSignedOutHint'

export function readAuthSessionHint() {
  if (typeof document === 'undefined') return ''
  const prefix = 'nekoauth_session_hint='
  const cookie = document.cookie.split(';').map(part => part.trim()).find(part => part.startsWith(prefix))
  if (!cookie) return ''
  try { return decodeURIComponent(cookie.slice(prefix.length)) }
  catch { return cookie.slice(prefix.length) }
}

export function markSigningOut() {
  localStorage.setItem(signedOutHintKey, readAuthSessionHint())
  localStorage.removeItem('nekoAuthSessionHint')
}

export function signedOutHere(hint) {
  const previous = localStorage.getItem(signedOutHintKey)
  return previous !== null && (!hint || previous === hint)
}

// 仅在新的共享会话确实建立后解除旧标记，不因网络波动恢复刚退出的身份。
export function acceptNewSession(hint) {
  if (hint && !signedOutHere(hint)) localStorage.removeItem(signedOutHintKey)
}
