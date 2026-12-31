// @vitest-environment jsdom
// 表头合并排序筛选与单行极简顶栏行为测试 (Ticket 01)
// 覆盖: OaTable / ListPane 双轨 (前端全量自动模式 + 服务端 facetLoader 模式)、四态表头图标、
// Teleport 合并浮层 (双胶囊三态排序、多选草稿/确定/取消/重置本列、日期双分签互斥、数值区间快捷、
// 框内搜索与按包含文本筛选、200 项截断提示)、冲突琥珀 (0)、顶栏合并胶囊、筛选清空勾选/排序保留勾选。
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, ref } from 'vue'
import type { Component } from 'vue'
import ListPane from '@/components/ListPane.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { BLANK_FILTER_VALUE, type ColumnFilterMap, type FacetLoader, type TableSortState } from '@/biz/tableFilter'
import { vOaTip } from '@/components/oaTip'
import { flushPromises } from './helpers/flushPromises'

interface DemoRow {
  id: number
  name: string
  customer: string
  tags: string[]
  state: string
  amount: number | null
  started: string
}

const DEMO_ROWS: DemoRow[] = [
  { id: 1, name: 'Alpha标注', customer: '甲客户', tags: ['标注', '质检'], state: '执行中', amount: 100, started: '2026-01-10' },
  { id: 2, name: 'Beta审核', customer: '甲客户', tags: ['审核'], state: '已验收', amount: 200, started: '2026-02-15' },
  { id: 3, name: 'Gamma清洗', customer: '乙客户', tags: ['标注'], state: '执行中', amount: 0, started: '' },
  { id: 4, name: 'Delta导出', customer: '', tags: [], state: '试标中', amount: null, started: '2026-01-20' },
]

const DEMO_COLS: OaCol<DemoRow>[] = [
  { key: 'name', title: '项目', filterType: 'text' },
  { key: 'customer', title: '客户', filterType: 'enum', filterValue: (r) => r.customer },
  { key: 'tags', title: '标签', filterType: 'multi', filterValues: (r) => r.tags, text: (r) => r.tags.join('、') || '—' },
  { key: 'state', title: '状态', filterType: 'enum' },
  { key: 'amount', title: '应收', num: true, filterType: 'num', filterValue: (r) => r.amount },
  { key: 'started', title: '开始时间', filterType: 'date', filterValue: (r) => r.started },
  { key: 'op', title: '操作', type: 'actions', acts: () => [{ k: 'view', t: '查看', icon: 'eye' }] },
]

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function mountShell(opts: {
  useListPane?: boolean
  rows?: DemoRow[]
  total?: number
  facetLoader?: FacetLoader
  selectable?: boolean
  searchEnabled?: boolean
  pageSize?: number
} = {}) {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const page = ref(1)
  const pageSize = ref(opts.pageSize ?? 10)
  const selected = ref<(string | number)[]>([])
  const search = ref('')
  const colFilters = ref<ColumnFilterMap>({})
  const sort = ref<TableSortState>({ key: '', dir: '' })

  const Shell = defineComponent(() => () => {
    const commonProps = {
      headerFilter: true,
      cols: DEMO_COLS,
      rows: opts.rows ?? DEMO_ROWS,
      rowKey: (r: DemoRow) => r.id,
      total: opts.total,
      facetLoader: opts.facetLoader,
      selectable: opts.selectable ?? false,
      page: page.value,
      pageSize: pageSize.value,
      selected: selected.value,
      colFilters: colFilters.value,
      sort: sort.value,
      'onUpdate:page': (v: number) => { page.value = v },
      'onUpdate:pageSize': (v: number) => { pageSize.value = v },
      'onUpdate:selected': (v: (string | number)[]) => { selected.value = v },
      'onUpdate:colFilters': (v: ColumnFilterMap) => { colFilters.value = v },
      'onUpdate:sort': (v: TableSortState) => { sort.value = v },
    }
    if (opts.useListPane) {
      return h(ListPane as Component, {
        ...commonProps,
        searchEnabled: opts.searchEnabled ?? true,
        search: search.value,
        'onUpdate:search': (v: string) => { search.value = v },
      })
    }
    return h(OaTable as Component, commonProps)
  })

  const app = createApp(Shell)
  app.directive('oa-tip', vOaTip)
  app.mount(host)
  return {
    host,
    page,
    pageSize,
    selected,
    search,
    colFilters,
    sort,
    unmount: () => {
      app.unmount()
      host.remove()
    },
  }
}

