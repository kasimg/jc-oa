// @vitest-environment jsdom
// 经营看板数据层/联动筛选/下钻辅助/个人视图/导出/接线测试 (operating-accounts ticket 09).
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp } from 'vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  EMPTY_OPERATING_FILTERS, defaultOperatingFilters, normalizeOperatingFilters,
  operatingAnalysisRowOf, operatingExportBody, operatingFiltersFromQuery, operatingFiltersToQuery,
  operatingProjectRowOf, operatingQueryString, operatingSummaryOf,
} from '@/data/operating'
import {
  KPI_GROUPS, analysisMetricValue, defaultMetricForTab, metricLabel, operatingDelta, operatingMoney,
  overviewMetricValue, rankingRows, summaryFieldValue, tabOf, trendSeries,
} from '@/biz/operating'
import { flattenMenuGroups } from '@/menus'
import { router } from '@/router'
import { PT } from '@/permPoints'
import App from '@/App.vue'
import { flushPromises } from './helpers/flushPromises'

const summaryWire = (over: Record<string, unknown> = {}): Record<string, unknown> => ({
  periodType: 'month', from: '2026-11', to: '2026-11', months: ['2026-11'], fullPeriod: false,
  asOf: '2026-12-25', projectCount: 2, forecastScope: 'full_period', forecastLabel: '项目全期',
  forecast: {
    scope: 'full_period', label: '项目全期', revenueLatestKnown: true,
    revenueLatestAmount: '38000.00', expectedBalanceAmount: '22400.00',
    accountingState: 'running', accountingStateText: '执行中',
  },
  period: {
    customerSettled: true, projectReceivable: '3000.00', supplierPayable: '600.00',
    projectBalance: '2400.00', supplierPaid: '0.00',
  },
  supplierPaidCash: '30.00', supplierActualUnpaid: '70.00',
  pendingExpenseAmount: '0.00', publicExpenseAmount: '2000.00',
  abnormalLossCount: 0, abnormalCostOverCount: 1, abnormalOverdueCount: 0,
  abnormalSettlementMissingCount: 0, pendingCollectionCount: 1, overdueAmount: '0.00',
  ...over,
})

const projectWire = (over: Record<string, unknown> = {}): Record<string, unknown> => ({
  proj: 'PRJ-A', projectName: '项目A', customer: '91880001', customerShort: '客户甲',
  industry: '数据标注', owner: '商务甲', owners: ['商务甲'], pm: 'PM甲', metadataSource: 'SNAPSHOT',
  needsVerify: false, pendingVerify: [], businessMonths: ['2026-10', '2026-11'],
  forecastScope: 'full_period', forecastLabel: '项目全期',
  forecast: { revenueLatestAmount: '38000.00', expectedBalanceAmount: '22400.00', accountingState: 'running', accountingStateText: '执行中' },
  period: { projectReceivable: '3000.00', supplierPayable: '600.00', projectBalance: '2400.00' },
  overdueCount: 0, overdueDays: 0, pendingCollectionCount: 1, overdueAmount: '0.00',
  abnormalCategories: ['cost_over'], ...over,
})

const analysisWire = (over: Record<string, unknown> = {}): Record<string, unknown> => ({
  view: 'projectPnl', dimension: 'project', dimKey: 'PRJ-A', dimLabel: '项目A', rank: 1,
  proj: 'PRJ-A', projectName: '项目A', customer: '91880001', customerShort: '客户甲',
  industry: '数据标注', owner: '商务甲', owners: ['商务甲'], pendingVerify: [],
  needsVerify: false, metadataSource: 'SNAPSHOT', month: '', periodType: 'month',
  from: '2026-11', to: '2026-11', fullPeriod: false, forecastScope: 'full_period',
  abnormalCategory: '', abnormalCategoryText: '',
  current: { projectReceivable: '1000.00', projectBalance: '600.00', supplierPayable: '400.00', supplierPaid: '0.00' },
  previousPeriod: { projectReceivable: '500.00', projectBalance: '300.00' },
  yearAgo: { projectReceivable: '300.00' },
  ...over,
})

