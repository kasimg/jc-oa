// @vitest-environment jsdom
// 样式统一刀1 · 新编排/形态卡行为契约 (I2 测行为: 断言用户可见面, 不碰组件内部 ref)
// 必测七条: ListPane 组合与 reset / filters 可选 (缺省无筛选条) / PaneRow 三模板 / DeptTree 选中+折叠 /
// FilterAside 勾选+收窄气泡 / KvSection 节标题+wide / ToolRow actions 槽。
import { afterEach, describe, expect, it } from 'vitest'
import { createApp, defineComponent, h, nextTick, reactive } from 'vue'
import type { Component, VNode } from 'vue'
import ChartCard from '@/components/ChartCard.vue'
import DeptTree from '@/components/DeptTree.vue'
import type { DeptTreeNode } from '@/components/DeptTree.vue'
import FilterAside from '@/components/FilterAside.vue'
import type { AsideGroup } from '@/components/FilterAside.vue'
import KvSection from '@/components/KvSection.vue'
import type { KvItem } from '@/components/KvSection.vue'
import ListPane from '@/components/ListPane.vue'
import PaneRow from '@/components/PaneRow.vue'
import ToolRow from '@/components/ToolRow.vue'
import { vOaTip } from '@/components/oaTip'

type Slots = Record<string, () => VNode | string>

/**
 * 仓内无 @vue/test-utils: createApp 直挂宿主壳 (照 tests/oa-select.test.ts)。
 * props 走 reactive 台账 —— 受控 model + onUpdate 写回同一份状态, 渲染跟随重跑 (defineModel 受控语义)。
 */
function mount(comp: Component, props: Record<string, unknown> = {}, slots: Slots = {}): {
  host: HTMLElement
  state: Record<string, unknown>
  unmount: () => void
} {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const state = reactive(props)
  const Shell = defineComponent(() => () => h(comp, state, slots))
  const app = createApp(Shell)
  app.directive('oa-tip', vOaTip) // OaTable 模板内 v-oa-tip (图标统一刀 刀A)
  app.mount(host)
  return { host, state, unmount: () => { app.unmount(); host.remove() } }
}

const q = (host: HTMLElement, sel: string): HTMLElement | null => host.querySelector(sel)
const qa = (host: HTMLElement, sel: string): HTMLElement[] => [...host.querySelectorAll<HTMLElement>(sel)]

describe('ListPane', () => {
  afterEach(() => { document.body.innerHTML = '' })

  const COLS = [
    { key: 'name', title: '资产名称' },
    { key: 'cat', title: '资产类别' },
  ]

  it('开启 searchEnabled 渲染单行极简顶栏; 输入写回 search; 点「清空全部」emit reset 并清关键词', async () => {
    let resets = 0
    const m = mount(ListPane, {
      searchEnabled: true,
      searchPlaceholder: '搜索资产编号 / 名称',
      search: '',
      'onUpdate:search': (v: string) => { m.state.search = v },
      cols: COLS,
      rows: [{ name: '电脑A', cat: '电脑' }],
      page: 1,
      pageSize: 10,
      onReset: () => { resets++ },
    })
    expect(qa(m.host, 'input.inp')).toHaveLength(1)
    expect(qa(m.host, '.oas')).toHaveLength(0)
    const inp = q(m.host, 'input.inp') as HTMLInputElement
    inp.value = 'ZC-01'
    inp.dispatchEvent(new Event('input'))
    inp.dispatchEvent(new Event('blur'))
    await nextTick()
    expect(m.state.search).toBe('ZC-01')

    const clearBtn = qa(m.host, '.btn.warn').find((b) => b.textContent?.includes('清空全部'))
    expect(clearBtn).toBeTruthy()
    clearBtn!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(resets).toBe(1)
    expect(m.state.search).toBe('')
    m.unmount()
  })

  it('默认态无搜索/无插槽/无已选筛选时不渲染顶栏, 表格从卡顶开始且默认开启表头筛选', () => {
    expect(h(ListPane, {})).toBeTruthy()
    const m = mount(ListPane, { cols: COLS, rows: [], page: 1, pageSize: 10 })
    expect(qa(m.host, 'input')).toHaveLength(0)
    expect(qa(m.host, '.btn')).toHaveLength(0)
    const root = m.host.firstElementChild as HTMLElement
    expect(root.classList.contains('card')).toBe(true)
    expect(q(root, 'table')).not.toBeNull()
    expect(qa(m.host, '[data-col-key]')).toHaveLength(2)
    m.unmount()
  })

  it('top-left / top-right 插槽落单行极简顶栏; 其余槽转交 OaTable; :header-filter="false" 可关闭表头筛选', () => {
    const m = mount(ListPane, {
      headerFilter: false,
      cols: COLS,
      rows: [],
      page: 1,
      pageSize: 10,
    }, {
      'top-left': () => h('span', { class: 'my-top-left' }, '范围切换'),
      'top-right': () => h('span', { class: 'my-top-right' }, '右侧说明'),
      empty: () => h('span', { class: 'my-empty' }, '无数据'),
    })
    expect(q(m.host, '.my-top-left')).not.toBeNull()
    expect(q(m.host, '.my-top-right')).not.toBeNull()
    expect(q(m.host, '.my-empty')).not.toBeNull()
    expect(qa(m.host, '[data-col-key]')).toHaveLength(0)
    m.unmount()
  })
})

