/** Adapt the API contracts audited at upstream 622940c. All requests are fresh and scoped. */
import { cleanTrack, positiveId } from './store.js'

const abort = () => new DOMException('Library session changed', 'AbortError')
function ensure(guard, signal) { if (signal?.aborted || !guard()) throw abort() }
function list(body, field) {
  if (!Array.isArray(body[field])) throw new Error(`Incomplete ${field}`)
  if (body.hasMore === true || body.nextPage != null || body.nextCursor != null ||
      (Number.isSafeInteger(body.total) && body.total !== body[field].length)) {
    // Current upstream endpoints are unpaginated. Never silently treat a partial future page as full.
    throw new Error(`Incomplete/paginated ${field}; update API adapter`)
  }
  return body[field]
}
export function createLibraryApi(base, fetcher = (...args) => fetch(...args)) {
  const service = String(base).replace(/\/+$/, '')
  async function get(path, { token, guard, signal }) {
    ensure(guard, signal)
    if (!token) throw new Error('Verified session required')
    const requestSignal = typeof AbortSignal.any === 'function' && typeof AbortSignal.timeout === 'function'
      ? AbortSignal.any([signal, AbortSignal.timeout(15_000)]) : signal
    const res = await fetcher(`${service}${path}`, {
      method: 'GET', cache: 'no-store', credentials: 'include',
      headers: { Authorization: token }, signal: requestSignal,
    })
    ensure(guard, signal)
    if (!res.ok) throw Object.assign(new Error(`Library HTTP ${res.status}`), { status: res.status })
    const body = await res.json()
    ensure(guard, signal)
    if (body?.success !== true) throw new Error('Incomplete library response')
    return body
  }
  return {
    async verify(ctx) {
      const body = await get('/api/user/info', ctx)
      return positiveId(body?.data?.user?.id)
    },
    async favorites(ctx) {
      return list(await get('/api/user/favorites', ctx), 'favorites').map(cleanTrack)
    },
    async playlists(ctx) {
      const own = list(await get('/api/user/playlists', ctx), 'playlists')
      const saved = list(await get('/api/user/favorite-playlists', ctx), 'playlists')
      const result = new Map()
      // Serial reads keep background server and browser memory load bounded.
      for (const [kind, items] of [['owned', own], ['favorite', saved]]) {
        for (const p of items) {
          const id = positiveId(p.id)
          if (result.has(id)) continue
          const body = kind === 'owned'
            ? await get(`/api/user/playlist/music/${id}`, ctx)
            : await get(`/api/user/favorite-playlists/${id}`, ctx)
          const tracks = list(body, kind === 'owned' ? 'musicList' : 'music').map(cleanTrack)
          if (Number.isSafeInteger(p.musicCount) && p.musicCount !== tracks.length) {
            throw new Error('Playlist changed during snapshot; retry instead of saving a partial list')
          }
          result.set(id, { id, kind, name: p.name, description: p.description, tracks })
        }
      }
      ensure(ctx.guard, ctx.signal)
      return [...result.values()]
    },
  }
}
