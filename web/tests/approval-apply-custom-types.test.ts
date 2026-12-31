// @vitest-environment jsdom
// 发起弹窗·自定义类型台账接线 (2026-11-12 修复, 数据链路定律②): 弹窗打开即拉
// /approval/customtype —— 双缓存只被审批中心 boot 与设计页灌装, 员工中心/资产页入口
// 打开发起抽屉时缓存为空, 下拉自定义段恒空; 弹窗自身必须自拉 (flowDefs 码表吃同缓存,
// 串行保证自定义型定义同轮到位)。createApp 直挂 (仓内无 @vue/test-utils), mock @/api/http。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, h, nextTick, reactive } from 'vue'
import type { App } from 'vue'
import ApprovalApplyModal from '@/components/ApprovalApplyModal.vue'
import { get } from '@/api/http'
import { APPROVAL_CUSTOM_TYPES } from '@/data/approvalCustom'

const getMock = vi.mocked(get)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

const CUSTOM_ROW = {
  id: '9', formType: 2001, name: '合同会签', remark: '', enabled: true,
  controls: ['amount'], meta: {}, component: null, preset: false, launchable: true, endRequired: false,
}
/** v5 切片 A 行: 金额并入控件区 (text 申请事由在前, 金额必填带提示) */
const CUSTOM_FIELDS_ROW = {
  id: '10', formType: 2002, name: '费用申请', remark: '', enabled: true,
  controls: ['text', 'amount'],
  meta: {
    text: { name: '申请事由', required: false, hint: '', content: '' },
    amount: { name: '费用金额', required: true, hint: '用于审批分档', content: '' },
  },
  component: null, preset: false, launchable: true, endRequired: false,
}
/** 内置预设行 (发起清单 source = customtype 下发行; 内置段词面也由库驱动) */
const PRESET_ROW = {
  id: 'p1', formType: 1, name: '录用', remark: '', enabled: true,
  controls: [], meta: {}, component: 'hire', preset: true, launchable: true, endRequired: false,
}

let app: App | null = null
let host: HTMLElement

function stubGet(): void {
  getMock.mockImplementation((path: string) => {
    if (path.startsWith('/approval/customtype')) return Promise.resolve(ok({ rows: [PRESET_ROW, CUSTOM_ROW], hiddenColumns: {} }))
    if (path.startsWith('/approval/flowdef')) return Promise.resolve(ok({ rows: null, hiddenColumns: {} }))
    return Promise.resolve(ok({ rows: [], hiddenColumns: {} }))
  })
}

function customTypeCalls(): string[] {
  return getMock.mock.calls.map((c) => String(c[0])).filter((p) => p.startsWith('/approval/customtype'))
}

/** 挂载弹窗 (单组件定义, vue/one-component-per-file); 返回 open 态驱动 */
function mountModal(props: Record<string, unknown> = {}): { state: { open: boolean } } {
  const state = reactive({ open: false })
  app = createApp({
    render: () => h(ApprovalApplyModal, {
      ...props,
      open: state.open,
      'onUpdate:open': (v: boolean) => { state.open = v },
    }),
  })
  app.mount(host)
  return { state }
}

function popOf(box: Element | null | undefined): Element | null {
  const id = box?.getAttribute('aria-controls')
  return id ? document.getElementById(id) : null
}

beforeEach(() => {
  vi.useFakeTimers()
  getMock.mockReset()
  stubGet()
  Object.keys(APPROVAL_CUSTOM_TYPES).forEach((k) => delete APPROVAL_CUSTOM_TYPES[k])
  host = document.createElement('div')
  document.body.appendChild(host)
})

afterEach(() => {
  app?.unmount()
  app = null
  host.remove()
  Object.keys(APPROVAL_CUSTOM_TYPES).forEach((k) => delete APPROVAL_CUSTOM_TYPES[k])
})

