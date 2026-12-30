// 列表控件统一刀 刀1 (2026-11-09) · OaTable 全仓统一列表壳
// 钉组件对使用者承诺的行为 (I2 测行为): ① 列配置渲染 (text 派生/裸值兜底/num/strong);
// ② badge 列色档由列配置 tone 注入; ③ actions 列图标方钮 ≤3 全显、>3 显前 3 其余收「更多」,
//    全称文案落 aria-label, 点击回抛 act (列表优化刀 2026-11-12);
// ④ 前端切片 (rows 全量) 与服务端模式 (total + 当页 rows) 两种分页语义, 每页条数文字链换档;
// ⑤ 空态保留表头; ⑥ cell-<key> 插槽整格接管。
// 页面模板统一刀 (2026-11-17) 补: actions 空 title 落「操作」/ showHeader / pager 开关 /
// 选中条 (已选 N 项 + #batch-actions + 清除选择, 跨页计数) —— 见文件末 describe。
// 样式组件统一刀1 (2026-11-18) 补: hover 与 rowClick 解耦 (所有 tbody 行变色, 不再绑 cursor-pointer)
// + 分页条沉卡底 (root flex-1 / 分页条 mt-auto) 的形状钉 —— 见文件末 describe。
// @vitest-environment jsdom
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, reactive, ref } from 'vue'
import type { Component, VNode } from 'vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

interface Row {
  id: number
  name: string
  status: string
  amount: number
}

const ROWS: Row[] = Array.from({ length: 25 }, (_, i) => ({
  id: i + 1,
  name: `员工${i + 1}`,
  status: i % 2 === 0 ? 'on' : 'off',
  amount: (i + 1) * 100,
}))

function colsWith(acts: (r: Row) => OaRowAct[]): OaCol<Row>[] {
  return [
    { key: 'name', title: '员工', strong: true },
    {
      key: 'status',
      title: '状态',
      type: 'badge',
      tone: (r) => (r.status === 'on' ? 'up' : 'mute'),
      text: (r) => (r.status === 'on' ? '启用' : '停用'),
    },
    { key: 'amount', title: '金额', num: true, text: (r) => `${r.amount} 元` },
    { key: 'op', title: '操作', type: 'actions', acts },
  ]
}

const TWO_ACTS = (): OaRowAct[] => [
  { k: 'edit', t: '编辑', icon: 'pencil' },
  { k: 'del', t: '删除', icon: 'trash', danger: true },
]

/** 仓内无 @vue/test-utils: createApp 挂宿主壳 (oa-select.test.ts 同款 jsdom 模式) */
function mountTable(
  props: {
    cols: OaCol<Row>[]
    rows: Row[]
    total?: number
    emptyText?: string
    rowKey?: (r: Row) => number
    selectable?: boolean
    minWidth?: string
    rowClass?: (r: Row) => string
    expandedKeys?: (string | number)[]
    sortKey?: string
    sortDir?: 'asc' | 'desc' | ''
    rowClick?: (r: Row) => void
    cap?: boolean
    showHeader?: boolean
    pager?: boolean
  },
  slots: Record<string, (p: { row: Row }) => VNode | string> = {},
): {
    host: HTMLElement
    page: ReturnType<typeof ref<number>>
    pageSize: ReturnType<typeof ref<number>>
    selected: ReturnType<typeof ref<number[]>>
    expandedKeys: ReturnType<typeof ref<(string | number)[]>>
    acts: [Row, string][]
    sorts: string[]
    advances: { row: Row; col: OaCol<Row>; dir: number }[]
    unmount: () => void
  } {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const page = ref(1)
  const pageSize = ref(20)
  const selected = ref<number[]>([])
  const expandedKeys = ref<(string | number)[]>(props.expandedKeys ?? [])
  const acts: [Row, string][] = []
  const sorts: string[] = []
  const advances: { row: Row; col: OaCol<Row>; dir: number }[] = []
  const Shell = defineComponent(() => {
    // h() 推不出泛型 SFC 的 T (会钉成 unknown 致列配置逆变不兼容), 宿主壳收窄成普通 Component
    return () => h(OaTable as Component, {
      ...props,
      page: page.value,
      pageSize: pageSize.value,
      selected: selected.value,
      expandedKeys: expandedKeys.value,
      'onUpdate:page': (v: number) => { page.value = v },
      'onUpdate:pageSize': (v: number) => { pageSize.value = v },
      'onUpdate:selected': (v: number[]) => { selected.value = v },
      onAct: (row: Row, k: string) => { acts.push([row, k]) },
      onSort: (k: string) => { sorts.push(k) },
      onCellAdvance: (row: Row, col: OaCol<Row>, dir: number) => { advances.push({ row, col, dir }) },
    }, slots)
  })
  const app = createApp(Shell)
  app.mount(host)
  return { host, page, pageSize, selected, expandedKeys, acts, sorts, advances, unmount: () => app.unmount() }
}

const bodyRows = (host: HTMLElement): HTMLTableRowElement[] => [...host.querySelectorAll<HTMLTableRowElement>('tbody tr')]
const cellsOf = (tr: HTMLTableRowElement): HTMLTableCellElement[] => [...tr.querySelectorAll('td')]
/** 异步保存链 flush (editable 列: onSave promise → 组件态翻面 → 渲染) */
const flush = async (): Promise<void> => {
  await Promise.resolve()
  await nextTick()
  await nextTick()
}

