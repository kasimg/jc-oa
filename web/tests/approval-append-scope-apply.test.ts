// @vitest-environment jsdom
// 自选追加范围刀·发起侧 (切片 3; 计划 §3.1 发起侧例子表) — 钉四件事:
//   ① 审批/抄送两队列候选各按 flowdef 下发的允许集过滤, 互不串用;
//   ② 允许集 null/缺键 = 候选全量 (旧服务端/无配置, 存量零变化);
//   ③ 树上无 allowAppend 节点 = 不出选人框 (现状不变);
//   ④ 切型导致允许集收窄时清掉越界已选 (避免提交必撞 APR-1135/1136), 不限队列的已选保留。
// createApp 直挂 ApprovalApplyModal (仓内无 @vue/test-utils), mock @/api/http —— 照
// approval-patch-card-submit / approval-launch-source 同族形态。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, h, reactive } from 'vue'
import type { App } from 'vue'
import ApprovalApplyModal from '@/components/ApprovalApplyModal.vue'
import { get } from '@/api/http'
import { APPROVAL_FLOW_DEFS } from '@/data/approval'
import { APPROVAL_CUSTOM_TYPES, APPROVAL_TEMPLATES } from '@/data/approvalCustom'
import { PERSON_ACCOUNTS } from '@/data/personSource'

const getMock = vi.mocked(get)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

/** 候选三人 (在册绑定 + workStatus 1~3 才进 PERSON_ACCOUNTS) */
const USERS = [
  { id: '7', displayName: '审批甲', employeeId: '5', workStatus: 1, enabled: true },
  { id: '8', displayName: '审批乙', employeeId: '6', workStatus: 1, enabled: true },
  { id: '9', displayName: '抄送丙', employeeId: '8', workStatus: 1, enabled: true },
]

/** 四个自定义型 (发起清单只认 launchable 行, 名 = 用户起名, 测试按名选型) */
const TYPES = [
  { id: 'p2001', formType: 2001, name: '会签范围甲', remark: '', enabled: true, controls: [], meta: {}, component: null, preset: false, launchable: true, endRequired: false },
  { id: 'p2002', formType: 2002, name: '会签范围乙', remark: '', enabled: true, controls: [], meta: {}, component: null, preset: false, launchable: true, endRequired: false },
  { id: 'p2003', formType: 2003, name: '会签范围丙', remark: '', enabled: true, controls: [], meta: {}, component: null, preset: false, launchable: true, endRequired: false },
  { id: 'p2004', formType: 2004, name: '会签范围丁', remark: '', enabled: true, controls: [], meta: {}, component: null, preset: false, launchable: true, endRequired: false },
]

const TREE_BOTH = JSON.stringify([
  { kind: 'approver', mode: 'sequence', source: 'members', userIds: ['7'], allowAppend: true },
  { kind: 'cc', mode: 'sequence', source: 'members', userIds: ['8'], allowAppend: true },
])
const TREE_APPROVER = JSON.stringify([
  { kind: 'approver', mode: 'sequence', source: 'members', userIds: ['7'], allowAppend: true },
])
const TREE_PLAIN = JSON.stringify([
  { kind: 'approver', mode: 'sequence', source: 'members', userIds: ['7'] },
  { kind: 'cc', mode: 'sequence', source: 'members', userIds: ['8'] },
])

function defRow(formType: number, tree: string): Record<string, unknown> {
  return {
    id: `p${formType}`, formType, name: `流程${formType}`, tree,
    dedupMode: 1, emptyNodeMode: 1, enabled: true,
  }
}

/** flowdef 读口按型下发 (后端 List<Long> 数值 id); 2003 = 显式 null + 缺键两形态同测 */
const FLOW_ROWS: Record<string, Record<string, unknown>> = {
  '2001': { def: defRow(2001, TREE_BOTH), approverUserIds: [7, 8], ccUserIds: [9] },
  '2002': { def: defRow(2002, TREE_APPROVER), approverUserIds: [8], ccUserIds: null },
  '2003': { def: defRow(2003, TREE_APPROVER), approverUserIds: null },
  '2004': { def: defRow(2004, TREE_PLAIN), approverUserIds: null, ccUserIds: null },
}

let app: App | null = null
let host: HTMLElement

