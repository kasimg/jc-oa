// 前端预览格式单源 (统一文件预览 2026-12-22): 与后端 PreviewFormat 同一份格式集 ——
// 可预览 = 原生 inline (pdf/图片) ∪ Office 服务端转 PDF, 其余回退下载。
// 直链拼装吃 utils/file 的 previewUrl/fileUrl 一份口径; 判定与拼装全域唯一出口, 视图/组件不再自造白名单。
// 双钮口径 (附件预览全量对齐 2026-12-22): 可预览文件同给「预览」+「下载」, 不可预览仅「下载」, 无实体件均空串。
import { API_BASE, fileUrl, previewUrl } from '@/utils/file'

/** 可在线预览的扩展名 (小写): NATIVE ∪ OFFICE, 与后端 PreviewFormat 逐字一致 */
export const PREVIEW_EXTS = [
  'pdf', 'jpg', 'jpeg', 'png', 'gif', 'webp', 'bmp',
  'doc', 'docx', 'xls', 'xlsx', 'ppt', 'pptx',
]

/** 可在线预览判定: 按文件名末段扩展名小写比对 (无扩展名 = 不可预览) */
export function isPreviewable(name: string): boolean {
  const dot = name.lastIndexOf('.')
  return dot >= 0 && PREVIEW_EXTS.includes(name.slice(dot + 1).toLowerCase())
}

/** 从附件直链 (/api/file/download|preview?path=...) 反解实体 path (合同 files 只存 url 不迁数据);
 *  非本仓附件直链或无 path 参数返回空串 */
function pathOfFileUrl(url: string): string {
  const q = url.indexOf('?')
  if (q < 0) return ''
  const head = url.slice(0, q)
  if (head !== `${API_BASE}/file/download` && head !== `${API_BASE}/file/preview`) return ''
  return new URLSearchParams(url.slice(q + 1)).get('path') ?? ''
}

/** 实体路径单源: path 优先, 缺省从 url 反解 */
function pathOf(f: { path?: string, url?: string }): string {
  return f.path || pathOfFileUrl(f.url ?? '')
}

/** 预览直链: 可预览且实体非空才给 previewUrl, 其余空串 (调用方据此不渲染预览钮) */
export function previewLink(f: { name: string, path?: string, url?: string }): string {
  const path = pathOf(f)
  return path && isPreviewable(f.name) ? previewUrl(path) : ''
}

/** 下载直链: 实体非空给 fileUrl, 无实体返回空串 (调用方据此不渲染下载钮) */
export function downloadLink(f: { name?: string, path?: string, url?: string }): string {
  return fileUrl(pathOf(f))
}
