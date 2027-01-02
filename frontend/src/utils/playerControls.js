// 播放页和底栏都只在非交互区域响应空格。
export function isPlaybackShortcut(event) {
  if (event.code !== 'Space' || event.defaultPrevented || event.repeat || event.isComposing ||
      event.ctrlKey || event.metaKey || event.altKey || event.shiftKey) return false
  return !event.target?.closest?.('input,textarea,select,button,a,summary,[contenteditable],[role="button"],[role="slider"],[role="textbox"],[role="menuitem"],[role="combobox"]')
}

export function playerGain(master, channel = 1) {
  return Math.max(0, Math.min(1, master * channel || 0))
}

// 只收拢当前面板的焦点，避免覆盖上层确认框的按键。
export function cycleFocus(event, root) {
  if (event.key !== 'Tab' || !root) return
  const controls = [...root.querySelectorAll('button,input,select,textarea,a[href],[tabindex]')]
    .filter(el => el.tabIndex >= 0 && !el.disabled && !el.closest('[inert]') && el.getClientRects().length)
  const edge = event.shiftKey ? controls[0] : controls.at(-1)
  if (!root.contains(document.activeElement) || document.activeElement === edge || document.activeElement === root) {
    event.preventDefault()
    ;(event.shiftKey ? controls.at(-1) : controls[0])?.focus()
  }
}
