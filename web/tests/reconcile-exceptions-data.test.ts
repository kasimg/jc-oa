// @vitest-environment jsdom
// 跨月对账异常与待办中心数据/展示/菜单路由接线测试 (reconcile ticket 10):
// ① mock 轨零网络、初始空; ② 查询串与行归一 (事件/快照/时间线同源); ③ 异常/待办金额/账期/文案口径;
// ④ API 轨 GET 列表/详情、hiddenColumns、BOOT_ERRORS、rows=null 保持、reqSeq 竞态;
// ⑤ 菜单/路由: 财务组对账异常中心在项目月度对账台账后, /reconcileexceptions 实页非占位.
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  EMPTY_RECONCILE_EXCEPTION_FILTERS, RECONCILE_EXCEPTION_API_ON, RECONCILE_EXCEPTION_DETAIL,
  RECONCILE_EXCEPTION_ROWS, exceptionDetailQueryString, exceptionQueryString,
  loadReconcileExceptionDetail, loadReconcileExceptions, reconcileExceptionOf,
} from '@/data/reconcileExceptions'
import {
  EXCEPTION_CATEGORY_CODES, EXCEPTION_CATEGORY_OPTIONS, EXCEPTION_KIND_OPTIONS,
  exceptionAmountItems, exceptionAmountLabel, exceptionAmountText, exceptionAsDiff,
  exceptionCanAct, exceptionCategoryText, exceptionCheckTone, exceptionEventRoute,
  exceptionInvoiceLink, exceptionKindTone, exceptionPartyText, exceptionProgressTone,
  exceptionProjectFullText, exceptionResultText, exceptionTimelineLink, exceptionTimeText,
} from '@/biz/reconcileExceptions'
import { MENU_GROUPS, flattenMenuGroups } from '@/menus'
import { router } from '@/router'

const wireException = (over: Record<string, unknown> = {}): Record<string, unknown> => ({
  key: 'INVOICE_DIFF:7', category: 'INVOICE_DIFF', categoryText: '逐票结算开票差异',
  kind: 'EXCEPTION', kindText: '异常', proj: 'PRJ-A', projectName: '项目A',
  projectCodes: ['PRJ-A'], customerName: '客户全称', customerShort: '客户简称',
  refType: 'invoice', refId: '7', docNo: 'INV-001', month: '2026-11', period: '',
  dueDate: '', overdueDays: null, checkStatus: '待确认', progressStatus: '处理中',
  basisVersion: 3, invoiceAmount: '100.00', linkedAmount: '100.01', diffAmount: '0.01',
  diffSide: '结算较高', confirmedDiff: '', explanation: '尾差说明', explainedBy: '商务甲',
  explainedAt: '2026-12-01 10:00:00', confirmedBy: '', confirmedAt: '', confirmedReason: '',
  confirmedConclusion: '', receivableAmount: '', settleAmount: '', customerSettledAmount: '',
  overAmount: '', applyAmount: '', billAmount: '', paidAmount: '', unpaidAmount: '',
  supplierPaidAmount: '', supplierName: '', payerName: '', open: true,
  events: [{
    id: 'e1', eventType: 'EXPLAIN', eventText: '补充差异说明', fromCheckStatus: '待确认',
    toCheckStatus: '待确认', fromProgressStatus: '待处理', toProgressStatus: '处理中',
    basisVersion: 3, note: '尾差说明', actorName: '商务甲', at: '2026-12-01 10:00:00',
  }],
  snapshots: [{
    trailId: 't9', occurredOn: '2026-12-02', operatedAt: '2026-12-02 11:00:00',
    confirmedBy: '财务乙', confirmedAt: '2026-12-02 11:00:00', reason: '尾差属实',
    conclusion: '接受差异', diff: '0.01', ruleVersion: 'RECON_DIFF_V1',
    documents: [{ docType: 'sales_invoice', docTypeText: '销项发票', docId: '7', docCode: 'INV-001', docVersion: 2 }],
    relations: null, basis: { formula: '结算开票差额 = 关联客户结算含税金额合计 − 发票价税合计' },
    amounts: [{ label: '结算开票差额', field: 'diffAmount', value: '0.01', sensitivity: 'AMOUNT', masked: false }],
  }],
  timeline: [{
    id: 'tl1', kind: 'STATUS_CHANGE', kindText: '状态流转', action: 'CONFIRM', actionText: '确认',
    docType: 'reconcile_confirm', docTypeText: '对账确认', docId: '1', docCode: 'INV-001',
    docVersion: 1, projectCode: 'PRJ-A', projectName: '项目A', projectCodes: ['PRJ-A'],
    occurredOn: '2026-12-02', operatedAt: '2026-12-02 11:00:00', actorName: '财务乙',
    reason: '确认差异',
  }],
  ...over,
})

