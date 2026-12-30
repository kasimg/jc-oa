// @vitest-environment jsdom
// U02 (甲方口头①) 前端两枚口径的单测: ① 侧栏气泡的计数 = **有待商务确认变更单的档案家数** (数家不数单);
// ② 气泡的可见性判据 hasPoint —— 会话带 can 才收窄, 拿不到 can (mock 轨/老会话//me 回灌失败) 一律放行。
// 契约 docs/api-contracts/suppliers.md §5-B「变更单定向通知」与「(U02 前端) 侧栏数字气泡」。
import { afterAll, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API, mock 轨须显式 stub 'mock' (src/utils/apiDomains.ts)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import { SUPPLIERS, pendingChangeSupplierCount } from '@/data/suppliers'
import { useAuthStore } from '@/stores/auth'

describe('侧栏「供应商管理」数字气泡计数 (U02)', () => {
  // 动真实单源的前两档: 先把它们的 changeReqs 清空当作基线, 各例只往这两格填态
  const rows = [SUPPLIERS[0], SUPPLIERS[1]]
  const saved = rows.map((s) => s.changeReqs)
  let before = 0

  beforeEach(() => {
    rows.forEach((s) => { s.changeReqs = [] })
    before = pendingChangeSupplierCount()
  })

  afterAll(() => {
    rows.forEach((s, i) => { s.changeReqs = saved[i] })
  })

  function reqs(states: string[]): void {
    rows[0].changeReqs = states.map((state, i) => ({
      id: `SRtest0${i}`, at: '2026-09-29 10:00:00', by: '测试', state, fields: [],
    }))
  }

  it('一家挂两张待确认单只算 1 (数家不数单)', () => {
    reqs(['待商务确认', '待商务确认'])
    expect(pendingChangeSupplierCount()).toBe(before + 1)
  })

  it('已生效/已驳回的单不计数', () => {
    reqs(['已生效', '已驳回'])
    expect(pendingChangeSupplierCount()).toBe(before)
  })

  it('没有 changeReqs 的档案 (新邀约空壳) 不计数也不炸', () => {
    reqs([])
    rows[1].changeReqs = []
    expect(pendingChangeSupplierCount()).toBe(before)
  })

  it('两家各一张单 = 2', () => {
    reqs(['待商务确认'])
    rows[1].changeReqs = [{
      id: 'SRtest10', at: '2026-09-29 10:00:00', by: '测试', state: '待商务确认', fields: [],
    }]
    expect(pendingChangeSupplierCount()).toBe(before + 2)
  })
})

describe('hasPoint 放行口径 (mock 轨恒放行)', () => {
  beforeEach(() => setActivePinia(createPinia()))

  it('会话没有 can (mock 轨/老会话) → 放行', () => {
    const auth = useAuthStore()
    auth.adopt({ user: 'admin', name: '管理员', role: '管理员' })
    expect(auth.hasPoint('supplier.edit')).toBe(true)
  })

  it('can 里有该点 → 放行', () => {
    const auth = useAuthStore()
    auth.adopt({ user: 'bizdir', name: '李强', role: '商务总监', can: ['supplier.edit', 'settle.apply'] })
    expect(auth.hasPoint('supplier.edit')).toBe(true)
  })

  it('can 里没该点 → 不放行 (窄权账号看不到这个数字)', () => {
    const auth = useAuthStore()
    auth.adopt({ user: 'zhoumin', name: '周敏', role: '财务', can: ['reim.pay'] })
    expect(auth.hasPoint('supplier.edit')).toBe(false)
  })
})
