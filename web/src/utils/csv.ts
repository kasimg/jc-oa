// CSV 导出单元格转义: RFC4180 引号包裹 + 电子表格公式注入中和
// 前缀中和只处理 = @ + 与控制符; 不处理 '-' —— 本仓导出含负金额单元格(红冲), 加前缀会退化成文本

function csvCell(v: string | number | null | undefined): string {
  const s = String(v ?? '')
  const safe = typeof v === 'string' && /^[@=+]/.test(s) ? `'${s}` : s
  return /[",\n\r]/.test(safe) ? `"${safe.replace(/"/g, '""')}"` : safe
}

/** 一行数组 → CSV 行文本 */
export function csvRow(cells: (string | number)[]): string {
  return cells.map(csvCell).join(',')
}

/** 表格导出列: 表头取页面列头原字, 取值走页面同款显示 (打码字段是服务端降级后的值, 原样带出)。
 *  acl = 受字段权限管的列取该字段原值: 服务端 HIDE 整键不发 —— 行集里全缺 = 本角色看不到这列, 整列不进文件 */
export interface CsvCol<T> {
  head: string
  cell: (r: T) => string | number
  acl?: (r: T) => unknown
}

/** 看不到的值: 整键不发 (undefined/null), 或由缺值算出来的 NaN */
function absent(v: unknown): boolean {
  return v == null || (typeof v === 'number' && Number.isNaN(v))
}

/** 页面表格 → CSV 文本 (首行表头): 只出页面看得到的列, 导出不比页面多给一个字 */
export function csvTable<T>(cols: CsvCol<T>[], rows: T[]): string {
  const shown = cols.filter((c) => !c.acl || !rows.length || rows.some((r) => !absent(c.acl?.(r))))
  return [shown.map((c) => c.head), ...rows.map((r) => shown.map((c) => c.cell(r)))].map(csvRow).join('\r\n')
}

/** 触发浏览器下载 (blob 底座): 各页不再手写 a 标签 + createObjectURL 三件套 */
export function downloadBlob(filename: string, blob: Blob): void {
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  a.click()
  setTimeout(() => URL.revokeObjectURL(url), 0)
}

/** CSV 导出单源: BOM + utf-8 (Excel 中文不乱码); 各页只管用 csvRow 拼行 */
export function downloadCsv(filename: string, text: string): void {
  downloadBlob(filename, new Blob([`﻿${text}`], { type: 'text/csv;charset=utf-8' }))
}

/** Base64 → Blob (二进制导出落盘用; 服务端 xlsx 内联回包) */
export function base64ToBlob(base64: string, type: string): Blob {
  const bin = atob(base64)
  const bytes = new Uint8Array(bin.length)
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i)
  return new Blob([bytes], { type })
}
