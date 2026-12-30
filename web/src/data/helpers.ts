// src/data 公共样板层 (OPT-19): 各数据模块复制的 Envelope/unwrap/normalize 兜底/换水单飞样板收拢于此。
// 各域契约的纪律原样延续: src/api/http.ts 不解包 (禁改清单内), 判 code 的实现收进这份共享出口,
// 调用形状 = 各域引 helpers 四件套判码 (红线 E11 单轨) —— 本文件零业务知识、不 import 任何域模块、
// 不碰 reactive 数组, 形状判别 (isValidSupplierRow 式运行时边界) 留在各域, 这里只出机械样板。
// 钦定样板 (仓根模板映射表引用): 判码收口唯一实现照此 —— unwrap/unwrapRow/unwrapVoid/assertApiOn
// 四件套, 本地拷贝或裸 env.code !== 'OK' 判定即红 (红线 E11)。
// B9b (2026-10-18): bootstrap 聚合轨三函数 (bootOnce/bootstrapTables/bootstrapTopKey) 随聚合
// 退役删除 —— 32 读键全走各域 GET 端点, 本文件只剩换水/兜底/警示样板。

import { reactive } from 'vue'

import { domainOn } from '@/utils/apiDomains'

/** 后端 R 信封 (oa-copy-server R.java): 业务失败也是 HTTP 200, 靠 code 区分; data 可空 */
export interface Envelope<T> {
  code: string
  message?: string
  data: T | null
}

/** envelope 业务失败折成 Error(message), 由视图落行内错误条; data 恒非空的端点用 */
export function unwrap<T>(env: Envelope<T>, action: string): T {
  if (env.code !== 'OK') throw new Error(env.message || `${action}失败 (${env.code})`)
  if (!env.data) throw new Error(`${action}失败`)
  return env.data
}

/** 同 unwrap, 但 data 缺失抛「主档不存在」文案 —— 读回单行端点用, 文案由调用方传 (mock 轨与后端错误码文案同源) */
export function unwrapRow<T>(env: Envelope<T>, action: string, notFound: string, normalize?: (r: T) => T): T {
  if (env.code !== 'OK') throw new Error(env.message || `${action}失败 (${env.code})`)
  if (!env.data) throw new Error(notFound)
  return normalize ? normalize(env.data) : env.data
}

/** 判码不查 data —— Void 端点 (删/停用/重排等 data=null 的成功) 用 (原 12 份本地 okVoid 的单源, 判码收敛刀2) */
export function unwrapVoid<T = unknown>(env: Envelope<T>, action: string): void {
  if (env.code !== 'OK') throw new Error(env.message || `${action}失败 (${env.code})`)
}

/** 域开关断言单源 (判码收敛刀2): 关 = 折人话 Error, 句式照原 26 份逐域拷贝的公约数 */
export function assertApiOn(apiOn: boolean, domainLabel: string, action: string): void {
  if (!apiOn) throw new Error(`${domainLabel}未开启真实接口轨，无法${action}`)
}

/** 查询/请求参数文本化: <input type="number"> 经 v-model 会把用户改过的值自动转成 number,
 * 对它直接 .trim() 炸「x.trim is not a function」(2026-10-31 任务提醒数量框、2026-11-05 假期余额
 * 年份框两代同型坑) —— 年份/数量等前后端参数一律先过这里再判空, 不再散写 `.trim()`。 */
export function trimText(v: unknown): string {
  return v === null || v === undefined ? '' : String(v).trim()
}

/** 回读行标量归一: null/undefined/对象/数组 → 空串, 其余转字符串 */
export function str(v: unknown): string {
  if (v === null || v === undefined) return ''
  if (typeof v === 'string') return v
  if (typeof v === 'number' || typeof v === 'boolean') return String(v)
  return ''
}

