// 结算域·结算单动作补丁与校验纯逻辑 — 从 biz/settleBill.ts 拆出控文件长
// 单向消费 biz/settleBill 的状态机枚举与拆批函数, 零循环依赖。
import type { BillFile, BillLog, BillPayment, PayNoteLog, SettleBill } from '@/data/settles'
import { intFmt, money } from '@/utils/format'
import { decNumber, decSub, parseDec } from './decimal'
import { cents, moneyAdd, moneyDiff, moneySub } from './money'
import { PT } from '@/permPoints'
import {
  BILL_FINAL,
  BILL_FIRST,
  BILL_OFF,
  BILL_REVERSE_FROM,
  BILL_TRANSITIONS,
  BILL_WITHDRAW_NOTE,
  ZERO,
  cmpDec,
  decOrZero,
  splitBatchGroup,
  type BillGenGroup,
  type BillState,
} from './settleBill'

export interface BillPatch {
  patch: Partial<SettleBill>
  log: BillLog
}
/** `byAcct` = 操作人的登录账号 (U08)。不叫 `acct`: 结算单这一侧的 `acct` 是**收款账号**
 *  (本函数的调用方里两个都有，同名就把「谁做的」和「打到哪个卡」记成一件事了)。 */
function mkBillLog(ctx: { by: string, at: string, byAcct?: string }, act: string, detail: string): BillLog {
  return { at: ctx.at, who: ctx.by, acct: ctx.byAcct ?? '', act, detail }
}

/** 发起结算单（供应商）: id 由调用方发号（本仓 `nextBillCode` 本地算，补结算的 `-B` / `-B2` 判重都在那头；
 *  原站服务端发号，门户只看得到自己的单）。状态落在「待财务审批」，财务批了才进入上传材料。 */
export function buildBill(
  g: BillGenGroup,
  ctx: { id: string, by: string, at: string, byAcct?: string, agreementNo?: string, acct?: { id?: string, bank: string, bankNo?: string, acct: string, holder?: string } | null },
): SettleBill {
  const b = splitBatchGroup(g.applies, g.payMonth, ctx.at)
  return {
    id: ctx.id, // -B 尾巴由发号器带(buildBill 再拼一次就成了 -B-B)
    sup: g.sup, payer: g.payer,
    month: g.periods[0] ?? g.payMonth, payMonth: g.payMonth, periods: [...g.periods],
    amount: g.amount, bonus: g.bonus,
    applies: g.applies.map((a) => a.id),
    state: BILL_FIRST, supplement: g.supplement,
    genAt: ctx.at.slice(0, 10), genBy: ctx.by, genAcct: ctx.byAcct ?? '',
    stampFiles: [], invFiles: [],
    payNote: '', payNoteLogs: [], costAt: '', costNode: '',
    ver: 1, rejectNote: '', released: [], rounds: [],
    agreementNo: String(ctx.agreementNo ?? '').trim(),
    ...(ctx.acct?.id ? { accountId: ctx.acct.id } : {}),
    acct: ctx.acct?.acct ?? '', bank: ctx.acct?.bank ?? '',
    bankNo: ctx.acct?.bankNo ?? '', holder: ctx.acct?.holder ?? '',
    mid: b.mid, end: b.end, batchNote: b.note,
    logs: [mkBillLog(ctx, '发起结算单', `聚合 ${g.applies.length} 张已结算申请${g.supplement ? '（补结算）' : ''}，待财务审批`)],
  }
}

/**
 * 财务审批（第一关）。
 *   通过 → 待供应商上传确认（收款账户发起时已绑，审批只读不改绑，之后付款不再变）；
 *   退回 → 已退回: 单子作废、申请释放，供应商可以重新发起重选账户。
 */
