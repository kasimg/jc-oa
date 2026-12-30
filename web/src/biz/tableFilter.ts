// 全局表头合并排序筛选与交叉分面前端纯引擎 (ADR 0018 / wire-contract)
// 零 data/、零 Vue、零 Pinia 依赖，供主站与供应商门户共用；数值比较一律经 decimal.ts 定点十进制。
import { decSub, parseDec, type Dec } from '@/biz/decimal'

export const BLANK_FILTER_VALUE = '__BLANK__'
export const BLANK_FILTER_LABEL = '（空白）'
export const DEFAULT_FACET_LIMIT = 200

export type ColFilterType = 'enum' | 'text' | 'multi' | 'date' | 'month' | 'num'

/** 单个表头列的筛选条件（空对象或各字段皆空 = 本列未筛选） */
export interface ColumnFilter {
  values?: string[]
  contains?: string
  min?: string | number
  max?: string | number
  minExcl?: boolean
  maxExcl?: boolean
  dateMode?: 'range' | 'month'
}

export type ColumnFilterMap = Record<string, ColumnFilter>

/** 单列三态排序（key='' 或 dir='' 表示恢复默认序） */
export interface TableSortState {
  key: string
  dir: 'asc' | 'desc' | ''
}

export interface FacetOption {
  value: string
  label: string
  count: number
}

export interface FacetResult {
  items: FacetOption[]
  totalDistinct: number
  truncated: boolean
}

export type FacetLoader = (
  colKey: string,
  keyword: string,
  activeFilters: ColumnFilterMap,
) => Promise<FacetResult>

/** 前端纯引擎读取列配置的最小形状（OaCol<T> 为其超集） */
export interface FilterableCol<T = unknown> {
  key: string
  title: string
  type?: 'text' | 'badge' | 'actions' | 'editable'
  num?: boolean
  filterable?: boolean
  sortable?: boolean
  filterType?: ColFilterType
  text?: (row: T) => string
  filterValue?: (row: T) => string | number | null | undefined
  filterValues?: (row: T) => string[]
  sortValue?: (row: T) => string | number | null | undefined
  filterLabel?: (value: string) => string
  aclFields?: readonly string[]
}

/** 推断列的表头筛选类型 */
export function colFilterTypeOf<T>(col: FilterableCol<T>): ColFilterType {
  if (col.filterType) return col.filterType
  if (col.num) return 'num'
  return 'enum'
}

/** 判断某列是否处于激活筛选态 */
export function isColumnFilterActive(f: ColumnFilter | undefined): boolean {
  if (!f) return false
  if (f.values && f.values.length > 0) return true
  if (f.contains !== undefined && f.contains.trim() !== '') return true
  if (f.min !== undefined && String(f.min).trim() !== '') return true
  if (f.max !== undefined && String(f.max).trim() !== '') return true
  return false
}

/** 清理空字段，无效条件归一为 undefined */
export function cleanColumnFilter(f: ColumnFilter | undefined): ColumnFilter | undefined {
  if (!f) return undefined
  const out: ColumnFilter = {}
  if (f.values && f.values.length > 0) out.values = [...new Set(f.values)]
  const contains = f.contains?.trim()
  if (contains) out.contains = contains
  if (f.min !== undefined && String(f.min).trim() !== '') {
    out.min = f.min
    if (f.minExcl) out.minExcl = true
  }
  if (f.max !== undefined && String(f.max).trim() !== '') {
    out.max = f.max
    if (f.maxExcl) out.maxExcl = true
  }
  if (f.dateMode && (out.values || out.min !== undefined || out.max !== undefined)) {
    out.dateMode = f.dateMode
  }
  return isColumnFilterActive(out) ? out : undefined
}

/** 清理映射中的空条件，返回干净的 ColumnFilterMap */
export function cleanColumnFilterMap(filters: ColumnFilterMap): ColumnFilterMap {
  const out: ColumnFilterMap = {}
  for (const [k, v] of Object.entries(filters)) {
    const cleaned = cleanColumnFilter(v)
    if (cleaned) out[k] = cleaned
  }
  return out
}

function isBlankScalar(v: unknown): boolean {
  if (v === null || v === undefined) return true
  if (typeof v === 'number') return Number.isNaN(v)
  const s = String(v).trim()
  return s === '' || s === '—'
}

