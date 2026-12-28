// 仅在本机读取 Apple 导出的数据。发送给站点的曲目只包含歌名、歌手。
const MiB = 1024 * 1024
const maxTracks = 100000
const maxEntries = 200000
const clean = value => typeof value === 'string' ? value.replace(/[\u0000-\u001f\u007f-\u009f]/g, ' ').trim() : ''
const id = value => typeof value === 'number' || typeof value === 'string' ? String(value) : ''
function song(title, artist) {
  title = clean(title)
  artist = clean(artist)
  return title && artist && title.length <= 255 && artist.length <= 255 ? { title, artist } : null
}

function collection(name, tracks) {
  const valid = tracks.filter(Boolean)
  return { name: clean(name).slice(0, 255) || 'Apple Music', tracks: valid, skipped: tracks.length - valid.length }
}

function buildLibrary(tracks, playlists) {
  if (tracks.length > maxTracks || playlists.length > 5000) throw new Error('资料库太大，请分开导出歌单')
  const lookup = new Map()
  const songs = []
  const loved = []
  for (const row of tracks) {
    const track = song(row.title, row.artist)
    if (row.id) lookup.set(row.id, track)
    if (!row.playlistOnly) songs.push(track)
    if (row.loved) loved.push(track)
  }
  const result = [collection('资料库全部歌曲', songs), collection('收藏歌曲', loved)]
  let count = 0
  for (const list of playlists) {
    count += list.ids.length
    if (count > maxEntries) throw new Error('歌单条目过多，请分开导出')
    result.push(collection(list.name, list.ids.map(key => lookup.get(id(key)))))
  }
  const usable = result.filter(list => list.tracks.length)
  if (!usable.length) throw new Error('未找到可导入的歌曲，请检查资料库中是否有歌名和歌手')
  return usable
}

function parseRows(text) {
  try {
    const rows = JSON.parse(text.replace(/^\uFEFF/, ''), (key, value, context) => {
      // Apple 的部分标识符超出 JS 安全整数范围，使用原始十进制文本进行关联。
      if (typeof value === 'number' && Number.isInteger(value) && !Number.isSafeInteger(value)) {
        if (!context?.source) throw new RangeError()
        return context.source
      }
      return value
    })
    if (Array.isArray(rows) && rows.every(row => row && typeof row === 'object')) return rows
  } catch (error) {
    if (error instanceof RangeError) throw new Error('请使用新版浏览器读取含长编号的资料库')
  }
  throw new Error('Apple Music 资料库 JSON 格式无效')
}

function parseArchiveData(files) {
  if (!files.tracks) throw new Error('缺少 Apple Music Library Tracks.json，请选择包含资料库的原始 ZIP 或同时选择两个 JSON')
  const tracks = parseRows(files.tracks).map(row => ({
    id: id(row['Track Identifier']), title: row.Title, artist: row.Artist,
    playlistOnly: row['Playlist Only Track'] === true
  }))
  const playlists = files.playlists ? parseRows(files.playlists)
    .filter(row => row['Container Type'] === 'Playlist' && Array.isArray(row['Playlist Item Identifiers']))
    .map(row => ({ name: row.Title, ids: row['Playlist Item Identifiers'] })) : []
  return buildLibrary(tracks, playlists)
}

// 只打开 Apple 导出目录中的两个 JSON 和已知的外层压缩包。逐块检查实际解压量。
async function readZip(file, state, depth, signal) {
  const { BlobReader, ZipReader } = await import('@zip.js/zip.js')
  const reader = new ZipReader(new BlobReader(file), { useWebWorkers: false })
  try {
    for await (const entry of reader.getEntriesGenerator()) {
      signal?.throwIfAborted()
      if (++state.entries > 10000) throw new Error('压缩包文件过多')
      if (entry.directory || entry.filename.startsWith('__MACOSX/')) continue
      const name = entry.filename.split(/[\\/]/).pop()
      const part = /^Apple Music Library (Tracks|Playlists)\.json(\.zip)?$/i.exec(name)
      if (!part && !/^Apple[ _]Media[ _]Services(?: information)?\.zip$/i.test(name)) continue
      const nested = /\.zip$/i.test(name)
      const limit = nested ? 256 * MiB : 64 * MiB
      if (entry.uncompressedSize > limit || depth > 3) throw new Error('压缩包过大或层数过多，请解压后选择资料库 JSON')
      const chunks = []
      let size = 0
      await entry.getData(new WritableStream({
        write(chunk) {
          size += chunk.length
          state.bytes += chunk.length
          if (size > limit || state.bytes > 384 * MiB) throw new Error('解压后的资料库过大')
          chunks.push(chunk)
        }
      }), { signal, checkSignature: true })
      const blob = new Blob(chunks)
      if (nested) await readZip(blob, state, depth + 1, signal)
      else state[part[1].toLowerCase()] = await blob.text()
    }
  } finally {
    await reader.close()
  }
}

