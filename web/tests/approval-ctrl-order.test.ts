// @vitest-environment jsdom
// 审批控件排序刀 (2026-11-16) 渲染面钉:
// ① ApprovalCustomCtrlFields 单序列表 —— 说明文字不再恒排尾, 按控件序混排 (存量老谎的反例);
// ② 画布: 控件卡 / 业务字段组块统一拖拽排序 (拖拽排序刀同日取代 ↑↓ 按钮) —— 拖卡只换卡序,
//    拖字段组到区头/区尾翻 controlsFirst 并进保存载荷;
// ③ 发起弹窗按模板 controlsFirst 前/后两处渲染 (消费端未动)。
// createApp 直挂 (仓内无 @vue/test-utils), mock @/api/http —— 照 approval-form-canvas-amount 同族形态。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, h, nextTick, reactive } from 'vue'
import type { App } from 'vue'
import { get, post } from '@/api/http'
import ApprovalApplyModal from '@/components/ApprovalApplyModal.vue'
import ApprovalCustomCtrlFields from '@/components/ApprovalCustomCtrlFields.vue'
import ApprovalFormCanvas from '@/components/ApprovalFormCanvas.vue'
import { vOaTip } from '@/components/oaTip'
import { APPROVAL_CUSTOM_TYPES, APPROVAL_TEMPLATES } from '@/data/approvalCustom'
import { toasts } from '@/stores/toast'
import type { ApprovalCustomTypeRow } from '@/data/approval'

let app: App | null = null
let host: HTMLElement

/** 说明文字 + 单行输入两块 (控件序由各用例给) */
const META: ApprovalCustomTypeRow['meta'] = {
  note: { name: '须知', required: false, hint: '', content: '本单须提前三天提交' },
  text: { name: '同行人', required: false, hint: '', content: '' },
}

/** 绑 trip 组件的模板行 (字段组块 = 「业务组件 · 出差」, 可整体越过) */
function tripTemplate(controls: string[], controlsFirst = false): ApprovalCustomTypeRow {
  return {
    id: '9', formType: 11, name: '出差模板', remark: '', enabled: true,
    controls, meta: META, component: 'trip', preset: true, controlsFirst,
    launchable: true, retired: false, endRequired: true,
    fields: [{ key: 'place', name: '地点', renameable: true, requiredLocked: false, input: true }],
  }
}

async function mountCanvas(template: ApprovalCustomTypeRow): Promise<void> {
  app = createApp({ render: () => h(ApprovalFormCanvas, { template }) })
  app.directive('oaTip', vOaTip) // 手柄提示走全站指令 (main.ts 全局注册; 测试壳补同一处)
  app.mount(host)
  await nextTick()
}

async function mountCtrlFields(controls: string[]): Promise<void> {
  app = createApp({
    render: () => h(ApprovalCustomCtrlFields, { controls, meta: META, values: reactive({}) }),
  })
  app.directive('oaTip', vOaTip)
  app.mount(host)
  await nextTick()
}

/** DOM 文本里的出现位置 (顺序断言用; -1 = 没渲染) */
const at = (needle: string): number => (host.textContent ?? '').indexOf(needle)

/** 画布可拖行 (渲染序: 字段组块 + 控件卡) */
const dragRows = (): HTMLElement[] => [...host.querySelectorAll<HTMLElement>('[data-drag-row]')]

/**
 * 拖第 from 行到行高坐标 y 处松手 (jsdom 无布局: 行 rect 按渲染序 mock 成 40px 竖排)。
 * 手势走手柄 pointerdown + window pointerup, 与用户操作同路径。
 */
async function dragRow(from: number, y: number): Promise<void> {
  const rows = dragRows()
  rows.forEach((r, i) => { r.getBoundingClientRect = () => new DOMRect(0, i * 40, 200, 40) })
  const handle = rows[from]?.querySelector<HTMLElement>('[data-test="drag-handle"]')
  expect(handle, `第 ${from} 行没有拖拽手柄`).toBeTruthy()
  handle!.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, button: 0 }))
  window.dispatchEvent(new PointerEvent('pointerup', { clientY: y }))
  await nextTick()
}

