// @vitest-environment jsdom
// 工单 03 · ApprovalApplyModal ADR 0025 预设 1（人事紫顶栏 + 共享分组卡/短单无头卡 + 零凭证栅格 + 报错分工）行为测试
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, h, nextTick, reactive } from 'vue'
import type { App } from 'vue'
import ApprovalApplyModal from '@/components/ApprovalApplyModal.vue'
import { get, post } from '@/api/http'
import { APPROVAL_CUSTOM_TYPES, APPROVAL_FLOW_DEFS } from '@/data/approval'
import { DICT_ROWS } from '@/data/system'
import { clearToasts, toasts } from '@/stores/toast'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

const REIM_CUSTOM_ROW = {
  id: '20', formType: 2010, name: '费用报销测试', remark: '', enabled: true,
  controls: ['dictPick#1', 'amount', 'date', 'attach', 'lines'],
  meta: {
    'dictPick#1': { name: '费用类别', required: true, hint: '', content: '', dictType: 'test_reim_cat' },
    amount: { name: '报销金额', required: true, hint: '填写含税总额', content: '' },
    date: { name: '发生日期', required: true, hint: '', content: '' },
    attach: { name: '发票附件', required: true, hint: '', content: '', maxFiles: 3 },
    lines: {
      name: '报销明细',
      required: false,
      hint: '',
      content: '',
      children: [{ key: 'text', name: '摘要', required: false }],
    },
  },
  component: null, preset: false, launchable: true, endRequired: false,
}

const PRESET_ROW = {
  id: 'p1', formType: 1, name: '录用', remark: '', enabled: true,
  controls: [], meta: {}, component: 'hire', preset: true, launchable: true, endRequired: false,
}

let app: App | null = null
let host: HTMLElement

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

function getCardByTitle(title: string): HTMLElement | undefined {
  return [...host.querySelectorAll<HTMLElement>('section[data-card-tone="section"]')]
    .find((c) => c.querySelector('[role="button"]')?.textContent?.includes(title))
}

function popOf(box: Element | null | undefined): Element | null {
  const id = box?.getAttribute('aria-controls')
  return id ? document.getElementById(id) : null
}

async function pickTypeByName(name: string): Promise<void> {
  const box = host.querySelector('.oas')
  box?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await nextTick()
  const opt = [...(popOf(box)?.querySelectorAll('.oa-opt') ?? [])]
    .find((o) => (o.textContent ?? '').trim() === name)
  expect(opt, `未找到类型选项: ${name}`).toBeTruthy()
  opt!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
  await nextTick()
}

beforeEach(() => {
  vi.useFakeTimers()
  clearToasts()
  getMock.mockReset()
  postMock.mockReset()
  Object.keys(APPROVAL_CUSTOM_TYPES).forEach((k) => delete APPROVAL_CUSTOM_TYPES[k])
  Object.keys(APPROVAL_FLOW_DEFS).forEach((k) => delete APPROVAL_FLOW_DEFS[k])
  DICT_ROWS.splice(0, DICT_ROWS.length, {
    id: 'd1',
    code: 'test_reim_cat',
    name: '报销类别',
    values: ['差旅', '办公', '招待'],
    enabled: true,
    sys: false,
  } as never)
  getMock.mockImplementation((path: string) => {
    if (path.startsWith('/approval/customtype')) {
      return Promise.resolve(ok({ rows: [PRESET_ROW, REIM_CUSTOM_ROW], hiddenColumns: {} }))
    }
    if (path.startsWith('/approval/flowdef')) {
      return Promise.resolve(ok({ rows: null, hiddenColumns: {} }))
    }
    return Promise.resolve(ok({ rows: [], hiddenColumns: {} }))
  })
  host = document.createElement('div')
  document.body.appendChild(host)
})

afterEach(() => {
  app?.unmount()
  app = null
  host.remove()
  vi.useRealTimers()
})

