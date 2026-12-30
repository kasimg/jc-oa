// 跳签+应用筛选单源 (样式统一 刀1): KpiStrip/ChartCard 的下钻都走它 ——
// 「点数字卡 → 切到业务签并带筛选」与「再点同一卡取消筛选」只在这一处实现;
// 页面只提供可写签 ref 与筛选值对象 (useListFilters.selects 与 FilterAside.selected 同吃)。
import type { Ref } from 'vue'

/** 跳转目标: pane = 目标签 key, patch = 写入筛选对象的补丁 (缺 = 只换签) */
export interface PaneJump {
  pane: string
  patch?: Record<string, string | string[]>
}

const blank = (v: string | string[] | undefined): string | string[] => (Array.isArray(v) ? [] : '')
const same = (a: unknown, b: unknown): boolean => JSON.stringify(a) === JSON.stringify(b)

export function usePaneJump<F extends Record<string, string | string[]>>(opts: {
  /** 当前签 key (可写) */
  pane: Ref<string>
  /** 页面筛选值 (reactive 对象, 补丁直接写入) */
  filters: F
}): { jump: (t: PaneJump) => void } {
  function jump(t: PaneJump): void {
    const patch = t.patch ?? {}
    const store = opts.filters as Record<string, unknown>
    const keys = Object.keys(patch)
    // 人已经在目标签且补丁值原样在位 = 这张卡筛过一次, 再点即取消 (清回空, 不换签)
    const on = keys.length > 0 && opts.pane.value === t.pane
      && keys.every((k) => same(store[k], patch[k]))
    if (on) {
      for (const k of keys) store[k] = blank(patch[k])
      return
    }
    for (const k of keys) store[k] = patch[k]
    opts.pane.value = t.pane
  }
  return { jump }
}