export function billApprovePatch(
  b: SettleBill, pass: boolean, note: string,
  ctx: { by: string, at: string, byAcct?: string },
): BillPatch {
  const n = String(note).trim()
  if (pass) {
    return {
      patch: { state: BILL_TRANSITIONS.approve.to, rejectNote: '' },
      log: mkBillLog(ctx, '财务审批通过', `收款账户 ${b.bank || '—'} · ${b.acct || '—'}，待供应商上传盖章件与发票${n ? `；${n}` : ''}`),
    }
  }
  const ids = b.applies.slice()
  return {
    patch: { state: BILL_OFF.back, rejectNote: n, applies: [], released: ids },
    log: mkBillLog(ctx, '财务审批退回', `${n}（${ids.length} 张申请已释放，可重新发起）`),
  }
}

/**
 * 供应商撤回（仅「待财务审批」窗口，守卫在数据层/端点）:
 *   与财务退回同构 —— 单子作废、申请释放，供应商可重新发起; 不新增状态，不填理由。
 */
export function withdrawPatch(b: SettleBill, ctx: { by: string, at: string, byAcct?: string }): BillPatch {
  return {
    patch: { state: BILL_OFF.back, rejectNote: BILL_WITHDRAW_NOTE, applies: [], released: b.applies.slice() },
    log: mkBillLog(ctx, '撤回结算单', `（${b.applies.length} 张申请已释放，可重新发起）`),
  }
}

/** 审批判据: acct = 单上发起时绑定的收款账户（空 = 历史占位单，只能退回重发）；退回意见必填 */
export function checkBillApprove(pass: boolean, note: string, acct: string): string {
  if (pass && !acct) return '这张单没有绑定收款账户 —— 请退回，让供应商重新发起并选择账户'
  if (!pass && !String(note).trim()) return '退回意见必填 —— 供应商要知道为什么没批，才能改好重发'
  return ''
}

/** 不是 PDF 的那几个文件（按扩展名）：盖章件与发票只收 PDF（0924-2 第 5 条） */
export function nonPdf(files: { name: string }[] | null | undefined): { name: string }[] {
  return (files ?? []).filter((f) => !/\.pdf$/i.test(String(f.name)))
}
/**
 * 材料前置硬校验（BR-BILL-1）: 返回的是**理由**，不是布尔 —— 按钮置灰了点了没反应，人不知道差什么。
 * 所以按钮照点，点了当场显示差什么。
 */
export function uploadWhy(stamps: { name: string }[], invs: { name: string }[]): string {
  const ns = nonPdf(stamps)
  const ni = nonPdf(invs)
  return !stamps.length && !invs.length ? '盖章件与发票都还没上传'
    : !stamps.length ? '还差盖章件'
      : !invs.length ? '还差发票'
        : ns.length ? `盖章件只能是 PDF（${ns.map((f) => f.name).join('、')} 不是）`
          : ni.length ? `发票只能是 PDF（${ni.map((f) => f.name).join('、')} 不是）` : ''
}

/** 供应商上传盖章件+发票并确认 → 待财务确认；驳回后重传才算新一轮（第一次上传不该显示 v2） */
export function uploadPatch(b: SettleBill, stamps: BillFile[], invs: BillFile[], ctx: { by: string, at: string, byAcct?: string }): BillPatch {
  const ver = (b.ver || 1) + (b.state === BILL_OFF.reject ? 1 : 0)
  return {
    patch: { stampFiles: stamps.slice(), invFiles: invs.slice(), ver, state: BILL_TRANSITIONS.upload.to, rejectNote: '' },
    log: mkBillLog(ctx, '上传材料并确认', `盖章件 ${stamps.length} 份 + 发票 ${invs.length} 张，状态 → ${BILL_TRANSITIONS.upload.to}（v${ver}）`),
  }
}

/**
 * 财务确认 / 驳回。
 * 驳回要**归档整轮材料快照**：驳回针对的就是这一轮的盖章件与发票，被下一轮覆盖之后，
 * 事后查不到财务当时看的是什么（文件本身不删，只是把这一轮记下来）。
 */
