// 仅独立试听入口启用限量播放和首次夜雨展示。
export function isPreviewHost(host) {
  return host === 'quiet-tide.localhost:18473' || host === 'quiet-tide.localhost:18475'
}
