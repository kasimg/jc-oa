// 发起人自选追加 (2026-11-16 杂项修复刀3a·web 切片) — 钉五件事:
//   ① 叶节点 allowAppend 序列化只在 true 时写键 (存量零迁移, false/未设无键);
//   ② members 空闸只放行 allowAppend=true (纯自选节点合法), 无开关仍抛原句;
//   ③ 解析缺键折 false; ④ 预览 needsAppend/maybeAppend 信号 (确定走过路径 / 摸糊全树扫描);
//   ⑤ 抽屉开关 + 发起页手选区显示与「追加选填不强拦」语义; 附件控件守卫。
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import {
  BUILTIN_CTRL_BLOCKED, NODE_KINDS, NODE_SOURCES,
  nodePlaceholderText, parseFlowTree, resolveFlowPreview, serializeFlowTree, serializeRouteNodes,
  type ApprovalRouteNodeInput, type FlowNodeInput,
} from '@/data/approval'

const web = (f: string): string => readFileSync(resolve(import.meta.dirname, '..', f), 'utf8')

function leaf(over: Partial<ApprovalRouteNodeInput> = {}): ApprovalRouteNodeInput {
  return { kind: NODE_KINDS.approver, mode: 'sequence', source: NODE_SOURCES.members, userIds: ['1'], ...over }
}

/** 单叶树序列化 → 叶对象 */
function leafJson(nd: ApprovalRouteNodeInput): Record<string, unknown> {
  const tree = JSON.parse(serializeFlowTree([nd as FlowNodeInput])) as Record<string, unknown>[]
  return tree[0]
}

describe('allowAppend 序列化/解析往返', () => {
  it('allowAppend=true 时输出含 allowAppend: true', () => {
    expect(leafJson(leaf({ allowAppend: true })).allowAppend).toBe(true)
  })

  it('allowAppend=false / 未设 时输出无该键 (存量零迁移)', () => {
    expect(leafJson(leaf())).not.toHaveProperty('allowAppend')
    expect(leafJson(leaf({ allowAppend: false }))).not.toHaveProperty('allowAppend')
  })

  it('parseFlowTree 缺键折 false, true 折 true', () => {
    const [missing] = parseFlowTree(JSON.stringify([{ kind: 'approver', source: 'members', userIds: ['1'] }]))
    expect(missing.allowAppend).toBe(false)
    const [on] = parseFlowTree(JSON.stringify([
      { kind: 'approver', source: 'members', userIds: [], allowAppend: true },
    ]))
    expect(on.allowAppend).toBe(true)
  })

  it('抄送节点同构写键', () => {
    const cc = leaf({ kind: NODE_KINDS.cc, userIds: ['2'], allowAppend: true })
    const tree = JSON.parse(serializeFlowTree([leaf() as FlowNodeInput, cc as FlowNodeInput]))
    expect(tree[1].allowAppend).toBe(true)
  })
})

describe('members 空闸只在 allowAppend=true 放行', () => {
  it('members 空 + allowAppend: 序列化成功 (纯自选节点)', () => {
    const tree = serializeFlowTree([leaf({ userIds: [], allowAppend: true }) as FlowNodeInput])
    expect(JSON.parse(tree)[0]).toMatchObject({ source: 'members', allowAppend: true })
    expect(() => serializeRouteNodes([leaf({ userIds: [], allowAppend: true })])).not.toThrow()
  })

  it('members 空 + 无 allowAppend: 抛原句 (APR-1079 同口径)', () => {
    expect(() => serializeRouteNodes([leaf({ userIds: [] })]))
      .toThrow('「指定成员」节点须至少选择一名成员')
  })
})

describe('nodePlaceholderText 放行 allowAppend', () => {
  it('allowAppend=true 的空白成员节点不算「请选择审批人」', () => {
    expect(nodePlaceholderText(leaf({ userIds: [], allowAppend: true }))).toBeNull()
    expect(nodePlaceholderText(leaf({ userIds: [] }))).toBe('请选择审批人')
  })
})

