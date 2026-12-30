// 系统管理双轨接线单测 (契约 docs/api-contracts/auth.md §2/§3)
// ① mock 轨 ('mock' 显式): 9 个写动作只改内存、留痕与继承并集语义照原站、零网络
// ② API 轨: vi.stubEnv 换轨 + 假 fetch，验两读端点回灌 (逐字段映射) 与写端点回灌/错误码上抛
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API, mock 轨须显式 stub 'mock' (src/utils/apiDomains.ts)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  SYS_ACCOUNTS,
  SYS_ROLES,
  createAccount,
  createRole,
  deleteRole,
  resetAccountPassword,
  rolePoints,
  saveRolePoints,
  toggleAccount,
  toggleRole,
  updateAccount,
  updateRole,
} from '@/data/sysadmin'
import { PERM_TREE } from '@/data/perm-tree'
import { injectSystemBaseline } from './fixtures/system-baseline'

function account(user: string): (typeof SYS_ACCOUNTS)[number] | undefined {
  return SYS_ACCOUNTS.find((a) => a.user === user)
}

describe('sysadmin 数据层 mock 轨', () => {
  // 四张表出厂恒空 (2026-10-21 演示行清出 src): 本块测写动作语义, 用例前自带基线、用例后复位为空
  let restoreBaseline = (): void => undefined
  beforeEach(() => {
    restoreBaseline = injectSystemBaseline()
  })
  afterEach(() => restoreBaseline())

  it('建号: 校验逐条先拦 + 新行在最前 + 创建留痕 + 角色挂数 +1', async () => {
    expect(SYS_ACCOUNTS[0].id).toBeGreaterThan(SYS_ACCOUNTS.at(-1)!.id) // 行序 id DESC
    const before = SYS_ROLES.find((r) => r.code === 'business')!.users

    await expect(createAccount({ user: 'X', name: '甲', role: 'business', phone: '', email: '', password: 'abc123' }))
      .rejects.toThrow('登录账号需字母开头')
    await expect(createAccount({ user: 'admin', name: '甲', role: 'business', phone: '', email: '', password: 'abc123' }))
      .rejects.toThrow('登录账号已存在 —— 全局唯一')
    await expect(createAccount({ user: 'newbie', name: '', role: 'business', phone: '', email: '', password: 'abc123' }))
      .rejects.toThrow('姓名必填')
    // F120: 四条空值/必选文案照 SRC SysAdmin.vue:250-259, 顺序同源 (姓名 → 登录账号 → 初始密码 → 角色)
    await expect(createAccount({ user: '', name: '甲', role: 'business', phone: '', email: '', password: 'abc123' }))
      .rejects.toThrow('登录账号必填')
    await expect(createAccount({ user: 'newbie', name: '甲', role: '', phone: '', email: '', password: 'abc123' }))
      .rejects.toThrow('角色必选')
    await expect(createAccount({ user: 'newbie', name: '甲', role: 'business', phone: '123', email: '', password: 'abc123' }))
      .rejects.toThrow('手机号需为 11 位数字')
    await expect(createAccount({ user: 'newbie', name: '甲', role: 'business', phone: '', email: '', password: '12345' }))
      .rejects.toThrow('初始密码至少 6 位')

    const created = await createAccount({ user: 'newbie', name: '甲', role: 'business', phone: '', email: '', password: 'abc123' })
    // 数组读出来是 reactive 代理、函数返回的是裸对象, 故按 id 对齐而不是比引用
    expect(SYS_ACCOUNTS[0].id).toBe(created.id)
    expect(SYS_ACCOUNTS[0].user).toBe('newbie')
    expect(created.logs[0]).toMatchObject({ field: '创建账号', from: '—', to: 'newbie / 甲 / 商务专员' })
    expect(created.lastLogin).toBe('从未登录')
    expect(SYS_ROLES.find((r) => r.code === 'business')!.users).toBe(before + 1)

    // 收尾: 别把内存态漏给其它用例
    SYS_ACCOUNTS.splice(0, 1)
    SYS_ROLES.find((r) => r.code === 'business')!.users = before
  })

  it('改号: 逐字段 diff 留痕 (新→旧) 且换角色双向调整挂数', async () => {
    const target = account('linchuan')!
    const beforeBusiness = SYS_ROLES.find((r) => r.code === 'business')!.users
    const beforeFinance = SYS_ROLES.find((r) => r.code === 'finance')!.users

    const saved = await updateAccount(target.id, { name: '林川', role: 'business', phone: '', email: 'a@b.co', enabled: true })
    expect(saved).toBe(target)
    expect(target.email).toBe('a@b.co')
    expect(target.logs[0]).toMatchObject({ field: '邮箱', from: '—', to: 'a@b.co' })

    await updateAccount(target.id, { name: '林川', role: 'finance', phone: '', email: 'a@b.co', enabled: false })
    expect(target.logs.map((l) => l.field)).toEqual(['状态', '角色', '邮箱'])
    expect(target.logs[1]).toMatchObject({ field: '角色', from: '商务专员', to: '财务' })
    expect(SYS_ROLES.find((r) => r.code === 'business')!.users).toBe(beforeBusiness - 1)
    expect(SYS_ROLES.find((r) => r.code === 'finance')!.users).toBe(beforeFinance + 1)

    // 收尾还原
    await updateAccount(target.id, { name: '林川', role: 'business', phone: '', email: '', enabled: true })
    target.logs.length = 0
  })

  it('停用/启用互切并留痕，重置口令掩码且解锁', async () => {
    const target = account('zhoumin')!
    await toggleAccount(target.id)
    expect(target.enabled).toBe(false)
    expect(target.logs[0]).toMatchObject({ field: '状态', from: '启用', to: '停用' })
    await toggleAccount(target.id)
    expect(target.logs[0]).toMatchObject({ field: '状态', from: '停用', to: '启用' })

    await expect(resetAccountPassword(target.id, '12345')).rejects.toThrow('新密码至少 6 位')
    target.locked = true
    await resetAccountPassword(target.id, 'abc123')
    expect(target.locked).toBe(false)
    expect(target.logs[0]).toMatchObject({ field: '重置密码', from: '******', to: '******' })
    target.logs.length = 0
  })

  it('角色: 建/改/启停/删的查重与护栏', async () => {
    await expect(createRole({ code: '1bad', name: 'x', base: 'business', parent: null, desc: '' }))
      .rejects.toThrow('角色标识：小写字母开头，只含小写字母 / 数字 / 下划线')
    await expect(createRole({ code: 'business', name: 'x', base: 'business', parent: null, desc: '' }))
      .rejects.toThrow('角色标识已存在 —— 全局唯一')
    await expect(createRole({ code: 'qa_lead', name: '', base: 'business', parent: null, desc: '' }))
      .rejects.toThrow('角色名称为必填')
    // 建/改角色后端都兜名称唯一 (E2 ① 补齐对称) → mock 轨同规则
    await expect(createRole({ code: 'qa_lead', name: '商务专员', base: 'business', parent: null, desc: '' }))
      .rejects.toThrow('角色名称已存在')

    const role = await createRole({ code: 'qa_lead', name: '质检负责人', base: 'pm', parent: 'pdirector', desc: '抽检' })
    expect(SYS_ROLES[0].code).toBe(role.code) // 同上: 数组读出代理、函数返回裸对象
    expect(role.parent).toBe('pdirector')

    await updateRole('qa_lead', { name: '质检', base: 'pm', parent: null, desc: '', })
    expect(role.name).toBe('质检')
    expect(role.parent).toBeNull()
    // E2 ①: 改成他人同名 → 拒; 名称未变的重复提交 → 不算撞自己
    await expect(updateRole('qa_lead', { name: '商务专员', base: 'pm', parent: null, desc: '', }))
      .rejects.toThrow('角色名称已存在')
    await updateRole('qa_lead', { name: '质检', base: 'pm', parent: null, desc: '重放', })
    expect(role.name).toBe('质检')
    expect(role.desc).toBe('重放')

    await toggleRole('qa_lead')
    expect(role.enabled).toBe(false)

    await expect(deleteRole('admin')).rejects.toThrow('预置角色不可删除')
    // 自定义角色但已挂账号 → 拒删 (pm 是预置, 走不到这条, 故临时借一行档案挂上去)
    SYS_ACCOUNTS.push({ ...SYS_ACCOUNTS[0], user: 'ghost.qa', role: 'qa_lead' })
    await expect(deleteRole('qa_lead')).rejects.toThrow('角色已关联账号')
    SYS_ACCOUNTS.pop()
    await deleteRole('qa_lead')
    expect(SYS_ROLES.some((r) => r.code === 'qa_lead')).toBe(false)
  })

  it('权限点: 保存只写自选点, rolePoints 出父角色并集; 部门范围缺省保留/传入替换', async () => {
    const child = SYS_ROLES.find((r) => r.parent)
    if (child) {
      const parent = SYS_ROLES.find((r) => r.code === child.parent)!
      const ownBefore = [...child.points]
      const deptBefore = child.reportDeptIds
      child.reportDeptIds = ['10']
      const saved = await saveRolePoints(child.code, ['menu:dashboard'])
      expect(saved.points).toEqual(['menu:dashboard'])
      expect(child.reportDeptIds).toEqual(['10']) // 缺省不提交 = 保留既有部门范围
      const replaced = await saveRolePoints(child.code, ['menu:dashboard'], ['20', '21'])
      expect(replaced.reportDeptIds).toEqual(['20', '21'])
      const union = rolePoints(child.code)
      expect(union).toEqual([...new Set([...parent.points, 'menu:dashboard'])])
      child.points = ownBefore
      child.reportDeptIds = deptBefore
    }
    const preset = SYS_ROLES.find((r) => !r.parent && r.code !== 'admin')!
    const before = [...preset.points]
    await saveRolePoints(preset.code, ['menu:dashboard', 'page:dashboard'])
    expect(preset.points).toEqual(['menu:dashboard', 'page:dashboard'])
    preset.points = before
  })

  it('mock 轨全程零网络 (fetch 被换成功夫即失败)', async () => {
    const spy = vi.fn(async () => {
      throw new Error('mock 轨不该发请求')
    })
    vi.stubGlobal('fetch', spy)
    await createRole({ code: 'zero_net', name: '零网络', base: 'pm', parent: null, desc: '' })
    await deleteRole('zero_net')
    expect(spy).not.toHaveBeenCalled()
    vi.unstubAllGlobals()
  })
})