function fields(dict) {
  const out = Object.create(null)
  for (let key = dict?.firstElementChild; key?.nextElementSibling; key = key.nextElementSibling.nextElementSibling) {
    if (key.localName !== 'key') break
    const value = key.nextElementSibling
    out[key.textContent] = ['dict', 'array'].includes(value.localName) ? value : value.localName === 'true'
      ? true : value.textContent
  }
  return out
}

function parsePlist(text) {
  if (/<!ENTITY/i.test(text)) throw new Error('不支持包含自定义实体的 XML')
  const doc = new DOMParser().parseFromString(text, 'application/xml')
  const root = fields(doc.querySelector('plist > dict'))
  if (!root.Tracks?.children || doc.querySelector('parsererror')) throw new Error('请选择 Apple 音乐或 iTunes 导出的资料库 XML')
  const tracks = Object.entries(fields(root.Tracks)).map(([key, dict]) => {
    const t = fields(dict)
    return { id: key, title: t.Name, artist: t.Artist || t['Album Artist'], loved: t.Loved === true || t.Favorited === true }
  })
  const lists = Array.from(root.Playlists?.children || [], fields)
    .filter(p => !p.Master && !p.Folder && p['Playlist Items']?.children)
    .map(p => ({ name: p.Name, ids: Array.from(p['Playlist Items'].children, item => fields(item)['Track ID']) }))
  return buildLibrary(tracks, lists)
}

export function parseSongText(text) {
  if (text.length > 8 * MiB) throw new Error('歌曲清单过大，请分批粘贴')
  const lines = text.split(/\r\n?|\n/).map(line => line.trim()).filter(Boolean)
  if (lines.length > maxTracks) throw new Error('清单过长，请分批粘贴')
  if (/^(名称|歌名|歌曲名称|Name|Title)\t(艺人|艺术家|歌手|Artist)(\t|$)/i.test(lines[0])) lines.shift()
  const tracks = lines.map(line => {
    const [title, artist] = line.includes('\t') ? line.split('\t') : line.split(/\s+[-–—]\s+/, 2)
    return song(title, artist)
  })
  const list = collection('Apple Music 歌单', tracks)
  if (!list.tracks.length) throw new Error('未识别到歌曲，请按「歌名 - 歌手」每行一首粘贴')
  return [list]
}

export async function readAppleFiles(files, signal) {
  if (!files.length || files.length > 4) throw new Error('请选择一个资料库文件或一组资料库 JSON')
  const state = { bytes: 0, entries: 0 }
  for (const file of files) {
    signal?.throwIfAborted()
    if (/\.zip$/i.test(file.name)) {
      try { await readZip(file, state, 0, signal) }
      catch { throw new Error('无法读取 ZIP，请解压后选择 Apple Music Library Tracks.json 和 Playlists.json') }
      continue
    }
    if (file.size > 64 * MiB) throw new Error('单个资料库文件不能超过 64 MiB')
    if (/\.json$/i.test(file.name)) {
      const part = /^Apple Music Library (Tracks|Playlists)\.json$/i.exec(file.name)
      if (!part) throw new Error('请选择 Apple Music Library Tracks.json 或 Apple Music Library Playlists.json')
      state[part[1].toLowerCase()] = await file.text()
    } else if (files.length === 1 && /\.xml$/i.test(file.name)) {
      return parsePlist(await file.text())
    } else if (files.length === 1 && /\.(txt|tsv)$/i.test(file.name)) {
      const bytes = new Uint8Array(await file.arrayBuffer())
      return parseSongText(new TextDecoder(bytes[0] === 255 && bytes[1] === 254 ? 'utf-16le' : 'utf-8').decode(bytes))
    } else throw new Error('请选择一个 ZIP、XML、TXT 文件或一组资料库 JSON')
  }
  return parseArchiveData(state)
}
