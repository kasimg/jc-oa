// M1 菜单合并收口钉 (kasim 2026-10-16 拍板): 系统配置+系统管理两菜单并成「系统管理」一项、
// 一页页签容器; 「权限规则/自定义工作流/字段管理」三个注水页签连同死代码一起退役。
// 钉三件事: ① 单菜单单页签容器在场 ② 三注水页签与 /system 页不在场 ③ 数据层死代码清零。
import { describe, expect, it, vi } from 'vitest'
import { existsSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import { MENU_GROUPS } from '@/menus'

const root = join(fileURLToPath(import.meta.url), '..', '..')
const srcOf = (p: string): string => readFileSync(join(root, p), 'utf8').replace(/\r\n/g, '\n')

describe('M1 · 菜单合一', () => {
  it('系统配置已并入系统管理, /system 菜单项全仓不再存在 (组织与配置组 2026-11-04 解散; sysadmin 2026-11-05 独立「系统」组置底)', () => {
    const sys = MENU_GROUPS.find((g) => g.title === '系统')
    expect(sys?.items.map((i) => i.name)).toContain('sysadmin')
    expect(sys?.items.find((i) => i.name === 'sysadmin')?.title).toBe('系统管理')
    const main = MENU_GROUPS.find((g) => g.title === '主业务')
    expect(main?.items.map((i) => i.name)).not.toContain('sysadmin')
    const mine = MENU_GROUPS.find((g) => g.title === '个人中心')
    expect(mine?.items.map((i) => i.name)).toContain('messages')
    expect(MENU_GROUPS.flatMap((g) => g.items).some((i) => i.name === 'system')).toBe(false)
  })

  it('路由生成集不再含 system (旧 /system URL 走 pathMatch 兜底回首页)', () => {
    expect(srcOf('src/router/index.ts')).not.toContain("'system'")
  })
})

describe('M1 · 单页签容器 (views/sysadmin)', () => {
  const view = srcOf('src/views/sysadmin/index.vue')

  it('终态 10 页签 (2026-11-04 裁撤两签; 2026-11-05 应用管理并签; 2026-11-05 打卡模拟临时签, 随 V217 刀整删; 2026-11-07 数据管理演示签下线; 2026-11-14 定时任务签垫尾; 2026-12-15 环节计价签垫尾): 系统管理域 3 签在前, 系统配置域 3 签, 应用目录+打卡模拟+定时任务+环节计价垫尾', () => {
    // 2026-11-14 换 PageTabs 壳: 签清单从 string[] 改 {key,label}[], 项数/顺序/文案一字不松
    expect(view).toContain(`const TABS = [
  { key: 'accounts', label: '系统账号' },
  { key: 'roles', label: '角色维护' },
  { key: 'menus', label: '菜单管理' },
  { key: 'dicts', label: '字典管理' },
  { key: 'channels', label: '渠道管理' },
  { key: 'msgtpls', label: '消息模板' },
  { key: 'apps', label: '应用管理' },
  { key: 'checkinsim', label: '打卡模拟' },
  { key: 'jobs', label: '定时任务' },
  { key: 'pricing', label: '环节计价' },
]`)
    expect(view).toContain('<SysAppsTab')
    expect(view).toContain('<SysCheckinSimTab')
    expect(view).toContain('<SysJobTab')
    expect(view).toContain('<SysPricingConfigTab')
  })

  it('搬入页签的组件容器全部在场 (标签/权限两独立页签退役, 入口分别收进字典行内抽屉与角色行内抽屉; 数据管理演示签下线不回潮)', () => {
    expect(view).toContain('<SysDictTab')
    expect(view).toContain('<SysChannelTab')
    expect(view).toContain('<SysMsgTplTab')
    expect(view).not.toContain('<SysDataPanel')
    expect(view).not.toContain('<SysTagTab')
    expect(view).not.toContain('<SysPermTab')
  })

  it('三个注水页签不再出现', () => {
    expect(view).not.toContain('权限规则')
    expect(view).not.toContain('自定义工作流')
    expect(view).not.toContain('字段管理')
  })
})

describe('M1 · 退役面清零', () => {
  it('/system 页与两个注水页签组件的文件已删除', () => {
    expect(existsSync(join(root, 'src/views/system/index.vue'))).toBe(false)
    expect(existsSync(join(root, 'src/components/SysPermMatrix.vue'))).toBe(false)
    expect(existsSync(join(root, 'src/components/SysFieldModal.vue'))).toBe(false)
  })

  it('数据层死代码 (权限矩阵/自定义字段) 不再有导出', () => {
    const data = srcOf('src/data/system.ts')
    const seed = srcOf('src/data/system.seed.ts')
    for (const dead of ['PERM_ROWS', 'PERM_COLS', 'DATA_SCOPES', 'CUSTOM_FIELDS', 'addCustomField', 'toggleCustomField', 'FIELD_OBJS']) {
      expect(data).not.toContain(dead)
      expect(seed).not.toContain(dead)
    }
  })
})
