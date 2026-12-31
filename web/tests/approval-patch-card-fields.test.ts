// @vitest-environment jsdom
// 补卡字段组件四字段 (班次选择已删): 补卡日期/补卡时间手填 + 卡类型/班段只读自动带出
// (当日班段由 /attendance/self?date= 单向带出 —— 服务端 workShiftFor 单源: 固定制走日历+组挂班次,
// 排班制走当日排班行 —— 与后端发起闸同一锚; 旧版查排班矩阵对固定制组恒空导致锁死)、补卡时间
// HH:mm 手选默认带出班段上班时刻、手改保留; 卡类型复刻服务端就近比较 (|at−上班| vs |at−下班|,
// 等距归上班卡), 班段词面 = 当日班次; 无班次事实提示 + over 禁提交 (读取失败不拦)。
// createApp 直挂 (仓内无 @vue/test-utils), mock @/api/http —— 照 approval-leave-fields 同族形态
// (单组件定义, vue/one-component-per-file)。提交 ext 形状见 approval-patch-card-submit.test.ts。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, h, nextTick, reactive } from 'vue'
import type { App } from 'vue'
import ApprovalPatchCardFields from '@/components/ApprovalPatchCardFields.vue'
import { APPROVAL_COMPONENT_FIELDS } from '@/data/approvalComponents'
import { get } from '@/api/http'

const getMock = vi.mocked(get)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

let app: App | null = null
let host: HTMLElement

/** 自助总览行 (workStartTime/workEndTime 空串 = 当日无班次) */
const selfRow = (start: string, end: string): Record<string, unknown> =>
  ({ employeeId: '11', employeeName: '测试员', workStartTime: start, workEndTime: end })

interface Stub {
  start: string
  end?: string
  fail?: boolean
  /** 补卡用量读面 (缺省 = 空 rows, 组件不显示不拦) */
  usage?: { used: number, limit: number }
}

function stubGet(sched: Stub): void {
  getMock.mockImplementation((path: string) => {
    if (path.startsWith('/attendance/self')) {
      if (sched.fail) return Promise.reject(new Error('网络错误'))
      return Promise.resolve(ok({ rows: selfRow(sched.start, sched.end ?? sched.start), hiddenColumns: {} }))
    }
    // 补卡月度用量读面 (时间三段式与补卡刀③): 缺省折空数组 = 组件不显示不拦
    if (path.startsWith('/approval/patchcard/usage')) {
      return Promise.resolve(ok({
        rows: sched.usage ?? [], hiddenColumns: {},
      }))
    }
    // 排班矩阵不再被消费 (固定制组恒空, 旧版即因此锁死) —— 真被调到即契约回退
    if (path.startsWith('/attendance/schedules')) {
      throw new Error('不应再查排班矩阵: ' + path)
    }
    return Promise.resolve(ok({ rows: [], hiddenColumns: {} }))
  })
}

interface PatchForm {
  workDate: string
  stageNo: number | null
  punchedAt: string
}

function mountFields(init: Partial<PatchForm> = {}): { state: PatchForm, over: boolean[] } {
  const state = reactive<PatchForm>({ workDate: '', stageNo: 0, punchedAt: '', ...init })
  const over: boolean[] = []
  app = createApp({
    render: () => h(ApprovalPatchCardFields, {
      form: state,
      'onUpdate:over': (v: boolean) => over.push(v),
    }),
  })
  app.mount(host)
  return { state, over }
}

const settle = (): Promise<unknown> => vi.advanceTimersByTimeAsync(301)
const textOf = (test: string): string | null =>
  host.querySelector(`[data-test="${test}"]`)?.textContent?.trim() ?? null

const dateCombo = (): HTMLElement | undefined =>
  [...host.querySelectorAll<HTMLElement>('[role="combobox"]')].find((el) => el.querySelector('.lucide-calendar'))
const timeCombo = (): HTMLElement | undefined =>
  [...host.querySelectorAll<HTMLElement>('[role="combobox"]')].find((el) => el.querySelector('.lucide-clock'))

