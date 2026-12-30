// @vitest-environment jsdom
// 基地经营 Ticket 01 前端回归与红绿测试：
// ① 一级菜单「基地经营」+ 6 组粗粒度权限点词面
// ② data/baseOperating.ts 读/写/fail-closed 契约（禁止空 baseId 放宽、无 mock 回落）
// ③ views/base-operating/index.vue 基地切换器与实时花名册（无逐人工资列、无权限点拦截）
// ④ views/base/index.vue & BaseEditModal.vue 独立开关与改绑二次确认
// ⑤ SysAccountTab.vue & BaseUserScopeDrawer.vue 总部兼管账号授权
import { describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'baseOperating,base,sysadmin'))

import { MENU_GROUPS } from '@/menus'
import { PT } from '@/permPoints'
import {
  OPERATING_BASES,
  OPERATING_ROSTER,
  fetchUserBaseScope,
  loadOperatingBases,
  loadOperatingRoster,
  saveUserBaseScope,
} from '@/data/baseOperating'

const src = (f: string): string => readFileSync(resolve(import.meta.dirname, '../src', f), 'utf8')

describe('基地经营 · 菜单、路由与 6 组功能权限注册', () => {
  it('主业务菜单含「基地经营」一级入口且 router 已登记', () => {
    const main = MENU_GROUPS.find((g) => g.title === '主业务')
    const entry = main?.items.find((i) => i.name === 'base-operating')
    expect(entry).toBeTruthy()
    expect(entry?.title).toBe('基地经营')
    expect(entry?.path).toBe('/base-operating')
    expect(src('router/index.ts')).toContain("'base-operating'")
  })

  it('PT 注册全部 6 组粗粒度基地经营权限点', () => {
    expect(PT['baseoperating.view']).toBe('baseoperating.view')
    expect(PT['baseoperating.task']).toBe('baseoperating.task')
    expect(PT['baseoperating.expense']).toBe('baseoperating.expense')
    expect(PT['baseoperating.payment']).toBe('baseoperating.payment')
    expect(PT['baseoperating.payroll']).toBe('baseoperating.payroll')
    expect(PT['baseoperating.payconfirm']).toBe('baseoperating.payconfirm')
  })
})

describe('基地经营 · data/baseOperating 契约与 fail-closed', () => {
  it('空 baseId 调用 loadOperatingRoster 显式拒写/拒查，不放宽请求', async () => {
    await expect(loadOperatingRoster('')).rejects.toThrow('请先选择基地')
  })

  it('loadOperatingBases / loadOperatingRoster / user-scope 正常解包并绝不回落 mock', async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input)
      if (url.includes('/base-operating/bases')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [{ id: '10', deptId: '9001', code: 'BASE-001', baseName: '常州基地', status: 1, operatingEnabled: true }],
            hiddenColumns: {},
          },
        }))
      }
      if (url.includes('/base-operating/roster')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [{
              empId: '101', empNo: 'E001', empName: '张三', deptId: '9002',
              deptName: '常州标注部', positionName: '标注员', workStatus: 2,
              workStatusText: '正式', hireDate: '2026-01-10', hasAccount: true,
            }],
            hiddenColumns: {},
          },
        }))
      }
      if (url.includes('/base-operating/user-scope') && !url.includes('POST')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [{
              userId: '7', username: 'hq_mgr', nickname: '总部兼管',
              ownBaseId: null, ownBaseName: '', scopeMode: 'SPECIFIED',
              baseIds: ['10'],
              allBases: [{ id: '10', deptId: '9001', code: 'BASE-001', baseName: '常州基地', status: 1, operatingEnabled: true }],
            }],
            hiddenColumns: {},
          },
        }))
      }
      return new Response(JSON.stringify({ code: 'OK', data: null }))
    })
    vi.stubGlobal('fetch', fetchMock)

    await loadOperatingBases()
    expect(OPERATING_BASES).toHaveLength(1)
    expect(OPERATING_BASES[0]?.baseName).toBe('常州基地')

    await loadOperatingRoster('10', '张')
    expect(OPERATING_ROSTER).toHaveLength(1)
    expect(OPERATING_ROSTER[0]?.empName).toBe('张三')

    const scopeView = await fetchUserBaseScope(7)
    expect(scopeView.scopeMode).toBe('SPECIFIED')
    expect(scopeView.baseIds).toEqual(['10'])

    await saveUserBaseScope({ userId: 7, scopeMode: 'ALL', baseIds: [] })
    expect(fetchMock).toHaveBeenCalled()
    vi.unstubAllGlobals()
  })
})

describe('基地经营 · 视图接线与红线检查', () => {
  it('基地经营主页面含基地切换器、实时花名册且受 baseoperating.view 控制', () => {
    const view = src('views/base-operating/index.vue')
    expect(view).toContain("PT['baseoperating.view']")
    expect(view).toContain('loadOperatingBases')
    expect(view).toContain('loadOperatingRoster')
    expect(view).toContain('useKeepAliveRefresh')
    expect(view).not.toContain('实发')
    expect(view).not.toContain('应发')
  })

  it('基地管理页与编辑抽屉含「启用基地经营核算」开关与改绑二次确认', () => {
    const basePage = src('views/base/index.vue')
    const baseModal = src('views/base/BaseEditModal.vue')
    expect(basePage).toContain('toggleBaseOperating')
    expect(basePage).toContain('<ConfirmBox')
    expect(baseModal).toContain('confirmRebind')
    expect(baseModal).toContain('<ConfirmBox')
  })

  it('系统账号表与 BaseUserScopeDrawer 支持总部兼管基地范围配置', () => {
    const tab = src('components/SysAccountTab.vue')
    const sysView = src('views/sysadmin/index.vue')
    const drawer = src('components/BaseUserScopeDrawer.vue')
    expect(tab).toContain("k: 'baseScope'")
    expect(sysView).toContain('<BaseUserScopeDrawer')
    expect(drawer).toContain('fetchUserBaseScope')
    expect(drawer).toContain('saveUserBaseScope')
    expect(drawer).toContain('useFormDirty')
  })
})