// —— API 轨 ——
function envelope<T>(data: T): { ok: boolean, json: () => Promise<{ code: string, message: string, data: T }> } {
  return { ok: true, json: async () => ({ code: 'OK', message: '成功', data }) }
}

const USERS_BODY = {
  users: [
    {
      id: 90, username: 'demo.new', displayName: '演示新建', role: 'business', type: 'internal',
      supplierId: null, phone: '13800000000', email: '', enabled: true, locked: false,
      lastLoginAt: null, createdAt: '2026-09-22 10:00', createdBy: '管理员',
      logs: [{ at: '2026-09-22 10:00', who: '管理员', field: '创建账号', from: '—', to: 'demo.new / 演示新建 / 商务' }],
    },
    {
      id: 89, username: 'demo.old', displayName: '演示旧档', role: 'finance', type: 'internal',
      supplierId: null, phone: '', email: '', enabled: false, locked: true,
      lastLoginAt: '2026-09-20T10:05:21.479Z', createdAt: '2026-09-20 18:05', createdBy: 'admin', logs: [],
    },
  ],
  roles: [{ code: 'business', name: '商务', enabled: true }],
}

const ROLES_BODY = {
  tree: [
    { k: 'grp:G1', t: '主业务', group: true, children: [{ k: 'menu:dashboard', t: '工作台' }] },
  ],
  roles: [{
    code: 'audit', name: '审计', base: 'admin', desc: '', preset: false, enabled: true,
    users: 3, points: ['menu:dashboard'], reportDeptIds: ['7'], inherited: [], children: [], _v: 1,
  }],
  bases: [{ code: 'audit', name: '审计', scope: 'all', money: false }],
}

