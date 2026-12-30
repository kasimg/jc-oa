// 收款管理发票 OCR 回填纯规则 (2026-12-22 收款管理发票 OCR 刀; ticket 04 扩全票面字段):
// 识别建议值 → 开票表单补丁。零 IO 零状态: 客户主档 / 客户名称映射 / 票种税率候选由调用方传入
// (biz 禁 import data 值, 红线 A1)。只回建议值: 票种/税率只认下拉候选, 金额只认数字串;
// 购方名称经「映射表 → 名称/简称/抬头」唯一命中才选客户 (多客户/未命中都不自动填),
// 抬头在该客户 invoices[].title 里按同一归一精确命中; 其余票面字段逐项回填供人工核对校正。

/** 客户主档的最小对面 (CUSTOMERS 行满足; id/name/short + 开票抬头列表) */
interface ArOcrCustomer {
  id: string
  name: string
  short: string
  invoices: { title: string }[]
}

/** 客户名称映射行 (CUST_MAP 行满足; pdf = 购方全称, cust = 客户 id) */
interface ArOcrCustMap {
  pdf: string
  cust: string
}

/** 识别回填补丁 (缺省键 = 该项没认出/没匹配, 不覆盖表单现值) */
interface ArOcrPatch {
  customer?: string
  title?: string
  invoiceNo?: string
  issuedOn?: string
  buyerName?: string
  buyerTaxId?: string
  sellerName?: string
  sellerTaxId?: string
  type?: string
  tax?: string
  amountExcl?: string
  taxAmount?: string
  amount?: string
}

interface ArOcrResolved {
  patch: ArOcrPatch
  /** 识别出的购方名称原文 (去首尾空白; 未认出为空串) */
  buyerName: string
  /** 识别到购方名称但没唯一匹配到客户 (表单留空并提示手选) */
  buyerUnmatched: boolean
  /** 客户已匹配但购方名称没命中该客户的任何开票抬头 (抬头留空并提示手选) */
  titleUnmatched: boolean
}

/** 票面字段中文名 (OCR 对照/缺口提示共用单源; 键 = 服务端 ArOcrConstants 字段键) */
export const OCR_FIELD_NAMES: Record<string, string> = {
  invoiceNo: '发票号码',
  issuedOn: '开票日期',
  buyerName: '购方名称',
  buyerTaxId: '购方税号',
  sellerName: '销方名称（开票主体）',
  sellerTaxId: '销方税号',
  type: '发票类型',
  tax: '税率',
  amountExcl: '不含税金额',
  taxAmount: '税额',
  amount: '价税合计',
  deduct: '抵扣方式',
  customer: '客户',
  proj: '项目',
}

/** 购方名称归一: 去全部空白 (含全角空格) + 全角括号转半角 (映射表/客户主档/OCR 三侧同口径) */
export function normalizePartyName(raw: string): string {
  return raw.replace(/\s+/g, '').replace(/（/g, '(').replace(/）/g, ')')
}

function uniqueById(rows: ArOcrCustomer[]): ArOcrCustomer[] {
  const seen = new Set<string>()
  return rows.filter((r) => {
    if (seen.has(r.id)) return false
    seen.add(r.id)
    return true
  })
}

/** 映射表命中: 唯一客户 id 且主档存在才命中; 多 id 视为歧义不回落名称匹配 */
function customerByMap(buyer: string, customers: ArOcrCustomer[], custMap: ArOcrCustMap[]): { hit?: ArOcrCustomer, ambiguous: boolean } {
  const norm = normalizePartyName(buyer)
  const ids = new Set(custMap.filter((m) => normalizePartyName(m.pdf) === norm).map((m) => m.cust))
  if (ids.size > 1) return { ambiguous: true }
  if (ids.size === 1) {
    const id = [...ids][0]
    const customer = customers.find((c) => c.id === id)
    if (customer) return { hit: customer, ambiguous: false }
  }
  return { ambiguous: false }
}

