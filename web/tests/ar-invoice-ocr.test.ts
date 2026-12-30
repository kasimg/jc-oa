// 收款管理发票 OCR 回填纯规则 (2026-12-22 刀 + ticket 04 全票面字段):
// 覆盖票号/日期/购销双方/税种/税率/三金额逐项回填、名称归一回填客户、候选外与非法值不收、
// OCR 原值与确认值差异计算。
import { describe, expect, it } from 'vitest'
import { diffOcrFields, normalizePartyName, resolveArInvoiceOcr } from '@/biz/arOcr'

const TYPES = ['专票', '普票']
const TAXES = ['13%', '9%', '6%', '3%', '1%']
const CUSTOMERS = [
  {
    id: 'C1', name: '北京快手科技有限公司', short: '快手',
    invoices: [{ title: '北京快手科技有限公司' }, { title: '快手科技（北京）有限公司' }],
  },
  {
    id: 'C2', name: '上海哔哩哔哩科技有限公司', short: '哔哩哔哩',
    invoices: [{ title: '上海哔哩哔哩科技有限公司' }],
  },
]
const CUST_MAP = [{ pdf: '北京快手科技有限公司', cust: 'C1' }]

describe('normalizePartyName', () => {
  it('去全部空白 (含全角空格) + 全角括号转半角', () => {
    expect(normalizePartyName(' 小马智行（北京）科技有限公司 ')).toBe('小马智行(北京)科技有限公司')
    expect(normalizePartyName('小 马　智行(北京)科技有限公司')).toBe('小马智行(北京)科技有限公司')
  })
})

