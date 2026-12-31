// @vitest-environment jsdom
// 请假表单时长与额度 (刀B 2026-11-06): 只读试算展示、未挂组/折算 0/起止倒置/额度超出禁提交、
// 年假两桶窗口与在途口径、事假不带隐藏时段、旧响应不盖新。createApp 直挂 (仓内无 @vue/test-utils)。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, h, reactive } from 'vue'
import type { App } from 'vue'
import ApprovalLeaveFields from '@/components/ApprovalLeaveFields.vue'
import { get } from '@/api/http'
import { ATT_LEAVE_TYPES, LEAVE_CODES, LEAVE_UNITS, type LeaveTypeRow } from '@/data/leave'

const getMock = vi.mocked(get)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

interface EstimateRow { hours: string, days: string, minutes: number, naturalDays: number, restDays: number, hasGroup: boolean }

const FULL_DAY: EstimateRow = { hours: '7.5', days: '1', minutes: 450, naturalDays: 1, restDays: 0, hasGroup: true }
const FRI_TO_MON: EstimateRow = { hours: '15', days: '2', minutes: 900, naturalDays: 4, restDays: 2, hasGroup: true }
const SATURDAY: EstimateRow = { hours: '0', days: '0', minutes: 0, naturalDays: 1, restDays: 1, hasGroup: true }
const NO_GROUP: EstimateRow = { hours: '0', days: '0', minutes: 0, naturalDays: 1, restDays: 1, hasGroup: false }

let estimateRow: EstimateRow = FULL_DAY
let balance: { rows: Record<string, unknown>[], inflight: Record<string, unknown>[] } = { rows: [], inflight: [] }
let app: App | null = null
let host: HTMLElement

function stubGet(): void {
  getMock.mockImplementation((path: string) => {
    if (path.startsWith('/attendance/self/leave-estimate')) return Promise.resolve(ok({ rows: estimateRow, hiddenColumns: {} }))
    if (path.startsWith('/attendance/self/leave-balance')) {
      return Promise.resolve(ok({ rows: { rows: balance.rows }, inflight: balance.inflight, hiddenColumns: {} }))
    }
    return Promise.resolve(ok({ rows: { rows: [] } }))
  })
}

function estimateCalls(): string[] {
  return getMock.mock.calls.map((c) => String(c[0])).filter((p) => p.includes('leave-estimate'))
}

function mountFields(init: { leaveType: number, startDate: string, endDate: string, startSlot?: number, endSlot?: number, startTime?: string, endTime?: string }): { state: { startSlot: number, endSlot: number, leaveHours: string, startTime: string, endTime: string, leaveType: number, startDate: string, endDate: string }, over: boolean[] } {
  const state = reactive({ startSlot: 0, endSlot: 0, leaveHours: '', startTime: '', endTime: '', ...init })
  const over: boolean[] = []
  app = createApp({
    render: () => h(ApprovalLeaveFields, {
      leaveType: state.leaveType,
      startSlot: state.startSlot,
      endSlot: state.endSlot,
      leaveHours: state.leaveHours,
      startDate: state.startDate,
      endDate: state.endDate,
      startTime: state.startTime,
      endTime: state.endTime,
      'onUpdate:leaveHours': (v: string) => { state.leaveHours = v },
      'onUpdate:over': (v: boolean) => over.push(v),
    }),
  })
  app.mount(host)
  return { state, over }
}

const settle = (): Promise<unknown> => vi.advanceTimersByTimeAsync(301)
const textOf = (test: string): string | null => host.querySelector(`[data-test="${test}"]`)?.textContent?.trim() ?? null

/** 假种字典行 (切片2: 按单位分档; 事假 = 小时档, 年假/调休 = 天档) */
const leaveTypeRow = (code: number, name: string, unit: number, minMinutes: number): LeaveTypeRow => ({
  code, name, hasSalary: false, hasBalance: false, unit, color: '', sortOrder: code,
  isDefault: false, enabled: true, minMinutes, ruleExt: '',
})

function primeLeaveTypes(): void {
  ATT_LEAVE_TYPES.splice(0, ATT_LEAVE_TYPES.length,
    leaveTypeRow(LEAVE_CODES.personal, '事假', LEAVE_UNITS.hour, 30),
    leaveTypeRow(LEAVE_CODES.annual, '年假', LEAVE_UNITS.day, 30),
    leaveTypeRow(LEAVE_CODES.compensatory, '调休假', LEAVE_UNITS.day, 30))
}

