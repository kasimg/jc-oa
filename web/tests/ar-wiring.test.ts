// 收款开票域双轨接线单测 (契约 docs/api-contracts/ar.md §2/§3)
// ① mock 轨 ('mock' 显式): 9 个写函数只改内存 (三数组原地 mutate + 校验/留痕文案与原视图逐字一致), 零网络;
//    开票/收款的三表联动文案钉死 (发票台账+应收+项目推进)
// ② API 轨: vi.stubEnv 换轨 + 假 fetch, 验三键整体换水、写端点请求体、launchInvoice 单端点 {inv,ar} 双行重注、
//    AR-0002 上抛与预取失败可重试
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API, mock 轨须显式 stub 'mock' (src/utils/apiDomains.ts)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  RECEIVABLES,
  arConfirmPay,
  arDunning,
  arFinishEntry,
  arManualEntry,
  arUploadSettle,
  type Receivable,
} from '@/data/receivables'
import {
  INVOICES,
  CUST_MAP,
  AR_API_ON,
  launchInvoice,
  updateInvoice,
  linkInvoiceSettlements,
  unlinkInvoiceSettlements,
  addCustMap,
  updateCustMap,
  INV_LINK_STATES,
  type Invoice,
  type CustMapRow,
} from '@/data/invoices'
import { PROJECTS } from '@/data/projects'
import { MOCK_PERIODS } from '@/data/settleCustomerMemory'

/** 会话存根: sessionName() 读 localStorage, node 环境没有, 统一 stub */
function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

/** 深拷贝快照 → 用例后整体还原 (mock 轨直接 mutate 共享数组, 用例间互不污染) */
function snap<T>(rows: T[]): T[] {
  return JSON.parse(JSON.stringify(rows))
}
function restore<T>(rows: T[], s: T[]): void {
  rows.splice(0, rows.length, ...s)
}