function getTrigger(host: HTMLElement, colKey: string): HTMLElement {
  const el = host.querySelector<HTMLElement>(`[data-col-key="${colKey}"]`)
  if (!el) throw new Error(`找不到列头触发器: ${colKey}`)
  return el
}

function getPopover(): HTMLElement {
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')
  if (!pop) throw new Error('表头筛选浮层未打开')
  return pop
}

function clickButtonIn(root: ParentNode, label: string): void {
  const btn = [...root.querySelectorAll<HTMLButtonElement>('button')]
    .find((b) => b.textContent?.trim() === label)
  if (!btn) throw new Error(`找不到按钮「${label}」`)
  btn.click()
}

describe('OaTable / ListPane 表头合并排序筛选核心交互', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('数据列默认常驻 idle 下三角触发器，操作列无触发器；点列头打开 Teleport 浮层', async () => {
    const m = mountShell()
    expect(getTrigger(m.host, 'customer').dataset.filterState).toBe('idle')
    expect(getTrigger(m.host, 'name').dataset.filterState).toBe('idle')
    expect(m.host.querySelector('[data-col-key="op"]')).toBeNull()

    getTrigger(m.host, 'customer').click()
    await tick()
    const pop = getPopover()
    expect(pop.parentElement).toBe(document.body)
    expect(pop.textContent).toContain('甲客户')
    expect(pop.textContent).toContain('乙客户')
    expect(pop.textContent).toContain('（空白）')

    // 按 Escape 关闭并丢弃未确认草稿
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await tick()
    expect(document.body.querySelector('[data-testid="oa-hf-popover"]')).toBeNull()
    m.unmount()
  })

  it('浮层顶部双胶囊三态排序: 即点即生效并关闭，再点已激活方向恢复默认序，且保留勾选仅回第一页', async () => {
    const m = mountShell({ selectable: true, pageSize: 2 })
    m.selected.value = [1]
    m.page.value = 2
    await tick()

    // 数值列排序胶囊文案: 从小到大 / 从大到小
    getTrigger(m.host, 'amount').click()
    await tick()
    const pop1 = getPopover()
    clickButtonIn(pop1, '从大到小')
    await tick()

    expect(document.body.querySelector('[data-testid="oa-hf-popover"]')).toBeNull()
    expect(m.sort.value).toEqual({ key: 'amount', dir: 'desc' })
    expect(getTrigger(m.host, 'amount').dataset.filterState).toBe('sort')
    expect(m.page.value).toBe(1)
    expect(m.selected.value).toEqual([1]) // 仅改排序保留勾选!
    expect([...m.host.querySelectorAll('tbody tr')].map((tr) => tr.textContent)).toSatisfy((texts: string[]) =>
      texts[0]!.includes('Beta审核') && texts[1]!.includes('Alpha标注'),
    )

    // 再点「从大到小」恢复默认序
    getTrigger(m.host, 'amount').click()
    await tick()
    clickButtonIn(getPopover(), '从大到小')
    await tick()
    expect(m.sort.value).toEqual({ key: '', dir: '' })
    expect(getTrigger(m.host, 'amount').dataset.filterState).toBe('idle')
    m.unmount()
  })

  it('多选勾选草稿态变更不提交，点「确定」生效并清空勾选；「重置本列」同清排序与筛选', async () => {
    const m = mountShell({ selectable: true })
    m.selected.value = [1, 2]
    m.sort.value = { key: 'customer', dir: 'asc' }
    await tick()

    getTrigger(m.host, 'customer').click()
    await tick()
    const pop = getPopover()
    const checkbox = [...pop.querySelectorAll<HTMLLabelElement>('label')]
      .find((l) => l.textContent?.includes('甲客户'))
      ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
    expect(checkbox).toBeTruthy()
    checkbox!.click()
    await tick()

    // 草稿未确认前尚未生效
    expect(m.colFilters.value).toEqual({})
    expect(m.host.querySelectorAll('tbody tr')).toHaveLength(4)

    clickButtonIn(pop, '确定')
    await tick()
    expect(m.colFilters.value).toEqual({ customer: { values: ['甲客户'] } })
    expect(m.selected.value).toEqual([]) // 筛选变化清空勾选!
    expect(m.host.querySelectorAll('tbody tr')).toHaveLength(2)
    expect(getTrigger(m.host, 'customer').dataset.filterState).toBe('both')

    // 点开再点「重置本列」同时清本列筛选与排序
    getTrigger(m.host, 'customer').click()
    await tick()
    clickButtonIn(getPopover(), '重置本列')
    await tick()
    expect(m.colFilters.value).toEqual({})
    expect(m.sort.value).toEqual({ key: '', dir: '' })
    expect(m.host.querySelectorAll('tbody tr')).toHaveLength(4)
    m.unmount()
  })

  it('日期列双分签互斥切换: 日期区间 ↔ 按月勾选', async () => {
    const m = mountShell()
    getTrigger(m.host, 'started').click()
    await tick()
    let pop = getPopover()
    expect(pop.textContent).toContain('从早到晚')
    expect(pop.textContent).toContain('日期区间')
    expect(pop.textContent).toContain('按月勾选')

    // 先按日期区间筛选（自绘单框 OaRangeField，无原生 input[type="date"]）
    expect(pop.querySelector('input[type="date"]')).toBeNull()
    const rangeTrig = pop.querySelector<HTMLElement>('[data-testid="oa-range-trigger"]')
    expect(rangeTrig).toBeTruthy()
    rangeTrig!.click()
    await tick()
    const rangePop = document.body.querySelector<HTMLElement>('[data-testid="oa-range-popover"]')!
    // 预设跳到目标月或直接选 2026-01：先点「本年」切到 2026，再通过上月按钮翻至 2026-01，
    // 这里直接先点「本年」后切到 2026-01-01 ~ 2026-01-31 更稳妥：
    clickButtonIn(rangePop, '本年')
    await tick()
    rangeTrig!.click()
    await tick()
    const rangePop2 = document.body.querySelector<HTMLElement>('[data-testid="oa-range-popover"]')!
    rangePop2.querySelector<HTMLButtonElement>('[data-date="2026-01-01"]')!.click()
    await tick()
    rangePop2.querySelector<HTMLButtonElement>('[data-date="2026-01-31"]')!.click()
    await tick()
    clickButtonIn(pop, '确定')
    await tick()
    expect(m.colFilters.value.started).toEqual({ dateMode: 'range', min: '2026-01-01', max: '2026-01-31' })
    expect(m.host.querySelectorAll('tbody tr')).toHaveLength(2) // Alpha(01-10), Delta(01-20)

    // 切到「按月勾选」提交后，自动清除区间条件
    getTrigger(m.host, 'started').click()
    await tick()
    pop = getPopover()
    clickButtonIn(pop, '按月勾选')
    await tick()
    const blankChk = [...pop.querySelectorAll<HTMLLabelElement>('label')]
      .find((l) => l.textContent?.includes('（空白）'))
      ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
    blankChk!.click()
    await tick()
    clickButtonIn(pop, '确定')
    await tick()
    expect(m.colFilters.value.started).toEqual({ dateMode: 'month', values: [BLANK_FILTER_VALUE] })
    expect(m.host.querySelectorAll('tbody tr')).toHaveLength(1) // Gamma('')
    m.unmount()
  })

  it('数值列快捷条件「等于 0」「大于 0」与自定义区间', async () => {
    const m = mountShell()
    getTrigger(m.host, 'amount').click()
    await tick()
    const pop = getPopover()
    clickButtonIn(pop, '等于 0')
    await tick()
    clickButtonIn(pop, '确定')
    await tick()
    expect(m.colFilters.value.amount).toEqual({ min: '0', max: '0' })
    expect(m.host.querySelectorAll('tbody tr')).toHaveLength(1)
    expect(m.host.textContent).toContain('Gamma清洗')
    m.unmount()
  })

  it('文本搜索框「按包含『xxx』筛选」直接过滤子串', async () => {
    const m = mountShell()
    getTrigger(m.host, 'name').click()
    await tick()
    const pop = getPopover()
    const searchInp = pop.querySelector<HTMLInputElement>('input[type="search"], input[data-testid="hf-search"]')!
    searchInp.value = 'Gamma'
    searchInp.dispatchEvent(new Event('input', { bubbles: true }))
    await tick()
    const containsBtn = [...pop.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('按包含「Gamma」筛选'))
    expect(containsBtn).toBeTruthy()
    containsBtn!.click()
    await tick()
    expect(m.colFilters.value.name).toEqual({ contains: 'Gamma' })
    expect(m.host.querySelectorAll('tbody tr')).toHaveLength(1)
    expect(m.host.textContent).toContain('Gamma清洗')
    m.unmount()
  })

  it('ListPane 极简顶栏: 合并胶囊折叠(>2项)、点击胶囊直开浮层、冲突态琥珀 (0) 与空态「清空全部筛选」', async () => {
    const m = mountShell({ useListPane: true })
    // 设状态=已验收 + 客户=乙客户 (交集为 0 条 -> 冲突)
    m.colFilters.value = {
      state: { values: ['已验收', '执行中', '试标中'] },
      customer: { values: ['乙客户'] },
    }
    await tick()

    // >2 项折叠为「已验收 等 3 项」
    expect(m.host.textContent).toContain('状态：已验收 等 3 项')
    expect(m.host.textContent).toContain('客户：乙客户')

    // 冲突场景: 把 state 改成只选「已验收」与「乙客户」冲突
    m.colFilters.value = {
      state: { values: ['已验收'] },
      customer: { values: ['乙客户'] },
    }
    await tick()
    expect(m.host.textContent).toContain('状态：已验收 (0)')
    expect(m.host.textContent).toContain('客户：乙客户 (0)')
    expect(m.host.textContent).toContain('清空全部筛选')

    // 点胶囊主体打开该列浮层
    const chipBtn = [...m.host.querySelectorAll<HTMLButtonElement>('[data-testid="filter-chip-open"]')]
      .find((b) => b.textContent?.includes('状态：已验收'))!
    chipBtn.click()
    await tick()
    const pop = getPopover()
    expect(pop.textContent).toContain('(0)')

    // 点空态「清空全部筛选」恢复全部数据
    clickButtonIn(m.host, '清空全部筛选')
    await tick()
    expect(m.colFilters.value).toEqual({})
    expect(m.host.querySelectorAll('tbody tr')).toHaveLength(4)
    m.unmount()
  })

  it('服务端分页模式: 仅点开列头时懒加载 facetLoader，且 reqSeq 丢弃晚到过期响应', async () => {
    let resolveFirst!: (val: { items: { value: string; label: string; count: number }[]; totalDistinct: number; truncated: boolean }) => void
    const loader = vi.fn<FacetLoader>()
      .mockImplementationOnce(() => new Promise((r) => { resolveFirst = r }))
      .mockImplementationOnce(async () => ({
        items: [{ value: '新结果', label: '新结果', count: 9 }],
        totalDistinct: 250,
        truncated: true,
      }))

    const m = mountShell({
      rows: DEMO_ROWS.slice(0, 2),
      total: 100,
      facetLoader: loader,
    })

    // 未点开表头前不调用 facetLoader
    expect(loader).not.toHaveBeenCalled()

    getTrigger(m.host, 'customer').click()
    await nextTick()
    expect(loader).toHaveBeenCalledTimes(1)
    expect(loader).toHaveBeenLastCalledWith('customer', '', {})

    // 在首个请求未落盘前输入关键词触发第二次请求
    const pop = getPopover()
    const searchInp = pop.querySelector<HTMLInputElement>('[data-testid="hf-search"]')!
    searchInp.value = '新'
    searchInp.dispatchEvent(new Event('input', { bubbles: true }))
    // 等待防抖落盘
    await new Promise((r) => setTimeout(r, 260))
    await tick()
    expect(loader).toHaveBeenCalledTimes(2)
    expect(pop.textContent).toContain('新结果')
    expect(pop.textContent).toContain('仅显示前 1 / 250 项') // truncated 提示

    // 晚到的首次请求返回，不应覆盖当前新结果
    resolveFirst({
      items: [{ value: '过期旧项', label: '过期旧项', count: 1 }],
      totalDistinct: 1,
      truncated: false,
    })
    await tick()
    expect(pop.textContent).toContain('新结果')
    expect(pop.textContent).not.toContain('过期旧项')
    m.unmount()
  })

  it('数值快捷「大于 0 / 小于 0」使用严格不等号 minExcl/maxExcl 命中 0.001 与 -0.001', async () => {
    const tinyRows: DemoRow[] = [
      { id: 1, name: '负微小', customer: '甲', tags: [], state: '正常', amount: -0.001, started: '2026-01-01' },
      { id: 2, name: '零值', customer: '甲', tags: [], state: '正常', amount: 0, started: '2026-01-01' },
      { id: 3, name: '正微小', customer: '甲', tags: [], state: '正常', amount: 0.001, started: '2026-01-01' },
    ]
    const m = mountShell({ rows: tinyRows })
    getTrigger(m.host, 'amount').click()
    await tick()
    let pop = getPopover()
    clickButtonIn(pop, '大于 0')
    clickButtonIn(pop, '确定')
    await tick()
    expect(m.colFilters.value.amount).toEqual({ min: '0', minExcl: true })
    expect(m.host.querySelectorAll('tbody tr')).toHaveLength(1)
    expect(m.host.textContent).toContain('正微小')

    getTrigger(m.host, 'amount').click()
    await tick()
    pop = getPopover()
    clickButtonIn(pop, '小于 0')
    clickButtonIn(pop, '确定')
    await tick()
    expect(m.colFilters.value.amount).toEqual({ max: '0', maxExcl: true })
    expect(m.host.querySelectorAll('tbody tr')).toHaveLength(1)
    expect(m.host.textContent).toContain('负微小')
    m.unmount()
  })

  it('勾选复选框或按月列表内按 Enter 直接提交草稿生效', async () => {
    const m = mountShell()
    getTrigger(m.host, 'customer').click()
    await tick()
    const pop = getPopover()
    const firstCb = pop.querySelector<HTMLInputElement>('input[type="checkbox"]')!
    firstCb.checked = true
    firstCb.dispatchEvent(new Event('change', { bubbles: true }))
    await tick()

    firstCb.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }))
    await tick()
    expect(document.body.querySelector('[data-testid="oa-hf-popover"]')).toBeNull()
    expect(m.colFilters.value.customer?.values?.length).toBe(1)

    // 按月勾选面板按 Enter 提交
    getTrigger(m.host, 'started').click()
    await tick()
    const datePop = getPopover()
    clickButtonIn(datePop, '按月勾选')
    await tick()
    const monthCb = datePop.querySelector<HTMLInputElement>('input[type="checkbox"]')!
    monthCb.checked = true
    monthCb.dispatchEvent(new Event('change', { bubbles: true }))
    await tick()
    monthCb.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }))
    await tick()
    expect(document.body.querySelector('[data-testid="oa-hf-popover"]')).toBeNull()
    expect(m.colFilters.value.started?.dateMode).toBe('month')
    expect(m.colFilters.value.started?.values?.length).toBe(1)
    m.unmount()
  })

  it('裸挂 OaTable header-filter 自动渲染合并筛选胶囊条，且自定义 #empty 槽仍出「清空全部筛选」', async () => {
    const host = document.createElement('div')
    document.body.appendChild(host)
    const page = ref(1)
    const pageSize = ref(10)
    const colFilters = ref<ColumnFilterMap>({ state: { values: ['不存在状态'] } })
    const sort = ref<TableSortState>({ key: '', dir: '' })

    const app = createApp(defineComponent(() => () => h(
      OaTable as Component,
      {
        headerFilter: true,
        cols: DEMO_COLS,
        rows: DEMO_ROWS,
        rowKey: (r: DemoRow) => r.id,
        page: page.value,
        pageSize: pageSize.value,
        colFilters: colFilters.value,
        sort: sort.value,
        'onUpdate:page': (v: number) => { page.value = v },
        'onUpdate:pageSize': (v: number) => { pageSize.value = v },
        'onUpdate:colFilters': (v: ColumnFilterMap) => { colFilters.value = v },
        'onUpdate:sort': (v: TableSortState) => { sort.value = v },
      },
      {
        empty: () => h('div', { 'data-testid': 'custom-empty' }, '自定义空态说明'),
      },
    )))
    app.directive('oa-tip', vOaTip)
    app.mount(host)
    await tick()

    expect(host.querySelector('[data-testid="custom-empty"]')?.textContent).toBe('自定义空态说明')
    expect(host.textContent).toContain('状态：不存在状态')
    const clearBtn = [...host.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.trim() === '清空全部筛选')
    expect(clearBtn).toBeTruthy()
    clearBtn!.click()
    await tick()
    expect(colFilters.value).toEqual({})
    expect(host.querySelectorAll('tbody tr')).toHaveLength(DEMO_ROWS.length)

    app.unmount()
    host.remove()
  })
})

