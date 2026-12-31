// 结算域·结算单(bill)状态机与动作数据层 (刀D1 自 biz/settle.ts 拆出, 纯搬移零行为变化; OPT-17 ·
// 0924-01 改供应商发起, diff-R13 §4)
// SRC 同病前车之鉴: bill 状态机在 biz/settle.js 一处文件里四处各写一遍, 且 billActions
// 引用了不在 BILL_STATES 枚举内的态(「已驳回」「支付失败」)。本仓克隆时重犯了同类病:
// 链表在 data 层一份、页签筛选枚举一份、视图内又抄一份链 + 弹窗 indexOf 推断一份。
// 这里收成单处: 全集枚举 + 可推进链 + 动作转移表 + 链外落态 + 纯函数, 页签筛选/流程卡/
// 详情弹窗/数据层守卫全部只认这一份。
//
// 0924-01 把发起权从财务搬到供应商: 原先财务先「发起结算单申请」(settlePermits 齐套许可)、
// 供应商再生成结算单; 现在供应商拿**已结算**的申请直接成单, 财务改在结算单的第一关审批。
// 「已退回」= 财务第一关没批: 单子作废、申请释放(applies 清空、原单号记进 released),
// 供应商可以重新发起 —— 不释放的话这几张申请永远挂在一张作废的单上, 钱就结不出来了。
// 拆分缘由: 本域自带台账词表与动作计划, 与申请链 (hub) 单向 —— buildFlow 时间线工厂
// 申请流/单流共用, 随本模块下沉 (hub 的 applyFlow 单向 import, 不成环)。
import type { BillLog, SettleApply, SettleBill, SettleStep } from '@/data/settles'
import { intFmt, money } from '@/utils/format'
import { RECON_STATES } from '@/biz/state-texts.gen';
import { APPLY_STATES, BILL_KEYS } from '@/biz/state-texts.gen'
import { decNumber, decSub, decSum, parseDec, type Dec, type DecLike } from './decimal'
import { cents, moneyAdd, moneyDiff, moneySub, splitHalf } from './money'
import { applyBonus, applyTotal, linesTotal } from './settleAmounts'
import { PT } from '@/permPoints'
import type { ApplyFlowNode, ApplyFlowPerson, ApplyFlowSt, ApplyNodeDef } from './settle'

/** 合法状态全集: 链内 6 态 + 链外 3 态。链外三态各有动作入口(见 BILL_OFF), 不是纯展示态 */
export const BILL_STATES = ['待财务审批', '待供应商上传确认', '待财务确认', '待付款', '支付中', '支付成功', '支付失败', '已驳回', '已退回'] as const
export type BillState = (typeof BILL_STATES)[number]
/** 可推进链: 待财务审批 → 待供应商上传确认 → 待财务确认 → 待付款 → 支付中 → 支付成功(终态);
 *  支付中 = 分次付款登记过但未付清 (V319); 一次整额付清直接从待付款落终态 */
export const BILL_FLOW: BillState[] = ['待财务审批', '待供应商上传确认', '待财务确认', '待付款', '支付中', '支付成功']
/** 发起即落的首态(供应商发起, 财务在这一格审批) */
export const BILL_FIRST: BillState = '待财务审批'
/** 终态: 支付成功即现金口径落成本的时点 */
export const BILL_FINAL: BillState = '支付成功'
/** 动作 → 链内转移表: 数据层 approveBill/billUpload/billFinanceConfirm/登记付款 的前置守卫与落态都认这张表;
 *  pay = 分次登记 (待付款→支付中, 付清直落终态由 payRegisterPatch 现算), payOff = 支付中续登付清 */
