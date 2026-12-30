// 发票台账 + 后端双轨接线 — 原站单表模型 (dir=销项|进项), AR 页展示销项、AP 页进项面板读同源 (docs/dom/ar.md)
// 销项 11 张开票日期/金额照抄原站快照(客户/项目重映射到本仓档案); 进项 2 张自 settles.ts 迁入;
// 另 6 张为开票汇总表独有、明细中不可见的历史票(「幽灵票」), 2026-09-22 设计轮定: 补进台账, 汇总由现算复现原站矩阵
//
// 双轨 (契约 docs/api-contracts/ar.md §2/§3): C7 退役后缺省(未设置 VITE_API_DOMAINS)实 API;
// 'mock' 显式全 mock (回归用), 逗号清单只开清单内域。开关开时
// 启动即预取三读端点(GET /api/receivables、/api/invoices、/api/custMap, B5 起)分别 splice 换水,
// 写动作转 /api/ar/<action>, 成功回 data=重读后的该行(splice 重注); 发票键=no、custMap 键定位用 pdf、应收键=id 单号。
// launchInvoice API 轨只调 /ar/invoice-launch 单端点(后端 @Transactional 三写), data={inv,ar} 两行分别重注,
// 不再本地调 arCreateFromInvoice/arAdvanceProj —— 本域不直改 PROJECTS, 项目行由下次换水收敛。
// —— ensureArsBoot 落在本文件而非 receivables.ts 的理由: 钩子要一次回灌三键, INVOICES/CUST_MAP 是本文件所有物,
// 放 receivables.ts 则它必须反向 import 本文件 → 与本文件 import arCreateFromInvoice 成环。本文件单向依赖
// receivables(其 import 先于本模块体求值完, RECEIVABLES 恒就绪), 自挂只读本模块 const(env 派生),
// 两个求值方向都安全; receivables.ts 不 import 本文件, 开关表达式私有复制, 从根上消除循环。

import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { seedRows, makeBoot, unwrap, unwrapVoid, unwrapRow, withArrayKeys, type Envelope } from '@/data/helpers'
import { arCreateFromInvoice, RECEIVABLES, type Receivable } from './receivables'
import { arAdvanceProj } from './projects'
import { MOCK_PERIODS, type MockCustomerPeriod } from './settleCustomerMemory'
import { csvRow } from '@/utils/csv'
import { diffOcrFields, OCR_FIELD_NAMES } from '@/biz/arOcr'
import { decAdd, decDiv, decFixed, decShift, moneyFixed, parseDec } from '@/biz/decimal'
import { moneyAdd, moneyEqual, moneySub, moneySum } from '@/biz/money'
import { domainOn } from '@/utils/apiDomains'
import { CUST_MAP_SEED, INVOICES_SEED } from './invoices.seed'
import { PAY_STATES, INV_DEDUCTS } from '@/biz/state-texts.gen'

/** 发票收款态词单源 (Q25 三期): 词面收编 C2 生成链 (state-texts.gen.ts), re-export 保原名,
 *  比较引键 (PAY_STATES.paid 式), 不再散字面量 */
type PayState = (typeof PAY_STATES)[keyof typeof PAY_STATES]

export interface InvoiceLink {
  settleId: string
  attributionMonth: string
  startOn: string
  endOn: string
  linkAmount: string
  settleAmount: string
}

export interface InvoiceAttachment {
  id?: string
  name: string
  size?: number
  type?: string
  path: string
}

interface InvoiceSource {
  attachments?: InvoiceAttachment[]
  ocrRaw?: Record<string, string> | null
  confirmed?: Record<string, string> | null
  diff?: Record<string, { before?: string, after?: string }> | null
}

export interface Invoice {
  no: string // 发票号码
  dir: '销项' | '进项'
  pay: PayState
  tax: string // 税率
  date: string // 开票日期
  proj: string // 项目 id
  type: '专票' | '普票'
  amount: number // 价税合计(含税), 红冲为负
  deduct: InvoiceDeduct
  customer: string // 销项=客户 id, 进项=供应商 id
  /** 客户显示简称 (B5 Q-C 行内字段, 服务端解析; 进项恒空 — 显示名走结算单合成行 seller) */
  customerShort?: string
  /** 后端发票主键 (ticket 04 更正/关联以 id 定位; mock 种子可空, 空时用票号) */
  id?: string
  buyerName?: string
  buyerTaxId?: string
  sellerName?: string
  sellerTaxId?: string
  amountExcl?: string
  taxAmount?: string
  /** 销项关联状态: 待关联结算 / 已关联 (进项空串) */
  linkStatus?: string
  linkedAmount?: string
  links?: InvoiceLink[]
  source?: InvoiceSource | null
  receivableId?: string
  receivableState?: string
  receivedOn?: string
  receivableAmount?: string
  receiptDiff?: string
  version?: number
}

