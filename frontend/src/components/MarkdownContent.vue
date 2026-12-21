<script setup>
/**
 * MarkdownContent —— 法律文档 / 后台预览共用的安全 Markdown 展示
 */
import { computed } from 'vue'
import { renderMarkdown } from '@/utils/markdown'

const props = defineProps({
  markdown: { type: String, default: '' },
  html: { type: String, default: '' },
})

const content = computed(() => props.html || renderMarkdown(props.markdown))
</script>

<template>
  <div class="markdown-body" v-html="content" />
</template>

<style scoped>
.markdown-body {
  color: var(--n-text-muted);
  font-size: var(--n-text-base);
  line-height: var(--n-leading-loose);
  overflow-wrap: anywhere;
}

.markdown-body :deep(h2),
.markdown-body :deep(h3),
.markdown-body :deep(h4) {
  margin: 1.2em 0 0.65em;
  color: var(--n-text);
  font-weight: var(--n-weight-semibold);
  line-height: 1.35;
}

.markdown-body :deep(h2) {
  font-size: var(--n-text-lg);
}

.markdown-body :deep(h3) {
  font-size: var(--n-text-md);
}

.markdown-body :deep(h4) {
  font-size: var(--n-text-base);
}

.markdown-body :deep(p) {
  margin: 0 0 var(--n-space-3);
}

.markdown-body :deep(p:last-child),
.markdown-body :deep(ul:last-child),
.markdown-body :deep(ol:last-child),
.markdown-body :deep(blockquote:last-child),
.markdown-body :deep(.md-table-wrap:last-child) {
  margin-bottom: 0;
}

.markdown-body :deep(strong) {
  color: var(--n-text);
  font-weight: var(--n-weight-bold);
  text-decoration: underline;
  text-underline-offset: 3px;
  text-decoration-color: var(--n-accent-line);
}

.markdown-body :deep(a) {
  color: var(--n-accent-strong);
  text-decoration: none;
  border-bottom: 1px solid var(--n-accent-line);
}

.markdown-body :deep(a:hover) {
  color: var(--n-accent);
}

.markdown-body :deep(ul),
.markdown-body :deep(ol) {
  margin: var(--n-space-3) 0;
  padding-left: 1.35em;
}

.markdown-body :deep(li) {
  margin: 0.35em 0;
}

.markdown-body :deep(li::marker) {
  color: var(--n-accent);
}

.markdown-body :deep(blockquote) {
  margin: var(--n-space-4) 0;
  padding: var(--n-space-3) var(--n-space-4);
  border: 1px solid var(--n-accent-line);
  border-left: 3px solid var(--n-accent);
  border-radius: var(--n-radius);
  background: var(--n-accent-soft);
  color: var(--n-text);
}

.markdown-body :deep(blockquote p) {
  margin: 0;
}

.markdown-body :deep(hr) {
  margin: var(--n-space-5) 0;
  border: 0;
  border-top: 1px solid var(--n-line);
}

.markdown-body :deep(.md-table-wrap) {
  margin: var(--n-space-4) 0;
  overflow-x: auto;
  border: 1px solid var(--n-line);
  border-radius: var(--n-radius);
  background: var(--n-surface);
}

.markdown-body :deep(table) {
  width: 100%;
  min-width: 640px;
  border-collapse: collapse;
  font-size: var(--n-text-sm);
  line-height: var(--n-leading-normal);
}

.markdown-body :deep(th),
.markdown-body :deep(td) {
  padding: var(--n-space-3) var(--n-space-4);
  border-bottom: 1px solid var(--n-line-subtle);
  text-align: left;
  vertical-align: top;
}

.markdown-body :deep(th) {
  background: var(--n-accent-soft);
  color: var(--n-text);
  font-weight: var(--n-weight-semibold);
  white-space: nowrap;
}

.markdown-body :deep(tbody tr:last-child td) {
  border-bottom: none;
}
</style>
