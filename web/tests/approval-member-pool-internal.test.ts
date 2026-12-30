// @vitest-environment jsdom
// 审批流设计器成员候选剔除供应商 (2026-12-22) — 钉四件:
//   ① 设计器五处选人框 (发起申请节点/审批节点成员/自选追加范围/申请人自选范围/分支发起人条件)
//      的成员候选只列内部员工, 供应商账号搜不到也选不到;
//   ② 老配置已选中的供应商仍显姓名 (chip) 且保存原样保留, 不悄悄删；
//   ③ 已选中的供应商在候选里灰显禁用, 不能重新新增;
//   ④ 未选中的供应商不出现在候选列表。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, h, nextTick, shallowRef } from 'vue'
import type { App } from 'vue'
import FlowNodeDrawer from '@/components/FlowNodeDrawer.vue'
import { vOaTip } from '@/components/oaTip'
import { get } from '@/api/http'
import {
  INITIATOR_KINDS, NODE_KINDS, NODE_MODES, NODE_SOURCES, newInitiatorNode,
  type ApprovalRouteNodeInput, type FlowNodeInput,
} from '@/data/approval'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

/** 候选两枚: 内部员工张三 + 供应商账号供应商甲 */
const CANDIDATES = [
  { id: '1', username: 'zhang', displayName: '张三', enabled: true, role: '', roleName: '', type: 'internal', supplierId: null },
  { id: '2', username: 'sup', displayName: '供应商甲', enabled: true, role: '', roleName: '', type: 'supplier', supplierId: 'S-001' },
]

function leaf(over: Partial<ApprovalRouteNodeInput> = {}): ApprovalRouteNodeInput {
  return {
    kind: NODE_KINDS.approver, mode: NODE_MODES.sequence, source: NODE_SOURCES.members,
    userIds: ['1'], ...over,
  }
}

let app: App | null = null
let host: HTMLElement

beforeEach(() => {
  host = document.createElement('div')
  document.body.appendChild(host)
  getMock.mockImplementation((path: string) => {
    if (path.startsWith('/approval/candidates')) {
      return Promise.resolve(ok({ rows: CANDIDATES, hiddenColumns: {} }))
    }
    return Promise.resolve(ok({ rows: [], hiddenColumns: {} }))
  })
})

afterEach(() => {
  app?.unmount()
  app = null
  host.remove()
  getMock.mockReset()
})

async function mountDrawer(
  node: ApprovalRouteNodeInput,
  branchIndex?: number,
): Promise<{ saved: ApprovalRouteNodeInput[] }> {
  const saved: ApprovalRouteNodeInput[] = []
  const open = shallowRef(false)
  app = createApp({
    render: () => h(FlowNodeDrawer, {
      node, formType: 9, open: open.value, branchIndex,
      'onUpdate:open': (v: boolean) => { open.value = v },
      onSave: (nd: ApprovalRouteNodeInput) => { saved.push(nd) },
    }),
  })
  app.directive('oa-tip', vOaTip)
  app.mount(host)
  await nextTick()
  open.value = true
  await nextTick()
  await flushPromises()
  await nextTick()
  return { saved }
}

/** 打开当前抽屉里唯一的成员 MultiSelect, 返回候选词面数组 */
async function openMemberPanel(): Promise<string[]> {
  const box = host.querySelector<HTMLElement>('.ppk')
  expect(box).not.toBeNull()
  box?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await nextTick()
  return [...host.querySelectorAll<HTMLElement>('.oa-opt')]
    .map((o) => (o.textContent ?? '').trim())
}

function buttonByText(word: string): HTMLButtonElement | undefined {
  return [...host.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes(word))
}

