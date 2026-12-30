// 填报总览线判据与读面封装 (刀A-2, 2026-11-12):
// biz/baseFill 纯规则 (列表派生/矩阵日历/考勤对照词/单格历史词/保存量归一) +
// data/base 三支新读封装的形状归一 (fill-overview / settle-recon / task-daily-log, 照仓内 mock http 法)。
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { get, post } from '@/api/http'
import {
  attendDiffText, cellMapOf, cellSaveQty, dailyLogText, fillListRows, fillMemberKey,
  fillTaskKey, matrixDays, reconOverTotal,
} from '@/biz/baseFill'
import {
  fetchBaseDailyLogs, fetchBaseFillOverview, fetchBaseSettleRecon, saveBaseTaskFloorQty,
} from '@/data/base'
import type { BaseFillGroup } from '@/data/base'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

const GROUP: BaseFillGroup = {
  task: {
    id: '7', projectCode: 'P1', projectName: '项目甲', baseId: '3', baseName: '基地甲',
    title: '项目甲×基地甲 语音转写', status: 1, statusText: '进行中', comboText: '语音转写/条',
    floorQty: '10', estQty: '500', leaderName: '', memberCount: 0, settledMonths: 0, remark: '',
  },
  totalQty: '135',
  members: [
    {
      empId: '101', empName: '张三', filledDays: 2, missingDays: 1, totalQty: '80', editCount: 3,
      dailies: [
        { date: '2026-11-02', qty: '45', locked: false },
        { date: '2026-11-03', qty: '35', locked: true },
      ],
    },
    {
      empId: '102', empName: '李四', filledDays: 1, missingDays: 2, totalQty: '55', editCount: 0,
      dailies: [{ date: '2026-11-02', qty: '55', locked: false }],
    },
  ],
}

describe('biz/baseFill 判据', () => {
  it('扁平列表: 每组组头在前人行随后, 组头带组内合计, 键无撞', () => {
    const rows = fillListRows([GROUP])
    expect(rows.map((r) => r.kind)).toEqual(['task', 'member', 'member'])
    const head = rows[0]
    expect(head && head.kind === 'task' ? head.filledDays : -1).toBe(3)
    expect(head && head.kind === 'task' ? head.missingDays : -1).toBe(3)
    expect(head && head.kind === 'task' ? head.editCount : -1).toBe(3)
    expect(rows.map((r) => r.key)).toEqual([fillTaskKey('7'), fillMemberKey('7', '101'), fillMemberKey('7', '102')])
  })

  it('矩阵日期列: 闭区间逐日含跨月; 倒序/空区间折空', () => {
    expect(matrixDays('2026-11-30', '2026-12-02')).toEqual([
      '2026-11-30', '2026-12-01', '2026-12-02',
    ])
    expect(matrixDays('2026-02-27', '2026-03-01')).toEqual([
      '2026-02-27', '2026-02-28', '2026-03-01',
    ])
    expect(matrixDays('', '2026-11-30')).toEqual([])
    expect(matrixDays('2026-11-30', '2026-11-01')).toEqual([])
  })

  it('日期→格映射与显示值 (无报量 = 空串)', () => {
    const map = cellMapOf(GROUP.members[0]?.dailies ?? [])
    expect(map.get('2026-11-02')?.qty).toBe('45')
    expect(map.get('2026-11-05')).toBeUndefined()
  })

  it('考勤对照词: 未落档显式警示; 相等不出差异; 差异取绝对值', () => {
    expect(attendDiffText(null, 5)).toBe('考勤未落档')
    expect(attendDiffText(5, 5)).toBe('出勤 5 天 / 填报 5 天')
    expect(attendDiffText(6, 4)).toBe('出勤 6 天 / 填报 4 天 · 差 2 天')
    expect(attendDiffText(3, 5)).toBe('出勤 3 天 / 填报 5 天 · 差 2 天')
  })

  it('单格保存量归一: 空串 = 停报 0, 负值钳 0', () => {
    expect(cellSaveQty('')).toBe(0)
    expect(cellSaveQty('12')).toBe(12)
    expect(cellSaveQty(-3)).toBe(0)
  })

  it('单格历史词: 首报「新增 N」; 覆盖「旧 → 新」; 代改带操作人', () => {
    expect(dailyLogText({ oldQty: null, newQty: '45', selfFlag: true, operatorName: '张三' })).toBe('新增 45')
    expect(dailyLogText({ oldQty: '45', newQty: '50', selfFlag: true, operatorName: '张三' })).toBe('45 → 50')
    expect(dailyLogText({ oldQty: '45', newQty: '50', selfFlag: false, operatorName: '王 leader' }))
      .toBe('45 → 50（王 leader 代改）')
  })

  it('对账 Σ超量字符串归一求和', () => {
    expect(reconOverTotal([{ overQty: '10.5' }, { overQty: '2' }, { overQty: '' }])).toBeCloseTo(12.5)
  })
})