export const BILL_TRANSITIONS = {
  approve: { from: BILL_FIRST, to: '待供应商上传确认' },
  upload: { from: '待供应商上传确认', to: '待财务确认' },
  confirm: { from: '待财务确认', to: '待付款' },
  pay: { from: '待付款', to: '支付中' },
  payOff: { from: '支付中', to: BILL_FINAL },
} as const satisfies Record<string, { from: BillState, to: BillState }>
export type BillAct = keyof typeof BILL_TRANSITIONS
/** 可登记付款/可标失败的两个入口态 (待付款/支付中; 批量 mark-paid 同判据) */
export const BILL_PAY_FROM: BillState[] = [BILL_TRANSITIONS.pay.from, BILL_TRANSITIONS.payOff.from]
/** 链外落态: 财务审批退回 / 财务确认驳回 / 付款失败 —— 三个动作各自把单子甩到哪一格 */
export const BILL_OFF = { back: '已退回', reject: '已驳回', fail: '支付失败' } as const satisfies Record<string, BillState>
/** 可上传材料的两个入口态: 首次上传在「待供应商上传确认」，被财务确认后驳回的那一轮要能重传 */
export const BILL_UPLOAD_FROM: BillState[] = [BILL_TRANSITIONS.upload.from, BILL_OFF.reject]

/** 详情弹窗时间线的当前节点下标: 链内 0..4, 链外态 -1 (语义照旧 indexOf;
 *  链外态停在第几格由 SRC billFlow 的 cur 覆盖规则决定, 那一段属视图接线 F82) */
export function billNodeIdx(state: string): number {
  return BILL_FLOW.indexOf(state as BillState)
}
/** 当前态的「后续节点」文案: 照原站「后续：财务确认 → 付款」—— 去待前缀、终态不计入; 终态/链外态 '—' */
export function billNextText(state: string): string {
  const i = billNodeIdx(state)
  if (i < 0) return '—'
  const rest = BILL_FLOW.slice(i + 1).filter((s) => s !== BILL_FINAL).map((s) => s.replace(/^待/, ''))
  return rest.length ? `后续：${rest.join(' → ')}` : '—'
}
/** 流程卡高亮: 状态集合里存在的最早未完成节点(排除终态), 全终态/空集回 '' */
export function billFlowActiveState(states: Iterable<string>): string {
  const set = new Set(states)
  return BILL_FLOW.find((s) => s !== BILL_FINAL && set.has(s)) ?? ''
}

/* ── 月报口径的三个谓词 (diff-R13 §5 41, SRC billPaid / billOnWay / payMonthOf 同位) ──
 * 两张月报的「已付 / 在途」必须从**结算单**读：申请自己说「已结算」只代表审批走完了,
 * 钱有没有出去、出去多少全在单上。从申请侧推的那份在 0924 新链下必然和结算单表对不上
 * —— 单停在「待财务审批」时申请早已是已结算, 月报就把没付的钱报成已付。 */
/** 已付 = 支付成功（现金口径落成本的那一格） */
export function billPaid(b: Pick<SettleBill, 'state'> | null | undefined): boolean {
  return b?.state === BILL_FINAL
}
/** 在途 = 挂在单上但还没付成（含待财务审批 / 已驳回 / 支付失败；已退回只留审计不算在途） */
export function billOnWay(b: Pick<SettleBill, 'state'> | null | undefined): boolean {
  return !!b && !billPaid(b) && b.state !== BILL_OFF.back
}

/** 供应商撤回时的作废意见 (单据 rejectNote 留档; 落态与财务退回同用「已退回」) */
export const BILL_WITHDRAW_NOTE = '供应商撤回，申请已释放，可重新发起'
export const ZERO: Dec = { int: 0n, scale: 0 }
export function decOrZero(v: DecLike): Dec { return parseDec(v) ?? ZERO }
export function cmpDec(a: DecLike, b: DecLike): number { const d = decSub(decOrZero(a), decOrZero(b)); return d.int > 0n ? 1 : d.int < 0n ? -1 : 0 }

/** 月报/资金计划共用的单笔金额拆分: 支付成功全额已付; 其余按净已付 (paidAmount, 已扣红冲)
 *  计已付、剩余未付计在途/待付 (下限 0, 两位小数); 已退回不计 */
