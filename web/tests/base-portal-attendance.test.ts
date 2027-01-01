import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import {
  ATTENDANCE_STATUS_META,
  buildPunchDetailColumns,
  buildUnifiedEntryModalState,
  computeMonthlyKpi,
  computeTaskLegendAndSeries,
  computeWeeklySummaries,
  formatPunchTimestamp,
  getMonthCalendarCells,
  isValidMonthStr,
  sumEntryHours,
  validateUnifiedEntry,
  type AttendanceDayRecord,
  type AttendanceTaskSegment,
} from '../base-portal/src/views/attendance/attendanceBoardModel'
import type { BasePortalTaskRow } from '../base-portal/src/views/tasks/tasksModel'

function makeTask(overrides: Partial<BasePortalTaskRow> = {}): BasePortalTaskRow {
  return {
    id: 't1',
    baseId: 'b1',
    zone: 2,
    projectId: 'p1',
    projectCode: 'PRJ-01',
    projectName: '内容审核项目',
    projectStartDate: '2026-01-01',
    projectStatus: 'in_progress',
    pricingDetailId: 'pd1',
    pricingDetailLabel: '内容审核 / 条',
    unit: '条',
    title: '主线审核任务',
    ownerUserId: 'u-owner',
    ownerName: '王负责',
    perfRuleId: 'r1',
    perfRuleName: '标准计件',
    executorCount: 3,
    claimedByMe: true,
    claimDate: '2026-01-05',
    claimStatus: 'approved',
    inFlightPendingCount: 0,
    ...overrides,
  }
}

function makeSegment(overrides: Partial<AttendanceTaskSegment> = {}): AttendanceTaskSegment {
  return {
    taskId: 't1',
    taskTitle: '任务1',
    projectId: 'p1',
    projectName: '项目A',
    projectCode: 'PRJ-01',
    projectStatus: 'in_progress',
    unit: '条',
    hours: 4,
    yieldQty: 100,
    approvalStatus: 'pending',
    ...overrides,
  }
}

function makeDay(overrides: Partial<AttendanceDayRecord> = {}): AttendanceDayRecord {
  return {
    date: '2026-12-01',
    weekday: 2,
    status: 'normal',
    clockInAt: '2026-12-01T08:58:12',
    clockOutAt: '2026-12-01T18:02:45',
    approvalStatus: 'pending',
    rejectReason: '',
    totalHours: 8,
    segments: [makeSegment({ hours: 8 })],
    isRest: false,
    isToday: false,
    isFuture: false,
    ...overrides,
  }
}