describe('流程设计器选人框剔除供应商账号', () => {
  it('发起申请节点 → 指定成员: 候选只有内部员工', async () => {
    const node: FlowNodeInput = {
      ...newInitiatorNode(), initiatorKind: INITIATOR_KINDS.members, values: [],
    }
    await mountDrawer(node)
    const opts = await openMemberPanel()
    expect(opts.some((t) => t.includes('张三'))).toBe(true)
    expect(opts.some((t) => t.includes('供应商甲'))).toBe(false)
  })

  it('审批节点指定成员: 候选只有内部员工', async () => {
    await mountDrawer(leaf())
    const opts = await openMemberPanel()
    expect(opts.some((t) => t.includes('张三'))).toBe(true)
    expect(opts.some((t) => t.includes('供应商甲'))).toBe(false)
  })

  it('自选追加范围指定成员: 候选只有内部员工', async () => {
    await mountDrawer(leaf({
      allowAppend: true, appendScopeKind: INITIATOR_KINDS.members, appendScopeValues: [],
    }))
    const opts = await openMemberPanel()
    expect(opts.some((t) => t.includes('张三'))).toBe(true)
    expect(opts.some((t) => t.includes('供应商甲'))).toBe(false)
  })

  it('申请人自选范围指定成员: 候选只有内部员工', async () => {
    await mountDrawer(leaf({
      source: NODE_SOURCES.applicantChoice, userIds: [],
      choiceScopeKind: INITIATOR_KINDS.members, choiceScopeValues: [],
    }))
    const opts = await openMemberPanel()
    expect(opts.some((t) => t.includes('张三'))).toBe(true)
    expect(opts.some((t) => t.includes('供应商甲'))).toBe(false)
  })

  it('条件分支 → 发起人 → 指定成员: 候选只有内部员工', async () => {
    const branch: FlowNodeInput = {
      ...leaf({ kind: NODE_KINDS.branch }),
      branches: [{
        name: '分支一', priority: 1,
        conditions: [{
          dim: 'initiator', op: null, values: [], value: null, value2: null,
          initiatorKind: INITIATOR_KINDS.members,
        }],
        nodes: [],
      }],
      defaultNodes: [],
    }
    await mountDrawer(branch, 0)
    const opts = await openMemberPanel()
    expect(opts.some((t) => t.includes('张三'))).toBe(true)
    expect(opts.some((t) => t.includes('供应商甲'))).toBe(false)
  })
})

describe('老配置已选供应商: 保留显示, 只禁新增', () => {
  it('已选供应商 chip 仍显姓名, 点确定原样保存; 候选里灰显禁用', async () => {
    const { saved } = await mountDrawer(leaf({ userIds: ['2', '1'] }))
    expect((host.textContent ?? '').replace(/\s+/g, '')).toContain('供应商甲#2')
    await openMemberPanel()
    const supOpt = [...host.querySelectorAll<HTMLElement>('.oa-opt')]
      .find((o) => (o.textContent ?? '').includes('供应商甲'))
    // 已选供应商保留在候选里但禁用 (灰显不可点), 内部员工正常可选
    expect(supOpt?.getAttribute('aria-disabled')).toBe('true')
    expect(supOpt?.getAttribute('aria-selected')).toBe('true')
    supOpt?.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await nextTick()
    buttonByText('确定')?.click()
    await nextTick()
    expect(saved[0]?.userIds).toEqual(['2', '1'])
  })

  it('发起申请节点已选供应商: 显示姓名, 点 × 移除后保存为空', async () => {
    const node: FlowNodeInput = {
      ...newInitiatorNode(), initiatorKind: INITIATOR_KINDS.members, values: ['2'],
    }
    const { saved } = await mountDrawer(node)
    expect((host.textContent ?? '').replace(/\s+/g, '')).toContain('供应商甲#2')
    // 点 chip 上的 × 移除供应商
    host.querySelector<HTMLButtonElement>('.ppk .x-tag')?.click()
    await nextTick()
    buttonByText('确定')?.click()
    await nextTick()
    expect((saved[0] as FlowNodeInput | undefined)?.values).toEqual([])
  })
})