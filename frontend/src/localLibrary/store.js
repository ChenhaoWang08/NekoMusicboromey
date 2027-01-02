/** LFML V1: origin-local metadata only. No authentication credentials or media URLs. */
export const DB_NAME = 'neko_personal_library_v1'
export const DB_VERSION = 1
export const GUEST = 'guest'
const STORES = ['profiles', 'snapshots', 'downloads']
const MAX_TRACKS = 100_000
const MAX_PLAYLISTS = 10_000
const MAX_DOWNLOADS = 10_000
const MAX_TEXT = 4096

export function positiveId(value) {
  // The existing Java handlers use positive integer IDs. Avoid coercing arbitrary objects.
  if (typeof value !== 'number' && typeof value !== 'string') throw new TypeError('Invalid ID')
  if (!/^[1-9][0-9]*$/.test(String(value))) throw new TypeError('Invalid ID')
  const n = Number(value)
  if (!Number.isSafeInteger(n) || n > 2147483647) throw new TypeError('Invalid ID')
  return n
}
export function makeScope(serverKey, ownerId) {
  const url = new URL(serverKey)
  if (!['https:', 'http:'].includes(url.protocol) || url.username || url.password || url.search || url.hash) {
    throw new TypeError('Invalid service namespace')
  }
  return Object.freeze({
    serverKey: `${url.origin}${url.pathname.replace(/\/+$/, '')}`,
    ownerId: ownerId === GUEST ? GUEST : String(positiveId(ownerId)),
  })
}
export const scopeKey = (scope) => [scope.serverKey, scope.ownerId]
export const sameScope = (a, b) => !!a && !!b && a.serverKey === b.serverKey && a.ownerId === b.ownerId
const text = (v, max = MAX_TEXT) => typeof v === 'string' ? v.slice(0, max) : ''
const number = (v) => typeof v === 'number' && Number.isFinite(v) && v >= 0 ? v : 0
const boundedArray = (v, max) => {
  if (!Array.isArray(v) || v.length > max) throw new TypeError('Invalid or oversized list')
  return v
}
export function cleanTrack(track) {
  if (!track || typeof track !== 'object') throw new TypeError('Invalid track')
  // Deliberately exclude playable/VIP, filename (server API may supply URL), media tickets,
  // cover URLs, arbitrary raw response fields, private account metadata and any token.
  return { id: positiveId(track.id), title: text(track.title), artist: text(track.artist),
    album: text(track.album), duration: number(track.duration) }
}
export function cleanFavorites(items) {
  const result = [], seen = new Set()
  for (const item of boundedArray(items, MAX_TRACKS)) {
    const track = cleanTrack(item)
    if (seen.has(track.id)) continue
    seen.add(track.id); result.push(track)
  }
  return result
}
export function cleanPlaylists(items) {
  const result = [], seen = new Set()
  let total = 0
  for (const item of boundedArray(items, MAX_PLAYLISTS)) {
    const id = positiveId(item.id)
    if (seen.has(id)) throw new TypeError('Duplicate playlist')
    seen.add(id)
    const tracks = boundedArray(item.tracks, MAX_TRACKS).map(cleanTrack)
    total += tracks.length
    if (total > MAX_TRACKS) throw new TypeError('Oversized playlist tracks')
    // Array order is the authoritative returned order; repeated tracks remain distinct entries.
    result.push({ id, name: text(item.name), description: text(item.description),
      kind: item.kind === 'favorite' ? 'favorite' : 'owned', tracks })
  }
  return result
}
export const emptySnapshot = () => ({ favorites: [], playlists: [], favoritesAt: 0, playlistsAt: 0, downloads: [] })
const aborted = () => new DOMException('Library session changed', 'AbortError')
const request = (r) => new Promise((resolve, reject) => {
  r.onsuccess = () => resolve(r.result)
  r.onerror = () => reject(r.error || new Error('IndexedDB request failed'))
})
const complete = (tx) => new Promise((resolve, reject) => {
  tx.oncomplete = () => resolve()
  tx.onabort = () => reject(tx.error || aborted())
  tx.onerror = () => {} // onabort settles the promise; avoid suppressing the default abort
})

