// @vitest-environment jsdom
// 时间三段式发起页组件行为 (计划档 §3.1 T1/T2/T3/T5):
// 公出/出差开始/结束 = 日期+时刻必填 (缺则行内提示 + over 禁提交), 时长只读自动带出 1 位小数;
// 加班起止不同日提示「加班限当天」并拦提交 (后端 APR-1108 同口径)。
// createApp 直挂 (仓内无 @vue/test-utils), 照 approval-patch-card-fields 同族形态。
import { afterEach, describe, expect, it } from 'vitest'

import { createApp, h, nextTick, reactive } from 'vue'
import type { App } from 'vue'
import ApprovalTripOutingFields from '@/components/ApprovalTripOutingFields.vue'
import ApprovalOvertimeFields from '@/components/ApprovalOvertimeFields.vue'

let app: App | null = null
let host: HTMLElement

interface OutingForm {
  formType: number
  startDate: string
  endDate: string
  startTime: string
  endTime: string
}

interface OvertimeForm {
  startDate: string
  endDate: string
  startTime: string
  endTime: string
}

function mountTripOuting(init: Partial<OutingForm> = {}):
{ state: OutingForm, over: boolean[] } {
  const state = reactive<OutingForm>({
    formType: 10, startDate: '', endDate: '', startTime: '', endTime: '', ...init,
  })
  const over: boolean[] = []
  app = createApp({
    render: () => h(ApprovalTripOutingFields, {
      form: state,
      'onUpdate:over': (v: boolean) => over.push(v),
    }),
  })
  app.mount(host)
  return { state, over }
}

function mountOvertime(init: Partial<OvertimeForm> = {}):
{ state: OvertimeForm, over: boolean[] } {
  const state = reactive<OvertimeForm>({
    startDate: '', endDate: '', startTime: '', endTime: '', ...init,
  })
  const over: boolean[] = []
  app = createApp({
    render: () => h(ApprovalOvertimeFields, {
      form: state,
      'onUpdate:over': (v: boolean) => over.push(v),
    }),
  })
  app.mount(host)
  return { state, over }
}

const textOf = (test: string): string | null =>
  host.querySelector(`[data-test="${test}"]`)?.textContent?.trim() ?? null
const labels = (): string[] => [...host.querySelectorAll('label')].map((l) => l.textContent ?? '')

afterEach(() => {
  app?.unmount()
  app = null
  host.remove()
})

describe('外出/出差时间三段式 (T1/T2/T5)', () => {
  it('T5 网页端外出缺开始时刻 → 行内提示 + over 禁提交', () => {
    host = document.createElement('div')
    document.body.appendChild(host)
    const { over } = mountTripOuting({ startDate: '2026-11-25', endDate: '2026-11-25', endTime: '17:00' })
    expect(textOf('outing-time-missing')).toContain('日期与时刻都必填')
    expect(over.at(-1)).toBe(true)
    expect(textOf('outing-duration')).toBe('—')
  })

  it('T1 14:00~17:00 → 时长 3.0 小时; T2 14:00~14:25 → 0.4 小时; 填齐后放行', async () => {
    host = document.createElement('div')
    document.body.appendChild(host)
    const { state, over } = mountTripOuting()
    state.startDate = '2026-11-25'
    state.endDate = '2026-11-25'
    state.startTime = '14:00'
    state.endTime = '17:00'
    await nextTick()
    expect(over.at(-1)).toBe(false)
    expect(textOf('outing-time-missing')).toBeNull()
    expect(textOf('outing-duration')).toBe('3.0 小时')

    state.endTime = '14:25'
    await nextTick()
    expect(textOf('outing-duration')).toBe('0.4 小时')
  })

  it('出差 (11) 同件同形: 字段词面 = 开始时间/结束时间/外出时长, 无地点', () => {
    host = document.createElement('div')
    document.body.appendChild(host)
    mountTripOuting({ formType: 11, startDate: '2026-11-25', endDate: '2026-11-26', startTime: '09:00', endTime: '12:00' })
    const words = labels()
    expect(words.some((w) => w.startsWith('开始时间'))).toBe(true)
    expect(words.some((w) => w.startsWith('结束时间'))).toBe(true)
    expect(words).toContain('外出时长')
    expect(words.some((w) => w.includes('地点'))).toBe(false)
    expect(textOf('outing-duration')).toBe('27.0 小时')
  })
})

describe('加班时间三段式 (T3)', () => {
  it('T3 22:00 → 次日 02:00 (跨天) → 「加班限当天」+ over 禁提交', () => {
    host = document.createElement('div')
    document.body.appendChild(host)
    const { over } = mountOvertime({
      startDate: '2026-11-25', endDate: '2026-11-26', startTime: '22:00', endTime: '02:00',
    })
    expect(textOf('overtime-cross-day')).toBe('加班限当天')
    expect(over.at(-1)).toBe(true)
    expect(textOf('overtime-duration')).toBe('—')
  })

  it('同日起止填齐 → 放行 + 时长只读带出', async () => {
    host = document.createElement('div')
    document.body.appendChild(host)
    const { state, over } = mountOvertime()
    state.startDate = '2026-11-25'
    state.endDate = '2026-11-25'
    state.startTime = '18:00'
    state.endTime = '21:00'
    await nextTick()
    expect(over.at(-1)).toBe(false)
    expect(textOf('overtime-cross-day')).toBeNull()
    expect(textOf('overtime-duration')).toBe('3.0 小时')

    state.endTime = ''
    await nextTick()
    expect(over.at(-1)).toBe(true)
    expect(textOf('overtime-time-missing')).toContain('日期与时刻都必填')
  })
})