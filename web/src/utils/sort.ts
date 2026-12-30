// 三态列头排序习语 (自 views/ar/index.vue 上提, 巨页续拆 2026-11-01): 纯展示助手, 零数据层依赖。
// 方向比较器收口 (质量对比 §2.3「两种排序习语并存」条): 三态列头(asc/desc/'')公用一个习语 ——
// 数值/字符串/枚举序都以基础 cmp 正向表示, desc 统一反转入参; dir 为空 = 该列不排序

/** 三态方向翻转: asc → desc → '' (不排序) → asc */
export function nextDir(d: string): string {
  return d === 'asc' ? 'desc' : d === 'desc' ? '' : 'asc'
}

/** 列头方向箭头: asc ↑ / desc ↓ / 未排序 ↕ */
export function arrow(d: string): string {
  return d === 'asc' ? '↑' : d === 'desc' ? '↓' : '↕'
}

/** 方向比较器: dir 为空返回 undefined (该列不排序), asc 正向, desc 反转入参 */
export function byDir<T>(dir: string, cmp: (a: T, b: T) => number): ((a: T, b: T) => number) | undefined {
  if (!dir) return undefined
  return dir === 'asc' ? cmp : (a, b) => cmp(b, a)
}
