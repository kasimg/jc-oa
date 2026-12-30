// @vitest-environment jsdom
// 项目月度对账台账数据/菜单/路由接线测试 (reconcile ticket 08):
// ① mock 轨零网络; ② 查询串与行/下钻/主体汇总归一; ③ API 轨 GET 端点、hiddenColumns、错误挂 BOOT_ERRORS、reqSeq 竞态;
// ④ 菜单/路由接线与未结算显式文案/待核实徽标口径.
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  EMPTY_RECONCILE_FILTERS, RECONCILE_API_ON, RECONCILE_ROWS,
  loadReconcile, reconcileDetailOf, reconcileQueryString, reconcileRowOf, reconcileSummaryOf,
} from '@/data/reconcile'
import {
  reconcileCustomerMoney, reconcileMoney, reconcileStateTone, reconcileVerifyText, reconcileVerifyTone,
} from '@/biz/reconcile'
import { MENU_GROUPS, flattenMenuGroups } from '@/menus'
import { router } from '@/router'

const wireRow = (over: Record<string, unknown> = {}): Record<string, unknown> => ({
  month: '2026-11', proj: 'PRJ-A', projectName: '项目A', customer: '91880001',
  customerName: '客户全称', customerShort: '客户简称', industry: '数据标注',
  tags: ['长期'], owner: '商务甲', owners: ['商务甲'], pm: 'PM甲', metadataSource: 'SNAPSHOT',
  needsVerify: false, pendingVerify: [], customerSettled: true, customerSettlementState: '已结算',
  projectReceivable: '100.00', ourInvoiced: '106.00', customerReceived: '106.00',
  supplierPayable: '80.00', pendingTotal: '0.00', supplierPaid: '30.00',
  customerSettleMinusPaid: '70.00', receivedMinusPaid: '76.00', dualDiff: '20.00',
  otherPayable: '0.00', projectPayable: '80.00', projectBalance: '20.00', projectUnsettled: '50.00',
  ...over,
})

describe('reconcile 数据层 mock 轨', () => {
  const fetchSpy = vi.fn()

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('mock 轨开关关: 零网络, 初始空', async () => {
    expect(RECONCILE_API_ON).toBe(false)
    await loadReconcile({ ...EMPTY_RECONCILE_FILTERS, month: '2026-11' })
    expect(fetchSpy).not.toHaveBeenCalled()
    expect(RECONCILE_ROWS).toHaveLength(0)
  })
})

