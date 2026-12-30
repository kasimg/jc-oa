// 表头合并排序筛选与交叉分面前端纯引擎测试 (Ticket 01)
// 覆盖: 列内 OR / 列间 AND、空值归一 '__BLANK__'、多值拆分去重、contains 子串匹配、
// 日期区间/按月双模式、高精度数值区间与排序、空值压末尾、交叉分面(排除自身列/冲突保留0/200项截断)、芯片文案格式化。
import { describe, expect, it } from 'vitest'
import { ref } from 'vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  BLANK_FILTER_LABEL,
  BLANK_FILTER_VALUE,
  cleanColumnFilter,
  computeClientFacets,
  detectClientConflicts,
  filterTableRows,
  formatFilterChipText,
  isColumnFilterActive,
  mergeSelectedConflictOptions,
  serializeColFilters,
  sortTableRows,
  type ColumnFilterMap,
  type FilterableCol,
  type TableSortState,
} from '@/biz/tableFilter'

interface SampleRow {
  id: string
  name: string
  customer: string
  pms: string[]
  state: string
  amount: number | string | null
  started: string
}

const COLS: FilterableCol<SampleRow>[] = [
  { key: 'name', title: '项目', filterType: 'text', filterValue: (r) => r.name },
  { key: 'customer', title: '客户', filterType: 'enum', filterValue: (r) => r.customer },
  { key: 'pm', title: '项目负责人', filterType: 'multi', filterValues: (r) => r.pms },
  { key: 'state', title: '状态', filterType: 'enum', filterValue: (r) => r.state },
  { key: 'amount', title: '应收', num: true, filterType: 'num', filterValue: (r) => r.amount },
  { key: 'started', title: '开始时间', filterType: 'date', filterValue: (r) => r.started },
]

const ROWS: SampleRow[] = [
  { id: '1', name: 'Alpha标注', customer: '甲客户', pms: ['张三', '李四'], state: '执行中', amount: 100.5, started: '2026-01-15' },
  { id: '2', name: 'Beta审核', customer: '甲客户', pms: ['李四'], state: '已验收', amount: '200.75', started: '2026-02-10' },
  { id: '3', name: 'Gamma清洗', customer: '乙客户', pms: ['王五'], state: '执行中', amount: 0, started: '' },
  { id: '4', name: 'Delta质检', customer: '—', pms: [], state: '试标中', amount: null, started: '2026-01-20' },
  { id: '5', name: 'Epsilon测试', customer: '丙客户', pms: ['张三'], state: '已收款', amount: '0.10', started: '2025-12-01' },
]

describe('tableFilter 纯引擎 · 基础过滤', () => {
  it('列内 OR + 列间 AND 组合过滤', () => {
    const filters: ColumnFilterMap = {
      customer: { values: ['甲客户', '乙客户'] },
      state: { values: ['执行中'] },
    }
    expect(filterTableRows(ROWS, COLS, filters).map((r) => r.id)).toEqual(['1', '3'])
  })

  it('空值与「—」归一为 __BLANK__, 可独立筛选', () => {
    expect(filterTableRows(ROWS, COLS, { customer: { values: [BLANK_FILTER_VALUE] } }).map((r) => r.id)).toEqual(['4'])
    expect(filterTableRows(ROWS, COLS, { pm: { values: [BLANK_FILTER_VALUE] } }).map((r) => r.id)).toEqual(['4'])
    expect(filterTableRows(ROWS, COLS, { started: { dateMode: 'month', values: [BLANK_FILTER_VALUE] } }).map((r) => r.id)).toEqual(['3'])
  })

  it('多值列拆分单值: 任一命中即留, 行内重复不重复计数', () => {
    expect(filterTableRows(ROWS, COLS, { pm: { values: ['张三'] } }).map((r) => r.id)).toEqual(['1', '5'])
    expect(filterTableRows(ROWS, COLS, { pm: { values: ['李四', '王五'] } }).map((r) => r.id)).toEqual(['1', '2', '3'])
  })

  it('文本 contains 大小写不敏感子串筛选', () => {
    expect(filterTableRows(ROWS, COLS, { name: { contains: 'beta' } }).map((r) => r.id)).toEqual(['2'])
    expect(filterTableRows(ROWS, COLS, { pm: { contains: '张' } }).map((r) => r.id)).toEqual(['1', '5'])
  })

  it('日期双模式: dateMode=range 按闭区间起止, dateMode=month 按 YYYY-MM 多选', () => {
    const byRange = filterTableRows(ROWS, COLS, {
      started: { dateMode: 'range', min: '2026-01-01', max: '2026-01-31' },
    })
    expect(byRange.map((r) => r.id)).toEqual(['1', '4'])

    const byMonth = filterTableRows(ROWS, COLS, {
      started: { dateMode: 'month', values: ['2026-02', BLANK_FILTER_VALUE] },
    })
    expect(byMonth.map((r) => r.id)).toEqual(['2', '3'])
  })

  it('数值列 min/max 闭区间走高精度十进制比较 (0 不被当空, null 不命中)', () => {
    expect(filterTableRows(ROWS, COLS, { amount: { min: 0, max: 0 } }).map((r) => r.id)).toEqual(['3'])
    expect(filterTableRows(ROWS, COLS, { amount: { min: '0.01', max: '100.5' } }).map((r) => r.id)).toEqual(['1', '5'])
    expect(filterTableRows(ROWS, COLS, { amount: { min: 0 } }).map((r) => r.id)).toEqual(['1', '2', '3', '5'])
  })
})

