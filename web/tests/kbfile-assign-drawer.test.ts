// @vitest-environment jsdom
// 规章制度分配抽屉 (2026-12-22 权限改造) 组件行为钉:
// ① 单行未分配 → 部门树只显上传人部门及下级且默认全选;
// ② 单行已分配 (三维任一非空) → 回填原值 (部门空保持空), 停用角色丢弃;
// ③ 批量 → 可见部门并集全选 + 覆盖提示;
// ④ 上传人无部门 → 树空不可分配, 保存禁用;
// ⑤ 部门勾选变化 → 自动剔除交集外角色/员工; 提示不出现旧「不选 = 全员可下载」词面。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { createApp, h, nextTick, ref } from 'vue'
import type { App, Ref } from 'vue'
import { createPinia } from 'pinia'
import KbFileAssignDrawer from '@/views/kbfiles/KbFileAssignDrawer.vue'
import { vOaTip } from '@/components/oaTip'
import { KBFILES, KBFILE_ASSIGN_ROLES, KBFILE_USER_ROLES, rowToKbFile } from '@/data/kbfiles'
import { ORG_DEPT_TREE, type OrgDeptNode } from '@/data/org'
import { PERSON_ACCOUNTS } from '@/data/personSource'
import { useAuthStore } from '@/stores/auth'

function dept(id: string, name: string, children: OrgDeptNode[] = []): OrgDeptNode {
  return {
    id, parentId: '', name, serialNo: id, code: id, category: 0, categoryName: '',
    status: 2, statusText: '', shortName: '', ability: '', description: '', remark: '',
    isVirtual: false, openDate: '', leaderName: '', branchLeaderName: '', sort: 0,
    childCount: children.length, children,
  }
}

function person(userId: string, deptId: string, nickname: string): typeof PERSON_ACCOUNTS[number] {
  return {
    employeeId: `e${userId}`, empName: nickname, departmentId: deptId,
    departmentName: '', userId, nickname, workStatus: 1, jobPositionId: '', jobPositionName: '',
  }
}

function row(id: string, deptId: string, assign: Partial<{ deptIds: string[], roleIds: string[], userIds: string[] }> = {}) {
  return rowToKbFile({
    id, title: `行${id}`, cat: '制度定稿', note: '', files: [], createdBy: '9',
    createdByDeptId: deptId, createdByName: '', createdByDeptName: '',
    assign: { deptIds: assign.deptIds ?? [], userIds: assign.userIds ?? [], roleIds: assign.roleIds ?? [] },
  })
}

interface Mounted { el: HTMLElement; app: App; open: Ref<boolean> }

async function mountDrawer(props: { assignIds: string[], batch?: boolean, admin?: boolean }): Promise<Mounted> {
  const open = ref(false)
  const pinia = createPinia()
  const app = createApp({
    render: () => h(KbFileAssignDrawer, {
      open: open.value,
      'onUpdate:open': (v: boolean) => { open.value = v },
      assignIds: props.assignIds,
      batch: props.batch === true,
    }),
  })
  app.use(pinia)
  if (props.admin) {
    useAuthStore(pinia).adopt({ user: 'admin', name: '管理员', role: '管理员', base: 'admin', menus: ['*'] })
  }
  app.directive('oaTip', vOaTip)
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  open.value = true
  for (let i = 0; i < 5; i++) await Promise.resolve()
  await nextTick()
  await nextTick()
  return { el, app, open }
}

const checks = (el: HTMLElement): HTMLInputElement[] =>
  [...el.querySelectorAll<HTMLInputElement>('input[type="checkbox"]')]
const saveBtn = (el: HTMLElement): HTMLButtonElement | null =>
  [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.includes('保存')) ?? null

function popOf(shell: Element | null | undefined): Element | null {
  const id = shell?.getAttribute('aria-controls')
  return (id ? document.getElementById(id) : null) ?? shell?.querySelector('.oa-pop') ?? null
}

/** 打开下拉框面板 (MultiSelect 根壳点击) 并返回选项词面 */
async function openMultiSelectOptions(el: HTMLElement, index: number): Promise<string[]> {
  const ppk = el.querySelectorAll('.ppk')[index]
  ppk?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await nextTick()
  const pop = popOf(ppk) ?? el
  return [...pop.querySelectorAll('.oa-opt')].map((o) => o.textContent?.trim() ?? '')
}

