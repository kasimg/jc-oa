import { reactive } from 'vue'

export type ToastKind = 'ok' | 'err' | 'warn' | 'info'

export interface Toast {
  id: number
  msg: string
  kind: ToastKind
}

// 刻意不做成 Pinia store：它没有需要被别处读取的状态，一个模块级响应式数组就够了
// (借鉴 SRC/web/src/stores/toast.js:1-21)
export const toasts = reactive<Toast[]>([])
let seq = 0

/** 弹一条提示。err/warn 停留 2 倍时长——那是用户需要读完的信息，而不是一句「已保存」 */
export function toast(msg: string, kind: ToastKind = 'ok', ms = 3200): number {
  const id = ++seq
  toasts.push({ id, msg, kind })
  setTimeout(() => dismiss(id), kind === 'err' || kind === 'warn' ? ms * 2 : ms)
  return id
}

export function dismiss(id: number): void {
  const i = toasts.findIndex((t) => t.id === id)
  if (i >= 0) toasts.splice(i, 1)
}

/** 清空全部提示 (登出清残留 toast): 本模块是模块级单例跨登录存活, 旧会话的提示不该挂到换号后 */
export function clearToasts(): void {
  toasts.splice(0, toasts.length)
}

/**
 * 读面失败提示门面: 读调用成功静默 (页面已有数据态), 失败取 Error.message 弹 err。
 * 与 submitWithToast 同源, 新建页面不再手写 catch + toast (A10 手写基线只减不增)。
 */
export async function readWithToast(act: () => Promise<unknown>, fallback: string): Promise<boolean> {
  try {
    await act()
    return true
  } catch (e) {
    toast(e instanceof Error && e.message ? e.message : fallback, 'err')
    return false
  }
}

/**
 * 写操作唯一出口门面 (2026-10-20 拷问定稿刀2): 页面写动作一律经它收尾 ——
 * 成功弹 okMsg、失败必弹 err (取 Error.message)，漏 catch 静默吞错在结构上不可能发生。
 * okMsg 传空串 = 成功刻意静默 (行内即时回显类动作，如开关切换)，失败照样响。
 * 返回 boolean 供调用方决定关窗/刷新 (true = 成功)。
 */
export async function submitWithToast(act: () => Promise<unknown>, okMsg: string): Promise<boolean> {
  try {
    await act()
  } catch (e) {
    toast(e instanceof Error && e.message ? e.message : '操作失败，请稍后重试', 'err')
    return false
  }
  if (okMsg) toast(okMsg)
  return true
}