export function billPaySplit(b: Pick<SettleBill, 'state' | 'paidAmount'> & { amount?: number }): { paid: number, inFlight: number } {
  if (b.state === BILL_OFF.back) return { paid: 0, inFlight: 0 }
  const totalDec = parseDec(b.amount)
  if (totalDec == null) {
    if (billPaid(b)) return { paid: NaN, inFlight: 0 }
    return { paid: cents(b.paidAmount), inFlight: NaN }
  }
  const total = cents(totalDec)
  if (billPaid(b)) return { paid: total, inFlight: 0 }
  const paidDec = decOrZero(moneyDiff(b.paidAmount, 0))
  const paid = decNumber(paidDec)
  const restDec = decOrZero(moneyDiff(moneySub(totalDec, paidDec), 0))
  return { paid, inFlight: restDec.int > 0n ? decNumber(restDec) : 0 }
}

/* ── 结算单审批流时间线 (diff-R13 §4 33, SRC billFlow 同位) ──
 * 结算单上没有 steps —— 留痕只有一份 logs，节点上「谁在什么时候过的」是从 logs 里按动作认出来的。
 * 认不出的动作（财务审批退回 / 财务驳回 / 重新发起付款）都是链外落态那一格的成因，不参与「已过」判定。 */
/** 五节点名（单源；链外态落点也引这里） */
const BILL_NODE_NAMES = {
  launch: '供应商发起', approve: '财务审批', upload: '供应商上传材料', confirm: '财务确认', pay: '付款',
} as const
export const BILL_NODES: ApplyNodeDef[] = [
  { n: BILL_NODE_NAMES.launch, state: '', kind: '业务', code: 'supplier', role: '供应商' },
  { n: BILL_NODE_NAMES.approve, state: '待财务审批', kind: '财务', code: 'finance', role: '财务' },
  { n: BILL_NODE_NAMES.upload, state: '待供应商上传确认', kind: '业务', code: 'supplier', role: '供应商' },
  { n: BILL_NODE_NAMES.confirm, state: '待财务确认', kind: '财务', code: 'finance', role: '财务' },
  { n: BILL_NODE_NAMES.pay, state: '待付款', kind: '财务', code: 'finance', role: '财务' },
]
/** logs 的动作文案 → 节点名（与 billApprovePatch / uploadPatch / finConfirmPatch / markBillPaidLocal 的 act 一字不差） */
const BILL_LOG_NODE: Record<string, string> = {
  发起结算单: BILL_NODE_NAMES.launch, 生成结算单: BILL_NODE_NAMES.launch,
  财务审批通过: BILL_NODE_NAMES.approve, 上传材料并确认: BILL_NODE_NAMES.upload,
  财务确认: BILL_NODE_NAMES.confirm, 付款结果: BILL_NODE_NAMES.pay,
}
/** 从留痕里按节点名摊出「每个节点谁做的」。
 *  本仓 logs 是时间正序（新痕 push 在尾，与申请 steps 同向），所以顺着走、后写的覆盖先写的 ——
 *  驳回重传过的那一轮以最后一轮为准。SRC 的 logs 新的在前，它先 reverse 再走，殊途同归。
 *  按节点顺序排满五格：buildFlow 名字对不上时按位置兜底，缺一个会把别的节点的人挪过来。 */
export function billSteps(b: Pick<SettleBill, 'logs' | 'genBy' | 'genAt' | 'genAcct'>): SettleStep[] {
  const got: Record<string, { who: string, at: string, acct?: string }> = {
    供应商发起: { who: b.genBy || '', at: b.genAt || '', acct: b.genAcct || '' },
  }
  for (const l of b.logs) {
    const node = BILL_LOG_NODE[l.act]
    if (node) got[node] = { who: l.who, at: l.at, acct: l.acct ?? '' }
  }
  return BILL_NODES.map((n) => {
    // got 命中的格覆盖默认空值 (有意覆盖); Partial 标注防 TS2783「字面量必被 spread 覆盖」误报
    const g: Partial<Pick<SettleStep, 'who' | 'at' | 'acct'>> | undefined = got[n.n]
    return { node: n.n, ok: true, who: '', acct: '', at: '', role: n.role, note: '', ...(g ?? {}) }
  })
}

/** 结算单时间线的候选人（本仓无服务端通讯录，一律由调用方按档案现算注入，口径同 applyFlow） */
export interface BillFlowCtx {
  /** 供应商侧那两格的人（对接人） */
  supplier?: ApplyFlowPerson[]
  /** 财务审批 / 财务确认 / 付款三格的人 */
  finance?: ApplyFlowPerson[]
}

