import { onMounted, onUnmounted } from 'vue'
import API_CONFIG from '@/config/apiConfig.js'
import { getToken } from '@/utils/userStore.js'
import { musicCoverUrl, resolveCoverPath } from '@/utils/coverImage'
import { t } from '@/i18n'
import { useToast } from '@/composables/useToast'
import { playTracks, playTrackInList } from '@/composables/usePlaybackBridge'
import { createDiscovery } from './discovery.js'

export function useDiscovery() {
  const state = createDiscovery({
    api: path => API_CONFIG.BASE_URL + '/api/' + path,
    getToken, musicCoverUrl, resolveCoverPath, playTracks, playTrackInList, toast: useToast(), t,
  })
  onMounted(() => {
    window.addEventListener('storage', state.syncIdentity)
    state.loadPublic('ranking')
    state.loadPublic('latest')
    state.syncIdentity()
  })
  onUnmounted(() => {
    window.removeEventListener('storage', state.syncIdentity)
    state.dispose()
  })
  return state
}