/** 销项发票关联状态 (与后端 ArConstants 同词面) */
export const INV_LINK_STATES = { pending: '待关联结算', linked: '已关联' } as const

export const INV_TYPES = ['专票', '普票']
export const INV_TAX_RATES = ['13%', '9%', '6%', '3%', '1%']
/** 抵扣方式词单源 (Q24 词表收编): 词面收编 C2 生成链, re-export 保原名, 比较引键 (INV_DEDUCTS.pending 式),
 *  下拉吃 INV_DEDUCT_LIST (Object.values 序 = 生成链 order 序, 与原下拉序一致) */
type InvoiceDeduct = (typeof INV_DEDUCTS)[keyof typeof INV_DEDUCTS]
export const INV_DEDUCT_LIST = Object.values(INV_DEDUCTS)

// reactive 包一层: 换水/写后回灌都是原地 mutate, 视图的 computed 自然重算 (projects.ts 同款)
export const INVOICES = reactive<Invoice[]>(seedRows('ar', INVOICES_SEED))

/** 销项票, 按开票日期降序 (原站明细列序) */
export function outputInvoices(): Invoice[] {
  return INVOICES.filter((v) => v.dir === '销项').sort((a, b) => b.date.localeCompare(a.date))
}

/** 销项统计卡: 张数/合计(红冲负数自然抵扣)/红冲张数 */
export function outputInvoiceStats(): { count: number, total: number, redCount: number } {
  const out = outputInvoices()
  return {
    count: out.length,
    total: out.reduce((s, v) => s + v.amount, 0),
    redCount: out.filter((v) => v.pay === '红冲').length,
  }
}

/** 票据管理 (/invoices) 全量 4 KPI 的语义下沉 (SRC biz/finance.js invoiceStats 同口径):
 *  入参是合并后的全量票行 (销项台账 + 进项含结算单合成行), 红冲=金额为负、既数出来也不从合计剔掉 */
interface InvStatRow { dir: string, amount: number, deduct: string }
export function invoiceStats(rows: InvStatRow[] | undefined): { out: number, outAmount: number, in: number, inAmount: number, red: number, pending: number } {
  const list = rows || []
  const out = list.filter((i) => i.dir === '销项')
  const inn = list.filter((i) => i.dir === '进项')
  const sum = (a: InvStatRow[]): number => a.reduce((s, i) => s + (+i.amount || 0), 0)
  return {
    out: out.length,
    outAmount: sum(out),
    in: inn.length,
    inAmount: sum(inn),
    red: list.filter((i) => (+i.amount || 0) < 0).length,
    pending: list.filter((i) => i.deduct === '待认证').length,
  }
}

// —— 客户名称映射: PDF 购方全称 → 客户主档; 汇总名吃行内 customerShort (B5 Q-C 服务端解析) ——
export interface CustMapRow {
  pdf: string
  cust: string
  /** 客户显示简称 (B5 Q-C 行内字段, 服务端解析; mock 轨种子同键自洽) */
  customerShort?: string
}

export const CUST_MAP = reactive<CustMapRow[]>(seedRows('ar', CUST_MAP_SEED))

/** 新增映射: pdf 非空且查重 (mock 轨重复静默 false; API 轨 AR-0004 上抛) */
export async function addCustMap(pdf: string, cust: string): Promise<boolean> {
  if (!AR_API_ON) {
    if (!pdf || !cust || CUST_MAP.some((m) => m.pdf === pdf)) return false
    CUST_MAP.push({ pdf, cust })
    return true
  }
  const env = await post<Envelope<CustMapRow>>('/ar/custmap-add', { pdf, cust })
  unwrapVoid(env, '新增映射')
  if (env.data) applyMapRow(env.data)
  return true
}

