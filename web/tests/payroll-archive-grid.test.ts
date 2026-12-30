// 薪资档案基准值表格 data 层 (2026-11-27 基准表格刀): 读壳逐键落形状 / 单格保存请求体 /
// 全量 CSV 导出。按调用方方式测: mock @/api/http 与 @/utils/csv, 走 data 层公开函数。
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

vi.mock('@/utils/csv', () => ({
  downloadCsv: vi.fn(),
}))

import { get, post } from '@/api/http'
import { downloadCsv } from '@/utils/csv'
import {
  SAL_ARCHIVE_GRID, exportPayrollArchiveGrid, loadPayrollArchiveGrid, savePayrollArchiveCell, syncPickedRows,
} from '@/data/payrollArchiveGrid'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const csvMock = vi.mocked(downloadCsv)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

/** 读壳状态逐键归空 (模块级 reactive 台账跨用例复用) */
function resetState(): void {
  SAL_ARCHIVE_GRID.rows = []
  SAL_ARCHIVE_GRID.total = 0
  SAL_ARCHIVE_GRID.page = 1
  SAL_ARCHIVE_GRID.size = 20
  SAL_ARCHIVE_GRID.columns = []
  SAL_ARCHIVE_GRID.monthLocked = false
  SAL_ARCHIVE_GRID.csvText = ''
}

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  csvMock.mockReset()
  resetState()
})

describe('读接口解析 (GET /payroll/archive-grid)', () => {
  it('rows/columns/unified/monthLocked/csvText 逐键落形状; 缺键 amount null / unified false', async () => {
    getMock.mockResolvedValue(ok({
      rows: {
        rows: [
          {
            employeeId: 7, employeeName: '员工甲',
            cells: [
              { itemId: 11, amount: '8000', unified: false },
              { itemId: 12 }, // 缺 amount/unified = 无值且非统一
            ],
          },
          { employeeId: 8, employeeName: '员工乙' }, // 缺 cells
        ],
        total: 2, page: 2, size: 10,
      },
      hiddenColumns: {},
      columns: [{ itemId: 11, itemName: '基本工资' }],
      monthLocked: true,
      csvText: '员工,基本工资\r\n员工甲,8000',
    }))
    await loadPayrollArchiveGrid('3', 2026, 11, 2, 10)
    expect(String(getMock.mock.calls[0][0])).toBe('/payroll/archive-grid?groupId=3&year=2026&month=11&page=2&size=10')
    expect(SAL_ARCHIVE_GRID.total).toBe(2)
    expect(SAL_ARCHIVE_GRID.page).toBe(2)
    expect(SAL_ARCHIVE_GRID.size).toBe(10)
    expect(SAL_ARCHIVE_GRID.monthLocked).toBe(true)
    expect(SAL_ARCHIVE_GRID.csvText).toContain('员工甲')
    expect(SAL_ARCHIVE_GRID.columns).toEqual([{ itemId: '11', itemName: '基本工资' }])
    expect(SAL_ARCHIVE_GRID.rows[0].cells).toEqual([
      { itemId: '11', amount: 8000, unified: false },
      { itemId: '12', amount: null, unified: false },
    ])
    expect(SAL_ARCHIVE_GRID.rows[1].cells).toEqual([])
    // 行自带加载年月 (编辑形态刀 D41): 批量/粘贴执行中改筛选也写回原月份
    expect(SAL_ARCHIVE_GRID.rows[0].loadedPeriod).toEqual({ year: 2026, month: 11 })
    expect(SAL_ARCHIVE_GRID.rows[1].loadedPeriod).toEqual({ year: 2026, month: 11 })
  })

  it('读壳整体缺键 = 空状态默认 (columns [] / monthLocked false / csvText "")', async () => {
    getMock.mockResolvedValue(ok({}))
    await loadPayrollArchiveGrid('3', 2026, 11, 1, 20)
    expect(SAL_ARCHIVE_GRID.rows).toEqual([])
    expect(SAL_ARCHIVE_GRID.total).toBe(0)
    expect(SAL_ARCHIVE_GRID.columns).toEqual([])
    expect(SAL_ARCHIVE_GRID.monthLocked).toBe(false)
    expect(SAL_ARCHIVE_GRID.csvText).toBe('')
  })

  it('空组薄预检不进 HTTP; 业务码失败折服务端原句', async () => {
    await expect(loadPayrollArchiveGrid('', 2026, 11, 1, 20)).rejects.toThrow('请先选择薪资组')
    expect(getMock).not.toHaveBeenCalled()

    getMock.mockResolvedValue({ code: 'SAL-1097', message: '数据范围外', data: null })
    await expect(loadPayrollArchiveGrid('3', 2026, 11, 1, 20)).rejects.toThrow('数据范围外')
  })

  it('人员筛选: keyword 去前后空格 + departmentId 非空才拼进查询串', async () => {
    getMock.mockResolvedValue(ok({}))
    await loadPayrollArchiveGrid('3', 2026, 11, 1, 20, '  张  ', '31')
    const q = new URLSearchParams(String(getMock.mock.calls[0][0]).split('?')[1])
    expect(q.get('keyword')).toBe('张')
    expect(q.get('departmentId')).toBe('31')
    expect(q.toString()).toContain('groupId=3')

    await loadPayrollArchiveGrid('3', 2026, 11, 1, 20, '张')
    const onlyKw = String(getMock.mock.calls[1][0])
    expect(new URLSearchParams(onlyKw.split('?')[1]).get('keyword')).toBe('张')
    expect(onlyKw).not.toContain('departmentId=')

    await loadPayrollArchiveGrid('3', 2026, 11, 1, 20, '   ', '')
    const empty = String(getMock.mock.calls[2][0])
    expect(empty).not.toContain('keyword=')
    expect(empty).not.toContain('departmentId=')
  })
})

