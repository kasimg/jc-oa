// 补卡时限/仅限当月配置数据层 (2026-12-15 补卡时限刀):
// ① mock 轨: 保存只改内存不发网络 ② API 轨: /config 两键回灌 + 缺键/脏值保守回落 7/true
// + 保存端点请求体形状/返回回灌/业务码上抛 (照 checkin-suspicious-notify.test.ts 双轨形状)
import { afterEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { SYSTEM_API_ON } from '@/data/system'
import { PATCH_CARD_LIMIT, savePatchCardCurrentMonth, savePatchCardDays } from '@/data/systemCheckin'

describe('补卡时限配置 mock 轨', () => {
  it('保存只改内存台账, 0 是有效值 (仅当天)', async () => {
    expect(SYSTEM_API_ON).toBe(false)
    await savePatchCardDays(10)
    expect(PATCH_CARD_LIMIT.days).toBe(10)
    await savePatchCardDays(0)
    expect(PATCH_CARD_LIMIT.days).toBe(0)
    await savePatchCardCurrentMonth(false)
    expect(PATCH_CARD_LIMIT.currentMonthOnly).toBe(false)
    await savePatchCardDays(7)
    await savePatchCardCurrentMonth(true)
  })
})

describe('补卡时限配置 API 轨', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  interface Call { url: string; body?: unknown }

  /** 假后端: /config 回两键 (值可控) + 两保存端点回显; 其余读端点给空壳防预取炸 */
  function fakeFetch(daysRaw: unknown, monthRaw: unknown, calls: Call[]): ReturnType<typeof vi.fn> {
    const envelope = (data: unknown): { ok: boolean, json: () => Promise<{ code: string, message: string, data: unknown }> } =>
      ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })
    const shell = (rows: unknown): { ok: boolean, json: () => Promise<{ code: string, message: string, data: unknown }> } =>
      envelope({ rows, hiddenColumns: {} })
    return vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
      if (url.endsWith('/api/config')) {
        return shell({ 'attendance.patch_card_days': daysRaw, 'attendance.patch_card_current_month_only': monthRaw })
      }
      if (url.endsWith('/api/system/patchCardDaysSave')) {
        const body = JSON.parse(String(init?.body)) as { days: number }
        if (body.days < 0) {
          return { ok: true, json: async () => ({ code: 'SYS-0064', message: '补卡时限天数只能是 0 或正整数（0 = 仅当天）', data: null }) }
        }
        return envelope(body.days)
      }
      if (url.endsWith('/api/system/patchCardCurrentMonthSave')) {
        const body = JSON.parse(String(init?.body)) as { required: boolean }
        return envelope(body.required)
      }
      if (url.endsWith('/api/dictTypes') || url.endsWith('/api/channels')) return shell([])
      if (url.endsWith('/api/DICT')) return shell({})
      throw new Error(`未预置的 URL: ${url}`)
    })
  }

  async function importTrack(daysRaw: unknown, monthRaw: unknown, calls: Call[]): Promise<typeof import('@/data/systemCheckin')> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'system')
    vi.stubGlobal('fetch', fakeFetch(daysRaw, monthRaw, calls))
    return await import('@/data/systemCheckin')
  }

  it('loadCheckinParams 回灌两键; 缺键/脏值保守回落 7/true', async () => {
    const calls: Call[] = []
    const mod = await importTrack('10', 'false', calls)
    await mod.loadCheckinParams()
    expect(mod.PATCH_CARD_LIMIT.days).toBe(10)
    expect(mod.PATCH_CARD_LIMIT.currentMonthOnly).toBe(false)

    const dirty = await importTrack('abc', 'x', calls)
    await dirty.loadCheckinParams()
    expect(dirty.PATCH_CARD_LIMIT.days).toBe(7)
    expect(dirty.PATCH_CARD_LIMIT.currentMonthOnly).toBe(true)

    const missing = await importTrack(undefined, undefined, calls)
    await missing.loadCheckinParams()
    expect(missing.PATCH_CARD_LIMIT.days).toBe(7)
    expect(missing.PATCH_CARD_LIMIT.currentMonthOnly).toBe(true)

    const zero = await importTrack('0', 'false', calls)
    await zero.loadCheckinParams()
    expect(zero.PATCH_CARD_LIMIT.days).toBe(0)
  })

  it('保存端点: 请求体形状 + 返回回灌 (false/0 合法成功值) + 业务码上抛', async () => {
    const calls: Call[] = []
    const mod = await importTrack('7', 'true', calls)
    await mod.savePatchCardDays(10)
    expect(calls.at(-1)).toEqual({ url: '/api/system/patchCardDaysSave', body: { days: 10 } })
    expect(mod.PATCH_CARD_LIMIT.days).toBe(10)
    await mod.savePatchCardCurrentMonth(false)
    expect(calls.at(-1)).toEqual({ url: '/api/system/patchCardCurrentMonthSave', body: { required: false } })
    expect(mod.PATCH_CARD_LIMIT.currentMonthOnly).toBe(false)
    await expect(mod.savePatchCardDays(-1)).rejects.toThrow('0 或正整数')
  })
})