beforeEach(() => {
  toasts.splice(0, toasts.length)
  vi.mocked(post).mockReset()
  host = document.createElement('div')
  document.body.appendChild(host)
})

afterEach(() => {
  app?.unmount()
  app = null
  host.remove()
  toasts.splice(0, toasts.length)
})

describe('发起页控件区 · 单序混排 (说明文字不再恒最后)', () => {
  it('controls=[text, note]: 输入行在前, 说明块在后', async () => {
    await mountCtrlFields(['text', 'note'])
    expect(at('同行人')).toBeGreaterThanOrEqual(0)
    expect(at('本单须提前三天提交')).toBeGreaterThan(at('同行人'))
  })

  it('controls=[note, text]: 说明块在前, 输入行在后', async () => {
    await mountCtrlFields(['note', 'text'])
    expect(at('本单须提前三天提交')).toBeGreaterThanOrEqual(0)
    expect(at('同行人')).toBeGreaterThan(at('本单须提前三天提交'))
  })
})

describe('表单画布 · 拖拽排序', () => {
  it('controlsFirst=false: 字段组在上、控件卡在下 (说明文字卡按控件序在前)', async () => {
    await mountCanvas(tripTemplate(['note', 'text']))
    expect(at('业务组件 · 出差')).toBeGreaterThanOrEqual(0)
    expect(at('业务组件 · 出差')).toBeLessThan(at('须知'))
    // 控件区内部仍按 controls 序: 说明卡在输入卡之前
    expect(at('须知')).toBeLessThan(at('同行人'))
  })

  it('拖字段组块到区尾: 换到控件区之后, 保存载荷 controlsFirst=true', async () => {
    vi.mocked(post).mockResolvedValue({ code: 'OK', message: 'ok', data: {} })
    await mountCanvas(tripTemplate(['note', 'text']))
    // 行序 = [字段组, 须知, 同行人], 拖到末行中点之下 = 区尾
    await dragRow(0, 200)
    expect(at('须知')).toBeLessThan(at('业务组件 · 出差'))
    const saveBtn = Array.from(host.querySelectorAll('button'))
      .find((b) => (b.textContent ?? '').includes('保存表单设计'))
    saveBtn?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await new Promise((r) => setTimeout(r, 0))
    const call = vi.mocked(post).mock.calls.find((c) => c[0] === '/approval/customtype/save')
    expect(call, '保存请求已发出').toBeTruthy()
    expect((call![1] as { controlsFirst?: boolean }).controlsFirst).toBe(true)
  })

  it('controlsFirst=true: 控件卡在字段组之前, 拖字段组到区头换回', async () => {
    await mountCanvas(tripTemplate(['note', 'text'], true))
    expect(at('须知')).toBeGreaterThanOrEqual(0)
    expect(at('须知')).toBeLessThan(at('业务组件 · 出差'))
    // 行序 = [须知, 同行人, 字段组], 拖到首行中点之上 = 区头
    await dragRow(2, 10)
    expect(at('业务组件 · 出差')).toBeLessThan(at('须知'))
  })

  it('拖控件卡: 只换卡序, 不动字段组位置', async () => {
    await mountCanvas(tripTemplate(['note', 'text']))
    expect(at('须知')).toBeLessThan(at('同行人'))
    // 行序 = [字段组, 须知, 同行人]; 拖「须知」到末行中点之下
    await dragRow(1, 200)
    expect(at('同行人')).toBeLessThan(at('须知'))
    expect(at('业务组件 · 出差')).toBeLessThan(at('同行人'))
  })

  it('控件卡拖到字段组另一侧: clamp 在控件区边界, 字段组不动', async () => {
    await mountCanvas(tripTemplate(['note', 'text']))
    // 行序 = [字段组, 须知, 同行人]; 拖「同行人」到首行中点之上 (= 组之前)
    await dragRow(2, 10)
    expect(at('业务组件 · 出差')).toBeLessThan(at('同行人'))
    // 越界落点收进控件区头 = 卡序换到首位, 组仍在最前
    expect(at('同行人')).toBeLessThan(at('须知'))
  })

  it('无业务字段组的纯自定义型: 只有控件卡行, 无字段组块', async () => {
    await mountCanvas({
      ...tripTemplate(['note', 'text']), component: null, fields: [], preset: false,
    })
    expect(dragRows()).toHaveLength(2)
    expect(at('业务组件 · 出差')).toBeLessThan(0)
  })

  it('空控件区: 只有一个可拖行, 拖它不回调, 保存载荷 controlsFirst=false', async () => {
    vi.mocked(post).mockResolvedValue({ code: 'OK', message: 'ok', data: {} })
    await mountCanvas(tripTemplate([]))
    // 全列只有字段组一行 → 落位恒 = 原位 → 拖拽契约本身就不回调 (useDragSort 单测钉同一条)
    await dragRow(0, 200)
    expect(at('业务组件 · 出差')).toBeGreaterThanOrEqual(0)
    const saveBtn = Array.from(host.querySelectorAll('button'))
      .find((b) => (b.textContent ?? '').includes('保存表单设计'))
    saveBtn?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await new Promise((r) => setTimeout(r, 0))
    const call = vi.mocked(post).mock.calls.find((c) => c[0] === '/approval/customtype/save')
    expect((call?.[1] as { controlsFirst?: boolean } | undefined)?.controlsFirst).toBe(false)
  })
})

