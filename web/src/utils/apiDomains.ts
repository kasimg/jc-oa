// API 域开关统一解析 (C7 收尾: 逐域开关退役 → 全局缺省实 API)
// VITE_API_DOMAINS 三种语义:
//   未设置 (缺省)     → 全部域实 API (C7 退役后的常态)
//   'mock' (特殊值)   → 全部域 mock (回归测试显式降轨用)
//   逗号分隔域清单    → 并行期语义: 只开清单内域, 清单外仍 mock
// String() 收敛: import.meta.env 的自定义键在 vite/client 类型里是 any,
// 直接 .split 会让回调参数落 implicit any (vue-tsc TS7006), 且禁 any 是本仓 error 级门禁
const RAW = String(import.meta.env.VITE_API_DOMAINS ?? '').trim()
const ALL_ON = RAW === ''
const ALL_MOCK = RAW.toLowerCase() === 'mock'

/** 域开关: 该域是否发真实请求 (各数据域导出名不变, 仅换实现, 视图引用零改动) */
export const domainOn = (d: string): boolean => ALL_ON || (!ALL_MOCK && RAW.split(',').map((s) => s.trim()).includes(d))
