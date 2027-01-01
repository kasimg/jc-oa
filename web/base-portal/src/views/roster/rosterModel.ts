// 基地花名册页纯模型：列定义、状态纯底色映射与 FilterRail 筛选联动
import type { OperatingRosterRow } from '@/data/baseOperating'
import type { GridColumn, GridTone } from '../../components/gridModel'

export interface RosterFilterState {
  keyword: string
  dept: string
  status: string
}

/** 在职状态纯底色映射（无状态标签/胶囊） */
export function rosterWorkStatusTone(workStatus: number): GridTone {
  if (workStatus === 2) return 'ok'
  if (workStatus === 1) return 'info'
  if (workStatus === 3) return 'warn'
  return 'muted'
}

export const ROSTER_COLUMNS: GridColumn<OperatingRosterRow>[] = [
  {
    key: 'empName',
    label: '姓名',
    sticky: 'left',
    stickyOffset: 0,
    width: 120,
    totalLabel: '合计',
  },
  {
    key: 'empNo',
    label: '工号',
    minWidth: 100,
    mono: true,
  },
  {
    key: 'orgGroup',
    label: '组织与岗位',
    children: [
      { key: 'deptName', label: '所属部门', minWidth: 160 },
      { key: 'positionName', label: '岗位', minWidth: 140 },
    ],
  },
  {
    key: 'hireDate',
    label: '入职日期',
    minWidth: 118,
    align: 'center',
    mono: true,
  },
  {
    key: 'workStatusText',
    label: '在职状态',
    minWidth: 96,
    align: 'center',
    cellTone: (row) => rosterWorkStatusTone(row.workStatus),
  },
  {
    key: 'hasAccount',
    label: 'OA 账号',
    sticky: 'right',
    stickyOffset: 0,
    width: 96,
    align: 'center',
    valueGetter: (row) => (row.hasAccount ? '已开通' : '未开通'),
    cellTone: (row) => (row.hasAccount ? 'accent' : 'muted'),
    totalFormatter: (rows) => `${rows.filter((r) => r.hasAccount).length} 人开通`,
  },
]

/** 根据左侧 FilterRail 条件联动过滤基地花名册 */
export function filterRosterRows(
  rows: readonly OperatingRosterRow[],
  filter: RosterFilterState,
): OperatingRosterRow[] {
  const kw = filter.keyword.trim().toLowerCase()
  const dept = filter.dept.trim()
  const status = filter.status.trim()

  return rows.filter((row) => {
    if (dept && row.deptName !== dept) return false
    if (status && status !== 'all' && row.workStatusText !== status) return false
    if (kw) {
      const hay = `${row.empNo} ${row.empName} ${row.deptName} ${row.positionName}`.toLowerCase()
      if (!hay.includes(kw)) return false
    }
    return true
  })
}