describe('operating 数据层 (mock 轨零网络)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('统一查询串: 期间类型/月或自定义/筛选参数同源, 空值不落键', () => {
    expect(operatingQueryString(defaultOperatingFilters())).toMatch(/^\?periodType=month&month=\d{4}-\d{2}$/)
    expect(operatingQueryString({
      ...EMPTY_OPERATING_FILTERS, periodType: 'month', month: ' 2026-11 ', customer: '91880001',
      owner: ' 商务甲 ', accountingState: 'running',
    })).toBe('?periodType=month&month=2026-11&customer=91880001&owner=%E5%95%86%E5%8A%A1%E7%94%B2&accountingState=running')
    expect(operatingQueryString({ ...EMPTY_OPERATING_FILTERS, periodType: 'custom', from: '2026-10', to: '2026-11' }))
      .toBe('?periodType=custom&from=2026-10&to=2026-11')
    expect(operatingQueryString({ ...EMPTY_OPERATING_FILTERS, periodType: 'project', month: '2026-11', project: 'PRJ-A' }))
      .toBe('?periodType=project&project=PRJ-A')
  })

  it('筛选归一/路由 query 往返保真; 保存视图仅留已知键', () => {
    const filters = operatingFiltersFromQuery({
      periodType: 'quarter', month: '2026-11', project: 'PRJ-A', customer: '91880001',
      supplier: 'S-1', industry: '数据标注', owner: '商务甲', accountingState: 'completed',
    })
    expect(filters).toMatchObject({ periodType: 'quarter', month: '2026-11', accountingState: 'completed' })
    expect(operatingFiltersFromQuery(operatingFiltersToQuery(filters))).toEqual(filters)
    expect(operatingFiltersFromQuery({ periodType: 'bad' }).periodType).toBe('month')
    expect(normalizeOperatingFilters({ periodType: 'custom', from: '2026-10', to: '2026-11' }))
      .toMatchObject({ periodType: 'custom', from: '2026-10', to: '2026-11' })
  })

  it('导出请求体与筛选/视角/指标完全一致', () => {
    const body = operatingExportBody({
      periodType: 'month', month: '2026-11', customer: '91880001', owner: '商务甲',
      accountingState: 'running',
    }, 'customerContribution', 'customer', 'projectReceivable')
    expect(body).toEqual({
      periodType: 'month', month: '2026-11', customer: '91880001', owner: '商务甲',
      accountingState: 'running',
      view: 'customerContribution', dimension: 'customer', sort: 'projectReceivable',
    })
  })

  it('汇总/项目行/分析行归一保留空值语义 (隐藏字段为空串不补零)', () => {
    const summary = operatingSummaryOf(summaryWire({
      forecast: { revenueLatestAmount: undefined, accountingState: 'running', accountingStateText: '执行中' },
      period: { projectReceivable: null, supplierPayable: '600.00' },
    }))
    expect(summary.forecast.revenueLatestAmount).toBe('')
    expect(summary.period.projectReceivable).toBe('')
    expect(summary.period.supplierPayable).toBe('600.00')
    expect(summary.projectCount).toBe(2)

    const row = operatingProjectRowOf(projectWire({ tags: 'bad', abnormalCategories: ['cost_over', 'loss'] }))
    expect(row.tags).toEqual([])
    expect(row.abnormalCategories).toEqual(['cost_over', 'loss'])
    expect(row.forecast.expectedBalanceAmount).toBe('22400.00')

    const ana = operatingAnalysisRowOf(analysisWire({ previousPeriod: null }))
    expect(ana.previousPeriod).toBeNull()
    expect(ana.current.projectReceivable).toBe('1000.00')
    expect(ana.yearAgo?.projectReceivable).toBe('300.00')
  })
})

