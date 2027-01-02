<script setup>
/**
 * LegalDocumentView —— 隐私政策 / 用户协议统一展示页
 *
 * 内容完全来自公开接口 `GET /api/legal/documents`，页面只负责按当前语言选择译文、
 * 生成目录并渲染 Markdown；后台修改后全端同步更新。
 */
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import { replaceUrlSafely } from '@/utils/routerHistory'
import { t, useI18n } from '@/i18n'
import NIcon from '@/icons/NIcon.vue'
import { NButton, NCard, NSpinner, NTag } from '@/ui'
import { PageShell, AmbientBackdrop } from '@/layouts'
import MarkdownContent from '@/components/MarkdownContent.vue'
import { fetchLegalDocuments, formatLegalDate, selectLegalTranslation } from '@/api/legal'
import { splitMarkdownSections } from '@/utils/markdown'

const props = defineProps({
  docType: {
    type: String,
    default: 'privacy_policy',
    validator: (value) => ['privacy_policy', 'user_agreement'].includes(value),
  },
})

const { locale } = useI18n()

const loading = ref(true)
const error = ref('')
const bundle = ref(null)
const activeId = ref('')

const isTerms = computed(() => props.docType === 'user_agreement')
const eyebrow = computed(() => (isTerms.value ? t('legal.termsEyebrow') : t('legal.privacyEyebrow')))

const currentDocument = computed(() => {
  if (!bundle.value) return null
  return isTerms.value ? bundle.value.userAgreement : bundle.value.privacyPolicy
})

const selected = computed(() => selectLegalTranslation(currentDocument.value, locale.value))
const translation = computed(() => selected.value.translation)
const translationFallback = computed(
  () => Boolean(selected.value.locale && selected.value.locale !== locale.value),
)

const parsed = computed(() => splitMarkdownSections(typeof translation.value?.content === 'string' ? translation.value.content : ''))
const sections = computed(() => parsed.value.sections)
const toc = computed(() =>
  sections.value.filter((item) => item.title).map((item) => ({ id: item.id, label: item.title })),
)

const dateTags = computed(() => {
  const doc = currentDocument.value
  if (!doc) return []
  const items = []
  if (doc.publishedAt) {
    items.push(`${t('legal.published')} ${formatLegalDate(doc.publishedAt, locale.value)}`)
  }
  if (doc.updatedAt) {
    items.push(`${t('legal.updated')} ${formatLegalDate(doc.updatedAt, locale.value)}`)
  }
  if (doc.effectiveAt) {
    items.push(`${t('legal.effective')} ${formatLegalDate(doc.effectiveAt, locale.value)}`)
  }
  return items
})

/* ===== 目录：滚动高亮（scroll-spy）+ 点击平滑滚动 ===== */
function headerHeight() {
  const raw = getComputedStyle(document.documentElement).getPropertyValue('--app-header-h')
  const appEl = document.getElementById('app')
  const value = appEl ? getComputedStyle(appEl).getPropertyValue('--app-header-h') : raw
  return parseFloat(value) || 64
}

let spyLocked = false
let unlockTimer = null

function unlockSpy() {
  spyLocked = false
  if (unlockTimer) {
    clearTimeout(unlockTimer)
    unlockTimer = null
  }
}

function scrollTo(id) {
  const el = document.getElementById(id)
  if (!el) return
  activeId.value = id
  spyLocked = true
  if (unlockTimer) clearTimeout(unlockTimer)
  unlockTimer = setTimeout(unlockSpy, 800)
  const reduce = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches
  el.scrollIntoView({ behavior: reduce ? 'auto' : 'smooth', block: 'start' })
  replaceUrlSafely(`#${id}`)
}

function onScroll() {
  if (spyLocked || !toc.value.length) return
  let current = toc.value[0].id
  for (const item of toc.value) {
    const el = document.getElementById(item.id)
    if (el && el.getBoundingClientRect().top <= headerHeight() + 16) {
      current = item.id
    }
  }
  activeId.value = current
}

async function loadDocument() {
  loading.value = true
  error.value = ''
  try {
    bundle.value = await fetchLegalDocuments()
    await nextTick()
    activeId.value = toc.value[0]?.id || ''
  } catch (e) {
    error.value = [401, 403, 404, 429].includes(e.status) ? 'HTTP ' + e.status : t('common.networkError')
    bundle.value = null
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  window.addEventListener('scroll', onScroll, { passive: true })
  loadDocument()
})

onUnmounted(() => {
  window.removeEventListener('scroll', onScroll)
  if (unlockTimer) clearTimeout(unlockTimer)
})
</script>