function stubGet(): void {
  getMock.mockImplementation((path: string) => {
    if (path.startsWith('/approval/candidates')) {
      return Promise.resolve(ok({ rows: USERS, hiddenColumns: {} }))
    }
    if (path.startsWith('/approval/customtype')) {
      return Promise.resolve(ok({ rows: TYPES, hiddenColumns: {} }))
    }
    if (path.startsWith('/approval/flowdef')) {
      const code = new URL(path, 'http://oa.local').searchParams.get('formType') ?? ''
      return Promise.resolve(ok({ rows: FLOW_ROWS[code] ?? { def: {} }, hiddenColumns: {} }))
    }
    return Promise.resolve(ok({ rows: [], hiddenColumns: {} }))
  })
}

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

/** 选人框定位 = 标签文本所在块内的 OaSelect (选中后 placeholder 消失, 不能按 placeholder 找) */
function pickerBox(labelPrefix: string): Element | undefined {
  const label = [...host.querySelectorAll('label')]
    .find((l) => (l.textContent ?? '').trim().startsWith(labelPrefix))
  return label?.parentElement?.querySelector('.oas') ?? undefined
}

/** 展开指定选人框读候选词面 (扣掉头部占位槽) 后收起 */
async function candidateNames(labelPrefix: string): Promise<string[]> {
  const box = pickerBox(labelPrefix)
  box?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await vi.advanceTimersByTimeAsync(1)
  const words = [...(popOf(box)?.querySelectorAll('.oa-opt') ?? [])].map((o) => (o.textContent ?? '').trim())
  box?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await vi.advanceTimersByTimeAsync(1)
  return words.filter((w) => !w.startsWith('（选择'))
}

/** 在指定选人框点选含词面的候选 (选中即入列) */
async function pickIn(labelPrefix: string, word: string): Promise<void> {
  const box = pickerBox(labelPrefix)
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
  Object.keys(APPROVAL_FLOW_DEFS).forEach((k) => delete APPROVAL_FLOW_DEFS[k])
  Object.keys(APPROVAL_TEMPLATES).forEach((k) => delete APPROVAL_TEMPLATES[k])
  Object.keys(APPROVAL_CUSTOM_TYPES).forEach((k) => delete APPROVAL_CUSTOM_TYPES[k])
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

describe('自选追加范围 · 发起侧候选过滤', () => {
  it('审批范围成员{甲,乙} / 抄送范围{丙}: 两队列独立过滤, 互不串用', async () => {
    const { state } = mountModal()
    state.open = true
    await settle()
    await pickOption(0, '会签范围甲')
    await settle()
    expect(await candidateNames('审批链')).toEqual(['审批甲（#7）', '审批乙（#8）'])
    expect(await candidateNames('抄送人')).toEqual(['抄送丙（#9）'])
  })

  it('允许集显式 null/缺键 = 候选全量 (旧服务端/无配置, 存量零变化)', async () => {
    const { state } = mountModal()
    state.open = true
    await settle()
    await pickOption(0, '会签范围丙')
    await settle()
    const all = ['审批甲（#7）', '审批乙（#8）', '抄送丙（#9）']
    expect(await candidateNames('审批链')).toEqual(all)
    expect(await candidateNames('抄送人')).toEqual(all)
  })

  it('树上无 allowAppend 节点: 不出选人框 (现状不变)', async () => {
    const { state } = mountModal()
    state.open = true
    await settle()
    await pickOption(0, '会签范围丁')
    await settle()
    expect(pickerBox('审批链')).toBeUndefined()
    expect(pickerBox('抄送人')).toBeUndefined()
  })

  it('切型收窄允许集: 清掉越界已选, 不限队列的已选保留', async () => {
    const { state } = mountModal()
    state.open = true
    await settle()
    await pickOption(0, '会签范围甲')
    await settle()
    await pickIn('审批链', '审批甲')
    await settle()
    await pickIn('抄送人', '抄送丙')
    await settle()
    expect(host.textContent).toContain('1. 审批甲')
    expect(host.textContent).toContain('抄送丙')

    // 切到 2002: 审批允许集收窄为 {乙}, 抄送不限 → 甲被清, 丙保留
    await pickOption(0, '会签范围乙')
    await settle()
    expect(host.textContent).not.toContain('1. 审批甲')
    expect(host.textContent).toContain('抄送丙')
    expect(await candidateNames('审批链')).toEqual(['审批乙（#8）'])
  })
})