// 本地列表分页的组合式抽象 — 收敛各页「页码 + 每页条数 + 页数 + 当前页切片」重复逻辑
// rows 传 getter (如 () => filtered.value), 页数/切片随上游筛选排序自动重算
// rangeLabel 是 flowtodo/flowrec 的通用文案; 各页自有变体 (全角连接符/「第 0 条」等) 保留本地实现
import { computed, shallowRef } from 'vue'
import type { ComputedRef, Ref } from 'vue'

/**
 * 分页条页码槽 (TablePager 单源): 首末页 + 当前页前后各一页, 相邻两数断开的缝里插不可点省略号 '…'。
 * total 至少按 1 页算, cur 先 clamp 到 [1, total]; 换页/换每页条数后页码越界也不会产生空槽。
 */
export function pageSlots(total: number, cur: number): (number | '…')[] {
  const last = Math.max(1, total)
  const at = Math.min(Math.max(1, cur), last)
  const nums = [...new Set([1, at - 1, at, at + 1, last])]
    .filter((p) => p >= 1 && p <= last)
    .sort((a, b) => a - b)
  const out: (number | '…')[] = []
  nums.forEach((p, i) => {
    const prev = nums[i - 1]
    if (prev !== undefined && p - prev > 1) out.push('…')
    out.push(p)
  })
  return out
}

interface Pager<T> {
  page: Ref<number>
  pageSize: Ref<number>
  pageCount: ComputedRef<number>
  paged: ComputedRef<T[]>
  rangeLabel: ComputedRef<string>
  reset: () => void
}

/** 缺省每页 20 条是本仓唯一真值 (2026-11-14 列表统一刀②): 各页不再显式传参 */
export function usePager<T>(rows: () => T[], initialSize = 20): Pager<T> {
  const page = shallowRef(1)
  const pageSize = shallowRef(initialSize)
  const pageCount = computed(() => Math.max(1, Math.ceil(rows().length / pageSize.value)))
  const paged = computed(() => rows().slice((page.value - 1) * pageSize.value, page.value * pageSize.value))
  const rangeLabel = computed(() => {
    const n = rows().length
    if (!n) return '共 0 条'
    return `共 ${n} 条，第 ${(page.value - 1) * pageSize.value + 1}-${Math.min(page.value * pageSize.value, n)} 条`
  })
  /** 回第一页 (筛选/排序/换每页条数后调用) */
  function reset(): void {
    page.value = 1
  }
  return { page, pageSize, pageCount, paged, rangeLabel, reset }
}
