import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { buildHeaderRows, computeFooterTotals } from '../base-portal/src/components/gridModel'
import {
  buildYieldReportMatrixColumns,
  buildYieldReportMatrixRows,
  computeApprovalStatusBreakdown,
  filterYieldReportRecords,
  filterYieldReportRecordsByRole,
  resolveReportCellTone,
  type YieldReportRecord,
} from '../base-portal/src/views/reports/reportModel'
import {
  buildDailyPerfSeries,
  buildDailyYieldComparison,
  buildTopRankings,
  computeEmployeeHomeSummary,
  type TopRankEntry,
} from '../base-portal/src/views/home/employeeHomeModel'
import {
  buildDashboardDailyTrend,
  buildDashboardSummary,
  buildProjectPricingBreakdown,
  canViewBaseDashboard,
} from '../base-portal/src/views/dashboard/dashboardModel'

const SAMPLE_RECORDS: YieldReportRecord[] = [
  {
    id: 'r1',
    baseId: '10',
    userId: 'u1',
    userName: '张三',
    projectId: 'p1',
    projectCode: 'PRJ-01',
    projectName: '自动驾驶标注',
    pricingDetailId: 'd1',
    pricingDetailLabel: '2D框标注',
    unit: '框',
    taskId: 't1',
    taskTitle: '城区道路2D标注',
    ownerUserId: 'lead1',
    ownerName: '王负责',
    entryDate: '2026-12-01',
    hours: 8,
    yieldQty: 120,
    perfAmount: 60,
    approvalStatus: 'approved',
  },
  {
    id: 'r2',
    baseId: '10',
    userId: 'u1',
    userName: '张三',
    projectId: 'p1',
    projectCode: 'PRJ-01',
    projectName: '自动驾驶标注',
    pricingDetailId: 'd1',
    pricingDetailLabel: '2D框标注',
    unit: '框',
    taskId: 't1',
    taskTitle: '城区道路2D标注',
    ownerUserId: 'lead1',
    ownerName: '王负责',
    entryDate: '2026-12-02',
    hours: 6,
    yieldQty: 100,
    perfAmount: 50,
    approvalStatus: 'pending',
  },
  {
    id: 'r3',
    baseId: '10',
    userId: 'u1',
    userName: '张三',
    projectId: 'p1',
    projectCode: 'PRJ-01',
    projectName: '自动驾驶标注',
    pricingDetailId: 'd1',
    pricingDetailLabel: '2D框标注',
    unit: '框',
    taskId: 't1',
    taskTitle: '城区道路2D标注',
    ownerUserId: 'lead1',
    ownerName: '王负责',
    entryDate: '2026-12-03',
    hours: 4,
    yieldQty: 40,
    perfAmount: 20,
    approvalStatus: 'rejected',
  },
  {
    id: 'r4',
    baseId: '10',
    userId: 'u2',
    userName: '李四',
    projectId: 'p1',
    projectCode: 'PRJ-01',
    projectName: '自动驾驶标注',
    pricingDetailId: 'd1',
    pricingDetailLabel: '2D框标注',
    unit: '框',
    taskId: 't1',
    taskTitle: '城区道路2D标注',
    ownerUserId: 'lead1',
    ownerName: '王负责',
    entryDate: '2026-12-01',
    hours: 8,
    yieldQty: 200,
    perfAmount: 100,
    approvalStatus: 'approved',
  },
  {
    id: 'r5',
    baseId: '10',
    userId: 'u3',
    userName: '赵五',
    projectId: 'p2',
    projectCode: 'PRJ-02',
    projectName: '语音转写质检',
    pricingDetailId: 'd2',
    pricingDetailLabel: '中文转写',
    unit: '句',
    taskId: 't2',
    taskTitle: '客服语音转写',
    ownerUserId: 'lead2',
    ownerName: '周负责',
    entryDate: '2026-12-01',
    hours: 7.5,
    yieldQty: 300,
    perfAmount: 90,
    approvalStatus: 'approved',
  },
]

