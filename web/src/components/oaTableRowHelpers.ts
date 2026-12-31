// OaTable 行级与可编辑格纯函数辅助（批次斑马纹、行内动作裁剪与 editable 格桥接）：
// 与 OaTable.vue 分离，保持主壳文件简洁在 800 行红线内。
import type { OaCellHistoryItem, OaCellOption } from '@/components/OaEditableCell.vue'
import type { OaCol, OaRowAct } from '@/components/oaTableTypes'

/** 行按钮同显上限: 默认最多 2 个核心文案动作, 超出收「更多」下拉菜单 (ADR 0021) */
const ACT_MAX = 2

export function computeStripeLookup<T>(
  rows: T[],
  stripeKey?: (row: T) => string,
): (row: T) => string {
  if (!stripeKey) return (): string => ''
  const cls = new Map<T, string>()
  let prev: string | undefined
  let band: 'a' | 'b' = 'b'
  for (const row of rows) {
    const k = stripeKey(row)
    if (k !== prev) {
      band = band === 'a' ? 'b' : 'a'
      prev = k
    }
    cls.set(row, `oa-stripe-${band}`)
  }
  return (row: T): string => cls.get(row) ?? ''
}

function rowActs<T>(col: OaCol<T>, row: T): OaRowAct[] {
  return col.acts?.(row) ?? []
}

function actMax<T>(col: OaCol<T>): number {
  return col.actsMax ?? ACT_MAX
}

export function shownRowActs<T>(col: OaCol<T>, row: T): OaRowAct[] {
  return rowActs(col, row).slice(0, actMax(col))
}

export function moreRowActs<T>(
  col: OaCol<T>,
  row: T,
): { key: string; label: string; title?: string; danger: boolean; disabled: boolean }[] {
  const all = rowActs(col, row)
  if (all.length <= actMax(col)) return []
  return all.slice(actMax(col)).map((a) => ({
    key: a.k,
    label: a.t,
    title: a.title && a.title !== a.t ? a.title : undefined,
    danger: a.danger === true,
    disabled: a.disabled === true,
  }))
}

export function rowActClass(a: OaRowAct): string {
  if (a.danger) return 'oa-row-act danger'
  return a.primary ? 'oa-row-act primary' : 'oa-row-act'
}

/** onSave 桥接; 未配置 = 配置缺陷, reject 让格标红 (契约: editable 列必配 onSave) */
export function cellSaver<T>(col: OaCol<T>, row: T): (v: string | number) => Promise<void> {
  const save = col.onSave
  if (!save) return (): Promise<void> => Promise.reject(new Error(`列 ${col.key} 缺 onSave 回调`))
  return (v) => save(row, col, v)
}

export function cellLocked<T>(editing: boolean, col: OaCol<T>, row: T): boolean {
  return !editing || (col.locked?.(row, col) ?? false)
}

export function cellHistLoader<T>(col: OaCol<T>, row: T): (() => Promise<OaCellHistoryItem[]>) | undefined {
  const load = col.historyLoader?.(row, col)
  if (load == null) return undefined
  // 两形兼容 (刀 E 起): 返回 loader 函数 (条件制) 或直接返回 Promise (既有恒配置形) —— 均包成组件 loader
  return typeof load === 'function'
    ? (load as () => Promise<OaCellHistoryItem[]>)
    : (): Promise<OaCellHistoryItem[]> => load
}

/** 贴片徽标桥接 (刀C-2): marked(row,col) → 组件 marked prop */
export function cellMarked<T>(col: OaCol<T>, row: T): boolean {
  return col.marked?.(row, col) ?? false
}

/** select 选项桥接 (刀 E): col.options(row,col) → 组件 options prop; 配置即 select 编辑器 */
export function cellOptions<T>(col: OaCol<T>, row: T): OaCellOption[] | undefined {
  return col.options?.(row, col)
}

/** 编辑器类型折算: options 配置 = select, 否则随 num (number/text) */
export function cellEditorType<T>(col: OaCol<T>): 'select' | 'number' | 'text' {
  return col.options ? 'select' : (col.num ? 'number' : 'text')
}

/** 恢复回调桥接 (刀C-2): onRevert(row,col) → 组件 onRevert prop; 未配置 = 组件不出 ↺ 钮 */
export function cellReverter<T>(col: OaCol<T>, row: T): (() => Promise<void>) | undefined {
  const revert = col.onRevert
  return revert ? (): Promise<void> => revert(row, col) : undefined
}