describe('operating 展示口径纯规则', () => {
  it('卡片取数/金额展示/隐藏指标回退', () => {
    const s = operatingSummaryOf(summaryWire())
    expect(summaryFieldValue(s, 'revenueLatestAmount')).toBe('38000.00')
    expect(summaryFieldValue(s, 'projectReceivable')).toBe('3000.00')
    expect(summaryFieldValue(s, 'supplierPaidCash')).toBe('30.00')
    expect(summaryFieldValue(null, 'projectReceivable')).toBe('')
    expect(operatingMoney('')).toBe('—')
    expect(operatingMoney('1000.00')).toBe('1,000.00')
    expect(KPI_GROUPS.map((g) => g.title)).toEqual([
      '预计结果（项目全期）', '已确认收支', '实际收付', '待收待付（期末）',
    ])
    expect(defaultMetricForTab('projectPnl', ['projectBalance'])).not.toBe('projectBalance')
    expect(metricLabel('projectReceivable')).toBe('项目应收')
    expect(tabOf('customerContribution').dimension).toBe('customer')
    expect(tabOf('missing').key).toBe('overview')
  })

  it('环比/同比差额、趋势序列与排名', () => {
    expect(operatingDelta('120.00', '100.00')).toEqual({ diff: '20.00', rate: '20.00%' })
    expect(operatingDelta('', '100.00')).toEqual({ diff: '—', rate: '—' })
    const rows = [
      operatingAnalysisRowOf(analysisWire({ month: '2026-11', dimKey: 'A', rank: 2, current: { projectReceivable: '1000.00' } })),
      operatingAnalysisRowOf(analysisWire({ month: '2026-10', dimKey: 'A', rank: 1, current: { projectReceivable: '500.00' } })),
      operatingAnalysisRowOf(analysisWire({ month: '2026-11', dimKey: 'B', rank: 1, current: { projectReceivable: '2000.00' } })),
    ]
    expect(trendSeries(rows, 'projectReceivable')).toEqual([
      { month: '2026-10', value: 500, raw: '500.00' },
      { month: '2026-11', value: 3000, raw: '3000.00' },
    ])
    expect(rankingRows(rows, 'projectReceivable').map((r) => r.dimKey)).toEqual(['B', 'A', 'A'])
    expect(analysisMetricValue(rows[0]!, 'projectReceivable')).toBe('1000.00')
    const proj = operatingProjectRowOf(projectWire())
    expect(overviewMetricValue(proj, 'projectReceivable')).toBe('3000.00')
  })
})