describe('resolveFlowPreview 追加信号', () => {
  const nameOf = (id: string): string => `u${id}`

  it('走过路径含 allowAppend 叶 → needsAppend=true (append 节点自身也仍出段)', () => {
    const out = resolveFlowPreview(
      [leaf({ allowAppend: true }) as FlowNodeInput], { leaveType: '', amount: null }, nameOf)
    expect(out.needsAppend).toBe(true)
    expect(out.maybeAppend).toBe(false)
    expect(out.needsChoice).toBe(false)
    expect(out.segments[0].names).toEqual(['u1'])
  })

  it('无 allowAppend 叶 → needsAppend=false', () => {
    const out = resolveFlowPreview([leaf() as FlowNodeInput], { leaveType: '', amount: null }, nameOf)
    expect(out.needsAppend).toBe(false)
  })

  it('条件判不了 + 分支内含 allowAppend 叶 → maybeAppend=true (needsAppend 不抬)', () => {
    const fork: FlowNodeInput = {
      kind: NODE_KINDS.branch,
      mode: 'sequence',
      source: NODE_SOURCES.members,
      userIds: [],
      branches: [{
        name: '条件1',
        priority: 1,
        conditions: [{ dim: 'dept', op: null, values: ['9'], value: null, value2: null }],
        nodes: [leaf({ allowAppend: true })],
      }],
      defaultNodes: [leaf({ userIds: ['7'] })],
    }
    const out = resolveFlowPreview([fork], { leaveType: '', amount: null }, nameOf)
    expect(out.conditional).toBe(true)
    expect(out.needsAppend).toBe(false)
    expect(out.maybeAppend).toBe(true)
  })

  it('抄送 allowAppend 叶同样点亮 needsAppend', () => {
    const cc = leaf({ kind: NODE_KINDS.cc, allowAppend: true })
    const out = resolveFlowPreview([leaf() as FlowNodeInput, cc as FlowNodeInput],
      { leaveType: '', amount: null }, nameOf)
    expect(out.needsAppend).toBe(true)
    expect(out.needsCcChoice).toBe(false)
  })
})

describe('设计器开关与发起页消费 (源码守卫)', () => {
  it('抽屉加可复用开关, 独立于 source (不随切来源清)', () => {
    const drawer = web('src/components/FlowNodeDrawer.vue')
    expect(drawer).toContain('v-model="local.allowAppend"')
    expect(drawer).toContain('允许发起人在此节点自选追加')
    expect(drawer).not.toMatch(/onSourceChange[\s\S]{0,300}allowAppend = false/)
  })

  it('手选区显示条件含 append 信号, 提交硬拦只认必填自选', () => {
    const modal = web('src/components/ApprovalApplyModal.vue')
    expect(modal).toContain('flowPreview.value?.needsAppend')
    expect(modal).toContain('flowPreview.value?.maybeAppend')
    // 硬拦判据已前置到 submit 函数体 (const act = async 之前)，不出现 append 两信号 (只认 needsChoice/maybeChoice/无定义)
    const submitStart = modal.indexOf('async function submit')
    const actStart = modal.indexOf('const act = async')
    const hardBlock = modal.slice(submitStart, actStart)
    expect(hardBlock).not.toContain('needsAppend')
    expect(hardBlock).not.toContain('maybeAppend')
    expect(hardBlock).not.toContain('manualChain.value && !chain.value.length')
    expect(hardBlock).toContain('flowPreview.value.needsChoice || flowPreview.value.maybeChoice')
    expect(modal).toContain('chainHintText')
  })

  it('附件区一律 attachCtrlOn, 内置型不再恒出', () => {
    const modal = web('src/components/ApprovalApplyModal.vue')
    expect(modal).toContain('v-if="attachCtrlOn"')
    expect(modal).not.toContain('!isCustom || attachCtrlOn')
  })

  it('BUILTIN_CTRL_BLOCKED 三件 (attach 已移出)', () => {
    expect([...BUILTIN_CTRL_BLOCKED].sort()).toEqual(['amount', 'leaveType', 'lines'].sort())
    expect(BUILTIN_CTRL_BLOCKED).not.toContain('attach')
  })
})