function rawScalarOf<T>(col: FilterableCol<T>, row: T): string | number | null | undefined {
  if (col.filterValue) return col.filterValue(row)
  if (col.text) return col.text(row)
  const v = (row as Record<string, unknown>)[col.key]
  if (v === null || v === undefined) return null
  return typeof v === 'number' ? v : String(v)
}

function parseNumeric(v: unknown): Dec | null {
  if (v === null || v === undefined) return null
  if (typeof v === 'number') return parseDec(v)
  const s = String(v).trim()
  if (s === '' || s === '—') return null
  // 兼容千分位逗号或前缀货币符号的文本派生兜底
  const normalized = s.replace(/[,¥元\s]/g, '')
  return parseDec(normalized)
}

function dateIsoPrefix(v: unknown): string {
  if (isBlankScalar(v)) return ''
  const s = String(v).trim()
  const m = /^(\d{4}-\d{2}-\d{2})/.exec(s)
  return m?.[1] ?? s
}

function monthPrefix(v: unknown): string {
  if (isBlankScalar(v)) return BLANK_FILTER_VALUE
  const s = String(v).trim()
  const m = /^(\d{4}-\d{2})/.exec(s)
  return m?.[1] ?? s
}

/** 提取某行在某列的去重候选项值列表（空值归一为 BLANK_FILTER_VALUE） */
export function rowFacetValues<T>(col: FilterableCol<T>, row: T): string[] {
  const fType = colFilterTypeOf(col)
  if (fType === 'date' || fType === 'month') {
    return [monthPrefix(rawScalarOf(col, row))]
  }
  if (col.filterValues) {
    const items = col.filterValues(row)
      .map((s) => s.trim())
      .filter((s) => s !== '' && s !== '—')
    return items.length > 0 ? [...new Set(items)] : [BLANK_FILTER_VALUE]
  }
  const raw = rawScalarOf(col, row)
  if (isBlankScalar(raw)) return [BLANK_FILTER_VALUE]
  const text = String(raw).trim()
  if (fType === 'multi') {
    const parts = text.split(/[、,，]+/).map((s) => s.trim()).filter((s) => s !== '' && s !== '—')
    return parts.length > 0 ? [...new Set(parts)] : [BLANK_FILTER_VALUE]
  }
  return [text]
}

function rowTextForContains<T>(col: FilterableCol<T>, row: T): string {
  if (col.filterValues) {
    return col.filterValues(row).map((s) => s.trim()).filter(Boolean).join(' ')
  }
  const raw = rawScalarOf(col, row)
  return isBlankScalar(raw) ? '' : String(raw)
}

/** 判断单行是否命中单列筛选条件 */
export function matchesColumnFilter<T>(col: FilterableCol<T>, row: T, f: ColumnFilter): boolean {
  if (!isColumnFilterActive(f)) return true
  const fType = colFilterTypeOf(col)

  if (f.contains !== undefined && f.contains.trim() !== '') {
    const q = f.contains.trim().toLowerCase()
    if (!rowTextForContains(col, row).toLowerCase().includes(q)) return false
  }

  if (fType === 'num') {
    const hasMin = f.min !== undefined && String(f.min).trim() !== ''
    const hasMax = f.max !== undefined && String(f.max).trim() !== ''
    if (hasMin || hasMax) {
      const val = parseNumeric(rawScalarOf(col, row))
      if (!val) return false
      if (hasMin) {
        const minDec = parseNumeric(f.min)
        if (minDec) {
          const cmp = decSub(val, minDec).int
          if (f.minExcl ? cmp <= 0n : cmp < 0n) return false
        }
      }
      if (hasMax) {
        const maxDec = parseNumeric(f.max)
        if (maxDec) {
          const cmp = decSub(val, maxDec).int
          if (f.maxExcl ? cmp >= 0n : cmp > 0n) return false
        }
      }
    }
    return true
  }

  if (fType === 'date' || fType === 'month') {
    const mode = f.dateMode ?? (f.values?.length ? 'month' : 'range')
    if (mode === 'month') {
      if (f.values && f.values.length > 0) {
        const m = monthPrefix(rawScalarOf(col, row))
        return f.values.includes(m)
      }
      return true
    }
    const hasMin = f.min !== undefined && String(f.min).trim() !== ''
    const hasMax = f.max !== undefined && String(f.max).trim() !== ''
    if (hasMin || hasMax) {
      if (fType === 'month') {
        const m = monthPrefix(rawScalarOf(col, row))
        if (!m || m === BLANK_FILTER_VALUE) return false
        const minYm = String(f.min).trim().slice(0, 7)
        const maxYm = String(f.max).trim().slice(0, 7)
        if (hasMin && m < minYm) return false
        if (hasMax && m > maxYm) return false
        return true
      }
      const d = dateIsoPrefix(rawScalarOf(col, row))
      if (!d) return false
      if (hasMin && d < String(f.min).trim()) return false
      if (hasMax && d > String(f.max).trim()) return false
    }
    return true
  }

  if (f.values && f.values.length > 0) {
    const rowVals = rowFacetValues(col, row)
    return rowVals.some((v) => f.values!.includes(v))
  }
  return true
}

