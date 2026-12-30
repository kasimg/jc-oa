// 审批自选追加范围刀·web 配置侧 (2026-11-18) — 钉五件:
//   ① 序列化仅 allowAppend=true 且配了范围时写 appendScopeKind/appendScopeValues 两键
//      (kind=null = 不限不写; allowAppend=false 不写也不校验, 存量树字节不变);
//   ② 型值成对闸 (类型非法码 / 有型无值 拒, 照后端 ApprovalNodeParser 同口径);
//   ③ 解析回显两键 (缺键折 null/[]; allowAppend=false 的脏键不入结构态);
//   ④ 存量无键节点序列化逐位不变; ⑤ FlowNodeDrawer 勾选出范围区/值控件随型/取消勾选清载荷/cc 同构。
// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(async () => ({ code: 'OK', data: { rows: [] } })),
  post: vi.fn(),
}))

import { createApp, h, nextTick, shallowRef } from 'vue'
import type { App } from 'vue'
import FlowNodeDrawer from '@/components/FlowNodeDrawer.vue'
import { vOaTip } from '@/components/oaTip'
import {
  INITIATOR_KINDS, NODE_KINDS, NODE_SOURCES,
  parseFlowTree, serializeFlowTree, type ApprovalRouteNodeInput, type FlowNodeInput,
} from '@/data/approval'

function leaf(over: Partial<ApprovalRouteNodeInput> = {}): ApprovalRouteNodeInput {
  return { kind: NODE_KINDS.approver, mode: 'sequence', source: NODE_SOURCES.members, userIds: ['1'], ...over }
}

/** 单叶树序列化 → 叶对象 */
function leafJson(nd: ApprovalRouteNodeInput): Record<string, unknown> {
  const tree = JSON.parse(serializeFlowTree([nd as FlowNodeInput])) as Record<string, unknown>[]
  return tree[0]
}

const scoped = (over: Partial<ApprovalRouteNodeInput> = {}): ApprovalRouteNodeInput =>
  leaf({ allowAppend: true, appendScopeKind: INITIATOR_KINDS.tag, appendScopeValues: ['11', '12'], ...over })

describe('自选追加范围序列化 (只配置时写键)', () => {
  it('allowAppend + 范围 → 写两键 (kind 数字 / values 字符串数组, 空白项滤掉)', () => {
    const json = leafJson(scoped({ appendScopeValues: [' 11 ', '', '12'] }))
    expect(json.appendScopeKind).toBe(INITIATOR_KINDS.tag)
    expect(json.appendScopeValues).toEqual(['11', '12'])
  })

  it('allowAppend + 不限 (kind=null 或缺键) → 两键均不写', () => {
    expect(leafJson(leaf({ allowAppend: true }))).not.toHaveProperty('appendScopeKind')
    expect(leafJson(leaf({ allowAppend: true }))).not.toHaveProperty('appendScopeValues')
    expect(leafJson(leaf({ allowAppend: true, appendScopeKind: null }))).not.toHaveProperty('appendScopeValues')
  })

  it('allowAppend=false 带范围字段 → 两键均不写 (开关关 = 载荷清除)', () => {
    const json = leafJson(scoped({ allowAppend: false }))
    expect(json).not.toHaveProperty('appendScopeKind')
    expect(json).not.toHaveProperty('appendScopeValues')
  })

  it('kind=null 但 values 有剩值 → 按不限处理, 不写两键', () => {
    const json = leafJson(leaf({ allowAppend: true, appendScopeKind: null, appendScopeValues: ['11'] }))
    expect(json).not.toHaveProperty('appendScopeKind')
    expect(json).not.toHaveProperty('appendScopeValues')
  })

  it('抄送节点同构写键', () => {
    const tree = JSON.parse(serializeFlowTree([
      leaf() as FlowNodeInput, scoped({ kind: NODE_KINDS.cc }) as FlowNodeInput,
    ]))
    expect(tree[1]).toMatchObject({
      kind: 'cc', allowAppend: true,
      appendScopeKind: INITIATOR_KINDS.tag, appendScopeValues: ['11', '12'],
    })
  })
})

describe('型值成对闸 (前端保存拒, 同后端口径)', () => {
  it('有型无值 → 保存拒', () => {
    const nd = leaf({ allowAppend: true, appendScopeKind: INITIATOR_KINDS.dept, appendScopeValues: [] })
    expect(() => serializeFlowTree([nd as FlowNodeInput])).toThrow('追加范围选定类型后须至少选择一项')
    expect(() => serializeFlowTree([leaf({
      allowAppend: true, appendScopeKind: INITIATOR_KINDS.members, appendScopeValues: ['  '],
    }) as FlowNodeInput])).toThrow('追加范围选定类型后须至少选择一项')
  })

  it('非法型码 → 保存拒 (default 拒)', () => {
    const nd = leaf({ allowAppend: true, appendScopeKind: 9, appendScopeValues: ['1'] })
    expect(() => serializeFlowTree([nd as FlowNodeInput])).toThrow('追加范围类型非法')
  })

  it('allowAppend=false 的脏码/空值不入闸 (存量形状不炸)', () => {
    const nd = leaf({ allowAppend: false, appendScopeKind: 9, appendScopeValues: [] })
    expect(() => serializeFlowTree([nd as FlowNodeInput])).not.toThrow()
  })
})

