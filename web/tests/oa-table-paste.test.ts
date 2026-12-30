// 可编辑表格粘贴 (薪资档案编辑形态刀 2026-11-29) · oaTablePaste 纯函数 + OaTable 接线
// 钉对使用者承诺的行为 (I2): ① 拆块去末尾换行/trim; ② 表头识别按标题对齐、对不上列忽略;
// ③ 行列超范围整块拒绝 (带超出行列数)、表头一列都对不上拒绝; ④ 空白格跳过、select 列跳过、
// 数字列非有限数字计失败; ⑤ 接线: 输入框派发假 clipboardData 的 paste → 确认框 → 逐格保存 → bulkResult。
// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick } from 'vue'
import type { Component } from 'vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { pasteColsOf, resolvePastePlan, splitTsvBlock } from '@/components/oaTablePaste'
import { flushPromises } from './helpers/flushPromises'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

interface Row {
  id: number
  name: string
  a: number
  b: number
  c: string
  d: string
}

const ROWS: Row[] = [
  { id: 1, name: '员工甲', a: 100, b: 200, c: 'x', d: '早' },
  { id: 2, name: '员工乙', a: 300, b: 400, c: 'y', d: '晚' },
  { id: 3, name: '员工丙', a: 500, b: 600, c: 'z', d: '早' },
]

const save = async (): Promise<void> => {}

/** 列序 = 员工(非可编辑) + 三可编辑 + 一下拉编辑器列 (带 options) */
const COLS: OaCol<Row>[] = [
  { key: 'name', title: '员工' },
  { key: 'a', title: '基本工资', type: 'editable', num: true, onSave: save },
  { key: 'b', title: '绩效', type: 'editable', num: true, onSave: save },
  { key: 'c', title: '备注', type: 'editable', onSave: save },
  { key: 'd', title: '班次', type: 'editable', onSave: save, options: () => [{ v: '1', t: '早' }] },
]

const PASTE_COLS = pasteColsOf(COLS) // 基本工资/绩效/备注/班次

describe('splitTsvBlock — 拆块', () => {
  it('末尾换行去掉, 按行按制表符拆, 每格 trim', () => {
    expect(splitTsvBlock(' 1\t2 \n3\t4\n')).toEqual([['1', '2'], ['3', '4']])
  })

  it('末尾带换行的单格: 只剩一格 (由格子侧判定不算块)', () => {
    expect(splitTsvBlock('120\n')).toEqual([['120']])
    expect(splitTsvBlock('')).toEqual([])
  })
})

describe('resolvePastePlan — 无表头按位置对齐', () => {
  it('从落点格起按位置落, 行序取当前页; 空白格跳过', () => {
    const plan = resolvePastePlan([['11', '12'], ['', '22']], 0, 0, ROWS, PASTE_COLS)
    expect(plan.ok).toBe(true)
    if (!plan.ok) return
    expect(plan.cells).toEqual([
      { row: ROWS[0], col: PASTE_COLS[0], value: '11', bad: false },
      { row: ROWS[0], col: PASTE_COLS[1], value: '12', bad: false },
      { row: ROWS[1], col: PASTE_COLS[1], value: '22', bad: false },
    ])
  })

  it('行/列超范围整块拒绝 (带超出行数/列数), 一格不落', () => {
    const overRows = resolvePastePlan([['1'], ['2'], ['3']], 1, 0, ROWS, PASTE_COLS)
    expect(overRows).toEqual({ ok: false, reject: { reason: 'overflow', overRows: 1, overCols: 0 } })
    const overCols = resolvePastePlan([['1', '2', '3']], 0, 2, ROWS, PASTE_COLS)
    expect(overCols).toEqual({ ok: false, reject: { reason: 'overflow', overRows: 0, overCols: 1 } })
  })

  it('带 options 的 select 编辑器列跳过但列序不错位', () => {
    const plan = resolvePastePlan([['备注值', '早']], 0, 2, ROWS, PASTE_COLS)
    expect(plan.ok).toBe(true)
    if (!plan.ok) return
    expect(plan.cells.map((c) => [c.col.key, c.value])).toEqual([['c', '备注值']])
  })

  it('数字列非有限数字记 bad; 文本列原样', () => {
    const plan = resolvePastePlan([['abc', '文字']], 0, 0, ROWS, PASTE_COLS)
    expect(plan.ok).toBe(true)
    if (!plan.ok) return
    expect(plan.cells.map((c) => [c.col.key, c.value, c.bad])).toEqual([['a', 'abc', true], ['b', '文字', true]])
    const text = resolvePastePlan([['文字']], 0, 2, ROWS, PASTE_COLS)
    expect(text.ok && text.cells[0]?.bad).toBe(false)
  })
})

describe('resolvePastePlan — 表头按标题对齐', () => {
  it('首行命中列标题即认表头: 丢弃该行, 按标题对列, 对不上的列忽略, 落点行取落点格所在行', () => {
    const block = splitTsvBlock('员工ID\t员工\t基本工资\t绩效\nA1\t员工甲\t111\t222')
    const plan = resolvePastePlan(block, 1, 0, ROWS, PASTE_COLS)
    expect(plan.ok).toBe(true)
    if (!plan.ok) return
    expect(plan.cells.map((c) => [c.row.id, c.col.key, c.value])).toEqual([
      [2, 'a', '111'],
      [2, 'b', '222'],
    ])
  })

  it('表头一列可编辑列都对不上 = no-column 整块拒绝 (非可编辑列标题只认表头)', () => {
    const plan = resolvePastePlan([['员工', '工号'], ['甲', '1']], 0, 0, ROWS, COLS)
    expect(plan).toEqual({ ok: false, reject: { reason: 'no-column', overRows: 0, overCols: 0 } })
  })

  it('表头命中但行超范围同样整块拒绝', () => {
    const plan = resolvePastePlan([['基本工资'], ['1'], ['2']], 2, 0, ROWS, PASTE_COLS)
    expect(plan).toEqual({ ok: false, reject: { reason: 'overflow', overRows: 1, overCols: 0 } })
  })
})

