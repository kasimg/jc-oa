// 审批控件化刀2 设计器数据面钉: 组件词表 19 单源 (键/码唯一, 与模板行码集对齐,
// 薪酬三型带发起入口提示) + componentOfKey 越界折 null + formTypeLabel 模板行名回退
// (审批发起单源化刀: 码集不再对照前端硬编码表, 改吃模板缓存行数据驱动)。
// 显示层两件 (2026-11-17): 画布审批卡形式词 (依次/或签/会签, 抄送节点不显) +
// 条件行集合维多值标「满足任一」(单值/空不标)。
// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, h, nextTick, shallowRef } from 'vue'
import type { App } from 'vue'
import FlowCanvasList from '@/components/FlowCanvasList.vue'
import FlowNodeDrawer from '@/components/FlowNodeDrawer.vue'
import { vOaTip } from '@/components/oaTip'
import {
  APPROVAL_COMPONENTS, APPROVAL_COMPONENT_GROUPS, APPROVAL_CTRL_POOL, APPROVAL_CUSTOM_TYPES,
  APPROVAL_TEMPLATES, BUILTIN_CTRL_BLOCKED,
  componentOfKey, ctrlPoolFor, formTypeLabel, launchTypeOptions, newInitiatorNode,
  type ApprovalCustomTypeRow, type ApprovalRouteNodeInput, type FlowNodeInput,
} from '@/data/approval'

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

/** 内置 16 型 fixture 行 (模板行形状照服务端 customtype 下发; 前端硬编码码表已退役,
 *  码集对照只吃行数据 —— 改码集须同时改本 fixture 与服务端枚举) */
const BUILTIN_ROWS: readonly (readonly [number, string])[] = [
  [1, '录用'], [2, '转正申请'], [3, '离职申请'], [4, '调岗'],
  [9, '请假'], [10, '外出'], [11, '出差'], [12, '加班'], [13, '打卡补卡'],
  [30, '调班'], [32, '销假'],
  [40, '物品领用'], [41, '资产租借'], [42, '资产归还'], [43, '物品维修'], [44, '资产报废'],
]

function presetRow(formType: number, name: string): ApprovalCustomTypeRow {
  return {
    id: String(formType), formType, name, remark: '', enabled: true,
    controls: [], meta: {}, component: null, preset: true, controlsFirst: false,
    launchable: true, retired: false, endRequired: false,
  }
}

afterEach(() => {
  for (const key of ['1', '2', '3', '4', '9', '10', '11', '12', '13', '30', '32',
    '40', '41', '42', '43', '44', '103', '2100', '2001']) {
    delete APPROVAL_TEMPLATES[key]
    delete APPROVAL_CUSTOM_TYPES[key]
  }
})

describe('业务组件词表 (ApprovalComponentEnum 镜像)', () => {
  it('19 组件, 键与码唯一, 分组齐四', () => {
    expect(APPROVAL_COMPONENTS).toHaveLength(19)
    expect(new Set(APPROVAL_COMPONENTS.map((c) => c.key)).size).toBe(19)
    expect(new Set(APPROVAL_COMPONENTS.map((c) => c.code)).size).toBe(19)
    expect(new Set(APPROVAL_COMPONENTS.map((c) => c.group)))
      .toEqual(new Set(APPROVAL_COMPONENT_GROUPS.map((g) => g.key)))
  })

  it('码集 = 内置 16 型 + 薪酬三型 100/101/103; 仅薪酬组带发起入口提示', () => {
    const codes = APPROVAL_COMPONENTS.map((c) => c.code).sort((a, b) => a - b)
    // 内置 16 型码 = fixture 行码集 (数据驱动, 不再对前端硬编码常量)
    expect(codes).toEqual([...BUILTIN_ROWS.map(([code]) => code), 100, 101, 103].sort((a, b) => a - b))
    for (const c of APPROVAL_COMPONENTS) {
      if (c.group === 'PAYROLL') expect(c.entryNote).toBeTruthy()
      else expect(c.entryNote).toBeUndefined()
    }
  })

  it('componentOfKey 越界折 null', () => {
    expect(componentOfKey('leave')?.name).toBe('请假')
    expect(componentOfKey('nope')).toBeNull()
    expect(componentOfKey(null)).toBeNull()
  })
})

describe('流程模板缓存回退', () => {
  it('formTypeLabel 吃模板行名 (含薪酬三型/停发行, 缺行空串)', () => {
    APPROVAL_TEMPLATES['103'] = { ...presetRow(103, '薪资发放'), component: 'payrollPay' }
    expect(formTypeLabel(103)).toBe('薪资发放')
    // 停用行照常回显 (历史单类型列不空白)
    APPROVAL_TEMPLATES['103'] = { ...presetRow(103, '薪资发放（旧）'), enabled: false }
    expect(formTypeLabel(103)).toBe('薪资发放（旧）')
    delete APPROVAL_TEMPLATES['103']
    expect(formTypeLabel(103)).toBe('')
  })
})

