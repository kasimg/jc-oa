// @vitest-environment jsdom
// 调班发起整链提交 ext 形状 (断链修复刀): ext = workDate/targetShiftId (回写消费键),
// startDate 随调班日期同步 (一处填写两处落账, 照补卡); 必填缺失不预检交后端 APR-1150 原句上屏。
// createApp 直挂 ApprovalApplyModal (单组件定义, vue/one-component-per-file),
// mock @/api/http —— 照 approval-patch-card-submit 同族形态。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, h, nextTick, reactive } from 'vue'
import type { App } from 'vue'
import ApprovalApplyModal from '@/components/ApprovalApplyModal.vue'
import { get, post } from '@/api/http'
import { APPROVAL_FLOW_DEFS } from '@/data/approval'
import { SHIFT_OPTIONS } from '@/data/attendanceconfig'
import { PERSON_ACCOUNTS } from '@/data/personSource'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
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
    if (path.startsWith('/approval/candidates')) {
      // 在册过滤 (onDuty): 行须带 employeeId + workStatus 1~3 才进 PERSON_ACCOUNTS
      return Promise.resolve(ok({
        rows: [{ id: '7', displayName: '审批人甲', employeeId: '5', workStatus: 1 }],
        hiddenColumns: {},
      }))
    }
    // 发起清单单源 = customtype 行 (审批发起单源化刀: 内置段词面也由库驱动, 零前端码表)
    if (path.startsWith('/approval/customtype')) {
      return Promise.resolve(ok({
        rows: [{
          id: 'p30', formType: 30, name: '调班', remark: '', enabled: true,
          controls: [], meta: {}, component: 'shiftSwap', preset: true,
          launchable: true, endRequired: false,
        }],
        hiddenColumns: {},
      }))
    }
    return Promise.resolve(ok({ rows: [], hiddenColumns: {} }))
  })
}

/** 挂弹窗, 返回 open 态驱动 */
function mountModal(): { state: { open: boolean } } {
  const state = reactive({ open: false })
  app = createApp({
    render: () => h(ApprovalApplyModal, {
      open: state.open,
      'onUpdate:open': (v: boolean) => { state.open = v },
    }),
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

/** 点开第 idx 个 OaSelect 并点中含词面的选项 (照 approval-patch-card-submit 点击形态) */
async function pickOption(idx: number, word: string): Promise<void> {
  const box = host.querySelectorAll('.oas')[idx]
  box?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await vi.advanceTimersByTimeAsync(1)
  const opt = [...(popOf(box)?.querySelectorAll('.oa-opt') ?? [])]
    .find((o) => (o.textContent ?? '').includes(word))
  opt?.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
  await vi.advanceTimersByTimeAsync(1)
}

/** 原生 input/textarea 赋值 + input 事件 (v-model 收) */
function setInput(el: HTMLTextAreaElement, value: string): void {
  el.value = value
  el.dispatchEvent(new Event('input', { bubbles: true }))
}

beforeEach(() => {
  vi.useFakeTimers()
  getMock.mockReset()
  postMock.mockReset()
  stubGet()
  Object.keys(APPROVAL_FLOW_DEFS).forEach((k) => delete APPROVAL_FLOW_DEFS[k])
  PERSON_ACCOUNTS.splice(0, PERSON_ACCOUNTS.length)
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

describe('发起弹窗 · 调班提交 ext 形状', () => {
  it('提交 ext = workDate/targetShiftId, startDate 随调班日期同步', async () => {
    const { state } = mountModal()
    state.open = true
    await settle()
    await pickOption(0, '调班')
    await settle()
    await pickDate(host.querySelector<HTMLElement>('[role="combobox"]'), '2026-12-04')
    await settle()
    // 目标班次 = 类型下拉后第 2 个 OaSelect (类型/目标班次/审批人)
    await pickOption(1, '晚班')
    setInput(host.querySelector('textarea') as HTMLTextAreaElement, '调班断链修复测试')
    await pickOption(2, '审批人甲')
    ;(host.querySelector('button.primary') as HTMLButtonElement).click()
    await settle()
    expect(postMock).toHaveBeenCalledTimes(1)
    const call = postMock.mock.calls[0] as unknown as [string, Record<string, unknown>]
    expect(call[0]).toBe('/approval/form/apply')
    expect(call[1].formType).toBe(30)
    expect(call[1].startDate).toBe('2026-12-04')
    expect(JSON.parse(String(call[1].ext))).toEqual({ workDate: '2026-12-04', targetShiftId: '4' })
  })

  it('目标班次未选不预检: 请求照发 ext 缺键, 必填闸交后端 APR-1150 原句带字段名上屏', async () => {
    const { state } = mountModal()
    state.open = true
    await settle()
    await pickOption(0, '调班')
    await settle()
    // 日期必填有通用 startDate 预检 (data 层), 填日期才有请求; 目标班次无预检 (照补卡 workDate 口径)
    await pickDate(host.querySelector<HTMLElement>('[role="combobox"]'), '2026-12-04')
    await settle()
    setInput(host.querySelector('textarea') as HTMLTextAreaElement, '调班断链修复测试')
    // 目标班次未选仍占第 2 个 OaSelect 位, 审批人在第 3 个 (类型/目标班次/审批人)
    await pickOption(2, '审批人甲')
    ;(host.querySelector('button.primary') as HTMLButtonElement).click()
    await settle()
    expect(postMock).toHaveBeenCalledTimes(1)
    const call = postMock.mock.calls[0] as unknown as [string, Record<string, unknown>]
    expect(call[1].formType).toBe(30)
    expect(JSON.parse(String(call[1].ext))).toEqual({ workDate: '2026-12-04' })
  })
})