beforeEach(() => {
  vi.useFakeTimers()
  getMock.mockReset()
  stubGet()
  estimateRow = FULL_DAY
  balance = { rows: [], inflight: [] }
  primeLeaveTypes()
  host = document.createElement('div')
  document.body.appendChild(host)
})

afterEach(() => {
  app?.unmount()
  app = null
  host.remove()
  vi.useRealTimers()
})

describe('请假时长试算', () => {
  it('跨周末: 显示天数与排除的休息日, 可提交', async () => {
    estimateRow = FRI_TO_MON
    const { over } = mountFields({ leaveType: 0, startDate: '2026-08-07', endDate: '2026-08-10' })
    await settle()
    expect(textOf('leave-estimate')).toBe('2 天')
    expect(textOf('leave-rest-days')).toBe('含休息日 2 天，已排除')
    expect(over.at(-1)).toBe(false)
  })

  it('T8 天档半天: 上午→下午 = 1 天 (按排班日历)', async () => {
    balance = {
      rows: [{ leaveType: LEAVE_CODES.annual, statYear: 2026, remainingDays: '5', remainingMinutes: null }],
      inflight: [],
    }
    const { over } = mountFields({
      leaveType: LEAVE_CODES.annual, startDate: '2026-11-27', endDate: '2026-11-27',
      startSlot: 1, endSlot: 2,
    })
    await settle()
    expect(textOf('leave-estimate')).toBe('1 天')
    expect(over.at(-1)).toBe(false)
  })

  it('字段变化重算, 半天档带时段', async () => {
    const { state } = mountFields({ leaveType: 0, startDate: '2026-08-05', endDate: '2026-08-05' })
    await settle()
    state.startSlot = 2
    state.endSlot = 2
    await settle()
    expect(estimateCalls().at(-1)).toContain('startSlot=2&endSlot=2')
  })

  it('全休息日折 0: 明示并禁提交', async () => {
    estimateRow = SATURDAY
    const { over } = mountFields({ leaveType: LEAVE_CODES.annual, startDate: '2026-08-08', endDate: '2026-08-08' })
    await settle()
    expect(textOf('leave-zero')).toContain('请假时长为 0')
    expect(textOf('leave-estimate')).toBeNull()
    expect(over.at(-1)).toBe(true)
  })

  it('未挂考勤组: 单独说明原因并禁提交', async () => {
    estimateRow = NO_GROUP
    const { over } = mountFields({ leaveType: 0, startDate: '2026-08-05', endDate: '2026-08-05' })
    await settle()
    expect(textOf('leave-no-group')).toContain('还没有加入考勤组')
    expect(textOf('leave-zero')).toBeNull()
    expect(over.at(-1)).toBe(true)
  })

  it('结束早于开始: 不调试算, 明示并禁提交', async () => {
    const { over } = mountFields({ leaveType: 0, startDate: '2026-08-05', endDate: '2026-08-03' })
    await settle()
    expect(estimateCalls()).toHaveLength(0)
    expect(textOf('leave-range-inverted')).toContain('结束时间早于开始时间')
    expect(over.at(-1)).toBe(true)
  })

  it('同一天下午起上午止: 不调试算, 明示并禁提交', async () => {
    const { over } = mountFields({ leaveType: 0, startDate: '2026-08-05', endDate: '2026-08-05', startSlot: 2, endSlot: 1 })
    await settle()
    expect(estimateCalls()).toHaveLength(0)
    expect(textOf('leave-slot-inverted')).not.toBeNull()
    expect(over.at(-1)).toBe(true)
  })

  it('事假: 不显示预计天数, 不带隐藏时段; 休息日照样拦', async () => {
    estimateRow = SATURDAY
    const { over } = mountFields({
      leaveType: LEAVE_CODES.personal, startDate: '2026-08-08', endDate: '2026-08-08',
      startSlot: 2, endSlot: 1, startTime: '09:00', endTime: '17:00',
    })
    await settle()
    expect(estimateCalls().at(-1)).not.toContain('Slot')
    expect(textOf('leave-estimate')).toBeNull()
    expect(textOf('leave-zero')).not.toBeNull()
    expect(over.at(-1)).toBe(true)
  })

  it('旧响应不盖新: 先发的慢请求晚回来也不生效', async () => {
    let releaseSlow: (v: unknown) => void = () => {}
    const slow = new Promise((resolve) => { releaseSlow = resolve })
    getMock.mockImplementationOnce(() => slow as never)
    const { state } = mountFields({ leaveType: 0, startDate: '2026-08-08', endDate: '2026-08-08' })
    await settle()
    estimateRow = FULL_DAY
    state.startDate = '2026-08-05'
    state.endDate = '2026-08-05'
    await settle()
    expect(textOf('leave-estimate')).toBe('1 天')
    releaseSlow(ok({ rows: SATURDAY, hiddenColumns: {} }))
    await settle()
    expect(textOf('leave-estimate')).toBe('1 天')
    expect(textOf('leave-zero')).toBeNull()
  })

  it('试算失败只留空, 不拦提交', async () => {
    getMock.mockImplementation(() => Promise.reject(new Error('网络错误')))
    const { over } = mountFields({ leaveType: 0, startDate: '2026-08-05', endDate: '2026-08-05' })
    await settle()
    expect(textOf('leave-estimate')).toBeNull()
    expect(over.at(-1)).toBe(false)
  })

  it('组件卸载解除父层禁提交', async () => {
    estimateRow = SATURDAY
    const { over } = mountFields({ leaveType: 0, startDate: '2026-08-08', endDate: '2026-08-08' })
    await settle()
    expect(over.at(-1)).toBe(true)
    app?.unmount()
    app = null
    expect(over.at(-1)).toBe(false)
  })
})

