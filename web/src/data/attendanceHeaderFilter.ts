// 考勤管理与基地经营考勤表头筛选/排序/交叉分面通用前端数据层 (ADR 0018 / Ticket 11)
// 零 Pinia 依赖，集中承接 /api/attendance/*/facets 与 /api/base-operating/attendance/*/facets 懒加载、
// 枚举值→文案映射以及工作日位图拆值函数，避免超出 data/attendance.ts 与 data/attendanceconfig.ts 800 行红线。
import { queryServerFacets } from '@/data/tableFilterApi'
import { trimText } from '@/data/helpers'
import type { ColumnFilterMap, FacetResult, TableSortState } from '@/biz/tableFilter'
import {
  DAILY_STATUS_OPTIONS,
  PUNCH_TYPE_OPTIONS,
  WORKDAY_OPTIONS,
} from '@/data/attendanceVocab'
import {
  ATTENDANCE_TYPE_OPTIONS,
  SHIFT_TYPE_OPTIONS,
} from '@/data/attendanceconfigVocab'

export interface TableFilterExtra {
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

const DAILY_STATUS_MAP = new Map(DAILY_STATUS_OPTIONS.map((o) => [String(o.code), o.label]))
const PUNCH_TYPE_MAP = new Map(PUNCH_TYPE_OPTIONS.map((o) => [String(o.code), o.label]))
const GROUP_TYPE_MAP = new Map(ATTENDANCE_TYPE_OPTIONS.map((o) => [String(o.code), o.label]))
const SHIFT_TYPE_MAP = new Map(SHIFT_TYPE_OPTIONS.map((o) => [String(o.code), o.label]))
const CONFIRM_STATUS_MAP = new Map([['0', '未确认'], ['1', '已确认']])
const ENABLED_MAP = new Map([['true', '启用'], ['false', '停用']])
const SEALED_MAP = new Map([['true', '已封账'], ['false', '未封账']])
const DEFAULT_SHIFT_MAP = new Map([['true', '默认'], ['false', '—']])

export function dailyStatusLabel(v: string): string {
  return DAILY_STATUS_MAP.get(v) ?? v
}

export function punchTypeLabel(v: string): string {
  return PUNCH_TYPE_MAP.get(v) ?? v
}

export function groupTypeLabel(v: string): string {
  return GROUP_TYPE_MAP.get(v) ?? v
}

export function shiftTypeLabel(v: string): string {
  return SHIFT_TYPE_MAP.get(v) ?? v
}

export function confirmStatusLabel(v: string): string {
  return CONFIRM_STATUS_MAP.get(v) ?? v
}

export function enabledLabel(v: string): string {
  return ENABLED_MAP.get(v) ?? v
}

export function sealedLabel(v: string): string {
  return SEALED_MAP.get(v) ?? v
}

export function defaultShiftLabel(v: string): string {
  return DEFAULT_SHIFT_MAP.get(v) ?? v
}

export function workdayLabels(codes: number[]): string[] {
  return [...codes]
    .sort((a, b) => a - b)
    .map((c) => WORKDAY_OPTIONS.find((o) => o.code === c)?.label ?? '')
    .filter(Boolean)
}

export function queryAttendanceGroupFacets(
  filter: { keyword?: string; enabled?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/attendance/groups/facets', colKey, kw, activeFilters, {
    keyword: trimText(filter.keyword),
    enabled: filter.enabled,
  })
}

export function queryAttendancePunchFacets(
  filter: { employeeId?: string; from?: string; to?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/attendance/punches/facets', colKey, kw, activeFilters, {
    employeeId: filter.employeeId,
    from: filter.from,
    to: filter.to,
  })
}

export function queryAttendanceDailyFacets(
  filter: { employeeId?: string; status?: string; from?: string; to?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/attendance/dailies/facets', colKey, kw, activeFilters, {
    employeeId: filter.employeeId,
    status: filter.status,
    from: filter.from,
    to: filter.to,
  })
}

export function queryAttendanceMonthlyFacets(
  filter: { year?: string; month?: string; groupId?: string; departmentId?: string; hasException?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/attendance/monthlies/facets', colKey, kw, activeFilters, {
    year: trimText(filter.year),
    month: filter.month,
    groupId: filter.groupId,
    departmentId: filter.departmentId,
    hasException: filter.hasException === 'true' ? 'true' : undefined,
  })
}

export function queryAttendanceBalanceFacets(
  filter: { year?: string; departmentId?: string; employeeIds?: string[] },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  const ids = (filter.employeeIds ?? []).filter(Boolean)
  return queryServerFacets('/attendance/leave-balances/facets', colKey, kw, activeFilters, {
    year: trimText(filter.year),
    departmentId: filter.departmentId,
    employeeIds: ids.length ? ids.join(',') : undefined,
  })
}

export function queryAttendanceShiftFacets(
  filter: { keyword?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/attendance/shifts/facets', colKey, kw, activeFilters, {
    keyword: trimText(filter.keyword),
  })
}

export function queryAttendanceCardPointFacets(
  filter: { keyword?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/attendance/card-points/facets', colKey, kw, activeFilters, {
    keyword: trimText(filter.keyword),
  })
}

export function queryAttendanceCardWifiFacets(
  filter: { keyword?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/attendance/card-wifis/facets', colKey, kw, activeFilters, {
    keyword: trimText(filter.keyword),
  })
}

export function queryBaseAttGroupFacets(
  baseId: string,
  filter: { keyword?: string; enabled?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/base-operating/attendance/groups/facets', colKey, kw, activeFilters, {
    baseId: trimText(baseId),
    keyword: trimText(filter.keyword),
    enabled: filter.enabled,
  })
}

export function queryBaseAttMonthlyFacets(
  baseId: string,
  filter: { year?: string; month?: string; groupId?: string; hasException?: string },
  colKey: string,
  kw: string,
  activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/base-operating/attendance/monthlies/facets', colKey, kw, activeFilters, {
    baseId: trimText(baseId),
    year: trimText(filter.year),
    month: filter.month,
    groupId: filter.groupId,
    hasException: filter.hasException === 'true' ? 'true' : undefined,
  })
}
