// API 域开关语义单测 (C7 收尾: 逐域开关退役 → 全局缺省实 API)
// VITE_API_DOMAINS 三种语义: 未设置(缺省)=全部域实 API / 'mock'=显式全 mock / 清单=只开清单内域。
// 开关常量在模块求值时读取 env, 换语义断言要 stubEnv + resetModules + 动态 import 重新求值。
import { afterEach, describe, expect, it, vi } from 'vitest'

async function load(): Promise<(typeof import('@/utils/apiDomains'))['domainOn']> {
  vi.resetModules()
  return (await import('@/utils/apiDomains')).domainOn
}

describe('apiDomains 域开关语义', () => {
  afterEach(() => {
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  it('缺省 (未设置 VITE_API_DOMAINS) = 全部域实 API', async () => {
    vi.stubEnv('VITE_API_DOMAINS', undefined)
    const on = await load()
    expect(on('customers')).toBe(true)
    expect(on('settle')).toBe(true)
    expect(on('portal')).toBe(true)
  })

  it("'mock' 特殊值 = 显式全 mock (回归测试降轨用)", async () => {
    vi.stubEnv('VITE_API_DOMAINS', 'mock')
    const on = await load()
    expect(on('customers')).toBe(false)
    expect(on('settle')).toBe(false)
    expect(on('portal')).toBe(false)
  })

  it('清单 = 只开清单内域 (并行期语义), 容忍空格与空项', async () => {
    vi.stubEnv('VITE_API_DOMAINS', ' settle , proj,,')
    const on = await load()
    expect(on('settle')).toBe(true)
    expect(on('proj')).toBe(true)
    expect(on('reim')).toBe(false)
    expect(on('anything')).toBe(false)
  })
})
