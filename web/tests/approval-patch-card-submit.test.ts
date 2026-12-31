// @vitest-environment jsdom
// 补卡发起整链提交 ext 形状: ext = workDate/stageNo/punchedAt 完整时刻,
// 不带 punchType 键 (卡类型服务端就近推导); 时刻必填前端预检。
// 班次选择已删 —— 组件按 /attendance/self?date= 自动置 stageNo=1 (恒单段, 后端不校验), 故 ext 仍带 stageNo。
// createApp 直挂 ApprovalApplyModal (单组件定义, vue/one-component-per-file),
// mock @/api/http —— 照 approval-apply-custom-types 同族形态。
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
import { PERSON_ACCOUNTS } from '@/data/personSource'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

let app: App | null = null
let host: HTMLElement

function stubGet(): void {
  getMock.mockImplementation((path: string) => {
    if (path.startsWith('/attendance/self')) {
      // 当日班次 (workStartTime/workEndTime) —— 补卡组件按它出班段与默认时刻
      return Promise.resolve(ok({
        rows: { employeeId: '11', employeeName: '测试员', workStartTime: '09:00', workEndTime: '18:00' },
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
          id: 'p13', formType: 13, name: '打卡补卡', remark: '', enabled: true,
          controls: [], meta: {}, component: 'patchCard', preset: true,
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

/** 点开第 idx 个 OaSelect 并点中含词面的选项 (照 approval-apply-custom-types 点击形态) */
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
  host = document.createElement('div')
  document.body.appendChild(host)
})

afterEach(() => {
  app?.unmount()
  app = null
  host.remove()
  vi.useRealTimers()
})

describe('发起弹窗 · 补卡提交 ext 形状', () => {
  it('提交 ext = workDate/stageNo/punchedAt 完整时刻, 不带 punchType 键', async () => {
    const { state } = mountModal()
    state.open = true
    await settle()
    await pickOption(0, '打卡补卡')
    await settle()
    await pickDate(dateCombo(), '2026-11-10')
    await settle()
    await pickTime(timeCombo(), '18:05')
    setInput(host.querySelector('textarea') as HTMLTextAreaElement, '补卡表单改版测试')
    // 手选链 (类型下拉后第 2 个 OaSelect: 类型/审批人 —— 班次下拉已删)
    await pickOption(1, '审批人甲')
    ;(host.querySelector('button.primary') as HTMLButtonElement).click()
    await settle()
    expect(postMock).toHaveBeenCalledTimes(1)
    const call = postMock.mock.calls[0] as unknown as [string, Record<string, unknown>]
    expect(call[0]).toBe('/approval/form/apply')
    expect(call[1].formType).toBe(13)
    const ext = JSON.parse(String(call[1].ext)) as Record<string, unknown>
    expect(ext).toEqual({
      workDate: '2026-11-10',
      stageNo: 1,
      punchedAt: '2026-11-10 18:05:00',
    })
  })

  it('时刻未选: 前端预检拦下, 不发请求', async () => {
    const { state } = mountModal()
    state.open = true
    await settle()
    await pickOption(0, '打卡补卡')
    await settle()
    ;(host.querySelector('button.primary') as HTMLButtonElement).click()
    await settle()
    expect(postMock).not.toHaveBeenCalled()
  })
})
