// 结算域·结算单写动作子模块 — 从 settles.ts 拆出控文件长
// 覆盖: 结算单发号/发起/下载/审批/撤回/作废/上传材料/财务确认/付款备注/标记失败/重新发起付款。
import { fetchBlob, patch, post } from '@/api/http'
import type { Envelope } from '@/data/helpers'
import { SUPPLIERS, type Supplier } from './suppliers'
import { nowStr, sessionName, sessionUser } from '@/utils/format'
import { downloadBlob } from '@/utils/csv'
import {
  SETTLE_API_ON,
  SETTLE_APPLIES,
  SETTLE_BILLS,
  applyBillPatch,
  applyBillRow,
  bodyOf,
  normalizeBill,
  sessionAcct,
  unwrap,
} from './settleStore'
import {
  BILL_FIRST,
  BILL_OFF,
  BILL_PAY_FROM,
  BILL_TRANSITIONS,
  BILL_UPLOAD_FROM,
  BILL_VOID_FROM,
  billApprovePatch,
  billDocName,
  buildBill,
  checkRepay,
  defaultAcct,
  finConfirmPatch,
  payFailPatch,
  payNotePatch,
  pendingGeneration,
  repayPatch,
  uploadPatch,
  uploadWhy,
  voidPatch,
  withdrawPatch,
  type BillState,
} from '@/biz/settle'
import type { BillFile, SettleBill } from './settles'

function supOf(id: string): Supplier | undefined {
  return SUPPLIERS.find((s) => s.id === id)
}

export interface BillGenOptions {
  who?: string
  acct?: string
  groupAccounts?: { payMonth: string, payer: string, agreementId: string, accountId?: string, acct: string }[]
}

/** 上传的真实文件元信息 (门户 File 转记录用) */
export interface UploadFileMeta { name: string; size: number; type: string; path?: string }

/** 结算单发号 SB-YYMM-Sxxx (补结算 -B/-B2 判重) */
export function nextBillCode(sup: string, payMonth: string, supplement: boolean): string {
  const base = `SB-${payMonth.slice(2, 7).replace('-', '')}-${sup.replace(/-/g, '')}`
  const used = new Set(SETTLE_BILLS.map((b) => b.id))
  for (let n = 0; n < 99; n++) {
    const cand = supplement ? (n === 0 ? `${base}-B` : `${base}-B${n + 1}`) : (n === 0 ? base : `${base}-${n + 1}`)
    if (!used.has(cand)) return cand
  }
  return `${base}-B99`
}

/** 供应商发起结算单：POST /settle/bill-generate (按分组独立绑定收款账户) */
export async function generateBillsFor(sid: string, opts: BillGenOptions = {}): Promise<{ created: SettleBill[] }> {
  if (!SETTLE_API_ON) {
    const by = opts.who || sessionName()
    const at = nowStr()
    const supplier = supOf(sid)
    const accounts = supplier?.accounts ?? []
    const created: SettleBill[] = []
    for (const g of pendingGeneration(SETTLE_APPLIES, SETTLE_BILLS, sid)) {
      const picked = opts.groupAccounts?.find((x) => x.payMonth === g.payMonth && x.payer === g.payer)
      const acct = (picked?.accountId ? accounts.find((a) => a.id === picked.accountId) : undefined)
        ?? accounts.find((a) => a.acct === (picked?.acct || opts.acct)) ?? defaultAcct(accounts)
      const agreement = supplier?.agreements?.find((a) => a.id === picked?.agreementId)
      const b = buildBill(g, { id: nextBillCode(sid, g.payMonth, g.supplement), by, byAcct: sessionAcct(by), at, agreementNo: agreement?.agreementNo ?? supplier?.agreementNo, acct })
      b.agreementSignedOn = agreement?.signedOn ?? supplier?.agreementSignedOn
      SETTLE_BILLS.push(b)
      created.push(b)
    }
    return { created }
  }
  const body = bodyOf({ sup: sid, ...(opts.acct ? { acct: opts.acct } : {}), ...(opts.groupAccounts?.length ? { groupAccounts: opts.groupAccounts } : {}) })
  const out = unwrap(await post<Envelope<{ created?: SettleBill[] }>>('/settle/bill-generate', body), '生成结算单')
  const created = (out.created ?? []).map(normalizeBill)
  for (const b of created) applyBillRow(b)
  return { created }
}

/** 下载结算单 .docx (服务端模板生成) */
export async function downloadBillDoc(b: Pick<SettleBill, 'id' | 'payMonth' | 'sup'>): Promise<void> {
  downloadBlob(billDocName(b, supOf(b.sup)), await fetchBlob(`/settle/bill-doc?id=${encodeURIComponent(b.id)}`))
}

/** 财务审批结算单 (第一关) */
export async function approveBill(b: SettleBill, pass: boolean, note = '', opts: { who?: string } = {}): Promise<void> {
  const by = opts.who || sessionName()
  if (!SETTLE_API_ON) {
    if (b.state !== BILL_TRANSITIONS.approve.from) return
    applyBillPatch(b, billApprovePatch(b, pass, note, { by, byAcct: sessionAcct(by), at: nowStr() }))
    return
  }
  applyBillRow(normalizeBill(unwrap(
    await post<Envelope<SettleBill>>('/settle/bill-approve', bodyOf({ id: b.id, pass, note })),
    '财务审批',
  )))
}