<template>
  <AmbientBackdrop />

  <PageShell width="xwide">
    <div class="doc" :data-scroll-pending="loading || undefined">
      <aside v-if="toc.length" class="doc__toc" :aria-label="$t('legal.tocAria')">
        <p class="doc__toc-title">{{ $t('legal.tocTitle') }}</p>
        <nav class="doc__toc-nav">
          <a
            v-for="item in toc"
            :key="item.id"
            :href="`#${item.id}`"
            class="doc__toc-link"
            :class="{ 'doc__toc-link--active': activeId === item.id }"
            @click.prevent="scrollTo(item.id)"
          >
            {{ item.label }}
          </a>
        </nav>
      </aside>

      <div class="doc__main">
        <NCard v-if="loading" pad="lg" class="block">
          <NSpinner center :label="$t('legal.loading')" />
          <p class="state-text">{{ $t('legal.loading') }}</p>
        </NCard>

        <NCard v-else-if="error" role="alert" pad="lg" class="block">
          <p class="state-title">
            <NIcon name="triangle-alert" :size="18" />
            {{ $t('legal.loadFailed') }}
          </p>
          <p class="state-detail">{{ error }}</p>
          <NButton variant="primary" icon="refresh" @click="loadDocument">
            {{ $t('legal.retry') }}
          </NButton>
        </NCard>

        <NCard v-else-if="!currentDocument || typeof translation?.content !== 'string' || !translation.content.trim()" role="alert" pad="lg" class="block">
          <p class="state-title">
            <NIcon name="triangle-alert" :size="18" />
            {{ $t('legal.loadFailed') }}
          </p>
          <NButton variant="primary" icon="refresh" @click="loadDocument">
            {{ $t('legal.retry') }}
          </NButton>
        </NCard>

        <template v-else>
          <NCard pad="lg" class="block hero">
            <p class="hero__eyebrow">{{ eyebrow }}</p>
            <h1 class="hero__title">{{ translation.title }}</h1>
            <p v-if="translation.summary" class="hero__sub">{{ translation.summary }}</p>
            <div v-if="dateTags.length" class="hero__meta">
              <NTag v-for="tag in dateTags" :key="tag" size="sm">{{ tag }}</NTag>
            </div>
            <p v-if="translationFallback" class="fallback-note">
              <NIcon name="info" :size="15" />
              <span>{{ $t('legal.fallbackNotice') }}</span>
            </p>
          </NCard>

          <NCard v-if="parsed.preambleHtml" pad="lg" class="block">
            <MarkdownContent :html="parsed.preambleHtml" />
          </NCard>

          <NCard
            v-for="section in sections"
            :id="section.id"
            :key="section.id"
            pad="lg"
            class="block"
          >
            <h2 v-if="section.title" class="block__title">{{ section.title }}</h2>
            <MarkdownContent :html="section.html" />
          </NCard>
        </template>
      </div>
    </div>
  </PageShell>
</template>

<style scoped>
.block {
  margin-bottom: var(--n-space-4);
  scroll-margin-top: calc(var(--app-header-h, var(--n-header-height)) + var(--n-space-4));
}

.block__title {
  margin: 0 0 var(--n-space-4);
  color: var(--n-text);
  font-size: var(--n-text-lg);
  font-weight: var(--n-weight-semibold);
  letter-spacing: -0.01em;
}

.hero__eyebrow {
  margin: 0 0 var(--n-space-3);
  color: var(--n-accent-strong);
  font-size: var(--n-text-xs);
  font-weight: var(--n-weight-bold);
  letter-spacing: 0.14em;
  text-transform: uppercase;
}

.hero__title {
  margin: 0 0 var(--n-space-3);
  font-size: clamp(1.9rem, 4.5vw, 2.8rem);
  font-weight: var(--n-weight-bold);
  line-height: 1.08;
  letter-spacing: -0.03em;
  background: var(--n-gradient-text);
  -webkit-background-clip: text;
  background-clip: text;
  -webkit-text-fill-color: transparent;
}

.hero__sub {
  max-width: 760px;
  margin: 0;
  color: var(--n-text-muted);
  line-height: var(--n-leading-loose);
}

.hero__meta {
  display: flex;
  flex-wrap: wrap;
  gap: var(--n-space-2);
  margin-top: var(--n-space-5);
}

.fallback-note {
  display: flex;
  align-items: center;
  gap: var(--n-space-2);
  margin: var(--n-space-4) 0 0;
  color: var(--n-text-faint);
  font-size: var(--n-text-sm);
}

.state-text {
  margin: var(--n-space-2) 0 0;
  text-align: center;
  color: var(--n-text-muted);
  font-size: var(--n-text-sm);
}

.state-title {
  display: flex;
  align-items: center;
  gap: var(--n-space-2);
  margin: 0 0 var(--n-space-3);
  color: var(--n-text);
  font-weight: var(--n-weight-semibold);
}

.state-detail {
  margin: 0 0 var(--n-space-4);
  color: var(--n-text-muted);
  font-size: var(--n-text-sm);
}

/* ===== 布局：正文 + 目录侧栏 ===== */
.doc {
  display: flex;
  flex-direction: column;
  gap: var(--n-space-5);
}

.doc__toc {
  order: -1;
}

.doc__main {
  order: 1;
  min-width: 0;
}

.doc__toc-title {
  margin: 0 0 var(--n-space-3);
  color: var(--n-text-faint);
  font-size: var(--n-text-xs);
  font-weight: var(--n-weight-bold);
  letter-spacing: 0.14em;
  text-transform: uppercase;
}

.doc__toc-nav {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.doc__toc-link {
  display: block;
  padding: var(--n-space-2) var(--n-space-3);
  border-radius: var(--n-radius-xs);
  color: var(--n-text-faint);
  font-size: var(--n-text-sm);
  line-height: var(--n-leading-normal);
  transition:
    color var(--n-duration-fast) var(--n-ease),
    background var(--n-duration-fast) var(--n-ease);
}

@media (hover: hover) {
  .doc__toc-link:hover {
    color: var(--n-text-muted);
    background: var(--n-surface-soft);
  }
}

.doc__toc-link--active {
  color: var(--n-accent-strong);
  background: var(--n-accent-soft);
}

@media (min-width: 1024px) {
  .doc {
    flex-direction: row;
    justify-content: center;
    align-items: flex-start;
    gap: clamp(32px, 4vw, 56px);
  }

  .doc__main {
    order: 1;
    flex: 1 1 auto;
    max-width: 1100px;
  }

  .doc__toc {
    order: 2;
    flex: 0 0 240px;
    position: sticky;
    top: calc(var(--app-header-h, var(--n-header-height)) + var(--n-space-5));
    max-height: calc(100dvh - var(--app-header-h, var(--n-header-height)) - var(--n-space-10));
    overflow-y: auto;
  }
}
</style>