/** 审批流时间线工厂 (申请链与结算单链共用): 节点定义 + 当前位置 + 留痕 → 统一节点数组 (SRC buildFlow 同位)。
 *  留痕按节点名对上，对不上按顺序兜底 —— 老数据可能没有对应的 node 名。
 *  候选人按**节点**取而不是按状态：申请链一状态对一节点，结算单链不是
 *  （「供应商发起」没有等待态、链外态另定停在第几格），按状态取就得给节点编造状态。
 *  拆分随结算单域下沉: hub 的 applyFlow 与本模块的 billFlow 各自调这一份。 */
export function buildFlow(defs: ApplyNodeDef[], curIdx: number, steps: SettleStep[], rejected: string | null, candsOf: (d: ApplyNodeDef) => ApplyFlowPerson[], candsNoteOf: (d: ApplyNodeDef) => string): ApplyFlowNode[] {
  const done = steps.filter((x) => x.ok !== false)
  const fails = steps.filter((x) => x.ok === false)
  return defs.map((d, i) => {
    const st: ApplyFlowSt = rejected && i === curIdx ? 'no'
      : i < curIdx ? 'done' : i === curIdx ? 'cur' : 'wait'
    // append-only 正序留痕：同一节点过多次取最后一条（驳回重走后以最新一轮为准）
    const log = st === 'no'
      ? [...fails].reverse().find((x) => x.node === d.n)
      : [...done].reverse().find((x) => x.node === d.n) ?? done[i]
    const active = st === 'done' || st === 'no'
    return {
      ...d,
      st,
      who: active && log ? log.who : '',
      acct: active && log ? log.acct ?? '' : '',
      at: active && log ? log.at : '',
      note: st === 'no' ? (log?.note || rejected || '') : st === 'done' && log ? log.note : '',
      cands: active ? undefined : candsOf(d),
      candsNote: candsNoteOf(d),
    }
  })
}

/** 单条动作日志折成一条「驳回格」留痕：节点名由落态决定，人/账号/时间取真实处置人那条 */
function failStepOf(node: string, log: BillLog | undefined, note: string): SettleStep | null {
  if (!log) return null
  return { node, ok: false, who: log.who, acct: log.acct ?? '', role: '', at: log.at, note }
}

/**
 * 结算单审批流：供应商发起 → 财务审批 → 供应商上传材料 → 财务确认 → 付款。
 * 「供应商发起」这一格恒为已过（单子存在就是证据），所以链内当前位置 = 状态在链里的下标 + 1。
 * 链外态各标在**实际处置那一格**并带处置人：财务审批退回 → 财务审批；财务驳回 → 财务确认；
 * 供应商撤回 → 供应商发起；支付失败 → 付款。之前已过节点照常显示各自审批人。
 */
