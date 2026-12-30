// OaTable 批量赋值与 TSV 粘贴计划构造及逐格保存（从 OaTable.vue 抽出，保文件精简）
import { pasteColsOf, resolvePastePlan, splitTsvBlock, type PasteCell, type PasteReject } from '@/components/oaTablePaste'
import type { OaCol } from '@/components/oaTableTypes'

export type BulkPlan<T> =
  | { kind: 'batch'; col: OaCol<T>; value: string | number; rows: T[]; consequence: string; preview: string[] }
  | { kind: 'paste'; cells: PasteCell<T>[]; consequence: string; preview: string[] }

export function rawCellValue<T>(col: OaCol<T>, row: T): string | number {
  const v = (row as Record<string, unknown>)[col.key]
  if (v === null || v === undefined) return ''
  return typeof v === 'number' ? v : String(v)
}

export function displayCellText<T>(col: OaCol<T>, row: T): string {
  if (col.text) return col.text(row)
  const v = (row as Record<string, unknown>)[col.key]
  return v === null || v === undefined ? '' : String(v)
}

export function buildBatchBulkPlan<T>(
  cols: OaCol<T>[],
  col: OaCol<T>,
  value: string | number,
  rows: T[],
): BulkPlan<T> | null {
  if (!rows.length) return null
  const first = cols[0]
  return {
    kind: 'batch',
    col,
    value,
    rows,
    consequence: `将覆盖 ${rows.length} 行 × 1 列（${col.title}），确认后逐格保存，不能整批撤销。`,
    preview: rows.slice(0, 3).map((r) => (first ? displayCellText(first, r) : '')),
  }
}

export function buildPasteBulkPlan<T>(
  text: string,
  row: T,
  col: OaCol<T>,
  viewRows: T[],
  cols: OaCol<T>[],
): { ok: true; plan: BulkPlan<T> | null } | { ok: false; reject: PasteReject } {
  const pCols = pasteColsOf(cols)
  const plan = resolvePastePlan(splitTsvBlock(text), viewRows.indexOf(row), pCols.indexOf(col), viewRows, cols)
  if (!plan.ok) return { ok: false, reject: plan.reject }
  if (!plan.cells.length) return { ok: true, plan: null }
  const idx = plan.cells.map((c) => viewRows.indexOf(c.row))
  const names = [...new Set(plan.cells.map((c) => c.col.title))]
  const first = cols[0]
  return {
    ok: true,
    plan: {
      kind: 'paste',
      cells: plan.cells,
      consequence: `将覆盖第 ${Math.min(...idx) + 1}–${Math.max(...idx) + 1} 行 × ${names.length} 列`
        + `（${names.join('、')}），空白格不动，确认后逐格保存，不能整批撤销。`,
      preview: plan.cells.slice(0, 3).map((c) => `${first ? `${displayCellText(first, c.row)}·` : ''}`
        + `${c.col.title}：${String(rawCellValue(c.col, c.row))} → ${c.value}${c.bad ? '（将失败）' : ''}`),
    },
  }
}

/** 逐格保存: 按行分组, 每批 6 行并行、行内串行 */
export async function saveBulkCells<T>(
  items: { row: T; col: OaCol<T>; value: string | number; bad: boolean }[],
): Promise<{
  ok: number; fail: number; error: string; failed: { row: T; col: OaCol<T> }[]
}> {
  const byRow = new Map<T, typeof items>()
  for (const it of items) {
    const group = byRow.get(it.row)
    if (group) group.push(it)
    else byRow.set(it.row, [it])
  }
  let ok = 0
  let error = ''
  const failed: { row: T; col: OaCol<T> }[] = []
  const groups = [...byRow.values()]
  for (let i = 0; i < groups.length; i += 6) {
    await Promise.all(groups.slice(i, i + 6).map(async (group) => {
      for (const it of group) {
        const save = it.col.onSave
        if (it.bad || !save) {
          failed.push({ row: it.row, col: it.col })
          if (!error) error = it.bad ? '金额不是有效数字' : `列 ${it.col.key} 缺 onSave 回调`
          continue
        }
        try {
          await save(it.row, it.col, typeof it.value === 'string' && it.col.num ? Number(it.value) : it.value)
          ok += 1
        } catch (e) {
          failed.push({ row: it.row, col: it.col })
          if (!error) error = e instanceof Error ? e.message : String(e)
        }
      }
    }))
  }
  return { ok, fail: failed.length, error, failed }
}
