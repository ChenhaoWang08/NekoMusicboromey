/**
 * 后台法律文档单框编辑格式：
 *
 * ---
 * title: 文档标题
 * summary: 摘要
 * publishedAt: 2026-06-20
 * updatedAt: 2026-11-08
 * effectiveAt: 2026-11-08
 * ---
 *
 * Markdown 正文
 *
 * 数据库仍按字段拆开存储；这里只负责后台单输入框与结构化字段之间的互相转换。
 */

function oneLine(value) {
  return String(value ?? '')
    .replace(/\r?\n/g, ' ')
    .trim()
}

export function serializeLegalDocument(document, translation) {
  const lines = [
    '---',
    `title: ${oneLine(translation?.title)}`,
    `summary: ${oneLine(translation?.summary)}`,
    `publishedAt: ${oneLine(document?.publishedAt)}`,
    `updatedAt: ${oneLine(document?.updatedAt)}`,
    `effectiveAt: ${oneLine(document?.effectiveAt)}`,
    '---',
    '',
    String(translation?.content ?? '')
      .replace(/\r\n?/g, '\n')
      .trim(),
  ]
  return `${lines.join('\n')}\n`
}

function validIsoDate(value) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false
  const [year, month, day] = value.split('-').map(Number)
  const date = new Date(Date.UTC(year, month - 1, day))
  return (
    date.getUTCFullYear() === year &&
    date.getUTCMonth() === month - 1 &&
    date.getUTCDate() === day
  )
}

/**
 * 解析单框编辑内容；失败时抛出可读的中文错误。
 * @returns {{title:string,summary:string,publishedAt:string,updatedAt:string,effectiveAt:string,content:string}}
 */
export function parseLegalDocument(raw) {
  const text = String(raw ?? '').replace(/\r\n?/g, '\n')
  const lines = text.split('\n')
  if (lines[0]?.trim() !== '---') {
    throw new Error('文档必须以 --- 开头的元信息块开始')
  }

  let end = -1
  for (let i = 1; i < lines.length; i++) {
    if (lines[i].trim() === '---') {
      end = i
      break
    }
  }
  if (end < 0) {
    throw new Error('元信息块缺少结束的 ---')
  }

  const meta = {}
  for (let i = 1; i < end; i++) {
    const line = lines[i]
    if (!line.trim()) continue
    const split = line.indexOf(':')
    if (split <= 0) {
      throw new Error(`元信息格式错误：${line.trim()}`)
    }
    const key = line.slice(0, split).trim()
    meta[key] = line.slice(split + 1).trim()
  }

  const allowedKeys = new Set([
    'title',
    'summary',
    'publishedAt',
    'updatedAt',
    'effectiveAt',
  ])
  for (const key of Object.keys(meta)) {
    if (!allowedKeys.has(key)) {
      throw new Error(`不支持的元信息字段：${key}`)
    }
  }

  const title = (meta.title || '').trim()
  const summary = (meta.summary || '').trim()
  const publishedAt = (meta.publishedAt || '').trim()
  const updatedAt = (meta.updatedAt || '').trim()
  const effectiveAt = (meta.effectiveAt || '').trim()
  const content = lines.slice(end + 1).join('\n').replace(/^\n+/, '').trimEnd()

  if (!title) {
    throw new Error('title 不能为空')
  }
  if (!content.trim()) {
    throw new Error('正文不能为空')
  }
  for (const [key, value] of [
    ['publishedAt', publishedAt],
    ['updatedAt', updatedAt],
    ['effectiveAt', effectiveAt],
  ]) {
    if (value && !validIsoDate(value)) {
      throw new Error(`${key} 应为有效的 YYYY-MM-DD 日期`)
    }
  }

  return { title, summary, publishedAt, updatedAt, effectiveAt, content }
}

export function tryParseLegalDocument(raw) {
  try {
    return { ok: true, value: parseLegalDocument(raw), error: '' }
  } catch (error) {
    return { ok: false, value: null, error: error?.message || '文档格式无效' }
  }
}
