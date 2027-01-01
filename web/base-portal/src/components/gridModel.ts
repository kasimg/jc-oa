// BasePortalGrid 公共网格纯逻辑（ADR 0031）：
// - 支持任意层级表头展开与 rowspan/colspan 计算
// - 首尾粘性冻结列（left / right）偏移配置
// - 可选底部「合计」尾行（tfoot）数值累加与自定义格式化
// - 单元格纯底色状态映射（绝不叠加状态标签/胶囊）

export type GridTone = 'none' | 'ok' | 'warn' | 'danger' | 'info' | 'muted' | 'accent'

export type GridAlign = 'left' | 'center' | 'right'

// eslint-disable-next-line @typescript-eslint/no-explicit-any
export interface GridColumn<T = any> {
  key: string
  label: string
  children?: GridColumn<T>[]
  width?: number
  minWidth?: number
  align?: GridAlign
  sticky?: 'left' | 'right'
  stickyOffset?: number
  /** 纯数值列是否在底部合计行累加 */
  sumTotal?: boolean
  /** 底部合计行首列/提示列文案，如 '合计'（会自动拼行数） */
  totalLabel?: string
  /** 自定义合计格格式化 */
  totalFormatter?: (rows: readonly T[]) => string
  /** 单元格显示文本提取 */
  valueGetter?: (row: T) => string | number | boolean | null | undefined
  /** 单元格纯底色状态映射（仅影响 td 背景色，不生成胶囊标签） */
  cellTone?: (row: T, value: unknown) => GridTone
  /** 单元格是否使用等宽数字字体 */
  mono?: boolean
  /** 单元格标题提示（tooltip） */
  titleGetter?: (row: T, value: unknown) => string
}

export interface GridHeaderCell {
  key: string
  label: string
  rowSpan: number
  colSpan: number
  align: GridAlign
  width?: number
  minWidth?: number
  sticky?: 'left' | 'right'
  stickyOffset?: number
  isLeaf: boolean
}

export interface GridHeaderLayout<T> {
  depth: number
  rows: GridHeaderCell[][]
  leafColumns: GridColumn<T>[]
}

export interface GridFooterCell {
  key: string
  text: string
  align: GridAlign
  sticky?: 'left' | 'right'
  stickyOffset?: number
  isTotalLabel: boolean
}

function getTreeDepth<T>(cols: readonly GridColumn<T>[]): number {
  let max = 0
  for (const col of cols) {
    if (col.children && col.children.length > 0) {
      max = Math.max(max, 1 + getTreeDepth(col.children))
    } else {
      max = Math.max(max, 1)
    }
  }
  return max
}

function countLeaves<T>(col: GridColumn<T>): number {
  if (!col.children || col.children.length === 0) return 1
  return col.children.reduce((acc, child) => acc + countLeaves(child), 0)
}

/** 展开多级表头为二维 tr/th 数组，同时返回有序叶子列集合 */
export function buildHeaderRows<T>(columns: readonly GridColumn<T>[]): GridHeaderLayout<T> {
  const depth = Math.max(1, getTreeDepth(columns))
  const rows: GridHeaderCell[][] = Array.from({ length: depth }, () => [])
  const leafColumns: GridColumn<T>[] = []

  function walk(cols: readonly GridColumn<T>[], level: number): void {
    for (const col of cols) {
      const hasChildren = Boolean(col.children && col.children.length > 0)
      const cell: GridHeaderCell = {
        key: col.key,
        label: col.label,
        rowSpan: hasChildren ? 1 : depth - level,
        colSpan: hasChildren ? countLeaves(col) : 1,
        align: col.align ?? (hasChildren ? 'center' : 'left'),
        width: col.width,
        minWidth: col.minWidth,
        sticky: col.sticky,
        stickyOffset: col.stickyOffset,
        isLeaf: !hasChildren,
      }
      rows[level]?.push(cell)
      if (hasChildren && col.children) {
        walk(col.children, level + 1)
      } else {
        leafColumns.push(col)
      }
    }
  }

  walk(columns, 0)
  return { depth, rows, leafColumns }
}

/** 计算首尾粘性冻结列的 CSS class 与内联偏移样式 */
export function getStickyClassAndStyle(col: {
  sticky?: 'left' | 'right'
  stickyOffset?: number
  width?: number
  minWidth?: number
}): { className: string; style: Record<string, string> } {
  const style: Record<string, string> = {}
  if (typeof col.width === 'number') {
    style.width = `${col.width}px`
    style.minWidth = `${col.width}px`
  } else if (typeof col.minWidth === 'number') {
    style.minWidth = `${col.minWidth}px`
  }

  if (col.sticky === 'left') {
    style.left = `${col.stickyOffset ?? 0}px`
    return { className: 'bp-sticky-left', style }
  }
  if (col.sticky === 'right') {
    style.right = `${col.stickyOffset ?? 0}px`
    return { className: 'bp-sticky-right', style }
  }
  return { className: '', style }
}

/** 提取单元格原始值 */
export function getCellValue<T>(row: T, col: GridColumn<T>): unknown {
  if (col.valueGetter) return col.valueGetter(row)
  return (row as Record<string, unknown>)[col.key]
}

/** 格式化数字（去除浮点 tail 噪音） */
function formatTotalNumber(value: number): string {
  if (!Number.isFinite(value)) return '0'
  if (Number.isInteger(value)) return String(value)
  return value.toFixed(2).replace(/\.?0+$/, '')
}

/** 计算可选底部「合计」尾行（tfoot） */
export function computeFooterTotals<T>(
  leafColumns: readonly GridColumn<T>[],
  rows: readonly T[],
): GridFooterCell[] {
  return leafColumns.map((col) => {
    let text = '—'
    let isTotalLabel = false

    if (col.totalFormatter) {
      text = col.totalFormatter(rows)
      isTotalLabel = Boolean(col.totalLabel)
    } else if (col.totalLabel) {
      text = `${col.totalLabel}（${rows.length}）`
      isTotalLabel = true
    } else if (col.sumTotal) {
      const sum = rows.reduce((acc, row) => {
        const raw = getCellValue(row, col)
        const n = typeof raw === 'number' ? raw : Number(raw)
        return Number.isFinite(n) ? acc + n : acc
      }, 0)
      text = formatTotalNumber(sum)
    }

    return {
      key: col.key,
      text,
      align: col.align ?? 'left',
      sticky: col.sticky,
      stickyOffset: col.stickyOffset,
      isTotalLabel,
    }
  })
}

const TONE_CLASS_MAP: Record<GridTone, string> = {
  none: '',
  ok: 'bp-cell-ok',
  warn: 'bp-cell-warn',
  danger: 'bp-cell-danger',
  info: 'bp-cell-info',
  muted: 'bp-cell-muted',
  accent: 'bp-cell-accent',
}

/** 单元格纯底色状态类名（严格无状态标签/胶囊） */
export function resolveCellToneClass(tone: GridTone | undefined): string {
  if (!tone) return ''
  return TONE_CLASS_MAP[tone] ?? ''
}