describe('reconcile 查询串/归一/展示口径', () => {
  it('空条件不落键; 有值去空白并编码; 开票主体与打款主体独立参数', () => {
    expect(reconcileQueryString({})).toBe('')
    expect(reconcileQueryString({ ...EMPTY_RECONCILE_FILTERS, month: ' 2026-11 ', project: 'PRJ-A' }))
      .toBe('?month=2026-11&project=PRJ-A')
    expect(reconcileQueryString({
      ...EMPTY_RECONCILE_FILTERS, invoicingEntity: '开票主体甲', payerEntity: '镇江嘉创',
    })).toBe('?invoicingEntity=%E5%BC%80%E7%A5%A8%E4%B8%BB%E4%BD%93%E7%94%B2&payerEntity=%E9%95%87%E6%B1%9F%E5%98%89%E5%88%9B')
  })

  it('行归一: 未结算/隐藏字段保持 null, 标签数组兜底, 保存零元保留 0.00', () => {
    const row = reconcileRowOf(wireRow({
      customerSettled: false, customerSettlementState: '未结算',
      projectReceivable: null, dualDiff: null, tags: 'bad', pendingVerify: ['owner', 'receipt'],
      needsVerify: true,
    }))
    expect(row.projectReceivable).toBeNull()
    expect(row.dualDiff).toBeNull()
    expect(row.tags).toEqual([])
    expect(row.pendingVerify).toEqual(['owner', 'receipt'])
    expect(reconcileCustomerMoney(row, row.projectReceivable)).toBe('未结算')
    expect(reconcileVerifyText(row)).toBe('待核实：负责人、回款记录')
    expect(reconcileVerifyTone(row)).toBe('warn')
    expect(reconcileStateTone('已结算')).toBe('teal')

    const zero = reconcileRowOf(wireRow({ projectReceivable: '0.00', pendingVerify: [], needsVerify: false }))
    expect(reconcileCustomerMoney(zero, zero.projectReceivable)).toBe('0.00')
    expect(reconcileMoney(zero.pendingTotal)).toBe('0.00')
    expect(reconcileMoney(null)).toBe('—')
    expect(reconcileVerifyText(zero)).toBe('已核实')
    expect(reconcileVerifyTone(zero)).toBe('mute')

    const hidden = reconcileRowOf({ month: '2026-11', proj: 'PRJ-A', customerSettled: true })
    expect(hidden.projectReceivable).toBeNull()
    expect(reconcileCustomerMoney(hidden, hidden.projectReceivable)).toBe('—')
  })

  it('下钻归一: 客户分节缺省 null, 供应商兜底空数组, 时间线走统一行归一', () => {
    const detail = reconcileDetailOf({
      month: '2026-11', proj: 'PRJ-A', projectName: '项目A', customerVisible: false,
      row: wireRow(), settlement: null, invoices: null, receivables: null,
      supplier: { applies: [], paidDetails: [], unsettledDetails: [], bills: [] },
      timeline: [{
        id: '9', kind: 'FIELD_CHANGE', kindText: '字段变更', docType: 'customer_settlement',
        docCode: 'CS-2026-11', occurredOn: '2026-11-01', operatedAt: '2026-12-24 10:00:00',
      }],
    })
    expect(detail.customerVisible).toBe(false)
    expect(detail.settlement).toBeNull()
    expect(detail.invoices).toBeNull()
    expect(detail.receivables).toBeNull()
    expect(detail.supplier.applies).toEqual([])
    expect(detail.timeline[0]).toMatchObject({ id: '9', docCode: 'CS-2026-11', docTypeText: '' })

    const bare = reconcileDetailOf({ month: '2026-11', proj: 'PRJ-A' })
    expect(bare.supplier).toEqual({ applies: [], paidDetails: [], unsettledDetails: [], bills: [] })
    expect(bare.row.projectReceivable).toBeNull()
  })

  it('主体汇总归一: 两维独立数组与数值字段', () => {
    const summary = reconcileSummaryOf({
      from: '2026-11', to: '2026-11',
      byInvoicingEntity: [{ entity: '开票主体甲', taxId: 'TAX-A', invoiceCount: '1', invoiceAmount: '106.00' }],
      byPayerEntity: [{ payer: '镇江嘉创', settledApplyCount: 1, settledApplyAmount: '61.00' }],
    })
    expect(summary.byInvoicingEntity[0]).toMatchObject({
      entity: '开票主体甲', invoiceCount: 1, invoiceAmount: '106.00', linkedAmount: '',
    })
    expect(summary.byPayerEntity[0]).toMatchObject({
      payer: '镇江嘉创', settledApplyCount: 1, settledApplyAmount: '61.00', billCount: 0,
    })
  })
})