/** 编辑映射: pdf 查重排除自身 (契约 index→id: bootstrap 行无 id 字段, 以旧 pdf 充当行标识上送, 见报告) */
export async function updateCustMap(index: number, pdf: string, cust: string): Promise<boolean> {
  if (!AR_API_ON) {
    const m = CUST_MAP[index]
    if (!m || !pdf || !cust) return false
    if (CUST_MAP.some((x, i) => i !== index && x.pdf === pdf)) return false
    m.pdf = pdf
    m.cust = cust
    return true
  }
  const old = CUST_MAP[index]
  if (!old) return false // 越界静默, 与 mock 语义一致
  const env = await post<Envelope<CustMapRow>>('/ar/custmap-update', { id: old.pdf, pdf, cust })
  unwrapVoid(env, '编辑映射')
  if (env.data) {
    const row = env.data
    // 行标识(旧 pdf)可能被本次修改抹掉, 先按旧 pdf 定位、退而按回读行定位
    const i = CUST_MAP.findIndex((m) => m.pdf === old.pdf || m.pdf === row.pdf)
    if (i >= 0) CUST_MAP.splice(i, 1, row)
    else CUST_MAP.push(row)
  }
  return true
}

// —— 开票汇总表: 按客户汇总名 × 开票月份聚合, 负数(红冲)自然抵扣, 空格填 0 ——
export interface InvSummaryRow { name: string, cells: number[], total: number }
interface InvSummary { year: number, rows: InvSummaryRow[], totalCells: number[], grand: number }

export function invSummary(year = 2026): InvSummary {
  const byShort = new Map<string, number[]>()
  for (const v of outputInvoices()) {
    if (!v.date.startsWith(String(year))) continue
    // 汇总行名吃行内 customerShort (B5 Q-C: 服务端解析, 禁拉客户主档拼显示)
    const name = v.customerShort || v.customer
    const m = v.date.slice(5, 7)
    let cells = byShort.get(name)
    if (!cells) {
      cells = Array.from({ length: 12 }, () => 0)
      byShort.set(name, cells)
    }
    cells[Number(m) - 1] = (cells[Number(m) - 1] ?? 0) + v.amount
  }
  const rows = [...byShort.entries()]
    .map(([name, cells]) => ({ name, cells, total: cells.reduce((s, x) => s + x, 0) }))
    .sort((a, b) => b.total - a.total)
  const totalCells = Array.from({ length: 12 }, (_, i) => rows.reduce((s, r) => s + (r.cells[i] ?? 0), 0))
  return { year, rows, totalCells, grand: totalCells.reduce((s, x) => s + x, 0) }
}

/** 汇总表 → CSV 文本 (导出用, 客户端 Blob 下载) */
export function invSummaryCsv(sum: InvSummary): string {
  const head = ['名称', ...Array.from({ length: 12 }, (_, i) => `${i + 1}月份`), '合计']
  const lines = [csvRow(head)]
  for (const r of sum.rows) lines.push(csvRow([r.name, ...r.cells, r.total]))
  lines.push(csvRow(['合计', ...sum.totalCells, sum.grand]))
  return lines.join('\n')
}

/** 票面「预览 / 下载」钮的回执 (/invoices 明细与 /ap 进项发票两处同源): 两页票面列都只存文件名、不接下载链,
 *  实体件挂在结算单的发票附件上 —— 如实指去结算管理取件, 不装作能预览 (2026-11-07 假入口清账) */
export function invoiceFileWhere(action: string): string {
  return `${action}：本页票面列只存了文件名、没接下载链。这张票的件挂在结算单的发票附件里，到「结算管理」的结算单里取件（E5 前的历史档只存了元数据，那边也没有实体件）`
}

export interface InvoiceAttachmentInput {
  name: string
  size: number
  type: string
  path: string
}

interface LaunchInvoiceInput {
  customer: string
  proj: string
  invoiceNo: string
  issuedOn: string
  type: string
  tax: string
  deduct: string
  amount: number
  amountExcl?: string
  taxAmount?: string
  buyerName?: string
  buyerTaxId?: string
  sellerName?: string
  sellerTaxId?: string
  /** 开票时可选合开本项目多期客户结算期; 空 = 待关联结算 */
  settleIds?: string[]
  /** 约定回款日 (可选; 缺省时对账异常中心按开票日起默认账期推算) */
  dueOn?: string
  attachment?: InvoiceAttachmentInput
  ocrRaw?: Record<string, string>
}