/** 按全部激活列筛选条件过滤行集（可选排除某一列用于交叉分面） */
export function filterTableRows<T>(
  rows: readonly T[],
  cols: readonly FilterableCol<T>[],
  filters: ColumnFilterMap,
  excludeColKey?: string,
): T[] {
  const activePairs: [FilterableCol<T>, ColumnFilter][] = []
  const colMap = new Map<string, FilterableCol<T>>()
  for (const c of cols) colMap.set(c.key, c)

  for (const [key, f] of Object.entries(filters)) {
    if (key === excludeColKey) continue
    if (!isColumnFilterActive(f)) continue
    const col = colMap.get(key)
    if (col) activePairs.push([col, f])
  }
  if (activePairs.length === 0) return [...rows]
  return rows.filter((row) => activePairs.every(([col, f]) => matchesColumnFilter(col, row, f)))
}

function sortRawOf<T>(col: FilterableCol<T>, row: T): string | number | null | undefined {
  if (col.sortValue) return col.sortValue(row)
  if (col.filterValue) return col.filterValue(row)
  if (col.text) return col.text(row)
  const v = (row as Record<string, unknown>)[col.key]
  if (v === null || v === undefined) return null
  return typeof v === 'number' ? v : String(v)
}

/** 单列排序（空值恒压末尾；数值走定点十进制比较；dir 为空走 defaultCompare） */
export function sortTableRows<T>(
  rows: readonly T[],
  cols: readonly FilterableCol<T>[],
  sort: TableSortState,
  defaultCompare?: (a: T, b: T) => number,
): T[] {
  if (!sort.key || !sort.dir) {
    return defaultCompare ? [...rows].sort(defaultCompare) : [...rows]
  }
  const col = cols.find((c) => c.key === sort.key)
  if (!col) {
    return defaultCompare ? [...rows].sort(defaultCompare) : [...rows]
  }
  const fType = colFilterTypeOf(col)
  const dirSign = sort.dir === 'asc' ? 1 : -1

  return [...rows].sort((a, b) => {
    const va = sortRawOf(col, a)
    const vb = sortRawOf(col, b)
    const ba = isBlankScalar(va)
    const bb = isBlankScalar(vb)
    if (ba && bb) return 0
    if (ba) return 1
    if (bb) return -1

    if (fType === 'num' || col.num) {
      const da = parseNumeric(va)
      const db = parseNumeric(vb)
      if (!da && !db) return 0
      if (!da) return 1
      if (!db) return -1
      const diff = decSub(da, db).int
      const cmp = diff < 0n ? -1 : diff > 0n ? 1 : 0
      return cmp * dirSign
    }

    if (fType === 'date' || fType === 'month') {
      const sa = String(va).trim()
      const sb = String(vb).trim()
      return sa.localeCompare(sb) * dirSign
    }

    return String(va).localeCompare(String(vb), 'zh') * dirSign
  })
}

function optionLabel<T>(col: FilterableCol<T>, value: string): string {
  if (value === BLANK_FILTER_VALUE) return BLANK_FILTER_LABEL
  return col.filterLabel ? col.filterLabel(value) : value
}

