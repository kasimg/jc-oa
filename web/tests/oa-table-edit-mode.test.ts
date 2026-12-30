// 可编辑表格编辑态 (薪资档案编辑形态刀 2026-11-29) · OaTable 四开关正反例 + 跨页全选语义
// 钉对使用者承诺的行为 (I2): ① editing=false 锁灰且点格不进编辑; ② batchAssign + 勾选出批量赋值入口,
// 确认后逐行 onSave; ③ pasteFill 多格粘贴弹确认; ④ 不传新 props 的老表格行为不变; ⑤ 查看态无批量入口;
// ⑥ select 编辑器列不参与批量赋值; ⑦ 传 batchRows 时表头全选只增删当前页键、保留其它页 (服务端分页与
// 前端切片各一条), 未传时整体替换不变。
// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, ref } from 'vue'
import type { Component } from 'vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { flushPromises } from './helpers/flushPromises'
import { pickOa } from './helpers/oa-select'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

interface Row {
  id: number
  name: string
  a: number
  c: string
}

const ROWS: Row[] = Array.from({ length: 25 }, (_, i) => ({
  id: i + 1, name: `员工${i + 1}`, a: (i + 1) * 100, c: '',
}))

const editableCols = (onSave: (row: Row, col: OaCol<Row>, v: string | number) => Promise<void>): OaCol<Row>[] => [
  { key: 'name', title: '员工', strong: true },
  { key: 'a', title: '基本工资', type: 'editable', num: true, onSave },
  { key: 'c', title: '备注', type: 'editable', onSave },
]

interface MountOpts {
  rows?: Row[]
  total?: number
  pageSize?: number
  selected?: number[]
  editing?: boolean
  selectable?: boolean
  batchAssign?: boolean
  batchRows?: Row[]
  pasteFill?: boolean
}

function mountTable(cols: OaCol<Row>[], opts: MountOpts = {}): {
  host: HTMLElement
  selected: ReturnType<typeof ref<number[]>>
  page: ReturnType<typeof ref<number>>
  results: Record<string, unknown>[]
  unmount: () => void
} {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const page = ref(1)
  const pageSize = ref(opts.pageSize ?? 20)
  const selected = ref<number[]>(opts.selected ?? [])
  const results: Record<string, unknown>[] = []
  const Shell = defineComponent(() => () => h(OaTable as Component, {
    cols,
    rows: opts.rows ?? ROWS,
    total: opts.total,
    rowKey: (r: Row) => r.id,
    page: page.value,
    pageSize: pageSize.value,
    selected: selected.value,
    editing: opts.editing ?? true,
    selectable: opts.selectable ?? false,
    batchAssign: opts.batchAssign ?? false,
    batchRows: opts.batchRows,
    pasteFill: opts.pasteFill ?? false,
    'onUpdate:page': (v: number) => { page.value = v },
    'onUpdate:pageSize': (v: number) => { pageSize.value = v },
    'onUpdate:selected': (v: number[]) => { selected.value = v },
    onBulkResult: (r: Record<string, unknown>) => { results.push(r) },
  }))
  const app = createApp(Shell)
  app.mount(host)
  const unmount = (): void => {
    app.unmount()
    host.remove()
  }
  return { host, selected, page, results, unmount }
}

const bodyRows = (host: HTMLElement): HTMLTableRowElement[] => [...host.querySelectorAll<HTMLTableRowElement>('tbody tr')]
const headerCheck = (host: HTMLElement): HTMLInputElement => host.querySelector<HTMLInputElement>('thead input[type="checkbox"]')!
const rowCheck = (tr: HTMLTableRowElement): HTMLInputElement => tr.querySelector<HTMLInputElement>('td input[type="checkbox"]')!
const buttonWith = (host: HTMLElement, text: string): HTMLButtonElement | undefined =>
  [...host.querySelectorAll('button')].find((b) => b.textContent?.includes(text))
const flush = async (): Promise<void> => { await flushPromises(); await nextTick() }

describe('OaTable 编辑态 (editing)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('editing=false: 全部 editable 格锁灰, 点格不进编辑', async () => {
    const m = mountTable(editableCols(async () => {}), { editing: false })
    const cell = bodyRows(m.host)[0]!.querySelector<HTMLElement>('td:nth-child(2) .oa-ecell')!
    expect(cell.className).toContain('locked')
    cell.click()
    await nextTick()
    expect(m.host.querySelector('tbody input')).toBeNull()
    m.unmount()
  })

  it('不传 editing 的老表格: 可编辑格照常点开', async () => {
    const m = mountTable(editableCols(async () => {}))
    const cell = bodyRows(m.host)[0]!.querySelector<HTMLElement>('td:nth-child(2) .oa-ecell')!
    expect(cell.className).not.toContain('locked')
    cell.click()
    await nextTick()
    expect(cell.querySelector('input')).not.toBeNull()
    m.unmount()
  })
})

