/**
 * 走查计划的机器断言 —— 地图一漂, 这条先红 (与 tests/map.test.ts 同一思路:
 * 计划来自代码而非手写清单, 所以新页面自动进走查、删页自动出走查)。
 */
import { describe, expect, it } from 'vitest'
import { build } from '../tools/gen-map.mjs'
import { buildPlan } from './walk.mjs'

const { rows } = build()
const plan = buildPlan(rows)

describe('walk plan（由 OPT-03 地图推导）', () => {
  it('占位页与详情路由都不进普通页清单', () => {
    expect(plan.pages.some((p) => p.path === '/rd')).toBe(false)
    expect(plan.pages.some((p) => p.path.includes(':'))).toBe(false)
  })

  it('实页全覆盖: 地图里非占位非详情的行有几条, 计划就有几条 (门户行除外, portal 独立 app 另起走查)', () => {
    expect(plan.pages.length).toBe(
      rows.filter((r) => !r.placeholder && !r.detail && r.group !== '供应商门户').length,
    )
    expect(plan.pages.length).toBeGreaterThan(20)
  })

  it('菜单首项个人中心在计划里（2026-11-15 工作台退役后菜单不再有 path=/, 计划也不该再有）', () => {
    expect(plan.pages.some((p) => p.path === '/mine')).toBe(true)
    expect(plan.pages.some((p) => p.path === '/')).toBe(false)
  })

  it('详情路由拆出「前缀 + 取参列表页」, 列表页是它的复数同级', () => {
    const project = plan.details.find((d) => d.prefix === '/project/')
    if (!project) throw new Error('走查计划丢了 /project/ 详情路由')
    expect(project.from).toBe('/projects')
    // 取参页本身也必须在普通页清单里, 否则详情永远跳不到
    expect(plan.pages.some((p) => p.path === project.from)).toBe(true)
  })

  it('每条详情前缀都以 / 结尾且不含 :参数', () => {
    for (const d of plan.details) {
      expect(d.prefix.endsWith('/')).toBe(true)
      expect(d.prefix).not.toContain(':')
    }
  })
})

describe('portal 走查计划 (由地图推导, walk-portal.mjs 用)', () => {
  it('公开页=登录+邀请, 详情取 projects/:id 而非 invite (invite 先于 detail 出现在地图里)', async () => {
    const { buildPortalPlan } = await import('./walk-portal.mjs')
    const plan = buildPortalPlan(rows)
    expect(plan.publics.map((r: { path: string }) => r.path).sort()).toEqual(['/invite/:token', '/login'])
    expect(plan.detail?.path).toBe('/portal/projects/:id')
    expect(plan.authed.length).toBe(
      rows.filter((r: { group: string }) => r.group === '供应商门户').length - 3,
    )
    expect(plan.authed.every((r: { path: string }) => !r.path.includes(':'))).toBe(true)
  })
})
