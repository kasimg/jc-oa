// style-audit.mjs 的类型声明 (node 侧工具脚本, 源文件是 .mjs 无类型; 照 gen-map.d.mts 先例)
export interface UniverseCounts {
  routerPages: number
  viewFiles: number
  componentFiles: number
  layoutsFiles: number
  portalFiles: number
  total: number
}

export interface Universe {
  routePageFiles: string[]
  skeletonPages: string[]
  viewFiles: string[]
  componentFiles: string[]
  layoutFiles: string[]
  portalFiles: string[]
  files: string[]
  counts: UniverseCounts
}

export interface AuditRule {
  id: string
  tier: 'base' | 'hard'
  pick: (u: Universe) => string[]
  detect: (text: string) => number
  /** 可选: 命中行号 (1 基) —— 有 lines 的规则由 scanAll 做 line 级 ignore 过滤后计数 */
  lines?: (text: string) => number[]
  bite: { planted: string; compliant: string }
}

export interface Finding {
  ruleId: string
  /** 相对 web/ 根的路径, 如 src/views/ar/index.vue */
  file: string
  count: number
}

export function buildUniverse(): Universe
export function crossCheck(u: Universe): string[]
export function printSummary(u: Universe): void
export const RULES: AuditRule[]
export function scanAll(only?: string[]): Finding[]
