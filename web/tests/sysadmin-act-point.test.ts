// 按钮权限刀5-F2: /sysadmin 写入口按族点显隐 ——
// · 点名对 seed 树点(剥 act: 前缀): 账号=user.manage / 角色=role / 字典=dict / 渠道=channel。
//   writeAcl 对照: /api/sysadmin/* 挂 system:user:* / system:role:*、/api/system/* 挂 dict / channel /
//   tagSave=dict (标签维护随标签页签裁撤收进字典 tagVals 行, 前端闸口径同 dict, 2026-11-04);
//   system:* 系若依轨专用点, 树点与 /me 的 can 均无 (写闸仅 admin 基线恒真),
//   前端只能取树点族名 —— 非 admin 持族点而写闸拒绝只错 UX 不出洞 (后端更严)。
// · mock 轨形态不变: can 非数组 hasPoint 恒真 (!AUTH_API_ON), 按钮全量照旧。
// 判定逐钮扫描钉 (照 reim-finance-patch-f109 形态), 点集对照 permission-policy.json + seed auth.sql。
import { describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
// mock 轨语义 (biz-settle-list 先例): 缺省(未设置 VITE_API_DOMAINS)=全实 API, 须显式 stub 'mock'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { AUTH_API_ON } from '@/data/auth'

const src = (f: string): string => readFileSync(resolve(import.meta.dirname, '../src', f), 'utf8')

describe('sysadmin 页容器 (views/sysadmin/index.vue) 逐钮对族点', () => {
  const view = src('views/sysadmin/index.vue')
  it('页头四钮: 新建账号 user.manage / 新建角色 role / 新建字典类型 dict / 新增渠道 channel', () => {
    expect(view).toContain('v-if="active === \'accounts\' && auth.hasPoint(PT[\'user.manage\'])"')
    expect(view).toContain('v-else-if="active === \'roles\' && auth.hasPoint(PT[\'role\'])"')
    expect(view).toContain('v-else-if="active === \'dicts\' && auth.hasPoint(PT[\'dict\'])"')
    expect(view).toContain('v-else-if="active === \'channels\' && auth.hasPoint(PT[\'channel\'])"')
  })
  it('账号行操作组整组闸 user.manage (user-create/update/toggle/reset-password 四端点一族)', () => {
    // 2026-11-01 巨页续拆: 账号页签整拆 SysAccountTab, 行操作组钉词随迁改挂新文件 (意图不变)
    // 刀3批5 行钮收编 actions: 闸词面进 acts 出列判据 (分派仍 emit 回父开浮层)
    expect(src('components/SysAccountTab.vue')).toContain("auth.hasPoint(PT['user.manage'])")
  })
  it('角色行操作组整组闸 role (role-create/update/toggle/delete/points 五端点一族)', () => {
    expect(view).toContain("auth.hasPoint(PT['role'])")
  })
})

describe('页签组件逐钮', () => {
  it('角色行内「权限配置」抽屉 (SysPermTab 裁撤后唯一入口, 打开闸 role 见页容器) 与 SysFieldAclPanel 字段权限保存同闸 role', () => {
    expect(src('views/sysadmin/index.vue')).toContain('<SysPermPanel')
    expect(src('components/SysFieldAclPanel.vue')).toContain('v-if="auth.hasPoint(PT[\'role\'])"')
  })
  it('SysDictTab 五入口 (字典维护含 tagVals 行/新增打款公司/编辑/付款时机维护/需求默认受理人维护) 闸 dict (dictSave/payerSave/payTimingSave/tagSave/demandDefaultHandlerSave)', () => {
    const d = src('components/SysDictTab.vue')
    expect(d.match(/auth\.hasPoint\(PT\['dict'\]\)/g)?.length).toBe(5)
  })
  it('SysChannelTab 行内启停 (channelToggle) 闸 channel', () => {
    expect(src('components/SysChannelTab.vue')).toContain("auth.hasPoint(PT['channel'])")
  })
})

describe('auth store 轨形态 (hasPoint 底座, 刀5 通用)', () => {
  it('mock 轨 (无 can 字段): 恒真 —— sysadmin 各族按钮照旧全显', () => {
    expect(hasPointWith(undefined, 'user.manage')).toBe(true)
  })
  it('真轨 admin 会话 (seed 树点切片): 五族点全持, 按钮全显', () => {
    const adminCan = ['user.manage', 'role', 'dict', 'channel', 'tag', 'menu.edit']
    for (const pt of adminCan) expect(hasPointWith(adminCan, pt)).toBe(true)
  })
  it('真轨财务会话 (seed role5 切片): 无 sysadmin 五族点, 按钮全不显', () => {
    const financeCan = ['ar.invoice', 'ar.receipt', 'ap.pay', 'settle.finApprove']
    for (const pt of ['user.manage', 'role', 'dict', 'channel', 'tag']) {
      expect(hasPointWith(financeCan, pt)).toBe(false)
    }
  })
})

/** stores/auth hasPoint 的同构复算 (store 本体已由 auth-chain 钉过, 这里只对族点判据):
 *  can 非数组 = 拿不到权限上下文, 兜底 !AUTH_API_ON (mock 轨恒真/真轨不放行) */
function hasPointWith(can: string[] | undefined, point: string): boolean {
  if (!Array.isArray(can)) return !AUTH_API_ON
  return can.includes(point)
}
