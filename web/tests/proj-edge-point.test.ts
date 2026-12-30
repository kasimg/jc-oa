// 按钮权限刀4 (D4): project 详情推进钮按边显隐 —— PROJ_EDGE_POINT 与后端
// ProjectWriteService.gateEdge 的 to∈{1..5} 映射同构 (D1 提交 0eb4e8a1, 状态矩阵逐格对号);
// canAdvanceEdge = 「该态有边可推」且「持有那条边的点」, holds 注入判定, biz 不摸会话。
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { canAdvanceEdge, PROJ_EDGE_POINT } from '@/biz/proj'
import type { ProjState } from '@/data/projects'
import { useAuthStore } from '@/stores/auth'

describe('PROJ_EDGE_POINT 状态×点矩阵 (与 gateEdge to∈{1..5} 同构)', () => {
  it('链上五态各对一条边点, 终态无键', () => {
    expect(PROJ_EDGE_POINT['试标中']).toBe('status.exec')
    expect(PROJ_EDGE_POINT['执行中']).toBe('status.accept')
    expect(PROJ_EDGE_POINT['已验收']).toBe('status.recon')
    expect(PROJ_EDGE_POINT['已对账']).toBe('status.invoice')
    expect(PROJ_EDGE_POINT['已开票']).toBe('status.paid')
    expect(PROJ_EDGE_POINT['已收款']).toBeUndefined()
    expect(PROJ_EDGE_POINT['已终止']).toBeUndefined()
  })
})

describe('canAdvanceEdge 按边显隐 (D1 集成同构场景: pm 只持 accept 一点, seed roleId=3)', () => {
  it('持 accept: 状态=试标中不显推进钮 (那条边要 exec), 状态=执行中显', () => {
    const holdsAccept = (pt: string): boolean => pt === 'status.accept'
    expect(canAdvanceEdge('试标中', holdsAccept)).toBe(false)
    expect(canAdvanceEdge('执行中', holdsAccept)).toBe(true)
    // 终态无边, 持什么点都不显 (后端终态 PRJ-0002 同构)
    expect(canAdvanceEdge('已收款', holdsAccept)).toBe(false)
  })

  it('auth store 真轨形态: 单点按边判, 全点恒通 (admin 全量 can 同构)', () => {
    // node 环境无 localStorage, 会话存根照 projects-wiring 先例 (store 建构要读会话)
    vi.stubGlobal('localStorage', {
      getItem: () => null,
      setItem: () => undefined,
      removeItem: () => undefined,
    })
    setActivePinia(createPinia())
    const auth = useAuthStore()
    auth.adopt({ user: 'pm', name: '某', role: '', can: ['status.accept'] })
    expect(canAdvanceEdge('试标中', auth.hasPoint)).toBe(false)
    expect(canAdvanceEdge('执行中', auth.hasPoint)).toBe(true)
    auth.adopt({
      user: 'admin', name: '管理员', role: '',
      can: ['status.exec', 'status.accept', 'status.recon', 'status.invoice', 'status.paid'],
    })
    for (const s of ['试标中', '执行中', '已验收', '已对账', '已开票'] as ProjState[]) {
      expect(canAdvanceEdge(s, auth.hasPoint)).toBe(true)
    }
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })
})
