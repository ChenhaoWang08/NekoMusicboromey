import { requestDeadline } from '@/utils/requestDeadline.js'
/**
 * useAuthDialog —— 全局登录弹窗开关
 * ------------------------------------------------------------
 * 登录与注册入口统一跳转到 NekoAuth。
 */
import { ref, readonly } from 'vue'
import API_CONFIG from '@/config/apiConfig.js'

const isOpen = ref(false)
const initialTab = ref('login')
const authFailed = ref(false)
const redirecting = ref(false)
let retryPath = ''

function retryLogin() {
  return openAuthDialog(initialTab.value, retryPath)
}

/** 直接跳转 NekoAuth；tab='register' 时打开 Auth 注册页。 */
export async function openAuthDialog(tab = 'login', returnToOverride = '') {
  if (redirecting.value || typeof window === 'undefined') return
  redirecting.value = true
  authFailed.value = false
  initialTab.value = tab === 'register' ? 'register' : 'login'
  isOpen.value = false
  const current = `${window.location.pathname}${window.location.search}${window.location.hash}`
  // 登录路由本身会再次发起跳转，回调不能落回这些入口。
  const returnTo = [returnToOverride, current].find(path =>
    typeof path === 'string' && /^\/(?!\/)/.test(path) && !/[\\\u0000-\u001f]/.test(path)
    && !/^\/(?:login|register|sso)(?:[/?#]|$)/i.test(new URL(path, window.location.origin).pathname)
  ) || '/'
  retryPath = returnTo
  const deadline = requestDeadline(10000)
  try {
    const { signal } = deadline
    const response = tab === 'register'
      ? await fetch(`${API_CONFIG.BASE_URL}/api/user/sso/portal-url?target=register`, {
          signal, cache: 'no-store',
        })
      : await fetch(`${API_CONFIG.BASE_URL}/api/user/sso/login-entry`, {
          signal, method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ client: 'web', returnTo: returnTo || '/' }),
          cache: 'no-store',
        })
    const body = await response.json().catch(() => ({}))
    const url = body?.data?.url
    if (response.ok && body?.success && typeof url === 'string' && /^https?:\/\//i.test(url)) {
      window.location.assign(url)
      return
    }
  } catch {
    // 错误只展示本地化提示，不回显认证响应或回跳参数。
  } finally {
    deadline.dispose()
    redirecting.value = false
  }
  authFailed.value = true
}

export function closeAuthDialog() {
  authFailed.value = false
  isOpen.value = false
}

export function useAuthDialog() {
  return {
    isOpen: readonly(isOpen),
    authFailed: readonly(authFailed), redirecting: readonly(redirecting), retryLogin,
    initialTab: readonly(initialTab),
    openAuthDialog,
    closeAuthDialog,
  }
}
