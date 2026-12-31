// 打卡定位方式配置数据层 (2026-12-24 定位方式切换刀):
// ① mock 轨: 保存只改内存不发网络 ② API 轨: /config 回灌 + 缺键/脏值回落 amap
// + 保存端点请求体形状/返回回灌/业务码上抛
import { afterEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { SYSTEM_API_ON } from '@/data/system'
import { CHECKIN_LOCATION_PROVIDER, saveCheckinLocationProvider } from '@/data/systemCheckin'

describe('打卡定位方式配置 mock 轨', () => {
  it('保存只改内存台账, 不发网络', async () => {
    expect(SYSTEM_API_ON).toBe(false)
    await saveCheckinLocationProvider('system')
    expect(CHECKIN_LOCATION_PROVIDER.provider).toBe('system')
    await saveCheckinLocationProvider('amap')
    expect(CHECKIN_LOCATION_PROVIDER.provider).toBe('amap')
  })
})

describe('打卡定位方式配置 API 轨', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  interface Call { url: string; body?: unknown }

  function fakeFetch(raw: unknown, calls: Call[], failSave = false): ReturnType<typeof vi.fn> {
    const envelope = (data: unknown): { ok: boolean, json: () => Promise<{ code: string, message: string, data: unknown }> } =>
      ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })
    const shell = (rows: unknown): { ok: boolean, json: () => Promise<{ code: string, message: string, data: unknown }> } =>
      envelope({ rows, hiddenColumns: {} })
    return vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
      if (url.endsWith('/api/config')) {
        return shell({ 'checkin.location_provider': raw })
      }
      if (url.endsWith('/api/system/checkinLocationProviderSave')) {
        if (failSave) {
          return { ok: true, json: async () => ({ code: 'SYS-0067', message: '打卡定位方式只能是高德定位或手机定位', data: null }) }
        }
        const body = JSON.parse(String(init?.body)) as { provider: string }
        return envelope(body.provider)
      }
      if (url.endsWith('/api/dictTypes') || url.endsWith('/api/channels')) return shell([])
      if (url.endsWith('/api/DICT')) return shell({})
      throw new Error(`未预置的 URL: ${url}`)
    })
  }

  async function importTrack(raw: unknown, calls: Call[], failSave = false): Promise<typeof import('@/data/systemCheckin')> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'system')
    vi.stubGlobal('fetch', fakeFetch(raw, calls, failSave))
    return await import('@/data/systemCheckin')
  }

  it('loadCheckinParams 回灌定位方式; 缺键/脏值回落 amap', async () => {
    const calls: Call[] = []
    const mod = await importTrack('system', calls)
    await mod.loadCheckinParams()
    expect(mod.CHECKIN_LOCATION_PROVIDER.provider).toBe('system')

    const dirty = await importTrack('x', calls)
    await dirty.loadCheckinParams()
    expect(dirty.CHECKIN_LOCATION_PROVIDER.provider).toBe('amap')

    const missing = await importTrack(undefined, calls)
    await missing.loadCheckinParams()
    expect(missing.CHECKIN_LOCATION_PROVIDER.provider).toBe('amap')
  })

  it('保存端点: 请求体形状 + 返回回灌 + 业务码上抛', async () => {
    const calls: Call[] = []
    const mod = await importTrack('amap', calls)
    await mod.saveCheckinLocationProvider('system')
    expect(calls.at(-1)).toEqual({ url: '/api/system/checkinLocationProviderSave', body: { provider: 'system' } })
    expect(mod.CHECKIN_LOCATION_PROVIDER.provider).toBe('system')

    const failCalls: Call[] = []
    const failing = await importTrack('amap', failCalls, true)
    await expect(failing.saveCheckinLocationProvider('system')).rejects.toThrow('高德定位或手机定位')
  })
})