describe('OaTable 列配置渲染', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('表头按列序出标题; text 派生优先, 缺省吃行同名字段; num 列表头与格都右对齐; strong 列加粗', () => {
    const m = mountTable({ cols: colsWith(TWO_ACTS), rows: ROWS })
    const ths = [...m.host.querySelectorAll('thead th')]
    expect(ths.map((t) => t.textContent?.trim())).toEqual(['员工', '状态', '金额', '操作'])
    expect(ths[2]!.classList.contains('num')).toBe(true)
    const first = cellsOf(bodyRows(m.host)[0]!)
    expect(first[0]!.textContent?.trim()).toBe('员工1') // 裸值兜底
    expect(first[0]!.classList.contains('font-semibold')).toBe(true)
    expect(first[2]!.textContent?.trim()).toBe('100 元') // text 派生
    expect(first[2]!.classList.contains('num')).toBe(true)
    m.unmount()
  })

  it('badge 列: 色档吃列配置 tone, 文案吃 text', () => {
    const m = mountTable({ cols: colsWith(TWO_ACTS), rows: ROWS })
    const [r1, r2] = bodyRows(m.host)
    const b1 = r1!.querySelector('.badge')!
    const b2 = r2!.querySelector('.badge')!
    expect(b1.classList.contains('up')).toBe(true)
    expect(b1.textContent?.trim()).toBe('启用')
    expect(b2.classList.contains('mute')).toBe(true)
    expect(b2.textContent?.trim()).toBe('停用')
    m.unmount()
  })
})

describe('OaTable actions 列 (紧凑纯文字行钮, 默认同显 2 项, 超限收「更多」 — ADR 0021)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('≤2 个全显纯文字钮: 渲染中文文案且无图标 svg, 普通蓝/danger 红/primary 蓝加粗; 点击回抛 act(row, key) 且不触发 rowClick', async () => {
    const rowClicks: Row[] = []
    const m = mountTable({
      cols: colsWith(() => [
        { k: 'seal', t: '封账', icon: 'lock', primary: true },
        { k: 'del', t: '删除', icon: 'trash', danger: true },
      ]),
      rows: ROWS,
      rowClick: (r) => rowClicks.push(r),
    })
    const btns = [...cellsOf(bodyRows(m.host)[0]!)[3]!.querySelectorAll('button')]
    expect(btns.map((b) => b.textContent?.trim())).toEqual(['封账', '删除'])
    expect(btns.every((b) => b.querySelector('svg') === null)).toBe(true)
    expect(btns.every((b) => b.classList.contains('oa-row-act'))).toBe(true)
    expect(btns.some((b) => b.classList.contains('oa-act'))).toBe(false)
    expect(btns[0]!.classList.contains('primary')).toBe(true)
    expect(btns[1]!.classList.contains('danger')).toBe(true)
    expect(m.host.querySelector('[aria-label="更多操作"]')).toBeNull()
    btns[1]!.click()
    await nextTick()
    expect(m.acts).toEqual([[ROWS[0], 'del']])
    expect(rowClicks).toEqual([])
    m.unmount()
  })

  it('3 个动作: 默认仅直显前 2 个, 第 3 个收进纯文字「更多」下拉菜单 (配微型下箭头); actsMax 可显式覆写', async () => {
    const m = mountTable({
      cols: colsWith(() => [
        { k: 'edit', t: '编辑', icon: 'pencil' },
        { k: 'seal', t: '封账', icon: 'lock', primary: true },
        { k: 'del', t: '删除', icon: 'trash', danger: true },
      ]),
      rows: ROWS,
    })
    const cell = cellsOf(bodyRows(m.host)[0]!)[3]!
    const direct = [...cell.querySelectorAll(':scope > div > button')]
    expect(direct.map((b) => b.textContent?.trim())).toEqual(['编辑', '封账'])
    expect(direct.every((b) => b.querySelector('svg') === null)).toBe(true)
    const trigger = cell.querySelector<HTMLButtonElement>('[aria-label="更多操作"]')!
    expect(trigger.textContent?.trim()).toBe('更多')
    expect(trigger.querySelector('svg')).not.toBeNull()
    trigger.click()
    await nextTick()
    const items = [...cell.querySelectorAll<HTMLButtonElement>('[role="menuitem"]')]
    expect(items.map((b) => b.textContent?.trim())).toEqual(['删除'])
    m.unmount()

    const custom = mountTable({
      cols: [
        { key: 'name', title: '员工' },
        {
          key: 'op',
          title: '操作',
          type: 'actions',
          actsMax: 3,
          acts: () => [
            { k: 'edit', t: '编辑', icon: 'pencil' },
            { k: 'seal', t: '封账', icon: 'lock', primary: true },
            { k: 'del', t: '删除', icon: 'trash', danger: true },
          ],
        },
      ],
      rows: ROWS.slice(0, 1),
    })
    const customCell = cellsOf(bodyRows(custom.host)[0]!)[1]!
    expect([...customCell.querySelectorAll(':scope > div > button')].map((b) => b.textContent?.trim())).toEqual(['编辑', '封账', '删除'])
    expect(customCell.querySelector('[aria-label="更多操作"]')).toBeNull()
    custom.unmount()
  })

  it('>2 个: 显前 2 个, 其余收进「更多」菜单 (菜单项保全称文案), 菜单项同样回抛且不触发 rowClick; disabled 透传', async () => {
    const rowClicks: Row[] = []
    const m = mountTable({
      cols: colsWith(() => [
        { k: 'detail', t: '明细', icon: 'eye' },
        { k: 'recalc', t: '重算', icon: 'refresh', disabled: true, title: '已封账不可重算' },
        { k: 'adjust', t: '改判', icon: 'pencil' },
        { k: 'urge', t: '催办', icon: 'bell' },
        { k: 'mark', t: '标记付款', icon: 'banknote' },
        { k: 'seal', t: '封账', icon: 'lock', primary: true },
      ]),
      rows: ROWS,
      rowClick: (r) => rowClicks.push(r),
    })
    const cell = cellsOf(bodyRows(m.host)[0]!)[3]!
    const direct = [...cell.querySelectorAll(':scope > div > button')]
    expect(direct.map((b) => b.textContent?.trim())).toEqual(['明细', '重算'])
    expect((direct[1] as HTMLButtonElement).disabled).toBe(true)
    expect(direct.every((b) => !b.hasAttribute('title'))).toBe(true)
    const trigger = cell.querySelector<HTMLButtonElement>('[aria-label="更多操作"]')!
    trigger.click()
    await nextTick()
    const items = [...cell.querySelectorAll<HTMLButtonElement>('[role="menuitem"]')]
    expect(items.map((b) => b.textContent?.trim())).toEqual(['改判', '催办', '标记付款', '封账'])
    items[1]!.click()
    await nextTick()
    expect(m.acts).toEqual([[ROWS[0], 'urge']])
    expect(rowClicks).toEqual([])
    m.unmount()
  })
})

