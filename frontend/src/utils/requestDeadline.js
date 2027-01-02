// 兼容缺少 AbortSignal.timeout 的 WebView，截止时间覆盖响应正文读取。
export function requestDeadline(ms) {
  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), ms)
  return { signal: controller.signal, dispose: () => clearTimeout(timer) }
}