/** 计算指定列的交叉分面候选项（排除自身筛选，保留冲突已选项 count=0，截断前 limit 项） */
export function computeClientFacets<T>(
  rows: readonly T[],
  cols: readonly FilterableCol<T>[],
  colKey: string,
  keyword: string,
  filters: ColumnFilterMap,
  limit = DEFAULT_FACET_LIMIT,
): FacetResult {
  const col = cols.find((c) => c.key === colKey)
  if (!col) return { items: [], totalDistinct: 0, truncated: false }

  const fType = colFilterTypeOf(col)
  const otherMatched = filterTableRows(rows, cols, filters, colKey)
  const counts = new Map<string, number>()

  for (const row of otherMatched) {
    for (const v of rowFacetValues(col, row)) {
      counts.set(v, (counts.get(v) ?? 0) + 1)
    }
  }

  // 冲突保留：本列已勾选的值若在其余列条件下命中为 0，仍以 count=0 保留供用户看见与取消
  const selfSelected = filters[colKey]?.values ?? []
  for (const v of selfSelected) {
    if (!counts.has(v)) counts.set(v, 0)
  }

  const kw = keyword.trim().toLowerCase()
  const allOptions: FacetOption[] = []
  for (const [value, count] of counts.entries()) {
    const label = optionLabel(col, value)
    if (kw && !label.toLowerCase().includes(kw) && !value.toLowerCase().includes(kw)) continue
    allOptions.push({ value, label, count })
  }

  allOptions.sort((a, b) => {
    if (a.value === BLANK_FILTER_VALUE && b.value !== BLANK_FILTER_VALUE) return 1
    if (b.value === BLANK_FILTER_VALUE && a.value !== BLANK_FILTER_VALUE) return -1
    if (fType === 'date' || fType === 'month') return b.value.localeCompare(a.value)
    if (b.count !== a.count) return b.count - a.count
    return a.label.localeCompare(b.label, 'zh')
  })

  const totalDistinct = allOptions.length
  const truncated = totalDistinct > limit
  let items = allOptions.slice(0, limit)

  // 若发生截断，确保冲突的已选项不被挤出前 limit 项导致无法取消
  if (truncated && selfSelected.length > 0) {
    const inItems = new Set(items.map((o) => o.value))
    const missingSelected = allOptions.filter((o) => !inItems.has(o.value) && selfSelected.includes(o.value))
    if (missingSelected.length > 0) {
      items = [...missingSelected, ...items].slice(0, limit)
    }
  }

  return { items, totalDistinct, truncated }
}

/** 补齐分面结果中缺失的当前列已选项为 count: 0（前端全量与服务端分页共用） */
export function mergeSelectedConflictOptions(
  items: readonly FacetOption[],
  selectedValues: readonly string[],
  labelOf: (value: string) => string,
  keyword = '',
): FacetOption[] {
  if (selectedValues.length === 0) return [...items]
  const out = [...items]
  const seen = new Set(out.map((item) => item.value))
  const q = keyword.trim().toLowerCase()
  for (const v of selectedValues) {
    if (seen.has(v)) continue
    const label = v === BLANK_FILTER_VALUE ? BLANK_FILTER_LABEL : labelOf(v)
    if (!q || label.toLowerCase().includes(q) || v.toLowerCase().includes(q)) {
      out.push({ value: v, label, count: 0 })
      seen.add(v)
    }
  }
  return out
}

/** 识别冲突列: 含整体 0 命中（含三列以上两两冲突）及部分多选值在交叉分面下 count===0 */
export function detectClientConflicts<T>(
  rows: readonly T[],
  cols: readonly FilterableCol<T>[],
  filters: ColumnFilterMap,
): Set<string> {
  const conflicts = new Set<string>()
  const colMap = new Map<string, FilterableCol<T>>()
  for (const c of cols) colMap.set(c.key, c)

  const totalMatched = filterTableRows(rows, cols, filters)
  if (totalMatched.length === 0) {
    for (const [key, f] of Object.entries(filters)) {
      if (isColumnFilterActive(f) && colMap.has(key)) conflicts.add(key)
    }
    return conflicts
  }

  for (const [key, f] of Object.entries(filters)) {
    if (!isColumnFilterActive(f) || !f.values?.length) continue
    const col = colMap.get(key)
    if (!col) continue
    const otherMatched = filterTableRows(rows, cols, filters, key)
    const present = new Set<string>()
    for (const row of otherMatched) {
      for (const v of rowFacetValues(col, row)) present.add(v)
    }
    if (f.values.some((v) => !present.has(v))) conflicts.add(key)
  }
  return conflicts
}

