// 实时事件订阅 (SSE) — 通道只推「通知」不带内容, 收到后主动拉数据 (静默刷新, 不打断编辑)
//
// 口径 (供后人):
//   · 通道只发通知不含内容: 事件帧只有 type (message / data-changed+domain), 数据一律由前端主动重拉,
//     后端不必序列化业务行, 也不存在「推送与库里不一致」的第二份真相。
//   · 静默刷新不打断编辑: 重拉走各域既有 refreshXxx (整表换水), 视图不加 loading、不关抽屉、不清筛选。
//   · 断线由浏览器自动重连 (EventSource 内建指数退避), 这里不手动 close onerror, 也不自己排重连;
//     重连后必补拉 —— onopen 第二次起 = 断线恢复, 把两域整表重拉一遍兜住离线期间的变化。
//   · mock 轨零请求: domainOn('msg') 关 = 不建 EventSource, 与其余数据域开关同口径。
//   · 主站与 portal 各建一条连接共享同一份 data 层: 每个页面上下文 import 到的是本模块单例,
//     两条连接各自静默换水, 互不知道对方存在 (数据层同一份 reactive 台账, 视图自动跟随)。
//   · 登出/布局卸载 stopRealtime 不会留下 401 重连风暴: visibilitychange 只挂起/恢复, 真停下后
//     切回页签也不再自己建连 (wanted 闸)。
import { domainOn } from '@/utils/apiDomains'
import { API_BASE } from '@/utils/file'

/** 域开关: 关 = mock 轨, 不建连零请求 (照各数据域 PROJ_API_ON 同口径) */
const REALTIME_ON = domainOn('msg')

/** 连接对象 (null = 未建; 断线重连由浏览器在同一对象上自治, 这里不替换) */
let source: EventSource | null = null
/** 是否已成功连过一次 —— onopen 第二次起即断线恢复, 要补拉 */
let connected = false
/** 想看这条连接吗 (布局挂载 = true, 登出/卸载 = false): 后台切回页签只恢复想要的连接 */
let wanted = false
/** 在飞的数据重拉键: 整表重拉丢事件无害 —— 同一域上一拉还没完时, 新事件直接丢 */
const inflight = new Set<string>()

/**
 * 建立连接 (幂等) —— 布局挂载时调一次; 切回页签时由 visibilitychange 再调。
 * 不静态 import 数据域: 本模块被布局延迟引进来, 静态引 messages/projects 会把整层预取带进登录页
 * (照 MainLayout 的 feed 注释), 一律动态引。
 */
export function ensureRealtime(): void {
  wanted = true
  if (!REALTIME_ON || source) return
  if (typeof EventSource === 'undefined') return // 非浏览器环境 (node 单测) 不建连
  const es = new EventSource(`${API_BASE}/events`, { withCredentials: true })
  es.onmessage = (e) => { void handle(e.data) }
  es.onopen = () => {
    // 首次连上只是握完手 (挂载时各域已自拉), 第二次起 = 断线恢复, 补拉两域
    if (connected) void refreshAll()
    connected = true
  }
  // onerror 不挂: EventSource 自己重连, 手动 close 会把自动重连一起停掉
  source = es
}

/** 停连接 (登出/布局卸载): 之后切回页签也不再自己建连 */
export function stopRealtime(): void {
  wanted = false
  closeSource()
  connected = false
}

/** 挂起连接 (切到后台): 省一条空闲长连接, 但保留「还想连」与「连过」两枚状态, 切回时按重连补拉 */
function closeSource(): void {
  source?.close()
  source = null
}

/** 事件帧分发: 未知 type/domain 与坏 JSON 一律静默忽略 (通道扩型不许打炸老前端) */
async function handle(raw: string): Promise<void> {
  let ev: unknown
  try {
    ev = JSON.parse(raw)
  } catch {
    return
  }
  const type = textField(ev, 'type')
  if (type === 'message') {
    await refreshMessages()
    return
  }
  if (type === 'data-changed' && textField(ev, 'domain') === 'projects') {
    await refreshProjectsLive()
  }
}

/** 事件帧取字符串键 (unknown 窄化, 禁 any) */
function textField(ev: unknown, key: 'type' | 'domain'): string {
  if (typeof ev !== 'object' || ev === null) return ''
  const v = (ev as Record<string, unknown>)[key]
  return typeof v === 'string' ? v : ''
}

/** 重连补拉: 两域各整表换水一次 (在飞合并/失败静默由 run 兜) */
async function refreshAll(): Promise<void> {
  await Promise.all([refreshMessages(), refreshProjectsLive()])
}

/** 站内信域整表换水 (模板零改动: MSGS 原地覆写, unreadCount 是 computed) */
function refreshMessages(): Promise<void> {
  return run('message', async () => {
    const m = await import('@/data/messages')
    await m.refreshMsgs()
  })
}

/** 项目域整表换水 (API 轨失败抛人话错误, 静默刷新不许冒到用户) */
function refreshProjectsLive(): Promise<void> {
  return run('projects', async () => {
    const p = await import('@/data/projects')
    await p.refreshProjects().catch(() => undefined)
  })
}

/** 同域在飞去重 + 失败静默: 数据整表重拉, 丢事件无损; 刷新失败留旧数据等下一次 */
async function run(key: string, fn: () => Promise<void>): Promise<void> {
  if (inflight.has(key)) return
  inflight.add(key)
  try {
    await fn()
  } catch {
    // 静默刷新失败不许冒到用户: 旧数据留原地, 下一次事件/露面自愈
  } finally {
    inflight.delete(key)
  }
}

// 切后台挂起 / 切回恢复 (模块级一次性注册; node 单测无 document 直接跳过)
if (typeof document !== 'undefined') {
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'hidden') closeSource()
    else if (wanted) ensureRealtime()
  })
}
