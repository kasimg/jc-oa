// 员工工龄/司龄数据层 (2026-12-23 员工工龄司龄刀):
// ① full-detail 的 ages 映射 (缺省保守空) ② saveEmployee 覆写键: undefined 不透传,
// 空串恢复自动、非空手改值原样进请求体。
import { afterEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'personnel'))
import { saveEmployee, type PersonnelEmployeeForm } from '@/data/personnel'
import { fetchEmployeeFullDetail } from '@/data/personnelDetail'

interface Call { url: string; body?: Record<string, unknown> }

function fakeFetch(calls: Call[]): ReturnType<typeof vi.fn> {
  const envelope = (data: unknown): {
    ok: boolean, status: number, json: () => Promise<{ code: string, message: string, data: unknown }>
  } => ({
    ok: true,
    status: 200,
    json: async () => ({ code: 'OK', message: 'ok', data }),
  })
  return vi.fn(async (url: string, init?: RequestInit) => {
    calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) as Record<string, unknown> : undefined })
    if (url.includes('/personnel/employee/full-detail')) {
      return envelope({
        rows: {
          employee: { id: '7', empName: '张三', sex: 1, workStatus: 2 },
          ages: {
            workAge: '3年6个月', serviceAge: '8年',
            workAgeAuto: '1年', serviceAgeAuto: '2年',
            workAgeManual: true, serviceAgeManual: true,
          },
        },
      })
    }
    if (url.endsWith('/personnel/employee/save')) {
      return envelope({ id: '7' })
    }
    throw new Error(`未预置的 URL: ${url}`)
  })
}

const FORM: PersonnelEmployeeForm = {
  id: '7',
  empNo: '',
  empName: '张三',
  sex: 1,
  mobile: '',
  email: '',
  departmentId: '',
  positionId: '',
  hireDate: '',
  probationMonths: null,
  remark: '',
  account: '',
  seatNo: '',
  workType: null,
}

afterEach(() => {
  vi.unstubAllGlobals()
  vi.resetModules()
})

describe('员工工龄/司龄数据层', () => {
  it('full-detail ages 映射完整; 缺 ages 时保守空', async () => {
    const calls: Call[] = []
    vi.stubGlobal('fetch', fakeFetch(calls))
    const detail = await fetchEmployeeFullDetail('7')
    expect(detail.ages).toEqual({
      workAge: '3年6个月', serviceAge: '8年',
      workAgeAuto: '1年', serviceAgeAuto: '2年',
      workAgeManual: true, serviceAgeManual: true,
    })

    vi.stubGlobal('fetch', vi.fn(async () => ({
      ok: true, status: 200, json: async () => ({
        code: 'OK', message: 'ok',
        data: { rows: { employee: { id: '7', empName: '张三', sex: 1 } } },
      }),
    })))
    const empty = await fetchEmployeeFullDetail('7')
    expect(empty.ages).toEqual({
      workAge: '', serviceAge: '', workAgeAuto: '', serviceAgeAuto: '',
      workAgeManual: false, serviceAgeManual: false,
    })
  })

  it('saveEmployee: 覆写键按 undefined/空串/非空传; 缺省键不进请求体', async () => {
    const calls: Call[] = []
    vi.stubGlobal('fetch', fakeFetch(calls))
    await saveEmployee({ ...FORM }, { workAge: '3年6个月', serviceAge: '' })
    expect(calls.at(-1)?.body).toMatchObject({ workAge: '3年6个月', serviceAge: '' })

    await saveEmployee({ ...FORM })
    const body = calls.at(-1)?.body ?? {}
    expect('workAge' in body).toBe(false)
    expect('serviceAge' in body).toBe(false)
  })
})