export interface UpdateInvoiceInput {
  id: string
  customer?: string
  proj?: string
  invoiceNo?: string
  issuedOn?: string
  type?: string
  tax?: string
  deduct?: string
  amount?: number
  amountExcl?: string
  taxAmount?: string
  buyerName?: string
  buyerTaxId?: string
  sellerName?: string
  sellerTaxId?: string
  reason?: string
}

/** 票面三金额核对/推导 (与后端 ArInvoiceFieldSupport 同口径): 返回两位小数字符串 */
function resolveInvoiceAmounts(grossRaw: number, tax: string, exclRaw?: string, taxRaw?: string): { excl: string, taxAmount: string } {
  const gross = moneyFixed(grossRaw)
  const parse = (s: string | undefined): string | null | undefined => {
    if (s === undefined || s.trim() === '') return null
    return moneyFixed(s) || undefined
  }
  const excl = parse(exclRaw)
  const taxAmt = parse(taxRaw)
  if (excl === null && taxAmt === null) {
    const rateDec = parseDec(tax.replace('%', ''))
    const grossDec = parseDec(gross)
    if (rateDec && grossDec) {
      const divisor = decAdd(parseDec(1)!, decShift(rateDec, -2))
      const derivedDec = decDiv(grossDec, divisor, 2)
      if (derivedDec) {
        const derived = decFixed(derivedDec, 2)
        return { excl: derived, taxAmount: moneyFixed(moneySub(gross, derived)) }
      }
    }
    return { excl: gross, taxAmount: moneyFixed(0) }
  }
  if (excl === undefined || taxAmt === undefined) {
    throw new Error('票面金额不一致：不含税金额 + 税额 必须等于价税合计')
  }
  const finalExcl = excl ?? moneyFixed(moneySub(gross, taxAmt ?? 0))
  const finalTax = taxAmt ?? moneyFixed(moneySub(gross, excl ?? 0))
  const exclDec = parseDec(finalExcl)
  const taxDec = parseDec(finalTax)
  if (!exclDec || !taxDec || exclDec.int < 0n || taxDec.int < 0n
    || !moneyEqual(moneyAdd(finalExcl, finalTax), gross)) {
    throw new Error('票面金额不一致：不含税金额 + 税额 必须等于价税合计')
  }
  return { excl: finalExcl, taxAmount: finalTax }
}

/** OCR 原值只留声明字段键 (与后端 ArInvoiceFieldSupport 同口径; 空值不入) */
function cleanOcrRaw(raw: Record<string, string> | undefined): Record<string, string> {
  const out: Record<string, string> = {}
  for (const [k, v] of Object.entries(raw ?? {})) {
    if (!(k in OCR_FIELD_NAMES)) continue
    const text = String(v).trim()
    if (text) out[k] = text
  }
  return out
}

/** 提交前 OCR 原值 vs 人工确认值差异 (无 OCR 原值时不造差异) */
function ocrDiff(raw: Record<string, string>, confirmed: Record<string, string>): Record<string, { before: string, after: string }> {
  return Object.keys(raw).length ? diffOcrFields(raw, confirmed) : {}
}

function confirmedOf(inv: Invoice): Record<string, string> {
  return {
    invoiceNo: inv.no, issuedOn: inv.date, buyerName: inv.buyerName ?? '', buyerTaxId: inv.buyerTaxId ?? '',
    sellerName: inv.sellerName ?? '', sellerTaxId: inv.sellerTaxId ?? '', type: inv.type, tax: inv.tax,
    amountExcl: inv.amountExcl ?? '', taxAmount: inv.taxAmount ?? '', amount: moneyFixed(inv.amount),
    deduct: inv.deduct, customer: inv.customer, proj: inv.proj,
  }
}

function sourceOf(attachments: InvoiceAttachment[], raw: Record<string, string>, inv: Invoice): InvoiceSource {
  const confirmed = confirmedOf(inv)
  return { attachments, ocrRaw: raw, confirmed, diff: ocrDiff(raw, confirmed) }
}

