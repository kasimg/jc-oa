// 结算申请批量操作组合式: 选中集汇总/状态判定/提交确认/批量删除, 供列表页与项目详情页签共用
import { computed, ref, type ComputedRef, type Ref } from 'vue'
import { toast } from '@/stores/toast'
import type { ApplyBatchRow } from '@/biz/settleBatch'
import { deleteApplyBlockReason, submitDraftBlockReason, type SettleBillList } from '@/biz/settleBatchOps'

type ApplyRow = ApplyBatchRow['rows'][number]

export interface SettleBatchOpsDeps {
  selectedKeys: Ref<string[]>
  allBatches: ComputedRef<ApplyBatchRow[]>
  saving: Ref<boolean>
  listErr: Ref<string>
  holds: (point: string) => boolean
  bills: SettleBillList
  supHasAcct: (a: ApplyRow) => boolean
  liveRows: (rows: ApplyRow[]) => ApplyRow[]
  submitDraft: (rows: ApplyRow[]) => Promise<void>
  afterWrite: () => Promise<void>
  askDelete: (rows: ApplyRow[]) => void
}

export function useSettleBatchOps(deps: SettleBatchOpsDeps) {
  const selectedBatches = computed<ApplyBatchRow[]>(() => {
    const keys = new Set(deps.selectedKeys.value)
    return deps.allBatches.value.filter((b) => keys.has(b.key))
  })
  const submitBlock = computed(() => submitDraftBlockReason(selectedBatches.value, deps.holds))
  const deleteBlock = computed(() => deleteApplyBlockReason(selectedBatches.value, deps.holds, deps.bills))
  const submitBatchAsk = ref<ApplyBatchRow[] | null>(null)
  const noAccount = ref<ApplyRow[] | null>(null)

  function liveSelectedRows(): ApplyRow[] {
    return deps.liveRows(selectedBatches.value.flatMap((b) => b.rows))
  }

  function askSubmitBatch(): void {
    if (deps.saving.value) return
    if (submitBlock.value) { deps.listErr.value = submitBlock.value; toast(submitBlock.value, 'err'); return }
    const raws = liveSelectedRows()
    if (!raws.length) return
    const missing = raws.filter((r) => !deps.supHasAcct(r))
    if (missing.length) { noAccount.value = missing; return }
    submitBatchAsk.value = selectedBatches.value
  }

  async function confirmSubmitBatch(): Promise<void> {
    if (deps.saving.value) return
    const batches = submitBatchAsk.value
    if (!batches?.length) return
    const raws = deps.liveRows(batches.flatMap((b) => b.rows))
    if (!raws.length) return
    deps.saving.value = true
    deps.listErr.value = ''
    try {
      await deps.submitDraft(raws)
      submitBatchAsk.value = null
      deps.selectedKeys.value = []
      toast(`已提交 ${batches.length} 批草稿`)
      await deps.afterWrite()
    } catch (e) {
      deps.listErr.value = e instanceof Error ? e.message : String(e)
      toast(deps.listErr.value, 'err')
      submitBatchAsk.value = null
    } finally {
      deps.saving.value = false
    }
  }

  function askDeleteBatch(): void {
    if (deps.saving.value) return
    if (deleteBlock.value) { deps.listErr.value = deleteBlock.value; toast(deleteBlock.value, 'err'); return }
    const raws = liveSelectedRows()
    if (raws.length) deps.askDelete(raws)
  }

  return {
    selectedBatches, submitBlock, deleteBlock, submitBatchAsk, noAccount,
    askSubmitBatch, confirmSubmitBatch, askDeleteBatch,
  }
}
