// 结算申请批量操作规则 (纯函数, 不碰 reactive): 按所选批次整体判定「提交 / 删除」可用性并出原因。
// 整选判定不自动拆单: 全草稿 → 提交+删除; 全可删非草稿 → 删除; 混合/不可操作 → 禁用并写明原因。
import type { SettleBill } from '@/data/settles'
import { BILL_KEYS, APPLY_STATES } from '@/biz/state-texts.gen'
import { moneySum } from '@/biz/money'
import { PT } from '@/permPoints'
import { billOfApply } from './settle'
import type { ApplyBatchRow } from './settleBatch'

/** 结算单台账 (可为空) —— 供组合式注入, 避免公共层 import 域 data 类型 */
export type SettleBillList = readonly SettleBill[] | null | undefined

export interface BatchSelectionSummary {
  batchCount: number
  applyCount: number
  total: string
}

/** 选中批次汇总: 批次数 / 申请张数 / 金额合计 (十进制精确汇总) */
export function batchSelectionSummary(batches: readonly ApplyBatchRow[]): BatchSelectionSummary {
  return {
    batchCount: batches.length,
    applyCount: batches.reduce((n, b) => n + b.rows.length, 0),
    total: moneySum(batches.map((b) => b.total)),
  }
}

/** 批量提交可用性: '' = 可执行, 非空 = 禁用原因 */
export function submitDraftBlockReason(
  batches: readonly ApplyBatchRow[],
  holds: (point: string) => boolean,
): string {
  if (!batches.length) return ''
  if (batches.some((b) => !b.uniform)) return '所选含批内状态不一致的批次，不能批量提交'
  if (batches.some((b) => b.state !== APPLY_STATES.draft)) return '所选含非草稿，不能批量提交'
  if (!holds(PT['settle.apply'])) return '当前账号没有提交草稿权限'
  return ''
}

/** 批量删除可用性: '' = 可执行, 非空 = 禁用原因 */
export function deleteApplyBlockReason(
  batches: readonly ApplyBatchRow[],
  holds: (point: string) => boolean,
  bills?: SettleBillList,
): string {
  if (!batches.length) return ''
  if (batches.some((b) => !b.uniform)) return '所选含批内状态不一致的批次，不能批量删除'
  const hasDraft = batches.some((b) => b.state === APPLY_STATES.draft)
  const hasNonDraft = batches.some((b) => b.state !== APPLY_STATES.draft)
  if (hasDraft && hasNonDraft) return '草稿与非草稿不能混合删除'
  const reasons: string[] = []
  if (hasDraft && !holds(PT['settle.apply'])) reasons.push('当前账号没有删除草稿权限')
  if (hasNonDraft && !holds(PT['settle.delete'])) reasons.push('当前账号没有删除结算申请权限')
  if (batches.some((b) => b.state === APPLY_STATES.done)) reasons.push('所选含已结算申请，不能直接删除')
  if (hasActiveBill(batches, bills)) reasons.push('所选含挂在用结算单的申请，不能直接删除')
  return reasons.join('；')
}

function hasActiveBill(
  batches: readonly ApplyBatchRow[],
  bills?: SettleBillList,
): boolean {
  return batches.some((b) => b.rows.some((r) => {
    const bill = billOfApply(bills, r.id)
    return bill !== null && bill.state !== BILL_KEYS.returned
  }))
}