/** mock 轨结算期关联行 (校验项目归属/重复/跨票抢占; selfId 更正/补关联时排除自身) */
function mockLinksFor(invoiceId: string | null, proj: string, settleIds: string[]): InvoiceLink[] {
  const ids = settleIds.map((id) => id.trim()).filter(Boolean)
  if (ids.length !== new Set(ids).size) throw new Error('所选客户结算期已关联发票，不能重复或跨票关联')
  return ids.map((id) => {
    const period: MockCustomerPeriod | undefined = MOCK_PERIODS.get(id)
    if (!period || period.project !== proj) throw new Error('客户结算期不存在或不属于该发票的客户和项目')
    const taken = INVOICES.some((v) => v.id !== invoiceId && (v.links ?? []).some((l) => l.settleId === id))
    if (taken) throw new Error('所选客户结算期已关联发票，不能重复或跨票关联')
    return {
      settleId: id, attributionMonth: period.month, startOn: period.startOn, endOn: period.endOn,
      linkAmount: moneyFixed(period.total), settleAmount: moneyFixed(period.total),
    }
  })
}

function withLinks(inv: Invoice, links: InvoiceLink[]): Invoice {
  const linkedAmount = moneyFixed(moneySum(links.map((l) => l.linkAmount || 0)))
  return {
    ...inv,
    links,
    linkedAmount,
    linkStatus: links.length ? INV_LINK_STATES.linked : INV_LINK_STATES.pending,
  }
}

/** 开票并生成待收款: 一次写三张表 — 发票台账 + 应收(已录入, 回款日空) + 项目状态(仅停在「已对账」才推「已开票」)。
 *  mock 轨本地三写照旧; API 轨只调 /ar/invoice-launch 单端点(后端 @Transactional 三写), data={inv,ar} 两行分别重注,
 *  不再本地调 arCreateFromInvoice/arAdvanceProj —— 本域不直改 PROJECTS, 项目行由下次换水收敛 */
export async function launchInvoice(inp: LaunchInvoiceInput): Promise<{ inv: Invoice, ar: Receivable }> {
  if (!AR_API_ON) {
    if (INVOICES.some((v) => v.dir === '销项' && v.no === inp.invoiceNo)) throw new Error('发票号已存在，请核对后再登记')
    const amounts = resolveInvoiceAmounts(inp.amount, inp.tax, inp.amountExcl, inp.taxAmount)
    const links = mockLinksFor(null, inp.proj, inp.settleIds ?? [])
    const attachments: InvoiceAttachment[] = inp.attachment
      ? [{ id: `INV-mock-${inp.invoiceNo}`, ...inp.attachment }] : []
    const raw = cleanOcrRaw(inp.ocrRaw)
    const base: Invoice = {
      id: `mock-${inp.invoiceNo}`, no: inp.invoiceNo, dir: '销项', pay: '未收款', tax: inp.tax, date: inp.issuedOn,
      proj: inp.proj, type: inp.type as Invoice['type'], amount: inp.amount, deduct: inp.deduct as Invoice['deduct'],
      customer: inp.customer, buyerName: inp.buyerName ?? '', buyerTaxId: inp.buyerTaxId ?? '',
      sellerName: inp.sellerName ?? '', sellerTaxId: inp.sellerTaxId ?? '',
      amountExcl: amounts.excl, taxAmount: amounts.taxAmount,
      version: 1, receivableId: '', receivableState: '已录入', receivedOn: '',
      receivableAmount: moneyFixed(inp.amount), receiptDiff: '',
    }
    const inv = withLinks(base, links)
    inv.source = sourceOf(attachments, raw, inv)
    INVOICES.push(inv)
    const ar = arCreateFromInvoice({ customer: inp.customer, proj: inp.proj, amount: inp.amount,
      invoice: inv.no, due: inp.dueOn?.trim() || undefined })
    inv.receivableId = ar.id
    arAdvanceProj(inp.proj, '已对账', '已开票', 'AR 开票并生成待收款')
    return { inv, ar }
  }
  const body: Record<string, unknown> = {
    customer: inp.customer, proj: inp.proj, invoiceNo: inp.invoiceNo, issuedOn: inp.issuedOn,
    type: inp.type, amount: inp.amount, tax: inp.tax, deduct: inp.deduct,
  }
  if (inp.amountExcl) body.amountExcl = inp.amountExcl
  if (inp.taxAmount) body.taxAmount = inp.taxAmount
  if (inp.buyerName) body.buyerName = inp.buyerName
  if (inp.buyerTaxId) body.buyerTaxId = inp.buyerTaxId
  if (inp.sellerName) body.sellerName = inp.sellerName
  if (inp.sellerTaxId) body.sellerTaxId = inp.sellerTaxId
  if (inp.settleIds?.length) body.settleIds = inp.settleIds
  if (inp.dueOn?.trim()) body.dueOn = inp.dueOn.trim()
  if (inp.attachment) body.attachment = inp.attachment
  if (inp.ocrRaw && Object.keys(inp.ocrRaw).length) body.ocrRaw = inp.ocrRaw
  const env = await post<Envelope<{ inv: Invoice, ar: Receivable }>>('/ar/invoice-launch', body)
  unwrapVoid(env, '开票')
  const { inv, ar } = env.data ?? {}
  if (!inv || !ar) throw new Error(MSG_AR_NOT_FOUND)
  const invRow = normalizeInvoice(inv)
  const arRow = normalizeAr(ar)
  applyInvRow(invRow)
  applyArRow(arRow)
  return { inv: invRow, ar: arRow }
}

