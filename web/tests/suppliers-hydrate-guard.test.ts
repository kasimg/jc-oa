// OPT-18 (质量对比 §2.3「盲 cast 后端 JSON」): hydrate/写回读的运行时边界守卫单测
// ① isValidSupplierRow 纯函数逐例; ② API 轨假 fetch 验 hydrate 四种形状的降级路径与写回读拒收
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { isValidSupplierRow } from '@/data/suppliers'

/** 最小合法行 (判别只看 id/name, 其余键不拦) */
const goodRow = { id: 'S-9999', name: '守卫测试供应商' }

describe('isValidSupplierRow 关键字段判别', () => {
  it('合法行与非空约束', () => {
    expect(isValidSupplierRow(goodRow)).toBe(true)
    expect(isValidSupplierRow({ ...goodRow, extra: 1 })).toBe(true) // 多余键不拦 (后端加字段不误杀)
    expect(isValidSupplierRow({ id: '', name: 'x' })).toBe(false)
    expect(isValidSupplierRow({ id: 'S-1', name: '' })).toBe(false)
  })
  it('类型错位全拒', () => {
    expect(isValidSupplierRow(null)).toBe(false)
    expect(isValidSupplierRow(undefined)).toBe(false)
    expect(isValidSupplierRow('S-1')).toBe(false)
    expect(isValidSupplierRow(42)).toBe(false)
    expect(isValidSupplierRow(['S-1'])).toBe(false) // 数组也是 object, 但 id/name 缺失
    expect(isValidSupplierRow({ id: 1, name: 'x' })).toBe(false)
    expect(isValidSupplierRow({ id: 'S-1' })).toBe(false)
    expect(isValidSupplierRow({ name: 'x' })).toBe(false)
  })
})

describe('hydrate/写回读运行时边界 (API 轨)', () => {
  const bootstrapBody = (payload: unknown): { ok: boolean, json: () => Promise<{ code: string, message: string, data: unknown }> } => ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data: payload }) })

  function fakeFetch(bootstrapData: unknown, opt?: { saveData?: unknown }): ReturnType<typeof vi.fn> {
    return vi.fn(async (url: string) => {
      // B8b 读端点壳: suppliers 走 GET /api/suppliers (bootstrap 轨退役)
      if (url.endsWith('/api/suppliers')) return bootstrapBody({ rows: bootstrapData, hiddenColumns: {} })
      if (url.endsWith('/api/supplier/save')) {
        const d = opt?.saveData
        if (d === 'boom') return { ok: true, json: async () => ({ code: 'SUP-0002', message: '供应商不存在或已删除', data: null }) }
        return bootstrapBody(d ?? goodRow)
      }
      throw new Error(`未预置的 URL: ${url}`)
    })
  }

  async function importApiTrack(bootstrapData: unknown, opt?: { saveData?: unknown }): Promise<typeof import('@/data/suppliers')> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'sup')
    vi.stubGlobal('fetch', fakeFetch(bootstrapData, opt))
    return import('@/data/suppliers')
  }

  beforeEach(() => {
    vi.spyOn(console, 'warn').mockImplementation(() => undefined)
  })
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
    vi.restoreAllMocks()
  })

  it('行包非数组 → 折错不换水 (L23: 空数组 + 域级错误挂 BOOT_ERRORS)', async () => {
    const mod = await importApiTrack('not-an-array')
    await mod.ensureSuppliersBoot()
    expect(mod.SUPPLIERS).toHaveLength(0)
    const { BOOT_ERRORS } = await import('@/data/helpers')
    expect(BOOT_ERRORS['suppliers']).toContain('不是数组') // 形状契约破裂走 throw → 挂域级错误
  })

  it('行全部缺关键字段 → 折错不换水成空 (L23 起真轨=空数组+域级错误挂 BOOT_ERRORS)', async () => {
    const mod = await importApiTrack([{ foo: 1 }, { id: 3, name: 'x' }])
    await mod.ensureSuppliersBoot()
    expect(mod.SUPPLIERS).toHaveLength(0)
    const { BOOT_ERRORS } = await import('@/data/helpers')
    expect(BOOT_ERRORS['suppliers']).toContain('全部缺少关键字段')
    expect(vi.mocked(console.warn)).toHaveBeenCalledWith(expect.stringContaining('bootstrap 预取失败'), expect.any(Error))
  })

  it('部分行形状不符 → 合格行照常换水 + 丢弃计数 warn', async () => {
    const mod = await importApiTrack([{ foo: 1 }, goodRow])
    await mod.ensureSuppliersBoot()
    expect(mod.SUPPLIERS).toHaveLength(1)
    expect(mod.SUPPLIERS[0]?.id).toBe('S-9999')
    expect(vi.mocked(console.warn)).toHaveBeenCalledWith(expect.stringContaining('1 行关键字段缺失已丢弃'))
  })

  it('后端明确给空数组 → 合法真空态照常清空', async () => {
    const mod = await importApiTrack([])
    await mod.ensureSuppliersBoot()
    expect(mod.SUPPLIERS).toHaveLength(0)
  })

  it('rows=null (整键不发) → 保持现值 (L23 起真轨初始空, 既有「不清空」守卫不变)', async () => {
    const mod = await importApiTrack(null)
    await mod.ensureSuppliersBoot()
    expect(mod.SUPPLIERS).toHaveLength(0)
  })

  it('写回读行缺关键字段 → 拒收上抛且不重注', async () => {
    const mod = await importApiTrack([goodRow], { saveData: { id: 'S-9999' } }) // 缺 name
    await mod.ensureSuppliersBoot()
    const draft = {
      scalars: { name: '守卫测试供应商' },
      contacts: [] as never[],
      accounts: [] as never[],
    }
    await expect(mod.saveSupplier('S-9999', draft)).rejects.toThrow('返回的行缺少关键字段')
    // 行未被坏数据覆盖
    expect(mod.SUPPLIERS[0]?.name).toBe('守卫测试供应商')
    expect(mod.SUPPLIERS[0]?.taxRate).toBeUndefined()
  })
})