describe('reconcile 数据层 API 轨', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  async function importApiTrack(handlers: ((url: string) => unknown)[]): Promise<typeof import('@/data/reconcile')> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'reconcileLedger')
    let i = 0
    vi.stubGlobal('fetch', vi.fn(async (input: unknown) => {
      const handler = handlers[Math.min(i, handlers.length - 1)]
      i += 1
      return handler(String(input))
    }))
    return await import('@/data/reconcile')
  }

  const envelope = (data: unknown): unknown => ({
    ok: true, status: 200, json: async () => ({ code: 'OK', message: 'ok', data }),
  })

  it('GET 台账/下钻/主体汇总: 带筛选串, hiddenColumns 落位, 行/详情/汇总现场覆写', async () => {
    const calls: string[] = []
    const mod = await importApiTrack([
      (url) => {
        calls.push(url)
        return envelope({
          rows: [wireRow()],
          hiddenColumns: { reconcileLedger: ['projectReceivable', 'customerName'] },
        })
      },
      (url) => {
        calls.push(url)
        return envelope({
          rows: [{ ...reconcileDetailOf({}), month: '2026-11', proj: 'PRJ-A', projectName: '项目A', row: wireRow(), customerVisible: true }],
          hiddenColumns: { reconcileLedger: ['customerName'] },
        })
      },
      (url) => {
        calls.push(url)
        return envelope({
          rows: {
            from: '2026-11', to: '2026-11',
            byInvoicingEntity: [{ entity: '开票主体甲' }],
            byPayerEntity: [{ payer: '镇江嘉创' }],
          },
          hiddenColumns: {},
        })
      },
    ])
    expect(mod.RECONCILE_API_ON).toBe(true)
    await mod.loadReconcile({
      ...EMPTY_RECONCILE_FILTERS, month: ' 2026-11 ', invoicingEntity: '开票主体甲', payerEntity: '镇江嘉创',
    })
    expect(calls[0]).toContain('/api/reconcileLedger?')
    expect(calls[0]).toContain('month=2026-11')
    expect(calls[0]).toContain('invoicingEntity=')
    expect(calls[0]).toContain('payerEntity=')
    expect(mod.RECONCILE_ROWS).toHaveLength(1)
    expect(mod.RECONCILE_ROWS[0]?.proj).toBe('PRJ-A')
    expect(mod.RECONCILE_HIDDEN.ledger).toEqual(['projectReceivable', 'customerName'])

    await mod.loadReconcileDetail('PRJ-A', '2026-11')
    expect(calls[1]).toContain('/api/reconcileLedgerDetail?project=PRJ-A&month=2026-11')
    expect(mod.RECONCILE_DETAIL.value).toMatchObject({ proj: 'PRJ-A', month: '2026-11', customerVisible: true })
    expect(mod.RECONCILE_HIDDEN.detail).toEqual(['customerName'])

    await mod.loadReconcileSummary({ ...EMPTY_RECONCILE_FILTERS, month: '2026-11' })
    expect(calls[2]).toContain('/api/reconcileEntitySummary?month=2026-11')
    expect(mod.RECONCILE_SUMMARY.value?.byInvoicingEntity[0]?.entity).toBe('开票主体甲')
    expect(mod.RECONCILE_SUMMARY.value?.byPayerEntity[0]?.payer).toBe('镇江嘉创')
    const { BOOT_ERRORS } = await import('@/data/helpers')
    expect(BOOT_ERRORS.reconcile).toBeUndefined()
    expect(BOOT_ERRORS.reconcileDetail).toBeUndefined()
    expect(BOOT_ERRORS.reconcileSummary).toBeUndefined()
  })

  it('业务失败挂 BOOT_ERRORS 不抛不覆写; 重试成功清错; rows=null 保持现值', async () => {
    const warnSpy = vi.spyOn(console, 'warn').mockImplementation(() => {})
    const mod = await importApiTrack([
      () => ({ ok: true, status: 200, json: async () => ({ code: 'REC-0001', message: '统计期间非法', data: null }) }),
      () => envelope({ rows: [wireRow()], hiddenColumns: {} }),
      () => envelope({ rows: null, hiddenColumns: {} }),
    ])
    const { BOOT_ERRORS } = await import('@/data/helpers')
    await mod.loadReconcile({ ...EMPTY_RECONCILE_FILTERS, month: 'bad' })
    expect(mod.RECONCILE_ROWS).toHaveLength(0)
    expect(BOOT_ERRORS.reconcile).toContain('统计期间非法')
    await mod.loadReconcile()
    expect(BOOT_ERRORS.reconcile).toBeUndefined()
    expect(mod.RECONCILE_ROWS).toHaveLength(1)
    await mod.loadReconcile()
    expect(mod.RECONCILE_ROWS).toHaveLength(1)
    warnSpy.mockRestore()
  })

  it('reqSeq 竞态: 台账晚到响应丢弃, 只认最后一次请求', async () => {
    const deferred = (): { promise: Promise<unknown>, resolve: (v: unknown) => void } => {
      let resolve: (v: unknown) => void = () => undefined
      const promise = new Promise<unknown>((r) => { resolve = r })
      return { promise, resolve }
    }
    const first = deferred()
    const second = deferred()
    const mod = await importApiTrack([() => first.promise, () => second.promise])
    const p1 = mod.loadReconcile({ ...EMPTY_RECONCILE_FILTERS, project: 'PRJ-OLD' })
    const p2 = mod.loadReconcile({ ...EMPTY_RECONCILE_FILTERS, project: 'PRJ-NEW' })
    second.resolve(envelope({ rows: [wireRow({ proj: 'PRJ-NEW' })], hiddenColumns: {} }))
    await p2
    first.resolve(envelope({ rows: [wireRow({ proj: 'PRJ-OLD' })], hiddenColumns: {} }))
    await p1
    expect(mod.RECONCILE_ROWS).toHaveLength(1)
    expect(mod.RECONCILE_ROWS[0]?.proj).toBe('PRJ-NEW')
    expect(mod.RECONCILE_HIDDEN.ledger).toEqual([])
  })
})

describe('项目月度对账台账菜单与路由接线', () => {
  it('财务组含项目月度对账台账 (业务时间线之后), 路由 /reconcile 为实页并挂 menu 权限键', () => {
    const fin = MENU_GROUPS.find((g) => g.title === '财务')
    expect(fin?.items.map((i) => i.name)).toEqual([
      'ar', 'ap', 'cost', 'invoices', 'finboard', 'timeline', 'operating', 'reconcile',
      'reconcileexceptions', 'reim', 'exptree', 'coacct', 'acctsubject', 'payroll',
    ])
    expect(flattenMenuGroups().find((x) => x.item.name === 'reconcile')?.item.title).toBe('项目月度对账台账')
    const route = router.resolve('/reconcile')
    expect(route.name).toBe('reconcile')
    expect(route.meta.title).toBe('项目月度对账台账')
    expect(route.meta.placeholder).not.toBe(true)
    expect(route.path).toBe('/reconcile')
  })
})