/** API 更正载荷: 未提交可选字段不携带, 空串金额/原因规整 */
function updateBody(inp: UpdateInvoiceInput): Record<string, unknown> {
  const body: Record<string, unknown> = { id: inp.id }
  for (const k of ['customer', 'proj', 'invoiceNo', 'issuedOn', 'type', 'tax', 'deduct',
    'buyerName', 'buyerTaxId', 'sellerName', 'sellerTaxId', 'reason'] as const) {
    if (inp[k] !== undefined) body[k] = inp[k]
  }
  if (inp.amount !== undefined) body.amount = inp.amount
  if (inp.amountExcl) body.amountExcl = inp.amountExcl
  if (inp.taxAmount) body.taxAmount = inp.taxAmount
  return body
}

/** 保存后更正发票: 未回款同步应收金额; 已回款保留到账事实并记差异; 关键字段变化必须填原因 */
export async function updateInvoice(inp: UpdateInvoiceInput): Promise<Invoice> {
  const existing = INVOICES.find((v) => v.id === inp.id || v.no === inp.id)
  if (!AR_API_ON) {
    if (!existing) throw new Error('发票不存在或已删除')
    const nextNo = inp.invoiceNo ?? existing.no
    if (INVOICES.some((v) => v.dir === '销项' && v.no === nextNo && v !== existing)) throw new Error('发票号已存在，请核对后再登记')
    const nextAmt = inp.amount ?? existing.amount
    const amountsChanged = inp.amount !== undefined || inp.tax !== undefined || inp.amountExcl !== undefined || inp.taxAmount !== undefined
    const amounts = amountsChanged ? resolveInvoiceAmounts(nextAmt, inp.tax ?? existing.tax, inp.amountExcl, inp.taxAmount)
      : { excl: existing.amountExcl, taxAmount: existing.taxAmount }
    const next: Invoice = {
      ...existing, no: nextNo, date: inp.issuedOn ?? existing.date, type: (inp.type ?? existing.type) as Invoice['type'],
      tax: inp.tax ?? existing.tax, deduct: (inp.deduct ?? existing.deduct) as Invoice['deduct'],
      amount: nextAmt, amountExcl: amounts.excl, taxAmount: amounts.taxAmount,
      customer: inp.customer ?? existing.customer, proj: inp.proj ?? existing.proj,
      buyerName: inp.buyerName ?? existing.buyerName, buyerTaxId: inp.buyerTaxId ?? existing.buyerTaxId,
      sellerName: inp.sellerName ?? existing.sellerName, sellerTaxId: inp.sellerTaxId ?? existing.sellerTaxId,
    }
    const changed = (Object.keys(next) as Array<keyof Invoice>).some((k) => k !== 'version' && next[k] !== existing[k])
    if (changed && !(inp.reason ?? '').trim()) throw new Error('更正发票关键字段必须填写原因')
    if (changed && (next.customer !== existing.customer || next.proj !== existing.proj) && (existing.links ?? []).length) {
      throw new Error('发票已关联客户结算期，不能变更客户或项目归属')
    }
    if (!changed) return existing
    next.version = (existing.version ?? 1) + 1
    const ar = RECEIVABLES.find((r) => r.invoice === existing.no)
    if (ar) {
      const paid = ar.state === '已回款'
      if (!paid) ar.amount = next.amount
      ar.invoice = next.no
      ar.customer = next.customer
      ar.proj = next.proj
      next.receivableId = ar.id
      next.receivableState = ar.state
      next.receivedOn = ar.gotAt
      next.receivableAmount = moneyFixed(ar.amount)
      next.receiptDiff = paid ? moneyFixed(moneySub(ar.amount, next.amount)) : ''
    }
    applyInvRow(next, existing)
    return next
  }
  const env = await post<Envelope<Invoice>>('/ar/invoice-update', updateBody(inp))
  const row = unwrapRow(env, '更正发票', '发票不存在或已删除', normalizeInvoice)
  applyInvRow(row)
  return row
}

