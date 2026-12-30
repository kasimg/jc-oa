// 客户结算单月录入表单与加载/保存状态机 (自 SettleCustomerDetailDrawer 抽出, 守单文件行数上限):
// 承载月度详情拉取 (reqSeq 防串单)、期间字段编辑、存量多笔切换与保存校验提交。
import { computed, shallowRef, watch, type Ref } from 'vue'
import {
  cyclePeriodOf,
  periodDraftLines,
  periodInputError,
  round2,
  toSaveLines,
  type CustomerCellDraft,
} from '@/biz/settleCustomer'
import { bootErrorText } from '@/data/helpers'
import { groupPriceChangesByItem, readCustomerPriceChanges, type PricingHistoryRow } from '@/data/pricingHistory'
import type { Project } from '@/data/projects'
import {
  readSettleCustomer,
  saveSettleCustomer,
  type SettleCustomerLine,
  type SettleCustomerPeriod,
  type SettleCustomerView,
} from '@/data/settleCustomer'
import { submitWithToast } from '@/stores/toast'
import { reqSeq } from '@/utils/reqSeq'

export function useSettleCustomerPeriodEditor(opts: {
  project: () => Project | null
  lines: Ref<SettleCustomerLine[]>
  drafts: Ref<Record<string, CustomerCellDraft>>
  setLines: (next: SettleCustomerLine[]) => void
  activeLines: () => SettleCustomerLine[]
  onLoaded?: (v: SettleCustomerView) => void
  onCaptured?: () => void
  onSaved?: () => void
}) {
  const { project, lines, drafts, setLines, activeLines, onLoaded, onCaptured, onSaved } = opts
  const seq = reqSeq()
  const activeMonth = shallowRef('')
  const view = shallowRef<SettleCustomerView | null>(null)
  const priceChanges = shallowRef<Record<string, PricingHistoryRow[]>>({})
  const loading = shallowRef(false)
  const busy = shallowRef(false)
  const loadErr = shallowRef('')
  const formErr = shallowRef('')
  const editingPeriodId = shallowRef('')
  const periodStart = shallowRef('')
  const periodEnd = shallowRef('')
  const periodReason = shallowRef('')
  const periodMode = shallowRef<'detail' | 'gross'>('detail')
  const periodGross = shallowRef<string | number>('')
  const periodRemark = shallowRef('')

  const isGross = computed(() => periodMode.value === 'gross')
  const isLegacyMulti = computed(() => (view.value?.periods?.length ?? 0) > 1)
  const legacyUnselected = computed(() => isLegacyMulti.value && !editingPeriodId.value)
  const savedMonthTotal = computed(() => (legacyUnselected.value ? round2(Number(view.value?.total) || 0) : null))
  const selectedPeriod = computed<SettleCustomerPeriod | null>(() => {
    const hit = (view.value?.periods ?? []).find((p) => p.id === editingPeriodId.value)
    return hit ?? null
  })
  const grossTotal = computed(() => round2(Number(periodGross.value) || 0))

  // 关键输入变化时自动清除过期表单校验错误
  watch(
    [periodReason, periodGross, periodRemark, periodMode, periodStart, periodEnd, lines, drafts],
    () => {
      if (formErr.value) formErr.value = ''
    },
  )

  function resetPeriodEditor(): void {
    editingPeriodId.value = ''
    periodStart.value = ''
    periodEnd.value = ''
    periodReason.value = ''
    periodMode.value = 'detail'
    periodGross.value = ''
    periodRemark.value = ''
  }

  function applyPeriodToEditor(p: SettleCustomerPeriod): void {
    editingPeriodId.value = p.id
    periodStart.value = p.startOn
    periodEnd.value = p.endOn
    periodReason.value = ''
    periodMode.value = p.mode === 'gross' ? 'gross' : 'detail'
    periodGross.value = p.mode === 'gross' ? String(p.amount) : ''
    periodRemark.value = p.remark ?? ''
    setLines(periodDraftLines(p))
  }

  function initPeriodEditor(v: SettleCustomerView): void {
    const periods = v.periods ?? []
    if (periods.length > 1) {
      // 存量同月多笔: 不默认选中任何一笔, 由经办人主动选择原记录逐笔更正
      resetPeriodEditor()
      setLines([])
      return
    }
    if (periods.length === 1) {
      applyPeriodToEditor(periods[0] as SettleCustomerPeriod)
      return
    }
    resetPeriodEditor()
    // 未录入月份按项目默认周期只读预览 (手动指定不预填)
    const preview = cyclePeriodOf(v.customerCycle?.type ?? 'monthly',
      v.customerCycle?.startDay, v.customerCycle?.endDay, activeMonth.value)
    if (preview) {
      periodStart.value = preview.startOn
      periodEnd.value = preview.endOn
    }
    setLines(v.lines)
  }

  async function load(): Promise<void> {
    const p = project()
    if (!p || !activeMonth.value) return
    const my = seq.next()
    loading.value = true
    loadErr.value = ''
    formErr.value = ''
    try {
      const v = await readSettleCustomer(p.id, activeMonth.value)
      if (!seq.isLatest(my)) return
      view.value = v
      onLoaded?.(v)
      initPeriodEditor(v)
      onCaptured?.()
      void readCustomerPriceChanges(p.id).then((list) => {
        if (seq.isLatest(my)) priceChanges.value = groupPriceChangesByItem(list)
      }).catch(() => { /* 调价历史读取失败仅不显示提示, 不阻断客户结算录入 */ })
    } catch (e) {
      if (!seq.isLatest(my)) return
      view.value = null
      setLines([])
      resetPeriodEditor()
      loadErr.value = bootErrorText(e)
      onCaptured?.()
    } finally {
      if (seq.isLatest(my)) loading.value = false
    }
  }

  /** 只回填执行侧三键 (apply/supplierTotal/supplierLines), 客户明细与草稿输入原位保留 */
  async function refreshExec(): Promise<void> {
    const p = project()
    if (!p || !activeMonth.value) return
    const my = seq.next()
    try {
      const v = await readSettleCustomer(p.id, activeMonth.value)
      if (!seq.isLatest(my)) return
      const cur = view.value
      view.value = cur
        ? { ...cur, apply: v.apply, supplierTotal: v.supplierTotal, supplierLines: v.supplierLines, pendingTotal: v.pendingTotal }
        : v
    } catch { /* 审批已成功并回执; 执行侧本次没刷到就留旧值, 重开抽屉重取 */ }
  }

  function loadRecord(id: string): void {
    const p = (view.value?.periods ?? []).find((x) => x.id === id)
    if (!p) return
    formErr.value = ''
    applyPeriodToEditor(p)
    onCaptured?.()
  }

  function resetToChooser(): void {
    resetPeriodEditor()
    setLines([])
    formErr.value = ''
    onCaptured?.()
  }

  function resetEditorState(month: string): void {
    activeMonth.value = month
    view.value = null
    priceChanges.value = {}
    setLines([])
    loadErr.value = ''
    formErr.value = ''
    loading.value = false
    busy.value = false
    resetPeriodEditor()
  }

  async function save(): Promise<void> {
    const p = project()
    if (busy.value || loading.value || !p || !view.value) return
    if (isLegacyMulti.value && !editingPeriodId.value) {
      formErr.value = '存量同月多笔，请先选择要更正的原记录'
      return
    }
    const targetMonth = activeMonth.value
    const existing = selectedPeriod.value
    const active = activeLines()
    const msg = periodInputError({
      month: targetMonth, startOn: periodStart.value, endOn: periodEnd.value, lines: active,
      mode: periodMode.value, grossTotal: periodGross.value,
      recordId: editingPeriodId.value || undefined, reason: periodReason.value, existing,
    })
    if (msg) {
      formErr.value = msg
      return
    }
    busy.value = true
    formErr.value = ''
    const includeMode = isGross.value || existing?.mode === 'gross'
    const ok = await submitWithToast(async () => {
      try {
        await saveSettleCustomer({
          project: p.id,
          month: targetMonth,
          startOn: periodStart.value.trim(),
          endOn: periodEnd.value.trim(),
          ...(periodRemark.value.trim() !== '' || existing?.remark ? { remark: periodRemark.value.trim() } : {}),
          ...(includeMode ? { mode: periodMode.value } : {}),
          ...(isGross.value
            ? { grossTotal: String(periodGross.value).trim(), lines: [] }
            : { lines: toSaveLines(active) }),
          ...(editingPeriodId.value ? { recordId: editingPeriodId.value, reason: periodReason.value.trim() } : {}),
          ...(editingPeriodId.value && existing?.version != null ? { version: existing.version } : {}),
        })
      } catch (e) {
        formErr.value = e instanceof Error ? e.message : String(e)
        throw e
      }
    }, '客户结算已保存')
    busy.value = false
    if (ok) onSaved?.()
  }

  return {
    activeMonth, view, priceChanges, loading, busy, loadErr, formErr,
    editingPeriodId, periodStart, periodEnd, periodReason, periodMode, periodGross, periodRemark,
    isGross, isLegacyMulti, legacyUnselected, savedMonthTotal, selectedPeriod, grossTotal,
    load, refreshExec, loadRecord, resetToChooser, resetEditorState, save,
  }
}
