// @vitest-environment jsdom
// 年假方案适用范围 (2026-12-24) 行为钉:
// ① 仅假种=年假显示部门(含下级)/角色/员工三维, 完整组织树 (持编辑权限即全量), 新增默认全空 = 全员;
// ② 勾部门级联勾子部门并收窄角色/员工候选, 选角色再收窄员工候选;
// ③ 编辑年假方案回填原值并把父部门展开勾选可见子树, 停用角色丢弃;
// ④ 切到非年假隐藏并清空, 切回年假默认全空; 保存随同一请求带三维。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
vi.mock('@/data/leave', async (importOriginal) => {
  const mod = await importOriginal<typeof import('@/data/leave')>()
  return { ...mod, saveLeaveSchema: vi.fn() }
})

import { createApp, h, nextTick, ref } from 'vue'
import type { App, Ref } from 'vue'
import { createPinia } from 'pinia'
import type { Pinia } from 'pinia'
import AttendanceLeaveSchemaModal from '@/components/AttendanceLeaveSchemaModal.vue'
import { vOaTip } from '@/components/oaTip'
import {
  ATT_LEAVE_TYPES, saveLeaveSchema, type LeaveSchemaRow,
} from '@/data/leave'
import { KBFILE_ASSIGN_ROLES, KBFILE_USER_ROLES } from '@/data/kbfiles'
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

function schemaRow(overrides: Partial<LeaveSchemaRow> = {}): LeaveSchemaRow {
  return {
    id: '5', leaveType: 5, leaveTypeText: '年假', name: '年假方案', expiryMode: 1,
    expiryModeText: '自然年', autoGrant: true, seniorityTiers: [{ minYears: 1, days: 5 }],
    priority: 100, enabled: true,
    assign: { deptIds: [], userIds: [], roleIds: [] },
    ...overrides,
  }
}

function adopt(pinia: Pinia, id: string): void {
  useAuthStore(pinia).adopt({ user: id, name: id, role: '员工', id })
}

async function settle(): Promise<void> {
  await flushPromises()
  await nextTick()
  await nextTick()
}

const deptChecks = (el: HTMLElement): HTMLInputElement[] =>
  [...el.querySelectorAll<HTMLInputElement>('.dept-tree input[type="checkbox"]')]
const deptRowCheckbox = (el: HTMLElement, name: string): HTMLInputElement | null => {
  const row = [...el.querySelectorAll<HTMLElement>('.dt-row')]
    .find((r) => r.textContent?.includes(name))
  return row?.querySelector<HTMLInputElement>('input[type="checkbox"]') ?? null
}
const saveBtn = (el: HTMLElement): HTMLButtonElement | null =>
  [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.includes('保存')) ?? null

function popOf(shell: Element | null | undefined): Element | null {
  const id = shell?.getAttribute('aria-controls')
  return (id ? document.getElementById(id) : null) ?? shell?.querySelector('.oa-pop') ?? null
}

async function openMultiSelectOptions(el: HTMLElement, index: number): Promise<string[]> {
  const ppk = el.querySelectorAll('.ppk')[index]
  ppk?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await nextTick()
  const pop = popOf(ppk) ?? el
  return [...pop.querySelectorAll('.oa-opt')].map((o) => o.textContent?.trim() ?? '')
}

function pickMultiSelectOption(el: HTMLElement, label: string): void {
  const pop = document.body.querySelector('.oa-pop') ?? el
  const opt = [...pop.querySelectorAll<HTMLElement>('.oa-opt')]
    .find((o) => o.textContent?.includes(label))
  opt?.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true }))
}

interface MountedModal { el: HTMLElement; app: App; open: Ref<boolean> }

async function mountModal(opts: { editRow?: LeaveSchemaRow | null; accountId?: string } = {}): Promise<MountedModal> {
  const open = ref(false)
  const pinia = createPinia()
  const app = createApp({
    render: () => h(AttendanceLeaveSchemaModal, {
      open: open.value,
      editRow: opts.editRow ?? null,
      'onUpdate:open': (v: boolean) => { open.value = v },
    }),
  })
  app.use(pinia)
  adopt(pinia, opts.accountId ?? 'uTech')
  app.directive('oaTip', vOaTip)
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  open.value = true
  await settle()
  return { el, app, open }
}

