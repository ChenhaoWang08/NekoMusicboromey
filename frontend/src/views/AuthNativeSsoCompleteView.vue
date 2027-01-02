<script setup>
/**
 * 原生客户端 SSO 回跳引导页。
 *
 * <p>后端先跳转到本页，再由浏览器打开客户端的自定义协议。这样 CDN 始终只处理
 * HTTPS Location，不依赖其是否允许直接重定向到 `nekomusic://`。</p>
 */
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { replaceUrlSafely } from '@/utils/routerHistory.js'
import NIcon from '@/icons/NIcon.vue'
import { NButton, NCard } from '@/ui'
import { AmbientBackdrop, PageShell } from '@/layouts'

const handoff = ref('')
const client = ref('')
const attempted = ref(false)

const clientName = computed(() => (client.value === 'android' ? 'Android' : 'PC'))
const deepLink = computed(() => {
  if (!handoff.value) return ''
  return `nekomusic://sso/complete?handoff=${encodeURIComponent(handoff.value)}`
})

const router = useRouter()
let timer
function cancelLaunch() {
  window.clearTimeout(timer)
  timer = undefined
}

function openClient() {
  cancelLaunch()
  if (!deepLink.value) return
  attempted.value = true
  try {
    window.location.assign(deepLink.value)
  } catch {
    // 外部协议被浏览器拦截时留在本站，保留两个手动入口。
  }
}

function onVisibilityChange() {
  if (document.hidden) cancelLaunch()
}

onBeforeUnmount(() => {
  cancelLaunch()
  window.removeEventListener('blur', cancelLaunch)
  window.removeEventListener('pagehide', cancelLaunch)
  document.removeEventListener('visibilitychange', onVisibilityChange)
  document.removeEventListener('pointerdown', cancelLaunch, true)
  document.removeEventListener('keydown', cancelLaunch, true)
})
onMounted(() => {
  const params = new URLSearchParams(window.location.search)
  handoff.value = params.get('handoff') || ''
  client.value = params.get('client') || ''
  // 立即清除地址栏的交接参数，同时更新路由器内部记录，保留前后导航。
  const path = '/sso/native-complete'
  if (window.location.search || window.location.hash) {
    replaceUrlSafely(path)
    void router.replace(path)
  }
  if (!handoff.value || document.hidden) return
  // 用户已接管页面时不能再弹出外部协议请求，恢复焦点也不自动重试。
  window.addEventListener('blur', cancelLaunch)
  window.addEventListener('pagehide', cancelLaunch)
  document.addEventListener('visibilitychange', onVisibilityChange)
  document.addEventListener('pointerdown', cancelLaunch, true)
  document.addEventListener('keydown', cancelLaunch, true)
  timer = window.setTimeout(openClient, 80)
})
</script>

<template>
  <AmbientBackdrop />

  <PageShell width="narrow" centered>
    <NCard pad="lg" class="native-sso">
      <template v-if="handoff">
        <h1 class="native-sso__title">{{ $t('m07.returning', { client: clientName }) }}</h1>
        <p class="native-sso__desc">
          {{ $t('m07.manual') }}
        </p>
        <div class="native-sso__actions">
          <NButton variant="primary" icon="external-link" @click="openClient">
            {{ $t(attempted ? 'm07.reopen' : 'm07.open') }}
          </NButton>
        </div>
      </template>

      <template v-else>
        <span class="native-sso__icon">
          <NIcon name="alert" :size="30" />
        </span>
        <h1 class="native-sso__title">{{ $t('m07.expired') }}</h1>
        <p class="native-sso__desc" role="alert">{{ $t('m07.again') }}</p>
      </template>
      <div class="native-sso__actions">
        <NButton variant="secondary" to="/" @click="cancelLaunch">{{ $t('download.backToWeb') }}</NButton>
      </div>
    </NCard>
  </PageShell>
</template>

<style scoped>
.native-sso {
  width: min(520px, 100%);
  padding: clamp(36px, 6vw, 56px) clamp(24px, 5vw, 42px);
  text-align: center;
}

.native-sso :deep(.n-spinner) {
  margin: 0 auto var(--n-space-5);
}

.native-sso__icon {
  display: inline-grid;
  place-items: center;
  width: 58px;
  height: 58px;
  margin-bottom: var(--n-space-4);
  border-radius: 50%;
  color: var(--n-danger);
  background: color-mix(in srgb, var(--n-danger) 12%, transparent);
}

.native-sso__title {
  margin: 0 0 var(--n-space-2);
  font-size: clamp(1.3rem, 3vw, 1.7rem);
  font-weight: var(--n-weight-bold);
}

.native-sso__desc {
  margin: 0;
  color: var(--n-text-muted);
  line-height: var(--n-leading-normal);
}

.native-sso__actions {
  display: flex;
  justify-content: center;
  margin-top: var(--n-space-7);
}
</style>
