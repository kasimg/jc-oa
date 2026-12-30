// 工作汇报 (2026-11-03): data 层读轨/写轨 + 视图写反馈收口源码钉。
// 钉三件事:
//   ① 读轨: tab 拼参、行归一 (receivers/attachments 非数组退化)、rows=null 保持现值不清空、
//      填报上下文窗口状态行 (dueDateText/deadlineText/windowState) 回灌;
//   ② 写轨: 前端只拦「今日工作空 / 汇报对象空 / 超上限」三句人话 (REPORT-1001/1003/1004 同口径),
//      提交端点没有日期参数 (只能交当前周期, 暗道不存在); receiver-cfg 空名单拒发;
//   ③ 视图层写反馈只走 submitWithToast (A10), 填报表单不自己拼 toast。
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

vi.mock('@/api/http', () => ({ get: vi.fn(), post: vi.fn() }))

import { get, post } from '@/api/http'
import { BOOT_ERRORS } from '@/data/helpers'
import {
  ALL_REPORTS, DEPT_REPORTS, MY_REPORTS, REPORT_ACCESS,
  REPORT_CONTEXT, REPORT_RECEIVER_MAX, RECEIVED_REPORTS, TODAY,
  WHITELIST_CANDIDATES, WHITELIST_ROWS,
  addWhitelistEmployee, emptyReportRow, loadReportList,
  loadReportPage, loadReportToday, loadWhitelistRows,
  removeWhitelistEmployee, reportRowOf, saveReportReceiverCfg,
  searchWhitelistCandidates, submitWorkReport,
} from '@/data/report'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)

const ok = <T>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

function raw(over: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    id: '9',
    periodDate: '2026-11-03',
    reporterName: '演示经理甲',
    today: '写日报功能',
    plan: '联调 app',
    others: '',
    receivers: [{ id: 2, name: '赵一凡' }],
    attachments: [{ name: 'a.pdf', size: 2048, type: 'pdf', path: 'report/202611/ab.pdf', at: '', by: '' }],
    updatedAt: '2026-11-03 18:00:00',
    departmentName: '技术部',
    ...over,
  }
}

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  MY_REPORTS.splice(0)
  RECEIVED_REPORTS.splice(0)
  ALL_REPORTS.rows.splice(0)
  DEPT_REPORTS.rows.splice(0)
  WHITELIST_ROWS.splice(0)
  WHITELIST_CANDIDATES.splice(0)
  Object.assign(REPORT_ACCESS, {
    canViewAll: false, canViewDept: false, canManageWhitelist: false, deptAll: false, deptIds: [],
  })
  TODAY.present = false
  TODAY.row = emptyReportRow()
  REPORT_CONTEXT.periodText = ''
  REPORT_CONTEXT.periodRange = ''
  REPORT_CONTEXT.submitted = false
  REPORT_CONTEXT.receiverCfg = []
  REPORT_CONTEXT.receiverCfgStale = false
  delete BOOT_ERRORS.workreport
})