describe('考勤看板纯逻辑模型（通用月份 / 6色日历 / 堆叠柱图 / 环形饼图 / 周汇总）', () => {
  it('通用月份选择器不限定时间范围，仅校验 YYYY-MM 合法格式', () => {
    expect(isValidMonthStr('2020-01')).toBe(true)
    expect(isValidMonthStr('2026-12')).toBe(true)
    expect(isValidMonthStr('2035-06')).toBe(true)
    expect(isValidMonthStr('2026-00')).toBe(false)
    expect(isValidMonthStr('2026-13')).toBe(false)
    expect(isValidMonthStr('2026/12')).toBe(false)
    expect(isValidMonthStr('')).toBe(false)
  })

  it('6 色月度大日历状态元信息完整且与 ADR-0031 一致', () => {
    const keys = Object.keys(ATTENDANCE_STATUS_META).sort()
    expect(keys).toEqual(['absent', 'late', 'leave', 'miss', 'normal', 'rest'])
    expect(ATTENDANCE_STATUS_META.normal.label).toBe('正常')
    expect(ATTENDANCE_STATUS_META.late.label).toContain('迟到')
    expect(ATTENDANCE_STATUS_META.miss.label).toBe('缺卡')
    expect(ATTENDANCE_STATUS_META.leave.label).toContain('请假')
    expect(ATTENDANCE_STATUS_META.absent.label).toBe('旷工')
    expect(ATTENDANCE_STATUS_META.rest.label).toBe('放休')
  })

  it('日历网格按周一至周日对齐并补齐前导/尾随空白格', () => {
    // 2026-12-01 是星期二，因此前导空白格为 1 个（周一）
    const days = [
      makeDay({ date: '2026-12-01', weekday: 2 }),
      makeDay({ date: '2026-12-02', weekday: 3 }),
    ]
    const cells = getMonthCalendarCells('2026-12', days)
    expect(cells.length % 7).toBe(0)
    expect(cells[0]?.isBlank).toBe(true)
    expect(cells[1]?.day?.date).toBe('2026-12-01')
    expect(cells[2]?.day?.date).toBe('2026-12-02')
  })

  it('月度 KPI 准确统计出勤、放休、异常、累计工时与审批状态', () => {
    const days: AttendanceDayRecord[] = [
      makeDay({ date: '2026-12-01', status: 'normal', totalHours: 8, approvalStatus: 'approved' }),
      makeDay({ date: '2026-12-02', status: 'late', totalHours: 7.5, approvalStatus: 'pending' }),
      makeDay({ date: '2026-12-03', status: 'miss', totalHours: 0, approvalStatus: 'rejected' }),
      makeDay({ date: '2026-12-05', status: 'rest', totalHours: 0, isRest: true, approvalStatus: 'draft' }),
    ]
    const kpi = computeMonthlyKpi(days)
    expect(kpi.attendedDays).toBe(2)
    expect(kpi.restDays).toBe(1)
    expect(kpi.lateDays).toBe(1)
    expect(kpi.missDays).toBe(1)
    expect(kpi.totalHours).toBe(15.5)
    expect(kpi.avgHours).toBe(7.8)
    expect(kpi.approvedCount).toBe(1)
    expect(kpi.pendingCount).toBe(1)
    expect(kpi.rejectedCount).toBe(1)
  })

  it('堆叠柱图 Top 5 折叠图例，环形饼图超 5 项合并为「其他任务（N 项）」', () => {
    const segments: AttendanceTaskSegment[] = [
      makeSegment({ taskId: 't1', taskTitle: '任务1', hours: 10 }),
      makeSegment({ taskId: 't2', taskTitle: '任务2', hours: 9 }),
      makeSegment({ taskId: 't3', taskTitle: '任务3', hours: 8 }),
      makeSegment({ taskId: 't4', taskTitle: '任务4', hours: 7 }),
      makeSegment({ taskId: 't5', taskTitle: '任务5', hours: 6 }),
      makeSegment({ taskId: 't6', taskTitle: '任务6', hours: 3 }),
      makeSegment({ taskId: 't7', taskTitle: '任务7', hours: 2 }),
    ]
    const result = computeTaskLegendAndSeries([makeDay({ segments, totalHours: 45 })])
    expect(result.allLegend).toHaveLength(7)
    expect(result.top5Legend).toHaveLength(5)
    expect(result.overflowLegend).toHaveLength(2)
    expect(result.donutSlices).toHaveLength(6)
    const otherSlice = result.donutSlices[5]!
    expect(otherSlice.isOther).toBe(true)
    expect(otherSlice.label).toBe('其他任务（2 项）')
    expect(otherSlice.totalHours).toBe(5)
    expect(otherSlice.mergedCount).toBe(2)
    expect(otherSlice.mergedDetail).toContain('任务6')
    expect(otherSlice.mergedDetail).toContain('任务7')
  })

  it('周汇总按自然周（周一~周日）正确归组', () => {
    const days: AttendanceDayRecord[] = [
      makeDay({ date: '2026-12-01', status: 'normal', totalHours: 8 }),
      makeDay({ date: '2026-12-02', status: 'late', totalHours: 7 }),
      makeDay({ date: '2026-12-06', status: 'rest', totalHours: 0, isRest: true }),
      makeDay({ date: '2026-12-07', status: 'normal', totalHours: 8 }),
    ]
    const weeks = computeWeeklySummaries(days)
    expect(weeks).toHaveLength(2)
    expect(weeks[0]?.totalHours).toBe(15)
    expect(weeks[0]?.attendedDays).toBe(2)
    expect(weeks[0]?.issueDays).toBe(1)
    expect(weeks[1]?.totalHours).toBe(8)
    expect(weeks[1]?.attendedDays).toBe(1)
  })

  it('打卡时间戳保留精确到秒格式', () => {
    expect(formatPunchTimestamp('2026-12-01T08:58:12')).toBe('2026-12-01 08:58:12')
    expect(formatPunchTimestamp('2026-12-01T08:58:12.456Z')).toBe('2026-12-01 08:58:12')
    expect(formatPunchTimestamp(null)).toBe('未打卡')
  })
})

