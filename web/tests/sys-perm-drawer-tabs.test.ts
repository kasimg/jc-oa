// @vitest-environment jsdom
// 权限配置抽屉页内页签单测 (2026-11-04 独立页签 SysPermTab 裁撤, 页内页签形态收进 SysPermPanel):
// 两页签互斥渲染 / 打开落功能点页签 / biz 映射缺键回退英文标识不白照 (经 SysFieldAclPanel 页签挂载观察)
// / 功能点树折叠 (data 层折叠集, 默认全展开)
// 形状照 sys-field-acl.test.ts (createApp mount + vi.mock 数据层两函数) 既有惯例
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp, h } from 'vue'
import { collapsedNodes, PERM_TREE } from '@/data/perm-tree'
import { ORG_DEPT_TREE, type OrgDeptNode } from '@/data/org'
import { SYS_ROLES, type SysRole } from '@/data/sysadmin'
import { injectSystemBaseline } from './fixtures/system-baseline'
import { flushPromises } from './helpers/flushPromises'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
const fetchAcl = vi.hoisted(() => vi.fn<() => Promise<unknown>>())
const saveAcl = vi.hoisted(() => vi.fn<() => Promise<unknown>>())
vi.mock('@/data/sysadmin', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/data/sysadmin')>()),
  fetchRoleFieldAcl: fetchAcl,
  saveRoleFieldAcl: saveAcl,
}))
const SysPermPanel = (await import('@/components/SysPermPanel.vue')).default

// 登记簿没登记的 field 键 → 中文名缺失, 界面必须回退英文原文 (不白屏不空白)
const VIEW = {
  role: 'biz', base: 'biz', money: false,
  override: [],
  fields: [{ readKey: 'settleBills', field: 'mysteryx', state: 'HIDE', source: 'registered' }],
}

const ROLE: SysRole = {
  code: 'biz', name: '商务', base: 'biz', parent: null, desc: '', preset: true, enabled: true, users: 0, points: [],
}

const DEPTS = [
  {
    id: '10', parentId: null, name: '技术部', status: 2,
    children: [
      { id: '11', parentId: '10', name: '研发组', status: 2, children: [] },
      { id: '12', parentId: '10', name: '已停用组', status: 1, children: [] },
    ],
  },
  { id: '20', parentId: null, name: '市场部', status: 2, children: [] },
] as unknown as OrgDeptNode[]

async function mountPanel(role: SysRole = ROLE): Promise<HTMLElement> {
  const app = createApp({ render: () => h(SysPermPanel, { open: true, role }) })
  app.use(createPinia())
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await flushPromises()
  return el
}

const flush = async (): Promise<void> => { await flushPromises() }

function clickButton(el: HTMLElement, text: string): void {
  const btn = [...el.querySelectorAll('button')].find((b) => b.textContent?.trim() === text)
  expect(btn, `未找到文案为「${text}」的按钮`).toBeTruthy()
  btn?.click()
}

let restoreBaseline = (): void => undefined

beforeEach(() => {
  restoreBaseline = injectSystemBaseline() // 四张表出厂恒空 (2026-10-21 演示行清出 src)
  ORG_DEPT_TREE.splice(0, ORG_DEPT_TREE.length, ...structuredClone(DEPTS))
  PERM_TREE.push({ k: 'act:report.dept', t: '查看部门工作汇报' })
  fetchAcl.mockReset()
  saveAcl.mockReset()
  fetchAcl.mockResolvedValue(VIEW)
  collapsedNodes.clear() // 折叠集是 data 层模块状态, 用例间清防泄漏
})

afterEach(() => restoreBaseline())

describe('权限配置抽屉页内页签 (SysPermPanel)', () => {
  it('打开落功能点页签: 筛选行出数、签字段区不渲染', async () => {
    const el = await mountPanel()
    expect(el.innerHTML).toContain('搜功能点名称/编码')
    expect(el.innerHTML).not.toContain('签字段权限 ·') // 面板标题; 模板注释不含「 ·」故不受扰
  })

  it('字段权限页签: 树筛选行退场、字段表出数, 两页签互斥', async () => {
    const el = await mountPanel()
    clickButton(el, '字段权限')
    await flush()
    expect(el.innerHTML).not.toContain('搜功能点名称/编码')
    expect(el.innerHTML).toContain('签字段权限 ·')
    expect(fetchAcl).toHaveBeenCalled()
  })

  it('biz 映射缺键回退: 未登记 field 显示「中文名 · 英文原文」不空白', async () => {
    const el = await mountPanel()
    clickButton(el, '字段权限')
    await flush()
    expect(el.innerHTML).toContain('结算单 · mysteryx')
    expect(el.innerHTML).toContain('settleBills.mysteryx') // mono 标识保留可查
  })

  it('功能点树折叠: 默认全展开, 全部收起只剩顶层组, 全部展开恢复', async () => {
    const el = await mountPanel()
    expect(el.innerHTML).toContain('员工中心') // 默认全展开 (现状行为不变)
    clickButton(el, '全部收起')
    await flush()
    expect(el.innerHTML).toContain('主业务') // 顶层分组行仍在
    expect(el.innerHTML).not.toContain('员工中心') // 折叠节点的后代不进拍平 rows
    clickButton(el, '全部展开')
    await flush()
    expect(el.innerHTML).toContain('员工中心')
  })
})