describe('读轨', () => {
  it('tab 拼参 + 行归一 (receivers/attachments 非数组退化, 过滤无 path 附件)', async () => {
    getMock.mockResolvedValueOnce(ok({ rows: [raw({ receivers: '脏数据', attachments: [{ name: 'x', path: '' }] })] }))
    await loadReportList('mine')
    expect(getMock).toHaveBeenCalledWith('/work-report?tab=mine')
    expect(MY_REPORTS).toHaveLength(1)
    expect(MY_REPORTS[0]?.receivers).toEqual([])
    expect(MY_REPORTS[0]?.attachments).toEqual([])
    expect(MY_REPORTS[0]?.departmentName).toBe('技术部')
  })

  it('rows=null (供应商基线整键不发) 保持现值不清空; [] 合法真空态照常清空', async () => {
    MY_REPORTS.splice(0, MY_REPORTS.length, reportRowOf(raw()))
    getMock.mockResolvedValueOnce(ok({ rows: null }))
    await loadReportList('mine')
    expect(MY_REPORTS).toHaveLength(1)
    getMock.mockResolvedValueOnce(ok({ rows: [] }))
    await loadReportList('mine')
    expect(MY_REPORTS).toHaveLength(0)
  })

  it('tab=today: context 回灌 + 窗口状态行 + 首行落 TODAY (present=true); 空行 present=false', async () => {
    getMock.mockResolvedValueOnce(ok({
      rows: [raw()],
      context: {
        periodText: '2026-11-03', periodRange: '11-03 17:50 ~ 11-04 17:50', submitted: true,
        dueDateText: '2026-11-03', deadlineText: '11-04 09:30', windowState: '已交',
        receiverCfg: [{ id: 2, name: '赵一凡' }],
      },
    }))
    await loadReportToday()
    expect(getMock).toHaveBeenCalledWith('/work-report?tab=today')
    expect(REPORT_CONTEXT.submitted).toBe(true)
    expect(REPORT_CONTEXT.periodRange).toContain('17:50')
    expect(REPORT_CONTEXT.dueDateText).toBe('2026-11-03')
    expect(REPORT_CONTEXT.deadlineText).toBe('11-04 09:30')
    expect(REPORT_CONTEXT.windowState).toBe('已交')
    expect(REPORT_CONTEXT.receiverCfg[0]?.id).toBe('2')
    expect(TODAY.present).toBe(true)
    expect(TODAY.row.id).toBe('9')
    getMock.mockResolvedValueOnce(ok({ rows: [], context: { submitted: false } }))
    await loadReportToday()
    expect(TODAY.present).toBe(false)
  })

  it('进页并发两支 (today+mine) 不互踩: today 回灌不被列表丢 (2026-11-04 seq 分池回归)', async () => {
    getMock.mockImplementation(((url: string) => {
      if (String(url).includes('tab=today')) {
        return Promise.resolve(ok({ rows: [], context: { periodText: '2026-11-03', periodRange: '11-03 09:30 ~ 11-04 09:30', submitted: false, receiverCfg: [] } }))
      }
      return Promise.resolve(ok({ rows: [] }))
    }) as typeof get)
    await Promise.all([loadReportToday(), loadReportList('mine')])
    expect(REPORT_CONTEXT.periodRange).toBe('11-03 09:30 ~ 11-04 09:30')
    expect(TODAY.present).toBe(false)
  })

  it('B1 失效默认: today 回灌 receiverCfgStale=true; 缺键按 false', async () => {
    getMock.mockResolvedValueOnce(ok({ rows: [], context: { receiverCfg: [], receiverCfgStale: true } }))
    await loadReportToday()
    expect(REPORT_CONTEXT.receiverCfgStale).toBe(true)
    getMock.mockResolvedValueOnce(ok({ rows: [], context: { receiverCfg: [] } }))
    await loadReportToday()
    expect(REPORT_CONTEXT.receiverCfgStale).toBe(false)
  })

  it('信封失败挂 BOOT_ERRORS (不回落假数据)', async () => {
    getMock.mockResolvedValueOnce({ code: 'REPORT-1009', message: '没有权限', data: null })
    await loadReportList('mine')
    expect(BOOT_ERRORS.workreport).toContain('没有权限')
  })
})

describe('写轨', () => {
  it('前端三句人话: 今日工作空 / 汇报对象空 / 超上限 (后端 REPORT-1001/1003/1004 同口径)', async () => {
    await expect(submitWorkReport({ today: ' ', plan: '', others: '', attachments: [], receiverIds: ['2'] })).rejects.toThrow('今日工作不能为空')
    await expect(submitWorkReport({ today: 'x', plan: '', others: '', attachments: [], receiverIds: [] })).rejects.toThrow('请至少选择一个汇报对象')
    const many = Array.from({ length: REPORT_RECEIVER_MAX + 1 }, (_, i) => String(i + 1))
    await expect(submitWorkReport({ today: 'x', plan: '', others: '', attachments: [], receiverIds: many })).rejects.toThrow(`汇报对象最多 ${REPORT_RECEIVER_MAX} 人`)
    expect(postMock).not.toHaveBeenCalled()
  })

  it('提交: 无日期参数 (只能交当前周期) + attachments 只带元数据四键', async () => {
    postMock.mockResolvedValueOnce(ok(raw({ id: '9' })))
    await submitWorkReport({
      today: ' 写日报 ', plan: ' 联调 ', others: '', receiverIds: ['2', '2', ''],
      attachments: [{ name: 'a.pdf', size: 1, type: 'pdf', path: 'report/x/a.pdf' }],
    })
    const body = postMock.mock.calls[0]?.[1] as Record<string, unknown>
    expect(postMock).toHaveBeenCalledWith('/work-report/submit', body)
    expect(body.today).toBe('写日报')
    expect(body.receiverIds).toEqual(['2'])
    expect(body.attachments).toEqual([{ name: 'a.pdf', size: 1, type: 'pdf', path: 'report/x/a.pdf' }])
    expect(body.periodDate).toBeUndefined()
  })

  it('信封非 OK 折 Error(后端原句)', async () => {
    postMock.mockResolvedValueOnce({ code: 'REPORT-1005', message: '汇报对象不存在或已停用, 请重新选择', data: null })
    await expect(submitWorkReport({ today: 'x', plan: '', others: '', attachments: [], receiverIds: ['999'] }))
      .rejects.toThrow('汇报对象不存在或已停用')
  })

  it('receiver-cfg: 空名单拒发, 有名单直发', async () => {
    await expect(saveReportReceiverCfg([])).rejects.toThrow('请至少选择一个汇报对象')
    postMock.mockResolvedValueOnce(ok(true))
    await saveReportReceiverCfg(['2'])
    expect(postMock).toHaveBeenCalledWith('/work-report/receiver-cfg', { receiverIds: ['2'] })
  })
})