export function billFlow(b: SettleBill, ctx?: BillFlowCtx): ApplyFlowNode[] {
  const logs = b.logs
  const i = BILL_FLOW.indexOf(b.state as BillState)
  let cur = i < 0 ? 1 : i + 1
  if (b.state === BILL_FINAL) cur = BILL_NODES.length
  // 支付中与待付款同停「付款」格 (分次登记中, 钱还没付清; 链下标 4+1=5 会越出五节点, 收回到 4)
  if (b.state === BILL_KEYS.paying) cur = 4
  let rejected: string | null = null
  let act: string | undefined
  let failStep: SettleStep | null = null
  if (b.state === BILL_OFF.back) {
    // 已退回三种成因（财务审批退回 / 供应商撤回 / 财务作废）共用一态：谁在留痕里后出现算谁
    let retIdx = -1
    let wdIdx = -1
    let voidIdx = -1
    logs.forEach((l, k) => {
      if (l.act === '财务审批退回') retIdx = k
      else if (l.act === '撤回结算单') wdIdx = k
      else if (l.act === '作废结算单') voidIdx = k
    })
    if (voidIdx > retIdx && voidIdx > wdIdx) {
      rejected = b.rejectNote || '结算单已作废，申请已释放，可重新发起'
      cur = 1
      act = '已作废'
      failStep = failStepOf(BILL_NODE_NAMES.approve, logs[voidIdx], rejected)
    } else if (wdIdx > retIdx || (retIdx < 0 && b.rejectNote === BILL_WITHDRAW_NOTE)) {
      rejected = b.rejectNote || BILL_WITHDRAW_NOTE
      cur = 0
      act = '已撤回'
      failStep = failStepOf(BILL_NODE_NAMES.launch, logs[wdIdx], rejected)
    } else {
      rejected = b.rejectNote || '财务未批准，申请已释放，可重新发起'
      cur = 1
      act = '已退回'
      failStep = failStepOf(BILL_NODE_NAMES.approve, retIdx >= 0 ? logs[retIdx] : undefined, rejected)
    }
  } else if (b.state === BILL_OFF.reject) {
    rejected = b.rejectNote || '财务驳回，供应商需重新上传'
    cur = 3
    act = '已驳回'
    failStep = failStepOf(BILL_NODE_NAMES.confirm, [...logs].reverse().find((l) => l.act === '财务驳回'), rejected)
  } else if (b.state === BILL_OFF.fail) {
    const l = [...logs].reverse().find((x) => x.act === '付款结果')
    const reason = l ? l.detail.replace(/^支付失败[:：]?/, '').trim() : ''
    rejected = b.payNote || reason || '付款失败，可重新发起'
    cur = 4
    act = '支付失败'
    failStep = failStepOf(BILL_NODE_NAMES.pay, l, rejected)
  }
  const steps = billSteps(b)
  const nodes = buildFlow(
    BILL_NODES, cur, failStep ? [...steps, failStep] : steps, rejected,
    (d) => (ctx ? (d.code === 'supplier' ? ctx.supplier ?? [] : ctx.finance ?? []) : []),
    () => '',
  )
  if (act) {
    const no = nodes.find((n) => n.st === 'no')
    if (no) no.act = act
  }
  return nodes
}

/** 结算单状态的徽标色（SRC badgeOf 同位）: 三个链外落态都是红的，待付款/支付中是「钱在路上」而非「卡住了」 */
export function billTone(state: string): 'up' | 'down' | 'info' | 'warn' {
  if (state === BILL_FINAL) return 'up'
  if (state === BILL_OFF.fail || state === BILL_OFF.reject || state === BILL_OFF.back) return 'down'
  return state === BILL_KEYS.pay || state === BILL_KEYS.paying ? 'info' : 'warn'
}

/* ── 结算单行尾按钮集 (diff-R13 §4 31, SRC billActions 同位) ──
 * 「谁能点」按权限点过滤 (刀5-F1 收口, 原 F90 欠账)：逐动作对照 writeAcl ——
 * 财务审批通过/退回=/settle/bill-approve → settle.finApprove、上传材料=/settle/bill-upload → bill.upload、
 * 财务确认/驳回=/settle/bill-finance-confirm → bill.confirm、标记付款结果与重新发起付款=settle.pay 族
 * (bill-mark-result/bill-repay/mark-paid 同点)、备注=/settle/bill-paynote → bill.note；
 * 下载两枚是纯前端动作不闸。SRC 按 role==='supplier' 判下载/上传，本仓主站代供应商演示属既有偏离，
 * 点闸不恢复 role 维度。申请链那侧 applyRowActs 同刀收口。 */
export type BillActKey = 'download' | 'invoices' | 'upload' | 'aprOk' | 'aprNo' | 'finOk' | 'finNo' | 'note' | 'mark' | 'fail' | 'repay' | 'void'
export interface BillRowAct { k: BillActKey, t: string, primary: boolean }
/** 可作废的五个状态: 待供应商上传确认 / 待财务确认 / 待付款 / 已驳回 / 支付失败 (净已付为零且持财务审批点) */
export const BILL_VOID_FROM: BillState[] = [BILL_TRANSITIONS.upload.from, BILL_TRANSITIONS.confirm.from,
  BILL_TRANSITIONS.pay.from, BILL_OFF.reject, BILL_OFF.fail]
/** 可红冲的三个状态: 待付款 / 支付中 / 支付失败 (已付清为终态不可冲) */
export const BILL_REVERSE_FROM: BillState[] = [BILL_TRANSITIONS.pay.from, BILL_TRANSITIONS.payOff.from, BILL_OFF.fail]