describe('角色权限配置 · 工作汇报部门范围', () => {
  function findRowCheckbox(el: HTMLElement, rowText: string): HTMLInputElement {
    const row = [...el.querySelectorAll<HTMLElement>('.dt-row')].find((r) => r.textContent?.includes(rowText))
    expect(row, `未找到部门树行「${rowText}」`).toBeTruthy()
    return row!.querySelector<HTMLInputElement>('input[type="checkbox"]')!
  }

  it('持点展示部门多选树: 勾选追加并随保存提交 reportDeptIds', async () => {
    const role = SYS_ROLES.find((r) => r.code === 'pm')!
    role.points = [...role.points, 'act:report.dept']
    role.reportDeptIds = ['10']
    const el = await mountPanel(role)
    expect(el.textContent).toContain('工作汇报部门范围')
    expect(el.textContent).toContain('已选 2 个节点（含下级）')
    expect(el.textContent).toContain('研发组')
    expect(el.textContent).not.toContain('已停用组')
    findRowCheckbox(el, '市场部').click()
    await flush()
    expect(el.textContent).toContain('已选 3 个节点（含下级）')
    clickButton(el, '保存')
    await flush()
    expect(role.reportDeptIds).toEqual(['10', '20'])
    expect(role.points).toContain('act:report.dept')
  })

  it('点击部门自动勾选下级部门, 保存只留最上层根节点', async () => {
    const role = SYS_ROLES.find((r) => r.code === 'pm')!
    role.points = [...role.points, 'act:report.dept']
    role.reportDeptIds = []
    const el = await mountPanel(role)
    findRowCheckbox(el, '技术部').click()
    await flush()
    expect(el.textContent).toContain('已选 2 个节点（含下级）')
    expect(findRowCheckbox(el, '研发组').checked).toBe(true)
    clickButton(el, '保存')
    await flush()
    expect(role.reportDeptIds).toEqual(['10'])
  })

  it('取消勾选权限点: 部门树收起, 保存不提交部门范围 (后端保留配置)', async () => {
    const role = SYS_ROLES.find((r) => r.code === 'pm')!
    role.points = [...role.points, 'act:report.dept']
    role.reportDeptIds = ['10']
    const el = await mountPanel(role)
    const pointRow = [...el.querySelectorAll<HTMLElement>('label')]
      .find((l) => l.textContent?.includes('查看部门工作汇报'))
    expect(pointRow).toBeTruthy()
    pointRow!.querySelector<HTMLInputElement>('input[type="checkbox"]')!.click()
    await flush()
    expect(el.textContent).not.toContain('工作汇报部门范围')
    clickButton(el, '保存')
    await flush()
    expect(role.points).not.toContain('act:report.dept')
    expect(role.reportDeptIds).toEqual(['10'])
  })

  it('子角色继承父部门点与范围: 父节点只读展示, 保存只提交自选部门', async () => {
    const parent = SYS_ROLES.find((r) => r.code === 'employee')!
    const child = SYS_ROLES.find((r) => r.parent === 'employee')!
    parent.points = [...parent.points, 'act:report.dept']
    parent.reportDeptIds = ['10']
    child.reportDeptIds = ['20']
    child.points = child.points.filter((p) => p !== 'act:report.dept')
    const el = await mountPanel(child)
    expect(el.textContent).toContain('继承自「员工」（只读叠加）')
    const inherited = [...el.querySelectorAll<HTMLElement>('label')]
      .find((l) => l.textContent?.includes('技术部') && !!l.querySelector('input[disabled]'))
    expect(inherited).toBeTruthy()
    expect(findRowCheckbox(el, '市场部').checked).toBe(true)
    expect(findRowCheckbox(el, '技术部').checked).toBe(false)
    clickButton(el, '保存')
    await flush()
    expect(child.reportDeptIds).toEqual(['20'])
    expect(parent.reportDeptIds).toEqual(['10'])
    expect(child.points).not.toContain('act:report.dept')
  })

  it('admin 角色: 部门范围锁为全部部门文案, 树不渲染', async () => {
    const admin = SYS_ROLES.find((r) => r.code === 'admin')!
    admin.points = [...admin.points, 'act:report.dept']
    const el = await mountPanel(admin)
    expect(el.textContent).toContain('管理员视为全部部门，无需配置。')
    expect(el.textContent).not.toContain('研发组')
  })
})