describe('OaTable 分页双模式 (档位单源 TablePager)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })
  it('前端切片: rows 传全量, 按 page/pageSize 切当页; 分页条报全量条数; 翻页换片', async () => {
    const m = mountTable({ cols: colsWith(TWO_ACTS), rows: ROWS })
    expect(bodyRows(m.host)).toHaveLength(20)
    expect(m.host.textContent).toContain('共 25 条')
    m.page.value = 2
    await nextTick()
    const rows = bodyRows(m.host)
    expect(rows).toHaveLength(5)
    expect(cellsOf(rows[0]!)[0]!.textContent?.trim()).toBe('员工21')
    m.unmount()
  })

  it('服务端模式: 给 total 即 rows 原样当页渲染不再切片, 分页条报 total', () => {
    const m = mountTable({ cols: colsWith(TWO_ACTS), rows: ROWS.slice(0, 3), total: 57 })
    expect(bodyRows(m.host)).toHaveLength(3)
    expect(m.host.textContent).toContain('共 57 条')
    m.unmount()
  })

  it('每页条数文字链: 缺省 20, 点开菜单选档即换切片并回第一页 (列表优化刀 2026-11-12)', async () => {
    const m = mountTable({ cols: colsWith(TWO_ACTS), rows: ROWS })
    expect(bodyRows(m.host)).toHaveLength(20)
    expect(m.host.querySelector('[aria-label="每页 20 条，点选更改"]')).not.toBeNull()
    m.page.value = 2
    await nextTick()
    m.host.querySelector<HTMLButtonElement>('[aria-label="每页 20 条，点选更改"]')!.click()
    await nextTick()
    // 菜单项按 sizes 序 [10,20,50,100,200], 点第一项 = 10
    const item = m.host.querySelector<HTMLButtonElement>('[role="menuitem"]')
    expect(item!.textContent?.trim()).toBe('10')
    item!.click()
    await nextTick()
    expect(m.pageSize.value).toBe(10)
    expect(m.page.value).toBe(1)
    expect(bodyRows(m.host)).toHaveLength(10)
    m.unmount()
  })

  it('档位含 100/200: 菜单列 [10,20,50,100,200], 选 200 生效并回第一页', async () => {
    const m = mountTable({ cols: colsWith(TWO_ACTS), rows: ROWS })
    m.page.value = 2
    await nextTick()
    m.host.querySelector<HTMLButtonElement>('[aria-label="每页 20 条，点选更改"]')!.click()
    await nextTick()
    const items = [...m.host.querySelectorAll<HTMLButtonElement>('[role="menuitem"]')]
    expect(items.map((b) => b.textContent?.trim())).toEqual(['10', '20', '50', '100', '200'])
    items[4]!.click()
    await nextTick()
    expect(m.pageSize.value).toBe(200)
    expect(m.page.value).toBe(1)
    expect(bodyRows(m.host)).toHaveLength(25)
    m.unmount()
  })
})

describe('OaTable 高度帽 (列表优化刀: 缺省限高, 抽屉表点名豁免)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('缺省滚动区不带豁免类; cap=false 落 oa-nocap (main.css 侧解除限高, 抽屉内面板级滚动)', () => {
    const a = mountTable({ cols: colsWith(TWO_ACTS), rows: ROWS.slice(0, 2) })
    expect(a.host.querySelector('.oa-scroll')!.classList.contains('oa-nocap')).toBe(false)
    a.unmount()
    const b = mountTable({ cols: colsWith(TWO_ACTS), rows: ROWS.slice(0, 2), cap: false })
    expect(b.host.querySelector('.oa-scroll')!.classList.contains('oa-nocap')).toBe(true)
    b.unmount()
  })
})

describe('OaTable 空态与插槽', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('空态: 表头照留, 一行通栏事实陈述文案', () => {
    const m = mountTable({ cols: colsWith(TWO_ACTS), rows: [], emptyText: '该筛选下暂无记录' })
    expect(m.host.querySelectorAll('thead th')).toHaveLength(4)
    const rows = bodyRows(m.host)
    expect(rows).toHaveLength(1)
    const td = cellsOf(rows[0]!)[0]!
    expect(td.getAttribute('colspan')).toBe('4')
    expect(td.textContent?.trim()).toBe('该筛选下暂无记录')
    m.unmount()
  })

  it('cell-<key> 插槽整格接管该列渲染', () => {
    const m = mountTable(
      { cols: colsWith(TWO_ACTS), rows: ROWS.slice(0, 2) },
      { 'cell-name': ({ row }) => h('em', { class: 'slot-hit' }, `#${row.id}`) },
    )
    const hit = cellsOf(bodyRows(m.host)[1]!)[0]!.querySelector('.slot-hit')
    expect(hit?.textContent).toBe('#2')
    m.unmount()
  })
})

