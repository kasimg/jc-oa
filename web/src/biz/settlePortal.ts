// 门户（供应商视角）结算词面单源 —— 申请五态 / 结算单九态 / 色档 / 单节点 / 三节点 / 留痕映射。
// 规则只做词面与展示派生，不碰数据层；内部态/供应商态两轨喂进来同出口，禁止把内部审批链词面泄给门户。
import type { SettleApply, SettleBill, BillLog } from '@/data/settles'
import type { ApprovalFlowNode } from './flowView'
import { APPLY_STATES, BILL_KEYS, SETTLE_CHAIN_NODES } from '@/biz/state-texts.gen'

/** 供应商确认节点名 (单源 = 生成物链表) */
const SUP_NODE = SETTLE_CHAIN_NODES.find((x) => x.key === 'sup')?.node ?? '供应商确认'

/** 门户申请状态五词（整体对外状态） */
export const PORTAL_APPLY_STATES = ['未开始', '待确认', '已确认', '已结算', '已回退'] as const
/** 门户结算单状态九词 */
export const PORTAL_BILL_STATES = ['已发起', '待上传材料', '材料已提交', '待付款', '支付中', '支付成功', '支付失败', '待重新上传', '已退回'] as const

const APPLY_STATUS_BY_INTERNAL: Record<string, string> = {
  [APPLY_STATES.draft]: '未开始',
  [APPLY_STATES.biz]: '未开始',
  [APPLY_STATES.gm]: '已确认',
  [APPLY_STATES.fin]: '已确认',
  [APPLY_STATES.done]: '已结算',
  [APPLY_STATES.returned]: '已回退',
}

const APPLY_TONE: Record<string, 'up' | 'down' | 'mute' | 'warn'> = {
  未开始: 'mute',
  待确认: 'warn',
  已确认: 'up',
  已结算: 'up',
  已回退: 'down',
}

const APPLY_FLOW_ST: Record<string, ApprovalFlowNode['st']> = {
  未开始: 'wait',
  待确认: 'cur',
  已确认: 'done',
  已结算: 'done',
  已回退: 'no',
}

const APPLY_FLOW_ACT: Record<string, string> = {
  已结算: '已确认',
}

const BILL_STATUS_BY_INTERNAL: Record<string, string> = {
  [BILL_KEYS.fin]: '已发起',
  [BILL_KEYS.upload]: '待上传材料',
  [BILL_KEYS.confirm]: '材料已提交',
  [BILL_KEYS.pay]: '待付款',
  [BILL_KEYS.paying]: '支付中',
  [BILL_KEYS.paid]: '支付成功',
  [BILL_KEYS.fail]: '支付失败',
  [BILL_KEYS.rejected]: '待重新上传',
  [BILL_KEYS.returned]: '已退回',
}

const BILL_TONE: Record<string, 'up' | 'down' | 'info' | 'warn'> = {
  已发起: 'warn',
  待上传材料: 'warn',
  材料已提交: 'warn',
  待付款: 'info',
  支付中: 'info',
  支付成功: 'up',
  支付失败: 'down',
  待重新上传: 'down',
  已退回: 'down',
}

const BILL_HINT_BY_STATUS: Record<string, (note: string) => string> = {
  已发起: () => '待我方受理',
  待上传材料: () => '请上传盖章件与发票',
  材料已提交: () => '待我方确认',
  待付款: () => '待我方安排付款',
  支付中: () => '付款进行中',
  支付成功: () => '已完成',
  支付失败: () => '请联系我方对接人核对账户',
  待重新上传: (note) => `我方已驳回：${note || '—'}`,
  已退回: (note) => `退回意见：${note || '—'}`,
}

type PortalStepSt = 'done' | 'cur' | 'wait' | 'no'
const STEP_NAMES = ['发起结算单', '上传盖章件与发票', '付款'] as const
const STEP_ACT: Record<PortalStepSt, string> = { done: '完成', cur: '当前', wait: '等待', no: '失败' }