describe('OaTable 批量赋值 (batchAssign + batchRows)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('勾选出入口 → 选列填值应用 → 确认框写明行数/列名 → 逐行 onSave → bulkResult', async () => {
    const onSave = vi.fn<(row: Row, col: OaCol<Row>, v: string | number) => Promise<void>>(async () => {})
    const m = mountTable(editableCols(onSave), { selectable: true, batchAssign: true })
    rowCheck(bodyRows(m.host)[0]!).click()
    await nextTick()
    rowCheck(bodyRows(m.host)[1]!).click()
    await nextTick()
    expect(m.host.textContent).toContain('已选 2 项')
    buttonWith(m.host, '批量赋值')!.click()
    await nextTick()

    await pickOa({ element: m.host }, '.oas', '基本工资')
    const inp = m.host.querySelector<HTMLInputElement>('input.inp')!
    inp.value = '300'
    inp.dispatchEvent(new Event('input'))
    await nextTick()
    buttonWith(m.host, '应用')!.click()
    await nextTick()
    expect(m.host.textContent).toContain('将覆盖 2 行 × 1 列（基本工资）')
    buttonWith(m.host, '确认赋值')!.click()
    await flush()
    expect(onSave.mock.calls.map((c) => [c[0].id, c[1].key, c[2]])).toEqual([
      [1, 'a', 300], [2, 'a', 300],
    ])
    expect(m.results).toEqual([{ kind: 'batch', ok: 2, fail: 0, error: '', failed: [] }])
    m.unmount()
  })

  it('查看态无批量入口 (selectable 仍真也不出钮)', async () => {
    const m = mountTable(editableCols(async () => {}), {
      selectable: true, batchAssign: true, editing: false, selected: [1],
    })
    expect(m.host.textContent).toContain('已选 1 项')
    expect(buttonWith(m.host, '批量赋值')).toBeUndefined()
    m.unmount()
  })

  it('select 编辑器列不参与批量赋值 (无可用列 = 无入口)', async () => {
    const cols: OaCol<Row>[] = [
      { key: 'name', title: '员工' },
      { key: 'c', title: '班次', type: 'editable', onSave: async () => {}, options: () => [{ v: '1', t: '早' }] },
    ]
    const m = mountTable(cols, { selectable: true, batchAssign: true, selected: [1] })
    expect(m.host.textContent).toContain('已选 1 项')
    expect(buttonWith(m.host, '批量赋值')).toBeUndefined()
    m.unmount()
  })

  it('不传 batchAssign 的老表格: 勾选后无批量入口', async () => {
    const m = mountTable(editableCols(async () => {}), { selectable: true })
    rowCheck(bodyRows(m.host)[0]!).click()
    await nextTick()
    expect(m.host.textContent).toContain('已选 1 项')
    expect(buttonWith(m.host, '批量赋值')).toBeUndefined()
    m.unmount()
  })
})

describe('OaTable pasteFill 正例 (多格粘贴弹确认)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('pasteFill=true: 输入框粘多格弹确认框 (逐格保存见 oa-table-paste.test.ts)', async () => {
    const m = mountTable(editableCols(async () => {}), { pasteFill: true })
    const cell = bodyRows(m.host)[0]!.querySelector<HTMLElement>('td:nth-child(2) .oa-ecell')!
    cell.click()
    await nextTick()
    const e = new Event('paste', { bubbles: true, cancelable: true })
    Object.defineProperty(e, 'clipboardData', { value: { getData: (): string => '1\t2' } })
    cell.querySelector<HTMLInputElement>('input')!.dispatchEvent(e)
    await flush()
    expect(e.defaultPrevented).toBe(true)
    expect(m.host.textContent).toContain('确认粘贴')
    m.unmount()
  })
})

describe('OaTable 表头全选跨页语义 (batchRows)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('前端切片 + batchRows: 只增删当前页键, 保留其它页; 再取消只减当前页', async () => {
    const m = mountTable(editableCols(async () => {}), { selectable: true, selected: [25], batchRows: [ROWS[24]!] })
    headerCheck(m.host).click()
    await nextTick()
    expect(m.selected.value).toEqual([25, ...ROWS.slice(0, 20).map((r) => r.id)])
    headerCheck(m.host).click()
    await nextTick()
    expect(m.selected.value).toEqual([25])
    m.unmount()
  })

  it('服务端分页 + batchRows: 当前页键增删, 其它页保留', async () => {
    const m = mountTable(editableCols(async () => {}), {
      rows: ROWS.slice(2, 4), total: 4, pageSize: 2, selectable: true, selected: [1, 2], batchRows: ROWS.slice(0, 2),
    })
    expect(m.page.value).toBe(1)
    headerCheck(m.host).click()
    await nextTick()
    expect(m.selected.value).toEqual([1, 2, 3, 4])
    headerCheck(m.host).click()
    await nextTick()
    expect(m.selected.value).toEqual([1, 2])
    m.unmount()
  })

  it('未传 batchRows: 维持整体替换 (勾选 = rows 全量键, 取消 = 空)', async () => {
    const m = mountTable(editableCols(async () => {}), { selectable: true })
    headerCheck(m.host).click()
    await nextTick()
    expect(m.selected.value).toEqual(ROWS.map((r) => r.id))
    headerCheck(m.host).click()
    await nextTick()
    expect(m.selected.value).toEqual([])
    m.unmount()
  })
})