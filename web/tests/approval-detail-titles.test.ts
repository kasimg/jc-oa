// @vitest-environment jsdom
// v5 切片 D: 审批详情抽屉标题吃模板当前名 (样式单源) —— 金额 / 请假类型 / 资产描述字段;
// 系统件标题 (类型 / 状态 / 发起人 / 日期 / 申请事由) 与锁定业务字段 (资产编号 / 日期) 不动。
// 抽屉打开即拉 /approval/customtype (切片 D 新增调用), 桩必须下发模板行; 值仍吃单据快照。
// createApp 直挂, mock @/api/http —— 照 approval-builtin-ctrl-apply 同族形态。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, h, nextTick, reactive } from 'vue'
import type { App } from 'vue'
import ApprovalDetailDrawer from '@/components/ApprovalDetailDrawer.vue'
import { get } from '@/api/http'
import { APPROVAL_CUSTOM_TYPES, APPROVAL_TEMPLATES } from '@/data/approvalCustom'
import type { ApprovalCustomTypeRow } from '@/data/approvalCustom'

const getMock = vi.mocked(get)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

/** 模板行最小形状 (只有覆盖键有用; preset 行 = 内置型组件模板) */
function rowOf(formType: number, name: string, over: Partial<ApprovalCustomTypeRow>): ApprovalCustomTypeRow {
  return {
    id: `p${formType}`, formType, name, remark: '', enabled: true, controls: [], meta: {},
    component: null, preset: true, controlsFirst: false, launchable: true, retired: false, endRequired: false,
    ...over,
  }
}

let app: App | null = null
let host: HTMLElement
let templateRows: ApprovalCustomTypeRow[] = []

/** 假种字典读面桩 (请假类型值译名用) */
const PERSONAL_LEAVE_RAW: Record<string, unknown> = {
  code: 1, name: '事假', hasSalary: false, hasBalance: false, unit: 1, color: '',
  sortOrder: 10, isDefault: false, enabled: true, minMinutes: 60, ext: '',
}

/** 详情桩 (默认空单; 用例覆写 form 键) */
let detailShell: { rows: Record<string, unknown>, hiddenColumns: Record<string, unknown> } = { rows: {}, hiddenColumns: {} }

function detailOf(form: Record<string, unknown>): void {
  detailShell = {
    rows: {
      form: {
        id: '501', formType: 9, formTypeText: '请假', status: 1, statusText: '审批中',
        applicantName: '张三', reason: '事假半天', startDate: '2026-11-20', endDate: '2026-11-20',
        ext: '{}', ccUserIds: [], attachments: '[]', createdAt: '2026-11-20 09:00:00',
        ...form,
      },
      steps: [],
    },
    hiddenColumns: {},
  }
}

function stubGet(): void {
  getMock.mockImplementation((path: string) => {
    if (path.startsWith('/approval/customtype')) return Promise.resolve(ok({ rows: templateRows, hiddenColumns: {} }))
    if (path.startsWith('/attendance/leave-types')) {
      return Promise.resolve(ok({ rows: { rows: [PERSONAL_LEAVE_RAW] }, hiddenColumns: {} }))
    }
    if (path.startsWith('/approval/candidates')) return Promise.resolve(ok({ rows: [], hiddenColumns: {} }))
    if (path.startsWith('/approval/detail')) return Promise.resolve(ok(detailShell))
    return Promise.resolve(ok({ rows: [], hiddenColumns: {} }))
  })
}

/** 挂载抽屉 (open 由 false 翻 true 驱动打开钩子) */
function mountDrawer(): { state: { open: boolean } } {
  const state = reactive({ open: false })
  app = createApp({
    render: () => h(ApprovalDetailDrawer, {
      formId: '501',
      canReview: false,
      canUndo: false,
      open: state.open,
      'onUpdate:open': (v: boolean) => { state.open = v },
    }),
  })
  app.mount(host)
  return { state }
}

async function openIt(state: { open: boolean }): Promise<void> {
  state.open = true
  await nextTick()
  await vi.advanceTimersByTimeAsync(120)
}

/** 抽屉内全部键值标题 (.text-ink-3) 词面 */
const titles = (): string[] =>
  [...host.querySelectorAll('.text-ink-3')].map((e) => (e.textContent ?? '').trim())
const titleCount = (t: string): number => titles().filter((x) => x === t).length
/** 标题后的值 (标题块与值块同父相邻) */
function kvValue(t: string): string | null {
  for (const e of host.querySelectorAll('.text-ink-3')) {
    if ((e.textContent ?? '').trim() === t) return (e.nextElementSibling?.textContent ?? '').trim()
  }
  return null
}