describe('ApprovalApplyModal · ADR 0025 预设 1 行为测试', () => {
  it('人事紫顶栏 + 彻底脱离凭证栅格 + 共享分组卡依次轮取有序色盘 + 保留自定义控件交互', async () => {
    const { state } = mountModal()
    state.open = true
    await nextTick()
    await vi.advanceTimersByTimeAsync(50)

    const panel = host.querySelector<HTMLElement>('[role="dialog"] .sd-print-surface')!
    expect(panel.getAttribute('data-module-color')).toBe('hr')

    // 彻底脱离凭证栅格三组件
    expect(host.querySelector('.oa-vgrid')).toBeNull()
    expect(host.querySelector('.oa-vcell')).toBeNull()
    expect(host.querySelector('.oa-vsec')).toBeNull()

    const cards = [...host.querySelectorAll<HTMLElement>('section[data-card-tone="section"]')]
    expect(cards.length).toBe(2)
    expect(cards.map((c) => c.getAttribute('data-palette-key'))).toEqual(['hr', 'system'])
    expect(getCardByTitle('单据信息')).toBeTruthy()
    expect(getCardByTitle('审批流程')).toBeTruthy()

    await pickTypeByName(REIM_CUSTOM_ROW.name)
    await vi.advanceTimersByTimeAsync(50)

    // 金额控件: OaNumberField 带 ¥ 前缀 + 右对齐等宽字体
    expect(host.querySelector('.oanf-pre')?.textContent).toBe('¥')
    const numInp = host.querySelector<HTMLInputElement>('.oanf-inp')!
    expect(numInp.classList.contains('tabular-nums')).toBe(true)
    expect(numInp.classList.contains('text-right')).toBe(true)

    // 短枚举 dictPick (3项): 分段器 OaChoiceField layout="segmented"
    const segBtns = host.querySelectorAll<HTMLButtonElement>('button.oa-seg-btn')
    expect(segBtns.length).toBe(3)
    segBtns[1]!.click()
    await nextTick()
    expect(segBtns[1]!.getAttribute('aria-checked')).toBe('true')

    // 附件控件与动态明细行保留
    expect(host.querySelector('.attach-picker')).not.toBeNull()
    expect(host.textContent).toContain('报销明细')
  })

  it('校验失败: 字段下方红字 + 收起卡头红标 + 自动展开首错 + 底栏摘要 + 不弹 toast + 二次打开重置', async () => {
    const { state } = mountModal()
    state.open = true
    await nextTick()
    await vi.advanceTimersByTimeAsync(50)

    await pickTypeByName(REIM_CUSTOM_ROW.name)
    await vi.advanceTimersByTimeAsync(50)

    // 先填入金额，验证提交失败后输入不丢失
    const numInp = host.querySelector<HTMLInputElement>('.oanf-inp')!
    numInp.value = '350.5'
    numInp.dispatchEvent(new Event('input'))
    await nextTick()

    // 手动收起「单据信息」分组，提交后应自动展开并聚焦
    const baseCard = getCardByTitle('单据信息')!
    const baseHeader = baseCard.querySelector<HTMLElement>('[role="button"]')!
    baseHeader.click()
    await nextTick()
    expect(baseHeader.getAttribute('aria-expanded')).toBe('false')

    const submitBtn = host.querySelector<HTMLButtonElement>('button.primary')!
    submitBtn.click()
    await nextTick()
    await vi.advanceTimersByTimeAsync(50)

    expect(state.open).toBe(true)
    expect(postMock).not.toHaveBeenCalled()
    expect(toasts.length).toBe(0)
    // 首错分组自动展开
    expect(baseHeader.getAttribute('aria-expanded')).toBe('true')
    // 字段下方红字与 data-error
    const errFields = host.querySelectorAll('[data-error="true"]')
    expect(errFields.length).toBeGreaterThanOrEqual(2)
    expect(host.querySelectorAll('.oa-field-error').length).toBeGreaterThanOrEqual(2)
    // 底栏 #footer-hint 首错摘要
    expect(host.textContent).toContain('必填')
    // 已填金额保留
    expect(host.querySelector<HTMLInputElement>('.oanf-inp')!.value).toBe('350.5')

    // 点选分段器后清除对应字段报错
    host.querySelectorAll<HTMLButtonElement>('button.oa-seg-btn')[0]!.click()
    await nextTick()
    const catField = [...host.querySelectorAll('.min-w-0')]
      .find((c) => c.querySelector('.oa-seg'))!
    expect(catField.getAttribute('data-error')).toBeNull()

    // 关闭后二次打开: 表单重置、报错清零
    state.open = false
    await nextTick()
    state.open = true
    await nextTick()
    await vi.advanceTimersByTimeAsync(50)
    expect(host.querySelectorAll('[data-error="true"]').length).toBe(0)
    expect(host.querySelector<HTMLInputElement>('.oanf-inp')).toBeNull()
  })

  it('短单（无流程选人区）自动使用无头细灰框白卡，校验失败仍标注字段红字且不弹 toast', async () => {
    const AUTO_TYPE = {
      ...REIM_CUSTOM_ROW,
      id: '21',
      formType: 2011,
      name: '自动链报销测试',
      controls: ['dictPick#1', 'amount', 'date'],
    }
    const AUTO_FLOW = {
      id: 'f1',
      formType: 2011,
      enabled: true,
      tree: JSON.stringify({ type: 'start', child: { type: 'cc', users: ['u1'], child: null } }),
      singleNodes: [],
      approverUserIds: null,
      choiceUserIds: null,
      ccUserIds: null,
    }
    getMock.mockImplementation((path: string) => {
      if (path.startsWith('/approval/customtype')) {
        return Promise.resolve(ok({ rows: [PRESET_ROW, AUTO_TYPE], hiddenColumns: {} }))
      }
      if (path.startsWith('/approval/flowdef')) {
        if (path.includes('2011')) {
          return Promise.resolve(ok({ rows: { def: AUTO_FLOW }, hiddenColumns: {} }))
        }
        return Promise.resolve(ok({ rows: null, hiddenColumns: {} }))
      }
      return Promise.resolve(ok({ rows: [], hiddenColumns: {} }))
    })
    const { state } = mountModal()
    state.open = true
    await nextTick()
    await vi.advanceTimersByTimeAsync(50)

    await pickTypeByName(AUTO_TYPE.name)
    await vi.advanceTimersByTimeAsync(50)

    // 短单仅 1 张无头细框白卡
    const cards = [...host.querySelectorAll<HTMLElement>('section[data-card-tone="section"]')]
    expect(cards.length).toBe(1)
    expect(cards[0]!.getAttribute('data-palette-key')).toBeNull()
    expect(cards[0]!.querySelector('[role="button"][aria-expanded]')).toBeNull()

    // 仅填金额, 缺必填的费用类别和发生日期
    const numInp = host.querySelector<HTMLInputElement>('.oanf-inp')!
    numInp.value = '88'
    numInp.dispatchEvent(new Event('input'))
    await nextTick()

    const submitBtn = host.querySelector<HTMLButtonElement>('button.primary')!
    submitBtn.click()
    await nextTick()
    await vi.advanceTimersByTimeAsync(50)

    expect(state.open).toBe(true)
    expect(postMock).not.toHaveBeenCalled()
    expect(toasts.length).toBe(0)
    expect(host.querySelectorAll('[data-error="true"]').length).toBe(2)
    expect(host.querySelectorAll('.oa-field-error').length).toBe(2)
    expect(host.querySelector<HTMLInputElement>('.oanf-inp')!.value).toBe('88')
  })
})
