// 考勤年份参数数字化兜底回归 (2026-11-05 假期余额「q.year.trim is not a function」红 toast):
// <input type="number"> 经 v-model 会把用户改过的年份变 number, 数据层对它直接 .trim() 炸 ——
// 12 处调用点统一走 data/helpers trimText 后, 数字年份必须照常出参 (读侧拼查询串, 写侧请求体归串);
// 尾部源码扫描钉 year/statYear 散写 .trim() 防回潮 (兜底单源 helpers.trimText)。
import { readdirSync, readFileSync, statSync } from 'node:fs'
import { join } from 'node:path'
import { afterEach, describe, expect, it, vi } from 'vitest'

import { loadAttendanceBalances, saveAttendanceBalance } from '@/data/attendance'
import { trimText } from '@/data/helpers'
import { loadLeaveBalanceLogs } from '@/data/leave'

type Call = { url: string; body?: unknown }

/** 假 fetch: 记录 url/body, 全部回 OK 空壳 (读端点壳 {rows:{rows:[],total,page,size}}) */
function fakeFetch(calls: Call[]): ReturnType<typeof vi.fn> {
  const envelope = <T,>(data: T): { ok: boolean, json: () => Promise<{ code: string, message: string, data: T }> } => ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })
  return vi.fn(async (url: string, init?: RequestInit) => {
    calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
    return envelope({ rows: { rows: [], total: 0, page: 1, size: 20 } })
  })
}

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('考勤年份参数 trimText 兜底 (数字年份不炸)', () => {
  it('假期余额: 数字年份照常拼查询串 (报错原点 2026-11-05)', async () => {
    const calls: Call[] = []
    vi.stubGlobal('fetch', fakeFetch(calls))
    await loadAttendanceBalances({ year: 2026 as unknown as string, departmentId: '', employeeIds: [] })
    expect(calls[0]?.url).toContain('leave-balances?year=2026')
  })

  it('假期余额按人多选 (2026-11-07 人员入口统一刀): employeeIds 逗号并值, 空选不发参', async () => {
    const calls: Call[] = []
    vi.stubGlobal('fetch', fakeFetch(calls))
    await loadAttendanceBalances({ year: '2026', departmentId: '', employeeIds: ['11', '22'] })
    expect(calls[0]?.url).toContain('employeeIds=11%2C22')
    await loadAttendanceBalances({ year: '2026', departmentId: '', employeeIds: [] })
    expect(calls[1]?.url).not.toContain('employeeIds')
  })

  it('余额流水: 数字年份照常拼查询串', async () => {
    const calls: Call[] = []
    vi.stubGlobal('fetch', fakeFetch(calls))
    await loadLeaveBalanceLogs({ year: 2026 as unknown as string, employeeId: '', leaveType: '' })
    expect(calls[0]?.url).toContain('leave-balance-logs?year=2026')
  })

  it('假期余额保存: 数字年份归串进请求体且不炸「年份为必填」', async () => {
    const calls: Call[] = []
    vi.stubGlobal('fetch', fakeFetch(calls))
    await saveAttendanceBalance({ id: '', employeeId: 'e1', leaveType: 5, year: 2026 as unknown as string, grantedDays: 5, remark: '' })
    const save = calls.find((c) => c.url.endsWith('/api/attendance/leave-balance/save'))
    expect((save?.body as { year: string }).year).toBe('2026')
  })

  it('trimText: 串去空白 / 数字归串 / 空值出空串', () => {
    expect(trimText(' 2026 ')).toBe('2026')
    expect(trimText(2026)).toBe('2026')
    expect(trimText(null)).toBe('')
    expect(trimText(undefined)).toBe('')
  })

  it('源码扫描钉: year/statYear 不许散写 .trim() (数字输入框一改值就炸), 一律走 helpers.trimText', () => {
    const walk = (dir: string): string[] =>
      readdirSync(dir).flatMap((name) => {
        const p = join(dir, name)
        if (name === 'node_modules') return []
        const st = statSync(p)
        return st.isDirectory() ? walk(p) : /\.(ts|vue)$/.test(name) ? [p] : []
      })
    const offenders = walk(join(__dirname, '../src'))
      .map((p) => ({ p, code: readFileSync(p, 'utf8') }))
      .filter(({ code }) => /\b(?:year|statYear)\.trim\(\)/.test(code))
    expect(offenders).toEqual([])
  })
})
