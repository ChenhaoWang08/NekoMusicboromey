/** Session-scoped local library. Identity is verified by the current server, never by the cache. */
import { GUEST, LocalLibraryStore, emptySnapshot, makeScope, cleanTrack } from './store.js'

const sections = ['favorites', 'playlists']
const abort = () => new DOMException('Library session changed', 'AbortError')
const isAbort = (e) => e?.name === 'AbortError'
const newId = () => globalThis.crypto.randomUUID()

export class LocalProfileController {
  constructor({ serverKey, api, store = new LocalLibraryStore(), storage = globalThis.localStorage,
    getToken, hasAuthHint = () => false, clock = Date.now, id = newId, onChange = () => {}, onRemoteSync = () => {} }) {
    this.serverKey = makeScope(serverKey, GUEST).serverKey
    this.prefix = `neko.lfml.v1:${this.serverKey}:`
    this.api = api; this.store = store; this.storage = storage; this.getToken = getToken
    this.hasAuthHint = hasAuthHint; this.clock = clock; this.id = id; this.onChange = onChange; this.onRemoteSync = onRemoteSync
    this.session = null; this.lastToken = undefined; this.version = 0; this.active = false
    this.downloadRead = 0; this.localRead = 0; this.transition = null; this.loginPromise = null; this.displayedPointer = null
    this.state = { mode: 'pending', data: emptySnapshot(), error: '', busy: false, version: 0 }
  }
  get pointerKey() { return `${this.prefix}retained` }
  get nonceKey() { return `${this.prefix}logout` }
  revisionKey(section) { return `${this.prefix}revision:${section}` }
  get(key) { try { return this.storage.getItem(key) } catch { return null } }
  set(key, value) { try { this.storage.setItem(key, value); return true } catch { return false } }
  remove(key) { try { this.storage.removeItem(key); return this.storage.getItem(key) === null } catch { return false } }
  publish(patch) { this.state = { ...this.state, ...patch }; this.onChange(this.state) }
  disposeSession() {
    this.session?.aborter.abort(); this.session = null; this.localRead++; this.loginPromise = null
  }
  clearView(mode = 'pending') {
    this.version++; this.displayedPointer = null
    this.publish({ version: this.version, mode, data: emptySnapshot(), error: '', busy: false })
  }
  // The token is used only in memory, compared against the existing auth store, never written by LFML.
  current(s) {
    return this.active && !!s && s === this.session && !s.aborter.signal.aborted &&
      this.getToken() === s.token && !this.transition
  }
  captureRequest() { return this.current(this.session) ? this.session : null }
  capture() { const s = this.captureRequest(); return s?.scope ? s : null }
  canUseDisplayedLibrary() {
    if (this.state.mode === 'online') return !!this.capture()
    if (this.getToken() || this.hasAuthHint() || this.transition) return false
    return this.state.mode === 'guest' || (this.state.mode === 'retained' && !!this.displayedPointer && this.displayedPointer === this.get(this.pointerKey))
  }
  captureDownload() { return { token: this.getToken(), version: this.version, session: this.capture(), mode: this.state.mode, pointer: this.get(this.pointerKey) } }
  downloadCurrent(ticket) {
    return !!ticket && this.getToken() === ticket.token && this.version === ticket.version && !this.transition &&
      (!!ticket.token || (ticket.mode === this.state.mode && ticket.pointer === this.get(this.pointerKey) && !this.hasAuthHint()))
  }
  context(s, extraGuard = () => true) {
    return { token: s.token, ownerId: s.scope?.ownerId, signal: s.aborter.signal, guard: () => this.current(s) && extraGuard() }
  }
  async start() { this.active = true; return this.refreshIdentity() }
  stop() { this.active = false; this.disposeSession(); this.clearView(); this.store.close() }
  async refreshIdentity() {
    if (!this.active) return
    const token = this.getToken() || null
    if (this.transition) {
      // The initiator clears credentials synchronously after beginLogout(). A new login wins.
      if (token && token !== this.transition.token) this.transition = null
      else return
    }
    if (token === this.lastToken && token && this.session && this.current(this.session)) {
      if (this.loginPromise) return this.loginPromise
      if (this.session.scope) return
      // Previous identity verification failed; retry only on the caller's next event.
    }
    if (token === null && this.lastToken === null) return this.restoreLocal()
    this.disposeSession(); this.lastToken = token; this.clearView()
    if (!token) return this.restoreLocal()
    // No retained view or pending logout from a preceding account can survive a new login.
    if (!this.remove(this.pointerKey) || !this.remove(this.nonceKey)) {
      this.publish({ mode: 'blocked', error: 'storage' }); return
    }
    const s = { token, scope: null, aborter: new AbortController(), jobs: new Map(),
      seen: new Map([...sections, 'downloads'].map(key => [key, this.get(this.revisionKey(key))])),
      revisions: new Map(), latest: new Map(), refreshed: new Map(), failed: new Set() }
    this.session = s
    const run = (async () => {
      try {
        const owner = await this.api.verify(this.context(s))
        if (!this.current(s)) return
        s.scope = makeScope(this.serverKey, owner)
        let data = emptySnapshot()
        try { data = await this.store.read(s.scope, this.context(s)) }
        catch (e) { if (isAbort(e)) return; this.publish({ error: 'storage' }) }
        if (!this.current(s)) return
        // 持久化的写入顺序与本次会话的刷新时间分开，避免系统时钟回拨后旧快照长期胜出。
        for (const section of sections) {
          const at = data[section + 'At']
          if (Number.isSafeInteger(at) && at > (s.latest.get(section) || 0)) s.latest.set(section, at)
        }
        this.publish({ mode: 'online', data })
        // Independent, atomically replaced sections; an incomplete playlist refresh cannot wipe favorites.
        await this.syncAll(s)
        if (this.current(s)) await this.refreshDownloads(s)
      } catch (e) {
        if (this.current(s) && !isAbort(e)) this.publish({ mode: 'blocked', error: 'verify' })
      }
    })()
    this.loginPromise = run
    try { await run } finally { if (this.loginPromise === run) this.loginPromise = null }
  }
  async restoreLocal() {
    const read = ++this.localRead
    this.displayedPointer = null
    const raw = this.get(this.pointerKey)
    if (this.getToken() || this.hasAuthHint() || this.transition) {
      this.publish({ mode: 'pending', data: emptySnapshot(), error: '', busy: false }); return
    }
    let pointer = null
    try { pointer = raw ? JSON.parse(raw) : null } catch { /* malformed, fail closed */ }
    const valid = () => this.active && read === this.localRead && !this.getToken() && !this.hasAuthHint() &&
      !this.transition && this.get(this.pointerKey) === raw
    // Immediately remove old data while a new pointer is verified (cross-tab switch/revoke).
    this.publish({ mode: 'pending', data: emptySnapshot(), error: '', busy: false })
    try {
      if (!pointer || typeof pointer.grant !== 'string' || !pointer.grant) {
        const guest = makeScope(this.serverKey, GUEST)
        const data = await this.store.read(guest, { guard: valid })
        if (valid()) this.publish({ mode: 'guest', data }); return
      }
      const scope = makeScope(this.serverKey, pointer.ownerId)
      if (scope.ownerId === GUEST) throw new Error('Invalid retained owner')
      const data = await this.store.read(scope, { guard: valid, grant: pointer.grant })
      if (valid()) { this.displayedPointer = data ? raw : null; this.publish({ mode: data ? 'retained' : 'guest', data: data || emptySnapshot() }) }
    } catch (e) {
      if (valid() && !isAbort(e)) this.publish({ mode: 'guest', data: emptySnapshot(), error: 'storage' })
    }
  }
  async syncAll(s = this.capture()) {
    if (!s || !this.current(s)) return false
    // No concurrent large playlist and favorites snapshots on the same tab.
    const a = await this.sync('favorites', s)
    const b = await this.sync('playlists', s)
    return a && b
  }
  async refreshIfStale(maxAge = 120_000) {
    await this.refreshIdentity()
    const s = this.capture()
    if (!s) return
    for (const section of sections) {
      const last = s.refreshed.get(section)
      const age = this.clock() - last
      const missed = s.seen.get(section) !== this.get(this.revisionKey(section))
      if (missed || s.failed.has(section) || last == null || age < 0 || age > maxAge) await this.sync(section, s)
    }
    await this.refreshDownloads(s)
  }
  async refreshDownloads(s = this.capture()) {
    if (!this.current(s) || !s.scope) return
    const revision = this.get(this.revisionKey('downloads'))
    if (revision === s.seen.get('downloads')) return
    try {
      await this.readDownloads(s.scope, s, () => this.current(s), revision)
    } catch (error) {
      if (this.current(s) && !isAbort(error)) this.publish({ error: 'storage' })
    }
  }
  async readDownloads(scope, session, guard, revision) {
    const read = ++this.downloadRead
    const options = { guard, signal: session?.aborter.signal }
    const downloads = await this.store.readDownloads(scope, options)
    if (!guard() || read !== this.downloadRead) return
    session?.seen.set('downloads', revision)
    this.publish({ data: { ...this.state.data, downloads } })
  }
  async sync(section, s = this.capture()) {
    if (!sections.includes(section) || !s?.scope || !this.current(s)) return false
    if (s.jobs.has(section)) return s.jobs.get(section)
    const run = (async () => {
      this.publish({ busy: true })
      try {
        // If a confirmed mutation happened during a request, discard the stale result and reread.
        for (let attempt = 0; attempt < 3; attempt++) {
          if (!this.current(s)) return false
          const revision = this.get(this.revisionKey(section))
          const localRevision = s.revisions.get(section) || 0
          const startedAt = Math.max(this.clock(), (s.latest.get(section) || 0) + 1)
          s.latest.set(section, startedAt)
          const sameRevision = () => this.get(this.revisionKey(section)) === revision &&
            (s.revisions.get(section) || 0) === localRevision
          const ctx = this.context(s)
          const items = await this.api[section](ctx)
          if (!this.current(s)) return false
          if (!sameRevision()) continue
          let replaced
          try { replaced = await this.store.replace(s.scope, section, items, { ...this.context(s, sameRevision), startedAt }) }
          catch (e) { if (isAbort(e) && this.current(s) && !sameRevision()) continue; throw e }
          if (!this.current(s)) return false
          if (!sameRevision()) continue
          const data = await this.store.read(s.scope, this.context(s))
          // 回读期间也可能确认新写入。当前标签的 confirmedMutation 会在本任务结束后重读。
          if (!this.current(s) || (s.revisions.get(section) || 0) !== localRevision) return false
          if (!sameRevision()) continue
          // 其他分区可能已经在回读期间完成写入，不能用整份旧快照替换当前视图。
          const at = section + 'At'
          s.latest.set(section, Math.max(startedAt, data[at]))
          // 其他标签已有更新的写入顺序。只重新读取云端，绝不重放业务写入。
          if (replaced === false) continue
          const remote = s.seen.get(section) !== revision
          s.seen.set(section, revision)
          s.refreshed.set(section, this.clock())
          s.failed.delete(section)
          this.publish({ data: { ...this.state.data, [section]: data[section], [at]: data[at] },
            error: s.failed.size ? 'sync' : '' })
          if (remote && this.current(s)) this.onRemoteSync(section)
          return true
        }
        s.failed.add(section)
        if (this.current(s)) this.publish({ error: 'stale' })
      } catch (e) {
        if (this.current(s) && !isAbort(e)) {
          if (e.status === 401 || e.status === 403) {
            // Never convert revocation into an offline-login bypass.
            this.remove(this.pointerKey); this.disposeSession(); this.clearView('blocked')
            this.publish({ error: 'verify' })
          } else { s.failed.add(section); this.publish({ error: 'sync' }) }
        }
      }
      return false
    })()
    s.jobs.set(section, run)
    try { return await run } finally {
      if (s.jobs.get(section) === run) s.jobs.delete(section)
      if (this.current(s)) this.publish({ busy: s.jobs.size > 0 })
    }
  }
  async confirmedMutation(section, s) {
    if (!sections.includes(section) || !this.current(s)) return false
    if (!s.scope && this.loginPromise) await this.loginPromise
    if (!this.current(s) || !s.scope) return false
    s.revisions.set(section, (s.revisions.get(section) || 0) + 1)
    const revision = this.id()
    if (this.set(this.revisionKey(section), revision)) s.seen.set(section, revision)
    // Wait for an in-flight refresh to settle and then ensure a fresh read for the committed mutation.
    if (s.jobs.has(section)) await s.jobs.get(section)
    return this.sync(section, s)
  }
  async recordDownload(ticket, track, filename) {
    if (!this.downloadCurrent(ticket)) return false
    const session = ticket.session || (ticket.token ? this.capture() : null)
    const scope = session?.scope || (!ticket.token && ticket.mode === 'guest' ? makeScope(this.serverKey, GUEST) : null)
    if (!scope || (ticket.token && !this.current(session))) return false
    const guard = () => this.downloadCurrent(ticket) && (!ticket.token || this.current(session))
    try {
      await this.store.addDownload(scope, { downloadId: this.id(), track: cleanTrack(track), filename,
        startedAt: this.clock(), state: 'initiated' }, { guard, signal: session?.aborter.signal })
      if (guard()) {
        // 只广播随机版本号，不把曲目信息、文件名或账号写入共享通知。
        const key = this.revisionKey('downloads')
        const revision = this.id()
        const saved = this.set(key, revision)
        await this.readDownloads(scope, session, guard, saved ? revision : this.get(key))
      }
      return true
    } catch (e) { if (guard() && !isAbort(e)) this.publish({ error: 'storage' }); return false }
  }
  /** Must be called before existing code clears token and invokes NekoAuth logout. No network wait. */
  beginLogout(keep) {
    const token = this.getToken() || null, s = this.capture()
    const ticket = { token, scope: s?.scope || null, requestedKeep: !!keep, keep: !!keep && !!s?.scope, nonce: this.id() }
    // A missing/unwritable pointer fails closed. Never persist token in ticket storage.
    const cleared = this.remove(this.pointerKey)
    const wroteNonce = this.set(this.nonceKey, ticket.nonce)
    ticket.storageOK = cleared && wroteNonce
    ticket.keep = ticket.keep && ticket.storageOK
    this.transition = ticket; this.disposeSession(); this.clearView('pending')
    return ticket
  }
  async finishLogout(ticket) {
    const valid = () => this.active && this.transition === ticket && !this.getToken() &&
      this.get(this.nonceKey) === ticket.nonce
    let ok = false
    try {
      if (!ticket.storageOK || !valid()) {
        // Even if the local pointer cannot be removed, try to invalidate its IDB grant.
        if (!ticket.keep && ticket.scope && this.transition === ticket && !this.getToken()) {
          await this.store.purge(ticket.scope, { guard: () => this.transition === ticket && !this.getToken() })
        }
        return false
      }
      if (ticket.scope) {
        if (ticket.keep) {
          const grant = this.id()
          await this.store.grant(ticket.scope, grant, { guard: valid })
          if (!valid()) return false
          ok = this.set(this.pointerKey, JSON.stringify({ ownerId: ticket.scope.ownerId, grant }))
        } else { await this.store.purge(ticket.scope, { guard: valid }); ok = valid() }
      } else ok = !ticket.requestedKeep && !ticket.token && valid()
      return ok
    } catch { return false }
    finally {
      if (this.transition === ticket) {
        this.transition = null; this.lastToken = undefined
        if (this.get(this.nonceKey) === ticket.nonce) {
          if (!ok) this.remove(this.pointerKey)
          this.remove(this.nonceKey)
        }
        await this.refreshIdentity()
        if (!ok && !this.getToken()) this.publish({ error: 'storage' })
      }
    }
  }
  /** Explicitly forget the displayed retained library; no cloud writes. */
  async forgetRetained() {
    if (this.getToken() || this.state.mode !== 'retained') return false
    let pointer
    try { pointer = JSON.parse(this.get(this.pointerKey)) } catch { return false }
    this.clearView('pending')
    if (!pointer) return false
    const removed = this.remove(this.pointerKey)
    const scope = makeScope(this.serverKey, pointer.ownerId)
    const raw = this.get(this.pointerKey)
    const guard = () => !this.getToken() && this.get(this.pointerKey) === raw
    let ok = false
    try { await this.store.purge(scope, { guard }); ok = removed }
    catch { /* hidden by default even if storage cleanup failed */ }
    await this.restoreLocal()
    if (!ok) this.publish({ error: 'storage' })
    return ok
  }
}