describe('PaneRow', () => {
  afterEach(() => { document.body.innerHTML = '' })

  it('三模板各自落根节点栅格类', () => {
    const same = (template: 'full' | 'half' | 'split', want: string): boolean => {
      const m = mount(PaneRow, { template })
      const root = m.host.firstElementChild as HTMLElement
      const ok = root.classList.contains('grid') && root.classList.contains(want)
      m.unmount()
      return ok
    }
    expect(same('full', 'grid-cols-1')).toBe(true)
    expect(same('half', 'md:grid-cols-2')).toBe(true)
    expect(same('split', 'md:grid-cols-[1.4fr_1fr]')).toBe(true)
  })
})

describe('ToolRow', () => {
  afterEach(() => { document.body.innerHTML = '' })

  it('actions 槽落右侧 ml-auto 容器; tight 收窄下边距', () => {
    const m = mount(ToolRow, { tight: true }, {
      default: () => h('span', '共 12 条'),
      actions: () => h('button', { class: 'act-btn' }, '导出'),
    })
    const root = m.host.firstElementChild as HTMLElement
    expect(root.classList.contains('mb-3')).toBe(true)
    const acts = q(m.host, '.ml-auto')
    expect(acts).not.toBeNull()
    expect(q(acts!, '.act-btn')!.textContent).toBe('导出')
    m.unmount()
  })
})

describe('ChartCard', () => {
  afterEach(() => { document.body.innerHTML = '' })

  it('卡头渲染标题与说明, 体走默认槽; extra 槽落卡头右缘', () => {
    const m = mount(ChartCard, { title: '开票趋势', note: '近 6 月' }, {
      default: () => h('div', { class: 'chart-body' }),
      extra: () => h('button', { class: 'my-extra' }, '⋯'),
    })
    const card = m.host.firstElementChild as HTMLElement
    expect(card.classList.contains('card')).toBe(true)
    expect(card.classList.contains('card-pad')).toBe(true)
    expect(card.textContent).toContain('开票趋势')
    expect(card.textContent).toContain('近 6 月')
    expect(q(m.host, '.chart-body')).not.toBeNull()
    expect(q(m.host, '.my-extra')).not.toBeNull()
    m.unmount()
  })
})

describe('DeptTree', () => {
  afterEach(() => { document.body.innerHTML = '' })

  const NODES: DeptTreeNode[] = [{
    id: 'root',
    name: '嘉创科技',
    children: [
      { id: 'tech', name: '技术中心' },
      { id: 'mkt', name: '市场部' },
    ],
  }]

  it('两层节点渲染三行; 点子行 → selected 变该 id 且 emit pick; 选中行高亮并显示 badge', async () => {
    const picks: string[] = []
    const m = mount(DeptTree, {
      nodes: NODES,
      selected: '',
      'onUpdate:selected': (v: string) => { m.state.selected = v },
      badgeOf: (n: DeptTreeNode) => (n.id === 'tech' ? '32 人' : ''),
      onPick: (id: string) => { picks.push(id) },
    })
    expect(qa(m.host, '.dt-row')).toHaveLength(3)
    expect(m.host.textContent).toContain('嘉创科技')
    // badge 只在选中节点上出现 (未选 = 全树无 badge)
    expect(q(m.host, '.dt-row .badge')).toBeNull()
    qa(m.host, '.dt-row')[1]!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(m.state.selected).toBe('tech')
    expect(picks).toEqual(['tech'])
    const sel = qa(m.host, '.dt-row')[1]!
    expect(sel.classList.contains('bg-accent-soft')).toBe(true)
    expect(q(sel, '.badge')!.textContent?.trim()).toBe('32 人')
    m.unmount()
  })

  it('点父行整行 → 子行从 DOM 消失且同时选中 (三轮定案 14: 整行点击, 箭头仅视觉)', async () => {
    const picks: string[] = []
    const m = mount(DeptTree, {
      nodes: NODES,
      selected: '',
      'onUpdate:selected': (v: string) => { m.state.selected = v },
      onPick: (id: string) => { picks.push(id) },
    })
    qa(m.host, '.dt-row')[0]!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(qa(m.host, '.dt-row')).toHaveLength(1)
    expect(picks).toEqual(['root'])
    expect(m.state.selected).toBe('root')
    m.unmount()
  })

  it('multiple: 每行 checkbox; 点 checkbox/行本体都只切本节点 id, 不 emit pick, 无选中高亮与 badge', async () => {
    const picks: string[] = []
    const m = mount(DeptTree, {
      nodes: NODES,
      multiple: true,
      checked: [],
      'onUpdate:checked': (v: string[]) => { m.state.checked = v },
      selected: 'tech',
      badgeOf: () => '32 人',
      onPick: (id: string) => { picks.push(id) },
    })
    expect(qa(m.host, 'input[type="checkbox"]')).toHaveLength(3)
    expect(q(m.host, '.badge')).toBeNull()
    expect(qa(m.host, '.dt-row')[1]!.classList.contains('bg-accent-soft')).toBe(false)
    qa(m.host, 'input[type="checkbox"]')[1]!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(m.state.checked).toEqual(['tech'])
    // 点行本体 = 切 checkbox; 勾父只勾自己, 不递归勾子级
    qa(m.host, '.dt-row')[0]!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(m.state.checked).toEqual(['tech', 'root'])
    expect(picks).toEqual([])
    m.unmount()

    // disabled: checkbox 与行本体都翻不动勾选 (上层「全选」接管时用)
    const d = mount(DeptTree, {
      nodes: NODES,
      multiple: true,
      disabled: true,
      checked: [],
      'onUpdate:checked': (v: string[]) => { d.state.checked = v },
    })
    qa(d.host, '.dt-row')[1]!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(d.state.checked).toEqual([])
    d.unmount()
  })
})

