// walk-portal.mjs 的类型声明 (供应商门户黑盒走查脚本, 源文件是 .mjs 无类型)
import type { MapRow } from '../tools/gen-map.d.mts'

export interface PortalPlan {
  publics: MapRow[]
  authed: MapRow[]
  detail: MapRow | null
}
export function buildPortalPlan(rows: MapRow[]): PortalPlan
