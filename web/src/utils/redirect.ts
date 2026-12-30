// 登录回跳地址校验单源 (2026-11-07 待拍板清账 B6b, 总板 283「登录回跳只认站内地址」):
// 主站与门户 (portal 经 @ alias 共享本模块, 两边登录页同为 /login、路由同名 login) 的
// 路由守卫 / 401 出口 / 登录页三处共用。
// 只认站内路径防开放跳转 (钓鱼): 必须 / 开头 (带协议头的 https:/javascript:/data: 天然不以 / 开头, 首条即拒);
// 不能 // 或 /\ 开头 (浏览器当协议相对地址跳外站); 不能含控制字符 (浏览器解析 URL 前会剔掉 tab/换行,
// /\t/evil.com 剔完就是 //evil.com); 不能是登录页自身 (回跳回登录页 = 原地打转)。
// 最后按 WHATWG URL 解析复核仍落本站, 兜住上述规则之外的规范化绕法。
import type { RouteLocationRaw } from 'vue-router'

/** 登录页回跳参数名 (守卫写 query / 401 出口拼地址 / 登录页读 search 三处同名) */
export const REDIRECT_KEY = 'redirect'

/** 主站与门户的登录页路径同为 /login */
const LOGIN_PATH = '/login'

/** 登录后的默认落点 (工作台退役 2026-11-15: 全员落员工中心, 首页 / 也折到这里) */
const DEFAULT_HOME = '/mine'

/** URL 解析复核用的占位源 (.invalid 保留顶级域, 永不解析到真实主机) */
const PROBE_ORIGIN = 'http://redirect-probe.invalid'

/** ASCII 控制字符 (C0 + DEL) —— 正则字面量会被 no-control-regex 拦, 逐字符判码点 */
function hasControlChar(s: string): boolean {
  for (let i = 0; i < s.length; i++) {
    const c = s.charCodeAt(i)
    if (c <= 0x1f || c === 0x7f) return true
  }
  return false
}

/** 路径段是不是登录页 (vue-router 默认大小写不敏感、容尾斜杠, 且匹配前会解码 %xx —— 三者都按登录页算) */
function isLoginPath(pathname: string): boolean {
  let p: string
  try {
    p = decodeURIComponent(pathname)
  } catch {
    return true // 解不开的畸形编码不认作站内目标, 与登录页一样拒掉
  }
  return p.replace(/\/+$/, '').toLowerCase() === LOGIN_PATH
}

/**
 * 站内回跳地址校验 (唯一判定口): 合格回规范化后的「路径 + 查询 + 锚点」, 不合格回空串 (调用方照旧落默认页)。
 * raw 吃 unknown —— vue-router query 值可能是数组 / null, URLSearchParams 取不到是 null, 一律按不合格。
 */
export function safeRedirect(raw: unknown): string {
  if (typeof raw !== 'string' || !raw.startsWith('/')) return ''
  if (raw.startsWith('//') || raw.startsWith('/\\') || hasControlChar(raw)) return ''
  let url: URL
  try {
    url = new URL(raw, PROBE_ORIGIN)
  } catch {
    return ''
  }
  if (url.origin !== PROBE_ORIGIN || isLoginPath(url.pathname)) return ''
  return `${url.pathname}${url.search}${url.hash}`
}

/**
 * 值得带去登录页的回跳目标: 合格且不是默认落点 (/ 与 /mine —— 工作台退役后 / 折到 /mine,
 * 两者都是登录后的默认页), 带上等于多绕一跳。
 */
function returnPathOf(current: string): string {
  const back = safeRedirect(current)
  return back === '/' || back === DEFAULT_HOME ? '' : back
}

/** 守卫踢登录的去向: 有可带目标则进 ?redirect=, 否则裸登录页 */
export function loginRoute(fullPath: string): RouteLocationRaw {
  const back = returnPathOf(fullPath)
  return back ? { name: 'login', query: { [REDIRECT_KEY]: back } } : { name: 'login' }
}

/** 带回跳参数的登录页地址 (401 出口整页跳用); 无可带目标 → 裸登录页 */
export function loginHref(current: string): string {
  const back = returnPathOf(current)
  return back ? `${LOGIN_PATH}?${REDIRECT_KEY}=${encodeURIComponent(back)}` : LOGIN_PATH
}
