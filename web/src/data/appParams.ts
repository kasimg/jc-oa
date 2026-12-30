// 业务参数 data 层 (2026-11 配置化刀立; 2026-11-07 web api 分层刀自 biz/app-params 迁入状态与 IO, 那边只留纯规则):
// 后端 application.yml 是唯一事实源, 白名单键经 GET /api/config 以 param.* 前缀下发。本模块单飞预取一次;
// appParam() 现读 —— 模板插值与校验都吃同一份, 后端改配置重启后前端刷新即得新值, 零重建。
// 兜底 = 各域 TS 常量 (与后端代码默认值同值): 各域 data 模块自 registerFallback 注册 (导入方向 = 域模块 → 本模块
// 单向, 防循环) —— 接口没拉到 = 走兜底 = 现行为, 单测无需先换水。TS 常量只在改「代码默认值」时才需与后端同步。
import { ref } from 'vue'
import { get } from '@/api/http'
import { parseAppParams, type AppParamKey } from '@/biz/app-params'
import { makeBoot, unwrap, type Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'

/** 兜底注册表 (键 → 各域 TS 常量; 模块加载期注册, 运行期只读) */
const fallbacks = new Map<AppParamKey, number>()

/** 域模块注册兜底值 (重复注册 = 后来者覆盖; 只允许定义常量的模块注册自己) */
export function registerFallback(key: AppParamKey, value: number): void {
  fallbacks.set(key, value)
}

/** 后端覆写值 (ref 保响应性: 模板插值与校验读 appParam 都会随换水重算) */
const remote = ref<Partial<Record<AppParamKey, number>>>({})

/** 现值: 后端覆写优先, 无则回落注册的 TS 常量 */
export function appParam(key: AppParamKey): number {
  const value = remote.value[key]
  if (typeof value === 'number' && value > 0) return value
  return fallbacks.get(key) ?? 0
}

/** 单飞预取 (makeBoot, /config 属 system 域轨): param.* 灌入; 失败挂 BOOT_ERRORS[appParams] + 降级日志、
 *  清槽可重试, 不抛 —— 拉不到回落兜底, 入口 fire-and-forget 不阻塞挂载 */
export const { boot: syncAppParams } = makeBoot(domainOn('system'), async () => {
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> | null }>>('/config'), '读取业务参数')
  Object.assign(remote.value, parseAppParams(shell.rows))
}, 'appParams')
