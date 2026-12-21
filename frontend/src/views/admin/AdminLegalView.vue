<template>
  <div class="subpage">
    <header class="subpage__head">
      <div>
        <h1 class="subpage__title">隐私与协议</h1>
        <p class="subpage__desc">
          标题、摘要、日期和正文统一在一个输入框里维护；通过语言选择器切换语言，仍然共用同一个输入框，
          各语言分别保存到数据库。保存后公开接口立即更新，CDN 缓存最长约 1 分钟后完成全网刷新。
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

      <section class="panel">
        <div class="toolbar">
          <div class="locale-picker">
            <span class="field__label">编辑语言</span>
            <NSelect
              v-model="activeLocale"
              :options="languageOptions"
              aria-label="编辑语言"
              :disabled="saving"
            />
          </div>
          <p class="toolbar__hint">
            使用同一份文档格式：顶部 <code>---</code> 之间填写
            <code>title</code>、<code>summary</code>、<code>publishedAt</code>、<code>updatedAt</code>、<code>effectiveAt</code>，
            下方直接写 Markdown 正文。切换语言只会切换这一个输入框的内容。
          </p>
        </div>

        <label class="field">
          <span class="field__label">
            {{ activeType === 'privacy_policy' ? '隐私政策' : '用户协议' }}
            · {{ localeName(activeLocale) }}
            <span class="field__hint">元信息 + Markdown 正文</span>
          </span>
          <NInput
            :model-value="currentRaw"
            textarea
            :rows="28"
            :disabled="saving"
            :placeholder="placeholder"
            @update:model-value="onDraftInput"
          />
        </label>

        <div v-if="currentParsed.ok" class="meta-strip">
          <NTag size="sm">标题：{{ currentParsed.value.title }}</NTag>
          <NTag v-if="currentParsed.value.publishedAt" size="sm">
            发布：{{ currentParsed.value.publishedAt }}
          </NTag>
          <NTag v-if="currentParsed.value.updatedAt" size="sm">
            更新：{{ currentParsed.value.updatedAt }}
          </NTag>
          <NTag v-if="currentParsed.value.effectiveAt" size="sm">
            生效：{{ currentParsed.value.effectiveAt }}
          </NTag>
        </div>
        <p v-else class="parse-error">
          <NIcon name="triangle-alert" :size="16" />
          {{ currentParsed.error }}
        </p>
      </section>

      <section class="preview">
        <div class="preview__head">
          <span class="preview__title">实时预览</span>
          <NTag size="sm">{{ localeName(activeLocale) }}</NTag>
        </div>
        <div v-if="currentParsed.ok" class="preview__card">
          <p class="preview__eyebrow">
            {{ activeType === 'privacy_policy' ? '隐私政策' : '用户协议' }}
          </p>
          <h2 class="preview__heading">{{ currentParsed.value.title }}</h2>
          <p v-if="currentParsed.value.summary" class="preview__summary">
            {{ currentParsed.value.summary }}
          </p>
          <div class="preview__body">
            <MarkdownContent :markdown="currentParsed.value.content" />
          </div>
        </div>
        <div v-else class="preview__card preview__card--error">
          <p>{{ currentParsed.error }}</p>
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
import { NButton, NInput, NSelect, NSpinner, NTag } from '@/ui'
import MarkdownContent from '@/components/MarkdownContent.vue'
import {
  fetchAdminLegalDocuments,
  saveAdminLegalDocuments,
} from '@/api/legal.js'
import {
  serializeLegalDocument,
  tryParseLegalDocument,
} from '@/utils/legalDocumentFormat.js'

const TYPE_META = [
  { key: 'privacy_policy', label: '隐私政策' },
  { key: 'user_agreement', label: '用户协议' },
]
const LOCALES = ['zh-CN', 'zh-TW', 'zh-HK', 'en', 'ja', 'ko']
const PLACEHOLDER = `---
title: 文档标题
summary: 摘要
publishedAt: 2026-06-20
updatedAt: 2026-11-08
effectiveAt: 2026-11-08
---

## 正文标题

在这里编写 Markdown 正文。`

const router = useRouter()
const toast = useToast()

const loading = ref(false)
const saving = ref(false)
const loadError = ref('')
const activeType = ref('privacy_policy')
const activeLocale = ref('zh-CN')
const locales = ref(LOCALES)
const documents = reactive({})
const drafts = reactive({})
const baseline = ref('')
const placeholder = PLACEHOLDER

const draftKey = (type, locale) => `${type}|${locale}`

const currentKey = computed(() => draftKey(activeType.value, activeLocale.value))
const currentRaw = computed(() => drafts[currentKey.value] ?? '')
const currentParsed = computed(() => tryParseLegalDocument(currentRaw.value))

const languageOptions = computed(() =>
  locales.value.map((tag) => {
    const raw = drafts[draftKey(activeType.value, tag)]
    const parsed = raw ? tryParseLegalDocument(raw) : null
    const configured = Boolean(parsed?.ok)
    return {
      value: tag,
      label: localeName(tag),
      description: configured ? '已配置' : '未配置',
    }
  }),
)

function emptyTranslation() {
  return { title: '', summary: '', content: '' }
}

function normalizeBundle(bundle) {
  const source = Array.isArray(bundle?.documents) ? bundle.documents : []
  const nextDocs = {}
  const nextDrafts = {}
  const localeList = locales.value.length ? locales.value : LOCALES
  for (const meta of TYPE_META) {
    const found = source.find((item) => item.type === meta.key) || {}
    const translations = {}
    const doc = {
      type: meta.key,
      publishedAt: found.publishedAt || '',
      updatedAt: found.updatedAt || '',
      effectiveAt: found.effectiveAt || '',
      translations,
    }
    for (const tag of localeList) {
      const item = found.translations?.[tag]
      translations[tag] = item
        ? { title: item.title || '', summary: item.summary || '', content: item.content || '' }
        : emptyTranslation()
      const configured = Boolean(
        translations[tag].title.trim() || translations[tag].content.trim(),
      )
      nextDrafts[draftKey(meta.key, tag)] = configured
        ? serializeLegalDocument(doc, translations[tag])
        : ''
    }
    nextDocs[meta.key] = doc
  }
  return { docs: nextDocs, drafts: nextDrafts }
}

