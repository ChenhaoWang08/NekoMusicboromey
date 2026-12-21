/**
 * 轻量安全 Markdown 渲染（法律文档专用）。
 *
 * 只支持后台法律文档实际使用的语法：标题、段落、加粗、链接、引用、无序/有序列表、
 * 水平线与管道表格。所有原始 HTML 先转义，再生成固定的安全标签，避免 `v-html` 注入。
 */

function escapeHtml(value) {
  return String(value ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

function safeUrl(raw) {
  const url = String(raw ?? '').trim()
  return /^(https?:\/\/|mailto:)/i.test(url) ? url : ''
}

const INLINE_TOKEN = /(\*\*[^*\n]+\*\*|\[[^\]\n]+\]\([^)\s]+\)|https?:\/\/[^\s<>()]+)/g

/** 行内 Markdown：**加粗**、[文本](链接)、裸链接。 */
export function renderInline(raw) {
  const text = String(raw ?? '')
  let out = ''
  let last = 0
  let match
  INLINE_TOKEN.lastIndex = 0
  while ((match = INLINE_TOKEN.exec(text))) {
    out += escapeHtml(text.slice(last, match.index))
    const token = match[0]
    if (token.startsWith('**') && token.endsWith('**')) {
      out += `<strong>${escapeHtml(token.slice(2, -2))}</strong>`
    } else if (token.startsWith('[')) {
      const split = token.indexOf('](')
      const label = token.slice(1, split)
      const url = safeUrl(token.slice(split + 2, -1))
      out += url
        ? `<a href="${escapeHtml(url)}" target="_blank" rel="noopener noreferrer">${escapeHtml(label)}</a>`
        : escapeHtml(token)
    } else {
      let url = token
      let suffix = ''
      while (/[.,;:!?，。；：！？、)]$/.test(url)) {
        suffix = url.slice(-1) + suffix
        url = url.slice(0, -1)
      }
      const safe = safeUrl(url)
      out += safe
        ? `<a href="${escapeHtml(safe)}" target="_blank" rel="noopener noreferrer">${escapeHtml(url)}</a>${escapeHtml(suffix)}`
        : escapeHtml(token)
    }
    last = match.index + token.length
  }
  out += escapeHtml(text.slice(last))
  return out
}

function splitTableRow(line) {
  const inner = String(line).trim().replace(/^\|/, '').replace(/\|$/, '')
  const cells = []
  let current = ''
  for (let i = 0; i < inner.length; i++) {
    const ch = inner[i]
    if (ch === '\\' && inner[i + 1] === '|') {
      current += '|'
      i++
    } else if (ch === '|') {
      cells.push(current.trim())
      current = ''
    } else {
      current += ch
    }
  }
  cells.push(current.trim())
  return cells
}

function isTableSeparator(line) {
  return /^\|?\s*:?-{3,}:?\s*(\|\s*:?-{3,}:?\s*)*\|?$/.test(line.trim())
}

function isBlockStart(lines, index) {
  const trimmed = lines[index].trim()
  return (
    !trimmed ||
    /^#{2,4}\s+/.test(trimmed) ||
    /^>\s?/.test(trimmed) ||
    /^[-*]\s+/.test(trimmed) ||
    /^\d+\.\s+/.test(trimmed) ||
    /^---+\s*$/.test(trimmed) ||
    (trimmed.startsWith('|') && index + 1 < lines.length && isTableSeparator(lines[index + 1]))
  )
}

