import { describe, expect, it } from 'vitest'
import type { OperatingRosterRow } from '@/data/baseOperating'
import {
  ROSTER_COLUMNS,
  filterRosterRows,
  rosterWorkStatusTone,
} from '../base-portal/src/views/roster/rosterModel'

const sampleRows: OperatingRosterRow[] = [
  {
    empId: '1',
    empNo: 'E001',
    empName: '张三',
    deptId: '10',
    deptName: '标注一部',
    positionName: '标注专员',
    workStatus: 2,
    workStatusText: '正式',
    hireDate: '2025-01-10',
    hasAccount: true,
  },
  {
    empId: '2',
    empNo: 'E002',
    empName: '李四',
    deptId: '11',
    deptName: '标注二部',
    positionName: '质检员',
    workStatus: 1,
    workStatusText: '试用',
    hireDate: '2026-10-01',
    hasAccount: false,
  },
  {
    empId: '3',
    empNo: 'E003',
    empName: '王五',
    deptId: '10',
    deptName: '标注一部',
    positionName: '任务负责人',
    workStatus: 3,
    workStatusText: '待离职',
    hireDate: '2024-06-15',
    hasAccount: true,
  },
]

describe('基地花名册模型与 FilterRail 筛选联动', () => {
  it('列定义包含首尾冻结列与状态纯底色映射', () => {
    expect(ROSTER_COLUMNS[0]?.sticky).toBe('left')
    expect(ROSTER_COLUMNS[ROSTER_COLUMNS.length - 1]?.sticky).toBe('right')
    expect(rosterWorkStatusTone(2)).toBe('ok')
    expect(rosterWorkStatusTone(1)).toBe('info')
    expect(rosterWorkStatusTone(3)).toBe('warn')
    expect(rosterWorkStatusTone(4)).toBe('muted')
  })

  it('FilterRail 的关键词、部门与在职状态联合筛选生效', () => {
    expect(filterRosterRows(sampleRows, { keyword: '', dept: '', status: 'all' })).toHaveLength(3)
    expect(filterRosterRows(sampleRows, { keyword: 'E002', dept: '', status: 'all' }).map((r) => r.empName)).toEqual(['李四'])
    expect(filterRosterRows(sampleRows, { keyword: '', dept: '标注一部', status: 'all' }).map((r) => r.empName)).toEqual(['张三', '王五'])
    expect(filterRosterRows(sampleRows, { keyword: '', dept: '标注一部', status: '正式' }).map((r) => r.empName)).toEqual(['张三'])
    expect(filterRosterRows(sampleRows, { keyword: '不存在', dept: '', status: 'all' })).toEqual([])
  })
})