describe('05-yield-ledger & yield-monthly 同构三级表头矩阵与审批口径', () => {
  it('三级表头结构为 一级项目 / 二级计价 / 三级日期，且纯底色无胶囊', () => {
    const { rows, dateGroups } = buildYieldReportMatrixRows(SAMPLE_RECORDS)
    expect(rows.length).toBe(3)
    expect(dateGroups.length).toBeGreaterThanOrEqual(2)

    const cols = buildYieldReportMatrixColumns(dateGroups, { showPerfAmount: true })
    const layout = buildHeaderRows(cols)
    expect(layout.depth).toBe(3)
    // 一级表头包含项目名称
    const lvl1Labels = layout.rows[0].map((c) => c.label)
    expect(lvl1Labels).toContain('自动驾驶标注')
    expect(lvl1Labels).toContain('语音转写质检')
    // 二级表头包含计价明细
    const lvl2Labels = layout.rows[1].map((c) => c.label)
    expect(lvl2Labels).toContain('2D框标注')
    expect(lvl2Labels).toContain('中文转写')
    // 三级表头包含日期
    const lvl3Labels = layout.rows[2].map((c) => c.label)
    expect(lvl3Labels.some((l) => l.includes('12-01'))).toBe(true)

    expect(resolveReportCellTone('approved')).toBe('ok')
    expect(resolveReportCellTone('pending')).toBe('warn')
    expect(resolveReportCellTone('rejected')).toBe('danger')
    expect(resolveReportCellTone(undefined)).toBe('none')
  })

  it('仅审批通过（approved）计入正式产量与绩效金额，待审/驳回分开统计', () => {
    const breakdown = computeApprovalStatusBreakdown(SAMPLE_RECORDS)
    expect(breakdown.approved.count).toBe(3)
    expect(breakdown.approved.yieldQty).toBe(620) // 120 + 200 + 300
    expect(breakdown.approved.perfAmount).toBe(250) // 60 + 100 + 90
    expect(breakdown.approved.hours).toBe(23.5)

    expect(breakdown.pending.count).toBe(1)
    expect(breakdown.pending.yieldQty).toBe(100)
    expect(breakdown.pending.perfAmount).toBe(50)

    expect(breakdown.rejected.count).toBe(1)
    expect(breakdown.rejected.yieldQty).toBe(40)
    expect(breakdown.rejected.perfAmount).toBe(20)

    // 矩阵行汇总与底部合计行也只累加 approved
    const { rows, dateGroups } = buildYieldReportMatrixRows(SAMPLE_RECORDS)
    const zhang = rows.find((r) => r.userId === 'u1')
    expect(zhang?.approvedYield).toBe(120)
    expect(zhang?.approvedPerfAmount).toBe(60)
    expect(zhang?.pendingCount).toBe(1)
    expect(zhang?.rejectedCount).toBe(1)

    const cols = buildYieldReportMatrixColumns(dateGroups, { showPerfAmount: true })
    const layout = buildHeaderRows(cols)
    const footer = computeFooterTotals(layout.leafColumns, rows)
    const yieldFooter = footer.find((f) => f.key === 'approvedYield')
    const perfFooter = footer.find((f) => f.key === 'approvedPerfAmount')
    expect(yieldFooter?.text).toBe('620')
    expect(perfFooter?.text).toBe('250')
  })

  it('按三类角色隔离数据域（employee 仅本人，task_leader 仅名下，manager/hq 全部）', () => {
    const empRows = filterYieldReportRecordsByRole(SAMPLE_RECORDS, 'employee', 'u1')
    expect(empRows.every((r) => r.userId === 'u1')).toBe(true)
    expect(empRows.length).toBe(3)

    const leadRows = filterYieldReportRecordsByRole(SAMPLE_RECORDS, 'task_leader', 'lead1')
    expect(leadRows.every((r) => r.ownerUserId === 'lead1')).toBe(true)
    expect(leadRows.length).toBe(4)

    const mgrRows = filterYieldReportRecordsByRole(SAMPLE_RECORDS, 'base_manager', 'mgr1')
    expect(mgrRows.length).toBe(5)

    const hqRows = filterYieldReportRecordsByRole(SAMPLE_RECORDS, 'hq_multi', 'hq1')
    expect(hqRows.length).toBe(5)
  })

  it('筛选器支持按项目、日期区间、审批状态和关键词筛选', () => {
    const filtered = filterYieldReportRecords(SAMPLE_RECORDS, {
      projectId: 'p1',
      startDate: '2026-12-01',
      endDate: '2026-12-02',
      status: 'approved',
      keyword: '李四',
    })
    expect(filtered.length).toBe(1)
    expect(filtered[0].id).toBe('r4')
  })
})