/** 主档匹配: 名称 / 简称 / 任一开票抬头归一后精确等于购方名称 */
function customersByName(buyer: string, customers: ArOcrCustomer[]): ArOcrCustomer[] {
  const norm = normalizePartyName(buyer)
  return uniqueById(customers.filter((c) =>
    normalizePartyName(c.name) === norm ||
    normalizePartyName(c.short) === norm ||
    c.invoices.some((inv) => normalizePartyName(inv.title) === norm)))
}

const AMOUNT_RE = /^\d+(\.\d+)?$/
const DATE_RE = /^\d{4}-\d{2}-\d{2}$/
const INVOICE_NO_RE = /^[0-9A-Za-z-]{4,64}$/

function textField(fields: Record<string, string>, key: string): string {
  return (fields[key] ?? '').trim()
}

function amountField(raw: string, positive: boolean): string | undefined {
  if (!AMOUNT_RE.test(raw)) return undefined
  const n = Number(raw)
  return (positive ? n > 0 : n >= 0) ? raw : undefined
}

/**
 * 识别建议值 → 表单补丁。
 * allowedTypes / allowedTaxes = 表单下拉候选现值 (INV_TYPES / INV_TAX_RATES), 候选外一律不收。
 */
export function resolveArInvoiceOcr(
  fields: Record<string, string>,
  customers: ArOcrCustomer[],
  custMap: ArOcrCustMap[],
  allowedTypes: readonly string[],
  allowedTaxes: readonly string[],
): ArOcrResolved {
  const patch: ArOcrPatch = {}
  const type = textField(fields, 'type')
  if (allowedTypes.includes(type)) patch.type = type
  const tax = textField(fields, 'tax')
  if (allowedTaxes.includes(tax)) patch.tax = tax
  const amount = amountField(textField(fields, 'amount'), true)
  if (amount) patch.amount = amount
  const amountExcl = amountField(textField(fields, 'amountExcl'), false)
  if (amountExcl !== undefined) patch.amountExcl = amountExcl
  const taxAmount = amountField(textField(fields, 'taxAmount'), false)
  if (taxAmount !== undefined) patch.taxAmount = taxAmount
  const invoiceNo = textField(fields, 'invoiceNo')
  if (INVOICE_NO_RE.test(invoiceNo)) patch.invoiceNo = invoiceNo
  const issuedOn = textField(fields, 'issuedOn')
  if (DATE_RE.test(issuedOn)) patch.issuedOn = issuedOn
  const buyerTaxId = textField(fields, 'buyerTaxId')
  if (buyerTaxId) patch.buyerTaxId = buyerTaxId
  const sellerName = textField(fields, 'sellerName')
  if (sellerName) patch.sellerName = sellerName
  const sellerTaxId = textField(fields, 'sellerTaxId')
  if (sellerTaxId) patch.sellerTaxId = sellerTaxId

  const buyerName = textField(fields, 'buyerName')
  if (buyerName) patch.buyerName = buyerName
  let buyerUnmatched = false
  let titleUnmatched = false
  if (buyerName) {
    const viaMap = customerByMap(buyerName, customers, custMap)
    const hits = viaMap.hit ? [viaMap.hit] : viaMap.ambiguous ? [] : customersByName(buyerName, customers)
    const customer = hits.length === 1 ? hits[0] : undefined
    if (customer) {
      patch.customer = customer.id
      const norm = normalizePartyName(buyerName)
      const title = customer.invoices.find((inv) => normalizePartyName(inv.title) === norm)?.title
      if (title) patch.title = title
      else titleUnmatched = true
    } else {
      buyerUnmatched = true
    }
  }
  return { patch, buyerName, buyerUnmatched, titleUnmatched }
}

/** OCR 原值 vs 人工确认值差异 (键并集; 仅留不一致项; 供 mock 轨与对照测试) */
export function diffOcrFields(raw: Record<string, string>, confirmed: Record<string, string>): Record<string, { before: string, after: string }> {
  const keys = new Set([...Object.keys(raw), ...Object.keys(confirmed)])
  const out: Record<string, { before: string, after: string }> = {}
  for (const k of keys) {
    const before = raw[k] ?? ''
    const after = confirmed[k] ?? ''
    if (before !== after) out[k] = { before, after }
  }
  return out
}