describe('解析回显 (树 JSON → 结构态)', () => {
  it('读出两键还原 (数字 id 折字符串, 与 userIds/tagIds 同款)', () => {
    const [nd] = parseFlowTree(JSON.stringify([{
      kind: 'approver', source: 'members', userIds: [], allowAppend: true,
      appendScopeKind: 1, appendScopeValues: [3, 4],
    }]))
    expect(nd.appendScopeKind).toBe(INITIATOR_KINDS.dept)
    expect(nd.appendScopeValues).toEqual(['3', '4'])
  })

  it('allowAppend=true 缺范围两键 → kind=null / values=[] (不限)', () => {
    const [nd] = parseFlowTree(JSON.stringify([
      { kind: 'approver', source: 'members', userIds: ['1'], allowAppend: true },
    ]))
    expect(nd.appendScopeKind).toBeNull()
    expect(nd.appendScopeValues).toEqual([])
  })

  it('allowAppend=false 的脏范围键 → 不入结构态', () => {
    const [nd] = parseFlowTree(JSON.stringify([{
      kind: 'approver', source: 'members', userIds: ['1'],
      appendScopeKind: 2, appendScopeValues: ['11'],
    }]))
    expect(nd.appendScopeKind).toBeUndefined()
    expect(nd.appendScopeValues).toBeUndefined()
  })

  it('往返: parse → serialize 规范形状不变', () => {
    const json = JSON.stringify([{
      kind: 'approver', mode: 'sequence', source: 'members', userIds: ['1'], allowAppend: true,
      appendScopeKind: 3, appendScopeValues: ['7'],
    }])
    expect(serializeFlowTree(parseFlowTree(json))).toBe(json)
  })

  it('存量无范围键节点序列化逐位不变', () => {
    expect(serializeFlowTree([leaf() as FlowNodeInput]))
      .toBe('[{"kind":"approver","mode":"sequence","source":"members","userIds":["1"]}]')
    expect(serializeFlowTree([leaf({ allowAppend: true }) as FlowNodeInput]))
      .toBe('[{"kind":"approver","mode":"sequence","source":"members","userIds":["1"],"allowAppend":true}]')
  })
})

// ──── 抽屉配置区 (jsdom 行为面) ────

let app: App | null = null
let host: HTMLElement

beforeEach(() => {
  host = document.createElement('div')
  document.body.appendChild(host)
})

afterEach(() => {
  app?.unmount()
  app = null
  host.remove()
})

async function mountDrawer(node: ApprovalRouteNodeInput): Promise<{ saved: ApprovalRouteNodeInput[] }> {
  const saved: ApprovalRouteNodeInput[] = []
  const open = shallowRef(false)
  app = createApp({
    render: () => h(FlowNodeDrawer, {
      node, formType: 9, open: open.value,
      'onUpdate:open': (v: boolean) => { open.value = v },
      onSave: (nd: ApprovalRouteNodeInput) => { saved.push(nd) },
    }),
  })
  app.directive('oa-tip', vOaTip)
  app.mount(host)
  await nextTick()
  open.value = true
  await nextTick()
  await nextTick()
  return { saved }
}

function bodyText(): string {
  return (host.textContent ?? '').replace(/\s+/g, '')
}

function buttonByText(word: string): HTMLButtonElement | undefined {
  return [...host.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes(word))
}

describe('FlowNodeDrawer 范围配置区', () => {
  it('勾选 allowAppend 才展开范围区 (审批节点)', async () => {
    await mountDrawer(leaf())
    expect(bodyText()).not.toContain('追加范围')
    const box = host.querySelector<HTMLInputElement>('input[type="checkbox"]')
    expect(box).not.toBeNull()
    box?.click()
    await nextTick()
    expect(bodyText()).toContain('追加范围')
    expect(bodyText()).toContain('不限')
  })

  it('抄送节点同构出范围区', async () => {
    await mountDrawer(leaf({ kind: NODE_KINDS.cc, allowAppend: true }))
    expect(bodyText()).toContain('追加范围')
  })

  it('值控件随型切换 (部门/标签/成员)', async () => {
    const cases: [number, string][] = [
      [INITIATOR_KINDS.dept, '打字搜索部门（含下级）'],
      [INITIATOR_KINDS.tag, '打字搜索员工标签'],
      [INITIATOR_KINDS.members, '打字搜索成员'],
    ]
    for (const [kind, placeholder] of cases) {
      await mountDrawer(leaf({ allowAppend: true, appendScopeKind: kind, appendScopeValues: [] }))
      expect(host.querySelector(`input[placeholder="${placeholder}"]`)).not.toBeNull()
      app?.unmount()
      app = null
      host.remove()
      host = document.createElement('div')
      document.body.appendChild(host)
    }
  })

  it('取消勾选 allowAppend → 范围载荷清除, 序列化不写键', async () => {
    const { saved } = await mountDrawer(scoped({ userIds: ['7'] }))
    expect(bodyText()).toContain('追加范围')
    const box = host.querySelector<HTMLInputElement>('input[type="checkbox"]')
    box?.click()
    await nextTick()
    expect(bodyText()).not.toContain('追加范围')
    buttonByText('确定')?.click()
    await nextTick()
    const out = saved[0]
    expect(out.allowAppend).toBe(false)
    expect(out).not.toHaveProperty('appendScopeKind')
    expect(out).not.toHaveProperty('appendScopeValues')
    const json = JSON.parse(serializeFlowTree([out as FlowNodeInput])) as Record<string, unknown>[]
    expect(json[0]).not.toHaveProperty('appendScopeKind')
    expect(json[0]).not.toHaveProperty('appendScopeValues')
  })
})