const BILL_STEP_LAYOUT: Record<string, [PortalStepSt, string][]> = {
  已发起: [['done', ''], ['wait', ''], ['wait', '']],
  待上传材料: [['done', ''], ['cur', ''], ['wait', '']],
  材料已提交: [['done', ''], ['done', '待我方确认'], ['wait', '']],
  待付款: [['done', ''], ['done', ''], ['cur', '']],
  支付中: [['done', ''], ['done', ''], ['cur', '']],
  支付成功: [['done', ''], ['done', ''], ['done', '']],
  支付失败: [['done', ''], ['done', ''], ['no', '']],
  待重新上传: [['done', ''], ['cur', '需重新上传'], ['wait', '']],
  已退回: [['done', ''], ['wait', '请重新发起'], ['wait', '']],
}

const BILL_LOG_ACT: Record<string, string> = {
  生成结算单: '已发起',
  发起结算单申请: '已发起',
  发起结算单: '已发起',
  上传材料并确认: '你已上传材料并确认',
  财务审批通过: '我方已受理',
  财务确认: '我方已确认材料',
  财务驳回: '待重新上传',
  财务审批退回: '已退回',
  作废结算单: '已退回',
  撤回结算单: '已撤回',
  付款结果: '付款结果',
  登记付款: '付款结果',
  重新发起付款: '重新发起付款',
}
/** 供应商侧动作保留操作人（其余内部动作 who 一律收为「我方」） */
const SUPPLIER_LOG_ACTS = new Set(['生成结算单', '发起结算单申请', '发起结算单', '上传材料并确认', '撤回结算单'])
/** 后端已投影的供应商词：原样透传（幂等，不再过 BILL_LOG_ACT） */
const PROJECTED_LOG_ACTS = new Set(['已发起', '你已上传材料并确认', '我方已受理', '我方已确认材料', '待重新上传', '已退回', '已撤回'])
/** 已投影词里来自供应商侧的动作（保留 who；其余内部词 who 非空收「我方」） */
const PROJECTED_SUPPLIER_WHO = new Set(['已发起', '你已上传材料并确认', '已撤回'])

/** 内部态词/节点词/成本科目：留痕 detail 分段剥离时命中即整段丢弃 */
const INTERNAL_DETAIL_TERMS = [
  '草稿', '待商务审批', '待总经办审批', '待财务审批', '待供应商确认', '待供应商上传确认', '待财务确认',
  'PM 提交', '商务审批', '总经办审批', '财务审批', '财务确认', '财务驳回',
  '成本计入', '生产成本', '外协采购',
]

function cleanBillDetail(detail: string | null | undefined): string {
  const parts = String(detail ?? '').split(/([；，])/)
  let out = ''
  for (let i = 0; i < parts.length; i += 2) {
    const seg = parts[i] ?? ''
    if (INTERNAL_DETAIL_TERMS.some((w) => seg.includes(w))) continue
    if (out && parts[i - 1]) out += parts[i - 1]
    out += seg
  }
  return out
}

/** 申请对外状态：内部七态 / 供应商词两轨同出口；多家批未确认=待确认、本家已确认=已确认 */
export function applyPortalStatus(a: Pick<SettleApply, 'state' | 'supplierConfirmed'>): string {
  if ((PORTAL_APPLY_STATES as readonly string[]).includes(a.state)) return a.state
  if (a.state === APPLY_STATES.sup) return a.supplierConfirmed ? '已确认' : '待确认'
  return APPLY_STATUS_BY_INTERNAL[a.state] ?? '未开始'
}

/** 申请对外色档 */
export function applyPortalTone(state: string): 'up' | 'down' | 'mute' | 'warn' {
  const st = applyPortalStatus({ state, supplierConfirmed: false })
  return APPLY_TONE[st] ?? 'mute'
}

/** 供应商确认留痕：只看最后一条驳回之后的本轮「供应商确认」ok 记录 (旧轮确认失效) */
export function applyPortalConfirm(a: Pick<SettleApply, 'steps'>): { who: string, at: string } {
  const steps = a.steps
  let lastReject = -1
  steps.forEach((s, i) => { if (s.ok === false) lastReject = i })
  for (let i = steps.length - 1; i > lastReject; i--) {
    const s = steps[i]
    if (s && s.node === SUP_NODE && s.ok) return { who: s.who, at: s.at }
  }
  return { who: '', at: '' }
}

