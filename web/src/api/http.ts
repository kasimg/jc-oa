// fetch 薄封装 — API 形状照抄原站 (见 docs/api-samples/), 后端阶段 Spring Boot 按相同形状实现
// 错误契约借鉴 SRC/web/src/api/client.js:29-58 (OPT-01), 三条纪律:
//   · 网络错与业务错分流: status=0 只代表连不上 (断网/服务没起), 与权限/参数错误不混报
//   · 401 单点出口: 清会话+回登录在接线处做一次, 不在各业务模块各写一遍
//   · credentials 恒带会话 Cookie (SameSite=Lax, 禁 JWT)
// 错误文案取后端 R 信封的 message 键 ({"code","message","data"}, oa-copy-server R.java), 兼容原站 error 键。
// 基址与附件直链拼装住 utils/file (纯件单源, 视图直引不经 api 层)。
import { API_BASE } from '@/utils/file'
import { payrollScopedPath } from '@/utils/payrollApi'

export class ApiError extends Error {
  constructor(
    public status: number,
    message: string,
    public body: Record<string, unknown> = {},
  ) {
    super(message)
  }
}

// node 单测环境无 window: 默认出口只做跳转, 真实清会话由接线层 (main.ts) 覆盖本处理器
let onUnauthorized: () => void = () => {
  if (typeof window !== 'undefined') window.location.href = '/login'
}
export const setUnauthorizedHandler = (fn: () => void): void => {
  onUnauthorized = fn
}

function failureText(body: Record<string, unknown>, status: number): string {
  // 413 只会是代理层 (nginx client_max_body_size, 2026-11-10 信用报告案例) 拦的: 响应体是 HTML
  // 无信封, 拿不到 message, 给人话上限提示而不是「HTTP 413」; 30MB 口径与前端前置拦一致
  if (status === 413) return '文件超过服务器接收上限（单文件不超过 30MB）'
  const m = body.message ?? body.error
  const text = typeof m === 'string' && m !== '' ? m : `请求失败（HTTP ${status}）`
  // SYS-500 拼 traceId (2026-11-10 字典刀): 后端 unhandled exception 已落 log.error 全堆栈带
  // traceId, toast 能对账才排得动障 —— 只拼系统级, 业务码文案不带噪音
  const trace = typeof body.traceId === 'string' && body.traceId !== '' ? `（trace ${body.traceId}）` : ''
  return `${text}${trace}`
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  let res: Response
  try {
    // cache: 'no-store' — 后端读端点不设 Cache-Control 头, 客户端显式声明不走 HTTP 缓存
    // (台账改后读旧值的最后一层窗, 刷新纪律 D4 的传输层配套)
    res = await fetch(`${API_BASE}${payrollScopedPath(path)}`, { credentials: 'include', cache: 'no-store', ...init })
  } catch {
    throw new ApiError(0, '连不上服务器，请检查网络或稍后再试')
  }
  if (res.status === 401) {
    onUnauthorized()
    throw new ApiError(401, '登录已过期，请重新登录')
  }
  if (!res.ok) {
    const body = (await res.json().catch(() => ({}))) as Record<string, unknown>
    throw new ApiError(res.status, failureText(body, res.status), body)
  }
  return (await res.json()) as T
}

export async function http<T>(path: string, init?: RequestInit): Promise<T> {
  return request<T>(path, {
    ...init,
    headers: { 'Content-Type': 'application/json', ...init?.headers },
  })
}

export const get = <T>(path: string): Promise<T> => http<T>(path)

export const post = <T>(path: string, body: unknown): Promise<T> =>
  http<T>(path, { method: 'POST', body: JSON.stringify(body) })

/** 单字段部分更新 (L09 /settle/bill-paynote 全仓首枚 PATCH 形态; 后端写闸按 URI 判与动词无关) */
export const patch = <T>(path: string, body: unknown): Promise<T> =>
  http<T>(path, { method: 'PATCH', body: JSON.stringify(body) })

/** multipart 上传专用通道 (E5): 不能带 JSON Content-Type, boundary 由浏览器生成 */
export async function upload<T>(path: string, form: FormData): Promise<T> {
  return request<T>(path, { method: 'POST', body: form })
}

/** 二进制下载通道 (台账/模板 xlsx 直出): 与 request 同款 401/网络/业务错误分流, 成功吃 Blob 不吃 JSON ——
 *  文件名由调用方定 (与后端 Content-Disposition 同名), 落盘走 utils/csv downloadBlob 单源 */
export async function fetchBlob(path: string, init?: RequestInit): Promise<Blob> {
  let res: Response
  try {
    res = await fetch(`${API_BASE}${payrollScopedPath(path)}`, { credentials: 'include', cache: 'no-store', ...init })
  } catch {
    throw new ApiError(0, '连不上服务器，请检查网络或稍后再试')
  }
  if (res.status === 401) {
    onUnauthorized()
    throw new ApiError(401, '登录已过期，请重新登录')
  }
  if (!res.ok) {
    const body = (await res.json().catch(() => ({}))) as Record<string, unknown>
    throw new ApiError(res.status, failureText(body, res.status), body)
  }
  return await res.blob()
}