describe('视图写反馈收口 (A10 源码钉)', () => {
  const src = (f: string): string => readFileSync(join(process.cwd(), f), 'utf8')
  it('填报表单写反馈只走 submitWithToast, 不手写 catch+toast', () => {
    const compose = src('src/components/WorkReportCompose.vue')
    expect(compose).toContain('submitWithToast')
    expect(compose).not.toMatch(/toast\([^)]*,'err'\)/)
  })

  it('B1 失效默认提示重新选择: 表单消费 receiverCfgStale 并标注失效', () => {
    const compose = src('src/components/WorkReportCompose.vue')
    expect(compose).toContain('REPORT_CONTEXT.receiverCfgStale')
    expect(compose).toContain('请重新选择')
  })
})

describe('全员/部门分页读轨与访问旗标 (2026-12-24)', () => {
  it('tab=all: 拼 startDate/endDate/keyword/departmentId/page/size + 回灌分页壳与 access 旗标', async () => {
    getMock.mockResolvedValueOnce(ok({
      rows: { total: 3, page: 1, size: 20, rows: [raw(), raw({ id: '10', reporterName: '别人' })] },
      access: { canViewAll: true, canViewDept: true, canManageWhitelist: true, deptAll: false, deptIds: ['5'] },
    }))
    await loadReportPage({
      tab: 'all', startDate: '2026-11-01', endDate: '2026-11-30', keyword: '日报', departmentId: '12', page: 1, size: 20,
    })
    expect(getMock).toHaveBeenCalledWith(
      '/work-report?tab=all&page=1&size=20&startDate=2026-11-01&endDate=2026-11-30&keyword=%E6%97%A5%E6%8A%A5&departmentId=12')
    expect(ALL_REPORTS.total).toBe(3)
    expect(ALL_REPORTS.rows.map((r) => r.id)).toEqual(['9', '10'])
    expect(ALL_REPORTS.rows[0]?.departmentName).toBe('技术部')
    expect(REPORT_ACCESS).toMatchObject({
      canViewAll: true, canViewDept: true, canManageWhitelist: true, deptAll: false, deptIds: ['5'],
    })
  })

  it('tab=dept: 落 DEPT_REPORTS 台账; 部门筛选空串不拼参; 失败挂 BOOT_ERRORS', async () => {
    getMock.mockResolvedValueOnce(ok({
      rows: { total: 1, page: 1, size: 20, rows: [raw()] },
      access: { canViewAll: false, canViewDept: true, canManageWhitelist: false, deptAll: false, deptIds: ['10'] },
    }))
    await loadReportPage({ tab: 'dept', startDate: '', endDate: '', keyword: '', departmentId: '', page: 1, size: 20 })
    expect(getMock).toHaveBeenCalledWith('/work-report?tab=dept&page=1&size=20')
    expect(DEPT_REPORTS.rows).toHaveLength(1)
    expect(REPORT_ACCESS.canViewDept).toBe(true)
    expect(REPORT_ACCESS.deptIds).toEqual(['10'])

    getMock.mockResolvedValueOnce({ code: 'REPORT-1021', message: '没有查看部门工作汇报的权限', data: null })
    await loadReportPage({ tab: 'dept', startDate: '', endDate: '', keyword: '', departmentId: '', page: 1, size: 20 })
    expect(BOOT_ERRORS.workreport).toContain('没有查看部门工作汇报的权限')
  })
})

describe('管理面 (白名单) 数据层', () => {
  it('白名单读轨: 列表/候选映射 + 搜索拼参', async () => {
    getMock.mockResolvedValueOnce(ok({ rows: [{ employeeId: '7', employeeName: '甲', reason: '高管', operatorName: '总监', createdAt: '2026-12-24 10:00:00' }] }))
    await loadWhitelistRows()
    expect(getMock).toHaveBeenCalledWith('/work-report/whitelist')
    expect(WHITELIST_ROWS[0]).toEqual({
      employeeId: '7', employeeName: '甲', reason: '高管', operatorName: '总监', createdAt: '2026-12-24 10:00:00',
    })

    getMock.mockResolvedValueOnce(ok({ rows: [{ employeeId: '8', empNo: 'E8', empName: '乙', deptName: '技术部' }] }))
    await searchWhitelistCandidates('乙')
    expect(getMock).toHaveBeenCalledWith('/work-report/whitelist-candidates?keyword=%E4%B9%99')
    expect(WHITELIST_CANDIDATES[0]).toEqual({ employeeId: '8', empNo: 'E8', empName: '乙', deptName: '技术部' })
  })

  it('管理写轨: 两个端点路径与载荷 + 非 OK 信封折人话', async () => {
    postMock.mockResolvedValueOnce(ok(true))
    await addWhitelistEmployee('7', '高管')
    expect(postMock).toHaveBeenLastCalledWith('/work-report/whitelist/add', { employeeId: '7', reason: '高管' })
    postMock.mockResolvedValueOnce(ok(true))
    await removeWhitelistEmployee('7')
    expect(postMock).toHaveBeenLastCalledWith('/work-report/whitelist/remove', { employeeId: '7' })

    postMock.mockResolvedValueOnce({ code: 'REPORT-1024', message: '该员工已在工作汇报白名单中', data: null })
    await expect(addWhitelistEmployee('7', '')).rejects.toThrow('该员工已在工作汇报白名单中')
  })
})