describe('发起弹窗 · 控件区随模板 controlsFirst 前/后两处渲染', () => {
  /** 内置 11 出差模板 (有字段族: 起止日期 + 地点), 控件 = 说明 + 单行输入 */
  const TRIP_ROW: ApprovalCustomTypeRow = {
    id: 'p11', formType: 11, name: '出差', remark: '', enabled: true,
    controls: ['note', 'text'], meta: META, component: 'trip', preset: true,
    controlsFirst: false, fields: [], launchable: true, retired: false, endRequired: true,
  }

  async function mountModal(): Promise<{ open: boolean }> {
    const state = reactive({ open: false })
    app = createApp({
      render: () => h(ApprovalApplyModal, {
        open: state.open,
        'onUpdate:open': (v: boolean) => { state.open = v },
      }),
    })
    app.mount(host)
    await nextTick()
    state.open = true
    await nextTick()
    await vi.advanceTimersByTimeAsync(120)
    // 选「出差」(D7 下拉只显示流程名, 无来源前缀)
    const box = host.querySelector('.oas')
    box?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    const popId = box?.getAttribute('aria-controls')
    const pop = popId ? document.getElementById(popId) : null
    const opt = [...(pop?.querySelectorAll('.oa-opt') ?? [])].find((o) => (o.textContent ?? '').trim() === '出差')
    opt?.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await nextTick()
    return state
  }

  beforeEach(() => {
    vi.useFakeTimers()
    Object.keys(APPROVAL_TEMPLATES).forEach((k) => delete APPROVAL_TEMPLATES[k])
    Object.keys(APPROVAL_CUSTOM_TYPES).forEach((k) => delete APPROVAL_CUSTOM_TYPES[k])
    vi.mocked(get).mockImplementation((path: string) => Promise.resolve(
      path.startsWith('/approval/customtype')
        ? { code: 'OK', message: 'ok', data: { rows: [TRIP_ROW], hiddenColumns: {} } }
        : { code: 'OK', message: 'ok', data: { rows: [], hiddenColumns: {} } },
    ))
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('controlsFirst=false (存量口径): 字段组在上, 控件区在下', async () => {
    await mountModal()
    expect(at('开始时间')).toBeGreaterThanOrEqual(0)
    expect(at('同行人')).toBeGreaterThan(at('开始时间'))
  })

  it('controlsFirst=true: 控件区在上 (说明 → 输入), 字段组在下', async () => {
    vi.mocked(get).mockImplementation((path: string) => Promise.resolve(
      path.startsWith('/approval/customtype')
        ? {
            code: 'OK', message: 'ok',
            data: { rows: [{ ...TRIP_ROW, controlsFirst: true }], hiddenColumns: {} },
          }
        : { code: 'OK', message: 'ok', data: { rows: [], hiddenColumns: {} } },
    ))
    await mountModal()
    expect(at('本单须提前三天提交')).toBeGreaterThanOrEqual(0)
    expect(at('本单须提前三天提交')).toBeLessThan(at('同行人'))
    expect(at('同行人')).toBeLessThan(at('开始时间'))
  })
})