describe('reconcileExceptions 数据层 mock 轨', () => {
  const fetchSpy = vi.fn()

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('mock 轨开关关: 零网络, 初始空; 详情不发请求', async () => {
    expect(RECONCILE_EXCEPTION_API_ON).toBe(false)
    await loadReconcileExceptions({ ...EMPTY_RECONCILE_EXCEPTION_FILTERS, month: '2026-11' })
    await loadReconcileExceptionDetail('INVOICE_DIFF:7', { ...EMPTY_RECONCILE_EXCEPTION_FILTERS, month: '2026-11' })
    expect(fetchSpy).not.toHaveBeenCalled()
    expect(RECONCILE_EXCEPTION_ROWS).toHaveLength(0)
    expect(RECONCILE_EXCEPTION_DETAIL.value).toBeNull()
  })
})

describe('reconcileExceptions 查询串 / 归一 / 展示口径', () => {
  it('列表查询串: 空条件不落键, 有值去空白并编码; 详情只带 key + month/asOf', () => {
    expect(exceptionQueryString({})).toBe('')
    expect(exceptionQueryString({
      kind: ' EXCEPTION ', category: 'INVOICE_DIFF', project: 'PRJ-A', checkStatus: '待确认',
      progressStatus: '处理中', onlyOpen: 'true', month: '2026-11', asOf: '2026-12-01',
    })).toBe('?kind=EXCEPTION&category=INVOICE_DIFF&project=PRJ-A&checkStatus=%E5%BE%85%E7%A1%AE%E8%AE%A4'
      + '&progressStatus=%E5%A4%84%E7%90%86%E4%B8%AD&onlyOpen=true&month=2026-11&asOf=2026-12-01')
    expect(exceptionDetailQueryString(' INVOICE_DIFF:7 ', {
      ...EMPTY_RECONCILE_EXCEPTION_FILTERS, kind: 'EXCEPTION', month: '2026-11', asOf: '2026-12-01',
    })).toBe('?key=INVOICE_DIFF%3A7&month=2026-11&asOf=2026-12-01')
  })

  it('行归一: 事件/快照/时间线逐键映射, 缺键坏值兜底为空', () => {
    const row = reconcileExceptionOf(wireException({
      projectCodes: 'bad', events: 'bad', snapshots: 'bad', timeline: 'bad',
    }))
    expect(row).toMatchObject({
      key: 'INVOICE_DIFF:7', category: 'INVOICE_DIFF', kind: 'EXCEPTION', proj: 'PRJ-A',
      projectCodes: [], diffAmount: '0.01', checkStatus: '待确认', progressStatus: '处理中',
      basisVersion: 3, open: true, events: [], snapshots: [], timeline: [],
    })
    const full = reconcileExceptionOf(wireException())
    expect(full.events[0]).toMatchObject({ id: 'e1', eventType: 'EXPLAIN', note: '尾差说明' })
    expect(full.snapshots[0]).toMatchObject({
      trailId: 't9', confirmedBy: '财务乙', conclusion: '接受差异', diff: '0.01',
    })
    expect(full.snapshots[0]?.documents[0]).toMatchObject({ docCode: 'INV-001', docVersion: 2 })
    expect(full.snapshots[0]?.amounts[0]).toMatchObject({ field: 'diffAmount', value: '0.01' })
    expect(full.timeline[0]).toMatchObject({
      id: 'tl1', kindText: '状态流转', docCode: 'INV-001', projectCode: 'PRJ-A',
    })
  })

  it('展示口径: 类型/分类文案, 项目/往来方/账期/金额按分类取数', () => {
    expect(EXCEPTION_KIND_OPTIONS.map((o) => o.v)).toEqual(['TODO', 'EXCEPTION'])
    expect(EXCEPTION_CATEGORY_OPTIONS).toHaveLength(9)
    expect(EXCEPTION_CATEGORY_OPTIONS).toContainEqual({ v: 'RECEIPT_DIFF', t: '回款金额差异' })
    const row = reconcileExceptionOf(wireException())
    expect(exceptionCategoryText(row)).toBe('逐票结算开票差异')
    expect(exceptionProjectFullText(row)).toBe('项目A（PRJ-A）')
    expect(exceptionPartyText(row)).toBe('客户全称')
    expect(exceptionTimeText(row)).toBe('业务月 2026-11')
    expect(exceptionAmountLabel(row)).toBe('结算开票差额')
    expect(exceptionAmountText(row)).toBe('0.01')
    expect(exceptionResultText(row)).toBe('尾差说明')
    expect(exceptionKindTone(row.kind)).toBe('down')
    expect(exceptionCheckTone('待确认')).toBe('warn')
    expect(exceptionProgressTone('处理中')).toBe('info')
    expect(exceptionEventRoute(row.events[0]!)).toBe('待处理 → 处理中')

    const overdue = reconcileExceptionOf(wireException({
      key: 'INVOICE_OVERDUE:2', category: EXCEPTION_CATEGORY_CODES.invoiceOverdue,
      categoryText: '', kind: 'EXCEPTION', kindText: '', invoiceAmount: '', receivableAmount: '66.00',
      dueDate: '2026-11-10', overdueDays: 5, explanation: '', refId: '2',
    }))
    expect(exceptionCategoryText(overdue)).toBe('已开票未回款（逾期）')
    expect(exceptionTimeText(overdue)).toBe('业务月 2026-11 · 约定回款日 2026-11-10 · 逾期 5 天')
    expect(exceptionAmountLabel(overdue)).toBe('未回款金额')
    expect(exceptionAmountText(overdue)).toBe('66.00')
    expect(exceptionKindTone(overdue.kind)).toBe('down')

    const overspend = reconcileExceptionOf(wireException({
      key: 'CUMULATIVE_OVERSPEND:PRJ-A', category: EXCEPTION_CATEGORY_CODES.cumulativeOverspend,
      refType: 'project', refId: 'PRJ-A', docNo: 'PRJ-A', overAmount: '20.00',
      customerSettledAmount: '100.00', supplierPaidAmount: '120.00', invoiceAmount: '',
      linkedAmount: '', diffAmount: '', confirmedDiff: '', settleAmount: '', receivableAmount: '',
      applyAmount: '', billAmount: '', paidAmount: '', unpaidAmount: '',
    }))
    expect(exceptionAmountLabel(overspend)).toBe('累计超支金额')
    expect(exceptionAmountText(overspend)).toBe('20.00')
    expect(exceptionAmountItems(overspend).map((i) => i.key)).toEqual(
      ['customerSettledAmount', 'supplierPaidAmount', 'overAmount'])
    expect(exceptionTimelineLink(overspend)).toBe('/timeline?project=PRJ-A')
    expect(exceptionTimelineLink(row)).toBe('/timeline?project=PRJ-A&doc=INV-001')
    expect(exceptionInvoiceLink(row)).toBe('/ar?tab=invoices&doc=7')

    const receiptDiff = reconcileExceptionOf(wireException({
      key: 'RECEIPT_DIFF:8', category: EXCEPTION_CATEGORY_CODES.receiptDiff,
      categoryText: '', kind: 'EXCEPTION', kindText: '', refId: '8', docNo: 'INV-008',
      invoiceAmount: '99.99', receivableAmount: '100.00', diffAmount: '0.01',
      linkedAmount: '', diffSide: '', explanation: '', confirmedDiff: '',
    }))
    expect(exceptionCategoryText(receiptDiff)).toBe('回款金额差异')
    expect(exceptionAmountLabel(receiptDiff)).toBe('到账差额')
    expect(exceptionAmountText(receiptDiff)).toBe('0.01')
    expect(exceptionAmountItems(receiptDiff)).toEqual([
      { key: 'invoiceAmount', label: '发票价税合计', value: '99.99', misc: '' },
      { key: 'receivableAmount', label: '实际到账金额', value: '100.00', misc: '' },
      { key: 'diffAmount', label: '到账差额', value: '0.01', misc: '' },
    ])
    expect(exceptionCanAct(receiptDiff)).toBe(false)
    expect(exceptionInvoiceLink(receiptDiff)).toBe('/ar?tab=invoices&doc=8')
    const hidden = reconcileExceptionOf(wireException({
      category: EXCEPTION_CATEGORY_CODES.receiptDiff, categoryText: '',
      invoiceAmount: undefined, receivableAmount: undefined, diffAmount: undefined,
    }))
    expect(exceptionAmountItems(hidden)).toEqual([])
    expect(exceptionAmountText(hidden)).toBe('—')
  })

  it('差异事项操作闸与弹窗口径映射; 非差异事项不可说明/确认', () => {
    const row = reconcileExceptionOf(wireException())
    expect(exceptionCanAct(row)).toBe(true)
    expect(exceptionCanAct(reconcileExceptionOf(wireException({ checkStatus: '已确认' })))).toBe(false)
    expect(exceptionCanAct(reconcileExceptionOf(wireException({
      category: EXCEPTION_CATEGORY_CODES.billUnpaid, checkStatus: '待确认',
    })))).toBe(false)
    const diff = exceptionAsDiff(row)
    expect(diff).toMatchObject({
      id: 'INVOICE_DIFF:7', invoiceId: '7', invoiceNo: 'INV-001', invoiceAmount: '100.00',
      linkedAmount: '100.01', diffAmount: '0.01', basisVersion: 3, checkStatus: '待确认',
      progressStatus: '处理中', explanation: '尾差说明',
    })
    expect(diff.snapshots).toHaveLength(1)
    expect(diff.events).toHaveLength(1)
  })
})