describe('域预设行分组 (V247 报销 2100)', () => {
  /** 2000+ 段的预设行: 表单仍是自定义控件形态, 只是发起下拉归内置组 */
  const preset2100 = (): ApprovalCustomTypeRow => ({
    ...presetRow(2100, '报销'), controls: ['project'],
  })

  it('preset 的 2000+ 行归内置组, 自建行仍归自定义组', () => {
    APPROVAL_TEMPLATES['2100'] = preset2100()
    APPROVAL_TEMPLATES['2001'] = { ...presetRow(2001, '合同会签'), preset: false }
    const opts = launchTypeOptions()
    expect(opts.find((t) => t.code === 2100)?.custom).toBe(false)
    expect(opts.find((t) => t.code === 2001)?.custom).toBe(true)
    delete APPROVAL_TEMPLATES['2100']
    delete APPROVAL_TEMPLATES['2001']
  })

  it('类型行仍在 2000+ 缓存里 (发起表单要按码读 controls/meta)', () => {
    APPROVAL_CUSTOM_TYPES['2100'] = preset2100()
    try {
      expect(APPROVAL_CUSTOM_TYPES['2100']?.controls).toEqual(['project'])
    } finally {
      delete APPROVAL_CUSTOM_TYPES['2100']
    }
  })
})

describe('设计器控件库候选子集 (内置型减三件)', () => {  const keysOf = (formType: number | null | undefined): string[] =>
    ctrlPoolFor(formType).map((c) => c.key)

  it('禁用三件 = 金额/假期类型/明细, 都在全池里 (附件 2026-11-16 移出)', () => {
    expect([...BUILTIN_CTRL_BLOCKED].sort()).toEqual(
      ['amount', 'leaveType', 'lines'].sort())
    for (const key of BUILTIN_CTRL_BLOCKED) {
      expect(APPROVAL_CTRL_POOL.some((c) => c.key === key)).toBe(true)
    }
  })

  it('内置 11 出差: 减三件, 其余十二件照出 (附件已放行, 业务三件不过滤)', () => {
    const keys = keysOf(11)
    expect(keys).not.toContain('amount')
    expect(keys).not.toContain('leaveType')
    expect(keys).toContain('attach')
    expect(keys).not.toContain('lines')
    expect(keys.sort()).toEqual([
      'attach', 'base', 'coAccount', 'date', 'dept', 'dictPick', 'member', 'note',
      'number', 'project', 'text', 'textarea',
    ].sort())
  })

  it('内置 9 请假: 假期类型列在上层, 候选里不再出 leaveType', () => {
    expect(keysOf(9)).not.toContain('leaveType')
  })

  it('领用 40 不受过滤: 明细与附件照出', () => {
    expect(keysOf(40)).toContain('lines')
    expect(keysOf(40)).toContain('attach')
    expect(ctrlPoolFor(40)).toBe(APPROVAL_CTRL_POOL)
  })

  it('自定义 2001/2100 等于全池 15 件 (原样返回)', () => {
    for (const type of [2001, 2100]) {
      expect(ctrlPoolFor(type)).toBe(APPROVAL_CTRL_POOL)
      expect(keysOf(type)).toHaveLength(15)
    }
  })
})

// ──── 显示层: 卡片形式词 + 条件行「满足任一」 (2026-11-17) ────

function approver(over: Partial<ApprovalRouteNodeInput> = {}): ApprovalRouteNodeInput {
  return {
    kind: 'approver', mode: 'sequence', source: 'members', userIds: ['7'], ...over,
  }
}

async function mountCanvas(nodes: FlowNodeInput[]): Promise<void> {
  app = createApp({ render: () => h(FlowCanvasList, { nodes, formType: 9 }) })
  app.directive('oa-tip', vOaTip)
  app.mount(host)
  await nextTick()
}

function canvasText(): string {
  return (host.textContent ?? '').replace(/\s+/g, '')
}

describe('画布审批卡形式词 (依次/或签/会签)', () => {
  it.each([
    ['any', '或签'],
    ['all', '会签'],
    ['sequence', '依次'],
    ['', '依次'],
  ])('approver mode=%j → 卡片显「%s」', async (mode, word) => {
    await mountCanvas([approver({ mode })])
    expect(canvasText()).toContain(word)
  })

  it('cc 节点不显「依次」 (抄送无多人方式语义)', async () => {
    await mountCanvas([{ ...approver(), kind: 'cc' }])
    expect(canvasText()).not.toContain('依次')
    expect(canvasText()).not.toContain('或签')
  })
})

