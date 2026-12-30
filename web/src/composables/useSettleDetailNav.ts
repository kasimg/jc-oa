// 结算申请详情·翻单与连审队列 (2026-12-30 详情重构, 自 SettleRecordPanel 抽出守 800 行线):
// 上下翻单走当前列表全部可见批次顺序; 连审直跳下一条可审批批次 (跳过非待审/无权单)。
import { computed, type Ref } from 'vue'
import { applyRowActs } from '@/biz/settle'
import type { ApplyBatchRow } from '@/biz/settleBatch'

export function useSettleDetailNav(opts: {
  detailKey: Ref<string>
  filtered: Ref<ApplyBatchRow[]>
  hasPoint: (pt: string) => boolean
  meName: () => string
  isAdmin: () => boolean
}) {
  const { detailKey, filtered, hasPoint, meName, isAdmin } = opts

  const detailIdx = computed(() => (detailKey.value ? filtered.value.findIndex((b) => b.key === detailKey.value) : -1))
  const detailNav = computed(() => {
    const idx = detailIdx.value
    if (idx < 0) return null
    return { index: idx + 1, total: filtered.value.length, hasPrev: idx > 0, hasNext: idx < filtered.value.length - 1 }
  })

  function isBatchApprovable(b: ApplyBatchRow): boolean {
    if (!b.uniform) return false
    const row = b.rows[0]
    if (!row) return false
    return applyRowActs(row, hasPoint, meName(), isAdmin()).some((x) => x.k === 'pass')
  }

  const nextApprovableKey = computed(() => {
    const list = filtered.value
    const start = detailIdx.value >= 0 ? detailIdx.value + 1 : 0
    for (let i = start; i < list.length; i++) {
      const b = list[i]!
      if (b.key !== detailKey.value && isBatchApprovable(b)) return b.key
    }
    return ''
  })

  function stepDetail(delta: -1 | 1): void {
    const idx = detailIdx.value
    if (idx < 0) return
    const next = filtered.value[idx + delta]
    if (next) detailKey.value = next.key
  }

  function advanceAfterPass(preferredKey: string): boolean {
    if (preferredKey && filtered.value.some((b) => b.key === preferredKey && isBatchApprovable(b))) {
      detailKey.value = preferredKey
      return true
    }
    const fallback = filtered.value.find((b) => b.key !== detailKey.value && isBatchApprovable(b))
    if (fallback) {
      detailKey.value = fallback.key
      return true
    }
    detailKey.value = ''
    return false
  }

  return { detailNav, isBatchApprovable, nextApprovableKey, stepDetail, advanceAfterPass }
}