/** 换轨靠「先设 env + 再动态 import」，模块作用域的自挂预取才会带着假 fetch 跑起来 */
async function importApiTrack(calls: Array<{ url: string; body?: unknown }>, failing = false): Promise<typeof import('@/data/sysadmin')> {
  vi.resetModules()
  vi.stubEnv('VITE_API_DOMAINS', 'auth')
  const fetchMock = vi.fn(async (url: string, init?: RequestInit) => {
    calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
    if (failing) throw new Error('network down')
    if (url.endsWith('/api/sysadmin/users')) return envelope(USERS_BODY)
    if (url.endsWith('/api/sysadmin/roles')) return envelope(ROLES_BODY)
    if (url.endsWith('/api/sysadmin/user-create')) {
      const body = JSON.parse(String(init?.body)) as { user: string }
      return envelope({ ...USERS_BODY.users[0], id: 91, username: body.user })
    }
    if (url.endsWith('/api/sysadmin/user-toggle')) {
      return envelope({ ...USERS_BODY.users[1], enabled: true, locked: false })
    }
    if (url.endsWith('/api/sysadmin/role-points')) {
      const b = JSON.parse(String(init?.body)) as { points: string[], reportDeptIds?: string[] }
      return envelope({
        ...ROLES_BODY.roles[0], points: b.points,
        reportDeptIds: b.reportDeptIds ?? ROLES_BODY.roles[0].reportDeptIds,
      })
    }
    if (url.endsWith('/api/sysadmin/role-update')) {
      return { ok: true, json: async () => ({ code: 'SYS-0107', message: '角色不存在', data: null }) }
    }
    return { ok: true, json: async () => ({ code: 'SYS-0106', message: '账号不存在', data: null }) }
  })
  vi.stubGlobal('fetch', fetchMock)
  const mod = await import('@/data/sysadmin')
  await mod.ensureSysadmin()
  return mod
}