describe('data/base 填报总览线读封装', () => {
  beforeEach(() => {
    getMock.mockReset()
    postMock.mockReset()
  })

  it('fill-overview: 查询串拼筛选项, 行形状归一 (量字段字符串透传, 缺格折空)', async () => {
    getMock.mockResolvedValue(ok({ rows: [GROUP], hiddenColumns: {} }))
    const groups = await fetchBaseFillOverview({ taskId: '7', kw: '张', from: '2026-11-01', to: '2026-11-30' })

    expect(String(getMock.mock.calls.at(0)?.[0])).toBe('/base/fill-overview?taskId=7&kw=%E5%BC%A0&from=2026-11-01&to=2026-11-30')
    expect(groups[0]?.task.estQty).toBe('500')
    expect(groups[0]?.members[0]?.totalQty).toBe('80')
    expect(groups[0]?.members[0]?.dailies[0]).toEqual({ date: '2026-11-02', qty: '45', locked: false })
  })

  it('settle-recon: 壳带组级头, 人行 attendDays null = 未落档原样可空', async () => {
    getMock.mockResolvedValue(ok({
      rows: [{ empId: 101, empName: '张三', filledDays: 2, totalQty: '80', overQty: '25', attendDays: null, dailies: GROUP.members[0]?.dailies }],
      task: GROUP.task, ym: '2026-11', settled: false, floorQty: '10',
    }))
    const shell = await fetchBaseSettleRecon('7', '2026-11')

    expect(String(getMock.mock.calls.at(0)?.[0])).toBe('/base/settle-recon?taskId=7&ym=2026-11')
    expect(shell.settled).toBe(false)
    expect(shell.floorQty).toBe('10')
    expect(shell.rows[0]?.attendDays).toBeNull()
    expect(shell.rows[0]?.overQty).toBe('25')
  })

  it('task-daily-log: 三键查询串, 留痕行归一 (首报 oldQty 空保持 null)', async () => {
    getMock.mockResolvedValue(ok({
      rows: [
        { oldQty: null, newQty: '45', selfFlag: true, operatorName: '张三', createdAt: '2026-11-02 09:30' },
        { oldQty: '45', newQty: '50', selfFlag: false, operatorName: '王 leader', createdAt: '2026-11-03 10:00' },
      ],
    }))
    const logs = await fetchBaseDailyLogs('7', '101', '2026-11-02')

    expect(String(getMock.mock.calls.at(0)?.[0])).toBe('/base/task-daily-log?taskId=7&empId=101&date=2026-11-02')
    expect(logs[0]?.oldQty).toBeNull()
    expect(logs[1]?.selfFlag).toBe(false)
  })

  it('floor-qty: 显式设值走专口 (0 = 无保底也发)', async () => {
    postMock.mockResolvedValue(ok({ id: 7 }))
    getMock.mockResolvedValue(ok({ rows: [], hiddenColumns: {} })) // 写后自闭环重拉任务台账 (D4①)
    await saveBaseTaskFloorQty('7', 0)

    expect(postMock.mock.calls.at(0)?.[0]).toBe('/base/task/floor-qty')
    expect(postMock.mock.calls.at(0)?.[1]).toEqual({ taskId: 7, floorQty: 0 })
  })
})