describe('tableFilter 纯引擎 · 排序与空值压末尾', () => {
  it('数值列按数值大小排序 (非字典序), null/空压至末尾无论升序降序', () => {
    const asc = sortTableRows(ROWS, COLS, { key: 'amount', dir: 'asc' })
    expect(asc.map((r) => r.id)).toEqual(['3', '5', '1', '2', '4'])
    const desc = sortTableRows(ROWS, COLS, { key: 'amount', dir: 'desc' })
    expect(desc.map((r) => r.id)).toEqual(['2', '1', '5', '3', '4'])
  })

  it('日期列排序: 空值恒压末尾 regardless of asc/desc', () => {
    const asc = sortTableRows(ROWS, COLS, { key: 'started', dir: 'asc' })
    expect(asc.map((r) => r.id)).toEqual(['5', '1', '4', '2', '3'])
    const desc = sortTableRows(ROWS, COLS, { key: 'started', dir: 'desc' })
    expect(desc.map((r) => r.id)).toEqual(['2', '4', '1', '5', '3'])
  })

  it('默认态 (dir === "") 走 defaultCompare 或保持输入序', () => {
    const sort: TableSortState = { key: '', dir: '' }
    const def = sortTableRows(ROWS, COLS, sort, (a, b) => Number(b.id) - Number(a.id))
    expect(def.map((r) => r.id)).toEqual(['5', '4', '3', '2', '1'])
  })
})

describe('tableFilter 纯引擎 · 交叉分面计算与冲突检测', () => {
  it('计算某列分面时排除本列自身筛选, 保留其他列条件并附带命中条数', () => {
    const filters: ColumnFilterMap = {
      customer: { values: ['甲客户'] },
      state: { values: ['执行中'] },
    }
    // 看 customer 分面: 跳过 customer 自身, 仅保留 state='执行中' (命中行 1 和 3)
    const custFacets = computeClientFacets(ROWS, COLS, 'customer', '', filters)
    expect(custFacets.items).toEqual([
      { value: '甲客户', label: '甲客户', count: 1 },
      { value: '乙客户', label: '乙客户', count: 1 },
    ])
    // 看 state 分面: 跳过 state 自身, 仅保留 customer='甲客户' (命中行 1 和 2)
    const stateFacets = computeClientFacets(ROWS, COLS, 'state', '', filters)
    expect(stateFacets.items).toEqual([
      { value: '已验收', label: '已验收', count: 1 },
      { value: '执行中', label: '执行中', count: 1 },
    ])
  })

  it('跨列冲突出 0 条时保留已选项并标 count: 0, detectClientConflicts 标出冲突列', () => {
    const filters: ColumnFilterMap = {
      customer: { values: ['乙客户'] },
      state: { values: ['已收款'] },
    }
    const filtered = filterTableRows(ROWS, COLS, filters)
    expect(filtered).toHaveLength(0)

    const stateFacets = computeClientFacets(ROWS, COLS, 'state', '', filters)
    expect(stateFacets.items).toContainEqual({ value: '已收款', label: '已收款', count: 0 })

    const conflicts = detectClientConflicts(ROWS, COLS, filters)
    expect(conflicts.has('customer')).toBe(true)
    expect(conflicts.has('state')).toBe(true)
  })

  it('高基数列默认截断前 200 项, 返回 totalDistinct 与 truncated 标志, 支持关键词检索', () => {
    const bigRows: SampleRow[] = Array.from({ length: 250 }, (_, i) => ({
      id: String(i + 1),
      name: `项目-${String(i + 1).padStart(3, '0')}`,
      customer: '甲',
      pms: [],
      state: '执行中',
      amount: i,
      started: '2026-01-01',
    }))
    const res = computeClientFacets(bigRows, COLS, 'name', '', {})
    expect(res.items).toHaveLength(200)
    expect(res.totalDistinct).toBe(250)
    expect(res.truncated).toBe(true)

    const searched = computeClientFacets(bigRows, COLS, 'name', '249', {})
    expect(searched.items).toEqual([{ value: '项目-249', label: '项目-249', count: 1 }])
    expect(searched.truncated).toBe(false)
  })

  it('日期列分面按月倒序聚合且（空白）压最后', () => {
    const res = computeClientFacets(ROWS, COLS, 'started', '', {})
    expect(res.items).toEqual([
      { value: '2026-02', label: '2026-02', count: 1 },
      { value: '2026-01', label: '2026-01', count: 2 },
      { value: '2025-12', label: '2025-12', count: 1 },
      { value: BLANK_FILTER_VALUE, label: BLANK_FILTER_LABEL, count: 1 },
    ])
  })
})

