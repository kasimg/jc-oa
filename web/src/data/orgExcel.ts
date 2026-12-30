// 组织域·Excel 导入导出数据层 (刀D1 自 org.ts 拆出, 纯搬移零行为变化): 4b 两步导入 + 受控下载
// 契约照后端实装 (server com.jc.oa.hros.org): 导入两步 —— POST /org/import/upload (第一步上传,
//   回 filePath) → POST /org/{department|position}/import-{add|update} (第二步落库, 逐行独立事务,
//   部分成功语义: 坏行只进错误 Excel); 导出 POST /org/{department|position}/export 回受控 url →
//   POST /org/export/download?path= 直出二进制。
// 不吃部门树/岗位台账 (导入结果行数直接回显, 树刷新由页面驱动), 与部门系零值依赖。
import { fetchBlob, post, upload } from '@/api/http'
import { assertApiOn, unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { downloadBlob } from '@/utils/csv'
import { todayText } from '@/utils/format'
import { ORG_API_ON } from './orgShared'

// ──── 行归一化: 后端行按 unknown 收, 逐键取值落形状 ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function num(v: unknown): number {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

// ──── Excel 导入导出 (4b: 两步导入 + 受控下载) ────

/** 导入结果 (部分成功语义): 失败行不落库, 错误明细走 errorExcelUrl 下载 */
export interface OrgImportResult {
  success: number
  errorCount: number
  errorExcelUrl: string
}

/** 第一步上传 (.xlsx/.xls, 服务端再闸 10MB 与扩展名), 返回第二步要原样回传的 filePath */
export async function uploadOrgImport(file: File): Promise<string> {
  assertApiOn(ORG_API_ON, '组织架构', '上传导入文件')
  const form = new FormData()
  form.append('file', file)
  const env = await upload<Envelope<{ filePath?: unknown }>>('/org/import/upload', form)
  unwrap(env, '上传导入文件')
  const path = text(env.data?.filePath)
  if (!path) throw new Error('服务端未返回导入文件路径，请重试')
  return path
}

/** 第二步落库: 部门/岗位 × 新增/更新 四口共用 (逐行独立事务, 坏行只进错误 Excel) */
export async function runOrgImport(
  kind: 'department' | 'position', update: boolean, filePath: string,
): Promise<OrgImportResult> {
  assertApiOn(ORG_API_ON, '组织架构', '导入')
  const path = `/org/${kind}/import-${update ? 'update' : 'add'}`
  const env = await post<Envelope<{ success?: unknown; errorCount?: unknown; errorExcelUrl?: unknown }>>(
    path, { filePath },
  )
  unwrap(env, '导入')
  return {
    success: num(env.data?.success),
    errorCount: num(env.data?.errorCount),
    errorExcelUrl: text(env.data?.errorExcelUrl),
  }
}

/** 部门列表导出 (服务端生成 xlsx → 前端拉二进制落盘) */
export async function exportOrgDepartments(): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '导出部门')
  await exportAndDownload('/org/department/export', `部门列表导出_${todayText()}.xlsx`, '导出部门失败')
}

/** 岗位列表导出 */
export async function exportOrgPositions(): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '导出岗位')
  await exportAndDownload('/org/position/export', `岗位列表导出_${todayText()}.xlsx`, '导出岗位失败')
}

/** 错误 Excel 下载 (导入结果里的受控 url; 与导出同一下载口) */
export async function downloadOrgErrorExcel(url: string): Promise<void> {
  assertApiOn(ORG_API_ON, '组织架构', '下载错误明细')
  await downloadOrgExcel(url, `导入错误明细_${todayText()}.xlsx`)
}

/** 导出动作 → url → 二进制下载 的完整一段 */
async function exportAndDownload(path: string, fileName: string, action: string): Promise<void> {
  const env = await post<Envelope<{ url?: unknown }>>(path, {})
  unwrap(env, action)
  await downloadOrgExcel(text(env.data?.url), fileName)
}

/** 受控下载: url 里的 path 已是编码形态, 原样经 URLSearchParams 再编码一次, POST 直出 */
async function downloadOrgExcel(url: string, fileName: string): Promise<void> {
  const query = url.includes('?') ? url.slice(url.indexOf('?') + 1) : ''
  const path = new URLSearchParams(query).get('path') ?? ''
  if (!path) throw new Error('导出地址无效，请重试')
  const params = new URLSearchParams({ path })
  downloadBlob(fileName, await fetchBlob(`/org/export/download?${params}`, { method: 'POST' }))
}