describe('小时档时刻自动时长 (精算刀 2026-12-07: 窗口工时, 与服务端 APR-1139 自算同口径)', () => {
  it.each([
    // 同日 09:00~17:00 跨午休 1.5h → 窗口工时 6.5h (直减 8h 不再消费)
    ['2026-11-20', '09:00', '2026-11-20', '17:00', '6.5', '6.5 小时', 390, 1, 0],
    // 周五 09:00 → 周六 12:00: 周六休息日整天跳 → 首日整班 7.5h
    ['2026-11-20', '09:00', '2026-11-21', '12:00', '7.5', '7.5 小时', 450, 2, 1],
    // 周五 14:00 → 周一 10:00: 周五 4h + 周一 1h = 5h (周末休息日跳)
    ['2026-11-20', '14:00', '2026-11-23', '10:00', '5', '5.0 小时', 300, 4, 2],
  ])('%s %s ~ %s %s → leaveHours %s / 展示 %s', async (sd, st, ed, et, hours, shown, minutes, naturalDays, restDays) => {
    estimateRow = { hours, days: '1', minutes, naturalDays, restDays, hasGroup: true }
    const { state, over } = mountFields({
      leaveType: LEAVE_CODES.personal, startDate: sd, endDate: ed, startTime: st, endTime: et,
    })
    await settle()
    // 窗口工时精算写回 leaveHours model (父层 buildLeaveExt 消费), 展示同源 outingDurationText
    expect(state.leaveHours).toBe(hours)
    expect(textOf('leave-hour-duration')).toBe(shown)
    expect(over.at(-1)).toBe(false)
  })

  it('未挂组回落 raw 直差 (锚点 D): 09:00~17:00 = 8h 照展示, 未挂组提示禁提交', async () => {
    estimateRow = NO_GROUP
    const { state, over } = mountFields({
      leaveType: LEAVE_CODES.personal, startDate: '2026-11-20', endDate: '2026-11-20',
      startTime: '09:00', endTime: '17:00',
    })
    await settle()
    expect(state.leaveHours).toBe('8')
    expect(textOf('leave-no-group')).not.toBeNull()
    expect(over.at(-1)).toBe(true)
  })

  it('恰请午休段 12:00~13:30: 窗口工时 0 → 禁提交 (leave-zero)', async () => {
    estimateRow = { hours: '0', days: '0', minutes: 0, naturalDays: 1, restDays: 0, hasGroup: true }
    const { over } = mountFields({
      leaveType: LEAVE_CODES.personal, startDate: '2026-11-20', endDate: '2026-11-20',
      startTime: '12:00', endTime: '13:30',
    })
    await settle()
    expect(textOf('leave-zero')).not.toBeNull()
    expect(over.at(-1)).toBe(true)
  })

  it('最小单位: 8.3 小时 (498 分钟) 非 30 分钟整数倍 → 行内提示并禁提交 (D7/T9; V301 最小 30)', async () => {
    estimateRow = { hours: '8.3', days: '1', minutes: 498, naturalDays: 1, restDays: 0, hasGroup: true }
    const { state, over } = mountFields({
      leaveType: LEAVE_CODES.personal, startDate: '2026-11-20', endDate: '2026-11-20',
      startTime: '09:00', endTime: '17:30',
    })
    await settle()
    expect(state.leaveHours).toBe('8.3')
    expect(textOf('leave-hour-duration')).toBe('8.3 小时')
    expect(textOf('leave-granularity')).toContain('498 分钟须为最小单位 30 分钟的整数倍')
    expect(over.at(-1)).toBe(true)
  })

  it('零时长 09:00~09:00: 禁提交并出行内提示', async () => {
    const { state, over } = mountFields({
      leaveType: LEAVE_CODES.personal, startDate: '2026-11-20', endDate: '2026-11-20',
      startTime: '09:00', endTime: '09:00',
    })
    await settle()
    expect(state.leaveHours).toBe('')
    expect(textOf('leave-time-inverted')).toContain('结束时间须晚于开始时间')
    expect(over.at(-1)).toBe(true)
  })

  it('时刻缺一: 禁提交并出行内提示', async () => {
    const { over } = mountFields({
      leaveType: LEAVE_CODES.personal, startDate: '2026-11-20', endDate: '2026-11-20', startTime: '09:00',
    })
    await settle()
    expect(textOf('leave-time-missing')).not.toBeNull()
    expect(over.at(-1)).toBe(true)
  })
})