/** 格式化单列合并筛选胶囊文本（同列 1–2 项逐一列明，超 2 项折叠为「首项 等 N 项」） */
export function formatFilterChipText(
  colTitle: string,
  f: ColumnFilter,
  valueLabel?: (v: string) => string,
): string {
  const labelOf = (v: string): string => (v === BLANK_FILTER_VALUE ? BLANK_FILTER_LABEL : (valueLabel ? valueLabel(v) : v))
  if (f.contains !== undefined && f.contains.trim() !== '') {
    return `${colTitle}：包含「${f.contains.trim()}」`
  }
  if (f.values && f.values.length > 0) {
    const labels = f.values.map(labelOf)
    if (labels.length === 1) return `${colTitle}：${labels[0]}`
    if (labels.length === 2) return `${colTitle}：${labels[0]}、${labels[1]}`
    return `${colTitle}：${labels[0]} 等 ${labels.length} 项`
  }
  const hasMin = f.min !== undefined && String(f.min).trim() !== ''
  const hasMax = f.max !== undefined && String(f.max).trim() !== ''
  const minOp = f.minExcl ? '>' : '≥'
  const maxOp = f.maxExcl ? '<' : '≤'
  if (hasMin && hasMax) {
    return !f.minExcl && !f.maxExcl
      ? `${colTitle}：${String(f.min)} ~ ${String(f.max)}`
      : `${colTitle}：${minOp} ${String(f.min)} 且 ${maxOp} ${String(f.max)}`
  }
  if (hasMin) return `${colTitle}：${minOp} ${String(f.min)}`
  if (hasMax) return `${colTitle}：${maxOp} ${String(f.max)}`
  return colTitle
}

/** 排序按钮文案随列类型适配 */
export function sortLabelsOf(filterType: ColFilterType): { asc: string; desc: string } {
  if (filterType === 'num') return { asc: '从小到大', desc: '从大到小' }
  if (filterType === 'date' || filterType === 'month') return { asc: '从早到晚', desc: '从晚到早' }
  return { asc: '升序', desc: '降序' }
}

/** 序列化有效列筛选映射为 JSON 字符串（无有效条件返回 undefined，不在 URL/Body 中占键） */
export function serializeColFilters(filters: ColumnFilterMap): string | undefined {
  const cleaned = cleanColumnFilterMap(filters)
  return Object.keys(cleaned).length > 0 ? JSON.stringify(cleaned) : undefined
}

/** 将表头筛选与单列三态排序附加到 URLSearchParams（服务端分页列表与分面端点共用） */
export function appendTableFilterParams(
  params: URLSearchParams,
  filters: ColumnFilterMap,
  sort?: TableSortState,
): URLSearchParams {
  const colFiltersJson = serializeColFilters(filters)
  if (colFiltersJson) params.set('colFilters', colFiltersJson)
  if (sort?.key && sort.dir) {
    params.set('sortKey', sort.key)
    params.set('sortDir', sort.dir)
  }
  return params
}

/** 生成用于 POST 请求体（如导出）的表头筛选与排序字段，省略空字段 */
export function tableFilterPayload(
  filters: ColumnFilterMap,
  sort?: TableSortState,
): { colFilters?: string; sortKey?: string; sortDir?: 'asc' | 'desc' } {
  const out: { colFilters?: string; sortKey?: string; sortDir?: 'asc' | 'desc' } = {}
  const colFiltersJson = serializeColFilters(filters)
  if (colFiltersJson) out.colFilters = colFiltersJson
  if (sort?.key && sort.dir) {
    out.sortKey = sort.key
    out.sortDir = sort.dir
  }
  return out
}

/** 判断某列是否被后端字段 ACL（hiddenColumns）隐藏 */
export function isColHiddenByAcl(
  hiddenColumns: readonly string[] | undefined,
  colKey: string,
  aclFields?: readonly string[],
): boolean {
  if (!hiddenColumns || hiddenColumns.length === 0) return false
  const hidden = new Set(hiddenColumns)
  if (hidden.has(colKey)) return true
  if (aclFields) {
    for (const f of aclFields) {
      if (hidden.has(f)) return true
    }
  }
  return false
}

/** 过滤掉被后端字段 ACL 隐藏的列（严格落实所见即可筛） */
export function filterVisibleCols<C extends { key: string; aclFields?: readonly string[] }>(
  cols: readonly C[],
  hiddenColumns: readonly string[] | undefined,
): C[] {
  if (!hiddenColumns || hiddenColumns.length === 0) return [...cols]
  return cols.filter((c) => !isColHiddenByAcl(hiddenColumns, c.key, c.aclFields))
}