describe('OaTable 刀2 增能 (勾选列 / minWidth / rowClass)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('勾选列: selectable 出首列勾选, 行勾选回写 selected (rowKey 派生), 空态 colspan 含勾选列', async () => {
    const m = mountTable({
      cols: colsWith(TWO_ACTS),
      rows: ROWS.slice(0, 3),
      rowKey: (r) => r.id,
      selectable: true,
      emptyText: '暂无数据',
    })
    expect(m.host.querySelectorAll('thead th')).toHaveLength(5) // 勾选 + 4 列
    const rowChecks = (): HTMLInputElement[] => bodyRows(m.host).map((tr) => tr.querySelector<HTMLInputElement>('td input[type="checkbox"]')!)
    expect(rowChecks()).toHaveLength(3)
    rowChecks()[1]!.click()
    await nextTick()
    expect(m.selected.value).toEqual([2])
    expect(rowChecks()[1]!.checked).toBe(true)
    m.selected.value = []
    await nextTick()
    expect(rowChecks()[1]!.checked).toBe(false)
    m.unmount()
  })

  it('表头全选: 点一次选中 rows 全量 (前端切片下跨页, 非 仅当页), 再点清空; 全选态回显', async () => {
    const m = mountTable({
      cols: colsWith(TWO_ACTS),
      rows: ROWS, // 25 行 > pageSize 20: 全选须吃全量而非当页切片
      rowKey: (r) => r.id,
      selectable: true,
    })
    const headCheck = m.host.querySelector<HTMLInputElement>('thead input[type="checkbox"]')!
    expect(headCheck.checked).toBe(false)
    headCheck.click()
    await nextTick()
    expect(m.selected.value).toEqual(ROWS.map((r) => r.id)) // 25 个全量 id
    expect(m.host.querySelector<HTMLInputElement>('thead input[type="checkbox"]')!.checked).toBe(true)
    m.host.querySelector<HTMLInputElement>('thead input[type="checkbox"]')!.click()
    await nextTick()
    expect(m.selected.value).toEqual([])
    m.unmount()
  })

  it('minWidth 落 table 类保列宽; rowClass 按行注入 (停用行降透明形态)', () => {
    const m = mountTable({
      cols: colsWith(TWO_ACTS),
      rows: ROWS.slice(0, 2),
      rowKey: (r) => r.id,
      minWidth: 'min-w-[640px]',
      rowClass: (r): string => (r.id === 1 ? 'opacity-60' : ''),
    })
    const table = m.host.querySelector('table')!
    expect(table.classList.contains('min-w-[640px]')).toBe(true)
    const rows = bodyRows(m.host)
    expect(rows[0]!.classList.contains('opacity-60')).toBe(true)
    expect(rows[1]!.classList.contains('opacity-60')).toBe(false)
    m.unmount()
  })
})

describe('OaTable 展开行 (刀2批2: expandedKeys 受控 + expand 插槽整行接管)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('键集命中行渲染通栏展开行 (expand 插槽内容, colspan 含列数), 未命中行不渲染; 翻键集即收展', async () => {
    const m = mountTable(
      {
        cols: colsWith(TWO_ACTS),
        rows: ROWS.slice(0, 2),
        rowKey: (r) => r.id,
        expandedKeys: [1],
      },
      { expand: ({ row }) => h('div', { class: 'expand-hit' }, `明细#${row.id}`) },
    )
    const rows = bodyRows(m.host)
    expect(rows).toHaveLength(3) // 数据行2 + 展开行1
    expect(rows[0]!.classList.contains('oa-expand-row')).toBe(false)
    const hit = rows[1]!.querySelector('.expand-hit')!
    expect(hit.textContent).toBe('明细#1')
    expect(rows[1]!.classList.contains('oa-expand-row')).toBe(true)
    expect(rows[1]!.querySelector('td')!.getAttribute('colspan')).toBe('4')
    m.expandedKeys.value = []
    await nextTick()
    expect(bodyRows(m.host)).toHaveLength(2)
    m.unmount()
  })

  it('缺 rowKey 时键按下标派生 (与行 :key 同口径); 缺省键集全收起', () => {
    const m = mountTable(
      { cols: colsWith(TWO_ACTS), rows: ROWS.slice(0, 2), expandedKeys: [1] },
      { expand: ({ row }) => h('span', { class: 'expand-hit' }, `明细#${row.id}`) },
    )
    const rows = bodyRows(m.host)
    expect(rows).toHaveLength(3)
    expect(rows[2]!.querySelector('.expand-hit')!.textContent).toBe('明细#2')
    const none = mountTable({ cols: colsWith(TWO_ACTS), rows: ROWS.slice(0, 2) })
    expect(bodyRows(none.host)).toHaveLength(2)
    none.unmount()
    m.unmount()
  })
})

describe('OaTable 合计行 (刀2批4: foot 插槽, 组件只渲染 tfoot 壳, 全量合计归页面)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('foot 插槽渲染 tfoot 合计行, 位于 tbody 全部数据行之后', () => {
    const m = mountTable(
      { cols: colsWith(TWO_ACTS), rows: ROWS.slice(0, 2) },
      { foot: () => h('tr', { class: 'foot-hit' }, [h('td', { colspan: 4 }, '合计 300 元')]) },
    )
    const table = m.host.querySelector('table')!
    const footRow = table.querySelector('tfoot .foot-hit')!
    expect(footRow.textContent).toBe('合计 300 元')
    expect(table.lastElementChild!.tagName).toBe('TFOOT')
    m.unmount()
  })

  it('合计行内容不随前端切片翻页变: 翻页只切 tbody, tfoot 原样 (合计按页面全量算)', async () => {
    const m = mountTable(
      { cols: colsWith(TWO_ACTS), rows: ROWS }, // 25 行 > pageSize 20
      { foot: () => h('tr', [h('td', { colspan: 4 }, '合计 5000')]) },
    )
    expect(bodyRows(m.host)).toHaveLength(20)
    expect(m.host.querySelector('tfoot')!.textContent).toContain('合计 5000')
    m.page.value = 2
    await nextTick()
    expect(bodyRows(m.host)).toHaveLength(5) // 当页切片
    expect(m.host.querySelector('tfoot')!.textContent).toContain('合计 5000') // 合计不随翻页洗
    m.unmount()
  })

  it('无 foot 插槽不渲染 tfoot; 空数据时 tfoot 仍渲染 (要不要合计由页面插槽内 v-if 自决)', () => {
    const m = mountTable({ cols: colsWith(TWO_ACTS), rows: ROWS.slice(0, 1) })
    expect(m.host.querySelector('tfoot')).toBeNull()
    const empty = mountTable(
      { cols: colsWith(TWO_ACTS), rows: [] },
      { foot: () => h('tr', [h('td', { colspan: 4 }, '合计 0')]) },
    )
    expect(empty.host.querySelector('tfoot')!.textContent).toContain('合计 0')
    empty.unmount()
    m.unmount()
  })
})