export function finConfirmPatch(b: SettleBill, pass: boolean, note: string, ctx: { by: string, at: string, byAcct?: string }): BillPatch {
  const n = String(note).trim()
  if (pass) {
    const patch: Partial<SettleBill> = { state: BILL_TRANSITIONS.confirm.to, rejectNote: '' }
    const pn = payNotePatch(b, n, ctx)
    if (pn) Object.assign(patch, pn)
    return {
      patch,
      log: mkBillLog(ctx, '财务确认', `材料核对无误，进入待付款，拆批：月中 ${intFmt(b.mid)} / 月末 ${intFmt(b.end)}${n ? `；${n}` : ''}`),
    }
  }
  const round = b.rounds.length + 1
  return {
    patch: {
      state: BILL_OFF.reject, rejectNote: n, stampFiles: [], invFiles: [],
      rounds: [...b.rounds, { ver: round, at: ctx.at, by: ctx.by, result: '已驳回', note: n, stampFiles: [...b.stampFiles], invFiles: [...b.invFiles] }],
    },
    log: mkBillLog(ctx, '财务驳回', `${n}（第 ${round} 轮材料已归档）`),
  }
}

export function checkFinConfirm(pass: boolean, note: string): string {
  return !pass && !String(note).trim() ? '驳回意见必填' : ''
}

/**
 * 待付款记录的网银打款备注 (BR-PAY-5): 只改这一格，不出留痕行 ——
 * 从「—」到「—」(即清空又没写新值)回 null, 表示没改动。
 */
export function payNotePatch(b: Pick<SettleBill, 'payNote' | 'payNoteLogs'>, val: string, ctx: { by: string, at: string }): { payNote: string, payNoteLogs: PayNoteLog[] } | null {
  const from = b.payNote || '—'
  const to = String(val).trim()
  if (from === (to || '—')) return null
  return { payNote: to, payNoteLogs: [...b.payNoteLogs, { at: ctx.at, who: ctx.by, from, to: to || '—' }] }
}

/**
 * 分次付款进度派生单源 (V319, 登记即滚动口径 2026-12-11 拍板):
 * 待付 = amount - paidAmount; 未登记过付款按拆批分列月中/月末待付;
 * 一旦登记过付款, 月中缺口立即滚入月末待付 (月中待付=0, 月末待付=总待付) ——
 * 月中/月末应付 (mid/end) 是成单算死的列, 滚动只发生在读侧派生, 不改列。
 */
export interface PayProgress {
  paid: number, unpaid: number,
  midPaid: number, midUnpaid: number, endPaid: number, endUnpaid: number,
}
export function payProgress(b: Pick<SettleBill, 'amount' | 'mid' | 'end' | 'paidAmount'>): PayProgress {
  const totalDec = decOrZero(cents(b.amount))
  const paidRaw = decOrZero(cents(b.paidAmount))
  const paidDec = cmpDec(paidRaw, totalDec) > 0 ? totalDec : paidRaw
  const unpaidDec = decOrZero(moneyDiff(moneySub(totalDec, paidDec), 0))
  const midDec = decOrZero(cents(b.mid))
  const endDec = decOrZero(cents(b.end))
  const paid = decNumber(paidDec)
  const unpaid = decNumber(unpaidDec)
  if (paidDec.int <= 0n) {
    return { paid: 0, unpaid, midPaid: 0, midUnpaid: decNumber(midDec), endPaid: 0, endUnpaid: decNumber(endDec) }
  }
  const midPaidDec = cmpDec(paidDec, midDec) > 0 ? midDec : paidDec
  const endPaidDec = decOrZero(moneySub(paidDec, midPaidDec))
  return {
    paid, unpaid,
    midPaid: decNumber(midPaidDec), midUnpaid: 0,
    endPaid: decNumber(endPaidDec), endUnpaid: unpaid,
  }
}

/** 登记付款判据 (与服务端 SettleBillPayValidator 同口径): 日期必填、金额>0 且 ≤ 待付;
 *  超额红字与禁确定同用这一份 (checkBillApprove 同位) */