async function pickDate(combo: HTMLElement | undefined, ymd: string): Promise<void> {
  expect(combo, '未找到日期选择框').toBeTruthy()
  combo!.click()
  await nextTick()
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-date-popover"]')
  expect(pop, '日期弹层未打开').toBeTruthy()
  for (let i = 0; i < 48; i += 1) {
    const dayBtn = pop!.querySelector<HTMLButtonElement>(`[data-date="${ymd}"]`)
    if (dayBtn) {
      dayBtn.click()
      await nextTick()
      return
    }
    const cells = pop!.querySelectorAll<HTMLButtonElement>('[data-date]')
    const curYm = (cells[15] ?? cells[0])?.getAttribute('data-date')?.slice(0, 7) ?? ''
    const navBtn = pop!.querySelector<HTMLButtonElement>(
      ymd.slice(0, 7) > curYm ? 'button[aria-label="下个月"]' : 'button[aria-label="上个月"]',
    )
    if (!navBtn) break
    navBtn.click()
    await nextTick()
  }
  throw new Error(`未在日历弹层中找到日期 ${ymd}`)
}

async function pickTime(combo: HTMLElement | undefined, hhmm: string): Promise<void> {
  const [hh, mm] = hhmm.split(':')
  expect(combo, '未找到时间选择框').toBeTruthy()
  combo!.click()
  await nextTick()
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-date-popover"]')
  expect(pop, '时间弹层未打开').toBeTruthy()
  const hourBtn = pop!.querySelector<HTMLButtonElement>(`[data-hour="${hh}"]`)
  const minBtn = pop!.querySelector<HTMLButtonElement>(`[data-minute="${mm}"]`)
  expect(hourBtn, `未找到小时 ${hh}`).toBeTruthy()
  expect(minBtn, `未找到分钟 ${mm}`).toBeTruthy()
  hourBtn!.click()
  minBtn!.click()
  await nextTick()
  const confirmBtn = [...pop!.querySelectorAll<HTMLButtonElement>('button')]
    .find((b) => b.textContent?.trim() === '确定')
  expect(confirmBtn, '未找到确定按钮').toBeTruthy()
  confirmBtn!.click()
  await nextTick()
}

beforeEach(() => {
  vi.useFakeTimers()
  getMock.mockReset()
  stubGet({ start: '09:00', end: '18:00' })
  host = document.createElement('div')
  document.body.appendChild(host)
})

afterEach(() => {
  app?.unmount()
  app = null
  host.remove()
  vi.useRealTimers()
})

describe('补卡字段组件 · 四字段与默认时刻', () => {
  it('四字段渲染: 日期/时间输入 + 卡类型/班段只读, 无选择器', () => {
    mountFields()
    const labels = [...host.querySelectorAll('label')].map((l) => l.textContent ?? '')
    expect(labels).toContain('补卡日期*')
    expect(labels).toContain('补卡时间*')
    // 卡类型/班段只读自动带出 (input=false, 服务端推导不算前端); 班次选择已删 (恒单段)
    expect(labels).toContain('卡类型')
    expect(labels).toContain('班段')
    expect(labels.some((l) => l.includes('班次'))).toBe(false)
    expect(dateCombo()).toBeTruthy()
    expect(timeCombo()).toBeTruthy()
    // 只读展示, 面板内无下拉可选
    expect(host.querySelector('.oas')).toBeNull()
  })

  it('字段能力镜像: 卡类型/班段 input=false, 名称/必填锁死照服务端枚举', () => {
    const fields = APPROVAL_COMPONENT_FIELDS.patchCard ?? []
    expect(fields).toEqual([
      { key: 'workDate', name: '补卡日期', renameable: false, requiredLocked: true, input: true },
      { key: 'punchType', name: '卡类型', renameable: false, requiredLocked: true, input: false },
      { key: 'punchedAt', name: '补卡时刻', renameable: false, requiredLocked: true, input: true },
      { key: 'stageNo', name: '班段', renameable: false, requiredLocked: false, input: false },
    ])
  })

  it('选日期拉当日班次: 班段词面只读展示, 时刻默认 = 班段上班时刻, 卡类型随之 = 上班', async () => {
    const { state } = mountFields()
    await settle()
    await pickDate(dateCombo(), '2026-11-10')
    await settle()
    expect(getMock.mock.calls.map((c) => String(c[0])).some((p) => p.startsWith('/attendance/self'))
      && getMock.mock.calls.map((c) => String(c[0])).some((p) => p.includes('date=2026-11-10'))).toBe(true)
    // 班段词面在面板内 (只读, 无下拉可选)
    expect(textOf('patch-stage-span')).toBe('09:00~18:00')
    expect(host.querySelector('.oas')).toBeNull()
    expect(state.stageNo).toBe(1)
    expect(state.punchedAt).toBe('09:00')
    expect(textOf('patch-punch-type')).toBe('上班')
  })

  it('手改时刻保留: 不被重新拉取覆盖', async () => {
    const { state } = mountFields()
    await settle()
    await pickDate(dateCombo(), '2026-11-10')
    await settle()
    expect(state.punchedAt).toBe('09:00')
    await pickTime(timeCombo(), '12:30')
    expect(state.punchedAt).toBe('12:30')
    // 重拉 (换日期再换回) 不覆盖手改值
    await pickDate(dateCombo(), '2026-11-11')
    await settle()
    await pickDate(dateCombo(), '2026-11-10')
    await settle()
    expect(state.punchedAt).toBe('12:30')
  })
})