describe('假种分档显隐 (切片2: 单位=小时 或 事假走小时档)', () => {
  it('小时档: 出两个时刻输入, 天档时段下拉不参与', async () => {
    mountFields({ leaveType: LEAVE_CODES.personal, startDate: '2026-11-20', endDate: '2026-11-20' })
    await settle()
    expect(host.querySelectorAll('[role="combobox"] svg.lucide-clock')).toHaveLength(2)
  })

  it('天档: 不出时刻输入 (日期+上午/下午)', async () => {
    mountFields({ leaveType: LEAVE_CODES.annual, startDate: '2026-11-27', endDate: '2026-11-27' })
    await settle()
    expect(host.querySelectorAll('[role="combobox"] svg.lucide-clock')).toHaveLength(0)
    expect(textOf('leave-estimate')).toBe('1 天')
  })

  it('事假库值单位留「天」仍走小时档 (2026-11-05 拍板库值不动)', async () => {
    ATT_LEAVE_TYPES.splice(0, ATT_LEAVE_TYPES.length,
      leaveTypeRow(LEAVE_CODES.personal, '事假', LEAVE_UNITS.day, 30))
    mountFields({ leaveType: LEAVE_CODES.personal, startDate: '2026-11-20', endDate: '2026-11-20' })
    await settle()
    expect(host.querySelectorAll('[role="combobox"] svg.lucide-clock')).toHaveLength(2)
  })
})

describe('余额与在途', () => {
  const annualRow = (statYear: number, remainingDays: string): Record<string, unknown> =>
    ({ leaveType: LEAVE_CODES.annual, statYear, remainingDays, remainingMinutes: null })

  it('年假只算本年+上年两桶, 可用 = 剩余 − 在途', async () => {
    balance = {
      rows: [annualRow(2026, '5'), annualRow(2025, '1'), annualRow(2024, '9')],
      inflight: [{ leaveType: LEAVE_CODES.annual, days: '3', minutes: null }],
    }
    const { over } = mountFields({ leaveType: LEAVE_CODES.annual, startDate: '2026-08-05', endDate: '2026-08-05' })
    await settle()
    expect(textOf('leave-balance')).toBe('年假余额：剩余 6 天 · 在途占 3 天 · 可用 3 天')
    expect(over.at(-1)).toBe(false)
  })

  it('申请天数超过可用: 置红并禁提交', async () => {
    estimateRow = FRI_TO_MON
    balance = {
      rows: [annualRow(2026, '3')],
      inflight: [{ leaveType: LEAVE_CODES.annual, days: '2', minutes: null }],
    }
    const { over } = mountFields({ leaveType: LEAVE_CODES.annual, startDate: '2026-08-07', endDate: '2026-08-10' })
    await settle()
    expect(textOf('leave-balance')).toContain('可用 1 天，申请天数已超出')
    expect(over.at(-1)).toBe(true)
  })

  it('调休按分钟比可用, 超出禁提交', async () => {
    balance = {
      rows: [{ leaveType: LEAVE_CODES.compensatory, statYear: 2026, remainingDays: '0', remainingMinutes: 600 }],
      inflight: [{ leaveType: LEAVE_CODES.compensatory, days: null, minutes: 300 }],
    }
    const { over } = mountFields({ leaveType: LEAVE_CODES.compensatory, startDate: '2026-08-05', endDate: '2026-08-05' })
    await settle()
    expect(textOf('leave-balance')).toContain('剩余 600 分钟 · 在途占 300 分钟 · 可用 300 分钟')
    expect(over.at(-1)).toBe(true)
  })
})
