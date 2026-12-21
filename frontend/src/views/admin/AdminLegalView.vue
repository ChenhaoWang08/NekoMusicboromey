<template>
  <div class="subpage">
    <header class="subpage__head">
      <div>
        <h1 class="subpage__title">隐私与协议</h1>
        <p class="subpage__desc">
          全端统一从后端公开接口获取隐私政策与用户协议。保存后公开接口立即更新，
          CDN 缓存最长约 1 分钟后完成全网刷新。
        </p>
      </div>
      <div class="subpage__actions">
        <NButton variant="secondary" icon="rotate-ccw" :disabled="loading || saving" @click="loadDocuments">
          重新加载
        </NButton>
        <NButton
          variant="primary"
          icon="check"
          :disabled="loading || saving || !hasChanges"
          @click="saveDocuments"
        >
          保存修改
        </NButton>
      </div>
    </header>

    <p v-if="loadError" class="err">
      <NIcon name="triangle-alert" :size="16" />
      {{ loadError }}
    </p>

    <div v-if="loading" class="loading">
      <NSpinner center label="正在加载法律文档" />
    </div>

    <template v-else>
      <div class="tabs" role="tablist" aria-label="文档类型">
        <button
          v-for="item in TYPE_META"
          :key="item.key"
          type="button"
          role="tab"
          class="tab"
          :class="{ 'tab--active': activeType === item.key }"
          :aria-selected="activeType === item.key"
          @click="activeType = item.key"
        >
          {{ item.label }}
        </button>
      </div>

      <section v-if="currentDoc" class="panel">
        <div class="date-grid">
          <label class="field">
            <span class="field__label">发布日期</span>
            <NInput v-model="currentDoc.publishedAt" type="date" :disabled="saving" />
          </label>
          <label class="field">
            <span class="field__label">更新日期</span>
            <NInput v-model="currentDoc.updatedAt" type="date" :disabled="saving" />
          </label>
          <label class="field">
            <span class="field__label">生效日期</span>
            <NInput v-model="currentDoc.effectiveAt" type="date" :disabled="saving" />
          </label>
        </div>

        <div class="locale-tabs" role="tablist" aria-label="语言版本">
          <button
            v-for="tag in locales"
            :key="tag"
            type="button"
            role="tab"
            class="locale-tab"
            :class="{ 'locale-tab--active': activeLocale === tag }"
            :aria-selected="activeLocale === tag"
            @click="activeLocale = tag"
          >
            {{ localeName(tag) }}
            <NTag v-if="hasTranslation(tag)" size="sm" variant="success">已配置</NTag>
          </button>
        </div>

        <div v-if="currentTranslation" class="editor-grid">
          <div class="editor">
            <label class="field">
              <span class="field__label">标题（{{ localeName(activeLocale) }}）</span>
              <NInput v-model="currentTranslation.title" placeholder="文档标题" :disabled="saving" />
            </label>

            <label class="field">
              <span class="field__label">摘要</span>
              <NInput
                v-model="currentTranslation.summary"
                textarea
                :rows="2"
                placeholder="展示在标题下方的简短说明"
                :disabled="saving"
              />
            </label>

            <label class="field">
              <span class="field__label">
                正文（Markdown）
                <span class="field__hint">
                  支持 ## 标题、### 子标题、**加粗**、- 列表、&gt; 提示、Markdown 表格与链接
                </span>
              </span>
              <NInput
                v-model="currentTranslation.content"
                textarea
                :rows="26"
                placeholder="在这里粘贴或编写 Markdown 正文"
                :disabled="saving"
              />
            </label>
          </div>

          <div class="preview">
            <div class="preview__head">
              <span class="preview__title">实时预览</span>
              <NTag size="sm">{{ localeName(activeLocale) }}</NTag>
            </div>
            <div class="preview__card">
              <p class="preview__eyebrow">
                {{ activeType === 'privacy_policy' ? '隐私政策' : '用户协议' }}
              </p>
              <h2 class="preview__heading">
                {{ currentTranslation.title || '（未填写标题）' }}
              </h2>
              <p v-if="currentTranslation.summary" class="preview__summary">
                {{ currentTranslation.summary }}
              </p>
              <div class="preview__body">
                <MarkdownContent :markdown="currentTranslation.content" />
              </div>
            </div>
          </div>
        </div>
      </section>
    </template>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { localeName } from '@/i18n'
import { useToast } from '@/composables/useToast'
import NIcon from '@/icons/NIcon.vue'
import { NButton, NInput, NSpinner, NTag } from '@/ui'
import MarkdownContent from '@/components/MarkdownContent.vue'
import {
  fetchAdminLegalDocuments,
  saveAdminLegalDocuments,
} from '@/api/legal.js'

