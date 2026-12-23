import { computed, reactive, ref, watch } from 'vue'
import API_CONFIG from '../config/apiConfig.js'

async function search(endpoint, query, signal, getToken) {
  const headers = { 'Content-Type': 'application/json' }
  const token = endpoint === 'playlists' ? null : getToken()
  if (token) headers.Authorization = token

  const response = await fetch(`${API_CONFIG.BASE_URL}/api/${endpoint}/search`, {
    method: 'POST',
    headers,
    body: JSON.stringify({ query }),
    signal,
  })
  if (!response.ok) throw new Error(`搜索请求失败（HTTP ${response.status}）`)
  const data = await response.json()

  if (endpoint === 'music') {
    // 单曲正常未命中时，服务端返回 HTTP 200、success=false、results=null。
    if (Array.isArray(data.results)) return data.results
    if (data.success === false && data.results == null) return []
  } else if (endpoint === 'playlists') {
    if (data.success && Array.isArray(data.results)) return data.results
  } else if (data.success && typeof data.artist?.name === 'string') {
    const { name, musicCount, musicList } = data.artist
    const tracks = Array.isArray(musicList) ? musicList : []
    return {
      name: name.trim(),
      musicCount: typeof musicCount === 'number' && musicCount >= 0 ? musicCount : tracks.length,
      musicList: tracks,
    }
  }
  throw new Error('搜索响应格式异常')
}

const emptyArtist = () => ({ name: '', musicCount: 0, musicList: [] })

export function useSearchResults(searchQuery, getToken) {
  const musicResults = ref([])
  const playlistResults = ref([])
  const artistPayload = ref(emptyArtist())
  const status = reactive({ tracks: 'idle', playlists: 'idle', artist: 'idle' })
  const selectedTab = ref('')

  const hasAnyResults = computed(() =>
    Boolean(musicResults.value.length || playlistResults.value.length || artistPayload.value.name)
  )
  // 有单曲就先展示。没有单曲时，等其余分类有结果或全部结束再决定是否显示空态。
  const searchLoading = computed(() =>
    status.tracks === 'loading' || (!hasAnyResults.value && Object.values(status).includes('loading'))
  )
  const searchFailed = computed(() =>
    !hasAnyResults.value && !searchLoading.value && Object.values(status).includes('error')
  )
  const tab = computed(() => {
    if (selectedTab.value) return selectedTab.value
    if (musicResults.value.length) return 'tracks'
    if (playlistResults.value.length) return 'playlists'
    return artistPayload.value.name ? 'artist' : 'tracks'
  })

  watch(searchQuery, (query, _, onCleanup) => {
    musicResults.value = []
    playlistResults.value = []
    artistPayload.value = emptyArtist()
    selectedTab.value = ''
    if (!query || query === 'undefined') {
      status.tracks = 'idle'
      status.playlists = 'idle'
      status.artist = 'idle'
      return
    }

    // 每一轮独享信号。换词、清空或卸载都会使旧轮失效，包括再次搜索同一个词。
    const controller = new AbortController()
    const { signal } = controller
    onCleanup(() => controller.abort())

    async function load(key, endpoint, target) {
      status[key] = 'loading'
      try {
        const result = await search(endpoint, query, signal, getToken)
        if (signal.aborted) return
        target.value = result
        status[key] = 'done'
      } catch (error) {
        if (signal.aborted) return
        status[key] = 'error'
        console.error(`搜索失败（${key}）:`, error)
      }
    }

    load('tracks', 'music', musicResults)
    load('playlists', 'playlists', playlistResults)
    load('artist', 'artists', artistPayload)
  }, { immediate: true })

  return {
    musicResults, playlistResults, artistPayload, status, tab, selectedTab,
    hasAnyResults, searchLoading, searchFailed,
  }
}
