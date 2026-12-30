// 结算申请删除规则层: 权限分离 / 确认弹窗详情与分场景风险文案 (纯函数, 不碰 reactive)
import type { SettleApply, SettleBill } from '@/data/settles'
import { APPLY_STATES, BILL_KEYS } from '@/biz/state-texts.gen'
import { PT } from '@/permPoints'
import { applyTotal } from './settleAmounts'
import { billOfApply, SETTLE_RETURNED } from './settle'
import type { ApplyBatchRow } from './settleBatch'

/** 批内是否存在挂在用结算单 (结算单状态不是已退回) 的申请 */
function hasActiveBill(rows: readonly SettleApply[], bills?: readonly SettleBill[] | null): boolean {
  return rows.some((a) => {
    const b = billOfApply(bills, a.id)
    return b !== null && b.state !== BILL_KEYS.returned
  })
}

/** 结算申请删除入口权限: 草稿沿用 settle.apply, 非草稿用独立权限点 settle.delete;
 *  分叉批、已结算或挂在用结算单 (须先财务驳回 / 先作废结算单) 一律不提供直接删除 */
export function canDeleteApplyBatch(
  batch: Pick<ApplyBatchRow, 'state' | 'uniform'> & Partial<Pick<ApplyBatchRow, 'rows'>>,
  holds?: (point: string) => boolean,
  bills?: readonly SettleBill[] | null,
): boolean {
  if (!batch.uniform) return false
  if (batch.state === APPLY_STATES.done) return false
  if (batch.rows?.length && hasActiveBill(batch.rows, bills)) return false
  const point = batch.state === APPLY_STATES.draft ? PT['settle.apply'] : PT['settle.delete']
  return holds === undefined || holds(point)
}

interface ApplyDeleteBillDetail {
  id: string
  state: string
  amount: number
  paidAmount: number
}
interface ApplyDeleteRowDetail {
  id: string
  proj: string
  sup: string
  supplierName: string
  amount: number
  state: string
  bill: ApplyDeleteBillDetail | null
}
interface ApplyDeleteModalModel {
  title: string
  level: 'normal' | 'warn' | 'danger'
  rows: ApplyDeleteRowDetail[]
  risks: string[]
}

const APPLY_DELETE_IN_FLIGHT = new Set<string>([
  APPLY_STATES.biz, APPLY_STATES.sup, APPLY_STATES.gm, APPLY_STATES.fin,
])

/** 整批是否都是草稿 (决定草稿/提交后接口与权限归属) */
export function isDraftApplyRows(rows: readonly Pick<SettleApply, 'state'>[]): boolean {
  return rows.length > 0 && rows.every((a) => a.state === APPLY_STATES.draft)
}

/** 删除确认弹窗详情与分场景风险文案 (纯函数: 行明细 + 关联结算单 + 风险分级) */
export function applyDeleteModal(rows: readonly SettleApply[], bills?: readonly SettleBill[] | null): ApplyDeleteModalModel {
  const details: ApplyDeleteRowDetail[] = rows.map((a) => {
    const b = billOfApply(bills, a.id)
    return {
      id: a.id, proj: a.proj, sup: a.sup, supplierName: a.supplierName ?? '', amount: applyTotal(a), state: a.state,
      bill: b ? { id: b.id, state: b.state, amount: b.amount, paidAmount: Number(b.paidAmount ?? 0) } : null,
    }
  })
  const isDraft = isDraftApplyRows(rows)
  const bound = details.some((d) => d.bill !== null && d.bill.state !== BILL_KEYS.returned)
  const isDone = rows.some((a) => a.state === APPLY_STATES.done)
  if (bound || isDone) {
    const risks: string[] = []
    if (bound) risks.push('该申请已挂在用结算单上，请先作废结算单后再删除。')
    if (isDone) risks.push('已结算的申请不能直接删除，请先由财务执行已结算后驳回退回后再删除。')
    return { title: '不可直接删除', level: 'danger', rows: details, risks }
  }
  const inFlight = rows.some((a) => APPLY_DELETE_IN_FLIGHT.has(a.state))
  const supplierCount = new Set(rows.map((a) => a.sup || a.supplierName || a.id)).size
  const risks: string[] = []
  if (supplierCount > 1) risks.push(`本批共 ${supplierCount} 家供应商，整批供应商行会一起删除。`)
  if (isDraft) risks.push('草稿删除后不可恢复，需要时请重新发起。')
  else if (rows.some((a) => a.state === SETTLE_RETURNED)) risks.push('已退回单据删除后不可恢复，需要时请重新发起。')
  if (inFlight) risks.push('单据处于审批流转中，删除后审批链会中断；已发送的待办与通知不会自动撤回。')
  if (!risks.length) risks.push('删除后不可恢复，申请明细、流转留痕与结算单关联行会一并删除。')
  return {
    title: isDraft ? '删除草稿' : '删除结算申请',
    level: inFlight ? 'warn' : 'normal',
    rows: details,
    risks,
  }
}
