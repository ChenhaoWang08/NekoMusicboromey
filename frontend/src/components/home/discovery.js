import { computed, ref } from 'vue'

/** 保留服务端顺序，不把不可播放项加入播放队列。 */
export function tracks(items, daily = false) {
  const seen = new Set()
  const result = []
  for (const item of items) {
    const id = daily ? item?.musicId : item?.id
    if (!/^[1-9]\d*$/.test(String(id)) || item.playable === false || seen.has(String(id))) continue
    seen.add(String(id))
    result.push({ ...item, id })
  }
  return result
}

export function artwork(playlist) {
  const urls = Array.isArray(playlist.coverUrls) ? playlist.coverUrls : []
  const valid = [...new Set(urls.filter(url => typeof url === 'string' && url.trim()))]
  if (valid.length >= 4) return valid.slice(0, 4)
  return [valid[0] || playlist.firstMusicCover || '']
}

export function durationText(seconds) {
  const n = Math.floor(Number(seconds))
  return Number.isFinite(n) && n > 0 ? Math.floor(n / 60) + ':' + String(n % 60).padStart(2, '0') : ''
}

/** 只允许最后一次请求提交结果。切换身份、离开页面或改选歌单时废弃旧响应。 */
export function requestSlot() {
  let active
  function cancel() {
    active?.abort()
    active = undefined
  }
  function start() {
    cancel()
    active = new AbortController()
    return active.signal
  }
  return { start, cancel }
}

export async function requestMusic(url, signal, token = null, guestRetry = false) {
  const get = auth => fetch(url, {
    signal,
    ...(guestRetry && { cache: 'no-store' }),
    headers: auth ? { Authorization: auth } : {},
  })
  let res = await get(token)
  if (guestRetry && token && res.status === 401 && !signal.aborted) res = await get(null)
  if (!res.ok) throw new Error('HTTP ' + res.status)
  const body = await res.json()
  if (!body.success) throw new Error('音乐接口返回失败')
  return body
}

const toTrack = ({ id, title, artist, album, duration, coverUrl }) =>
  ({ id, title, artist, album, duration, coverPath: coverUrl })

/** 网络、身份与播放器沿用应用实例；组件卸载时统一释放请求。 */
export function createDiscovery({ api, getToken, musicCoverUrl, resolveCoverPath, playTracks, playTrackInList, toast, t }) {
  function songs(items, daily = false) {
    return tracks(items, daily).map(item => ({ ...item, coverUrl: musicCoverUrl(item) }))
  }

  const lifetime = new AbortController()
  const personal = requestSlot()
  const quickPlay = requestSlot()
  const ranking = ref([])
  const latest = ref([])
  const daily = ref([])
  const playlists = ref([])
  const personalized = ref(false)
  const pending = ref({})
  const failed = ref({})
  const playingId = ref(null)
  let identity
  let signal

  // 各栏独立请求，刷新时保留同一身份下原有内容。
  async function load(key, path, signal, token, apply) {
    if (pending.value[key]) return
    pending.value[key] = true
    failed.value[key] = false
    try {
      const body = await requestMusic(api(path), signal, token, key === 'playlists')
      if (signal.aborted || (token !== undefined && token !== getToken())) return
      if (!Array.isArray(body.data)) throw new Error('缺少列表')
      apply(body)
    } catch {
      if (!signal.aborted) failed.value[key] = true
    } finally {
      if (!signal.aborted) pending.value[key] = false
    }
  }

  function loadPublic(key) {
    const list = key === 'ranking' ? ranking : latest
    return load(key, 'music/' + key, lifetime.signal, undefined, body => { list.value = songs(body.data) })
  }

  function loadPlaylists(refresh = true) {
    const query = (refresh ? 'refresh=true&' : '') + 't=' + Date.now()
    return load('playlists', 'playlists/recommended?' + query, signal, identity, body => {
      playlists.value = body.data.filter(p => p?.id && p.name).slice(0, 12).map(p => ({
        id: p.id, name: p.name, description: p.reason || p.creator?.nickname || p.description,
        covers: artwork(p).map(url => url ? resolveCoverPath(url) : ''),
      }))
      personalized.value = body.personalized === true
    })
  }

  function stopQuickPlay() {
    quickPlay.cancel()
    playingId.value = null
  }

  function syncIdentity() {
    const token = getToken()
    if (token === identity) return
    identity = token
    signal = personal.start()
    stopQuickPlay()
    daily.value = []
    playlists.value = []
    personalized.value = false
    pending.value.daily = pending.value.playlists = false
    failed.value.daily = false
    if (token) {
      load('daily', 'user/recommendations/daily', signal, token, body => { daily.value = songs(body.data, true) })
    }
    loadPlaylists(false)
  }

  function playSong(item, list) {
    stopQuickPlay()
    playTrackInList(toTrack(item), list.map(toTrack))
  }

  function playHero() {
    stopQuickPlay()
    const list = daily.value.length ? daily.value : ranking.value
    if (list.length) playTracks(list.map(toTrack), 0)
  }

  async function playPlaylist(id) {
    if (playingId.value === id) return
    const token = getToken()
    const request = quickPlay.start()
    playingId.value = id
    try {
      const body = await requestMusic(api('user/playlist/music/' + encodeURIComponent(id)), request, token)
      if (request.aborted || token !== getToken()) return
      const list = songs(body.musicList || [])
      if (!list.length) return toast.warning(t('playlistDetail.emptyWarning'))
      playTracks(list.map(toTrack), 0)
    } catch {
      if (!request.aborted) toast.error(t('playlistDetail.loadFailed'))
    } finally {
      if (!request.aborted) playingId.value = null
    }
  }

  function dispose() {
    lifetime.abort()
    personal.cancel()
    quickPlay.cancel()
  }

  return {
    hot: computed(() => ranking.value.slice(0, 6)),
    recent: computed(() => latest.value.slice(0, 12)),
    hero: computed(() => daily.value[0] || ranking.value[0]),
    hasDaily: computed(() => daily.value.length > 0),
    playlists, personalized, pending, failed, playingId, loadPublic, loadPlaylists,
    playSong, playHero, playPlaylist, dispose, syncIdentity,
  }
}