export function billRowActs(b: Pick<SettleBill, 'state'> & { invFiles?: { id?: string }[], paidAmount?: number }, holds?: (point: string) => boolean): BillRowAct[] {
  // holds 缺省 = 不闸 (mock 轨/既有测试形态不变)
  const ok = (pt: string): boolean => holds === undefined || holds(pt)
  const out: BillRowAct[] = [{ k: 'download', t: '下载', primary: false }]
  if ((b.invFiles ?? []).some((f) => f.id)) out.push({ k: 'invoices', t: '下载发票', primary: false })
  if (b.state === BILL_FIRST && ok(PT['settle.finApprove'])) out.push({ k: 'aprOk', t: '财务审批通过', primary: true }, { k: 'aprNo', t: '退回', primary: false })
  if (BILL_UPLOAD_FROM.includes(b.state as BillState) && ok('bill.upload'))
    out.push({ k: 'upload', t: b.state === BILL_OFF.reject ? '重新上传并确认' : '上传材料并确认', primary: true })
  if (b.state === BILL_TRANSITIONS.confirm.from && ok('bill.confirm')) out.push({ k: 'finOk', t: '财务确认', primary: true }, { k: 'finNo', t: '驳回', primary: false })
  // 分次付款 (V319): 待付款/支付中都可登记付款 (主钮) 与标失败 (独立动作, 已付保留)
  if (BILL_PAY_FROM.includes(b.state as BillState) && ok(PT['settle.pay']))
    out.push({ k: 'mark', t: '登记付款', primary: true }, { k: 'fail', t: '标记支付失败', primary: false })
  if (b.state === BILL_OFF.fail && ok(PT['settle.pay'])) out.push({ k: 'repay', t: '重新发起付款', primary: true })
  if ([...BILL_PAY_FROM, BILL_FINAL, BILL_OFF.fail].includes(b.state as BillState) && ok('bill.note'))
    out.push({ k: 'note', t: '备注', primary: false })
  // 作废: 未付款 (净已付为零) 的五态且持财务审批点
  if (BILL_VOID_FROM.includes(b.state as BillState) && cents(b.paidAmount ?? 0) === 0 && ok(PT['settle.finApprove']))
    out.push({ k: 'void', t: '作废', primary: false })
  return out
}

/**
 * 结算单的支出归集状态（SRC billMatchLine 同位）。
 * 「支付成功」只说明标了已付，真正让这笔钱进收支看板的是**流水核销** —— 两件事分开讲，
 * 否则财务以为标了状态就万事大吉，而看板上那笔钱还挂在「非项目支出」。
 * flows 由调用方注入（规则层不 import 银行流水表）；归属按单子挂的申请现算。
 */
export function billMatchLine(
  b: Pick<SettleBill, 'id' | 'state' | 'amount' | 'applies'>,
  flows: readonly { writeOffTo?: string, state?: string, amount?: number }[],
  applies: readonly Pick<SettleApply, 'id' | 'proj'>[],
  projNameOf: (id: string) => string,
  matched?: number | null,
): { tone: string, badge: string, text: string } {
  // 看板后台化 (2026-11-07): 行上 flowMatched 在场优先吃 (服务端经 fin 域窗口按单下发,
  // 非名单角色没有 BANK_FLOWS 可扫); 缺键 (mock 轨) 回落本地扫 —— 两路同判据同值
  const done = matched != null
    ? matched
    : flows.reduce((s, f) => (f.writeOffTo === b.id && f.state === RECON_STATES.written ? s + (Number(f.amount) || 0) : s), 0)
  const tot = +b.amount || 0
  const projText = [...new Set(b.applies.map((id) => applies.find((a) => a.id === id)?.proj).filter(Boolean) as string[])]
    .map((p) => projNameOf(p)).join('、') || '—'
  if (done > 0.005) {
    return { tone: 'up', badge: done >= tot - 0.005 ? '已核销 全额' : '已核销 部分', text: `流水核销 ${money(done)} / ${money(tot)} 元 · 项目归属：${projText}` }
  }
  if (b.state === BILL_FINAL) return { tone: 'warn', badge: '已付款 · 待核销', text: '看板暂按单据挂载兜底计入；建议到「银行流水 · 支出核销」核到具体流水' }
  if (b.state === BILL_KEYS.pay || b.state === BILL_KEYS.paying) return { tone: 'info', badge: '在途支出', text: `归属已确认（${projText}），款未付清，本期不进收支看板` }
  return { tone: '', badge: '', text: '尚未进入付款环节' }
}