describe('reconcileExceptions 数据层 API 轨', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  async function importApiTrack(
    handlers: ((url: string) => unknown)[],
  ): Promise<typeof import('@/data/reconcileExceptions')> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'reconcileExceptions')
    let i = 0
    vi.stubGlobal('fetch', vi.fn(async (input: unknown) => {
      const handler = handlers[Math.min(i, handlers.length - 1)]
      i += 1
      return handler(String(input))
    }))
    return await import('@/data/reconcileExceptions')
  }

  const envelope = (data: unknown): unknown => ({
    ok: true, status: 200, json: async () => ({ code: 'OK', message: 'ok', data }),
  })

  it('GET 列表/详情: 带筛选串, hiddenColumns 落位, 行/详情覆写, 成功清域级错误', async () => {
    const calls: string[] = []
    const mod = await importApiTrack([
      (url) => {
        calls.push(url)
        return envelope({ rows: [wireException()], hiddenColumns: { reconcileExceptions: ['invoiceAmount'] } })
      },
      (url) => {
        calls.push(url)
        return envelope({ rows: [wireException({ refId: '7' })], hiddenColumns: { reconcileExceptions: ['snapshots'] } })
      },
    ])
    expect(mod.RECONCILE_EXCEPTION_API_ON).toBe(true)
    await mod.loadReconcileExceptions({
      ...EMPTY_RECONCILE_EXCEPTION_FILTERS, kind: 'EXCEPTION', category: 'INVOICE_DIFF',
      project: 'PRJ-A', checkStatus: '待确认', progressStatus: '处理中', onlyOpen: 'true',
      month: ' 2026-11 ', asOf: '2026-12-01',
    })
    expect(calls[0]).toContain('/api/reconcileExceptions?kind=EXCEPTION&category=INVOICE_DIFF')
    expect(calls[0]).toContain('month=2026-11')
    expect(calls[0]).toContain('asOf=2026-12-01')
    expect(calls[0]).not.toContain('dueDays')
    expect(mod.RECONCILE_EXCEPTION_ROWS).toHaveLength(1)
    expect(mod.RECONCILE_EXCEPTION_ROWS[0]).toMatchObject({ key: 'INVOICE_DIFF:7', proj: 'PRJ-A' })
    expect(mod.RECONCILE_EXCEPTION_HIDDEN.list).toEqual(['invoiceAmount'])

    await mod.loadReconcileExceptionDetail('INVOICE_DIFF:7', {
      ...EMPTY_RECONCILE_EXCEPTION_FILTERS, month: '2026-11', asOf: '2026-12-01',
    })
    expect(calls[1]).toContain('/api/reconcileExceptionDetail?key=INVOICE_DIFF%3A7&month=2026-11')
    expect(calls[1]).toContain('asOf=2026-12-01')
    expect(calls[1]).not.toContain('dueDays')
    expect(mod.RECONCILE_EXCEPTION_DETAIL.value).toMatchObject({
      key: 'INVOICE_DIFF:7', docNo: 'INV-001', refId: '7',
    })
    expect(mod.RECONCILE_EXCEPTION_DETAIL.value?.timeline).toHaveLength(1)
    expect(mod.RECONCILE_EXCEPTION_HIDDEN.detail).toEqual(['snapshots'])
    const { BOOT_ERRORS } = await import('@/data/helpers')
    expect(BOOT_ERRORS.reconcileExceptions).toBeUndefined()
    expect(BOOT_ERRORS.reconcileExceptionDetail).toBeUndefined()
  })

  it('业务失败挂 BOOT_ERRORS 不抛不覆写; 重试成功清错; rows=null 保持现值; 详情失败清空', async () => {
    const warnSpy = vi.spyOn(console, 'warn').mockImplementation(() => {})
    const mod = await importApiTrack([
      () => ({ ok: true, status: 200, json: async () => ({ code: 'RCN-0011', message: '对账异常查询参数非法', data: null }) }),
      () => envelope({ rows: [wireException()], hiddenColumns: {} }),
      () => envelope({ rows: null, hiddenColumns: {} }),
      () => ({ ok: true, status: 200, json: async () => ({ code: 'RCN-0011', message: '对账异常查询参数非法', data: null }) }),
    ])
    const { BOOT_ERRORS } = await import('@/data/helpers')
    await mod.loadReconcileExceptions({ ...EMPTY_RECONCILE_EXCEPTION_FILTERS, asOf: 'bad-date' })
    expect(mod.RECONCILE_EXCEPTION_ROWS).toHaveLength(0)
    expect(BOOT_ERRORS.reconcileExceptions).toContain('对账异常查询参数非法')
    await mod.loadReconcileExceptions()
    expect(BOOT_ERRORS.reconcileExceptions).toBeUndefined()
    expect(mod.RECONCILE_EXCEPTION_ROWS).toHaveLength(1)
    await mod.loadReconcileExceptions()
    expect(mod.RECONCILE_EXCEPTION_ROWS).toHaveLength(1)
    await mod.loadReconcileExceptionDetail('INVOICE_DIFF:7', { ...EMPTY_RECONCILE_EXCEPTION_FILTERS, month: 'bad' })
    expect(mod.RECONCILE_EXCEPTION_DETAIL.value).toBeNull()
    expect(BOOT_ERRORS.reconcileExceptionDetail).toContain('对账异常查询参数非法')
    warnSpy.mockRestore()
  })

  it('reqSeq 竞态: 列表与详情晚到响应均丢弃, 只认最后一次请求', async () => {
    const deferred = (): { promise: Promise<unknown>, resolve: (v: unknown) => void } => {
      let resolve: (v: unknown) => void = () => undefined
      const promise = new Promise<unknown>((r) => { resolve = r })
      return { promise, resolve }
    }
    const listFirst = deferred()
    const listSecond = deferred()
    const detailFirst = deferred()
    const detailSecond = deferred()
    const mod = await importApiTrack([
      () => listFirst.promise,
      () => listSecond.promise,
      () => detailFirst.promise,
      () => detailSecond.promise,
    ])
    const p1 = mod.loadReconcileExceptions({ ...EMPTY_RECONCILE_EXCEPTION_FILTERS, project: 'PRJ-OLD' })
    const p2 = mod.loadReconcileExceptions({ ...EMPTY_RECONCILE_EXCEPTION_FILTERS, project: 'PRJ-NEW' })
    listSecond.resolve(envelope({ rows: [wireException({ key: 'NEW', proj: 'PRJ-NEW' })], hiddenColumns: {} }))
    await p2
    listFirst.resolve(envelope({ rows: [wireException({ key: 'OLD', proj: 'PRJ-OLD' })], hiddenColumns: {} }))
    await p1
    expect(mod.RECONCILE_EXCEPTION_ROWS).toHaveLength(1)
    expect(mod.RECONCILE_EXCEPTION_ROWS[0]).toMatchObject({ key: 'NEW', proj: 'PRJ-NEW' })

    const d1 = mod.loadReconcileExceptionDetail('OLD')
    const d2 = mod.loadReconcileExceptionDetail('NEW')
    detailSecond.resolve(envelope({ rows: [wireException({ key: 'NEW' })], hiddenColumns: {} }))
    await d2
    detailFirst.resolve(envelope({ rows: [wireException({ key: 'OLD' })], hiddenColumns: {} }))
    await d1
    expect(mod.RECONCILE_EXCEPTION_DETAIL.value).toMatchObject({ key: 'NEW' })
  })
})

describe('对账异常中心菜单与路由接线', () => {
  it('财务组含对账异常中心 (项目月度对账台账之后), 路由 /reconcileexceptions 为实页', () => {
    const fin = MENU_GROUPS.find((g) => g.title === '财务')
    expect(fin?.items.map((i) => i.name)).toEqual([
      'ar', 'ap', 'cost', 'invoices', 'finboard', 'timeline', 'operating', 'reconcile',
      'reconcileexceptions', 'reim', 'exptree', 'coacct', 'acctsubject', 'payroll',
    ])
    expect(flattenMenuGroups().find((x) => x.item.name === 'reconcileexceptions')?.item.title)
      .toBe('对账异常中心')
    const route = router.resolve('/reconcileexceptions')
    expect(route.name).toBe('reconcileexceptions')
    expect(route.meta.title).toBe('对账异常中心')
    expect(route.meta.placeholder).not.toBe(true)
    expect(route.path).toBe('/reconcileexceptions')
  })
})