/** 回读行数值归一: 空串/null/非有限数 → null */
export function numOrNull(v: unknown): number | null {
  if (v === null || v === undefined || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}

/** 回读行对象归一: 非对象/数组 → null */
export function objOf(v: unknown): Record<string, unknown> | null {
  return v !== null && typeof v === 'object' && !Array.isArray(v) ? v as Record<string, unknown> : null
}

/** 回读行数组归一: 非数组 → 空数组 */
export function listOf<T>(v: unknown): T[] {
  return Array.isArray(v) ? v as T[] : []
}

/** 回读行字符串数组归一: 非数组/标量项剔除 */
export function stringsOf(v: unknown): string[] {
  return listOf<unknown>(v).map(str).filter(Boolean)
}

/** 后端回读行「数组键兜底」公共段: 非数组的键替换为 []、其余键原样透传 (原 7 份 normalize 的公约数;
 *  比 `?? []` 强一档 —— 错位 string 也拦得住, 同 OPT-18 对 suppliers normalizeRow 的升级口径) */
export function withArrayKeys<T extends object>(row: T, keys: ReadonlyArray<keyof T>): T {
  const out = { ...row }
  for (const k of keys) {
    if (!Array.isArray(out[k])) (out as Record<string, unknown>)[k as string] = []
  }
  return out
}

/** hydrate 失败日志单源 (L23 起文案中性): 「[域] bootstrap 预取失败:」——
 *  makeBoot 域失败已挂 BOOT_ERRORS 显式警示+空态, system/sysadmin/acct 变体由页面行内文案自管,
 *  三种形态共用一条 console.warn, 不再断言「继续用 mock 数据」(真轨已无 mock 可回落) */
export function logHydrate(tag: string, err: unknown): void {
  console.warn(`[${tag}] bootstrap 预取失败:`, err)
}

/** 域级换水错误注册表 (L23 换水失败显式化): tag → 人话错误文案, 键不存在 = 该域无错。
 *  真轨 boot 失败不再吞错回落种子 —— 页面数组保持初始空, DataLoadBanner 按域读此表挂警示条,
 *  重试成功(hydrate 落位)即清除。mock 轨(apiOn=false)永不写此表。 */
export const BOOT_ERRORS = reactive<Record<string, string>>({})

/** 错误人话化: Error 取 message (http 层已折人话, 如「连不上服务器，请检查网络或稍后再试」), 其余 String */
export function bootErrorText(err: unknown): string {
  return err instanceof Error ? err.message : String(err)
}

/** 真轨初始空 + mock 轨种子 (L23): 域开 → 初始 [] 等换水; 域关(mock) → 保留种子常量。
 *  各域种子数组照 `reactive<T[]>(seedRows('域', [ ...种子... ]))` 使用 —— 真轨失败绝不回落种子。 */
export function seedRows<T>(domain: string, seed: T[]): T[] {
  return domainOn(domain) ? [] : seed
}

/**
 * 换水单飞样板工厂: 产出各域的 ensure<域>Boot —— 开关关=直接返回; 幂等 + promise 去重;
 * 失败清槽可重试 + 挂域级错误(BOOT_ERRORS) + 降级日志; 成功清除错误 (重试落位警示条即消失)。
 * boot 槽位随闭包各域一份, 互不串水。
 * 返回 {boot, reset} (读模型 K1 手动重取): reset 作废成功备忘, 下次 boot 真发 hydrate;
 * 失败后槽本为 null, reset 幂等无害 —— 视图侧并发防抖由钮的 loading 态自管, 这里不做在飞保护。
 * 其余域 reset 白拿不取 (YAGNI), 只有 projects 挂手动刷新钮。
 * system/sysadmin 的变体 (rejection 要传出给页面落行内文案) 不走这里, 只共享 logHydrate。
 */
export function makeBoot(apiOn: boolean, hydrate: () => Promise<void>, tag: string): { boot: () => Promise<void>, reset: () => void } {
  let boot: Promise<void> | null = null
  return {
    boot: () => {
      if (!apiOn) return Promise.resolve()
      boot ??= hydrate()
        .then(() => {
          delete BOOT_ERRORS[tag]
        })
        .catch((e: unknown) => {
          boot = null // 失败可重试
          BOOT_ERRORS[tag] = bootErrorText(e)
          logHydrate(tag, e)
        })
      return boot
    },
    reset: () => {
      boot = null
    },
  }
}
