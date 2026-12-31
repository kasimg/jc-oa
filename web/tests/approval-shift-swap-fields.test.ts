// @vitest-environment jsdom
// 调班字段组件两字段 (断链修复刀): 调班日期手填 + 目标班次下拉 (SHIFT_OPTIONS 全量台账,
// 打开即拉, 单源 attendanceconfig); 字段名吃服务端字段能力镜像 (镜像钉在本件)。
// createApp 直挂 (仓内无 @vue/test-utils), mock @/api/http —— 照 approval-patch-card-fields 同族形态
// (单组件定义, vue/one-component-per-file)。提交 ext 形状见 approval-shift-swap-submit.test.ts。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, h, nextTick, reactive } from 'vue'
import type { App } from 'vue'
import ApprovalShiftSwapFields from '@/components/ApprovalShiftSwapFields.vue'
import { APPROVAL_COMPONENT_FIELDS } from '@/data/approvalComponents'
import { SHIFT_OPTIONS } from '@/data/attendanceconfig'
import { get } from '@/api/http'

const getMock = vi.mocked(get)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

let app: App | null = null
let host: HTMLElement

function stubGet(): void {
  getMock.mockImplementation((path: string) => {
    if (path.startsWith('/attendance/shifts/options')) {
      return Promise.resolve(ok({
        rows: [
          { id: '3', name: '早班', span: '07:00~15:00' },
          { id: '4', name: '晚班', span: '14:00~22:00' },
        ],
        hiddenColumns: {},
      }))
    }
    return Promise.resolve(ok({ rows: [], hiddenColumns: {} }))
  })
}

interface SwapForm {
  workDate: string
  targetShiftId: string
}

function mountFields(init: Partial<SwapForm> = {}): { state: SwapForm } {
  const state = reactive<SwapForm>({ workDate: '', targetShiftId: '', ...init })
  app = createApp({
    render: () => h(ApprovalShiftSwapFields, { form: state }),
  })
  app.mount(host)
  return { state }
}

const settle = (): Promise<unknown> => vi.advanceTimersByTimeAsync(301)

function popOf(box: Element | null | undefined): Element | null {
  const id = box?.getAttribute('aria-controls')
  return id ? document.getElementById(id) : null
}

async function pickDate(combo: HTMLElement | null | undefined, ymd: string): Promise<void> {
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

/** 点开第 idx 个 OaSelect 并点中含词面的选项 (照 patch-card-submit 点击形态) */
async function pickOption(idx: number, word: string): Promise<void> {
  const box = host.querySelectorAll('.oas')[idx]
  box?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await vi.advanceTimersByTimeAsync(1)
  const opt = [...(popOf(box)?.querySelectorAll('.oa-opt') ?? [])]
    .find((o) => (o.textContent ?? '').includes(word))
  opt?.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
  await vi.advanceTimersByTimeAsync(1)
}

beforeEach(() => {
  vi.useFakeTimers()
  getMock.mockReset()
  stubGet()
  SHIFT_OPTIONS.splice(0, SHIFT_OPTIONS.length)
  host = document.createElement('div')
  document.body.appendChild(host)
})

afterEach(() => {
  app?.unmount()
  app = null
  host.remove()
  vi.useRealTimers()
})

describe('调班字段组件 · 两字段与班次候选', () => {
  it('两字段渲染: 日期输入 + 目标班次下拉, 字段名吃镜像', () => {
    mountFields()
    const labels = [...host.querySelectorAll('label')].map((l) => l.textContent ?? '')
    expect(labels).toContain('调班日期*')
    expect(labels).toContain('目标班次*')
    expect(host.querySelector('[role="combobox"] svg.lucide-calendar')).not.toBeNull()
    expect(host.querySelectorAll('.oas')).toHaveLength(1)
  })

  it('字段能力镜像: workDate/targetShiftId 锁名锁必填照服务端枚举', () => {
    expect(APPROVAL_COMPONENT_FIELDS.shiftSwap).toEqual([
      { key: 'workDate', name: '调班日期', renameable: false, requiredLocked: true, input: true },
      { key: 'targetShiftId', name: '目标班次', renameable: false, requiredLocked: true, input: true },
    ])
  })

  it('打开即拉班次候选: 词面 = 名称（时段）, 选中直改父表单 targetShiftId', async () => {
    const { state } = mountFields()
    await settle()
    expect(getMock.mock.calls.map((c) => String(c[0])).some((p) => p.startsWith('/attendance/shifts/options'))).toBe(true)
    await pickOption(0, '晚班（14:00~22:00）')
    expect(state.targetShiftId).toBe('4')
  })

  it('日期直改父表单 workDate (嵌套键同一 reactive 本体)', async () => {
    const { state } = mountFields()
    await settle()
    await pickDate(host.querySelector<HTMLElement>('[role="combobox"]'), '2026-12-04')
    expect(state.workDate).toBe('2026-12-04')
  })
})