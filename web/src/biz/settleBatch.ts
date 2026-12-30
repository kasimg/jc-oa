// 结算申请批次规则 (2026-12-21 批次抽屉刀): 批次展示/动作只认这份纯口径 —— 不碰 reactive。
// 组键 = batch_code; 为空回退自身单号 —— 存量与单张发起读侧自成批 (V236 不回填, 迁移不碰存量行)。
import type { SettleApply, SettleBill } from '@/data/settles'
import type { SupConfirmMark, SupRejectMark } from './flowView'
import type { ApplyFlowCtx, ApplyFlowNode } from './settle'
import { applyFlow, latestRoundSteps } from './settle'
import { decSum } from './decimal'
import { applyTotal } from './settleAmounts'
import { APPLY_STATES, SETTLE_CHAIN_NODES } from './state-texts.gen'

/** 批次键: batch_code 为空回退自身单号 (存量与单张发起自成批) */
export function applyBatchKey(a: Pick<SettleApply, 'id' | 'batch'>): string {
  return a.batch || a.id
}

/** 一批记录 (列表一行 / 抽屉一批): rows 单号升序; state 仅批内全同才有值, uniform=false = 历史分叉批 */
export interface ApplyBatchRow {
  key: string
  rows: SettleApply[]
  /** 供应商显示名 (去重) */
  sups: string[]
  /** 结算周期 (去重, 降序) */
  months: string[]
  /** 付款月份 (去重, 降序) */
  payMonths: string[]
  total: number
  /** 批内状态全同 = 该状态; 分叉 = '' */
  state: string
  pm: string
  /** 批内 status 与 version 全同 (整批动作的前提; 分叉批只读) */
  uniform: boolean
}

/** 按批次键聚批; 批内行按单号升序; 批序 = 入参序里各批最新一张所在的位次 */
export function groupApplyBatches(rows: readonly SettleApply[]): ApplyBatchRow[] {
  const map = new Map<string, SettleApply[]>()
  for (const r of rows) {
    const key = applyBatchKey(r)
    const list = map.get(key)
    if (list) list.push(r)
    else map.set(key, [r])
  }
  const uniqDesc = (vals: string[]): string[] => [...new Set(vals)].sort((a, b) => b.localeCompare(a))
  const out: Array<{ pos: number, row: ApplyBatchRow }> = []
  for (const [key, list] of map) {
    const sorted = [...list].sort((a, b) => String(a.id).localeCompare(String(b.id)))
    const first = sorted[0]!
    const uniform = sorted.every((r) => r.state === first.state && (+r.ver || 1) === (+first.ver || 1))
    const latest = sorted[sorted.length - 1]!
    out.push({
      pos: rows.findIndex((r) => r.id === latest.id),
      row: {
        key,
        rows: sorted,
        sups: [...new Set(sorted.map((r) => r.supplierName || r.sup))],
        months: uniqDesc(sorted.map((r) => r.month).filter(Boolean)),
        payMonths: uniqDesc(sorted.map((r) => r.payMonth).filter(Boolean)),
        total: decSum(sorted.map(applyTotal)),
        state: uniform ? first.state : '',
        pm: first.pm || '',
        uniform,
      },
    })
  }
  return out.sort((a, b) => a.pos - b.pos).map((x) => x.row)
}

/** 批次键标签: BT- 前缀 = 申请批次, 其余 (单张/存量) = 单张申请 */
export function batchLabel(key: string): string {
  return `${key.startsWith('BT-') ? '申请批次' : '单张申请'} ${key}`
}

/** 待供应商确认批的确认进度 (已确认家数 / 批内家数) */
export function confirmProgress(rows: readonly Pick<SettleApply, 'supplierConfirmed'>[]): { confirmed: number, total: number } {
  return { confirmed: rows.filter((r) => r.supplierConfirmed).length, total: rows.length }
}

/** 供应商确认节点名 (单源 = 生成物链表) */
const SUP_NODE = SETTLE_CHAIN_NODES.find((x) => x.key === 'sup')?.node ?? ''

/** 单家供应商的确认留痕: 待供应商确认态看确认位; 之后的状态靠留痕判。
 *  本轮口径: 在途/终态看最后一次驳回之后的新一轮; 已回退看刚被驳回的那一轮（含驳回前的确认）。 */
function supConfirmMark(r: SettleApply): SupConfirmMark {
  const hit = [...latestRoundSteps(r.steps, r.state)].reverse().find((s) => s.node === SUP_NODE && s.ok === true)
  const ok = r.state === APPLY_STATES.sup ? !!r.supplierConfirmed : !!hit
  return { name: r.supplierName || r.sup, ok, who: ok ? hit?.who ?? '' : '', acct: ok ? hit?.acct ?? '' : '' }
}

/** 操作账号 s00xx / 供应商编号 S-00xx 的数字段 (与 SupplierMapping 账号/档案编号约定同源) */
function supNumOf(code: string | undefined): string {
  const m = /^(?:s|S-?)0*(\d+)$/i.exec((code ?? '').trim())
  return m ? m[1]! : ''
}

/** 已回退时的供应商驳回方 (仅当前状态=已回退且末条留痕为供应商确认驳回; 否则 null) */
function supRejectMark(rows: readonly SettleApply[]): SupRejectMark | null {
  const first = rows[0]
  if (!first || first.state !== APPLY_STATES.returned) return null
  const steps = first.steps
  const last = steps[steps.length - 1]
  if (!last || last.node !== SUP_NODE || last.ok !== false) return null
  const key = supNumOf(last.acct)
  const owner = key ? rows.find((r) => supNumOf(r.sup) === key) : undefined
  return {
    supplier: owner ? (owner.supplierName || owner.sup) : '',
    who: last.who || '',
    acct: last.acct || '',
    at: last.at || '',
  }
}

/** 批级唯一审批流: 代表行 = rows[0] (单号最小) 出五节点基线, 「供应商确认」节点挂逐家确认标记;
 *  已回退且供应商驳回时附驳回方标记; .rows 空 → []。节点名/链序取生成物链表, 不手抄字面量。 */
export function batchApplyFlow(
  rows: readonly SettleApply[],
  bills: SettleBill[] | null | undefined,
  ctx?: ApplyFlowCtx,
): ApplyFlowNode[] {
  const first = rows[0]
  if (!first) return []
  const nodes = applyFlow(first, bills, ctx)
  const sups: SupConfirmMark[] = rows.map(supConfirmMark)
  const node = nodes.find((x) => x.n === SUP_NODE)
  if (node) {
    node.sups = sups
    const supReject = supRejectMark(rows)
    if (supReject) node.supReject = supReject
  }
  return nodes
}

/** 终态项目发起结算二次确认文案（ProjSettleInitModal / project/index.vue 单源） */
export function terminalProjConfirmText(name: string, state: string): string {
  return `项目「${name}」（${state}）已处于终态，确认继续发起新的结算申请（如尾款补结）吗？`
}