async function chooseLeaveType(el: HTMLElement, label: string): Promise<void> {
  await pickOa({ element: el }, '.oas', label)
  await settle()
}

describe('假期方案弹窗 · 年假适用范围', () => {
  const saveMock = vi.mocked(saveLeaveSchema)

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
      { userId: 'uTech', roleIds: ['r1'] }, { userId: 'u1', roleIds: ['r1'] },
      { userId: 'u2', roleIds: ['r2'] }, { userId: 'u3', roleIds: ['r3'] },
      { userId: 'uHR', roleIds: [] }, { userId: 'uHRChild', roleIds: [] })
    ATT_LEAVE_TYPES.splice(0, ATT_LEAVE_TYPES.length)
    saveMock.mockReset()
    saveMock.mockResolvedValue(undefined)
    clearToasts()
  })

  afterEach(() => {
    document.body.innerHTML = ''
    localStorage.removeItem('oa-copy.session')
    ORG_DEPT_TREE.splice(0, ORG_DEPT_TREE.length)
    PERSON_ACCOUNTS.splice(0, PERSON_ACCOUNTS.length)
    KBFILE_ASSIGN_ROLES.splice(0, KBFILE_ASSIGN_ROLES.length)
    KBFILE_USER_ROLES.splice(0, KBFILE_USER_ROLES.length)
    ATT_LEAVE_TYPES.splice(0, ATT_LEAVE_TYPES.length)
  })

  it('新增年假: 显示适用范围, 完整组织树 (普通账号也全量), 部门默认全选', async () => {
    const { el, app } = await mountModal({ accountId: 'uTech' })
    expect(el.textContent).not.toContain('适用范围')
    await chooseLeaveType(el, '年假')
    expect(el.textContent).toContain('适用范围')
    expect(el.textContent).toContain('按部门（含下级）')
    expect(el.textContent).toContain('全部不选时全员适用')
    expect(el.textContent).toContain('技术部')
    expect(el.textContent).toContain('测试组')
    expect(el.textContent).toContain('人事部')
    expect(el.textContent).toContain('招聘组')
    expect(el.textContent).toContain('外部公司')
    const boxes = deptChecks(el)
    expect(boxes).toHaveLength(8)
    expect(boxes.every((b) => b.checked)).toBe(true)
    app.unmount()
  })

  it('切到非年假隐藏并清空, 切回年假默认全空; 保存随同一请求带三维', async () => {
    const row = schemaRow({
      assign: { deptIds: ['10'], userIds: ['u1'], roleIds: ['r1'] },
    })
    const { el, app } = await mountModal({ editRow: row })
    expect(deptChecks(el).filter((b) => b.checked)).toHaveLength(3)
    await chooseLeaveType(el, '事假')
    expect(el.textContent).not.toContain('适用范围')
    await chooseLeaveType(el, '年假')
    expect(el.textContent).toContain('适用范围')
    const boxes = deptChecks(el)
    expect(boxes.every((b) => !b.checked)).toBe(true)
    saveBtn(el)?.click()
    await settle()
    expect(saveMock).toHaveBeenCalledTimes(1)
    expect(saveMock.mock.calls[0]?.[0]).toMatchObject({
      id: '5', leaveType: 5, deptIds: [], userIds: [], roleIds: [],
    })
    app.unmount()
  })

  it('编辑年假: 回填原值并把父部门展开勾选可见子树, 停用角色丢弃', async () => {
    const row = schemaRow({
      id: '6',
      assign: { deptIds: ['10'], userIds: ['u2'], roleIds: ['r1', 'rClosed'] },
    })
    const { el, app } = await mountModal({ editRow: row })
    const boxes = deptChecks(el)
    expect(boxes.filter((b) => b.checked)).toHaveLength(3)
    expect(el.textContent).toContain('审核角色')
    expect(el.textContent).toContain('李四')
    saveBtn(el)?.click()
    await settle()
    expect(saveMock.mock.calls[0]?.[0]).toMatchObject({
      id: '6',
      deptIds: ['10', '101', '102'],
      roleIds: ['r1'],
      userIds: ['u2'],
    })
    app.unmount()
  })

  it('勾部门级联勾子部门并收窄角色/员工候选, 选角色再收窄员工候选; 保存带三维', async () => {
    const { el, app } = await mountModal({ accountId: 'uTech' })
    await chooseLeaveType(el, '年假')
    // 新增默认全选: 先清空 (取消集团子树 + 取消外部公司), 再勾技术部验证级联
    deptRowCheckbox(el, '集团')?.dispatchEvent(new Event('change', { bubbles: true }))
    await nextTick()
    deptRowCheckbox(el, '外部公司')?.dispatchEvent(new Event('change', { bubbles: true }))
    await nextTick()
    expect(deptChecks(el).every((b) => !b.checked)).toBe(true)
    deptRowCheckbox(el, '技术部')?.dispatchEvent(new Event('change', { bubbles: true }))
    await nextTick()
    await nextTick()
    const boxes = deptChecks(el)
    expect(boxes.filter((b) => b.checked)).toHaveLength(3)
    expect(deptRowCheckbox(el, '行政部')?.checked).toBe(false)

    const roleOpts = await openMultiSelectOptions(el, 0)
    expect(roleOpts).toContain('审核角色')
    expect(roleOpts).toContain('人事角色')
    expect(roleOpts).not.toContain('财务角色')
    pickMultiSelectOption(el, '审核角色')
    await nextTick()
    el.querySelector('.ppk-inp')?.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await nextTick()
    const userOpts = await openMultiSelectOptions(el, 1)
    expect(userOpts).toContain('技术经理')
    expect(userOpts).toContain('张三')
    expect(userOpts).not.toContain('王五')
    expect(userOpts).not.toContain('李四')

    const nameInp = el.querySelector<HTMLInputElement>('input[placeholder="如：年假标准方案"]')
    if (!nameInp) throw new Error('找不到方案名称输入框')
    nameInp.value = '年假标准方案'
    nameInp.dispatchEvent(new Event('input', { bubbles: true }))
    await nextTick()
    saveBtn(el)?.click()
    await settle()
    expect(saveMock).toHaveBeenCalledTimes(1)
    expect(saveMock.mock.calls[0]?.[0]).toMatchObject({
      leaveType: 5,
      name: '年假标准方案',
      deptIds: ['10', '101', '102'],
      roleIds: ['r1'],
      userIds: [],
    })
    app.unmount()
  })

  it('非年假: 分配员工默认多行、标签只显姓名; 切单行后保存的员工标识/日期/年度天数不变', async () => {
    const row = schemaRow({
      id: '9', leaveType: 3, leaveTypeText: '婚假', name: '婚假方案',
      expiryMode: 3, expiryModeText: '起止日期', autoGrant: false,
      seniorityTiers: [], employeeIds: ['u1', 'u2'], employeeNames: ['张三', '李四'],
      startDate: '2026-12-20', endDate: '2027-01-09',
      yearDays: [{ year: 2026, days: 5 }, { year: 2027, days: 2.5 }], daysTotal: 7.5,
    })
    const { el, app } = await mountModal({ editRow: row })
    const chipTexts = (): string[] => [...el.querySelectorAll<HTMLElement>('.ppk-chip')]
      .map((c) => (c.textContent ?? '').replace(/\s+/g, ''))
    expect(chipTexts()).toEqual(['张三×', '李四×'])
    const ppk = el.querySelector('.ppk')
    ppk?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    const modeBtns = (): HTMLButtonElement[] =>
      [...(popOf(ppk) ?? el).querySelectorAll<HTMLButtonElement>('.oa-pop-mode button')]
    expect(modeBtns()[1]?.getAttribute('aria-checked')).toBe('true')
    modeBtns()[0]?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(modeBtns()[0]?.getAttribute('aria-checked')).toBe('true')
    expect(popOf(ppk)).toBeTruthy()
    expect(chipTexts()).toEqual(['张三×', '李四×'])
    saveBtn(el)?.click()
    await settle()
    expect(saveMock).toHaveBeenCalledTimes(1)
    expect(saveMock.mock.calls[0]?.[0]).toMatchObject({
      id: '9', leaveType: 3,
      employeeIds: ['u1', 'u2'],
      startDate: '2026-12-20', endDate: '2027-01-09',
      yearDays: [{ year: 2026, days: 5 }, { year: 2027, days: 2.5 }],
    })
    app.unmount()
  })
})