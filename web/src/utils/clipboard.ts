// 复制到剪贴板 (F107, 搬 SRC/web/src/utils/clipboard.js 的机制)。
//
// 不能只用 navigator.clipboard：它只在安全上下文（https 或 localhost）里存在。
// 本仓的验收链包含 http://127.0.0.1 之外的裸 IP + 明文 http，
// 那时 navigator.clipboard 整个是 undefined，直接抛 TypeError —— 而邀约链接是整套邀请流程唯一的产物，
// 复制不出来邀请就走不下去，且界面还谎称「已复制」。
// 退路必须是 http 页面上浏览器唯一还给的通道：临时 textarea + select + document.execCommand('copy')。
// 返回 true/false 而不是抛：调用方要做的事只有「提示成功」与「提示手动复制」两条。

/** lib.dom 谎称 clipboard 恒有 —— http 裸 IP (非安全上下文) 下整个 undefined, 这里把运行时真值还给类型 */
export function clipboardApi(): Clipboard | undefined {
  return navigator.clipboard
}

/** 选不中的元素 execCommand 会安静返回 false，所以只能挪出视口，不能用 display:none / visibility:hidden */
export function legacyCopy(text: string): boolean {
  if (typeof document === 'undefined' || typeof document.execCommand !== 'function') return false
  const ta = document.createElement('textarea')
  ta.value = text
  ta.setAttribute('readonly', '')
  ta.style.position = 'fixed'
  ta.style.top = '-9999px'
  ta.style.opacity = '0'
  document.body.appendChild(ta)
  try {
    ta.select()
    ta.setSelectionRange(0, text.length) // iOS 上 select() 单独不够
    return document.execCommand('copy')
  } catch {
    return false
  } finally {
    document.body.removeChild(ta)
  }
}

export async function copyText(text: string | undefined): Promise<boolean> {
  const s = String(text ?? '')
  if (!s) return false
  const clip = clipboardApi()
  if (clip?.writeText) {
    try {
      await clip.writeText(s)
      return true
    } catch {
      // 权限被拒不是判失败，继续走退路
    }
  }
  return legacyCopy(s)
}

/** SRC `SupplierInvite.vue:52-55` 那一支的说话方式：真复制不了才这么说，且把链接选中让这句话能被执行 */
export const COPY_FAIL_MSG = '复制失败，链接已选中，请按 Ctrl/⌘+C'