/** 供应商撤回结算单 (仅「待财务审批」窗口) */
export async function withdrawBill(b: SettleBill, who = ''): Promise<void> {
  const by = who || sessionName()
  if (!SETTLE_API_ON) {
    if (b.state !== BILL_FIRST) return
    applyBillPatch(b, withdrawPatch(b, { by, byAcct: sessionAcct(by), at: nowStr() }))
    return
  }
  applyBillRow(normalizeBill(unwrap(
    await post<Envelope<SettleBill>>('/settle/bill-withdraw', bodyOf({ id: b.id })),
    '撤回结算单',
  )))
}

/** 作废结算单 (未付款) */
export async function voidBill(b: SettleBill, note: string, who = ''): Promise<void> {
  const by = who || sessionName()
  if (!SETTLE_API_ON) {
    if (BILL_VOID_FROM.includes(b.state as BillState)) applyBillPatch(b, voidPatch(b, note, { by, byAcct: sessionAcct(by), at: nowStr() }))
    return
  }
  applyBillRow(normalizeBill(unwrap(await post<Envelope<SettleBill>>('/settle/bill-void', bodyOf({ id: b.id, note })), '作废结算单')))
}

/** 供应商上传盖章件+发票并确认 → 待财务确认 */
export async function billUpload(b: SettleBill, files: { stamps: UploadFileMeta[], invs: UploadFileMeta[] } | undefined, who = ''): Promise<void> {
  if (!SETTLE_API_ON) {
    if (!BILL_UPLOAD_FROM.includes(b.state as BillState)) return
    const by = who || sessionName()
    const at = nowStr()
    const stamps = files?.stamps ?? []
    const invs = files?.invs ?? []
    if (uploadWhy(stamps, invs)) return
    const allStamps: BillFile[] = [...b.stampFiles, ...stamps.map((f, i) => ({ id: `stamp-${b.id}-${b.stampFiles.length + i + 1}`, ...f, at, by }))]
    const allInvs: BillFile[] = [...b.invFiles, ...invs.map((f, i) => ({ id: `inv-${b.id}-${b.invFiles.length + i + 1}`, ...f, at, by }))]
    applyBillPatch(b, uploadPatch(b, allStamps, allInvs, { by, byAcct: sessionAcct(by), at }))
    return
  }
  applyBillRow(normalizeBill(unwrap(await post<Envelope<SettleBill>>('/settle/bill-upload', { id: b.id, ...(who ? { who } : {}), files }), '上传材料并确认')))
}

/** 财务确认材料: 通过 → 待付款; 驳回 → 已驳回并归档本轮材料快照 */
export async function billFinanceConfirm(b: SettleBill, pass = true, note = ''): Promise<void> {
  if (!SETTLE_API_ON) {
    if (b.state !== BILL_TRANSITIONS.confirm.from) return
    applyBillPatch(b, finConfirmPatch(b, pass, note, { by: sessionName(), byAcct: sessionUser(), at: nowStr() }))
    return
  }
  applyBillRow(normalizeBill(unwrap(
    await post<Envelope<SettleBill>>('/settle/bill-finance-confirm', bodyOf({ id: b.id, pass, note })),
    '财务确认',
  )))
}

/** 待付款记录备注：编辑 payNote 并留痕 */
export async function setBillPayNote(b: SettleBill, note: string, who = ''): Promise<void> {
  const by = who || sessionName()
  const pn = payNotePatch(b, note, { by, at: nowStr() })
  if (!SETTLE_API_ON) {
    if (pn) Object.assign(b, pn)
    return
  }
  if (!pn) return
  applyBillRow(normalizeBill(unwrap(await patch<Envelope<SettleBill>>('/settle/bill-paynote', { id: b.id, note }), '保存付款备注')))
}

/** 标记付款结果为「支付失败」 */
export async function markBillFailed(b: SettleBill, note = '', who = ''): Promise<void> {
  const by = who || sessionName()
  if (!SETTLE_API_ON) {
    if (!BILL_PAY_FROM.includes(b.state as BillState)) return
    applyBillPatch(b, payFailPatch(b, note, { by, byAcct: sessionAcct(by), at: nowStr() }))
    return
  }
  applyBillRow(normalizeBill(unwrap(
    await post<Envelope<SettleBill>>('/settle/bill-mark-result', bodyOf({ id: b.id, ok: false, note })),
    '标记付款结果',
  )))
}

/** 支付失败 → 重新发起付款 */
export async function repayBill(b: SettleBill, note: string, who = ''): Promise<void> {
  const by = who || sessionName()
  if (!SETTLE_API_ON) {
    if (b.state !== BILL_OFF.fail) return
    if (checkRepay(note)) return
    applyBillPatch(b, repayPatch(b, note, { by, byAcct: sessionAcct(by), at: nowStr() }))
    return
  }
  applyBillRow(normalizeBill(unwrap(
    await post<Envelope<SettleBill>>('/settle/bill-repay', bodyOf({ id: b.id, note })),
    '重新发起付款',
  )))
}
