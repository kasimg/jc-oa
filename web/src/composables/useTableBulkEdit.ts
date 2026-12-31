// OaTable 批量赋值与 TSV 多格粘贴确认态 composable:
// 拆出交互状态与保存执行，保持 OaTable.vue 模板壳简洁在 800 行红线以内。
import { computed, shallowRef, watch, type ComputedRef, type ShallowRef } from 'vue'
import {
  buildBatchBulkPlan,
  buildPasteBulkPlan,
  saveBulkCells,
  type BulkPlan,
} from '@/components/oaTableBulk'
import type { OaCol } from '@/components/oaTableTypes'
import type { PasteReject } from '@/components/oaTablePaste'

export interface TableBulkResult<T> {
  kind: 'batch' | 'paste'
  ok: number
  fail: number
  error: string
  failed: { row: T; col: OaCol<T> }[]
}

export function useTableBulkEdit<T>(opts: {
  cols: () => OaCol<T>[]
  rows: () => T[]
  viewRows: () => T[]
  editing: () => boolean
  pasteFill: () => boolean
  batchRows: () => T[] | undefined
  selKeys: () => Set<string | number>
  selKeyOf: (row: T) => string | number
  onBulkResult: (result: TableBulkResult<T>) => void
  onPasteReject: (reject: PasteReject) => void
}): {
  assignCols: ComputedRef<OaCol<T>[]>
  assignOpen: ShallowRef<boolean>
  bulkBusy: ShallowRef<boolean>
  bulkPlan: ShallowRef<BulkPlan<T> | null>
  openBatch: (col: OaCol<T>, value: string | number) => void
  pasteBlocker: (col: OaCol<T>, row: T) => ((text: string) => void) | undefined
  cancelBulk: () => void
  runBulk: () => Promise<void>
} {
  /** 可赋值列: 无 options 的 number/text 可编辑列 (下拉列值域固定, 不参与批量; D5) */
  const assignCols = computed(() => opts.cols().filter((c) => c.type === 'editable'
    && c.onSave !== undefined && c.options === undefined))

  const assignOpen = shallowRef(false)
  watch(opts.editing, (v) => { if (!v) assignOpen.value = false })
  const bulkBusy = shallowRef(false)
  /** 批量赋值作用行: 页面缓存优先 (跨页), 缺省吃当前 rows 的勾选 */
  const targetRows = computed<T[]>(() => opts.batchRows() ?? opts.rows().filter((r) => opts.selKeys().has(opts.selKeyOf(r))))

  const bulkPlan = shallowRef<BulkPlan<T> | null>(null)

  function openBatch(col: OaCol<T>, value: string | number): void {
    const plan = buildBatchBulkPlan(opts.cols(), col, value, targetRows.value)
    if (plan) bulkPlan.value = plan
  }

  function onPasteBlock(text: string, row: T, col: OaCol<T>): void {
    const res = buildPasteBulkPlan(text, row, col, opts.viewRows(), opts.cols())
    if (!res.ok) opts.onPasteReject(res.reject)
    else if (res.plan) bulkPlan.value = res.plan
  }

  function pasteBlocker(col: OaCol<T>, row: T): ((text: string) => void) | undefined {
    return opts.pasteFill() ? (text) => onPasteBlock(text, row, col) : undefined
  }

  function cancelBulk(): void {
    if (bulkBusy.value) return
    bulkPlan.value = null
  }

  async function runBulk(): Promise<void> {
    const plan = bulkPlan.value
    if (!plan || bulkBusy.value) return
    bulkBusy.value = true
    const items = plan.kind === 'batch'
      ? plan.rows.map((row) => ({ row, col: plan.col, value: plan.value, bad: false }))
      : plan.cells
    const result = await saveBulkCells(items)
    bulkBusy.value = false
    opts.onBulkResult({ kind: plan.kind, ...result })
    bulkPlan.value = null
    if (plan.kind === 'batch') assignOpen.value = false
  }

  return {
    assignCols,
    assignOpen,
    bulkBusy,
    bulkPlan,
    openBatch,
    pasteBlocker,
    cancelBulk,
    runBulk,
  }
}
