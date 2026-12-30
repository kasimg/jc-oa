// @vitest-environment jsdom
// 单人月明细日历小格 (2026-11-09 符号换文字): 文案吃后端 gridMark (判定单源, 与 xlsx 导出同文案), 色档按文案映射。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
  fetchBlob: vi.fn(),
}))

import { createApp, h, type App } from 'vue'
import AttendanceMonthlyDetailDrawer from '@/components/AttendanceMonthlyDetailDrawer.vue'
import { get } from '@/api/http'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

const dayRow = (date: string, status: number, statusText: string, gridMark: string): Record<string, unknown> => ({
  id: date, employeeId: 7, employeeName: '员工甲', workDate: date, groupId: 1, groupName: '组', status, statusText,
  lateMinutes: 0, earlyMinutes: 0, firstPunchAt: '', lastPunchAt: '', shiftMinutes: 480, leaveMinutes: 0, leaveType: null,
  overtimeMinutes: 0, tripMinutes: 0, gridMark,
})

let app: App | null = null
let host: HTMLElement

async function mountDrawer(): Promise<void> {
  host = document.createElement('div')
  document.body.appendChild(host)
  app = createApp({
    render: () => h(AttendanceMonthlyDetailDrawer, { open: true, employeeId: '7', year: '2026', month: '10' }),
  })
  app.mount(host)
  await flushPromises()
}

function markSpan(text: string): Element | undefined {
  return [...host.querySelectorAll('span.font-semibold')].find((el) => el.textContent?.trim() === text)
}

describe('单人月明细日历小格', () => {
  beforeEach(() => {
    getMock.mockReset()
    getMock.mockResolvedValue(ok({
      rows: {
        monthly: {},
        days: [
          dayRow('2026-10-08', 6, '请假', '年假'),
          dayRow('2026-10-09', 2, '迟到', '迟退'),
          dayRow('2026-10-10', 5, '旷工', '旷工'),
          dayRow('2026-10-12', 1, '正常', '√'),
        ],
      },
    }))
  })

  afterEach(() => {
    app?.unmount()
    app = null
    host.remove()
  })

  it('显示后台给的文字, 不再自己算符号', async () => {
    await mountDrawer()

    expect(markSpan('年假')).toBeDefined()
    expect(markSpan('迟退')).toBeDefined()
    expect(markSpan('√')).toBeDefined()
  })

  it('按文字上色: 旷工红 / 迟退橙 / 正常绿 / 假种默认色', async () => {
    await mountDrawer()

    expect(markSpan('旷工')?.className).toContain('text-down')
    expect(markSpan('迟退')?.className).toContain('text-warn')
    expect(markSpan('√')?.className).toContain('text-up')
    expect(markSpan('年假')?.className).toContain('text-ink-2')
  })
})