describe('条件行「满足任一」标注 (集合维多值)', () => {
  async function mountBranch(conditions: FlowNodeInput['branches']): Promise<void> {
    const branchNode: FlowNodeInput = {
      kind: 'branch', mode: 'sequence', source: 'members', userIds: [],
      branches: conditions ?? [], defaultNodes: [],
    }
    // 抽屉打开即深拷贝本地副本 (watch open 非 immediate): 照真实消费方时序先关后开
    const open = shallowRef(false)
    app = createApp({
      render: () => h(FlowNodeDrawer, {
        node: branchNode, branchIndex: 0, formType: 9, open: open.value,
        'onUpdate:open': (v: boolean) => { open.value = v },
      }),
    })
    app.directive('oa-tip', vOaTip)
    app.mount(host)
    await nextTick()
    open.value = true
    await nextTick()
    await nextTick()
  }

  it('集合维多值 → 行内标「满足任一」', async () => {
    await mountBranch([{
      name: '条件1', priority: 1, nodes: [],
      conditions: [{ dim: 'dept', op: null, values: ['11', '12'], value: null, value2: null }],
    }])
    expect(canvasText()).toContain('满足任一')
  })

  it('集合维单值 → 不标', async () => {
    await mountBranch([{
      name: '条件1', priority: 1, nodes: [],
      conditions: [{ dim: 'dept', op: null, values: ['11'], value: null, value2: null }],
    }])
    expect(canvasText()).toContain('部门1个') // 条件行确已渲染 (排除「没渲染所以没标」假绿)
    expect(canvasText()).not.toContain('满足任一')
  })

  it('数值维多值形态 (区间) → 不标 (单值语义)', async () => {
    await mountBranch([{
      name: '条件1', priority: 1, nodes: [],
      conditions: [{ dim: 'amount', op: 6, values: [], value: 10, value2: 20 }],
    }])
    expect(canvasText()).toContain('命中口径') // 条件行确已渲染
    expect(canvasText()).not.toContain('满足任一')
  })
})

// ──── 刀3 发起申请节点: 画布固定卡 + 抽屉面板 ────

describe('画布发起申请固定卡', () => {
  function initiatorCard(): HTMLElement | null {
    return host.querySelector<HTMLElement>('[data-test="initiator-card"]')
  }

  it('树首 initiator 节点显「发起申请」+ 摘要, 且卡片内无删除钮', async () => {
    await mountCanvas([newInitiatorNode(), approver()])
    expect(canvasText()).toContain('发起申请')
    expect(canvasText()).toContain('全部')
    expect(initiatorCard()).not.toBeNull()
    expect(initiatorCard()?.querySelectorAll('button')).toHaveLength(0)
    // 首节点不被当成审批卡重复渲染: 审批卡只剩一张
    expect(host.querySelectorAll('.group.relative.w-\\[240px\\]')).toHaveLength(1)
  })

  it('已配置三型 → 卡片摘要按型拼个数', async () => {
    await mountCanvas([{ ...newInitiatorNode(), initiatorKind: 3, values: ['7'] }, approver()])
    expect(canvasText()).toContain('指定成员1人')
  })

  it('树里没配过也显一张无配置态卡 (摘要「全部」), 且不注入节点', async () => {
    const nodes: ApprovalRouteNodeInput[] = [approver()]
    await mountCanvas(nodes)
    expect(initiatorCard()).not.toBeNull()
    expect(canvasText()).toContain('全部')
    expect(nodes.map((n) => n.kind)).toEqual(['approver'])
  })

  it('点卡 emit edit 带上发起申请节点 (编辑器据此开抽屉)', async () => {
    const seen: FlowNodeInput[] = []
    app = createApp({
      render: () => h(FlowCanvasList, {
        nodes: [newInitiatorNode(), approver()], formType: 9,
        onEdit: (nd: FlowNodeInput) => { seen.push(nd) },
      }),
    })
    app.directive('oa-tip', vOaTip)
    app.mount(host)
    await nextTick()
    initiatorCard()?.click()
    await nextTick()
    expect(seen[0]?.kind).toBe('initiator')
  })

  it('嵌套分支列不再出第二张发起申请卡 (只根序列显)', async () => {
    await mountCanvas([{
      kind: 'branch', mode: 'sequence', source: 'members', userIds: [],
      branches: [{
        name: '条件1', priority: 1,
        conditions: [{ dim: 'dept', op: null, values: ['11'], value: null, value2: null }],
        nodes: [approver()],
      }],
      defaultNodes: [approver()],
    }])
    expect(host.querySelectorAll('[data-test="initiator-card"]')).toHaveLength(1)
  })
})

describe('抽屉发起申请面板', () => {
  async function mountInitiatorDrawer(nd: FlowNodeInput): Promise<void> {
    const open = shallowRef(false)
    app = createApp({
      render: () => h(FlowNodeDrawer, {
        node: nd, formType: 9, open: open.value,
        'onUpdate:open': (v: boolean) => { open.value = v },
      }),
    })
    app.directive('oa-tip', vOaTip)
    app.mount(host)
    await nextTick()
    open.value = true
    await nextTick()
    await nextTick()
  }

  it('出三型下拉与留空=全部说明, 不出「多人方式」/「选人来源」', async () => {
    await mountInitiatorDrawer(newInitiatorNode())
    expect(canvasText()).toContain('发起人类型')
    expect(canvasText()).toContain('留空=全部人员可发起')
    expect(canvasText()).not.toContain('多人方式')
    expect(canvasText()).not.toContain('选人来源')
  })

  it('标题 = 编辑发起申请节点', async () => {
    await mountInitiatorDrawer(newInitiatorNode())
    expect(canvasText()).toContain('编辑发起申请节点')
  })
})