export class LocalLibraryStore {
  constructor(factory = globalThis.indexedDB, name = DB_NAME) {
    this.factory = factory; this.name = name; this.db = null; this.opening = null
  }
  async open() {
    if (this.db) return this.db
    if (this.opening) return this.opening
    if (!this.factory) throw new Error('IndexedDB unavailable')
    this.opening = new Promise((resolve, reject) => {
      const r = this.factory.open(this.name, DB_VERSION)
      let settled = false
      r.onupgradeneeded = () => {
        const db = r.result
        for (const name of STORES) if (!db.objectStoreNames.contains(name)) {
          db.createObjectStore(name, { keyPath: ['serverKey', 'ownerId'] })
        }
      }
      r.onblocked = () => { settled = true; reject(new Error('IndexedDB migration blocked')) }
      r.onerror = () => { settled = true; reject(r.error || new Error('IndexedDB open failed')) }
      r.onsuccess = () => {
        const db = r.result
        if (settled) { db.close(); return }
        db.onversionchange = () => { db.close(); if (this.db === db) this.db = null }
        this.db = db; resolve(db)
      }
    }).finally(() => { this.opening = null })
    return this.opening
  }
  close() { this.db?.close(); this.db = null }
  async transaction(names, mode, guard, signal, work) {
    const assertCurrent = () => { if (signal?.aborted || (guard && !guard())) throw aborted() }
    assertCurrent()
    const db = await this.open()
    assertCurrent()
    const tx = db.transaction(names, mode)
    const done = complete(tx)
    // Attach rejection handler before any request awaits to prevent unhandled rejections.
    done.catch(() => {})
    const stop = () => { try { tx.abort() } catch { /* already completed */ } }
    signal?.addEventListener('abort', stop, { once: true })
    try {
      assertCurrent()
      const result = await work(tx, assertCurrent)
      assertCurrent()
      await done
      assertCurrent()
      return result
    } catch (error) {
      stop(); await done.catch(() => {})
      throw error
    } finally { signal?.removeEventListener('abort', stop) }
  }
  async read(scope, { guard, signal, grant = null } = {}) {
    const key = scopeKey(scope)
    return this.transaction(STORES, 'readonly', guard, signal, async (tx, check) => {
      const [profile, snapshot, downloads] = await Promise.all(STORES.map(n => request(tx.objectStore(n).get(key))))
      check()
      if (grant && profile?.grant !== grant) return null
      const safe = emptySnapshot()
      if (snapshot) {
        safe.favorites = cleanFavorites(snapshot.favorites)
        safe.playlists = cleanPlaylists(snapshot.playlists)
        safe.favoritesAt = number(snapshot.favoritesAt)
        safe.playlistsAt = number(snapshot.playlistsAt)
      }
      if (downloads) safe.downloads = boundedArray(downloads.items, MAX_DOWNLOADS).map(sanitizeDownload)
      return safe
    })
  }
  async readDownloads(scope, { guard, signal } = {}) {
    return this.transaction(['downloads'], 'readonly', guard, signal, async (tx, check) => {
      const row = await request(tx.objectStore('downloads').get(scopeKey(scope)))
      check()
      return row ? boundedArray(row.items, MAX_DOWNLOADS).map(sanitizeDownload) : []
    })
  }
  async replace(scope, section, items, { startedAt, guard, signal } = {}) {
    if (!['favorites', 'playlists'].includes(section)) throw new TypeError('Unknown section')
    if (!Number.isSafeInteger(startedAt) || startedAt <= 0) throw new TypeError('Invalid revision')
    const clean = section === 'favorites' ? cleanFavorites(items) : cleanPlaylists(items)
    const at = `${section}At`
    return this.transaction(['snapshots'], 'readwrite', guard, signal, async (tx, check) => {
      const store = tx.objectStore('snapshots'), old = await request(store.get(scopeKey(scope)))
      check()
      if ((old?.[at] || 0) > startedAt) return false // reject a late older same-account refresh
      const data = old || { ...scope, favorites: [], playlists: [], favoritesAt: 0, playlistsAt: 0 }
      data[section] = clean; data[at] = startedAt
      await request(store.put(data)); check(); return true
    })
  }
  async addDownload(scope, item, { guard, signal } = {}) {
    const clean = sanitizeDownload(item)
    return this.transaction(['downloads'], 'readwrite', guard, signal, async (tx, check) => {
      const store = tx.objectStore('downloads'), row = await request(store.get(scopeKey(scope)))
      check()
      const items = (row?.items || []).filter(i => i.downloadId !== clean.downloadId)
      items.unshift(clean)
      await request(store.put({ ...scope, items: items.slice(0, MAX_DOWNLOADS) })); check()
    })
  }
  async grant(scope, grant, { guard, signal } = {}) {
    if (scope.ownerId === GUEST || typeof grant !== 'string' || !grant) throw new TypeError('Invalid grant')
    return this.transaction(['profiles'], 'readwrite', guard, signal, async (tx, check) => {
      check(); await request(tx.objectStore('profiles').put({ ...scope, grant })); check()
    })
  }
  async purge(scope, { guard, signal } = {}) {
    return this.transaction(STORES, 'readwrite', guard, signal, async (tx, check) => {
      check(); await Promise.all(STORES.map(n => request(tx.objectStore(n).delete(scopeKey(scope))))); check()
    })
  }
}
function sanitizeDownload(item) {
  const track = cleanTrack(item.track)
  const id = text(item.downloadId, 128)
  if (!id || !Number.isSafeInteger(item.startedAt) || item.startedAt <= 0) throw new TypeError('Invalid download')
  // A browser-triggered download is not proof of persistence or offline availability.
  let filename = text(item.filename, 255)
  if (filename.includes('/') || filename.includes('\\') || filename.includes('?') || filename.includes(':')) filename = ''
  return { downloadId: id, track, filename, startedAt: item.startedAt, state: 'initiated' }
}