function onDraftInput(value) {
  drafts[currentKey.value] = value ?? ''
  const parsed = tryParseLegalDocument(value)
  if (parsed.ok) {
    const doc = documents[activeType.value]
    if (doc) {
      doc.publishedAt = parsed.value.publishedAt
      doc.updatedAt = parsed.value.updatedAt
      doc.effectiveAt = parsed.value.effectiveAt
    }
  }
}

function buildPayload() {
  const documentsPayload = []
  const errors = []
  const localeList = locales.value.length ? locales.value : LOCALES

  for (const meta of TYPE_META) {
    const doc = documents[meta.key] || {}
    const translations = {}
    const dates = {
      publishedAt: doc.publishedAt || '',
      updatedAt: doc.updatedAt || '',
      effectiveAt: doc.effectiveAt || '',
    }
    for (const tag of localeList) {
      const raw = drafts[draftKey(meta.key, tag)]
      if (raw === undefined || !String(raw).trim()) continue
      const parsed = tryParseLegalDocument(raw)
      if (!parsed.ok) {
        errors.push({ type: meta.key, locale: tag, message: parsed.error })
        continue
      }
      if (!dates.publishedAt && parsed.value.publishedAt) dates.publishedAt = parsed.value.publishedAt
      if (!dates.updatedAt && parsed.value.updatedAt) dates.updatedAt = parsed.value.updatedAt
      if (!dates.effectiveAt && parsed.value.effectiveAt) dates.effectiveAt = parsed.value.effectiveAt
      translations[tag] = {
        title: parsed.value.title,
        summary: parsed.value.summary,
        content: parsed.value.content,
      }
    }
    documentsPayload.push({
      type: meta.key,
      ...dates,
      translations,
    })
  }
  return { documents: documentsPayload, errors }
}

const hasChanges = computed(
  () => JSON.stringify(buildPayload().documents) !== baseline.value,
)

function validatePayload(payload) {
  if (payload.errors.length) {
    const first = payload.errors[0]
    activeType.value = first.type
    activeLocale.value = first.locale
    toast.error(`${localeName(first.locale)}：${first.message}`)
    return false
  }

  let filled = 0
  for (const doc of payload.documents) {
    for (const [tag, item] of Object.entries(doc.translations || {})) {
      filled++
      if (item.content.length > 512 * 1024) {
        activeType.value = doc.type
        activeLocale.value = tag
        toast.error(`${localeName(tag)}：正文不能超过 512 KB`)
        return false
      }
      if (item.summary.length > 1000) {
        activeType.value = doc.type
        activeLocale.value = tag
        toast.error(`${localeName(tag)}：摘要不能超过 1000 个字符`)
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
      if (!locales.value.includes(activeLocale.value)) {
        activeLocale.value = locales.value[0]
      }
    }
    const normalized = normalizeBundle(data)
    Object.keys(documents).forEach((key) => delete documents[key])
    Object.keys(drafts).forEach((key) => delete drafts[key])
    Object.assign(documents, normalized.docs)
    Object.assign(drafts, normalized.drafts)
    baseline.value = JSON.stringify(buildPayload().documents)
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
  const payload = buildPayload()
  if (!validatePayload(payload)) return

  const previous = JSON.parse(baseline.value || '[]')
  const changed = payload.documents.filter((doc, index) => {
    const before = previous.find((item) => item.type === doc.type) || previous[index]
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
  max-width: 78ch;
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

.tabs {
  display: flex;
  flex-wrap: wrap;
  gap: var(--n-space-2);
  margin-bottom: var(--n-space-4);
}

.tab {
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

.tab--active {
  border-color: var(--n-accent-line);
  background: var(--n-accent-soft);
  color: var(--n-accent-strong);
  font-weight: var(--n-weight-semibold);
}

.panel {
  display: flex;
  flex-direction: column;
  gap: var(--n-space-4);
  padding: var(--n-space-5);
  border: 1px solid var(--n-line);
  border-radius: var(--n-radius-lg);
  background: var(--n-surface);
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: var(--n-space-4);
  padding-bottom: var(--n-space-4);
  border-bottom: 1px solid var(--n-line-subtle);
}

.locale-picker {
  display: flex;
  flex-direction: column;
  gap: var(--n-space-2);
  min-width: 220px;
  flex: 0 0 auto;
}

.toolbar__hint {
  flex: 1 1 320px;
  margin: 0;
  color: var(--n-text-faint);
  font-size: var(--n-text-xs);
  line-height: var(--n-leading-normal);
}

.toolbar__hint code {
  padding: 1px 5px;
  border-radius: 4px;
  background: var(--n-surface-soft);
  color: var(--n-text-muted);
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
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

.meta-strip {
  display: flex;
  flex-wrap: wrap;
  gap: var(--n-space-2);
}

.parse-error {
  display: flex;
  align-items: center;
  gap: var(--n-space-2);
  margin: 0;
  color: #ffb3b3;
  font-size: var(--n-text-sm);
}

.preview {
  margin-top: var(--n-space-5);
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
  padding: var(--n-space-5);
  border: 1px solid var(--n-line);
  border-radius: var(--n-radius-lg);
  background: var(--n-surface);
}

.preview__card--error {
  color: #ffb3b3;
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
</style>