describe('tableFilter 工具函数 · 状态判定与胶囊文案', () => {
  it('isColumnFilterActive 与 cleanColumnFilter 准确清理空条件', () => {
    expect(isColumnFilterActive(undefined)).toBe(false)
    expect(isColumnFilterActive({})).toBe(false)
    expect(isColumnFilterActive({ values: [], contains: '  ' })).toBe(false)
    expect(isColumnFilterActive({ values: ['A'] })).toBe(true)
    expect(cleanColumnFilter({ values: [], contains: '  ', dateMode: 'range' })).toBeUndefined()
    expect(cleanColumnFilter({ values: ['A'], contains: '' })).toEqual({ values: ['A'] })
  })

  it('formatFilterChipText 同列多选 1-2 项逐一列明, >2 项折叠为「首项 等 N 项」', () => {
    expect(formatFilterChipText('客户', { values: [BLANK_FILTER_VALUE] })).toBe('客户：（空白）')
    expect(formatFilterChipText('状态', { values: ['执行中', '已验收'] })).toBe('状态：执行中、已验收')
    expect(formatFilterChipText('状态', { values: ['执行中', '已验收', '已收款'] })).toBe('状态：执行中 等 3 项')
    expect(formatFilterChipText('项目', { contains: '标注' })).toBe('项目：包含「标注」')
    expect(formatFilterChipText('应收', { min: 100, max: 500 })).toBe('应收：100 ~ 500')
    expect(formatFilterChipText('应收', { min: 0.01 })).toBe('应收：≥ 0.01')
    expect(formatFilterChipText('开始时间', { max: '2026-03-01', dateMode: 'range' })).toBe('开始时间：≤ 2026-03-01')
  })
})

describe('useTableHeaderFilter 组合式底座', () => {
  it('联结基础行集、列筛选、排序与异步 facetLoader，并在顶栏变化时递增 filterEpoch', async () => {
    const keyword = ref('')
    const base = () => (keyword.value ? ROWS.filter((r) => r.name.includes(keyword.value)) : ROWS)
    const state = useTableHeaderFilter(base, () => COLS, {
      defaultCompare: (a, b) => Number(a.id) - Number(b.id),
      topFilterKey: () => keyword.value,
    })

    expect(state.filteredRows.value.map((r) => r.id)).toEqual(['1', '2', '3', '4', '5'])
    const initEpoch = state.filterEpoch.value

    // 顶栏搜索收窄基线，facetLoader 同步收窄候选项并递增 filterEpoch
    keyword.value = 'Alpha'
    await Promise.resolve()
    expect(state.filterEpoch.value).toBeGreaterThan(initEpoch)
    const facets = await state.facetLoader('customer', '', state.colFilters.value)
    expect(facets.items).toEqual([{ value: '甲客户', label: '甲客户', count: 1 }])

    keyword.value = ''
    state.colFilters.value = { state: { values: ['执行中'] } }
    state.sort.value = { key: 'amount', dir: 'desc' }
    expect(state.filteredRows.value.map((r) => r.id)).toEqual(['1', '3'])
    expect(state.hasActiveColFilters.value).toBe(true)

    state.clearColFilters()
    expect(state.colFilters.value).toEqual({})
    expect(state.hasActiveColFilters.value).toBe(false)
  })
})