describe('OaTable 刀3批1 增能 (表头排序 / rowClick / #empty 空态插槽)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('sortable 列表头出箭头 (未激活 ↕, 激活按 sortDir ↑/↓) 且可点击 emit sort; 非 sortable 列无箭头', async () => {
    const cols: OaCol<Row>[] = [
      { key: 'name', title: '员工', sortable: true },
      { key: 'status', title: '状态' },
      { key: 'amount', title: '金额', num: true, sortable: true },
    ]
    const m = mountTable({ cols, rows: ROWS.slice(0, 2) })
    const ths = [...m.host.querySelectorAll<HTMLTableCellElement>('thead th')]
    expect(ths[0]!.classList.contains('cursor-pointer')).toBe(true)
    expect(ths[0]!.textContent).toContain('↕')
    expect(ths[1]!.textContent?.trim()).toBe('状态') // 非 sortable 无箭头
    expect(ths[1]!.classList.contains('cursor-pointer')).toBe(false)
    ths[0]!.click()
    await nextTick()
    expect(m.sorts).toEqual(['name'])
    m.unmount()
    const up = mountTable({ cols, rows: ROWS.slice(0, 2), sortKey: 'name', sortDir: 'asc' })
    expect([...up.host.querySelectorAll('thead th')][0]!.textContent).toContain('↑')
    up.unmount()
    const down = mountTable({ cols, rows: ROWS.slice(0, 2), sortKey: 'amount', sortDir: 'desc' })
    expect([...down.host.querySelectorAll('thead th')][2]!.textContent).toContain('↓')
    down.unmount()
  })

  it('rowClick: 点行回抛行对象 (prop 函数形式, 同 rowClass)', async () => {
    const seen: Row[] = []
    const m = mountTable({
      cols: colsWith(TWO_ACTS),
      rows: ROWS.slice(0, 2),
      rowClick: (r) => { seen.push(r) },
    })
    cellsOf(bodyRows(m.host)[0]!)[1]!.click()
    await nextTick()
    expect(seen).toEqual([ROWS[0]])
    expect(bodyRows(m.host)[0]!.classList.contains('cursor-pointer')).toBe(true)
    m.unmount()
  })

  it('actions 钮点击只回抛 act 不触发 rowClick (冒泡已断)', async () => {
    const m = mountTable({
      cols: colsWith(TWO_ACTS),
      rows: ROWS.slice(0, 1),
      rowClick: () => { throw new Error('rowClick 不应被触发') },
    })
    const btn = cellsOf(bodyRows(m.host)[0]!)[3]!.querySelector('button')!
    btn.click()
    await nextTick()
    expect(m.acts).toEqual([[ROWS[0], 'edit']])
    m.unmount()
  })

  it('#empty 插槽空态整格接管 (自绘图标/双行词面), 缺省回落 emptyText 单行', () => {
    const m = mountTable(
      { cols: colsWith(TWO_ACTS), rows: [], emptyText: '兜底词面' },
      { empty: () => h('div', { class: 'empty-hit' }, [h('b', '没有数据'), h('p', '指引半句')]) },
    )
    const hit = m.host.querySelector('.empty-hit')!
    expect(hit.textContent).toContain('没有数据')
    expect(hit.textContent).toContain('指引半句')
    m.unmount()
    const plain = mountTable({ cols: colsWith(TWO_ACTS), rows: [], emptyText: '兜底词面' })
    expect(plain.host.textContent).toContain('兜底词面')
    plain.unmount()
  })
})

describe('OaTable 刀3批4 增能 (cellStyle td 动态 style 逃生舱)', () => {
  it('cellStyle 按行注入 td style (热力底色形态), 未配置列与不命中行无 style', () => {
    const cols: OaCol<Row>[] = [
      { key: 'name', title: '员工', cellStyle: (r) => (r.amount > 1000 ? { background: 'rgba(11,111,168,.2)' } : undefined) },
      { key: 'amount', title: '金额', num: true },
    ]
    const m = mountTable({ cols, rows: ROWS.slice(0, 15) })
    const rows = m.host.querySelectorAll('tbody tr')
    // 行1 amount=100 不命中无底色; 行14 amount=1400 命中出热力底
    expect((rows[0]!.querySelector('td') as HTMLElement).style.background).toBe('')
    expect((rows[13]!.querySelector('td') as HTMLElement).style.background).toContain('rgba(11, 111, 168')
    // 未配置 cellStyle 的列不受牵连
    expect((rows[13]!.querySelectorAll('td')[1] as HTMLElement).style.background).toBe('')
    m.unmount()
  })
})