// ──── 接线: 假 clipboardData 粘贴 → 确认 → 逐格 onSave → bulkResult ────

function mountTable(props: Record<string, unknown>): {
  host: HTMLElement
  results: Record<string, unknown>[]
  rejects: Record<string, unknown>[]
  unmount: () => void
} {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const results: Record<string, unknown>[] = []
  const rejects: Record<string, unknown>[] = []
  const Shell = defineComponent(() => () => h(OaTable as Component, {
    ...props,
    page: 1,
    pageSize: 20,
    onBulkResult: (r: Record<string, unknown>) => { results.push(r) },
    onPasteReject: (r: Record<string, unknown>) => { rejects.push(r) },
  }))
  createApp(Shell).mount(host)
  return { host, results, rejects, unmount: () => { document.body.innerHTML = '' } }
}

/** jsdom 无 ClipboardEvent: 假事件对象带 clipboardData.getData */
function pasteInto(input: HTMLInputElement, text: string): Event {
  const e = new Event('paste', { bubbles: true, cancelable: true })
  Object.defineProperty(e, 'clipboardData', { value: { getData: (): string => text } })
  input.dispatchEvent(e)
  return e
}

const flush = async (): Promise<void> => {
  await flushPromises()
  await nextTick()
}

describe('OaTable 粘贴接线 (pasteFill)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('多格粘贴 → 确认框写明落点 → 逐格 onSave → bulkResult', async () => {
    const onSave = vi.fn<(row: Row, col: OaCol<Row>, v: string | number) => Promise<void>>(async () => {})
    const cols: OaCol<Row>[] = [
      { key: 'name', title: '员工', strong: true },
      { key: 'a', title: '基本工资', type: 'editable', num: true, onSave },
      { key: 'b', title: '绩效', type: 'editable', num: true, onSave },
    ]
    const m = mountTable({ cols, rows: ROWS.slice(0, 2), rowKey: (r: Row) => r.id, pasteFill: true })
    const cell = m.host.querySelector<HTMLElement>('tbody tr td:nth-child(2) .oa-ecell')!
    cell.click()
    await nextTick()
    const input = cell.querySelector<HTMLInputElement>('input')!
    const e = pasteInto(input, '11\t22\n33\t44')
    await flush()
    expect(e.defaultPrevented).toBe(true)
    expect(m.host.textContent).toContain('将覆盖第 1–2 行 × 2 列（基本工资、绩效）')
    const okBtn = [...m.host.querySelectorAll('button')].find((b) => b.textContent?.includes('确认粘贴'))!
    okBtn.click()
    await flush()
    // 行内串行、行间并行: 调用顺序不钉, 按「员工·列·值」集合验
    const got = onSave.mock.calls.map((c) => [c[0].id, c[1].key, c[2]].join('·')).sort()
    expect(got).toEqual(['1·a·11', '1·b·22', '2·a·33', '2·b·44'])
    expect(m.results).toEqual([{ kind: 'paste', ok: 4, fail: 0, error: '', failed: [] }])
    expect(m.host.textContent).not.toContain('确认粘贴') // 结果抛出后确认框卸载
    m.unmount()
  })

  it('超范围粘贴: 零请求 + pasteReject(overflow)', async () => {
    const onSave = vi.fn<(row: Row, col: OaCol<Row>, v: string | number) => Promise<void>>(async () => {})
    const cols: OaCol<Row>[] = [
      { key: 'name', title: '员工' },
      { key: 'a', title: '基本工资', type: 'editable', num: true, onSave },
    ]
    const m = mountTable({ cols, rows: ROWS.slice(0, 1), rowKey: (r: Row) => r.id, pasteFill: true })
    const cell = m.host.querySelector<HTMLElement>('tbody tr td:nth-child(2) .oa-ecell')!
    cell.click()
    await nextTick()
    pasteInto(cell.querySelector<HTMLInputElement>('input')!, '1\n2')
    await flush()
    expect(onSave).not.toHaveBeenCalled()
    expect(m.rejects).toEqual([{ reason: 'overflow', overRows: 1, overCols: 0 }])
    expect(m.host.textContent).not.toContain('确认粘贴')
    m.unmount()
  })

  it('未开 pasteFill: 粘贴不拦截 (老表格行为不变)', async () => {
    const onSave = vi.fn<(row: Row, col: OaCol<Row>, v: string | number) => Promise<void>>(async () => {})
    const cols: OaCol<Row>[] = [
      { key: 'name', title: '员工' },
      { key: 'a', title: '基本工资', type: 'editable', num: true, onSave },
    ]
    const m = mountTable({ cols, rows: ROWS.slice(0, 1), rowKey: (r: Row) => r.id })
    const cell = m.host.querySelector<HTMLElement>('tbody tr td:nth-child(2) .oa-ecell')!
    cell.click()
    await nextTick()
    const e = pasteInto(cell.querySelector<HTMLInputElement>('input')!, '1\t2')
    await flush()
    expect(e.defaultPrevented).toBe(false)
    expect(onSave).not.toHaveBeenCalled()
    m.unmount()
  })
})