/** srcset 优先于 src，回退时必须一并清除。默认图也加载失败时停止重试。 */
export function fallbackCover(image, fallback = '/logo.svg') {
  image.removeAttribute('srcset')
  if (image.getAttribute('src') !== fallback) image.src = fallback
}