export function checkPayRegister(b: Pick<SettleBill, 'amount' | 'paidAmount'>, date: string, amount: number | string): string {
  if (!String(date).trim()) return '请选择付款日期'
  const amt = parseDec(amount)
  if (!amt || amt.int <= 0n) return '付款金额必须大于 0'
  const unpaidStr = moneyDiff(moneySub(b.amount, b.paidAmount), 0)
  if (cmpDec(amt, unpaidStr) > 0) {
    return `本笔付款金额超出待付金额 —— 当前待付 ${money(unpaidStr)} 元，请核对后再登记`
  }
  return ''
}

/**
 * 分次付款登记 (mock 轨落库计划; API 轨 POST /settle/bill-pay-register 整行回读)。
 * 部分 → 支付中 + 台账追一笔; 付清 → 支付成功 + 成本快照 (costAt=该笔付款日, 与服务端同口径)。
 * 批量 markPaid = 本函数 amount=全部待付、date=今天 的特例 (markBillPaidLocal 复用)。
 */
export function payRegisterPatch(
  b: SettleBill,
  ctx: { by: string, at: string, byAcct?: string, date: string, amount: number, note?: string },
): BillPatch {
  const totalStr = moneyDiff(b.amount, 0)
  const paidStr = moneyDiff(moneyAdd(b.paidAmount, ctx.amount), 0)
  const unpaidStr = moneySub(totalStr, paidStr)
  const settled = cmpDec(paidStr, totalStr) >= 0
  const n = String(ctx.note ?? '').trim()
  const patch: Partial<SettleBill> = {
    state: settled ? BILL_FINAL : BILL_TRANSITIONS.pay.to,
    paidAmount: Number(paidStr),
    unpaidAmount: Number(unpaidStr),
    payments: [...(b.payments ?? []), { id: `${b.id}-p${(b.payments?.length ?? 0) + 1}`, date: ctx.date, amount: ctx.amount, note: n, who: ctx.by, at: ctx.at, reversed: false }],
  }
  if (settled) {
    patch.costAt = ctx.date
    patch.costNode = 'E2-4'
  }
  if (n) {
    const pn = payNotePatch(b, n, ctx)
    if (pn) Object.assign(patch, pn)
  }
  const detail = settled
    ? `支付成功；成本计入「生产成本-项目成本 / 外协采购」${n ? `；备注：${n}` : ''}`
    : `已付 ${money(ctx.amount)}（${ctx.date}），累计已付 ${money(paidStr)} / 待付 ${money(unpaidStr)}`
  return { patch, log: mkBillLog(ctx, settled ? '付款结果' : '登记付款', detail) }
}

/**
 * 标记付款结果为「支付失败」(待付款/支付中均可标, 已付记录与金额保留)。成功那一支走登记付款/payRegisterPatch；
 * 失败**不留快照** —— 计入时点是打款完成，没打出去就不算成本。
 */
export function payFailPatch(_b: SettleBill, note: string, ctx: { by: string, at: string, byAcct?: string }): BillPatch {
  const n = String(note).trim()
  return {
    patch: { state: BILL_OFF.fail },
    log: mkBillLog(ctx, '付款结果', `支付失败${n ? `：${n}` : ''}`),
  }
}

/** 重新发起付款：失败原因必填 —— 不写的话，对账时说不清上一次为什么没打出去 */
export function checkRepay(note: string): string {
  return String(note).trim() ? '' : '请写明失败原因或处理动作，便于对账追溯'
}
/** 重付目标态：净已付 > 0 回「支付中」，否则回「待付款」 */
export function repayTargetState(b: Pick<SettleBill, 'paidAmount'>): BillState {
  return (Number(b.paidAmount) || 0) > 0 ? BILL_TRANSITIONS.pay.to : BILL_TRANSITIONS.pay.from
}
export function repayPatch(b: Pick<SettleBill, 'paidAmount'>, note: string, ctx: { by: string, at: string, byAcct?: string }): BillPatch {
  return { patch: { state: repayTargetState(b) }, log: mkBillLog(ctx, '重新发起付款', String(note).trim()) }
}

/** 作废意见必填判据 */
export function checkVoid(note: string): string {
  return String(note).trim() ? '' : '作废意见必填 —— 供应商要知道为什么被退'
}