/** 渲染块级 Markdown 为 HTML。返回值已做安全转义。 */
export function renderMarkdown(markdown) {
  const lines = String(markdown ?? '').replace(/\r\n?/g, '\n').split('\n')
  const html = []
  let i = 0
  while (i < lines.length) {
    const trimmed = lines[i].trim()
    if (!trimmed) {
      i++
      continue
    }

    if (trimmed.startsWith('|') && i + 1 < lines.length && isTableSeparator(lines[i + 1])) {
      const headers = splitTableRow(trimmed)
      i += 2
      const rows = []
      while (i < lines.length && lines[i].trim().startsWith('|')) {
        rows.push(splitTableRow(lines[i]))
        i++
      }
      const head = headers.map((h) => `<th>${renderInline(h)}</th>`).join('')
      const body = rows
        .map(
          (row) =>
            `<tr>${headers.map((_, col) => `<td>${renderInline(row[col] ?? '')}</td>`).join('')}</tr>`,
        )
        .join('')
      html.push(
        `<div class="md-table-wrap"><table><thead><tr>${head}</tr></thead><tbody>${body}</tbody></table></div>`,
      )
      continue
    }

    if (/^####\s+/.test(trimmed)) {
      html.push(`<h4>${renderInline(trimmed.replace(/^####\s+/, ''))}</h4>`)
      i++
      continue
    }
    if (/^###\s+/.test(trimmed)) {
      html.push(`<h3>${renderInline(trimmed.replace(/^###\s+/, ''))}</h3>`)
      i++
      continue
    }
    if (/^##\s+/.test(trimmed)) {
      html.push(`<h2>${renderInline(trimmed.replace(/^##\s+/, ''))}</h2>`)
      i++
      continue
    }
    if (/^---+\s*$/.test(trimmed)) {
      html.push('<hr>')
      i++
      continue
    }
    if (/^>\s?/.test(trimmed)) {
      const parts = []
      while (i < lines.length && /^>\s?/.test(lines[i].trim())) {
        parts.push(lines[i].trim().replace(/^>\s?/, ''))
        i++
      }
      html.push(`<blockquote>${parts.map((p) => `<p>${renderInline(p)}</p>`).join('')}</blockquote>`)
      continue
    }
    if (/^[-*]\s+/.test(trimmed)) {
      const items = []
      while (i < lines.length && /^[-*]\s+/.test(lines[i].trim())) {
        items.push(lines[i].trim().replace(/^[-*]\s+/, ''))
        i++
      }
      html.push(`<ul>${items.map((item) => `<li>${renderInline(item)}</li>`).join('')}</ul>`)
      continue
    }
    if (/^\d+\.\s+/.test(trimmed)) {
      const items = []
      while (i < lines.length && /^\d+\.\s+/.test(lines[i].trim())) {
        items.push(lines[i].trim().replace(/^\d+\.\s+/, ''))
        i++
      }
      html.push(`<ol>${items.map((item) => `<li>${renderInline(item)}</li>`).join('')}</ol>`)
      continue
    }

    const paragraph = []
    while (i < lines.length && !isBlockStart(lines, i)) {
      paragraph.push(lines[i].trim())
      i++
    }
    if (paragraph.length) {
      html.push(`<p>${paragraph.map(renderInline).join('<br>')}</p>`)
    }
  }
  return html.join('\n')
}

function stripInlineMarkdown(raw) {
  return String(raw ?? '')
    .replace(/\*\*(.+?)\*\*/g, '$1')
    .replace(/\[([^\]]+)]\([^)]+\)/g, '$1')
    .trim()
}

/**
 * 按 `## ` 拆分为章节，供页面卡片与目录使用。每节带完整 HTML。
 */
export function splitMarkdownSections(markdown) {
  const lines = String(markdown ?? '').replace(/\r\n?/g, '\n').split('\n')
  const preambleLines = []
  const rawSections = []
  let current = null
  for (const line of lines) {
    const match = /^##\s+(.+?)\s*$/.exec(line)
    if (match) {
      if (current) rawSections.push(current)
      current = { title: stripInlineMarkdown(match[1]), lines: [] }
    } else if (current) {
      current.lines.push(line)
    } else {
      preambleLines.push(line)
    }
  }
  if (current) rawSections.push(current)

  const sections = rawSections
    .map((section, index) => {
      const body = section.lines.join('\n').trim()
      return {
        id: `section-${index + 1}`,
        title: section.title,
        body,
        html: renderMarkdown(body),
      }
    })
    .filter((section) => section.title || section.body)

  const preamble = preambleLines.join('\n').trim()
  return {
    preamble,
    preambleHtml: preamble ? renderMarkdown(preamble) : '',
    sections,
  }
}

export { escapeHtml }