describe('发起弹窗 · 自定义类型台账接线', () => {
  it('弹窗打开即拉 /approval/customtype, 下拉面板展开见自定义段 (不经审批中心 boot)', async () => {
    const { state } = mountModal()
    await nextTick()
    expect(customTypeCalls()).toEqual([])
    state.open = true
    await nextTick()
    await vi.advanceTimersByTimeAsync(50)
    expect(customTypeCalls().length).toBeGreaterThan(0)
    // 用户点开类型下拉 (OaSelect 壳点击开面板, 面板渲染全部选项词面; D7 无来源前缀)
    const box = host.querySelector('.oas')
    box?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(popOf(box)?.textContent).toContain('合同会签')
  })

  it('customtype 拉取失败静默降级: 发起清单无行 (清单单源 = 该端点), 不挡弹窗打开', async () => {
    getMock.mockImplementation((path: string) => {
      if (path.startsWith('/approval/customtype')) return Promise.reject(new Error('网络抖动'))
      if (path.startsWith('/approval/flowdef')) return Promise.resolve(ok({ rows: null, hiddenColumns: {} }))
      return Promise.resolve(ok({ rows: [], hiddenColumns: {} }))
    })
    const { state } = mountModal()
    state.open = true
    await nextTick()
    await vi.advanceTimersByTimeAsync(50)
    // 类型默认未选, 下拉展开见空态 (发起清单完全由 customtype 行驱动, 无行 = 无选项)
    const box = host.querySelector('.oas')
    box?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    const popText = popOf(box)?.textContent ?? ''
    expect(popText).toContain('暂无可选项')
    expect(popText).not.toContain('合同会签')
  })
})

describe('发起弹窗 · 审批类型默认未选', () => {
  it('打开不预选任何类型 (占位词面), 不是写死请假', async () => {
    const { state } = mountModal()
    state.open = true
    await nextTick()
    await vi.advanceTimersByTimeAsync(50)
    // 类型没选 = OaSelect 走 placeholder, 不落幕显示第一个流程名
    const typeSelect = host.querySelector('.oas')
    expect(typeSelect?.textContent ?? '').not.toContain('录用')
    expect(typeSelect?.querySelector('.oas-inp')?.getAttribute('placeholder')).toBe('请选择')
  })

  it('清空类型回未选: 不显示 0, 也不落到别的型', async () => {
    const { state } = mountModal()
    state.open = true
    await nextTick()
    await vi.advanceTimersByTimeAsync(50)
    // 先选一个型 (随便点面板第一项), 再用组件自带 ❌ 清空
    const box = host.querySelector('.oas')
    box?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    popOf(box)?.querySelector('.oa-opt')?.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await nextTick()
    expect(host.querySelector('.oas')?.textContent).toContain('录用')
    host.querySelector('.oas-x')?.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await nextTick()
    expect(host.querySelector('.oas')?.textContent ?? '').not.toContain('0')
    expect(host.querySelector('.oas-inp')?.getAttribute('placeholder')).toBe('请选择')
  })
})

describe('发起弹窗 · 自定义型全去预设 (2026-11-12)', () => {
  /** 点类型下拉选第 idx 项 (内置段在前, 自定义段在后; D7 词面只有流程名, 按行名定位自定义段) */
  async function pickType(idx: number): Promise<void> {
    const box = host.querySelector('.oas')
    box?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    const opts = [...(popOf(box)?.querySelectorAll('.oa-opt') ?? [])]
    const custom = opts.findIndex((o) => (o.textContent ?? '').trim() === CUSTOM_ROW.name)
    opts[custom < 0 ? idx : custom + idx]?.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await nextTick()
  }
  const hasLabel = (t: string): boolean =>
    [...host.querySelectorAll('label')].some((l) => (l.textContent ?? '').includes(t))

  it('自定义型: 不出开始/结束日期与申请事由 (要什么在模板里配)', async () => {
    const { state } = mountModal()
    state.open = true
    await nextTick()
    await vi.advanceTimersByTimeAsync(50)
    await pickType(0)
    expect(host.textContent).toContain('合同会签')
    expect(hasLabel('开始日期')).toBe(false)
    expect(hasLabel('结束日期')).toBe(false)
    expect(hasLabel('申请事由')).toBe(false)
  })

  it('内置型: 起止日期/申请事由照旧都在', async () => {
    const { state } = mountModal()
    state.open = true
    await nextTick()
    await vi.advanceTimersByTimeAsync(50)
    // 内置段第一项 (自定义段之前)
    const box = host.querySelector('.oas')
    box?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    popOf(box)?.querySelector('.oa-opt')?.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await nextTick()
    expect(host.textContent).toContain('录用')
    expect(hasLabel('开始日期')).toBe(true)
    expect(hasLabel('申请事由')).toBe(true)
  })

  it('自定义型未配 attach 控件: 不出附件区 (不默认带附件)', async () => {
    const { state } = mountModal()
    state.open = true
    await nextTick()
    await vi.advanceTimersByTimeAsync(50)
    await pickType(0)
    expect(host.textContent).not.toContain('添加附件')
  })
})