describe('OaTable 刀C-1 增能 (editable 列类型: 三回调数据通道, 列配置即全部)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('editable 列渲染 OaEditableCell: 直显行原值, 点格出 input, 保存回抛 onSave(row, col, newValue)', async () => {
    const saves: { row: Row; col: OaCol<Row>; v: string | number }[] = []
    const rows = reactive(ROWS.slice(0, 2)) // 行内回灌要吃响应性 (真实页面 rows 是 reactive 台账)
    const cols: OaCol<Row>[] = [
      { key: 'name', title: '员工' },
      {
        key: 'amount',
        title: '金额',
        num: true,
        type: 'editable',
        onSave: (row, col, v) => {
          saves.push({ row, col, v })
          row.amount = Number(v) // 页面行内回灌 (D4①)
          return Promise.resolve()
        },
      },
    ]
    const m = mountTable({ cols, rows, rowKey: (r) => r.id })
    const cell = cellsOf(bodyRows(m.host)[0]!)[1]!
    expect(cell.textContent?.trim()).toBe('100') // 原始值直显 (不吃 text 派生)
    cell.querySelector('.oa-ecell')!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    const input = cell.querySelector<HTMLInputElement>('input')!
    input.value = '120'
    input.dispatchEvent(new Event('input'))
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))
    await flush()
    expect(saves).toHaveLength(1)
    expect(saves[0]!.row).toBe(rows[0]) // 回抛行对象 (reactive 代理, 与渲染遍历同引用)
    expect(saves[0]!.col).toBe(cols[1]) // 回抛列配置对象本身
    expect(saves[0]!.v).toBe(120) // num 列 → number 编辑器
    expect(cell.textContent).toContain('120') // 行内回灌后格显新值
    m.unmount()
  })

  it('locked 回调真值行不进编辑, 假值行可编辑 (如已点结月锁)', async () => {
    const cols: OaCol<Row>[] = [
      { key: 'name', title: '员工' },
      { key: 'amount', title: '金额', type: 'editable', onSave: async () => {}, locked: (r) => r.id === 1 },
    ]
    const m = mountTable({ cols, rows: ROWS.slice(0, 2), rowKey: (r) => r.id })
    const [r1, r2] = bodyRows(m.host)
    cellsOf(r1!)[1]!.querySelector('.oa-ecell')!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(cellsOf(r1!)[1]!.querySelector('input')).toBeNull()
    cellsOf(r2!)[1]!.querySelector('.oa-ecell')!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(cellsOf(r2!)[1]!.querySelector('input')).not.toBeNull()
    m.unmount()
  })

  it('historyLoader 桥接: 配置即显 ▲, 点开收到 (row, col) 并渲染条目', async () => {
    const hits: { row: Row; col: OaCol<Row> }[] = []
    const cols: OaCol<Row>[] = [
      { key: 'name', title: '员工' },
      {
        key: 'amount',
        title: '金额',
        type: 'editable',
        onSave: async () => {},
        historyLoader: (row, col) => {
          hits.push({ row, col })
          return Promise.resolve([{ time: '11-11 10:00', text: '100 → 120' }])
        },
      },
    ]
    const m = mountTable({ cols, rows: ROWS.slice(0, 1), rowKey: (r) => r.id })
    const cell = cellsOf(bodyRows(m.host)[0]!)[1]!
    cell.querySelector<HTMLButtonElement>('[aria-label="修改历史"]')!.click()
    await flush()
    expect(hits).toEqual([{ row: ROWS[0], col: cols[1] }])
    expect(cell.textContent).toContain('100 → 120')
    m.unmount()
  })

  it('cellAdvance 转发: 格内 Tab emit cellAdvance(row, col, dir), 跳格定位归页面', async () => {
    const cols: OaCol<Row>[] = [
      { key: 'name', title: '员工' },
      { key: 'amount', title: '金额', type: 'editable', onSave: async () => {} },
    ]
    const m = mountTable({ cols, rows: ROWS.slice(0, 1), rowKey: (r) => r.id })
    const cell = cellsOf(bodyRows(m.host)[0]!)[1]!
    cell.querySelector('.oa-ecell')!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    const input = cell.querySelector<HTMLInputElement>('input')!
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Tab', shiftKey: true }))
    await nextTick()
    expect(m.advances).toEqual([{ row: ROWS[0], col: cols[1], dir: -1 }])
    m.unmount()
  })
})

describe('OaTable 刀C-1 增能 (frozen 首列冻结: CSS sticky, 默认不冻结)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('frozen 列 th/td 挂 oa-frozen (sticky 左冻), 未声明列不挂', () => {
    const cols: OaCol<Row>[] = [
      { key: 'name', title: '员工', frozen: true },
      { key: 'amount', title: '金额', num: true },
    ]
    const m = mountTable({ cols, rows: ROWS.slice(0, 2) })
    const ths = [...m.host.querySelectorAll<HTMLTableCellElement>('thead th')]
    expect(ths[0]!.classList.contains('oa-frozen')).toBe(true)
    expect(ths[1]!.classList.contains('oa-frozen')).toBe(false)
    const rows = bodyRows(m.host)
    expect(cellsOf(rows[0]!)[0]!.classList.contains('oa-frozen')).toBe(true)
    expect(cellsOf(rows[0]!)[1]!.classList.contains('oa-frozen')).toBe(false)
    m.unmount()
  })

  it('零变化正例: 不配 editable/frozen 的既有列渲染与现状一致', () => {
    const m = mountTable({ cols: colsWith(TWO_ACTS), rows: ROWS.slice(0, 2) })
    expect(m.host.querySelectorAll('.oa-frozen')).toHaveLength(0)
    expect(m.host.querySelectorAll('.oa-ecell')).toHaveLength(0)
    // 无编辑器 input (分页器 TablePager 每页条数是按钮式 ActionMenu, 不产生 input)
    expect(m.host.querySelector('.oa-ecell input')).toBeNull()
    expect(cellsOf(bodyRows(m.host)[0]!)[0]!.textContent?.trim()).toBe('员工1')
    m.unmount()
  })
})