describe('OaHeaderFilterPopover 常驻已选芯片区 (工单 03)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('无已选项时不渲染空白芯片区', async () => {
    const m = mountShell()
    getTrigger(m.host, 'customer').click()
    await tick()
    const pop = getPopover()
    expect(pop.querySelector('[data-testid="hf-selected-chips"]')).toBeNull()
    expect(pop.textContent).toContain('已选 0 项')
    m.unmount()
  })

  it('勾选候选项即时渲染芯片，点 × 取消勾选并同步更新计数与复选框', async () => {
    const m = mountShell()
    getTrigger(m.host, 'customer').click()
    await tick()
    const pop = getPopover()

    const pick = (label: string) => {
      const cb = [...pop.querySelectorAll<HTMLLabelElement>('label')]
        .find((l) => l.textContent?.includes(label))
        ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
      if (!cb) throw new Error(`missing checkbox: ${label}`)
      return cb
    }

    pick('甲客户').click()
    pick('乙客户').click()
    await tick()

    expect(pop.textContent).toContain('已选 2 项')
    const chipBox = pop.querySelector<HTMLElement>('[data-testid="hf-selected-chips"]')
    expect(chipBox).toBeTruthy()
    const chips = [...pop.querySelectorAll<HTMLElement>('[data-testid="hf-selected-chip"]')]
    expect(chips.map((c) => c.textContent?.trim())).toEqual(['甲客户', '乙客户'])

    // 点击「甲客户」芯片上的 ×
    const removeFirst = chips[0]!.querySelector<HTMLButtonElement>('[data-testid="hf-selected-chip-remove"]')!
    removeFirst.click()
    await tick()

    expect(pop.textContent).toContain('已选 1 项')
    expect(pick('甲客户').checked).toBe(false)
    expect(pick('乙客户').checked).toBe(true)
    expect([...pop.querySelectorAll<HTMLElement>('[data-testid="hf-selected-chip"]')].map((c) => c.textContent?.trim())).toEqual(['乙客户'])

    // 再移除最后一项后，芯片区不占位
    pop.querySelector<HTMLButtonElement>('[data-testid="hf-selected-chip-remove"]')!.click()
    await tick()
    expect(pop.textContent).toContain('已选 0 项')
    expect(pop.querySelector('[data-testid="hf-selected-chips"]')).toBeNull()
    m.unmount()
  })

  it('搜索过滤缩小候选列表时，芯片区常驻展示全部已选项（含搜索未命中项与标签）且可直接移除', async () => {
    const loader = vi.fn<FacetLoader>()
      .mockImplementationOnce(async () => ({
        items: [
          { value: 'c1', label: '华东甲客户', count: 5 },
          { value: 'c2', label: '华南乙客户', count: 3 },
          { value: 'c3', label: '华北丙客户', count: 2 },
        ],
        totalDistinct: 3,
        truncated: false,
      }))
      .mockImplementationOnce(async () => ({
        items: [{ value: 'c3', label: '华北丙客户', count: 2 }],
        totalDistinct: 1,
        truncated: false,
      }))

    const m = mountShell({ rows: DEMO_ROWS.slice(0, 2), total: 10, facetLoader: loader })
    getTrigger(m.host, 'customer').click()
    await tick()
    const pop = getPopover()

    const cb = [...pop.querySelectorAll<HTMLLabelElement>('label')]
      .find((l) => l.textContent?.includes('华东甲客户'))
      ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
    expect(cb).toBeTruthy()
    cb!.click()
    await tick()

    // 搜索「华北」，下方列表仅剩「华北丙客户」
    const searchInp = pop.querySelector<HTMLInputElement>('[data-testid="hf-search"]')!
    searchInp.value = '华北'
    searchInp.dispatchEvent(new Event('input', { bubbles: true }))
    await new Promise((r) => setTimeout(r, 260))
    await tick()

    expect(pop.querySelectorAll('label')).toHaveLength(1)
    expect(pop.querySelector('label')?.textContent).toContain('华北丙客户')

    // 芯片区仍保留未命中的「华东甲客户」且显示原始 label
    const chips = [...pop.querySelectorAll<HTMLElement>('[data-testid="hf-selected-chip"]')]
    expect(chips.map((c) => c.textContent?.trim())).toEqual(['华东甲客户'])

    // 从芯片区直接移除
    chips[0]!.querySelector<HTMLButtonElement>('[data-testid="hf-selected-chip-remove"]')!.click()
    await tick()
    expect(pop.textContent).toContain('已选 0 项')
    expect(pop.querySelector('[data-testid="hf-selected-chips"]')).toBeNull()
    m.unmount()
  })

  it('已选项较多（超过 2 行）时芯片区限高并支持内部纵向滚动', async () => {
    const manyRows: DemoRow[] = Array.from({ length: 12 }, (_, i) => ({
      id: i + 1,
      name: `项目${i + 1}`,
      customer: `长名称客户机构编号${i + 1}`,
      tags: [],
      state: '执行中',
      amount: i * 10,
      started: '2026-01-01',
    }))
    const m = mountShell({ rows: manyRows, pageSize: 20 })
    getTrigger(m.host, 'customer').click()
    await tick()
    const pop = getPopover()

    clickButtonIn(pop, '全选当前')
    await tick()

    const chipBox = pop.querySelector<HTMLElement>('[data-testid="hf-selected-chips"]')!
    expect(chipBox).toBeTruthy()
    expect(chipBox.className).toContain('overflow-y-auto')
    expect(chipBox.className).toMatch(/max-h-\[/)
    expect(pop.querySelectorAll('[data-testid="hf-selected-chip"]')).toHaveLength(12)
    m.unmount()
  })

  it('点击「清空勾选」或「重置本列」后芯片区同步清空', async () => {
    const m = mountShell()
    getTrigger(m.host, 'customer').click()
    await tick()
    let pop = getPopover()

    clickButtonIn(pop, '全选当前')
    await tick()
    expect(pop.querySelectorAll('[data-testid="hf-selected-chip"]').length).toBeGreaterThan(0)

    clickButtonIn(pop, '清空勾选')
    await tick()
    expect(pop.textContent).toContain('已选 0 项')
    expect(pop.querySelector('[data-testid="hf-selected-chips"]')).toBeNull()

    // 重新勾选后提交，再打开点「重置本列」
    clickButtonIn(pop, '全选当前')
    await tick()
    clickButtonIn(pop, '确定')
    await tick()
    expect(m.colFilters.value.customer?.values?.length).toBeGreaterThan(0)

    getTrigger(m.host, 'customer').click()
    await tick()
    pop = getPopover()
    expect(pop.querySelectorAll('[data-testid="hf-selected-chip"]').length).toBeGreaterThan(0)
    clickButtonIn(pop, '重置本列')
    await tick()
    expect(m.colFilters.value.customer).toBeUndefined()
    expect(document.body.querySelector('[data-testid="hf-selected-chips"]')).toBeNull()
    m.unmount()
  })
})

