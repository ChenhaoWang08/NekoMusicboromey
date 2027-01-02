import { requestDeadline } from '@/utils/requestDeadline.js'
import API_CONFIG from '@/config/apiConfig.js'
import { DEFAULT_LOCALE, LOCALE_ENTRIES } from '@/i18n/locales/index.js'

/** 读取 JSON 并在失败时抛出后端给出的可读文案。 */
async function readJson(res) {
  const data = await res.json().catch(() => ({}))
  if (!res.ok || !data.success) {
    throw new Error(data.message || `请求失败 (${res.status})`)
  }
  return data.data
}

function requireAdminToken() {
  const token = localStorage.getItem('userToken')
  if (!token) {
    throw new Error('请先登录管理员账号')
  }
  return token
}

/**
 * 公开：获取全端统一的隐私政策与用户协议。
 * 响应包含全部语言版本，由客户端按当前语言选择；服务端/CDN 缓存 60 秒。
 * @returns {Promise<{schema:string, revision:string, privacyPolicy:object, userAgreement:object}>}
 */
export async function fetchLegalDocuments() {
  const deadline = requestDeadline(10000)
  try {
    const res = await fetch(`${API_CONFIG.BASE_URL}/api/legal/documents`, { signal: deadline.signal })
    if (!res.ok || !/json/i.test(res.headers.get('content-type') || '')) {
      throw Object.assign(new Error(), { status: res.status })
    }
    return await readJson(res)
  } finally {
    deadline.dispose()
  }
}

/**
 * 按站内语言回落链选择文档译文。
 * @param {object} document API 返回的单篇文档（带 translations）
 * @param {string} locale 当前界面语言
 * @returns {{translation: object|null, locale: string}}
 */
export function selectLegalTranslation(document, locale) {
  const translations = document?.translations || {}
  const chain = []
  let cursor = locale || DEFAULT_LOCALE
  while (cursor && !chain.includes(cursor)) {
    chain.push(cursor)
    const entry = LOCALE_ENTRIES.find((item) => item.tag === cursor)
    cursor = entry?.fallback || (cursor === DEFAULT_LOCALE ? '' : DEFAULT_LOCALE)
  }
  if (!chain.includes(DEFAULT_LOCALE)) chain.push(DEFAULT_LOCALE)
  for (const tag of chain) {
    if (translations[tag]) {
      return { translation: translations[tag], locale: tag }
    }
  }
  const first = Object.keys(translations)[0]
  return first ? { translation: translations[first], locale: first } : { translation: null, locale: '' }
}

/** 将 API 的 YYYY-MM-DD 渲染为当前语言可读日期。 */
export function formatLegalDate(isoDate, locale) {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(isoDate || ''))
  if (!match) return ''
  const date = new Date(Number(match[1]), Number(match[2]) - 1, Number(match[3]))
  try {
    return new Intl.DateTimeFormat(locale || DEFAULT_LOCALE, {
      year: 'numeric',
      month: 'long',
      day: 'numeric',
    }).format(date)
  } catch {
    return String(isoDate)
  }
}

/** 管理员：读取法律文档与全部语言译文。 */
export async function fetchAdminLegalDocuments() {
  const token = requireAdminToken()
  const res = await fetch(`${API_CONFIG.BASE_URL}/api/admin/legal`, {
    headers: { Authorization: `Bearer ${token}` },
  })
  return readJson(res)
}

/** 管理员：保存文档元信息与译文（仅提交改动过的文档）。 */
export async function saveAdminLegalDocuments(documents) {
  const token = requireAdminToken()
  const res = await fetch(`${API_CONFIG.BASE_URL}/api/admin/legal`, {
    method: 'PUT',
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${token}`,
    },
    body: JSON.stringify({ documents }),
  })
  return readJson(res)
}