beforeEach(() => {
  vi.useFakeTimers()
  getMock.mockReset()
  templateRows = []
  detailShell = { rows: {}, hiddenColumns: {} }
  stubGet()
  Object.keys(APPROVAL_TEMPLATES).forEach((k) => delete APPROVAL_TEMPLATES[k])
  Object.keys(APPROVAL_CUSTOM_TYPES).forEach((k) => delete APPROVAL_CUSTOM_TYPES[k])
  host = document.createElement('div')
  document.body.appendChild(host)
})

afterEach(() => {
  app?.unmount()
  app = null
  host.remove()
  vi.useRealTimers()
})

describe('详情抽屉 · 请假类型标题', () => {
  it('设计器改「请假类型」为「假期名称」: 标题随模板名, 值仍吃单据快照', async () => {
    templateRows = [rowOf(9, '请假', {
      component: 'leave', endRequired: true,
      meta: { leaveType: { name: '假期名称', required: false, hint: '', content: '' } },
    })]
    detailOf({ formType: 9, leaveType: 1 })
    const { state } = mountDrawer()
    await openIt(state)
    expect(titleCount('假期名称')).toBe(1)
    expect(kvValue('假期名称')).toBe('事假')
    expect(titleCount('假种')).toBe(0)
  })

  it('模板无 leaveType 设置: 回退默认「请假类型」(旧「假种」词退役)', async () => {
    templateRows = [rowOf(9, '请假', { component: 'leave', endRequired: true })]
    detailOf({ formType: 9, leaveType: 1 })
    const { state } = mountDrawer()
    await openIt(state)
    expect(titleCount('请假类型')).toBe(1)
    expect(titleCount('假种')).toBe(0)
  })
})

describe('详情抽屉 · 资产描述字段标题 (43 维修)', () => {
  it('故障/厂商/费用标题随模板名; 系统与锁定行不动', async () => {
    templateRows = [rowOf(43, '物品维修', {
      component: 'assetRepair',
      meta: {
        fault: { name: '故障现象', required: false, hint: '', content: '' },
        vendor: { name: '维修商', required: false, hint: '', content: '' },
        fee: { name: '预估费用', required: false, hint: '', content: '' },
      },
    })]
    detailOf({
      formType: 43, reason: '设备故障',
      ext: JSON.stringify({
        asset: 'AL01', fault: '无法开机', sentOn: '2026-11-20', vendor: '张三维修', fee: '120',
      }),
    })
    const { state } = mountDrawer()
    await openIt(state)
    expect(kvValue('故障现象')).toBe('无法开机')
    expect(kvValue('维修商')).toBe('张三维修')
    expect(kvValue('预估费用')).toBe('120')
    expect(kvValue('送修日期')).toBe('2026-11-20')
    expect(titleCount('送修日期')).toBe(1)
    expect(titleCount('资产编号')).toBe(1)
    // 旧写死词面全被模板名替代 (只标题; 值不变)
    expect(titleCount('故障描述')).toBe(0)
    expect(titleCount('送修厂商')).toBe(0)
    expect(titleCount('费用预估（元）')).toBe(0)
  })
})

describe('详情抽屉 · 金额标题', () => {
  it('自定义型 2002 模板金额控件改名: 标题「费用金额」', async () => {
    templateRows = [rowOf(2002, '采购申请', {
      controls: ['amount', 'text'],
      meta: {
        amount: { name: '费用金额', required: true, hint: '填总价', content: '' },
        text: { name: '备注', required: false, hint: '', content: '' },
      },
    })]
    detailOf({ formType: 2002, formTypeText: '采购申请', amount: 88 })
    const { state } = mountDrawer()
    await openIt(state)
    expect(titleCount('费用金额')).toBe(1)
    expect(kvValue('费用金额')).toBe('88 元')
    expect(titleCount('金额')).toBe(0)
  })

  it('内置型 103 顶层金额: 标题仍「金额」', async () => {
    detailOf({ formType: 103, formTypeText: '报销', amount: 66 })
    const { state } = mountDrawer()
    await openIt(state)
    expect(titleCount('金额')).toBe(1)
    expect(kvValue('金额')).toBe('66 元')
  })
})

describe('详情抽屉 · 系统件标题', () => {
  it('类型/状态/发起人/日期/申请事由标题不受模板名影响', async () => {
    templateRows = [rowOf(9, '请假', {
      component: 'leave', endRequired: true,
      meta: { leaveType: { name: '假期名称', required: false, hint: '', content: '' } },
    })]
    detailOf({ formType: 9, leaveType: 1, applicantName: '张三', reason: '事假半天' })
    const { state } = mountDrawer()
    await openIt(state)
    for (const t of ['类型', '状态', '发起人', '日期', '申请事由']) expect(titleCount(t)).toBe(1)
    expect(kvValue('类型')).toBe('请假')
    expect(kvValue('申请事由')).toBe('事假半天')
  })
})