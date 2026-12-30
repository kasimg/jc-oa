// 业务参数 (2026-11-07 web api 分层刀: 状态与 IO 自 biz/app-params 迁 data/appParams, biz 只留纯规则) ——
// 钉两件事: ① 解析口径 (只认 param.* 且去前缀, 非数/非正数不覆盖兜底) ② 单飞预取 (失败回落兜底 + 挂
// BOOT_ERRORS 不抛、清槽可重试; 重试成功后端覆写优先、警示清除)。fetch 桩在传输层, 零网络。
import { afterEach, describe, expect, it, vi } from 'vitest'
import { parseAppParams } from '@/biz/app-params'
import { appParam, registerFallback, syncAppParams } from '@/data/appParams'
import { BOOT_ERRORS } from '@/data/helpers'

describe('parseAppParams (biz 纯规则)', () => {
  it('只认 param.* 前缀并去前缀; 非数/非正数忽略 —— 脏值不覆盖兜底', () => {
    expect(parseAppParams({
      'param.report.maxReceivers': '80',
      'param.task.maxAssignees': 0,
      'param.approval.chainMaxSize': 'abc',
      'settle.expected_day': 15,
    })).toEqual({ 'report.maxReceivers': 80 })
    expect(parseAppParams(null)).toEqual({})
  })
})

describe('syncAppParams (data 层单飞预取)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('预取失败回落注册兜底且挂 BOOT_ERRORS 不抛; 重试成功后覆写优先、警示清除', async () => {
    registerFallback('report.maxReceivers', 50)
    vi.stubGlobal('fetch', vi.fn(async () => {
      throw new TypeError('offline')
    }))
    await expect(syncAppParams()).resolves.toBeUndefined()
    expect(appParam('report.maxReceivers')).toBe(50)
    expect(BOOT_ERRORS.appParams).toContain('连不上服务器')

    vi.stubGlobal('fetch', vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => ({ code: 'OK', message: 'ok', data: { rows: { 'param.report.maxReceivers': '80' } } }),
    })))
    await syncAppParams()
    expect(appParam('report.maxReceivers')).toBe(80)
    expect(BOOT_ERRORS.appParams).toBeUndefined()
  })
})
