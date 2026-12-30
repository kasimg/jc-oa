// @vitest-environment jsdom
// 对账看板汇总、万元展示与同口径导出纯规则/接线测试 (reconcile ticket 09):
// ① 万元仅展示换算, 精确可逆 (不反推、不漂移); ② 跨月趋势/客户汇总/项目合计发生额累加、余额取期末值;
// ③ 供应商汇总只按供应商维度累计, 不混入项目/客户口径; ④ 数据层供应商汇总筛选与导出请求;
// ⑤ 页面接线 (看板签/万元切换/导出点闸/看板组件).
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { afterEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import {
  RECONCILE_MONEY_COLS, reconcileAmount, reconcileCustomerMoney, reconcileCustomerRows,
  reconcileCustomerTotal, reconcileMoney, reconcileMoneyTip, reconcileProjectTotal,
  reconcileSupplierTotal, reconcileTrendRows, reconcileTrendTotal, wanAmount,
  type ReconcileMoneyFields,
} from '@/biz/reconcile'
import type { ReconcileRow, ReconcileSupplierBalance } from '@/data/reconcile'

const money = (over: Partial<Record<string, unknown>> = {}): Record<string, unknown> => ({
  month: '2026-11', proj: 'PRJ-A', projectName: '项目A', customer: 'C1',
  customerName: '客户全称', customerShort: '客户简称', industry: '数据标注',
  tags: ['长期'], owner: '商务甲', owners: ['商务甲'], pm: 'PM甲', metadataSource: 'SNAPSHOT',
  needsVerify: false, pendingVerify: [], customerSettled: true, customerSettlementState: '已结算',
  projectReceivable: '100.00', ourInvoiced: '106.00', customerReceived: '106.00',
  supplierPayable: '80.00', pendingTotal: '0.00', supplierPaid: '0.00',
  customerSettleMinusPaid: '100.00', receivedMinusPaid: '106.00', dualDiff: '20.00',
  otherPayable: '0.00', projectPayable: '80.00', projectBalance: '20.00', projectUnsettled: '80.00',
  ...over,
})

/** 精简造行: 只用看板汇总关心的字段 (类型断言穿过完整 ReconcileRow 形状) */
const row = (over: Record<string, unknown> = {}): ReconcileRow => money(over) as unknown as ReconcileRow

const sup = (over: Record<string, unknown> = {}): Record<string, unknown> => ({
  sup: 'S-9101', supplierName: '供应商甲', payer: '镇江嘉创', from: '2026-11', to: '2026-12',
  settledTotal: '180.00', paidInPeriod: '40.00', billUnpaidBalance: '110.00',
  unbilledSettled: '30.00', formedUnpaid: '50.00', partialRemaining: '60.00',
  actualUnpaidBalance: '140.00', bills: [], unbilledApplies: [], ...over,
})

describe('万元展示: 仅展示换算, 精确可逆', () => {
  it('元→万元按 1/10000 精确换算, 不丢 0.01 元尾数', () => {
    expect(wanAmount('12345.67')).toBe('1.234567')
    expect(wanAmount('100.00')).toBe('0.01')
    expect(wanAmount('1.00')).toBe('0.0001')
    expect(wanAmount('-0.01')).toBe('-0.000001')
    expect(wanAmount('0.00')).toBe('0')
    expect(reconcileAmount('12345.67', 'wan')).toBe('1.234567')
  })

  it('切回元/查看原值: 原始入账金额保持精确不变; 空值统一 —', () => {
    const original = '98765.43'
    expect(reconcileAmount(original, 'wan')).toBe('9.876543')
    // 切换单位只改展示, 原始串不被改动; 切回元直接还原原始入账金额 (不由万元展示值反推)
    expect(reconcileAmount(original, 'yuan')).toBe(original)
    expect(reconcileMoneyTip(original, 'wan')).toContain(original)
    expect(reconcileMoneyTip(original, 'yuan')).toBe('')
    expect(reconcileMoney(null, 'wan')).toBe('—')
    expect(reconcileMoney('0.00', 'wan')).toBe('0')
  })

  it('客户侧金额在万元显示下仍保留未结算语义', () => {
    const unsettled = row({ customerSettled: false, projectReceivable: null, dualDiff: null })
    expect(reconcileCustomerMoney(unsettled, unsettled.projectReceivable, 'wan')).toBe('未结算')
    const settled = row({ projectReceivable: '12345.67' })
    expect(reconcileCustomerMoney(settled, settled.projectReceivable, 'wan')).toBe('1.234567')
  })
})

describe('看板汇总: 跨月发生额累加、余额取期末值', () => {
  const novA = row({
    month: '2026-11', proj: 'PRJ-A', projectReceivable: '100.00', supplierPaid: '0.00', projectUnsettled: '80.00',
  })
  const novB = row({
    month: '2026-11', proj: 'PRJ-B', customer: 'C2', customerName: '客户乙', customerShort: '乙简称',
    projectReceivable: '60.00', ourInvoiced: '0.00', customerReceived: '0.00', supplierPayable: '40.00',
    pendingTotal: '0.00', supplierPaid: '0.00', customerSettleMinusPaid: '60.00', receivedMinusPaid: '0.00',
    dualDiff: '20.00', otherPayable: '0.00', projectPayable: '40.00', projectBalance: '20.00',
    projectUnsettled: '40.00',
  })
  const decA = row({
    month: '2026-12', proj: 'PRJ-A', customerSettled: false, customerSettlementState: '未结算',
    projectReceivable: null, ourInvoiced: '0.00', customerReceived: '0.00', supplierPayable: '0.00',
    pendingTotal: '0.00', supplierPaid: '80.00', customerSettleMinusPaid: null, receivedMinusPaid: '80.00',
    dualDiff: null, otherPayable: '0.00', projectPayable: '0.00', projectBalance: null, projectUnsettled: '0.00',
  })
  const decB = row({
    month: '2026-12', proj: 'PRJ-B', customer: 'C2', customerName: '客户乙', customerShort: '乙简称',
    customerSettled: false, customerSettlementState: '未结算', projectReceivable: null,
    ourInvoiced: '0.00', customerReceived: '0.00', supplierPayable: '0.00', pendingTotal: '0.00',
    supplierPaid: '40.00', customerSettleMinusPaid: null, receivedMinusPaid: '40.00', dualDiff: null,
    otherPayable: '0.00', projectPayable: '0.00', projectBalance: null, projectUnsettled: '0.00',
  })

  it('月度趋势按月累加发生额, 各月余额为月末余额 (跨项目结转), 合计余额取期末', () => {
    const rows = [novA, novB, decA, decB]
    const trend = reconcileTrendRows(rows)
    expect(trend.map((r) => r.month)).toEqual(['2026-11', '2026-12'])
    expect(trend[0]).toMatchObject({
      projectReceivable: '160.00', supplierPayable: '120.00', supplierPaid: '0.00', projectUnsettled: '120.00',
    })
    expect(trend[1]?.supplierPaid).toBe('120.00')
    expect(trend[1]?.projectUnsettled).toBe('0.00')
    expect(trend[1]?.projectReceivable).toBeNull()
    const total = reconcileTrendTotal(rows)
    expect(total).toMatchObject({
      projectReceivable: '160.00', supplierPaid: '120.00', supplierPayable: '120.00',
      // 余额取期末 0, 不是 11 月 120 + 12 月 0
      projectUnsettled: '0.00',
    })
  })

  it('项目明细合计: 发生额累加, 项目未付清结算金额取各项目期末值 (不逐月相加)', () => {
    const rows = [novA, novB, decA, decB]
    const total = reconcileProjectTotal(rows)
    expect(total.supplierPaid).toBe('120.00')
    expect(total.supplierPayable).toBe('120.00')
    expect(total.projectUnsettled).toBe('0.00')
    // 只有 11 月发生且未付清的项目, 期末余额原样保留
    const onlyNov = reconcileProjectTotal([novA, novB])
    expect(onlyNov.projectUnsettled).toBe('120.00')
  })

  it('客户汇总: 跨月合计发生额, 客户期末余额按项目期末结转; 隐藏列不参与合计', () => {
    const rows = [novA, novB, decA, decB]
    const customers = reconcileCustomerRows(rows)
    // 客户标签按码点序稳定排序 (与导出一致)
    expect(customers.map((c) => c.customer)).toEqual(['C2', 'C1'])
    const c1 = customers.find((c) => c.customer === 'C1')
    expect(c1).toMatchObject({
      label: '客户全称', projectCount: 1, customerSettled: true,
      projectReceivable: '100.00', supplierPayable: '80.00', supplierPaid: '80.00', projectUnsettled: '0.00',
    })
    const c2 = customers.find((c) => c.customer === 'C2')
    expect(c2).toMatchObject({
      label: '客户乙', projectCount: 1, projectReceivable: '60.00', supplierPaid: '40.00', projectUnsettled: '0.00',
    })
    const total = reconcileCustomerTotal(rows)
    expect((total as ReconcileMoneyFields).projectReceivable).toBe('160.00')
    expect(total.projectUnsettled).toBe('0.00')

    // 权限隐藏 (PM): 客户侧金额整键不发, 汇总不重算隐藏列, 客户名仅用简称
    const hiddenRows = rows.map((r) => row({
      ...(r as unknown as Record<string, unknown>),
      customerName: '',
      projectReceivable: null, ourInvoiced: null, customerReceived: null,
      customerSettleMinusPaid: null, receivedMinusPaid: null, dualDiff: null, projectBalance: null,
    }))
    const hiddenCustomers = reconcileCustomerRows(hiddenRows)
    const hiddenC1 = hiddenCustomers.find((c) => c.customer === 'C1')
    expect(hiddenC1?.label).toBe('客户简称')
    expect(hiddenC1?.projectReceivable).toBeNull()
    expect(hiddenC1?.supplierPayable).toBe('80.00')
    expect(reconcileProjectTotal(hiddenRows).projectReceivable).toBeNull()
    expect(reconcileProjectTotal(hiddenRows).supplierPaid).toBe('120.00')
  })

  it('列元数据与看板/导出口径一致: 13 项指标含期末余额列', () => {
    expect(RECONCILE_MONEY_COLS.map((c) => c.key)).toContain('projectReceivable')
    expect(RECONCILE_MONEY_COLS.map((c) => c.key)).toContain('supplierPaid')
    expect(RECONCILE_MONEY_COLS.map((c) => c.key)).toContain('projectUnsettled')
    expect(RECONCILE_MONEY_COLS.find((c) => c.key === 'projectUnsettled')).toMatchObject({ balance: true })
    expect(RECONCILE_MONEY_COLS.find((c) => c.key === 'projectBalance')).toMatchObject({ settledGated: true })
  })
})

describe('供应商汇总: 实际未付余额三组成只在供应商维度累计', () => {
  it('三项组成与余额合计: 未成单 + 已成单未打款 + 部分付款剩余 = 实际未付', () => {
    const rows = [
      sup({ actualUnpaidBalance: '140.00', unbilledSettled: '30.00', formedUnpaid: '50.00', partialRemaining: '60.00' }),
      sup({ sup: 'S-9102', supplierName: '供应商乙', settledTotal: '20.00', paidInPeriod: '0.00',
        billUnpaidBalance: '0.00', unbilledSettled: '20.00', formedUnpaid: '0.00', partialRemaining: '0.00',
        actualUnpaidBalance: '20.00' }),
    ] as unknown as ReconcileSupplierBalance[]
    const total = reconcileSupplierTotal(rows)
    expect(total).toMatchObject({
      actualUnpaidBalance: '160.00', unbilledSettled: '50.00', formedUnpaid: '50.00', partialRemaining: '60.00',
      settledTotal: '200.00', paidInPeriod: '40.00', billUnpaidBalance: '110.00',
    })
  })

  it('隐藏的供应商金额列为 null 不参与合计', () => {
    const rows = [sup({ actualUnpaidBalance: null, unbilledSettled: null })] as unknown as ReconcileSupplierBalance[]
    const total = reconcileSupplierTotal(rows)
    expect(total.actualUnpaidBalance).toBeNull()
    expect(total.formedUnpaid).toBe('50.00')
  })
})

describe('页面接线: 对账看板签/万元切换/导出点闸', () => {
  const read = (p: string): string => {
    const webRoot = join(process.cwd())
    return readFileSync(join(webRoot, p), 'utf8')
  }

  it('对账页含看板/项目明细签、万元切换与导出点闸 (PT.reconcile.export), 不复用内联字面量', () => {
    const src = read('src/views/reconcile/index.vue')
    expect(src).toContain('useFilterRail')
    expect(src).toContain('useTopbarActions')
    expect(src).toContain('对账看板')
    expect(src).toContain('项目明细')
    expect(src).toContain("auth.hasPoint(PT['reconcile.export'])")
    expect(src).toContain('SettleReconcileBoardPanel')
    expect(src).toMatch(/元|万元/)
  })

  it('看板组件呈现月度趋势/客户汇总/供应商汇总与免责说明', () => {
    const src = read('src/components/SettleReconcileBoardPanel.vue')
    for (const text of ['月度趋势', '客户汇总', '供应商汇总', '供应商实际未付余额', '未成单', '已成单未打款', '部分付款剩余', '不并入项目未结算']) {
      expect(src).toContain(text)
    }
  })

  it('权限点词表含 reconcile.export (与 server 写点对齐)', async () => {
    const { PT } = await import('@/permPoints')
    expect(PT['reconcile.export']).toBe('reconcile.export')
  })
})

describe('reconcile 数据层: 供应商汇总与同口径导出', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  const envelope = (data: unknown): unknown => ({
    ok: true, status: 200, json: async () => ({ code: 'OK', message: 'ok', data }),
  })

  it('供应商汇总: 带期间/项目/客户筛选串, 归一金额列, hiddenColumns 落位, rows=null 标无权', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'reconcileLedger')
    const calls: string[] = []
    let deniedNext = false
    vi.stubGlobal('fetch', vi.fn(async (input: unknown) => {
      const url = String(input)
      calls.push(url)
      if (deniedNext) return envelope({ rows: null, hiddenColumns: {} })
      return envelope({
        rows: [sup({ actualUnpaidBalance: '140.00', unbilledSettled: '30.00' }), sup({ sup: 'S-2', actualUnpaidBalance: undefined })],
        hiddenColumns: { settleSupplierBalances: ['actualUnpaidBalance'] },
      })
    }))
    const mod = await import('@/data/reconcile')
    expect(mod.RECONCILE_API_ON).toBe(true)
    await mod.loadReconcileSuppliers({
      ...mod.EMPTY_RECONCILE_FILTERS, from: '2026-11', to: '2026-12', project: ' PRJ-A ',
      customer: '客户甲', industry: '忽略', owner: '忽略',
    })
    expect(calls[0]).toContain('/api/settleSupplierBalances?')
    expect(calls[0]).toContain('from=2026-11')
    expect(calls[0]).toContain('to=2026-12')
    expect(calls[0]).toContain('project=PRJ-A')
    expect(calls[0]).toContain('customer=')
    expect(calls[0]).not.toContain('industry=')
    expect(mod.RECONCILE_SUPPLIERS).toHaveLength(2)
    expect(mod.RECONCILE_SUPPLIERS[0]).toMatchObject({
      sup: 'S-9101', actualUnpaidBalance: '140.00', unbilledSettled: '30.00', formedUnpaid: '50.00',
    })
    expect(mod.RECONCILE_SUPPLIERS[1]?.actualUnpaidBalance).toBeNull()
    expect(mod.RECONCILE_HIDDEN.suppliers).toEqual(['actualUnpaidBalance'])
    expect(mod.RECONCILE_SUPPLIERS_STATE.denied).toBe(false)

    // 无权角色: 服务端 rows=null → 清空列表并标无权 (不显示旧数据)
    deniedNext = true
    await mod.loadReconcileSuppliers({ ...mod.EMPTY_RECONCILE_FILTERS, month: '2026-12' })
    expect(mod.RECONCILE_SUPPLIERS).toHaveLength(0)
    expect(mod.RECONCILE_SUPPLIERS_STATE.denied).toBe(true)
  })

  it('供应商汇总失败挂 BOOT_ERRORS.reconcileSuppliers 不抛; 重试成功清错', async () => {
    const warnSpy = vi.spyOn(console, 'warn').mockImplementation(() => {})
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'reconcileLedger')
    let fail = true
    vi.stubGlobal('fetch', vi.fn(async () => fail
      ? ({ ok: true, status: 200, json: async () => ({ code: 'STL-0005', message: '表单校验失败', data: null }) })
      : envelope({ rows: [sup()], hiddenColumns: {} })))
    const mod = await import('@/data/reconcile')
    const { BOOT_ERRORS } = await import('@/data/helpers')
    await mod.loadReconcileSuppliers({ ...mod.EMPTY_RECONCILE_FILTERS, month: 'bad' })
    expect(BOOT_ERRORS.reconcileSuppliers).toContain('表单校验失败')
    expect(mod.RECONCILE_SUPPLIERS).toHaveLength(0)
    fail = false
    await mod.loadReconcileSuppliers({ ...mod.EMPTY_RECONCILE_FILTERS, month: '2026-11' })
    expect(BOOT_ERRORS.reconcileSuppliers).toBeUndefined()
    expect(mod.RECONCILE_SUPPLIERS).toHaveLength(1)
    warnSpy.mockRestore()
  })

  it('导出: POST /reconcile/export 携带当前筛选, 成功后按同名 xlsx 落盘', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'reconcileLedger')
    const { todayText } = await import('@/utils/format')
    let savedName = ''
    URL.createObjectURL = vi.fn((): string => 'blob:mock')
    URL.revokeObjectURL = vi.fn((): void => {})
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement): void {
      savedName = this.download
    })
    const fetchSpy = vi.fn(async (input: unknown, init?: RequestInit) => {
      void input
      void init
      return { ok: true, status: 200, blob: async () => new Blob(['PK']) }
    })
    vi.stubGlobal('fetch', fetchSpy)
    const mod = await import('@/data/reconcile')
    const name = await mod.exportReconcileXlsx({
      ...mod.EMPTY_RECONCILE_FILTERS, from: '2026-11', to: '2026-12', customer: '客户甲', project: 'PRJ-A',
    })
    expect(name).toBe(`对账看板_${todayText()}.xlsx`)
    expect(savedName).toBe(name)
    const [url, init] = fetchSpy.mock.calls[0] ?? []
    expect(String(url)).toContain('/api/reconcile/export')
    expect(init).toMatchObject({ method: 'POST', credentials: 'include' })
    expect(JSON.parse(String(init?.body))).toMatchObject({
      from: '2026-11', to: '2026-12', customer: '客户甲', project: 'PRJ-A',
    })
  })

  it('查询串辅助: 供应商筛选仅含期间/项目/客户; 行归一缺键兜底', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'reconcileLedger')
    const mod = await import('@/data/reconcile')
    expect(mod.supplierQueryString({ ...mod.EMPTY_RECONCILE_FILTERS, month: '2026-11', project: 'P', customer: 'C' }))
      .toBe('?month=2026-11&project=P&customer=C')
    expect(mod.supplierQueryString({})).toBe('')
    expect(mod.reconcileSupplierOf({ sup: 'S-1' })).toMatchObject({
      sup: 'S-1', supplierName: '', payer: '', actualUnpaidBalance: null, unbilledSettled: null,
    })
  })
})

