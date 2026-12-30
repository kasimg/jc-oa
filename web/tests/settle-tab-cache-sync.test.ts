// 写后刷新覆盖所有已加载签缓存 (2026-12-23): union 按 mine→pending→biz→all 首见取值,
// 写动作只刷当前签时, 别的签里的旧行 (如驳回前的「待商务审批」) 会在 union 盖住新状态。
// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(async () => ({ code: 'OK', message: 'ok', data: { rows: [] } })),
  post: vi.fn(),
}))
import { get } from '@/api/http'
import { MY_SETTLE_TAB_ROWS, ensureMySettlesBoot, refreshLoadedMySettles, resetMySettlesBoot, syncAppliesAfterWrite } from '@/data/settleStore'
import type { SettleApply } from '@/data/settles'

const getMock = vi.mocked(get)

function applyRow(state: string): SettleApply {
  return {
    id: 'SA-CACHE-001', at: '2026-12-01 10:00', pm: '白慧娟', sup: 'S001', supplierName: '成都云标数据服务有限公司',
    proj: 'PRJ-D101', month: '2026-12', payMonth: '2026-12', payer: '镇江嘉创', way: '月末全付',
    state, ver: 1, note: '', steps: [], lines: [],
  } as SettleApply
}

describe('写后刷新所有已加载签缓存', () => {
  beforeEach(() => {
    resetMySettlesBoot()
    for (const k of ['mine', 'pending', 'biz', 'all'] as const) MY_SETTLE_TAB_ROWS[k].splice(0)
  })

  it('驳回后已加载的 mine/pending 两签都换新, pending 不再留「待商务审批」旧行', async () => {
    let state = '待商务审批'
    getMock.mockImplementation(async (url: unknown) => {
      const u = String(url)
      if (u.includes('/mySettleApplies')) {
        const tab = new URLSearchParams(u.split('?')[1] ?? '').get('tab')
        const rows = tab === 'pending' && state === '待商务审批' ? [applyRow(state)] : tab === 'mine' ? [applyRow(state)] : []
        return {
          code: 'OK', message: 'ok',
          data: { rows, mine: ['SA-CACHE-001'], pending: state === '待商务审批' ? ['SA-CACHE-001'] : [], biz: [], allVisible: true },
        }
      }
      if (u === '/settleApplies') return { code: 'OK', message: 'ok', data: { rows: [applyRow(state)], hiddenColumns: {} } }
      return { code: 'OK', message: 'ok', data: { rows: [] } }
    })
    await ensureMySettlesBoot('mine')
    await ensureMySettlesBoot('pending')
    expect(MY_SETTLE_TAB_ROWS.mine[0]?.state).toBe('待商务审批')
    expect(MY_SETTLE_TAB_ROWS.pending[0]?.state).toBe('待商务审批')

    state = '已回退'
    await syncAppliesAfterWrite(applyRow('已回退'))

    expect(MY_SETTLE_TAB_ROWS.mine[0]?.state).toBe('已回退')
    expect(MY_SETTLE_TAB_ROWS.pending.some((a) => a.state === '待商务审批')).toBe(false)
    expect(getMock.mock.calls.map((c) => String(c[0]))).toEqual(expect.arrayContaining([
      '/mySettleApplies?tab=mine', '/mySettleApplies?tab=pending',
    ]))
  })

  it('露面重拉刷新所有已加载签: 外部审批后 pending 旧行不残留', async () => {
    let state = '待财务审批'
    getMock.mockImplementation(async (url: unknown) => {
      const u = String(url)
      if (u.includes('/mySettleApplies')) {
        const tab = new URLSearchParams(u.split('?')[1] ?? '').get('tab')
        const rows = tab === 'pending' && state === '待财务审批' ? [applyRow(state)] : tab === 'mine' ? [applyRow(state)] : []
        return { code: 'OK', message: 'ok', data: { rows, mine: ['SA-CACHE-001'], pending: state === '待财务审批' ? ['SA-CACHE-001'] : [], biz: [], allVisible: true } }
      }
      if (u === '/settleApplies') return { code: 'OK', message: 'ok', data: { rows: [applyRow(state)], hiddenColumns: {} } }
      return { code: 'OK', message: 'ok', data: { rows: [] } }
    })
    await ensureMySettlesBoot('mine')
    await ensureMySettlesBoot('pending')
    state = '已结算'
    await refreshLoadedMySettles()
    expect(MY_SETTLE_TAB_ROWS.mine[0]?.state).toBe('已结算')
    expect(MY_SETTLE_TAB_ROWS.pending.some((a) => a.state === '待财务审批')).toBe(false)
  })
})
