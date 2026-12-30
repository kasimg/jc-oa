// walk.mjs 的类型声明 (黑盒走查脚本, 源文件是 .mjs 无类型)
import type { MapRow } from '../tools/gen-map.d.mts'

export interface PlanPage { title: string, path: string }
export interface PlanDetail { prefix: string, from: string }
export function buildPlan(rows: MapRow[]): { pages: PlanPage[], details: PlanDetail[] }
