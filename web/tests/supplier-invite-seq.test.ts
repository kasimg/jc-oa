// OPT-20 (质量对比 §2.3「邀约 seq 正则重发撞号」条): 邀约发号避让单测
// 种子混存 S-00xx / S001 两种历史 id 格式, 登录账号经 accountOf 派生是共享空间 ——
// 钉: 新号不与任何既有 id 重合、派生账号不与任何档的账号重合(重发回填读同一派生, 双向一致)
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { SUPPLIERS, createInvitedSupplier, accountOf, type Supplier } from '@/data/suppliers'

/** 深拷贝快照 → 用例后整体还原 (mock 轨直接 push 共享数组, 用例间互不污染) */
function snap(rows: Supplier[]): Supplier[] {
  return JSON.parse(JSON.stringify(rows)) as Supplier[]
}
/** 以既有种子档为模板造一档 (只关心 id/账号派生, 其余键照抄) */
function seedLike(id: string, name: string): Supplier {
  return { ...(JSON.parse(JSON.stringify(SUPPLIERS[0]!)) as Supplier), id, name }
}

describe('邀约发号避让', () => {
  let keep: Supplier[]

  beforeEach(() => {
    keep = snap(SUPPLIERS)
  })
  afterEach(() => {
    SUPPLIERS.splice(0, SUPPLIERS.length, ...keep)
  })

  it('种子现状: 首个邀约号落在全部种子档之外, 且 accountOf 派生与 user 同一口径', () => {
    const { supplier, user } = createInvitedSupplier('避让测试供应商甲')
    expect(supplier.id).toBe('S-0031')
    expect(user).toBe('s0031')
    expect(accountOf(supplier.id)).toBe(user)
    expect(SUPPLIERS.some((s) => s.id === supplier.id)).toBe(true)
  })

  it('连发两号不重复且递增', () => {
    const a = createInvitedSupplier('避让测试供应商乙')
    const b = createInvitedSupplier('避让测试供应商丙')
    expect(b.supplier.id).not.toBe(a.supplier.id)
    const num = (id: string): number => Number(/S-00(\d+)/.exec(id)![1])
    expect(num(b.supplier.id)).toBe(num(a.supplier.id) + 1)
  })

  it('无横线历史档进编号认知: 已占 S0100 时新号越过 100', () => {
    SUPPLIERS.push(seedLike('S0100', '无横线大号档'))
    const { supplier, user } = createInvitedSupplier('避让测试供应商丁')
    expect(Number(/S-00(\d+)/.exec(supplier.id)![1])).toBeGreaterThan(100)
    expect(accountOf(supplier.id)).toBe(user)
  })

  it('账号避让: 无横线档 S0031 (派生账号 s0031) 占住下一号时, 新号跳到 32', () => {
    SUPPLIERS.push(seedLike('S0031', '无横线撞号档'))
    const { supplier, user } = createInvitedSupplier('避让测试供应商戊')
    expect(supplier.id).toBe('S-0032')
    expect(user).toBe('s0032')
  })

  it('id 与账号双向避让: 既有 S-0031 档存在时新号不得重复', () => {
    SUPPLIERS.push(seedLike('S-0031', '已占号档'))
    const { supplier, user } = createInvitedSupplier('避让测试供应商己')
    expect(supplier.id).not.toBe('S-0031')
    expect(user).toBe('s0032')
  })
})
