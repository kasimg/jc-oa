// 结算统一状态/金额口径 (ADR 0003): 审批中四态、已结算、草稿/已回退排除与有效小计单源。
import { APPLY_STATES } from '@/biz/state-texts.gen'
import { lineTotal } from '@/biz/settle'
import { decSum } from '@/biz/decimal'
import { centsAdd } from '@/biz/money'
import type { SettleLine } from '@/data/settles'

const PENDING = new Set<string>([APPLY_STATES.biz, APPLY_STATES.sup, APPLY_STATES.gm, APPLY_STATES.fin])

/** 待结算金额只含待商务/待供应商/待总经办/待财务审批 */
export function isPendingApplyState(state: string): boolean {
  return PENDING.has(state)
}

/** 供应商应付只含已结算 */
export function isSettledApplyState(state: string): boolean {
  return state === APPLY_STATES.done
}

/** 草稿与已回退两边都不计 */
export function isExcludedApplyState(state: string): boolean {
  return state === APPLY_STATES.draft || state === APPLY_STATES.returned
}

/** 申请行有效金额合计 (ROUND(amount×coef/100)+bonus, 含系数与奖惩) */
export function applyLinesAmount(lines: readonly SettleLine[]): number {
  return decSum(lines.map(lineTotal))
}

export function settlePayable(supplierPayable: number, otherPayable = 0): number {
  return centsAdd(supplierPayable || 0, otherPayable || 0)
}