/** 作废结算单 (未付款): 单据留档已退回、申请释放, 留痕「作废结算单」 */
export function voidPatch(b: SettleBill, note: string, ctx: { by: string, at: string, byAcct?: string }): BillPatch {
  const n = String(note).trim()
  const ids = b.applies.slice()
  return {
    patch: { state: BILL_OFF.back, rejectNote: n, applies: [], released: ids },
    log: mkBillLog(ctx, '作废结算单', `${n}（${ids.length} 张申请已释放，可重新发起）`),
  }
}

/** 红冲原因必填判据 (与服务端 STL-0049 同句) */
export function checkBillReverse(note: string): string {
  return String(note).trim() ? '' : '请写明冲正原因，便于对账追溯'
}

/** 该登记行能不能冲正: 未付清单 (待付款/支付中/支付失败) × 持 settle.pay × 原始行未冲 */
export function canReversePayment(
  b: Pick<SettleBill, 'state'>,
  p: Pick<BillPayment, 'amount' | 'reversed'>,
  holds?: (point: string) => boolean,
): boolean {
  if (!BILL_REVERSE_FROM.includes(b.state as BillState)) return false
  const amt = parseDec(p.amount)
  if (!amt || amt.int <= 0n || p.reversed) return false
  return holds === undefined || holds(PT['settle.pay'])
}

/** 红冲付款登记 (mock 轨落库计划): 原行标已冲反、追加等额负数行, 已付回减; 归零回待付款否则支付中 */
export function reverseBillPayPatch(
  b: SettleBill,
  payment: BillPayment,
  note: string,
  ctx: { by: string, at: string, byAcct?: string },
): BillPatch {
  const n = String(note).trim()
  const list = (b.payments ?? []).slice()
  let idx = -1
  if (payment.id != null) idx = list.findIndex((p) => p.id === payment.id)
  if (idx < 0) idx = list.indexOf(payment)
  if (idx < 0) {
    idx = list.findIndex((p) => {
      const amt = parseDec(p.amount)
      return amt != null && amt.int > 0n && !p.reversed
        && p.date === payment.date && cmpDec(p.amount, payment.amount) === 0 && p.at === payment.at
    })
  }
  const original = idx >= 0 ? list[idx]! : payment
  const amtDec = decOrZero(original.amount)
  const paidStr = moneyDiff(moneySub(b.paidAmount, original.amount), 0)
  const paidDec = decOrZero(paidStr)
  const totalStr = moneyDiff(b.amount, 0)
  const unpaidStr = moneyDiff(moneySub(totalStr, paidStr), 0)
  const next = list.map((p, i) => (i === idx ? { ...p, reversed: true } : p))
  next.push({
    id: `${b.id}-p${next.length + 1}`, date: ctx.at.slice(0, 10),
    amount: decNumber(decSub(ZERO, amtDec)), note: n,
    who: ctx.by, at: ctx.at, reversed: false,
  })
  const keepFailed = b.state === BILL_OFF.fail
  const state = keepFailed ? BILL_OFF.fail
    : (paidDec.int === 0n ? BILL_TRANSITIONS.pay.from : BILL_TRANSITIONS.pay.to)
  return {
    patch: {
      state,
      paidAmount: decNumber(paidDec), unpaidAmount: Number(unpaidStr), payments: next,
    },
    log: mkBillLog(ctx, '冲正付款登记', `冲正已付 ${money(amtDec)}（原付款日 ${original.date}）；原因：${n}`),
  }
}

/** 单张结算单未付余额 = amount - paidAmount (十进制精确相减, 两位小数) */
export function billUnpaid(b: Pick<SettleBill, 'amount' | 'paidAmount'>): number {
  return Number(moneyDiff(moneySub(b.amount, b.paidAmount), 0))
}

/** 结算单的网银打款备注：必须含结算单号，流水反查结算链靠它（BR-FLOW-6.2） */
export function billPayNoteText(b: Pick<SettleBill, 'id' | 'payNote'>): string {
  return `${b.payNote ? `${b.payNote} ` : ''}${b.id}`
}
