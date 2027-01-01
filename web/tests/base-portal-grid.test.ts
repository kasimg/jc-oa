import { describe, expect, it } from 'vitest'
import {
  buildHeaderRows,
  computeFooterTotals,
  getStickyClassAndStyle,
  resolveCellToneClass,
  type GridColumn,
} from '../base-portal/src/components/gridModel'

interface DemoRow {
  empName: string
  day1: number
  day2: number
  status: string
  total: number
}

const columns: GridColumn<DemoRow>[] = [
  { key: 'empName', label: '执行人', sticky: 'left', stickyOffset: 0, width: 132, totalLabel: '合计' },
  {
    key: 'groupA',
    label: '项目 A',
    children: [
      {
        key: 'pricingA',
        label: '语音转写',
        children: [
          { key: 'day1', label: '12-01', align: 'right', sumTotal: true },
          { key: 'day2', label: '12-02', align: 'right', sumTotal: true },
        ],
      },
    ],
  },
  { key: 'status', label: '状态', align: 'center' },
  { key: 'total', label: '区间合计', sticky: 'right', stickyOffset: 0, width: 120, align: 'right', sumTotal: true },
]

describe('BasePortalGrid 公共网格纯逻辑', () => {
  it('正确展开三级表头并计算 rowspan/colspan 与叶子列顺序', () => {
    const { rows, leafColumns, depth } = buildHeaderRows(columns)
    expect(depth).toBe(3)
    expect(rows).toHaveLength(3)
    expect(leafColumns.map((c) => c.key)).toEqual(['empName', 'day1', 'day2', 'status', 'total'])
    // 第 1 行：执行人 rowspan=3, 项目 A colspan=2, 状态 rowspan=3, 区间合计 rowspan=3
    expect(rows[0]?.map((c) => ({ label: c.label, rowSpan: c.rowSpan, colSpan: c.colSpan }))).toEqual([
      { label: '执行人', rowSpan: 3, colSpan: 1 },
      { label: '项目 A', rowSpan: 1, colSpan: 2 },
      { label: '状态', rowSpan: 3, colSpan: 1 },
      { label: '区间合计', rowSpan: 3, colSpan: 1 },
    ])
    // 第 2 行：语音转写 colspan=2
    expect(rows[1]?.map((c) => ({ label: c.label, rowSpan: c.rowSpan, colSpan: c.colSpan }))).toEqual([
      { label: '语音转写', rowSpan: 1, colSpan: 2 },
    ])
    // 第 3 行：12-01, 12-02
    expect(rows[2]?.map((c) => c.label)).toEqual(['12-01', '12-02'])
  })

  it('首尾粘性冻结列配置返回对应 class 与偏移样式', () => {
    const left = getStickyClassAndStyle(columns[0]!)
    expect(left.className).toBe('bp-sticky-left')
    expect(left.style.left).toBe('0px')

    const right = getStickyClassAndStyle(columns[3]!)
    expect(right.className).toBe('bp-sticky-right')
    expect(right.style.right).toBe('0px')

    const middle = getStickyClassAndStyle(columns[2]!)
    expect(middle.className).toBe('')
    expect(middle.style).toEqual({})
  })

  it('可选底部合计行（tfoot）正确计算数值累加与标签列', () => {
    const { leafColumns } = buildHeaderRows(columns)
    const data: DemoRow[] = [
      { empName: '张三', day1: 10, day2: 20, status: '正常', total: 30 },
      { empName: '李四', day1: 15, day2: 5, status: '正常', total: 20 },
    ]
    const totals = computeFooterTotals(leafColumns, data)
    expect(totals.map((t) => t.text)).toEqual(['合计（2）', '25', '25', '—', '50'])
  })

  it('单元格状态仅映射纯底色 class，不包含胶囊/徽标类名', () => {
    expect(resolveCellToneClass('ok')).toBe('bp-cell-ok')
    expect(resolveCellToneClass('warn')).toBe('bp-cell-warn')
    expect(resolveCellToneClass('danger')).toBe('bp-cell-danger')
    expect(resolveCellToneClass('info')).toBe('bp-cell-info')
    expect(resolveCellToneClass('muted')).toBe('bp-cell-muted')
    expect(resolveCellToneClass('accent')).toBe('bp-cell-accent')
    expect(resolveCellToneClass('none')).toBe('')
    expect(resolveCellToneClass(undefined)).toBe('')
  })
})