describe('规章制度分配抽屉', () => {
  beforeEach(() => {
    const leaf = dept('101', '测试组')
    const deep = dept('102', '研发组')
    const tech = dept('10', '技术部', [leaf, deep])
    const adminDept = dept('20', '行政部')
    ORG_DEPT_TREE.splice(0, ORG_DEPT_TREE.length, dept('1', '集团', [tech, adminDept]), dept('30', '外部公司'))
    PERSON_ACCOUNTS.splice(0, PERSON_ACCOUNTS.length,
      person('u1', '101', '张三'), person('u2', '20', '李四'), person('u3', '102', '王五'))
    KBFILE_ASSIGN_ROLES.splice(0, KBFILE_ASSIGN_ROLES.length,
      { id: 'r1', name: '审核角色' }, { id: 'r2', name: '财务角色' }, { id: 'r3', name: '人事角色' })
    KBFILE_USER_ROLES.splice(0, KBFILE_USER_ROLES.length,
      { userId: 'u1', roleIds: ['r1'] }, { userId: 'u2', roleIds: ['r2'] }, { userId: 'u3', roleIds: ['r3'] })
    KBFILES.splice(0, KBFILES.length)
  })

  afterEach(() => {
    document.body.innerHTML = ''
    localStorage.removeItem('oa-copy.session')
    ORG_DEPT_TREE.splice(0, ORG_DEPT_TREE.length)
    PERSON_ACCOUNTS.splice(0, PERSON_ACCOUNTS.length)
    KBFILE_ASSIGN_ROLES.splice(0, KBFILE_ASSIGN_ROLES.length)
    KBFILE_USER_ROLES.splice(0, KBFILE_USER_ROLES.length)
    KBFILES.splice(0, KBFILES.length)
  })

  it('单行未分配: 部门树只显上传人部门及下级并默认全选, 提示无旧「全员可下载」字样', async () => {
    KBFILES.push(row('1', '10'))
    const { el, app } = await mountDrawer({ assignIds: ['1'] })
    expect(el.textContent).toContain('技术部')
    expect(el.textContent).toContain('测试组')
    expect(el.textContent).not.toContain('行政部')
    expect(el.textContent).not.toContain('外部公司')
    const boxes = checks(el)
    expect(boxes.length).toBe(3) // 技术部 + 测试组 + 研发组
    expect(boxes.every((b) => b.checked)).toBe(true)
    expect(el.textContent).toContain('全部不选时仅上传人与管理员可见/可下载')
    expect(el.textContent).not.toContain('不选 = 全员可下载')
    // 非 admin 角色始终按所选部门内成员持有角色收窄: 技术部子树 = u1(r1) / u3(r3), 财务 r2 不在范围
    expect(await openMultiSelectOptions(el, 0)).toEqual(['审核角色', '人事角色'])
    app.unmount()
  })

  it('单行已分配 (只配角色): 回填原值, 部门保持空不自动全选; 停用角色丢弃', async () => {
    KBFILES.push(row('2', '10', { roleIds: ['r1', 'r-disabled'] }))
    const { el, app } = await mountDrawer({ assignIds: ['2'] })
    const boxes = checks(el)
    expect(boxes.length).toBe(3)
    expect(boxes.every((b) => !b.checked)).toBe(true)
    expect(el.textContent).toContain('审核角色')
    expect(saveBtn(el)?.disabled).toBe(false)
    app.unmount()
  })

  it('批量: 可见部门并集全选 + 覆写提示 (单条选中走批量同语义)', async () => {
    KBFILES.push(row('3', '10'), row('4', '20'))
    const { el, app } = await mountDrawer({ assignIds: ['3', '4'], batch: true })
    expect(el.textContent).toContain('将统一覆盖所选 2 份资料的分配')
    expect(el.textContent).toContain('技术部')
    expect(el.textContent).toContain('行政部')
    expect(el.textContent).not.toContain('外部公司')
    const boxes = checks(el)
    expect(boxes.length).toBe(4) // 技术部 + 测试组 + 研发组 + 行政部
    expect(boxes.every((b) => b.checked)).toBe(true)
    app.unmount()
  })

  it('上传人无部门: 树空不可分配, 保存禁用', async () => {
    KBFILES.push(row('5', ''))
    const { el, app } = await mountDrawer({ assignIds: ['5'] })
    expect(el.textContent).toContain('上传人未挂部门，暂无可选部门')
    expect(checks(el)).toHaveLength(0)
    expect(saveBtn(el)?.disabled).toBe(true)
    app.unmount()
  })

  it('选部门后角色联动收窄: 取消父部门连带取消子部门, 再勾子部门只留其范围内角色', async () => {
    KBFILES.push(row('10', '10'))
    const { el, app } = await mountDrawer({ assignIds: ['10'] })
    expect(await openMultiSelectOptions(el, 0)).toEqual(['审核角色', '人事角色'])
    // 关面板 → 取消「技术部」(连带取消测试组/研发组) → 勾「测试组」(101) → 角色只剩 r1
    el.querySelector('.ppk-inp')?.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await nextTick()
    checks(el)[0]!.dispatchEvent(new Event('change', { bubbles: true }))
    await nextTick()
    await nextTick()
    expect(checks(el).every((b) => !b.checked)).toBe(true)
    checks(el)[1]!.dispatchEvent(new Event('change', { bubbles: true }))
    await nextTick()
    await nextTick()
    expect(await openMultiSelectOptions(el, 0)).toEqual(['审核角色'])
    app.unmount()
  })

  it('勾选部门自动连带勾选全部子部门, 取消同理', async () => {
    KBFILES.push(row('12', '10', { roleIds: ['r1'] }))
    const { el, app } = await mountDrawer({ assignIds: ['12'] })
    expect(checks(el).every((b) => !b.checked)).toBe(true)
    checks(el)[0]!.dispatchEvent(new Event('change', { bubbles: true })) // 勾「技术部」
    await nextTick()
    await nextTick()
    expect(checks(el).every((b) => b.checked)).toBe(true)
    checks(el)[0]!.dispatchEvent(new Event('change', { bubbles: true })) // 取消「技术部」
    await nextTick()
    await nextTick()
    expect(checks(el).every((b) => !b.checked)).toBe(true)
    app.unmount()
  })

  it('选角色后员工联动收窄: 员工候选只留直接持有所选角色的员工', async () => {
    KBFILES.push(row('11', '10'))
    const { el, app } = await mountDrawer({ assignIds: ['11'] })
    // 默认部门全选可见子树 (技术部): 无角色筛选时员工候选含 张三 (101) 与 王五 (102)
    const before = await openMultiSelectOptions(el, 1)
    expect(before.some((t) => t.includes('张三'))).toBe(true)
    expect(before.some((t) => t.includes('王五'))).toBe(true)
    expect(before.some((t) => t.includes('李四'))).toBe(false)
    // 关员工面板 → 选角色「审核角色」→ 员工候选只剩直接持有 r1 的张三 (王五无角色被剔除)
    el.querySelectorAll('.ppk-inp')[1]?.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await nextTick()
    await openMultiSelectOptions(el, 0)
    const rolePop = popOf(el.querySelectorAll('.ppk')[0]) ?? el
    const opt = [...rolePop.querySelectorAll('.oa-opt')].find((o) => o.textContent?.trim() === '审核角色')
    opt?.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true }))
    await nextTick()
    el.querySelectorAll('.ppk-inp')[0]?.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await nextTick()
    const after = await openMultiSelectOptions(el, 1)
    expect(after.some((t) => t.includes('张三'))).toBe(true)
    expect(after.some((t) => t.includes('王五'))).toBe(false)
    app.unmount()
  })

  it('admin 会话: 批量分配部门树显示完整组织树 (不按上传人裁剪)', async () => {
    KBFILES.push(row('7', ''), row('8', '20'))
    const { el, app } = await mountDrawer({ assignIds: ['7', '8'], batch: true, admin: true })
    expect(el.textContent).toContain('将统一覆盖所选 2 份资料的分配')
    expect(el.textContent).toContain('集团')
    expect(el.textContent).toContain('外部公司')
    const boxes = checks(el)
    expect(boxes.length).toBe(6) // 集团 + 技术部 + 测试组 + 研发组 + 行政部 + 外部公司
    expect(boxes.every((b) => b.checked)).toBe(true)
    expect(saveBtn(el)?.disabled).toBe(false)
    // admin: 角色候选 = 全部启用角色 (不受部门/员工联动收窄)
    expect(await openMultiSelectOptions(el, 0)).toEqual(['审核角色', '财务角色', '人事角色'])
    app.unmount()
  })

  it('已分配父部门回显: 子部门默认勾选; 取消子部门自动剔除范围外角色/员工', async () => {
    KBFILES.push(row('6', '10', { deptIds: ['10'], roleIds: ['r1'], userIds: ['u2'] }))
    const { el, app } = await mountDrawer({ assignIds: ['6'] })
    expect(checks(el).every((b) => b.checked)).toBe(true) // 只存父部门 10 → 子部门 101/102 默认一并勾选
    expect(el.textContent).toContain('审核角色')
    expect(el.textContent).toContain('李四') // 回填保留历史已选 (虽不在当前部门子树)
    // 取消「研发组」(102) 触发部门变化: 父「技术部」随之取消, 作用域只剩测试组(101) → 行政部的 u2 被自动剔除
    checks(el)[2]!.dispatchEvent(new Event('change', { bubbles: true }))
    await nextTick()
    await nextTick()
    expect(el.textContent).toContain('审核角色')
    expect(el.textContent).not.toContain('李四')
    app.unmount()
  })
})