describe('operating 数据层 API 轨', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  const envelope = (data: unknown): unknown => ({
    ok: true, status: 200, json: async () => ({ code: 'OK', message: 'ok', data }),
  })

  it('汇总/总览/趋势/分析共用同一筛选串; 视图列表/保存/删除走服务端端点', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'operating')
    const calls: { url: string; init?: RequestInit }[] = []
    const bodies: string[] = []
    vi.stubGlobal('fetch', vi.fn(async (input: unknown, init?: RequestInit) => {
      const url = String(input)
      calls.push({ url, init })
      if (init?.body) bodies.push(String(init.body))
      if (url.includes('/api/operatingSummary')) {
        return envelope({ rows: summaryWire(), hiddenColumns: { operatingOverview: ['projectBalance'] } })
      }
      if (url.includes('/api/operatingOverview')) {
        return envelope({ rows: [projectWire()], hiddenColumns: { operatingOverview: ['projectBalance'] } })
      }
      if (url.includes('/api/operatingAnalysis')) {
        return envelope({ rows: [analysisWire()], hiddenColumns: { operatingAnalysis: ['projectBalance'] } })
      }
      if (url.endsWith('/api/operatingSavedViews')) {
        return envelope({ rows: [{ id: '7', name: '视图甲', filters: { periodType: 'month', month: '2026-11', owner: '商务甲' } }], hiddenColumns: {} })
      }
      if (url.endsWith('/api/operatingView/save')) {
        return envelope({ id: '7', name: '视图甲', filters: {}, updatedAt: '' })
      }
      if (url.endsWith('/api/operatingView/delete')) return envelope(null)
      return envelope({ rows: [] })
    }))
    const mod = await import('@/data/operating')
    expect(mod.OPERATING_API_ON).toBe(true)
    const filters = { periodType: 'month' as const, month: '2026-11', customer: '91880001', owner: '商务甲', accountingState: 'running' }
    await mod.loadOperatingSummary(filters)
    await mod.loadOperatingOverview(filters)
    await mod.loadOperatingTrend(filters, 'project', 'projectBalance')
    await mod.loadOperatingAnalysis(filters, 'projectPnl', 'project', 'projectBalance')
    const four = calls.slice(0, 4).map((c) => c.url)
    for (const url of four) {
      expect(url).toContain('periodType=month')
      expect(url).toContain('month=2026-11')
      expect(url).toContain('customer=91880001')
      expect(url).toContain('owner=')
      expect(url).toContain('accountingState=running')
    }
    expect(calls[2]?.url).toContain('view=trend')
    expect(calls[3]?.url).toContain('view=projectPnl&dimension=project&sort=projectBalance')
    expect(mod.OPERATING_HIDDEN.overview).toEqual(['projectBalance'])
    expect(mod.OPERATING_HIDDEN.analysis).toEqual(['projectBalance'])
    expect(mod.OPERATING_ROWS).toHaveLength(1)
    expect(mod.OPERATING_SUMMARY.value?.period.projectReceivable).toBe('3000.00')

    await mod.loadOperatingViews()
    expect(mod.OPERATING_VIEWS[0]).toMatchObject({ id: '7', name: '视图甲' })
    expect(mod.OPERATING_VIEWS[0]?.filters.owner).toBe('商务甲')
    await mod.saveOperatingView('新视图', filters)
    expect(calls.some((c) => c.url.endsWith('/api/operatingView/save'))).toBe(true)
    expect(JSON.parse(bodies[0] || '{}')).toMatchObject({
      name: '新视图', filters: { periodType: 'month', month: '2026-11', customer: '91880001', owner: '商务甲', accountingState: 'running' },
    })
    await mod.deleteOperatingView('7')
    expect(calls.some((c) => c.url.endsWith('/api/operatingView/delete'))).toBe(true)
    expect(bodies[bodies.length - 1]).toBe(JSON.stringify({ id: '7' }))
  })
})

describe('operating 菜单/路由/点位接线与页面挂载', () => {
  it('菜单/路由/权限点/导出点接线', () => {
    expect(flattenMenuGroups().find((x) => x.item.name === 'operating')?.item.title).toBe('经营总览')
    expect(router.getRoutes().some((r) => r.name === 'operating')).toBe(true)
    expect(PT['operating.view']).toBe('operating.view')
    expect(PT['operating.export']).toBe('operating.export')
  })

  it('经营总览页挂载渲染筛选条与四段指标卡 (mock 轨无网络)', async () => {
    localStorage.setItem('oa-copy.session', JSON.stringify({ user: 'admin', name: '管理员', role: '管理员' }))
    const app = createApp(App)
    app.use(createPinia())
    app.use(router)
    const el = document.createElement('div')
    document.body.appendChild(el)
    await router.push('/operating')
    await router.isReady()
    app.mount(el)
    await flushPromises()
    const html = el.innerHTML
    app.unmount()
    el.remove()
    expect(html).toContain('经营总览')
    expect(html).toContain('预计结果（项目全期）')
    expect(html).toContain('operating-filters')
    expect(html).toContain('trend-chart')
    expect(html).toContain('ranking-chart')
  })
})
