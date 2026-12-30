// @vitest-environment jsdom
// 旧员工自助/工作汇报路由重定向 (2026-11-15 员工中心优化 刀1: 切片1 三自助页, 切片2 工作汇报页;
// 2026-12-24 工作汇报升个人中心一级菜单, /reports 恢复独立页, 旧 /mine?tab=workreport 折回 /reports):
// 独立页面退役后旧地址折成 /mine 的对应签或 /reports。站内信 jump_url (V190) 与员工书签长期可用 ——
// 落点钉在真路由表上, 不靠人工点一遍。落点口径: 我的考勤 → 考勤签; 我的工资条 → 工资条签; 我的单据
// (= 我发起的) → 审批签 mine 二级签; 工作汇报 → /reports?sub= (缺省我的汇报)。
// router.resolve 不跟 redirect, 故真跑一次导航看 currentRoute。
import { beforeAll, describe, expect, it, vi } from 'vitest'

// 真 API 轨常量要在 import router 前定; mock 轨无会话也放行 (守卫腿), 本测不发请求
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import { router } from '@/router'

async function navigateTo(path: string): Promise<string> {
  await router.push(path)
  await router.isReady()
  return router.currentRoute.value.fullPath
}

beforeAll(() => {
  localStorage.setItem('oa-copy.session', JSON.stringify({ user: 'e1', name: '员工甲', role: '员工', menus: ['workreport'] }))
})

describe('旧员工自助路由 → 员工中心', () => {
  it('/my-attendance → /mine?tab=attendance', async () => {
    expect(await navigateTo('/my-attendance')).toBe('/mine?tab=attendance')
  })

  it('/my-payslip → /mine?tab=payslip', async () => {
    expect(await navigateTo('/my-payslip')).toBe('/mine?tab=payslip')
  })

  it('/my-requests (原「我的单据」= 我发起的) → /mine?tab=approval&sub=mine', async () => {
    expect(await navigateTo('/my-requests')).toBe('/mine?tab=approval&sub=mine')
  })

  it('/reports 为工作汇报独立页 (不再折员工中心签)', async () => {
    expect(await navigateTo('/reports')).toBe('/reports')
  })

  it('/mine?tab=workreport (员工中心旧工作汇报签) → /reports; 带 sub 保留', async () => {
    expect(await navigateTo('/mine?tab=workreport')).toBe('/reports')
    expect(await navigateTo('/mine?tab=workreport&sub=received')).toBe('/reports?sub=received')
  })
})

// 工作台全退役 (2026-11-15 切片3): 首页 / 与旧别名 /dashboard 都折到员工中心。
// / 是 MainLayout 的父路由 path, 承载全部 children —— 重定向挂在空路径子路由上, 父路由不动。
describe('工作台退役: 首页与旧别名 → 员工中心', () => {
  it('/ → /mine (父路由仍承载 children, 空路径子路由负责折向)', async () => {
    expect(await navigateTo('/')).toBe('/mine')
  })

  it('/dashboard (原工作台别名) → /mine', async () => {
    expect(await navigateTo('/dashboard')).toBe('/mine')
  })
})
