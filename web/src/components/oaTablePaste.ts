// 可编辑表格粘贴解析 (薪资档案编辑形态刀 2026-11-29): 纯函数、无 IO ——
// splitTsvBlock 把 Excel 剪贴板 TSV 文本拆成格阵; resolvePastePlan 把格阵按落点解析成落格清单或拒绝原因。
// 对齐规则 (D26/D27/D42): 块首行命中任一表格列标题即认表头 —— 丢弃该行、按标题对到可编辑列、对不上的列
// 忽略 (员工ID/员工等非可编辑列标题只用于认出表头)、落点行取落点格所在行; 无表头则以落点格为左上角按
// 位置对齐, 行序取当前页、列序取全部可编辑列。行列超范围整块不落库 (overflow); 表头模式一列可编辑列都
// 对不上同样不落库 (no-column)。空白格跳过 (不发清空); 带 options 的 select 编辑器列格跳过但列序不错位;
// 数字列非有限数字标 bad (执行侧计失败不发请求)。组件只做规划, 保存/确认框归 OaTable。
import type { OaCol } from '@/components/OaTable.vue'

/** 粘贴块拆格: 去末尾换行 (Excel 单格复制带), 按行按制表符拆, 每格去首尾空白 */
export function splitTsvBlock(text: string): string[][] {
  const body = text.replace(/\r?\n$/, '')
  if (body === '') return []
  return body.split(/\r?\n/).map((line) => line.split('\t').map((c) => c.trim()))
}

/** 一个待落格: context 行对象 + 列配置 + 原样文本值; bad = 数字列非有限数字, 计失败不落 */
export interface PasteCell<T> {
  row: T
  col: OaCol<T>
  value: string
  bad: boolean
}

/** 拒绝原因 (整块不落库): overRows/overCols = 超出的行数/列数; no-column 时两者为 0 */
export interface PasteReject {
  reason: 'overflow' | 'no-column'
  overRows: number
  overCols: number
}

type PasteResolution<T> =
  | { ok: true, cells: PasteCell<T>[] }
  | { ok: false, reject: PasteReject }

/** 表格粘贴范围: 全部可编辑列 (列序 = 解析列序) */
export function pasteColsOf<T>(cols: OaCol<T>[]): OaCol<T>[] {
  return cols.filter((c) => c.type === 'editable' && c.onSave !== undefined)
}

/**
 * 解析粘贴块 (纯函数):
 * @param block splitTsvBlock 的产物
 * @param anchorRow 落点格在当前页内的行下标
 * @param anchorCol 落点格在可编辑列序内的列下标 (pasteColsOf 的下标)
 * @param viewRows 当前页行 (行序)
 * @param cols 全部列 (表头识别可吃非可编辑列标题; 落格只认可编辑列)
 */
export function resolvePastePlan<T>(
  block: string[][], anchorRow: number, anchorCol: number, viewRows: T[], cols: OaCol<T>[],
): PasteResolution<T> {
  const pasteCols = pasteColsOf(cols)
  if (!block.length) return { ok: true, cells: [] }
  const first = block[0] ?? []
  const allTitles = new Set(cols.map((c) => c.title))
  const titles = new Map(pasteCols.map((c) => [c.title, c]))
  // 表头识别 (D42 命中 1 格即认): 员工ID/员工等非可编辑列标题也能认出表头, 但只按可编辑列映射;
  // 一个可编辑列都对不上 = no-column (否则整块被当成数据按位置错位落库)
  const headerHit = first.some((cell) => allTitles.has(cell))
  const body = headerHit ? block.slice(1) : block

  const targets: { row: T, col: OaCol<T>, value: string }[] = []
  if (headerHit) {
    // 按标题对齐: 列映射来自表头行, 对不上的列忽略; 落点列不再按位置
    const mapping = first.map((cell) => titles.get(cell))
    if (!mapping.some((c) => c !== undefined)) return { ok: false, reject: { reason: 'no-column', overRows: 0, overCols: 0 } }
    for (let i = 0; i < body.length; i += 1) {
      const row = viewRows[anchorRow + i]
      if (row === undefined) {
        return { ok: false, reject: { reason: 'overflow', overRows: body.length - (viewRows.length - anchorRow), overCols: 0 } }
      }
      const line = body[i] ?? []
      for (let j = 0; j < line.length; j += 1) {
        const col = mapping[j]
        const value = line[j]
        if (col && value !== undefined) targets.push({ row, col, value })
      }
    }
  } else {
    let overRows = 0
    let overCols = 0
    for (let i = 0; i < body.length; i += 1) {
      const row = viewRows[anchorRow + i]
      if (row === undefined) {
        overRows = body.length - (viewRows.length - anchorRow)
        break
      }
      const line = body[i] ?? []
      for (let j = 0; j < line.length; j += 1) {
        const col = pasteCols[anchorCol + j]
        const value = line[j]
        if (value === undefined) continue
        if (col === undefined) {
          overCols = Math.max(overCols, line.length - (pasteCols.length - anchorCol))
          continue
        }
        targets.push({ row, col, value })
      }
    }
    if (overRows > 0 || overCols > 0) return { ok: false, reject: { reason: 'overflow', overRows, overCols } }
  }

  // 空白格跳过; select 编辑器列 (带 options) 格跳过但列序已按 pasteCols 对好
  const cells: PasteCell<T>[] = []
  for (const t of targets) {
    if (t.value === '' || t.col.options !== undefined) continue
    cells.push({ ...t, bad: t.col.num === true && !Number.isFinite(Number(t.value)) })
  }
  return { ok: true, cells }
}