/** 关联客户结算期 (先开票后补关联或多期合开): 原开票月/回款月不变, 只增加追溯关系 */
export async function linkInvoiceSettlements(invoiceId: string, settleIds: string[]): Promise<Invoice> {
  const existing = INVOICES.find((v) => v.id === invoiceId || v.no === invoiceId)
  if (!AR_API_ON) {
    if (!existing) throw new Error('发票不存在或已删除')
    if (!settleIds.length) throw new Error('请选择客户结算期')
    const added = mockLinksFor(existing.id ?? existing.no, existing.proj, settleIds)
    const next = withLinks({ ...existing, version: existing.version ?? 1 }, [...(existing.links ?? []), ...added])
    applyInvRow(next, existing)
    return next
  }
  const env = await post<Envelope<Invoice>>('/ar/invoice-link', { id: invoiceId, settleIds })
  const row = unwrapRow(env, '关联客户结算期', '发票不存在或已删除', normalizeInvoice)
  applyInvRow(row)
  return row
}

/** 解除客户结算期关联: 留痕入统一业务时间线并由后端触发逐票差异重核, 回读发票行原地刷新 */
export async function unlinkInvoiceSettlements(invoiceId: string, settleIds: string[], reason: string): Promise<Invoice> {
  const existing = INVOICES.find((v) => v.id === invoiceId || v.no === invoiceId)
  if (!AR_API_ON) {
    if (!existing) throw new Error('发票不存在或已删除')
    if (!settleIds.length) throw new Error('请选择要解除的客户结算期')
    if (!reason.trim()) throw new Error('解除客户结算期关联必须填写原因')
    const current = existing.links ?? []
    const currentIds = new Set(current.map((l) => l.settleId))
    if (settleIds.some((id) => !currentIds.has(id))) throw new Error('所选客户结算期未关联该发票')
    const drop = new Set(settleIds)
    const next = withLinks({ ...existing, version: (existing.version ?? 1) + 1 },
      current.filter((l) => !drop.has(l.settleId)))
    applyInvRow(next, existing)
    return next
  }
  const env = await post<Envelope<Invoice>>('/ar/invoice-unlink',
    { id: invoiceId, settleIds, reason: reason.trim() })
  const row = unwrapRow(env, '解除客户结算期关联', '发票不存在或已删除', normalizeInvoice)
  applyInvRow(row)
  return row
}

// ════════════════════════════════════════════════════════════════════════════
// 后端双轨接线 (D-ar) —— 契约 docs/api-contracts/ar.md §2/§3
// 三条硬约束: ① 读路径零 await (视图/AP 面板/看板/财务分析仍直接遍历三数组);
// ② 开关关闭时行为与纯 mock 完全一致 (写函数本地 mutate + 校验/留痕文案逐字保留);
// ③ 零共享文件: 预取在模块 import 时自发, 不改 main.ts / 路由守卫 / vite.config / portal
// ════════════════════════════════════════════════════════════════════════════

/** 域开关: 统一走 domainOn (缺省实 API / 'mock' 全 mock / 清单只开清单内域) */
export const AR_API_ON = domainOn('ar')

// envelope 形状收 @/data/helpers 单源 (OPT-19); 「每域自己判 code」的调用形状不变

/** mock 轨与后端错误码文案同源 (AR-0001), 开关一开一关提示语不变 */
const MSG_AR_NOT_FOUND = '应收不存在或已删除'