describe('ar 数据层 mock 轨', () => {
  const fetchSpy = vi.fn()

  beforeEach(() => {
    stubSession()
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it("'mock' 显式开关为关, 三数组保持 mock 种子 (应收 14〔F130 起含哔哩哔哩合同两笔回款佐证〕/ 发票 19 / 映射 4)", () => {
    expect(AR_API_ON).toBe(false)
    expect(RECEIVABLES).toHaveLength(14)
    expect(INVOICES).toHaveLength(19)
    expect(CUST_MAP).toHaveLength(4)
    expect(RECEIVABLES.some((r) => r.id === 'AR-2607-01')).toBe(true)
    expect(INVOICES.some((v) => v.no === '25********01')).toBe(true)
  })

  it('arManualEntry: 建行已录入 / dunning 0 / 留痕「AR 手动录入」', async () => {
    const keep = snap(RECEIVABLES)
    const before = RECEIVABLES.length
    const r = await arManualEntry({ customer: 'C101', proj: 'PRJ-D101', amount: 500, invoice: '', due: '2026-10-01', remark: '测试备注' })
    expect(r.id).toMatch(/^AR-\d{4}-\d+$/)
    expect(r.state).toBe('已录入')
    expect(r.dunning).toBe(0)
    expect(r.remark).toBe('测试备注')
    expect(RECEIVABLES.length).toBe(before + 1)
    expect(r.logs.at(-1)?.what).toBe('AR 手动录入')
    restore(RECEIVABLES, keep)
  })

  it('launchInvoice mock 轨三表联动: 按真实票号/票面日期登记 + 同额应收 + 项目 已对账→已开票', async () => {
    const keepAr = snap(RECEIVABLES)
    const keepInv = snap(INVOICES)
    const keepProj = snap(PROJECTS)
    const p = PROJECTS.find((x) => x.id === 'PRJ-D105')! // 唯一停在「已对账」的演示项目
    expect(p.state).toBe('已对账')
    const { inv, ar } = await launchInvoice({
      customer: 'C105', proj: 'PRJ-D105', invoiceNo: 'INV-20261001', issuedOn: '2026-10-08',
      dueOn: '2026-11-30', type: '专票', amount: 50000, tax: '6%', deduct: '全额抵扣',
      buyerName: '客户五', buyerTaxId: '9111', sellerName: '开票主体', sellerTaxId: '9112',
      attachment: { name: '发票.pdf', size: 1024, type: 'application/pdf', path: 'ar/202610/inv.pdf' },
      ocrRaw: { invoiceNo: 'INV-20261001', issuedOn: '2026-10-01', amount: '50000', buyerName: '客户五' },
    })
    expect(inv.no).toBe('INV-20261001') // 真实票号入账, 不再自动生成
    expect(inv.date).toBe('2026-10-08') // 票面日期入账, 不再取当天
    expect(inv.amountExcl).toBe('47169.81')
    expect(inv.taxAmount).toBe('2830.19')
    expect(inv.linkStatus).toBe(INV_LINK_STATES.pending)
    expect(inv.source?.attachments?.[0]?.path).toBe('ar/202610/inv.pdf')
    expect(inv.source?.diff?.issuedOn).toMatchObject({ before: '2026-10-01', after: '2026-10-08' })
    expect(INVOICES.at(-1)?.no).toBe(inv.no) // 台账 +1
    expect(INVOICES.at(-1)?.pay).toBe('未收款')
    expect(RECEIVABLES.at(-1)?.id).toBe(ar.id) // 应收 +1
    expect(ar.state).toBe('已录入')
    expect(ar.due).toBe('2026-11-30') // 开票可选约定回款日写入应收
    expect(ar.invoice).toBe(inv.no)
    expect(ar.amount).toBe(50000)
    expect(ar.logs.at(-1)?.what).toBe('开票并生成待收款')
    expect(p.state).toBe('已开票') // 项目推进 (API 轨由后端跨域写, 本地不推)
    expect(p.logs[0]).toMatchObject({ act: '状态推进', detail: '已对账 → 已开票（AR 开票并生成待收款）' })
    await expect(launchInvoice({
      customer: 'C105', proj: 'PRJ-D105', invoiceNo: 'INV-20261001', issuedOn: '2026-10-09',
      type: '专票', amount: 50000, tax: '6%', deduct: '全额抵扣',
    })).rejects.toThrow('发票号已存在')
    restore(PROJECTS, keepProj)
    restore(INVOICES, keepInv)
    restore(RECEIVABLES, keepAr)
  })

  it('updateInvoice mock 轨: 未回款同步应收金额; 已回款保留到账事实并记差异; 缺原因拒改', async () => {
    const keepAr = snap(RECEIVABLES)
    const keepInv = snap(INVOICES)
    const keepProj = snap(PROJECTS)
    const { inv, ar } = await launchInvoice({
      customer: 'C105', proj: 'PRJ-D105', invoiceNo: 'INV-UPD-01', issuedOn: '2026-10-08',
      type: '专票', amount: 50000, tax: '6%', deduct: '全额抵扣',
    })
    await expect(updateInvoice({ id: inv.id!, amount: 51000 })).rejects.toThrow('更正发票关键字段必须填写原因')
    const unpaid = await updateInvoice({ id: inv.id!, amount: 51000, reason: '票面金额录错' })
    expect(unpaid.amount).toBe(51000)
    expect(unpaid.amountExcl).toBe('48113.21')
    expect(unpaid.version).toBe(2)
    expect(ar.amount).toBe(51000)
    ar.state = '已回款'
    ar.gotAt = '2026-10-20'
    const paid = await updateInvoice({ id: inv.id!, amount: 52000, reason: '复核后更正' })
    expect(paid.amount).toBe(52000)
    expect(ar.amount).toBe(51000) // 到账事实不改写
    expect(paid.receivableState).toBe('已回款')
    expect(paid.receivedOn).toBe('2026-10-20')
    expect(paid.receiptDiff).toBe('-1000.00')
    expect(paid.version).toBe(3)
    restore(PROJECTS, keepProj)
    restore(INVOICES, keepInv)
    restore(RECEIVABLES, keepAr)
  })

  it('linkInvoiceSettlements mock 轨: 多期合开记录全额关联金额; 重复关联被拒', async () => {
    const keepAr = snap(RECEIVABLES)
    const keepInv = snap(INVOICES)
    const keepProj = snap(PROJECTS)
    const keepPeriods = new Map(MOCK_PERIODS)
    MOCK_PERIODS.set('p-10', { id: 'p-10', project: 'PRJ-D105', month: '2026-10', startOn: '2026-10-01', endOn: '2026-10-31', lines: [], total: 30, updatedAt: '', version: 1, legacy: false, pendingVerify: [], snapshot: { tags: [], owners: [] } })
    MOCK_PERIODS.set('p-11', { id: 'p-11', project: 'PRJ-D105', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-30', lines: [], total: 50, updatedAt: '', version: 1, legacy: false, pendingVerify: [], snapshot: { tags: [], owners: [] } })
    const { inv } = await launchInvoice({
      customer: 'C105', proj: 'PRJ-D105', invoiceNo: 'INV-LINK-01', issuedOn: '2026-12-05',
      type: '专票', amount: 80, tax: '6%', deduct: '全额抵扣',
    })
    expect(inv.linkStatus).toBe(INV_LINK_STATES.pending)
    const linked = await linkInvoiceSettlements(inv.id!, ['p-10', 'p-11'])
    expect(linked.linkStatus).toBe(INV_LINK_STATES.linked)
    expect(linked.linkedAmount).toBe('80.00')
    expect(linked.links?.map((l) => l.linkAmount)).toEqual(['30.00', '50.00'])
    const { inv: inv2 } = await launchInvoice({
      customer: 'C105', proj: 'PRJ-D105', invoiceNo: 'INV-LINK-02', issuedOn: '2026-12-06',
      type: '专票', amount: 30, tax: '6%', deduct: '全额抵扣',
    })
    await expect(linkInvoiceSettlements(inv2.id!, ['p-10'])).rejects.toThrow('已关联发票')
    await expect(linkInvoiceSettlements(inv2.id!, ['p-10'])).rejects.toThrow('已关联发票')
    MOCK_PERIODS.clear()
    for (const [k, v] of keepPeriods) MOCK_PERIODS.set(k, v)
    restore(PROJECTS, keepProj)
    restore(INVOICES, keepInv)
    restore(RECEIVABLES, keepAr)
  })

  it('unlinkInvoiceSettlements mock 轨: 逐条解除并回退待关联结算; 缺原因/未关联被拒', async () => {
    const keepAr = snap(RECEIVABLES)
    const keepInv = snap(INVOICES)
    const keepProj = snap(PROJECTS)
    const keepPeriods = new Map(MOCK_PERIODS)
    MOCK_PERIODS.set('p-10', { id: 'p-10', project: 'PRJ-D105', month: '2026-10', startOn: '2026-10-01', endOn: '2026-10-31', lines: [], total: 30, updatedAt: '', version: 1, legacy: false, pendingVerify: [], snapshot: { tags: [], owners: [] } })
    MOCK_PERIODS.set('p-11', { id: 'p-11', project: 'PRJ-D105', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-30', lines: [], total: 50, updatedAt: '', version: 1, legacy: false, pendingVerify: [], snapshot: { tags: [], owners: [] } })
    const { inv } = await launchInvoice({
      customer: 'C105', proj: 'PRJ-D105', invoiceNo: 'INV-UNLINK-01', issuedOn: '2026-12-05',
      type: '专票', amount: 80, tax: '6%', deduct: '全额抵扣',
    })
    await linkInvoiceSettlements(inv.id!, ['p-10', 'p-11'])
    await expect(unlinkInvoiceSettlements(inv.id!, ['p-10'], ' ')).rejects.toThrow('必须填写原因')
    await expect(unlinkInvoiceSettlements(inv.id!, ['p-nope'], '误关联')).rejects.toThrow('未关联该发票')
    const one = await unlinkInvoiceSettlements(inv.id!, ['p-10'], '误关联')
    expect(one.links?.map((l) => l.settleId)).toEqual(['p-11'])
    expect(one.linkedAmount).toBe('50.00')
    expect(one.linkStatus).toBe(INV_LINK_STATES.linked)
    const all = await unlinkInvoiceSettlements(inv.id!, ['p-11'], '全部误关联')
    expect(all.links).toEqual([])
    expect(all.linkedAmount).toBe('0.00')
    expect(all.linkStatus).toBe(INV_LINK_STATES.pending)
    MOCK_PERIODS.clear()
    for (const [k, v] of keepPeriods) MOCK_PERIODS.set(k, v)
    restore(PROJECTS, keepProj)
    restore(INVOICES, keepInv)
    restore(RECEIVABLES, keepAr)
  })

  it('arConfirmPay: 按实际到账日 →已回款 / 留痕; 项目停在「已开票」推「已收款」; 重复确认静默 false 不再留痕', async () => {
    const keepAr = snap(RECEIVABLES)
    const keepProj = snap(PROJECTS)
    const r = RECEIVABLES.find((x) => x.id === 'AR-2609-01')! // 已录入, 挂 PRJ-D101
    const p = PROJECTS.find((x) => x.id === 'PRJ-D101')!
    p.state = '已开票' // 摆到恰好停在「已开票」, 验证推进
    const logsBefore = r.logs.length
    expect(await arConfirmPay(r.id, '2026-10-20')).toBe(true)
    expect(r.state).toBe('已回款')
    expect(r.gotAt).toBe('2026-10-20') // 实际到账日, 不再默认今天
    expect(r.logs.at(-1)?.what).toBe('确认收款到账')
    expect(r.logs.length).toBe(logsBefore + 1)
    expect(p.state).toBe('已收款')
    expect(await arConfirmPay(r.id, '2026-10-21')).toBe(false) // 已回款不可重复确认 (mock 静默, API 轨 AR-0002 上抛)
    expect(r.logs.length).toBe(logsBefore + 1)
    restore(PROJECTS, keepProj)
    restore(RECEIVABLES, keepAr)
  })

  it('arDunning: dunning+1 + dunLogs 留痕 + log「记录催收 · 方式」', async () => {
    const keep = snap(RECEIVABLES)
    const r = RECEIVABLES.find((x) => x.id === 'AR-2607-02')! // 已催 2 次
    expect(await arDunning(r.id, '电话', '承诺月底付款')).toBe(true)
    expect(r.dunning).toBe(3)
    expect(r.dunLogs.at(-1)).toMatchObject({ who: '管理员', way: '电话', note: '承诺月底付款' })
    expect(r.logs.at(-1)?.what).toBe('记录催收 · 电话')
    restore(RECEIVABLES, keep)
  })

  it('arFinishEntry: 整理中→已录入补票号与回款日; 非整理中静默 false', async () => {
    const keep = snap(RECEIVABLES)
    const r = RECEIVABLES.find((x) => x.id === 'AR-2608-01')! // 整理中
    expect(await arFinishEntry(r.id, '25********05', '2026-09-30')).toBe(true)
    expect(r.state).toBe('已录入')
    expect(r.invoice).toBe('25********05')
    expect(r.due).toBe('2026-09-30')
    expect(r.logs.at(-1)?.what).toBe('录入完成, 进入回款跟踪')
    expect(await arFinishEntry(r.id, 'x', '2026-10-01')).toBe(false) // 已不是整理中
    expect(r.due).toBe('2026-09-30')
    restore(RECEIVABLES, keep)
  })

  it('arUploadSettle: settleFiles 追加 + log「上传客户结算单 N 个」', async () => {
    const keep = snap(RECEIVABLES)
    const r = RECEIVABLES.find((x) => x.id === 'AR-2609-02')!
    expect(await arUploadSettle(r.id, [{ name: '对账单.pdf', size: 2048 }, { name: '结算单.xlsx', size: 4096 }])).toBe(true)
    expect(r.settleFiles).toHaveLength(2)
    expect(r.logs.at(-1)?.what).toBe('上传客户结算单 2 个')
    restore(RECEIVABLES, keep)
  })

  it('addCustMap / updateCustMap: 查重 + 排除自身', async () => {
    const keep = snap(CUST_MAP)
    expect(await addCustMap('北京快手科技有限公司', 'C103')).toBe(false) // 重复 pdf
    expect(await addCustMap('上海某新客户科技有限公司', 'C105')).toBe(true)
    expect(CUST_MAP.at(-1)).toMatchObject({ pdf: '上海某新客户科技有限公司', cust: 'C105' })
    expect(await updateCustMap(0, '北京达佳互联信息技术有限公司', 'C102')).toBe(false) // 撞 index 1 的 pdf
    expect(await updateCustMap(0, '快手-工商全称改', 'C101')).toBe(true)
    expect(CUST_MAP[0]).toMatchObject({ pdf: '快手-工商全称改', cust: 'C101' })
    restore(CUST_MAP, keep)
  })

  it('mock 轨全程零网络', () => {
    expect(fetchSpy).not.toHaveBeenCalled()
  })
})

describe('ar 数据层 API 轨', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  /** 假后端行: 契约 §1 形状 (AR-2609-01 同源; 行内 customerShort 为 B5 Q-C 显示格) */
  const arRow = (): Receivable => ({
    id: 'AR-2609-01', customer: 'C101', customerShort: '快手', proj: 'PRJ-D101', amount: 286000, state: '已录入',
    due: '2026-10-20', gotAt: '', invoice: '', dunning: 1, remark: '',
    logs: [{ at: '2026-09-01 09:00:00', who: '管理员', what: '开票并生成待收款' }], dunLogs: [], settleFiles: [],
  })
  const invRow = (): Invoice => ({
    id: '18', no: '25********18', dir: '销项', pay: '未收款', tax: '6%', date: '2026-09-10', proj: 'PRJ-D101', type: '专票', amount: 99000, deduct: '全额抵扣', customer: 'C101', customerShort: '快手',
    buyerName: '北京快手科技有限公司', buyerTaxId: '91110000000000001A', sellerName: '开票主体有限公司', sellerTaxId: '91110000000000002B',
    amountExcl: '93396.23', taxAmount: '5603.77', linkStatus: '待关联结算', linkedAmount: '0.00', links: [], source: null, version: 1,
  })
  const mapRow = (): CustMapRow => ({ pdf: '北京快手科技有限公司', cust: 'C101', customerShort: '快手' })

  /** 端点壳 (B1a 端点壳约定 {rows, hiddenColumns}; rows=null = denyBases 整键不发) */
  const shell = <T>(rows: T[]): { ok: boolean, json: () => Promise<{ code: string, message: string, data: { rows: T[] | null, hiddenColumns: Record<string, string[]> } }> } =>
    ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data: { rows, hiddenColumns: {} } }) })

  function fakeFetch(calls: Array<{ url: string; body?: unknown }>): ReturnType<typeof vi.fn> {
    const envelope = <T>(data: T): { ok: boolean, json: () => Promise<{ code: string, message: string, data: T }> } => ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })
    return vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
      if (url.endsWith('/api/receivables')) {
        // 写回读行形状 (详情 View 带 logs) 稀释成缺省 → 验 normalizeAr 兜底
        const sparse = { ...arRow(), logs: undefined, dunLogs: undefined, settleFiles: undefined }
        return shell([sparse])
      }
      if (url.endsWith('/api/invoices')) {
        return shell([invRow()])
      }
      if (url.endsWith('/api/custMap')) {
        return shell([mapRow()])
      }
      if (url.endsWith('/api/ar/manual-entry')) {
        return envelope({ ...arRow(), id: 'AR-2609-05', dunning: 0, logs: [{ at: '2026-09-22 10:00:00', who: '管理员', what: 'AR 手动录入' }] })
      }
      if (url.endsWith('/api/ar/invoice-launch')) {
        // 契约 §2: data={inv, ar} 两行 (后端 @Transactional 三写, 项目行不回)
        return envelope({
          inv: { ...invRow(), id: '19', no: 'INV-API-19', date: '2026-09-22', buyerName: '北京快手科技有限公司', linkStatus: '待关联结算' },
          ar: { ...arRow(), id: 'AR-2609-06', invoice: 'INV-API-19', due: '', logs: [{ at: '2026-09-22 10:00:00', who: '管理员', what: '开票并生成待收款' }] },
        })
      }
      if (url.endsWith('/api/ar/invoice-update')) {
        return envelope({ ...invRow(), no: 'INV-API-19', amount: 100000, amountExcl: '94339.62', taxAmount: '5660.38', version: 2, receiptDiff: '10.00' })
      }
      if (url.endsWith('/api/ar/invoice-link')) {
        return envelope({
          ...invRow(), linkStatus: '已关联', linkedAmount: '90.00',
          links: [{ settleId: 'sp-1', attributionMonth: '2026-10', startOn: '2026-10-01', endOn: '2026-10-31', linkAmount: '30.00', settleAmount: '30.00' },
            { settleId: 'sp-2', attributionMonth: '2026-11', startOn: '2026-11-01', endOn: '2026-11-30', linkAmount: '60.00', settleAmount: '60.00' }],
        })
      }
      if (url.endsWith('/api/ar/invoice-unlink')) {
        return envelope({ ...invRow(), linkStatus: '待关联结算', linkedAmount: '0.00', links: [] })
      }
      if (url.endsWith('/api/ar/confirm-pay')) {
        const body = JSON.parse(String(init?.body)) as { id: string, receivedOn: string }
        if (body.id === 'AR-0002') {
          return { ok: true, json: async () => ({ code: 'AR-0002', message: '已回款不可重复确认', data: null }) }
        }
        return envelope({ ...arRow(), state: '已回款', gotAt: body.receivedOn })
      }
      if (url.endsWith('/api/ar/dunning')) {
        return envelope({ ...arRow(), dunning: 2 })
      }
      if (url.endsWith('/api/ar/finish-entry')) {
        return envelope({ ...arRow(), invoice: '25********20', due: '2026-10-30' })
      }
      if (url.endsWith('/api/ar/upload-settle')) {
        return envelope({ ...arRow(), settleFiles: [{ id: 'AF1', name: '对账单.pdf', size: 2048, at: '2026-09-22 10:00:00' }] })
      }
      if (url.endsWith('/api/ar/custmap-add')) {
        const body = JSON.parse(String(init?.body)) as CustMapRow
        return envelope(body)
      }
      if (url.endsWith('/api/ar/custmap-update')) {
        const body = JSON.parse(String(init?.body)) as { pdf: string, cust: string }
        return envelope({ pdf: body.pdf, cust: body.cust })
      }
      throw new Error(`未预置的 URL: ${url}`)
    })
  }

  /** 换轨要靠「先设 env + 再动态 import」, 模块作用域的预取才会带着假 fetch 跑起来 */
  async function importApiTrack(calls: Array<{ url: string; body?: unknown }>): Promise<{ ar: typeof import('@/data/receivables'), inv: typeof import('@/data/invoices') }> {
    stubSession()
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'ar')
    vi.stubGlobal('fetch', fakeFetch(calls))
    const ar = await import('@/data/receivables')
    const inv = await import('@/data/invoices')
    await inv.ensureArsBoot() // 模块自挂的同一 promise 去重
    return { ar, inv }
  }

  it('三读端点换水 (B5): receivables/invoices/custMap 分别整体替成后端行, 缺省数组键兜底为 []', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    expect(mod.inv.AR_API_ON).toBe(true)
    // 三端点各 GET 一次 (B5 起 bootstrap 轨退役), 行内客户简称随行 (Q-C)
    expect(calls.map((c) => c.url)).toEqual(['/api/receivables', '/api/invoices', '/api/custMap'])
    expect(mod.ar.RECEIVABLES).toHaveLength(1)
    expect(mod.ar.RECEIVABLES[0]?.id).toBe('AR-2609-01')
    expect(mod.ar.RECEIVABLES[0]?.customerShort).toBe('快手')
    expect(mod.ar.RECEIVABLES[0]?.logs).toEqual([])
    expect(mod.ar.RECEIVABLES[0]?.dunLogs).toEqual([])
    expect(mod.ar.RECEIVABLES[0]?.settleFiles).toEqual([])
    expect(mod.inv.INVOICES).toHaveLength(1)
    expect(mod.inv.INVOICES[0]?.no).toBe('25********18')
    expect(mod.inv.CUST_MAP).toHaveLength(1)
    expect(mod.inv.CUST_MAP[0]).toEqual({ pdf: '北京快手科技有限公司', cust: 'C101', customerShort: '快手' })
  })

  it('manual-entry: 请求体形状 (remark 空不携带) + 新单追加', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0

    await mod.ar.arManualEntry({ customer: 'C101', proj: 'PRJ-D101', amount: 500, invoice: '', due: '2026-10-01', remark: '' })
    expect(calls.at(-1)).toEqual({
      url: '/api/ar/manual-entry',
      body: { customer: 'C101', proj: 'PRJ-D101', amount: 500, invoice: '', due: '2026-10-01' }, // 契约 remark?: 非空才携带
    })
    expect(mod.ar.RECEIVABLES.at(-1)?.id).toBe('AR-2609-05') // 新单未命中 → 追加

    await mod.ar.arManualEntry({ customer: 'C102', proj: 'PRJ-D102', amount: 1, invoice: '', due: '2026-10-01', remark: '备注' })
    expect((calls.at(-1)?.body as Record<string, unknown>).remark).toBe('备注')
  })

  it('launchInvoice: 只调 /ar/invoice-launch 单端点, 按真实票号/票面字段上送, data={inv,ar} 双行分别重注', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0

    const input = {
      customer: 'C101', proj: 'PRJ-D101', invoiceNo: 'INV-API-19', issuedOn: '2026-09-22',
      dueOn: '2026-10-22', type: '专票', amount: 99000, tax: '6%', deduct: '全额抵扣',
      amountExcl: '93396.23', taxAmount: '5603.77', buyerName: '北京快手科技有限公司',
      buyerTaxId: '91110000000000001A', sellerName: '开票主体有限公司', sellerTaxId: '91110000000000002B',
      settleIds: ['sp-1'], attachment: { name: '发票.pdf', size: 1024, type: 'application/pdf', path: 'ar/202609/inv.pdf' },
      ocrRaw: { invoiceNo: 'INV-API-19', amount: '99000' },
    }
    const { inv, ar } = await mod.inv.launchInvoice(input)
    expect(inv.no).toBe('INV-API-19')
    expect(inv.id).toBe('19')
    expect(inv.linkStatus).toBe('待关联结算')
    expect(ar.id).toBe('AR-2609-06')
    expect(calls.map((c) => c.url)).toEqual(['/api/ar/invoice-launch']) // 单端点: 不再本地调 manual-entry / 项目推进
    expect(calls[0]?.body).toEqual(input)
    expect(mod.inv.INVOICES.some((v) => v.no === 'INV-API-19')).toBe(true) // 发票键=id/no 重注
    expect(mod.ar.RECEIVABLES.some((r) => r.id === 'AR-2609-06')).toBe(true) // 应收键=id 重注
  })

  it('updateInvoice / linkInvoiceSettlements / unlinkInvoiceSettlements: 请求体形状 + 回读行按 id 重注', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0

    const updated = await mod.inv.updateInvoice({
      id: '18', amount: 100000, amountExcl: '', taxAmount: '', reason: '票面金额录错',
    })
    expect(calls.at(-1)).toEqual({
      url: '/api/ar/invoice-update',
      body: { id: '18', amount: 100000, reason: '票面金额录错' },
    })
    expect(updated.amount).toBe(100000)
    expect(updated.version).toBe(2)
    expect(updated.receiptDiff).toBe('10.00')
    expect(mod.inv.INVOICES[0]?.no).toBe('INV-API-19')

    const linked = await mod.inv.linkInvoiceSettlements('18', ['sp-1', 'sp-2'])
    expect(calls.at(-1)).toEqual({ url: '/api/ar/invoice-link', body: { id: '18', settleIds: ['sp-1', 'sp-2'] } })
    expect(linked.linkStatus).toBe('已关联')
    expect(linked.linkedAmount).toBe('90.00')
    expect(linked.links).toHaveLength(2)

    const unlinked = await mod.inv.unlinkInvoiceSettlements('18', ['sp-1', 'sp-2'], '误关联结算期')
    expect(calls.at(-1)).toEqual({
      url: '/api/ar/invoice-unlink',
      body: { id: '18', settleIds: ['sp-1', 'sp-2'], reason: '误关联结算期' },
    })
    expect(unlinked.linkStatus).toBe('待关联结算')
    expect(unlinked.linkedAmount).toBe('0.00')
    expect(unlinked.links).toEqual([])
  })

  it('confirm-pay: 请求体带实际到账日; AR-0002 上抛不重注; 正常轨回读行 splice', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0

    await expect(mod.ar.arConfirmPay('AR-0002', '2026-10-20')).rejects.toThrow('已回款不可重复确认')
    expect(mod.ar.RECEIVABLES[0]?.state).toBe('已录入') // 失败不动本地行
    expect(calls.at(-1)).toEqual({ url: '/api/ar/confirm-pay', body: { id: 'AR-0002', receivedOn: '2026-10-20' } })

    await mod.ar.arConfirmPay('AR-2609-01', '2026-10-21')
    expect(mod.ar.RECEIVABLES[0]?.state).toBe('已回款') // 回读行已重注
    expect(mod.ar.RECEIVABLES[0]?.gotAt).toBe('2026-10-21')
  })

  it('dunning / finish-entry / upload-settle / custmap 增改: 请求体形状 + 响应行重注', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0

    await mod.ar.arDunning('AR-2609-01', '电话', '承诺月底付款')
    expect(calls.at(-1)).toEqual({ url: '/api/ar/dunning', body: { id: 'AR-2609-01', way: '电话', note: '承诺月底付款' } })
    expect(mod.ar.RECEIVABLES[0]?.dunning).toBe(2)

    await mod.ar.arFinishEntry('AR-2609-01', '25********20', '2026-10-30')
    expect(calls.at(-1)?.url).toBe('/api/ar/finish-entry')
    expect(mod.ar.RECEIVABLES[0]?.invoice).toBe('25********20')
    expect(mod.ar.RECEIVABLES[0]?.due).toBe('2026-10-30')

    await mod.ar.arUploadSettle('AR-2609-01', [{ name: '对账单.pdf', size: 2048 }])
    // E5: 附件项多带一个 path 键 (无落盘实体时归空串), 后端 ArSettleFileInput 同键
    expect(calls.at(-1)).toEqual({ url: '/api/ar/upload-settle', body: { id: 'AR-2609-01', files: [{ name: '对账单.pdf', size: 2048, path: '' }] } })
    expect(mod.ar.RECEIVABLES[0]?.settleFiles).toHaveLength(1)

    await mod.ar.arUploadSettle('AR-2609-01', [{ name: '落盘件.pdf', size: 4096, path: 'ar/202609/aabbccddeeff_落盘件.pdf' }])
    expect(calls.at(-1)?.body).toEqual({ id: 'AR-2609-01', files: [{ name: '落盘件.pdf', size: 4096, path: 'ar/202609/aabbccddeeff_落盘件.pdf' }] })

    await mod.inv.addCustMap('上海哔哩哔哩科技有限公司', 'C103')
    expect(calls.at(-1)).toEqual({ url: '/api/ar/custmap-add', body: { pdf: '上海哔哩哔哩科技有限公司', cust: 'C103' } })
    expect(mod.inv.CUST_MAP.at(-1)?.cust).toBe('C103')

    await mod.inv.updateCustMap(0, '快手-工商全称改', 'C101')
    expect(calls.at(-1)?.url).toBe('/api/ar/custmap-update')
    expect((calls.at(-1)?.body as Record<string, unknown>).id).toBe('北京快手科技有限公司') // 旧 pdf 充当行标识
    expect(mod.inv.CUST_MAP[0]?.pdf).toBe('快手-工商全称改')
  })

  it('预取失败后挂域级错误+数组保持空, 重试落位 (L23)', async () => {
    stubSession()
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'ar')
    vi.stubGlobal('fetch', vi.fn(async () => {
      throw new Error('network down')
    }))
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => undefined)
    const mod = await import('@/data/invoices')
    await mod.ensureArsBoot() // 失败不回落种子, 域级错误挂 BOOT_ERRORS (L23 显式警示)
    expect(warn).toHaveBeenCalled()
    const { BOOT_ERRORS } = await import('@/data/helpers') // 同一模块实例 (resetModules 后)
    expect(BOOT_ERRORS['ar']).toContain('连不上服务器') // http 层折的人话, 域级错误挂出 (DataLoadBanner 消费)
    expect(mod.INVOICES).toHaveLength(0) // 真轨初始空, 失败不回落种子 (L23)
    expect(mod.CUST_MAP).toHaveLength(0)

    // 换上可用的 fetch 再兜一次 → 三键换水成功
    const calls: Array<{ url: string }> = []
    vi.stubGlobal('fetch', fakeFetch(calls as Array<{ url: string; body?: unknown }>))
    await mod.ensureArsBoot()
    expect(mod.INVOICES).toHaveLength(1)
    expect(BOOT_ERRORS['ar']).toBeUndefined() // 落位清错误 (警示条消失)
    warn.mockRestore()
  })
})
