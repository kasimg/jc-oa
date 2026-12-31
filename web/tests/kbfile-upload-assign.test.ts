// @vitest-environment jsdom
// 规章制度上传/编辑内嵌分配 (2026-12-23) 行为钉:
// ① 附件下方常驻三维分配区, 新增默认可见部门全选 (含子部门), 普通账号按登录人部门子树裁剪;
// ② 点击保存先 save 再自动 assign; 分配失败保留已保存行/抽屉不关, 重试按同 id 不重复建行;
// ③ 编辑已分配行回填原值并把父部门展开到可见子树; 编辑未分配行保持三维全空;
// ④ 当前账号无部门仍可保存上传 (显示「当前账号未挂部门」, 三维空保存);
// ⑤ 总部人事部 (根节点直属人事部整棵子树) 看完整组织树 (上传表单 + 分配抽屉), admin/普通账号口径不变。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
vi.mock('@/data/kbfiles', async (importOriginal) => {
  const mod = await importOriginal<typeof import('@/data/kbfiles')>()
  return { ...mod, saveKbFile: vi.fn(), assignKbFile: vi.fn() }
})

import { createApp, h, nextTick, ref } from 'vue'
import type { App, Ref } from 'vue'
import { createPinia } from 'pinia'
import type { Pinia } from 'pinia'
import KbFileFormDrawer from '@/views/kbfiles/KbFileFormDrawer.vue'
import KbFileAssignDrawer from '@/views/kbfiles/KbFileAssignDrawer.vue'
import { vOaTip } from '@/components/oaTip'
import {
  KBFILES, KBFILE_ASSIGN_ROLES, KBFILE_USER_ROLES,
  assignKbFile, isHqHrDept, kbVisibleDeptNodes, rowToKbFile, saveKbFile,
} from '@/data/kbfiles'
import { ORG_DEPT_TREE, type OrgDeptNode } from '@/data/org'
import { PERSON_ACCOUNTS } from '@/data/personSource'
import { useAuthStore } from '@/stores/auth'
import { clearToasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'
import { pickOa } from './helpers/oa-select'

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

function adopt(pinia: Pinia, id: string): void {
  useAuthStore(pinia).adopt({ user: id, name: id, role: '员工', id })
}

async function settle(): Promise<void> {
  await flushPromises()
  await nextTick()
  await nextTick()
}

const checks = (el: HTMLElement): HTMLInputElement[] =>
  [...el.querySelectorAll<HTMLInputElement>('input[type="checkbox"]')]
const saveBtn = (el: HTMLElement): HTMLButtonElement | null =>
  [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.includes('保存')) ?? null

/** 打开下拉框面板 (MultiSelect 根壳点击) 并返回选项词面 */
async function openMultiSelectOptions(el: HTMLElement, index: number): Promise<string[]> {
  const ppk = el.querySelectorAll('.ppk')[index]
  ppk?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await nextTick()
  const popId = ppk?.getAttribute('aria-controls')
  const pop = (popId ? document.getElementById(popId) : null) ?? document.body.querySelector('.oa-pop') ?? el
  return [...pop.querySelectorAll('.oa-opt')].map((o) => o.textContent?.trim() ?? '')
}

interface MountedForm { el: HTMLElement; app: App; open: Ref<boolean> }

async function mountForm(opts: { editId?: string, accountId?: string } = {}): Promise<MountedForm> {
  const open = ref(false)
  const pinia = createPinia()
  const app = createApp({
    render: () => h(KbFileFormDrawer, {
      open: open.value,
      editId: opts.editId ?? '',
      'onUpdate:open': (v: boolean) => { open.value = v },
    }),
  })
  app.use(pinia)
  if (opts.accountId) adopt(pinia, opts.accountId)
  app.directive('oaTip', vOaTip)
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  open.value = true
  await settle()
  return { el, app, open }
}

async function fillRequired(el: HTMLElement): Promise<void> {
  const titleInp = el.querySelector<HTMLInputElement>('input[placeholder="如：2026 年差旅报销制度"]')
  if (!titleInp) throw new Error('找不到标题输入框')
  titleInp.value = '测试制度'
  titleInp.dispatchEvent(new Event('input', { bubbles: true }))
  await nextTick()
  await pickOa({ element: el }, '.oas', '制度定稿')
  await nextTick()
}

describe('规章制度上传/编辑内嵌分配', () => {
  const saveMock = vi.mocked(saveKbFile)
  const assignMock = vi.mocked(assignKbFile)

  beforeEach(() => {
    const leaf = dept('101', '测试组')
    const deep = dept('102', '研发组')
    const tech = dept('10', '技术部', [leaf, deep])
    const adminDept = dept('20', '行政部')
    const hrChild = dept('401', '招聘组')
    const hr = dept('40', '人事部', [hrChild])
    ORG_DEPT_TREE.splice(0, ORG_DEPT_TREE.length,
      dept('1', '集团', [tech, adminDept, hr]), dept('30', '外部公司'))
    PERSON_ACCOUNTS.splice(0, PERSON_ACCOUNTS.length,
      person('uTech', '10', '技术经理'), person('u1', '101', '张三'), person('u2', '20', '李四'),
      person('u3', '102', '王五'), person('uHR', '40', '人事专员'), person('uHRChild', '401', '招聘专员'))
    KBFILE_ASSIGN_ROLES.splice(0, KBFILE_ASSIGN_ROLES.length,
      { id: 'r1', name: '审核角色' }, { id: 'r2', name: '财务角色' }, { id: 'r3', name: '人事角色' })
    KBFILE_USER_ROLES.splice(0, KBFILE_USER_ROLES.length,
      { userId: 'u1', roleIds: ['r1'] }, { userId: 'u2', roleIds: ['r2'] }, { userId: 'u3', roleIds: ['r3'] })
    KBFILES.splice(0, KBFILES.length)
    saveMock.mockReset()
    assignMock.mockReset()
    clearToasts()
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

  it('新增上传: 附件下方出现分配区, 默认可见部门全选 (含子部门), 普通账号按登录人部门子树裁剪', async () => {
    const { el, app, open } = await mountForm({ accountId: 'uTech' })
    expect(open.value).toBe(true)
    expect(el.textContent).toContain('下载分配')
    expect(el.textContent).toContain('按部门（含下级）')
    expect(el.textContent).toContain('按角色')
    expect(el.textContent).toContain('按员工')
    expect(el.textContent).toContain('技术部')
    expect(el.textContent).toContain('测试组')
    expect(el.textContent).toContain('研发组')
    expect(el.textContent).not.toContain('行政部')
    expect(el.textContent).not.toContain('人事部')
    const boxes = checks(el)
    expect(boxes).toHaveLength(3)
    expect(boxes.every((b) => b.checked)).toBe(true)
    app.unmount()
  })

  it('新增上传: 点击保存先 save 再自动 assign 所选三维', async () => {
    saveMock.mockResolvedValue(row('100', '10'))
    assignMock.mockResolvedValue(row('100', '10', { deptIds: ['10', '101', '102'] }))
    const { el, app, open } = await mountForm({ accountId: 'uTech' })
    await fillRequired(el)
    saveBtn(el)?.click()
    await settle()
    expect(saveMock).toHaveBeenCalledTimes(1)
    expect(saveMock.mock.calls[0]?.[0]).toMatchObject({ id: '', title: '测试制度', cat: '制度定稿' })
    expect(assignMock).toHaveBeenCalledTimes(1)
    expect(assignMock.mock.calls[0]?.[0]).toEqual({
      id: '100', deptIds: ['10', '101', '102'], userIds: [], roleIds: [],
    })
    expect(saveMock.mock.invocationCallOrder[0]!).toBeLessThan(assignMock.mock.invocationCallOrder[0]!)
    expect(open.value).toBe(false)
    app.unmount()
  })

  it('分配失败: 保留已保存行/抽屉不关, 重试按同 id 更新不重复建行', async () => {
    saveMock.mockResolvedValue(row('200', '10'))
    assignMock.mockRejectedValueOnce(new Error('分配保存失败'))
    assignMock.mockResolvedValueOnce(row('200', '10', { deptIds: ['10', '101', '102'] }))
    const { el, app, open } = await mountForm({ accountId: 'uTech' })
    await fillRequired(el)
    saveBtn(el)?.click()
    await settle()
    expect(open.value).toBe(true)
    expect(el.textContent).toContain('分配保存失败')
    expect(saveMock).toHaveBeenCalledTimes(1)
    expect(assignMock).toHaveBeenCalledTimes(1)

    saveBtn(el)?.click()
    await settle()
    expect(saveMock).toHaveBeenCalledTimes(2)
    expect(saveMock.mock.calls[1]?.[0]).toMatchObject({ id: '200' })
    expect(assignMock).toHaveBeenCalledTimes(2)
    expect(open.value).toBe(false)
    app.unmount()
  })

  it('当前账号无部门: 显示当前账号未挂部门, 仍可保存上传 (三维空自动分配)', async () => {
    saveMock.mockResolvedValue(row('9', ''))
    assignMock.mockResolvedValue(row('9', ''))
    const { el, app, open } = await mountForm({ accountId: 'uNoDept' })
    expect(el.textContent).toContain('当前账号未挂部门，暂无可选部门')
    expect(checks(el)).toHaveLength(0)
    expect(saveBtn(el)?.disabled).toBe(false)
    await fillRequired(el)
    saveBtn(el)?.click()
    await settle()
    expect(saveMock).toHaveBeenCalledTimes(1)
    expect(assignMock.mock.calls[0]?.[0]).toEqual({ id: '9', deptIds: [], userIds: [], roleIds: [] })
    expect(open.value).toBe(false)
    app.unmount()
  })

  it('编辑已分配行: 父部门展开勾选可见子部门, 按上传人部门子树裁剪 (与编辑人部门无关)', async () => {
    KBFILES.push(row('300', '10', { deptIds: ['10'], roleIds: ['r1'], userIds: ['u2'] }))
    saveMock.mockResolvedValue(row('300', '10', { deptIds: ['10', '101', '102'], roleIds: ['r1'], userIds: ['u2'] }))
    assignMock.mockResolvedValue(row('300', '10', { deptIds: ['10', '101', '102'], roleIds: ['r1'], userIds: ['u2'] }))
    // 编辑人在行政部 (20), 但可见树按上传人部门 (技术部 10) 裁剪
    const { el, app, open } = await mountForm({ editId: '300', accountId: 'u2' })
    expect(el.textContent).toContain('技术部')
    expect(el.textContent).toContain('测试组')
    expect(el.textContent).not.toContain('行政部')
    const boxes = checks(el)
    expect(boxes).toHaveLength(3)
    expect(boxes.every((b) => b.checked)).toBe(true)
    expect(el.textContent).toContain('审核角色')
    expect(el.textContent).toContain('李四')
    saveBtn(el)?.click()
    await settle()
    expect(saveMock.mock.calls[0]?.[0]).toMatchObject({ id: '300' })
    expect(assignMock.mock.calls[0]?.[0]).toEqual({
      id: '300', deptIds: ['10', '101', '102'], userIds: ['u2'], roleIds: ['r1'],
    })
    expect(open.value).toBe(false)
    app.unmount()
  })

  it('编辑未分配行: 保持三维全空, 不自动勾选部门', async () => {
    KBFILES.push(row('301', '10'))
    saveMock.mockResolvedValue(row('301', '10'))
    assignMock.mockResolvedValue(row('301', '10'))
    const { el, app, open } = await mountForm({ editId: '301', accountId: 'uTech' })
    const boxes = checks(el)
    expect(boxes).toHaveLength(3)
    expect(boxes.every((b) => !b.checked)).toBe(true)
    saveBtn(el)?.click()
    await settle()
    expect(assignMock.mock.calls[0]?.[0]).toEqual({ id: '301', deptIds: [], userIds: [], roleIds: [] })
    expect(open.value).toBe(false)
    app.unmount()
  })

  it('总部人事部 (含其子部门员工): 新增上传表单看完整组织树并默认全选', async () => {
    expect(isHqHrDept('40')).toBe(true)
    expect(isHqHrDept('401')).toBe(true)
    expect(isHqHrDept('10')).toBe(false)
    expect(kbVisibleDeptNodes(['20'], { admin: false, hqHr: true })).toHaveLength(2)
    const { el, app } = await mountForm({ accountId: 'uHRChild' })
    expect(el.textContent).toContain('集团')
    expect(el.textContent).toContain('行政部')
    expect(el.textContent).toContain('外部公司')
    expect(el.textContent).toContain('招聘组')
    const boxes = checks(el)
    expect(boxes).toHaveLength(8) // 集团 + 技术部 + 测试组 + 研发组 + 行政部 + 人事部 + 招聘组 + 外部公司
    expect(boxes.every((b) => b.checked)).toBe(true)
    app.unmount()
  })

  it('总部人力资源部 (生产部门名): 与人事部同口径识别并看完整组织树', () => {
    const hr = dept('50', '人力资源部', [dept('501', '招聘组')])
    const nodes = [dept('1', '集团', [dept('10', '技术部'), hr]), dept('30', '外部公司')]
    expect(isHqHrDept('50', nodes)).toBe(true)
    expect(isHqHrDept('501', nodes)).toBe(true)
    expect(isHqHrDept('10', nodes)).toBe(false)
    expect(kbVisibleDeptNodes(['10'], { admin: false, hqHr: isHqHrDept('50', nodes) })).toHaveLength(2)
  })

  it('总部人事部: 新增上传部门全选时列全部启用角色, 取消部分部门后角色随部门收缩', async () => {
    KBFILE_ASSIGN_ROLES.push({ id: 'r4', name: '未分配角色' })
    const { el, app } = await mountForm({ accountId: 'uHR' })
    expect(el.textContent).toContain('下载分配')
    expect(await openMultiSelectOptions(el, 0)).toEqual(['审核角色', '财务角色', '人事角色', '未分配角色'])
    el.querySelector('.ppk-inp')?.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await nextTick()
    // 取消「外部公司」(第 8 个节点): 部门不再全选 → 未被任何部门成员持有的「未分配角色」收缩消失
    checks(el)[7]!.dispatchEvent(new Event('change', { bubbles: true }))
    await nextTick()
    await nextTick()
    expect(await openMultiSelectOptions(el, 0)).toEqual(['审核角色', '财务角色', '人事角色'])
    app.unmount()
  })

  it('总部人事部: 现有分配抽屉同样看完整组织树', async () => {
    KBFILES.push(row('400', '10'))
    const open = ref(false)
    const pinia = createPinia()
    const app = createApp({
      render: () => h(KbFileAssignDrawer, {
        open: open.value,
        'onUpdate:open': (v: boolean) => { open.value = v },
        assignIds: ['400'],
      }),
    })
    app.use(pinia)
    adopt(pinia, 'uHRChild')
    app.directive('oaTip', vOaTip)
    const el = document.createElement('div')
    document.body.appendChild(el)
    app.mount(el)
    open.value = true
    await settle()
    expect(el.textContent).toContain('行政部')
    expect(el.textContent).toContain('外部公司')
    const boxes = checks(el)
    expect(boxes).toHaveLength(8)
    expect(boxes.every((b) => b.checked)).toBe(true)
    app.unmount()
  })
})