/* ── 供应商发起结算单: 可发起的分组 + 成单 (diff-R13 §4 25–30) ──
 * 聚合键是「打款公司 × **付款月份**」—— 结算单是付款凭证，按付款月份成单才对得上打款，
 * 所以「7 月的活和 6 月的活都在 8 月付」会合成一张。一张申请只能属于一张结算单：
 * 已经挂在任何一张单（applies 里有它）上的一律不出现；财务退回的单 applies 已清空，
 * 里面的申请自然回到这里。**bills 由调用方注入**（规则层零 import 数据层，见 hub 文件头）。 */

/** 一张待发起的结算单分组 */
export interface BillGenGroup {
  sup: string
  /** 付款月份（成单键） */
  payMonth: string
  payer: string
  /** 这张单覆盖了哪几个结算周期月 —— 跨月合并后没有它，看单的人认不出结的是哪几个月的活 */
  periods: string[]
  applies: SettleApply[]
  /** 金额合计（含奖惩，与本仓 bill.amount 口径一致；奖惩另出一格给详情用） */
  amount: number
  bonus: number
  /** 同一「供应商 × 付款月 × 打款公司」已有**在用**的单 → 这张是补结算（已退回作废的不算） */
  supplement: boolean
}
export function pendingGeneration(applies: SettleApply[], bills: SettleBill[] | null | undefined, sid: string): BillGenGroup[] {
  const bound = new Set((bills ?? []).flatMap((b) => b.applies))
  const map = new Map<string, BillGenGroup>()
  for (const a of applies) {
    if (a.sup !== sid || a.state !== APPLY_STATES.done || bound.has(a.id)) continue
    const key = `${a.payMonth}|${a.payer}`
    let g = map.get(key)
    if (!g) {
      g = {
        sup: sid, payMonth: a.payMonth, payer: a.payer, periods: [], applies: [], amount: 0, bonus: 0,
        supplement: (bills ?? []).some((b) => b.sup === sid && b.payMonth === a.payMonth && b.payer === a.payer && b.state !== BILL_OFF.back),
      }
      map.set(key, g)
    }
    g.applies.push(a)
    if (!g.periods.includes(a.month)) g.periods.push(a.month)
  }
  for (const g of map.values()) {
    g.amount = decSum(g.applies.map(applyTotal))
    g.bonus = decSum(g.applies.map(applyBonus))
    g.periods.sort()
  }
  return [...map.values()].sort((x, y) => y.payMonth.localeCompare(x.payMonth) || x.payer.localeCompare(y.payer))
}



/** 发起前的硬校验（与服务端 WriteGuard.checkBillApplies 同口径）: 每张申请必须已结算、
 *  属于这家供应商、没有挂在别的结算单上。返回理由，空串 = 可以发。 */
export function checkBillApplies(
  bill: Pick<SettleBill, 'id' | 'sup' | 'applies'>,
  applies: SettleApply[],
  bills: Pick<SettleBill, 'id' | 'applies'>[],
): string {
  const ids = bill.applies
  if (!ids.length) return '结算单至少要包含一张结算申请'
  if (new Set(ids).size !== ids.length) return '同一张结算申请在这张结算单里出现了两次'
  for (const id of ids) {
    const a = applies.find((x) => x.id === id)
    if (!a) return `结算申请 ${id} 不存在`
    if (a.sup !== bill.sup) return `结算申请 ${id} 不是这家供应商的`
    if (a.state !== APPLY_STATES.done) return `结算申请 ${id} 还没审批完（当前：${a.state}），不能进结算单`
    const other = bills.find((b) => b.id !== bill.id && b.applies.includes(id))
    if (other) return `结算申请 ${id} 已经在结算单 ${other.id} 里了 —— 一张申请只能属于一张结算单`
  }
  return ''
}