describe('单格保存 (POST /payroll/archive/cell)', () => {
  it('amount 数值与 null 清空原样透传 (同日覆盖语义归后端)', async () => {
    postMock.mockResolvedValue(ok(null))
    await savePayrollArchiveCell('7', 2026, 11, '11', 9000)
    expect(postMock).toHaveBeenCalledWith('/payroll/archive/cell', {
      employeeId: '7', year: 2026, month: 11, itemId: '11', amount: 9000,
    })

    await savePayrollArchiveCell('7', 2026, 11, '11', null)
    expect(postMock.mock.calls[1][1]).toEqual({
      employeeId: '7', year: 2026, month: 11, itemId: '11', amount: null,
    })
  })

  it('缺员工/项目 id 与负额薄预检不进 HTTP', async () => {
    await expect(savePayrollArchiveCell('', 2026, 11, '11', 1)).rejects.toThrow('缺少员工 id')
    await expect(savePayrollArchiveCell('7', 2026, 11, '', 1)).rejects.toThrow('缺少工资项目 id')
    await expect(savePayrollArchiveCell('7', 2026, 11, '11', -1)).rejects.toThrow('金额须为非负数字')
    expect(postMock).not.toHaveBeenCalled()
  })

  it('业务失败折服务端原句上抛 (由格红标承载, 不另吞错)', async () => {
    postMock.mockResolvedValue({ code: 'SAL-1060', message: '金额超出上限', data: null })
    await expect(savePayrollArchiveCell('7', 2026, 11, '11', 900000)).rejects.toThrow('金额超出上限')
  })
})

describe('导出 (当前读壳 csvText 落盘)', () => {
  it('文件名带生效月, 文本原样交给 downloadCsv; 空文本也允许', () => {
    SAL_ARCHIVE_GRID.csvText = '员工,基本工资\r\n员工甲,8000'
    exportPayrollArchiveGrid('2026-11')
    expect(csvMock).toHaveBeenCalledWith('薪资档案_2026-11.csv', '员工,基本工资\r\n员工甲,8000')

    SAL_ARCHIVE_GRID.csvText = ''
    exportPayrollArchiveGrid('2026-12')
    expect(csvMock).toHaveBeenLastCalledWith('薪资档案_2026-12.csv', '')
  })
})
describe('跨页选中缓存 syncPickedRows (编辑形态刀)', () => {
  const rows = [
    { id: '1', name: '员工甲' },
    { id: '2', name: '员工乙' },
  ]
  const keyOf = (r: { id: string }): string => r.id

  it('翻页保留: 当前页不含已选行也不剔除 (只随 selected 增删)', () => {
    const prev = new Map(rows.map((r) => [r.id, r]))
    const next = syncPickedRows(prev, ['1', '2'], [], keyOf)
    expect([...next.keys()]).toEqual(['1', '2'])
    expect(next.get('1')?.name).toBe('员工甲')
  })

  it('当前页新勾选的行从 gridRows 补进缓存; 取消勾选即剔除', () => {
    const next = syncPickedRows(new Map(), ['2'], rows, keyOf)
    expect([...next.keys()]).toEqual(['2'])
    const pruned = syncPickedRows(next, [], rows, keyOf)
    expect([...pruned.keys()]).toEqual([])
  })

  it('selected 清空后缓存为空; 输出按 selected 顺序', () => {
    const prev = new Map(rows.map((r) => [r.id, r]))
    expect(syncPickedRows(prev, [], rows, keyOf).size).toBe(0)
    expect([...syncPickedRows(prev, ['2', '1'], rows, keyOf).keys()]).toEqual(['2', '1'])
  })
})