describe('05-employee-home 员工主页模型与隐私屏蔽', () => {
  it('汇总卡与逐日绩效折线仅计入本人审批通过记录', () => {
    const summary = computeEmployeeHomeSummary(SAMPLE_RECORDS, 'u1')
    expect(summary.approvedPerfAmount).toBe(60)
    expect(summary.approvedYield).toBe(120)
    expect(summary.approvedHours).toBe(8)
    expect(summary.pendingCount).toBe(1)
    expect(summary.pendingYield).toBe(100)
    expect(summary.rejectedCount).toBe(1)

    const series = buildDailyPerfSeries(SAMPLE_RECORDS, 'u1', ['2026-12-01', '2026-12-02', '2026-12-03'])
    expect(series).toEqual([
      { date: '2026-12-01', perfAmount: 60 },
      { date: '2026-12-02', perfAmount: 0 },
      { date: '2026-12-03', perfAmount: 0 },
    ])
  })

  it('同项目×同计价每日产量柱图输出个人日均与同计价日均双虚线', () => {
    const extra: YieldReportRecord[] = [
      ...SAMPLE_RECORDS,
      {
        ...SAMPLE_RECORDS[0],
        id: 'r6',
        entryDate: '2026-12-02',
        yieldQty: 80,
        perfAmount: 40,
        approvalStatus: 'approved',
      },
    ]
    const comp = buildDailyYieldComparison(extra, 'u1', 'p1', 'd1')
    expect(comp.personalDailyAvg).toBe(100) // (120 + 80) / 2
    expect(comp.groupDailyAvg).toBe(133.33) // (120+200+80)/3 person-day average
    // Verify day points contain personalYield and groupAvgYield
    expect(comp.points.find((p) => p.date === '2026-12-01')?.personalYield).toBe(120)
    expect(comp.points.find((p) => p.date === '2026-12-02')?.personalYield).toBe(80)
  })

  it('Top 3/5/10 排行严格仅暴露产量，绝不含他人绩效金额与基本工资', () => {
    const entries: TopRankEntry[] = buildTopRankings(SAMPLE_RECORDS, 'p1', 'd1', 3)
    expect(entries.length).toBe(2)
    expect(entries[0].userName).toBe('李四')
    expect(entries[0].approvedYield).toBe(200)
    expect(entries[1].userName).toBe('张三')
    expect(entries[1].approvedYield).toBe(120)

    for (const item of entries) {
      expect('perfAmount' in item).toBe(false)
      expect('baseSalary' in item).toBe(false)
      expect('netSalary' in item).toBe(false)
      expect('salary' in item).toBe(false)
    }

    expect(buildTopRankings(SAMPLE_RECORDS, 'p1', 'd1', 5).length).toBeLessThanOrEqual(5)
    expect(buildTopRankings(SAMPLE_RECORDS, 'p1', 'd1', 10).length).toBeLessThanOrEqual(10)
  })
})

describe('05-base-dashboard 基地看板权限与不含工资边界', () => {
  it('基地看板不对普通员工开放，仅任务负责人及以上可见', () => {
    expect(canViewBaseDashboard('employee')).toBe(false)
    expect(canViewBaseDashboard('task_leader')).toBe(true)
    expect(canViewBaseDashboard('base_manager')).toBe(true)
    expect(canViewBaseDashboard('hq_multi')).toBe(true)
  })

  it('看板汇总与分解表不含基本工资与实发工资，任务负责人仅统计名下', () => {
    const leadRecords = filterYieldReportRecordsByRole(SAMPLE_RECORDS, 'task_leader', 'lead1')
    const summary = buildDashboardSummary(leadRecords)
    expect(summary.approvedYield).toBe(320)
    expect(summary.approvedPerfAmount).toBe(160)
    expect(summary.pendingCount).toBe(1)
    expect(summary.rejectedCount).toBe(1)
    expect(summary.activeUsers).toBe(2)
    expect('baseSalary' in summary).toBe(false)
    expect('netSalary' in summary).toBe(false)
    expect('totalSalary' in summary).toBe(false)

    const breakdown = buildProjectPricingBreakdown(SAMPLE_RECORDS)
    expect(breakdown.length).toBe(2)
    const p1Row = breakdown.find((r) => r.projectId === 'p1')
    expect(p1Row?.approvedYield).toBe(320)
    expect(p1Row?.approvedPerfAmount).toBe(160)
    expect('baseSalary' in (p1Row ?? {})).toBe(false)
    expect('netSalary' in (p1Row ?? {})).toBe(false)

    const trend = buildDashboardDailyTrend(SAMPLE_RECORDS)
    expect(trend.length).toBe(1)
    expect(trend[0]).toEqual({ date: '2026-12-01', approvedYield: 620, approvedPerfAmount: 250 })
  })
})

describe('05-reportApi 接口契约', () => {
  const originalFetch = globalThis.fetch

  beforeEach(() => {
    vi.restoreAllMocks()
  })

  afterEach(() => {
    globalThis.fetch = originalFetch
  })

  it('无 baseId 时 fail-closed 拒绝发请求', async () => {
    const { fetchPerfLedger } = await import('../base-portal/src/views/reports/reportApi')
    await expect(fetchPerfLedger({ baseId: '' })).rejects.toThrow('请先选择基地')
  })
})