describe('OaTable 页面模板统一刀 (操作列表头 / showHeader / pager)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('actions 列 title 为空落「操作」; 显式 title 原样输出', () => {
    const cols: OaCol<Row>[] = [
      { key: 'name', title: '员工' },
      { key: 'op', title: '', type: 'actions', acts: TWO_ACTS },
      { key: 'op2', title: '管理', type: 'actions', acts: TWO_ACTS },
    ]
    const m = mountTable({ cols, rows: ROWS.slice(0, 2) })
    const ths = [...m.host.querySelectorAll('thead th')]
    expect(ths.map((t) => t.textContent?.trim())).toEqual(['员工', '操作', '管理'])
    m.unmount()
  })

  it('showHeader=false 无 thead (传 #th 槽也不渲染); pager=false 无分页条', () => {
    const m = mountTable(
      { cols: colsWith(TWO_ACTS), rows: ROWS.slice(0, 2), showHeader: false, pager: false },
      { th: () => h('span', { class: 'th-hit' }, '接管列头') },
    )
    expect(m.host.querySelector('thead')).toBeNull()
    expect(m.host.querySelector('.th-hit')).toBeNull()
    expect(m.host.textContent).not.toContain('共 2 条')
    expect(bodyRows(m.host)).toHaveLength(2)
    m.unmount()

    // 缺省仍渲染两支 (零变化正例)
    const d = mountTable({ cols: colsWith(TWO_ACTS), rows: ROWS.slice(0, 2) })
    expect(d.host.querySelector('thead')).not.toBeNull()
    expect(d.host.textContent).toContain('共 2 条')
    d.unmount()
  })
})

describe('OaTable 底部悬浮批量操作栏 (勾选 >0 才在底部分页区居中出现: 已选 N 项 + 批量钮槽 + 清除选择)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('勾选 1 行在底部分页区出现居中悬浮栏「已选 1 项」+ #batch-actions 槽（表头上方不再占位）; 点「清除选择」清空且整条消失', async () => {
    const m = mountTable(
      { cols: colsWith(TWO_ACTS), rows: ROWS.slice(0, 3), rowKey: (r) => r.id, selectable: true },
      { 'batch-actions': () => h('button', { class: 'batch-hit' }, '批量导出') },
    )
    const scrollEl = m.host.querySelector('.oa-scroll')!
    const barEl = (): HTMLElement | null => m.host.querySelector('[data-test="floating-batch-bar"]')
    const topBarText = (): string => (scrollEl.previousElementSibling as HTMLElement | null)?.textContent ?? ''

    // 未勾选: 无悬浮栏、无占位
    expect(barEl()).toBeNull()
    expect(topBarText()).not.toContain('已选')
    expect(m.host.querySelector('.batch-hit')).toBeNull()

    // 单选 1 行: 悬浮栏出现在滚动区之后（底部分页区），表头上方无选中条，并启用视口底吸底悬浮定位
    bodyRows(m.host)[1]!.querySelector<HTMLInputElement>('td input[type="checkbox"]')!.click()
    await nextTick()
    expect(topBarText()).not.toContain('已选')
    expect(barEl()).not.toBeNull()
    expect(barEl()!.className).toContain('sticky')
    expect(barEl()!.className).toContain('bottom-4')
    expect(barEl()!.className).toContain('pointer-events-none')
    expect((barEl()!.firstElementChild as HTMLElement).className).toContain('pointer-events-auto')
    expect(scrollEl.compareDocumentPosition(barEl()!) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    expect(barEl()!.textContent).toContain('已选 1 项')
    expect(barEl()!.querySelector('.batch-hit')!.textContent).toBe('批量导出')
    // 分页区紧随悬浮栏之后，保证总数与翻页控件独立可见
    const pagerEl = barEl()!.nextElementSibling as HTMLElement
    expect(pagerEl.textContent).toContain('共 3 条')
    expect(pagerEl.textContent).toContain('上一页')

    // 清除选择: 回写空集，悬浮栏与占位全部消失
    const clearBtn = [...barEl()!.querySelectorAll('button')].find((b) => b.textContent?.includes('清除选择'))!
    clearBtn.click()
    await nextTick()
    expect(m.selected.value).toEqual([])
    expect(barEl()).toBeNull()
    expect(m.host.querySelector('.batch-hit')).toBeNull()
    m.unmount()
  })

  it('单选 → 全选 → 逐条取消 → 清空: 数量与勾选态始终同步', async () => {
    const m = mountTable({ cols: colsWith(TWO_ACTS), rows: ROWS.slice(0, 3), rowKey: (r) => r.id, selectable: true })
    const rowChecks = (): HTMLInputElement[] => bodyRows(m.host).map((tr) => tr.querySelector<HTMLInputElement>('td input[type="checkbox"]')!)
    const barText = (): string => m.host.querySelector('[data-test="floating-batch-bar"]')?.textContent ?? ''

    rowChecks()[0]!.click()
    await nextTick()
    expect(barText()).toContain('已选 1 项')

    m.host.querySelector<HTMLInputElement>('thead input[type="checkbox"]')!.click()
    await nextTick()
    expect(barText()).toContain('已选 3 项')

    rowChecks()[1]!.click()
    await nextTick()
    expect(m.selected.value).toEqual([1, 3])
    expect(barText()).toContain('已选 2 项')

    rowChecks()[0]!.click()
    await nextTick()
    rowChecks()[2]!.click()
    await nextTick()
    expect(m.selected.value).toEqual([])
    expect(m.host.querySelector('[data-test="floating-batch-bar"]')).toBeNull()
    m.unmount()
  })

  it('跨页计数: rows 全量 25 行 / pageSize 20, 第 1 页勾 2 + 第 2 页勾 1 → 第 2 页显示「已选 3 项」', async () => {
    const m = mountTable({
      cols: colsWith(TWO_ACTS),
      rows: ROWS,
      rowKey: (r) => r.id,
      selectable: true,
    })
    const rowChecks = (): HTMLInputElement[] => bodyRows(m.host).map((tr) => tr.querySelector<HTMLInputElement>('td input[type="checkbox"]')!)
    rowChecks()[0]!.click()
    await nextTick()
    rowChecks()[1]!.click()
    await nextTick()
    expect(m.host.querySelector('[data-test="floating-batch-bar"]')?.textContent).toContain('已选 2 项')
    m.page.value = 2
    await nextTick()
    expect(bodyRows(m.host)).toHaveLength(5) // 当页切片
    rowChecks()[0]!.click()
    await nextTick()
    expect(m.host.querySelector('[data-test="floating-batch-bar"]')?.textContent).toContain('已选 3 项')
    m.unmount()
  })

  it('selectionBar=false 或非 selectable 表格不出悬浮栏（门户/自绘选中条不重复）', async () => {
    const host = document.createElement('div')
    document.body.appendChild(host)
    const page = ref(1)
    const pageSize = ref(20)
    const selected = ref<number[]>([1, 2])
    const app = createApp(defineComponent(() => () => h(OaTable as Component, {
      cols: colsWith(TWO_ACTS),
      rows: ROWS.slice(0, 3),
      rowKey: (r: Row) => r.id,
      selectable: true,
      selectionBar: false,
      page: page.value,
      pageSize: pageSize.value,
      selected: selected.value,
    })))
    app.mount(host)
    await nextTick()
    expect(host.querySelector('[data-test="floating-batch-bar"]')).toBeNull()
    app.unmount()
    host.remove()

    const plain = mountTable({ cols: colsWith(TWO_ACTS), rows: ROWS.slice(0, 2) })
    expect(plain.host.querySelector('[data-test="floating-batch-bar"]')).toBeNull()
    plain.unmount()
  })

  it('卸载后不向 document.body 残留悬浮栏（切换页面不误操作上一列表）', async () => {
    const m = mountTable({ cols: colsWith(TWO_ACTS), rows: ROWS.slice(0, 3), rowKey: (r) => r.id, selectable: true })
    bodyRows(m.host)[0]!.querySelector<HTMLInputElement>('td input[type="checkbox"]')!.click()
    await nextTick()
    expect(document.querySelector('[data-test="floating-batch-bar"]')).not.toBeNull()
    m.unmount()
    expect(document.querySelector('[data-test="floating-batch-bar"]')).toBeNull()
  })
})