/* ── 付款时机与拆批 (BR-STL-16.4) ──
 * 旧规则按「生成日 ≥ 25 号」判月中批并入月末批 —— 那把"什么时候付钱"埋进了
 * "什么时候点的生成按钮"，业务上没人预测得了。现在只看付款月 15 号过没过。
 * 拆批随发起权一起搬到成单那一刻（财务审批只批单子，财务确认不再重算批次）。 */
export const MID_DAY = 15
function monthEndDay(month: string): number {
  const [y, m] = month.split('-').map(Number)
  return new Date(y ?? 1970, m ?? 1, 0).getDate()
}
export function payDates(payMonth: string): { mid: string, end: string } {
  return {
    mid: `${payMonth}-${String(MID_DAY).padStart(2, '0')}`,
    end: `${payMonth}-${String(monthEndDay(payMonth)).padStart(2, '0')}`,
  }
}
export interface BillBatch { mid: number, end: number, note: string }
/** 按申请的付款方式拆批: 月中全付/月末全付/月中月末各半，付款月 15 号已过则月中批并入月末批 */
export function splitBatch(amount: number, way: string, payMonth: string, today: string): BillBatch {
  const d = payDates(payMonth)
  const midGone = payMonth === String(today || '').slice(0, 7) && String(today) > d.mid
  const foot = `月中批 ${d.mid} · 月末批 ${d.end}`
  if (way.startsWith('月末')) return { mid: 0, end: amount, note: `月末全付（${d.end}）` }
  if (way.includes('各半')) {
    if (midGone) {
      return { mid: 0, end: amount, note: `月中月末各半，但付款月 ${payMonth} 的 ${MID_DAY} 号已过，月中那一半并入月末批（${d.end}）` }
    }
    const half = splitHalf(amount)
    return { mid: Number(half.mid), end: Number(half.end), note: `月中月末各半 · ${foot}` }
  }
  return midGone
    ? { mid: 0, end: amount, note: `月中全付，但付款月 ${payMonth} 的 ${MID_DAY} 号已过，并入月末批（${d.end}）` }
    : { mid: amount, end: 0, note: `月中全付（${d.mid}）` }
}

/** 发起弹窗那行付款日预显（SRC ApplyForm `splitBatch(100, …).note` 同位）：金额对文案没有影响，
 *  故用一个样板金额调拆批，**预显与成单走的是同一份 splitBatch**，不再在弹窗里自己拼日期 */
export function splitBatchNote(way: string, payMonth: string, today: string): string {
  if (!/^\d{4}-\d{2}$/.test(payMonth || '')) return ''
  return splitBatch(100, way, payMonth, today).note
}

/** 成单拆批 (逐张申请按各自付款方式拆出后汇总; 方式一致沿用现文案, 混合写「按各申请付款方式拆批」) */
export function splitBatchGroup(applies: Pick<SettleApply, 'way' | 'lines'>[], payMonth: string, today: string): BillBatch {
  let mid = '0'
  let end = '0'
  for (const a of applies) {
    const s = splitBatch(linesTotal(a.lines), a.way, payMonth, today)
    mid = moneyAdd(mid, s.mid)
    end = moneyAdd(end, s.end)
  }
  const midNum = Number(mid)
  const endNum = Number(end)
  const firstWay = applies[0]?.way ?? ''
  const sameWay = applies.every((a) => a.way === firstWay)
  const note = sameWay
    ? splitBatch(Number(moneyAdd(mid, end)), firstWay, payMonth, today).note
    : `月中 ${intFmt(midNum)} · 月末 ${intFmt(endNum)}（按各申请付款方式拆批）`
  return { mid: midNum, end: endNum, note }
}

/** 一次结算单动作要改什么: 落态/随行 patch + 要追加的那一条留痕。
 *  痕落在头还是尾是落库细节（本仓 bill.logs  chronological 追加，与申请 steps 同向），
 *  所以这里只出单条 log，由 src/data/settles.ts 决定往哪头插 —— 与 applyStepPlan 同款两段式 */
// 结算单动作补丁与校验纯逻辑已拆至 ./settleBillPatch.ts