describe('sysadmin 数据层 API 轨', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  it('两读端点回灌: users/roles/bases/tree 原地覆写, 时间戳与 null 语义照契约', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    expect((await import('@/data/auth')).AUTH_API_ON).toBe(true)
    expect(calls.map((c) => c.url)).toEqual(['/api/sysadmin/users', '/api/sysadmin/roles'])

    expect(mod.SYS_ACCOUNTS.map((a) => a.user)).toEqual(['demo.new', 'demo.old'])
    expect(mod.SYS_ACCOUNTS[0].lastLogin).toBe('从未登录')
    // ISO-8601 UTC → 本地 yyyy-MM-dd HH:mm (时区随跑测环境, 只钉格式)
    expect(mod.SYS_ACCOUNTS[1].lastLogin).toMatch(/^\d{4}-\d{2}-\d{2} \d{2}:\d{2}$/)
    expect(mod.SYS_ACCOUNTS[1].enabled).toBe(false)
    expect(mod.SYS_ACCOUNTS[1].locked).toBe(true)
    expect(mod.SYS_ACCOUNTS[0].logs[0].field).toBe('创建账号')

    expect(mod.SYS_ROLES.map((r) => r.code)).toEqual(['audit'])
    expect(mod.SYS_ROLES[0].parent).toBeNull() // 抓包预置行无 parent 键 → null
    expect(mod.SYS_ROLES[0].reportDeptIds).toEqual(['7'])
    expect(mod.SYS_BASES).toEqual([{ code: 'audit', name: '审计', scope: 'all', money: false }])

    const { PERM_TREE: tree } = await import('@/data/perm-tree')
    expect(tree).toEqual([{ k: 'grp:G1', t: '主业务', group: true, children: [{ k: 'menu:dashboard', t: '工作台' }] }])
  })

  it('写端点: 请求体形状 + 返回行回灌 + envelope 错误码原文上抛', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0

    const created = await mod.createAccount({ user: 'demo.fresh', name: '演示新建', role: 'business', phone: '', email: '', password: 'abc123' })
    expect(calls.at(0)).toEqual({
      url: '/api/sysadmin/user-create',
      body: { user: 'demo.fresh', name: '演示新建', role: 'business', phone: '', email: '', password: 'abc123' },
    })
    expect(created.user).toBe('demo.fresh')
    expect(mod.SYS_ACCOUNTS[0].user).toBe('demo.fresh') // 后端回行按 id DESC 落最前
    expect(mod.SYS_ACCOUNTS).toHaveLength(3)

    await mod.toggleAccount(89)
    expect(calls.at(1)).toEqual({ url: '/api/sysadmin/user-toggle', body: { id: 89 } })
    expect(mod.SYS_ACCOUNTS.find((a) => a.user === 'demo.old')?.enabled).toBe(true)

    await mod.saveRolePoints('audit', ['menu:dashboard'], ['10', '11'])
    expect(calls.at(2)?.url).toBe('/api/sysadmin/role-points')
    expect(calls.at(2)?.body).toEqual({ code: 'audit', points: ['menu:dashboard'], reportDeptIds: ['10', '11'] })
    expect(mod.SYS_ROLES[0].reportDeptIds).toEqual(['10', '11'])

    // 后端 envelope 的业务错误码原文上抛给组件行内错误条 (本地先拦的校验不发请求)
    await expect(mod.updateRole('audit', { name: 'x', base: 'admin', parent: null, desc: '', }))
      .rejects.toThrow('角色不存在')
    await expect(mod.createAccount({ user: 'demo.fresh', name: '甲', role: 'business', phone: '', email: '', password: 'abc123' }))
      .rejects.toThrow('登录账号已存在 —— 全局唯一')
    expect(calls).toHaveLength(4) // 查重先拦, 没多发一次请求
  })

  it('预取失败可重试 (清槽; 三张表保持空 —— 失败绝不回落演示值)', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'auth')
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => undefined)
    const fetchMock = vi.fn(async () => {
      throw new Error('network down')
    })
    vi.stubGlobal('fetch', fetchMock)
    const mod = await import('@/data/sysadmin')
    await expect(mod.ensureSysadmin()).rejects.toThrow('连不上服务器') // OPT-01: fetch reject 折成网络错契约文案
    expect(warn).toHaveBeenCalled()
    expect(mod.SYS_ACCOUNTS).toHaveLength(0) // 出厂恒空 + 失败不灌: 生产页面这里就是空表 + 错误横幅, 不再演演示值
    warn.mockRestore()
  })

  it('后端回空数组时三张表保持空 (无演示值可兜底)', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'auth')
    vi.stubGlobal('fetch', vi.fn(async (url: string) => {
      calls.push({ url })
      if (url.endsWith('/api/sysadmin/users')) return envelope({ users: [], roles: [] })
      return envelope({ tree: [], roles: [], bases: [] })
    }))
    const mod = await import('@/data/sysadmin')
    await mod.ensureSysadmin()
    expect(mod.SYS_ACCOUNTS).toHaveLength(0)
    expect(PERM_TREE).toHaveLength(0)
  })
})