describe('resolveArInvoiceOcr', () => {
  const full = {
    invoiceNo: '22312000000012345678',
    issuedOn: '2026-11-15',
    buyerName: ' 北京快手科技有限公司 ',
    buyerTaxId: '91110000MA0000001A',
    sellerName: '开票主体有限公司',
    sellerTaxId: '91110000MA0000002B',
    type: '专票',
    amountExcl: '100.00',
    taxAmount: '6.00',
    amount: '106.00',
    tax: '6%',
  }

  it('映射表命中 → 全票面字段回填 + 选客户 + 同名开票抬头', () => {
    const out = resolveArInvoiceOcr(full, CUSTOMERS, CUST_MAP, TYPES, TAXES)
    expect(out.patch).toEqual({
      invoiceNo: '22312000000012345678',
      issuedOn: '2026-11-15',
      buyerName: '北京快手科技有限公司',
      buyerTaxId: '91110000MA0000001A',
      sellerName: '开票主体有限公司',
      sellerTaxId: '91110000MA0000002B',
      type: '专票',
      amountExcl: '100.00',
      taxAmount: '6.00',
      amount: '106.00',
      tax: '6%',
      customer: 'C1',
      title: '北京快手科技有限公司',
    })
    expect(out.buyerName).toBe('北京快手科技有限公司')
    expect(out.buyerUnmatched).toBe(false)
    expect(out.titleUnmatched).toBe(false)
  })

  it('映射表括号/空白归一后命中; 抬头带全角括号也精确命中', () => {
    const out = resolveArInvoiceOcr({ buyerName: '快手科技(北京)有限公司' }, CUSTOMERS, [], TYPES, TAXES)
    expect(out.patch.customer).toBe('C1')
    expect(out.patch.title).toBe('快手科技（北京）有限公司')
    expect(out.patch.buyerName).toBe('快手科技(北京)有限公司')
  })

  it('按客户简称 / 名称唯一命中: 选客户, 抬头没命中则提示手选', () => {
    const out = resolveArInvoiceOcr({ buyerName: '快手' }, CUSTOMERS, [], TYPES, TAXES)
    expect(out.patch.customer).toBe('C1')
    expect(out.patch.title).toBeUndefined()
    expect(out.titleUnmatched).toBe(true)
  })

  it('命中多个客户 → 不自动填客户/抬头, 但购方名称原样回填', () => {
    const dup = [
      { id: 'C1', name: '同名公司', short: '同名', invoices: [] },
      { id: 'C2', name: '同名公司', short: '另一', invoices: [] },
    ]
    const out = resolveArInvoiceOcr({ buyerName: '同名公司' }, dup, [], TYPES, TAXES)
    expect(out.patch.customer).toBeUndefined()
    expect(out.patch.title).toBeUndefined()
    expect(out.patch.buyerName).toBe('同名公司')
    expect(out.buyerUnmatched).toBe(true)
  })

  it('映射表一个购方对多个客户 → 歧义不填, 不回落名称匹配', () => {
    const out = resolveArInvoiceOcr(
      { buyerName: '北京快手科技有限公司' },
      CUSTOMERS, [{ pdf: '北京快手科技有限公司', cust: 'C1' }, { pdf: '北京快手科技有限公司', cust: 'C2' }],
      TYPES, TAXES,
    )
    expect(out.patch.customer).toBeUndefined()
    expect(out.buyerUnmatched).toBe(true)
  })

  it('购方没命中 → 客户留空 + buyerUnmatched 标记 (其余字段照填)', () => {
    const out = resolveArInvoiceOcr(
      { buyerName: '未知客户有限公司', type: '普票', amount: '88', tax: '3%' },
      CUSTOMERS, CUST_MAP, TYPES, TAXES,
    )
    expect(out.patch).toEqual({ buyerName: '未知客户有限公司', type: '普票', amount: '88', tax: '3%' })
    expect(out.buyerName).toBe('未知客户有限公司')
    expect(out.buyerUnmatched).toBe(true)
  })

  it('候选外票种/税率与非法/负数金额/非法日期/短票号一律不收', () => {
    const out = resolveArInvoiceOcr(
      { invoiceNo: 'ab', issuedOn: '2026/11/15', buyerName: '', type: '机动车销售统一发票',
        amount: '-1280.00', amountExcl: 'abc', taxAmount: '-1', tax: '免税' },
      CUSTOMERS, CUST_MAP, TYPES, TAXES,
    )
    expect(out.patch).toEqual({})
  })

  it('票面识别字段候选内收, 金额 0 的价税合计不收、不含税/税额可收 0; 缺键不出错', () => {
    const ok = resolveArInvoiceOcr(
      { invoiceNo: 'A12345678', issuedOn: '2026-11-15', sellerName: '销方', buyerTaxId: '9133', type: '普票', amount: '0.01', tax: '13%' },
      CUSTOMERS, CUST_MAP, TYPES, TAXES,
    )
    expect(ok.patch).toEqual({
      invoiceNo: 'A12345678', issuedOn: '2026-11-15', buyerName: undefined, sellerName: '销方',
      buyerTaxId: '9133', type: '普票', amount: '0.01', tax: '13%',
    })
    expect(resolveArInvoiceOcr({ amountExcl: '0.00', taxAmount: '0.00' }, CUSTOMERS, CUST_MAP, TYPES, TAXES).patch)
      .toEqual({ amountExcl: '0.00', taxAmount: '0.00' })
    expect(resolveArInvoiceOcr({ amount: '0.00', tax: '6%' }, CUSTOMERS, CUST_MAP, TYPES, TAXES).patch).toEqual({ tax: '6%' })
    expect(resolveArInvoiceOcr({}, CUSTOMERS, CUST_MAP, TYPES, TAXES).patch).toEqual({})
  })
})

describe('diffOcrFields', () => {
  it('按键并集列出 OCR 原值与确认值的不一致项', () => {
    expect(diffOcrFields(
      { issuedOn: '2026-11-01', amount: '105.00', invoiceNo: 'X1' },
      { issuedOn: '2026-11-15', amount: '106.00', invoiceNo: 'X1', type: '专票' },
    )).toEqual({
      issuedOn: { before: '2026-11-01', after: '2026-11-15' },
      amount: { before: '105.00', after: '106.00' },
      type: { before: '', after: '专票' },
    })
  })
})