describe('三合一统一录入弹窗纯逻辑（四入口锁约束 / 0.5h 步长自动求和 ≤24h / 审批与项目状态锁）', () => {
  const tasks: BasePortalTaskRow[] = [
    makeTask({ id: 't1', projectId: 'p1', projectName: '项目一', projectStatus: 'in_progress' }),
    makeTask({ id: 't2', projectId: 'p2', projectName: '项目二', projectStatus: 'paused' }),
    makeTask({ id: 't3', projectId: 'p3', projectName: '项目三', projectStatus: 'ended' }),
  ]

  it('顶栏「批量录入」入口：日期自由可选，默认全选全部已领取项目', () => {
    const state = buildUnifiedEntryModalState({
      source: 'batch',
      targetDate: '2026-12-10',
      tasks,
    })
    expect(state.dateLocked).toBe(false)
    expect(state.projectFilterLocked).toBe(false)
    expect(state.selectedProjectIds).toEqual(['p1', 'p2', 'p3'])
    expect(state.isReadOnly).toBe(false)
  })

  it('日历单元格 / 下班打卡 / 打卡明细三入口：置灰锁死日期与项目筛选范围', () => {
    for (const source of ['calendar', 'clock_out', 'detail'] as const) {
      const state = buildUnifiedEntryModalState({
        source,
        targetDate: '2026-12-10',
        projectIds: ['p1'],
        dayRecord: makeDay({ date: '2026-12-10', approvalStatus: 'pending' }),
        tasks,
      })
      expect(state.dateLocked).toBe(true)
      expect(state.projectFilterLocked).toBe(true)
      expect(state.selectedDate).toBe('2026-12-10')
      expect(state.selectedProjectIds).toEqual(['p1'])
    }
  })

  it('审批通过锁定只读，驳回后允许修改重提', () => {
    const approved = buildUnifiedEntryModalState({
      source: 'detail',
      targetDate: '2026-12-10',
      dayRecord: makeDay({ date: '2026-12-10', approvalStatus: 'approved' }),
      tasks,
    })
    expect(approved.isReadOnly).toBe(true)
    expect(approved.readOnlyReason).toContain('审批通过')

    const rejected = buildUnifiedEntryModalState({
      source: 'detail',
      targetDate: '2026-12-10',
      dayRecord: makeDay({ date: '2026-12-10', approvalStatus: 'rejected', rejectReason: '工时偏高' }),
      tasks,
    })
    expect(rejected.isReadOnly).toBe(false)
    expect(rejected.canResubmit).toBe(true)
  })

  it('工时 0.5h 步长自动求和禁手填，单日 ≤24h，可选填产量，暂停/结束项目禁新增', () => {
    expect(sumEntryHours([{ hours: 4.5 }, { hours: 3.5 }, { hours: 0.5 }])).toBe(8.5)

    // 合法：0.5h 步长且 <= 24h，产量可空
    const okRes = validateUnifiedEntry([
      {
        taskId: 't1',
        taskTitle: '任务1',
        projectId: 'p1',
        projectName: '项目一',
        projectStatus: 'in_progress',
        unit: '条',
        hours: 8.5,
        yieldQty: null,
        approvalStatus: 'draft',
        rejectReason: '',
      },
    ])
    expect(okRes.valid).toBe(true)
    expect(okRes.totalHours).toBe(8.5)

    // 非法：步长非 0.5h
    const badStep = validateUnifiedEntry([
      {
        taskId: 't1',
        taskTitle: '任务1',
        projectId: 'p1',
        projectName: '项目一',
        projectStatus: 'in_progress',
        unit: '条',
        hours: 1.3,
        yieldQty: null,
        approvalStatus: 'draft',
        rejectReason: '',
      },
    ])
    expect(badStep.valid).toBe(false)
    expect(badStep.lineErrors.t1).toContain('0.5')

    // 非法：单日总时长 > 24h
    const over24 = validateUnifiedEntry([
      {
        taskId: 't1',
        taskTitle: '任务1',
        projectId: 'p1',
        projectName: '项目一',
        projectStatus: 'in_progress',
        unit: '条',
        hours: 16,
        yieldQty: 100,
        approvalStatus: 'draft',
        rejectReason: '',
      },
      {
        taskId: 't4',
        taskTitle: '任务4',
        projectId: 'p1',
        projectName: '项目一',
        projectStatus: 'in_progress',
        unit: '条',
        hours: 8.5,
        yieldQty: 50,
        approvalStatus: 'draft',
        rejectReason: '',
      },
    ])
    expect(over24.valid).toBe(false)
    expect(over24.errors.join('')).toContain('24')

    // 非法：项目已暂停/结束，禁新增录入
    const pausedRes = validateUnifiedEntry([
      {
        taskId: 't2',
        taskTitle: '任务2',
        projectId: 'p2',
        projectName: '项目二',
        projectStatus: 'paused',
        unit: '条',
        hours: 2,
        yieldQty: 10,
        approvalStatus: 'draft',
        rejectReason: '',
      },
    ])
    expect(pausedRes.valid).toBe(false)
    expect(pausedRes.lineErrors.t2).toContain('暂停')
  })

  it('打卡明细公共网格列定义包含底部合计与纯底色状态映射', () => {
    const cols = buildPunchDetailColumns()
    const totalCol = cols.find((c) => c.key === 'date')
    const hoursCol = cols.find((c) => c.key === 'totalHours')
    const statusCol = cols.find((c) => c.key === 'status')
    expect(totalCol?.totalLabel).toBe('合计')
    expect(hoursCol?.sumTotal).toBe(true)
    expect(statusCol?.cellTone).toBeDefined()
  })
})

describe('考勤看板 API 契约', () => {
  const originalFetch = globalThis.fetch

  beforeEach(() => {
    globalThis.fetch = vi.fn()
  })

  afterEach(() => {
    globalThis.fetch = originalFetch
  })

  it('fetchAttendanceBoard 强制携带 baseId 与 ym 参数', async () => {
    const mockFetch = globalThis.fetch as ReturnType<typeof vi.fn>
    mockFetch.mockResolvedValue({
      ok: true,
      status: 200,
      headers: new Headers({ 'content-type': 'application/json' }),
      json: async () => ({ code: 'OK', message: 'ok', data: { rows: [] } }),
      text: async () => JSON.stringify({ code: 'OK', message: 'ok', data: { rows: [] } }),
    })
    const { fetchAttendanceBoard } = await import('../base-portal/src/views/attendance/attendanceBoardApi')
    const res = await fetchAttendanceBoard('base-1', '2026-12')
    expect(res.month).toBe('2026-12')
    expect(mockFetch).toHaveBeenCalledTimes(1)
    const calledUrl = String(mockFetch.mock.calls[0]?.[0] ?? '')
    expect(calledUrl).toContain('baseId=base-1')
    expect(calledUrl).toContain('ym=2026-12')
  })
})