describe('FilterAside', () => {
  afterEach(() => { document.body.innerHTML = '' })

  const GROUPS: AsideGroup[] = [
    { key: 'dim', title: '业务维度', options: ['弱电工程', '安防'], note: (o) => (o === '安防' ? '3 个' : '') },
  ]

  it('勾选一项 → selected 落该组该值; 收起 → 40px 窄条 + 已选数气泡', async () => {
    const m = mount(FilterAside, {
      groups: GROUPS,
      selected: {},
      'onUpdate:selected': (v: Record<string, string[]>) => { m.state.selected = v },
    })
    expect(m.host.textContent).toContain('业务维度')
    const box = qa(m.host, 'input[type="checkbox"]')[0] as HTMLInputElement
    box.checked = true
    box.dispatchEvent(new Event('change', { bubbles: true }))
    await nextTick()
    expect(m.state.selected).toEqual({ dim: ['弱电工程'] })

    const collapse = qa(m.host, 'button').find((b) => b.textContent?.includes('收起'))!
    collapse.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    // 收起态 = 40px 窄条, 整条是按钮 (三轮重画: 点任意处展开)
    const rail = q(m.host, 'button[aria-label="展开筛选栏"]')!
    expect(rail).not.toBeNull()
    expect(rail.classList.contains('w-10')).toBe(true)
    expect(rail.textContent).toContain('1')
    // 收窄后分组列表不再渲染
    expect(m.host.textContent).not.toContain('业务维度')
    m.unmount()
  })

  it('筛选项搜索: 只命中选项时组内只留命中项; 命中组名则整组显示', async () => {
    const m = mount(FilterAside, { groups: GROUPS, selected: {} })
    const inp = q(m.host, 'input.inp') as HTMLInputElement
    inp.value = '安防'
    inp.dispatchEvent(new Event('input'))
    await nextTick()
    expect(qa(m.host, 'label').map((l) => l.textContent?.trim())).toEqual(['安防3 个'])

    inp.value = '业务'
    inp.dispatchEvent(new Event('input'))
    await nextTick()
    expect(qa(m.host, 'label')).toHaveLength(2)
    m.unmount()
  })

  it('清空钮把全部已选清回空', async () => {
    const m = mount(FilterAside, {
      groups: GROUPS,
      selected: { dim: ['安防'] },
      'onUpdate:selected': (v: Record<string, string[]>) => { m.state.selected = v },
    })
    qa(m.host, 'button').find((b) => b.textContent?.trim() === '清空')!
      .dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(m.state.selected).toEqual({})
    m.unmount()
  })
})

describe('KvSection', () => {
  afterEach(() => { document.body.innerHTML = '' })

  const ITEMS: KvItem[] = [
    { k: '客户编号', v: 'KH-0012' },
    { k: '所属行业', v: '广告传媒' },
    { k: '开票抬头', v: '杭州星野传媒有限公司2026年度框架协议及补充条款说明' },
  ]

  it('title 渲染为节标题; 三项落三个 kv-item; 值长 >24 字自动 wide', () => {
    const m = mount(KvSection, { title: '基本信息', items: ITEMS })
    expect(m.host.textContent).toContain('基本信息')
    const cells = qa(m.host, '.kv-item')
    expect(cells).toHaveLength(3)
    expect(cells[0]!.textContent).toContain('KH-0012')
    expect(cells[2]!.classList.contains('wide')).toBe(true)
    expect(cells[0]!.classList.contains('wide')).toBe(false)
    m.unmount()
  })

  it('无 title 不渲染节标题; slot 字段由具名插槽整格接管', () => {
    const m = mount(KvSection, {
      items: [{ k: '标签', v: '', slot: 'tags' }],
    }, {
      tags: () => h('span', { class: 'tag-chip' }, '派生'),
    })
    expect(m.host.textContent).not.toContain('基本信息')
    expect(q(m.host, '.kv-v .tag-chip')!.textContent).toBe('派生')
    m.unmount()
  })
})