/** 后端回读应收行 = 契约 §1 聚合形状; 十进制字符串金额转数值, 数组键兜底 */
function normalizeAr(raw: Receivable): Receivable {
  const base = withArrayKeys(raw, ['logs', 'dunLogs', 'settleFiles'])
  const amount = Number(base.amount)
  return { ...base, amount: Number.isFinite(amount) ? amount : 0, dunning: Number(base.dunning) || 0 }
}
/** 后端回读发票行: 十进制字符串金额转数值; 缺省附加面 (links/source/version/linkStatus) 补默认 */
function normalizeInvoice(raw: Invoice): Invoice {
  const amount = Number(raw.amount)
  const links = Array.isArray(raw.links) ? raw.links : []
  const source = raw.source ? {
    attachments: Array.isArray(raw.source.attachments) ? raw.source.attachments : [],
    ocrRaw: raw.source.ocrRaw ?? null,
    confirmed: raw.source.confirmed ?? null,
    diff: raw.source.diff ?? null,
  } : null
  const linkStatus = raw.linkStatus ?? (raw.dir === '销项'
    ? (links.length ? INV_LINK_STATES.linked : INV_LINK_STATES.pending) : '')
  return {
    ...raw, amount: Number.isFinite(amount) ? amount : 0, links, source, linkStatus,
    linkedAmount: raw.linkedAmount ?? '0.00', version: raw.version ?? 1,
  }
}

/** 发票行重注: 键=id 优先后退票号(改票号场景带 prev 旧行定位), 命中 splice 换行, 未命中追加 */
function applyInvRow(row: Invoice, prev?: Invoice): Invoice {
  const i = INVOICES.findIndex((v) => (row.id && v.id === row.id) || v.no === row.no || (prev !== undefined && v === prev))
  if (i >= 0) INVOICES.splice(i, 1, row)
  else INVOICES.push(row)
  return row
}

/** 应收行重注: 键=id 单号, 命中 splice 换行, 未命中(新单)追加 (receivables.ts applyArRow 同款) */
function applyArRow(row: Receivable): Receivable {
  const i = RECEIVABLES.findIndex((r) => r.id === row.id)
  if (i >= 0) RECEIVABLES.splice(i, 1, row)
  else RECEIVABLES.push(row)
  return row
}

/** custMap 行重注: 契约 §1 行无 id, pdf 是唯一稳定键; 命中 splice 未命中 push */
function applyMapRow(row: CustMapRow): CustMapRow {
  const i = CUST_MAP.findIndex((m) => m.pdf === row.pdf)
  if (i >= 0) CUST_MAP.splice(i, 1, row)
  else CUST_MAP.push(row)
  return row
}

// —— 读端点换水 (B5, bootstrap 退役): 三 GET /api/<键> 各自 splice 回灌; 幂等 + promise 去重,
// 失败挂 BOOT_ERRORS 可重试 (契约 §3-1) ——
/**
 * 触发一次换水 (已开启域开关才有意义)。
 * 模块 import 时自动跑一次; 视图 onMounted 再兜一次 —— 首屏未登录导致的失败在这里重试。
 * rows=null (denyBases 整键不发, 如 custMap×pm/employee): 保持现值不清空; [] 合法真空态照常清空。
 */
export const { boot: ensureArsBoot, reset: resetArsBoot } = makeBoot(AR_API_ON, async () => {
  const rs = unwrap(await get<Envelope<{ rows?: Receivable[] | null }>>('/receivables'), '读取应收')
  if (rs.rows) RECEIVABLES.splice(0, RECEIVABLES.length, ...rs.rows.map(normalizeAr))
  const ivs = unwrap(await get<Envelope<{ rows?: Invoice[] | null }>>('/invoices'), '读取发票')
  if (ivs.rows) INVOICES.splice(0, INVOICES.length, ...ivs.rows.map(normalizeInvoice))
  const cms = unwrap(await get<Envelope<{ rows?: CustMapRow[] | null }>>('/custMap'), '读取映射')
  if (cms.rows) CUST_MAP.splice(0, CUST_MAP.length, ...cms.rows)
}, 'ar')

/** 露面真重拉 (进页即拉治理刀 2026-11-11, K1 同 refreshSettles): 作废 boot 备忘再换水, 失败静默走 BOOT_ERRORS */
export async function refreshArs(): Promise<void> {
  resetArsBoot()
  await ensureArsBoot()
}

void ensureArsBoot()