describe('tableFilter 审查修复 · month 区间 / 严格不等号 / 冲突检测 / 补齐复用', () => {
  it('month 列在 dateMode=range 且输入 YYYY-MM-DD 时按 YYYY-MM 闭区间匹配', () => {
    interface MonthRow { id: string; ym: string }
    const monthCols: FilterableCol<MonthRow>[] = [
      { key: 'ym', title: '统计月', filterType: 'month', filterValue: (r) => r.ym },
    ]
    const monthRows: MonthRow[] = [
      { id: 'm1', ym: '2026-02' },
      { id: 'm2', ym: '2026-03' },
      { id: 'm3', ym: '2026-04' },
      { id: 'm4', ym: '' },
    ]
    const matched = filterTableRows(monthRows, monthCols, {
      ym: { dateMode: 'range', min: '2026-03-01', max: '2026-03-31' },
    })
    expect(matched.map((r) => r.id)).toEqual(['m2'])
  })

  it('数值严格不等号 minExcl/maxExcl 命中 (0, 0.01) 与 (-0.01, 0) 并正确输出胶囊文案与序列化', () => {
    interface NumRow { id: string; amt: number }
    const numCols: FilterableCol<NumRow>[] = [
      { key: 'amt', title: '金额', num: true, filterType: 'num', filterValue: (r) => r.amt },
    ]
    const numRows: NumRow[] = [
      { id: 'neg', amt: -0.001 },
      { id: 'zero', amt: 0 },
      { id: 'pos', amt: 0.001 },
    ]
    expect(filterTableRows(numRows, numCols, { amt: { min: '0', minExcl: true } }).map((r) => r.id))
      .toEqual(['pos'])
    expect(filterTableRows(numRows, numCols, { amt: { max: '0', maxExcl: true } }).map((r) => r.id))
      .toEqual(['neg'])
    expect(formatFilterChipText('金额', { min: '0', minExcl: true })).toBe('金额：> 0')
    expect(formatFilterChipText('金额', { max: '0', maxExcl: true })).toBe('金额：< 0')
    expect(JSON.parse(serializeColFilters({ amt: { min: '0', minExcl: true } }) ?? '{}')).toEqual({
      amt: { min: '0', minExcl: true },
    })
  })

  it('detectClientConflicts 识别部分 0 冲突与三列两两冲突', () => {
    // 部分 0 冲突: totalMatched > 0 (命中 甲客户+已验收), 但 乙客户 在 已验收 下为 0
    const partial = detectClientConflicts(ROWS, COLS, {
      customer: { values: ['甲客户', '乙客户'] },
      state: { values: ['已验收'] },
    })
    expect(partial.has('customer')).toBe(true)
    expect(partial.has('state')).toBe(false)

    // 三列冲突: 每两列均有交集但三列交集为 0
    interface TriRow { a: string; b: string; c: string }
    const triCols: FilterableCol<TriRow>[] = [
      { key: 'a', title: 'A', filterType: 'enum' },
      { key: 'b', title: 'B', filterType: 'enum' },
      { key: 'c', title: 'C', filterType: 'enum' },
    ]
    const triRows: TriRow[] = [
      { a: '1', b: '1', c: '2' },
      { a: '1', b: '2', c: '1' },
      { a: '2', b: '1', c: '1' },
    ]
    const triConflicts = detectClientConflicts(triRows, triCols, {
      a: { values: ['1'] },
      b: { values: ['1'] },
      c: { values: ['1'] },
    })
    expect([...triConflicts].sort()).toEqual(['a', 'b', 'c'])
  })

  it('mergeSelectedConflictOptions 补齐分面缺失的已选项为 count: 0 且按关键词过滤', () => {
    const merged = mergeSelectedConflictOptions(
      [{ value: 'A', label: '甲', count: 2 }],
      ['A', 'B', BLANK_FILTER_VALUE],
      (v) => (v === 'B' ? '乙' : v),
    )
    expect(merged).toEqual([
      { value: 'A', label: '甲', count: 2 },
      { value: 'B', label: '乙', count: 0 },
      { value: BLANK_FILTER_VALUE, label: BLANK_FILTER_LABEL, count: 0 },
    ])
  })
})