const TYPE_META = [
  { key: 'privacy_policy', label: '隐私政策' },
  { key: 'user_agreement', label: '用户协议' },
]
const LOCALES = ['zh-CN', 'zh-TW', 'zh-HK', 'en', 'ja', 'ko']

const router = useRouter()
const toast = useToast()

const loading = ref(false)
const saving = ref(false)
const loadError = ref('')
const activeType = ref('privacy_policy')
const activeLocale = ref('zh-CN')
const locales = ref(LOCALES)
const documents = reactive({})
const baseline = ref('')

const currentDoc = computed(() => documents[activeType.value] || null)
const currentTranslation = computed(
  () => currentDoc.value?.translations?.[activeLocale.value] || null,
)

function emptyTranslation() {
  return { title: '', summary: '', content: '' }
}

function normalizeBundle(bundle) {
  const source = Array.isArray(bundle?.documents) ? bundle.documents : []
  const next = {}
  for (const meta of TYPE_META) {
    const found = source.find((item) => item.type === meta.key) || {}
    const translations = {}
    for (const tag of LOCALES) {
      const item = found.translations?.[tag]
      translations[tag] = item
        ? { title: item.title || '', summary: item.summary || '', content: item.content || '' }
        : emptyTranslation()
    }
    next[meta.key] = {
      type: meta.key,
      publishedAt: found.publishedAt || '',
      updatedAt: found.updatedAt || '',
      effectiveAt: found.effectiveAt || '',
      translations,
    }
  }
  return next
}

function buildPayload() {
  return TYPE_META.map((meta) => {
    const doc = documents[meta.key]
    const translations = {}
    for (const tag of LOCALES) {
      const item = doc?.translations?.[tag]
      if (!item) continue
      const title = (item.title || '').trim()
      const content = item.content || ''
      if (!title && !content.trim()) continue
      translations[tag] = {
        title,
        summary: (item.summary || '').trim(),
        content,
      }
    }
    return {
      type: meta.key,
      publishedAt: doc?.publishedAt || '',
      updatedAt: doc?.updatedAt || '',
      effectiveAt: doc?.effectiveAt || '',
      translations,
    }
  })
}

const hasChanges = computed(() => JSON.stringify(buildPayload()) !== baseline.value)

function hasTranslation(tag) {
  const item = currentDoc.value?.translations?.[tag]
  return Boolean(item && (item.title?.trim() || item.content?.trim()))
}

function validatePayload(payload) {
  let filled = 0
  for (const doc of payload) {
    const label = doc.type === 'privacy_policy' ? '隐私政策' : '用户协议'
    for (const [tag, item] of Object.entries(doc.translations || {})) {
      filled++
      if (!item.title && !item.content.trim()) continue
      if (!item.title) {
        toast.error(`${label} / ${localeName(tag)}：标题不能为空`)
        activeType.value = doc.type
        activeLocale.value = tag
        return false
      }
      if (!item.content.trim()) {
        toast.error(`${label} / ${localeName(tag)}：正文不能为空`)
        activeType.value = doc.type
        activeLocale.value = tag
        return false
      }
      if (item.content.length > 512 * 1024) {
        toast.error(`${label} / ${localeName(tag)}：正文不能超过 512 KB`)
        activeType.value = doc.type
        activeLocale.value = tag
        return false
      }
      if (item.summary.length > 1000) {
        toast.error(`${label} / ${localeName(tag)}：摘要不能超过 1000 个字符`)
        activeType.value = doc.type
        activeLocale.value = tag
        return false
      }
    }
  }
  if (!filled) {
    toast.error('至少需要填写一个语言版本的文档')
    return false
  }
  return true
}

async function loadDocuments() {
  loadError.value = ''
  loading.value = true
  try {
    const data = await fetchAdminLegalDocuments()
    if (Array.isArray(data?.locales) && data.locales.length) {
      locales.value = data.locales
    }
    const next = normalizeBundle(data)
    Object.keys(documents).forEach((key) => delete documents[key])
    Object.assign(documents, next)
    baseline.value = JSON.stringify(buildPayload())
  } catch (e) {
    loadError.value = e.message || '加载法律文档失败'
    toast.error(loadError.value)
    if (!localStorage.getItem('userToken')) router.push('/admin/login')
  } finally {
    loading.value = false
  }
}

async function saveDocuments() {
  if (!hasChanges.value) return
  const nextPayload = buildPayload()
  if (!validatePayload(nextPayload)) return

  const previousPayload = JSON.parse(baseline.value || '[]')
  const changed = nextPayload.filter((doc, index) => {
    const before = previousPayload.find((item) => item.type === doc.type) || previousPayload[index]
    return JSON.stringify(doc) !== JSON.stringify(before)
  })
  if (!changed.length) return

  saving.value = true
  try {
    await saveAdminLegalDocuments(changed)
    toast.success('已保存，CDN 缓存将在约 1 分钟内更新')
    await loadDocuments()
  } catch (e) {
    toast.error(e.message || '保存法律文档失败')
  } finally {
    saving.value = false
  }
}

