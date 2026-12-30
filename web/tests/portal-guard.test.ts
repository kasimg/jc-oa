// @vitest-environment jsdom
// 门户路由守卫 pending 口径 (甲2, 2026-10-19): 守卫与侧边栏菜单口径合一——不再单独硬钉
// pendingSupplierPath, 直接走 portalPathOff→portalAreaOff 单源: 待供应商完善只放行
// 首页/消息/资料, 项目/结算(含 /portal/projects/:id 详情动态段)送回资料页;
// 非 pending 不拦, 档案缺失中性放行。口径纯函数钉在 portal-shell.test.ts, 这里钉守卫本体。
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { SUPPLIERS } from '@/data/suppliers'
import type { Supplier } from '@/data/suppliers'
import { router } from '../portal/src/router'
import { saveSession } from '../portal/src/session'

// 数据层模块级 bootstrap 预取在测试环境不发请求 (照 portal-must-change 先例)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

vi.mock('../portal/src/data', () => ({
  PORTAL_API_ON: true,
  sessionAlive: vi.fn(async () => true),
}))

function sup(d: Partial<Supplier>): Supplier {
  return {
    id: 'S-T', name: '测试供应商', status: '启用', type: '企业',
    creditExp: '', licenseExp: '', idExp: '', ...d,
  } as Supplier
}

const PENDING_SID = 'S-GUARD-P'
const OK_SID = 'S-GUARD-OK'

beforeEach(() => {
  localStorage.clear()
  if (!SUPPLIERS.some((s) => s.id === PENDING_SID)) {
    SUPPLIERS.push(sup({ id: PENDING_SID, status: '待供应商完善' }))
    SUPPLIERS.push(sup({ id: OK_SID, status: '启用' }))
  }
})

async function go(path: string): Promise<string> {
  await router.push(path)
  await router.isReady()
  return router.currentRoute.value.path
}

describe('甲2 门户守卫: pending 与菜单口径合一 (portalPathOff 单源)', () => {
  it('pending: 首页/消息/资料放行', async () => {
    saveSession({ user: 's0030', name: '某供应商', sid: PENDING_SID })
    expect(await go('/portal')).toBe('/portal')
    expect(await go('/portal/messages')).toBe('/portal/messages')
    expect(await go('/portal/profile')).toBe('/portal/profile')
  })

  it('pending: 项目/结算(含详情动态段)送回资料页', async () => {
    saveSession({ user: 's0030', name: '某供应商', sid: PENDING_SID })
    expect(await go('/portal/projects')).toBe('/portal/profile')
    expect(await go('/portal/projects/P1')).toBe('/portal/profile')
    expect(await go('/portal/settle')).toBe('/portal/profile')
  })

  it('非 pending: 项目/结算不拦', async () => {
    saveSession({ user: 's0031', name: '另一家', sid: OK_SID })
    expect(await go('/portal/projects')).toBe('/portal/projects')
    expect(await go('/portal/projects/P1')).toBe('/portal/projects/P1')
    expect(await go('/portal/settle')).toBe('/portal/settle')
  })

  it('档案缺失 (sid 对不上): 中性放行, 不按未完善误伤', async () => {
    saveSession({ user: 's0040', name: '无档', sid: 'S-NOPE' })
    expect(await go('/portal/projects')).toBe('/portal/projects')
    expect(await go('/portal/settle')).toBe('/portal/settle')
  })
})