/** 已回退时最后一条供应商驳回留痕 (驳回人/时间; 无则 undefined) */
function lastSupplierReject(steps: SettleApply['steps']): SettleApply['steps'][number] | undefined {
  const s = steps[steps.length - 1]
  return s && s.node === SUP_NODE && s.ok === false ? s : undefined
}

/** 申请底部单节点「供应商确认」时间线（已结算仍显已确认; 已回退有驳回留痕时显驳回人） */
export function applyPortalFlow(a: Pick<SettleApply, 'state' | 'supplierConfirmed' | 'steps' | 'note'>): ApprovalFlowNode[] {
  const status = applyPortalStatus(a)
  const conf = applyPortalConfirm(a)
  const rejected = a.state === APPLY_STATES.returned ? lastSupplierReject(a.steps) : undefined
  return [{
    n: SUP_NODE,
    kind: '业务',
    role: '供应商',
    st: APPLY_FLOW_ST[status] ?? 'wait',
    act: APPLY_FLOW_ACT[status] ?? status,
    who: rejected ? rejected.who : conf.who,
    at: rejected ? rejected.at : conf.at,
    note: a.state === APPLY_STATES.returned ? cleanBillDetail(a.note || '') : '',
  }]
}

const BILL_LINE_BY_STATUS: Record<string, string> = {
  已发起: '已发起（待我方受理）',
  材料已提交: '材料已提交（待我方确认）',
}

/** 已结算申请行的结算单文案：无单=待你发起结算单；有单按九态 */
export function applyPortalBillLine(a: Pick<SettleApply, 'id'>, bills: SettleBill[]): string {
  const bill = bills.find((b) => b.applies.includes(a.id))
  if (!bill) return '待你发起结算单'
  const st = billPortalStatus(bill.state)
  return BILL_LINE_BY_STATUS[st] ?? st
}

/** 结算单对外状态：内部九态 / 供应商词两轨同出口 */
export function billPortalStatus(state: string): string {
  if ((PORTAL_BILL_STATES as readonly string[]).includes(state)) return state
  return BILL_STATUS_BY_INTERNAL[state] ?? '已发起'
}

/** 结算单对外色档 */
export function billPortalTone(state: string): 'up' | 'down' | 'info' | 'warn' {
  return BILL_TONE[billPortalStatus(state)] ?? 'warn'
}

/** 结算单状态次行提示（驳回/退回带意见） */
export function billPortalHint(b: Pick<SettleBill, 'state' | 'rejectNote'>): string {
  const st = billPortalStatus(b.state)
  const fn = BILL_HINT_BY_STATUS[st]
  return fn ? fn(cleanBillDetail(b.rejectNote || '')) : ''
}

/** 结算单三节点进度（发起结算单 / 上传盖章件与发票 / 付款） */
export function billPortalSteps(state: string): { n: string, st: PortalStepSt, act: string, note: string }[] {
  const st = billPortalStatus(state)
  const layout = BILL_STEP_LAYOUT[st] ?? BILL_STEP_LAYOUT['已发起'] ?? []
  return STEP_NAMES.map((n, i) => {
    const [s, note] = layout[i] ?? ['wait', '']
    return { n, st: s, act: STEP_ACT[s], note }
  })
}

/** 结算单操作留痕对外化：动作映射供应商词、内部操作人收为「我方」、detail 剥离内部词段 */
export function portalBillLog(l: Pick<BillLog, 'at' | 'act' | 'who' | 'detail'>): { at: string, act: string, who: string, detail: string } {
  const projected = PROJECTED_LOG_ACTS.has(l.act)
  const act = projected ? l.act : (BILL_LOG_ACT[l.act] ?? '进度更新')
  const keepWho = projected ? PROJECTED_SUPPLIER_WHO.has(l.act) : SUPPLIER_LOG_ACTS.has(l.act)
  const who = keepWho ? (l.who || '') : (l.who ? '我方' : '')
  return { at: l.at || '', act, who, detail: cleanBillDetail(l.detail) }
}