describe('OaTable 悬浮栏与筛选/排序联动 (headerFilter)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('筛选变更回第 1 页并清空勾选（悬浮栏撤去）; 仅改排序回第 1 页并保留勾选（悬浮栏仍在）', async () => {
    const host = document.createElement('div')
    document.body.appendChild(host)
    const page = ref(2)
    const pageSize = ref(10)
    const selected = ref<number[]>([1, 2])
    const colFilters = ref<Record<string, { values?: string[] }>>({})
    const sort = ref<{ key: string; dir: 'asc' | 'desc' | '' }>({ key: '', dir: '' })
    const app = createApp(defineComponent(() => () => h(OaTable as Component, {
      cols: colsWith(TWO_ACTS),
      rows: ROWS,
      rowKey: (r: Row) => r.id,
      selectable: true,
      headerFilter: true,
      page: page.value,
      pageSize: pageSize.value,
      selected: selected.value,
      colFilters: colFilters.value,
      sort: sort.value,
      'onUpdate:page': (v: number) => { page.value = v },
      'onUpdate:pageSize': (v: number) => { pageSize.value = v },
      'onUpdate:selected': (v: number[]) => { selected.value = v },
      'onUpdate:colFilters': (v: Record<string, { values?: string[] }>) => { colFilters.value = v },
      'onUpdate:sort': (v: { key: string; dir: 'asc' | 'desc' | '' }) => { sort.value = v },
    })))
    app.mount(host)
    await nextTick()
    expect(host.querySelector('[data-test="floating-batch-bar"]')?.textContent).toContain('已选 2 项')

    // 仅排序: 回第 1 页，保留勾选与悬浮栏
    sort.value = { key: 'amount', dir: 'desc' }
    await nextTick()
    expect(page.value).toBe(1)
    expect(selected.value).toEqual([1, 2])
    expect(host.querySelector('[data-test="floating-batch-bar"]')?.textContent).toContain('已选 2 项')

    // 切回第 2 页后改筛选: 回第 1 页，清空勾选并撤去悬浮栏
    page.value = 2
    await nextTick()
    colFilters.value = { status: { values: ['on'] } }
    await nextTick()
    expect(page.value).toBe(1)
    expect(selected.value).toEqual([])
    expect(host.querySelector('[data-test="floating-batch-bar"]')).toBeNull()

    app.unmount()
    host.remove()
  })
})

describe('OaTable 形状钉 (2026-11-18: hover 与 rowClick 解耦 / 分页条沉卡底)', () => {
  const src = readFileSync(resolve(import.meta.dirname, '../src/components/OaTable.vue'), 'utf8')

  it('hover 选择器限定 tbody 且不再绑 cursor-pointer; 根撑满 + 分页条 mt-auto 沉卡底', () => {
    // 所有数据行默认 hover: 白行 / 斑马 B 行两档选择器都不带 cursor-pointer 限定
    expect(src).toContain('tbody tr:hover > td')
    expect(src).toContain('tbody tr.oa-stripe-b:hover > td')
    expect(src).not.toContain('.cursor-pointer:hover')
    // 分页沉底两件: 根 flex-1 吃满外壳富余高度, 分页条 mt-auto 贴卡底 (flex-none 保留)
    expect(src).toContain('class="flex min-h-0 flex-1 flex-col"')
    expect(src).toContain('class="mt-auto flex-none"')
  })
})