describe('发起弹窗 · 金额并入控件区 (v5 切片 A)', () => {
  /** 挂自定义模板行并选型 (复用台账接线桩; 只换 customtype 返回行) */
  async function openWithRow(row: Record<string, unknown>): Promise<void> {
    getMock.mockImplementation((path: string) => {
      if (path.startsWith('/approval/customtype')) {
        return Promise.resolve(ok({ rows: [PRESET_ROW, row], hiddenColumns: {} }))
      }
      if (path.startsWith('/approval/flowdef')) return Promise.resolve(ok({ rows: null, hiddenColumns: {} }))
      return Promise.resolve(ok({ rows: [], hiddenColumns: {} }))
    })
    const { state } = mountModal()
    state.open = true
    await nextTick()
    await vi.advanceTimersByTimeAsync(50)
    const box = host.querySelector('.oas')
    box?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    const opt = [...(popOf(box)?.querySelectorAll('.oa-opt') ?? [])]
      .find((o) => (o.textContent ?? '').trim() === String(row.name))
    opt?.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await nextTick()
  }

  const labelTexts = (): string[] =>
    [...host.querySelectorAll('label')].map((l) => l.textContent ?? '')
  const numberInputs = (): HTMLInputElement[] =>
    [...host.querySelectorAll('input[type="number"]')] as HTMLInputElement[]

  it('设计器顺序/名称/必填星/提示原文进发起页: 申请事由在前, 费用金额带星', async () => {
    await openWithRow(CUSTOM_FIELDS_ROW)
    expect(host.textContent).toContain('费用申请')
    // 控件区按设计器顺序: 「申请事由」标签在「费用金额」之前
    const all = labelTexts()
    const idxReason = all.findIndex((t) => t.includes('申请事由'))
    const idxAmount = all.findIndex((t) => t.includes('费用金额'))
    expect(idxReason).toBeGreaterThan(-1)
    expect(idxAmount).toBeGreaterThan(idxReason)
    // 金额必填出星
    const amountLabel = [...host.querySelectorAll('label')]
      .find((l) => (l.textContent ?? '').includes('费用金额'))
    expect(amountLabel?.querySelector('.text-down')?.textContent).toBe('*')
    // 金额控件 = 唯一 number 输入: step 0.01 / min 0 / 灰字 = 设计器提示 / 无 maxlength
    const inputs = numberInputs()
    expect(inputs).toHaveLength(1)
    expect(inputs[0].getAttribute('step')).toBe('0.01')
    expect(inputs[0].getAttribute('min')).toBe('0')
    expect(inputs[0].getAttribute('placeholder')).toBe('用于审批分档')
    expect(inputs[0].hasAttribute('maxlength')).toBe(false)
  })

  it('金额选填未配提示: 灰字「可留空」', async () => {
    await openWithRow({
      ...CUSTOM_FIELDS_ROW,
      meta: {
        text: { name: '申请事由', required: false, hint: '', content: '' },
        amount: { name: '费用金额', required: false, hint: '', content: '' },
      },
    })
    expect(numberInputs()[0]?.getAttribute('placeholder')).toBe('可留空')
  })

  it('模板缓存未到 (customtype 拉取失败) 的存量口径: 自定义型仍出金额控件', async () => {
    getMock.mockImplementation((path: string) => {
      if (path.startsWith('/approval/customtype')) return Promise.reject(new Error('网络抖动'))
      if (path.startsWith('/approval/flowdef')) return Promise.resolve(ok({ rows: null, hiddenColumns: {} }))
      return Promise.resolve(ok({ rows: [], hiddenColumns: {} }))
    })
    const { state } = mountModal({ initialType: 2001 })
    state.open = true
    await nextTick()
    await vi.advanceTimersByTimeAsync(50)
    expect(labelTexts().some((t) => t.includes('金额'))).toBe(true)
    expect(numberInputs()).toHaveLength(1)
  })
})
