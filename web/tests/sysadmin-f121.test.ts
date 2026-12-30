// 角色维护页签保真单测 (F121, diff-R16 · SRC SysAdmin.vue:297-298,316,826,841-867)
// 覆盖: 角色标识校验逻辑+句式 (正则 2~32 位照 SRC) / SysRoleModal 预置角色父栏隐藏+候选池+hint (扫描钉)
//       / 停用·删除确认弹窗文案逐字 (扫描钉)
import { describe, expect, it, vi } from 'vitest'

// 视图源码扫描要读文件: stub 'mock' 关掉 data/sysadmin 自挂的 bootstrap 预取 (同 sysadmin.test.ts 惯例)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { readFileSync } from 'node:fs'
import { SYS_ROLES, createRole, deleteRole, nextRoleCode } from '@/data/sysadmin'

const MODAL = readFileSync('src/components/SysRoleModal.vue', 'utf8')
const VIEW = readFileSync('src/views/sysadmin/index.vue', 'utf8')
const CONFIRM = readFileSync('src/components/ConfirmBox.vue', 'utf8')

describe('角色标识校验 · 逻辑与句式照 SRC SysAdmin.vue:316 (F121)', () => {
  it('报错句式逐字: 「角色标识：小写字母开头，只含小写字母 / 数字 / 下划线」', async () => {
    await expect(createRole({ code: 'Admin', name: 'x', base: 'business', parent: null, desc: '' }))
      .rejects.toThrow('角色标识：小写字母开头，只含小写字母 / 数字 / 下划线')
    await expect(createRole({ code: 'a', name: 'x', base: 'business', parent: null, desc: '' }))
      .rejects.toThrow('角色标识：小写字母开头，只含小写字母 / 数字 / 下划线')
    await expect(createRole({ code: 'a-b', name: 'x', base: 'business', parent: null, desc: '' }))
      .rejects.toThrow('角色标识：小写字母开头，只含小写字母 / 数字 / 下划线')
  })
  it('长度窗 2~32 位照 SRC 正则 {1,31}: 32 位可建(收尾即删), 33 位拒', async () => {
    const long32 = `a${'b'.repeat(31)}`
    await createRole({ code: long32, name: '长度边界', base: 'business', parent: null, desc: '' })
    expect(SYS_ROLES[0].code).toBe(long32)
    await deleteRole(long32)
    const long33 = `a${'b'.repeat(32)}`
    await expect(createRole({ code: long33, name: 'x', base: 'business', parent: null, desc: '' }))
      .rejects.toThrow('角色标识：小写字母开头，只含小写字母 / 数字 / 下划线')
  })
})

describe('R2 角色标识自动发号 (oa-src 8d80a5a 翻案: role_+类内最小未占用号, 前端灰显预览)', () => {
  it('nextRoleCode: 空档 role_1 起; 预置 key (非 role_N 形态) 不占号; 跳号取最小未占用; 删号让位补回', async () => {
    expect(nextRoleCode()).toBe('role_1')
    await createRole({ code: 'role_1', name: '占一号', base: 'business', parent: null, desc: '' })
    await createRole({ code: 'role_3', name: '占三号', base: 'business', parent: null, desc: '' })
    expect(nextRoleCode()).toBe('role_2')
    await deleteRole('role_1')
    expect(nextRoleCode()).toBe('role_1')
    await deleteRole('role_3')
  })
  it('SysRoleModal 灰显钉: 新建态预填 nextRoleCode, 输入框恒 disabled (不再 !!role 条件); hint 小字 2026-11-02 提示文案精简退役', () => {
    expect(MODAL).toContain('code: r?.code ?? nextRoleCode()')
    expect(MODAL).not.toContain(':disabled="!!role"')
  })
})

describe('SysRoleModal · 预置角色父栏与候选池 (SRC :297,841,844,853-855 扫描钉)', () => {
  it('编辑标题带角色名: 「编辑角色 · {名}」', () => {
    expect(MODAL).toContain('`编辑角色 · ${role.name}`')
  })
  it('预置角色隐藏「继承父角色」栏 (底部说明段 2026-11-02 提示文案精简退役)', () => {
    expect(MODAL).toContain('v-if="!role?.preset"')
  })
  it('父角色候选池 = 无父、启用中、非自身 (SRC parentPool 三条件)', () => {
    expect(MODAL).toContain('!r.parent && r.enabled !== false && r.code !== props.role?.code')
  })
  it('己为父时下拉禁用 (hint 两分支文案 2026-11-02 提示文案精简退役)', () => {
    expect(MODAL).toContain(':disabled="isParentOfOthers"')
  })
})

describe('停用/删除角色确认弹窗 (SRC :858-867 两 ConfirmBox 文案逐字, 扫描钉)', () => {
  it('标题两支: 「停用/启用角色「{名}」？」「删除角色「{名}」？」', () => {
    expect(VIEW).toContain("${role.enabled ? '停用' : '启用'}角色「${role.name}」？")
    expect(VIEW).toContain('`删除角色「${role.name}」？`')
  })
  it('consequence 三支一句后果 (停用带关联账号数 / 启用 / 删除不可恢复; 2026-11-02 提示文案精简: 解释分句退役)', () => {
    expect(VIEW).toContain(
      '停用会影响 ${role.users} 个已关联账号 —— 他们将无法登录，直到改挂其他角色或角色重新启用。',
    )
    expect(VIEW).toContain('启用后该角色可以重新挂载给账号，其成员立即恢复对应权限。')
    expect(VIEW).toContain('删除后不可恢复。')
  })
  it('确认框走 F120 公共 ConfirmBox (alertdialog/「再想想」在组件内) + 行按钮改走确认 (不再直切)', () => {
    expect(VIEW).toContain('<ConfirmBox')
    expect(VIEW).toContain('@ok="runRoleConfirm"')
    expect(CONFIRM).toContain('role="alertdialog"')
    expect(CONFIRM).toContain("cancelText: '再想想'")
    expect(VIEW).toContain("else if (key === 'toggle') askRoleToggle(r)")
    expect(VIEW).toContain("else if (key === 'del') askRoleDelete(r)")
    expect(VIEW).not.toContain('toggleRoleEnabled(r)')
    expect(VIEW).not.toContain('deleteRoleRow(r)')
  })
})
