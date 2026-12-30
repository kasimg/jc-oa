/**
 * KeepAlive 缓存键(多标签刀 2026-10-19 定型, 页签栏已裁 2026-11-04 但缓存键语义保留):
 * 详情路由(带 params)按 fullPath —— 每条记录一实例;列表路由按 name 单实例。
 * **不能用 fullPath 一刀切**:reim/settle 读 ?doc= 开抽屉后 replace 清 query,
 * 按 fullPath 会瞬间重建实例、抽屉状态全丢。
 * 独立纯函数模块(不 import router):useKeepAliveRefresh 的消费页在测试里只桩 useRoute,
 * 走不到 vue-router 的 createRouter —— 住 utils/routes.ts 会把整张路由表拖进测试模块图。
 */
export function routeTabKey(r: { params: Record<string, unknown>; name: unknown; fullPath: string }): string {
  return Object.keys(r.params).length > 0 ? r.fullPath : String(r.name)
}

/** 主布局 RouterView 的 KeepAlive 键: 中心容器(路由级页签容器, matched 深度 ≥3)按容器 path 单实例
 *  —— 换中心子页不换容器实例; 其余仍照 routeTabKey(列表 name / 详情 fullPath)。
 *  容器内层子页的缓存键归 TabCenter 自己的 KeepAlive 管(各自按 routeTabKey 叶子)。 */
export function layoutTabKey(r: {
  params: Record<string, unknown>
  name: unknown
  fullPath: string
  matched: readonly { path: string }[]
}): string {
  const container = r.matched[1]
  return r.matched.length > 2 && container ? `center:${container.path}` : routeTabKey(r)
}