onMounted(async () => {
  const storedToken = localStorage.getItem('userToken')
  const storedAdminInfo = localStorage.getItem('adminInfo')
  if (!storedToken || !storedAdminInfo) {
    router.push('/admin/login')
    return
  }
  try {
    JSON.parse(storedAdminInfo)
  } catch {
    router.push('/admin/login')
    return
  }
  await loadDocuments()
})
</script>

<style scoped>
.subpage {
  width: 100%;
}

.subpage__head {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  justify-content: space-between;
  gap: var(--n-space-4);
  margin-bottom: var(--n-space-6);
}

.subpage__title {
  margin: 0 0 var(--n-space-1);
  font-size: clamp(1.25rem, 2.6vw, 1.6rem);
  font-weight: var(--n-weight-bold);
  letter-spacing: -0.02em;
  color: var(--n-text);
}

.subpage__desc {
  margin: 0;
  max-width: 72ch;
  color: var(--n-text-muted);
  font-size: var(--n-text-sm);
  line-height: var(--n-leading-normal);
}

.subpage__actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--n-space-3);
}

.err {
  display: flex;
  align-items: center;
  gap: var(--n-space-2);
  margin: 0 0 var(--n-space-5);
  padding: var(--n-space-3) var(--n-space-4);
  border: 1px solid rgba(255, 107, 107, 0.28);
  border-radius: var(--n-radius-control);
  background: var(--n-danger-soft);
  color: #ffb3b3;
  font-size: var(--n-text-sm);
}

.loading {
  padding: var(--n-space-8) 0;
}

.tabs,
.locale-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: var(--n-space-2);
  margin-bottom: var(--n-space-4);
}

.tab,
.locale-tab {
  display: inline-flex;
  align-items: center;
  gap: var(--n-space-2);
  padding: var(--n-space-2) var(--n-space-4);
  border: 1px solid var(--n-line);
  border-radius: var(--n-radius-control);
  background: var(--n-surface-soft);
  color: var(--n-text-muted);
  font: inherit;
  font-size: var(--n-text-sm);
  cursor: pointer;
  transition:
    color var(--n-duration-fast) var(--n-ease),
    border-color var(--n-duration-fast) var(--n-ease),
    background var(--n-duration-fast) var(--n-ease);
}

.tab--active,
.locale-tab--active {
  border-color: var(--n-accent-line);
  background: var(--n-accent-soft);
  color: var(--n-accent-strong);
  font-weight: var(--n-weight-semibold);
}

.panel {
  display: flex;
  flex-direction: column;
  gap: var(--n-space-4);
}

.date-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--n-space-4);
}

.field {
  display: flex;
  flex-direction: column;
  gap: var(--n-space-2);
}

.field__label {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--n-space-2);
  color: var(--n-text);
  font-size: var(--n-text-sm);
  font-weight: var(--n-weight-semibold);
}

.field__hint {
  color: var(--n-text-faint);
  font-size: var(--n-text-xs);
  font-weight: var(--n-weight-normal);
}

.editor-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: var(--n-space-5);
  align-items: start;
}

.editor {
  display: flex;
  flex-direction: column;
  gap: var(--n-space-4);
  min-width: 0;
}

.preview {
  min-width: 0;
  position: sticky;
  top: calc(var(--app-header-h, var(--n-header-height)) + var(--n-space-4));
}

.preview__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: var(--n-space-2);
}

.preview__title {
  color: var(--n-text-muted);
  font-size: var(--n-text-sm);
  font-weight: var(--n-weight-semibold);
}

.preview__card {
  max-height: 72dvh;
  overflow-y: auto;
  padding: var(--n-space-5);
  border: 1px solid var(--n-line);
  border-radius: var(--n-radius-lg);
  background: var(--n-surface);
}

.preview__eyebrow {
  margin: 0 0 var(--n-space-2);
  color: var(--n-accent-strong);
  font-size: var(--n-text-xs);
  font-weight: var(--n-weight-bold);
  letter-spacing: 0.12em;
}

.preview__heading {
  margin: 0 0 var(--n-space-2);
  color: var(--n-text);
  font-size: var(--n-text-xl);
  line-height: 1.25;
}

.preview__summary {
  margin: 0 0 var(--n-space-4);
  color: var(--n-text-muted);
  font-size: var(--n-text-sm);
  line-height: var(--n-leading-normal);
}

.preview__body {
  border-top: 1px solid var(--n-line-subtle);
  padding-top: var(--n-space-4);
}

@media (max-width: 1100px) {
  .editor-grid {
    grid-template-columns: 1fr;
  }

  .preview {
    position: static;
  }
}

@media (max-width: 720px) {
  .date-grid {
    grid-template-columns: 1fr;
  }
}
</style>