describe('补卡卡类型就近预显示 (复刻服务端 nearestPunchType)', () => {
  /** 表驱动: 班次 09:00~18:00, 计划档 §3.1 #7-#9 + 等距归上班 */
  it.each([
    ['09:02', '上班'],
    ['17:58', '下班'],
    ['13:30', '上班'],
    ['09:00', '上班'],
    ['18:00', '下班'],
    ['08:00', '上班'],
    ['19:00', '下班'],
  ])('时刻 %s → %s', async (at, expected) => {
    const { state } = mountFields()
    await settle()
    await pickDate(dateCombo(), '2026-11-10')
    await settle()
    await pickTime(timeCombo(), at)
    expect(state.punchedAt).toBe(at)
    await nextTick()
    expect(textOf('patch-punch-type')).toBe(expected)
  })

  it('未选时刻/无时刻词面: 卡类型空', () => {
    mountFields({ punchedAt: '' })
    expect(textOf('patch-punch-type')).toBe('')
  })
})

describe('补卡字段组件 · 无班次与读取失败', () => {
  it('当日无班次 (空时刻): 事实提示 + over 禁提交 + 卡类型/班段空', async () => {
    stubGet({ start: '' })
    const { over, state } = mountFields()
    await settle()
    await pickDate(dateCombo(), '2026-11-10')
    await settle()
    expect(textOf('patch-no-shift')).toContain('没有考勤班次')
    expect(over.at(-1)).toBe(true)
    expect(state.stageNo).toBeNull()
    expect(textOf('patch-punch-type')).toBe('')
    expect(textOf('patch-stage-span')).toBe('')
  })

  it('读取失败: 提示由后端复核, 不拦提交 (over 保持 false), 卡类型/班段空', async () => {
    stubGet({ start: '', fail: true })
    const { over } = mountFields()
    await settle()
    await pickDate(dateCombo(), '2026-11-10')
    await settle()
    expect(textOf('patch-sched-fail')).toContain('读取失败')
    expect(over.at(-1)).toBe(false)
    expect(textOf('patch-punch-type')).toBe('')
    expect(textOf('patch-stage-span')).toBe('')
  })

  it('组件卸载解除父层禁提交', async () => {
    stubGet({ start: '' })
    const { over } = mountFields()
    await settle()
    await pickDate(dateCombo(), '2026-11-10')
    await settle()
    expect(over.at(-1)).toBe(true)
    app?.unmount()
    app = null
    expect(over.at(-1)).toBe(false)
  })
})

describe('补卡用量显示与达上限拦截 (T13)', () => {
  it('本月已补 2/5 次 → 显示 N/M, 未达上限放行', async () => {
    stubGet({ start: '09:00', end: '18:00', usage: { used: 2, limit: 5 } })
    const { over } = mountFields()
    await settle()
    expect(textOf('patch-card-usage')).toBe('本月已补 2/5 次')
    expect(textOf('patch-card-limit')).toBeNull()
    expect(over.at(-1)).toBe(false)
  })

  it('已补 5/5 → 达上限提示 + over 禁提交', async () => {
    stubGet({ start: '09:00', end: '18:00', usage: { used: 5, limit: 5 } })
    const { over } = mountFields()
    await settle()
    expect(textOf('patch-card-usage')).toBe('本月已补 5/5 次')
    expect(textOf('patch-card-limit')).toContain('已达上限')
    expect(over.at(-1)).toBe(true)
  })

  it('上限 0 = 不限 → 只显示已补次数, 永不拦', async () => {
    stubGet({ start: '09:00', end: '18:00', usage: { used: 9, limit: 0 } })
    const { over } = mountFields()
    await settle()
    expect(textOf('patch-card-usage')).toBe('本月已补 9 次')
    expect(textOf('patch-card-limit')).toBeNull()
    expect(over.at(-1)).toBe(false)
  })

  it('用量读面失败/形状异常 → 不显示不拦 (后端 APR-1123 兜底)', async () => {
    stubGet({ start: '09:00', end: '18:00' })
    const { over } = mountFields()
    await settle()
    expect(textOf('patch-card-usage')).toBeNull()
    expect(over.at(-1)).toBe(false)
  })
})
