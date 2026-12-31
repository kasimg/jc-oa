// @vitest-environment jsdom
// 假期余额多选员工行为钉 (2026-12-25):
// ① 顶部「分配额度」(editRow 空) 员工选择为 MultiSelect 多选, 仅列在职, 保存走 saveAttendanceBalances 批次端;
// ② 行级预填/编辑仍为单选 OaSelect, 保存走单笔 saveAttendanceBalance;
// ③ 手动调整弹窗员工选择为 MultiSelect 多选, 保存走 adjustLeaveBalances。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
vi.mock('@/data/attendance', async (importOriginal) => {
  const mod = await importOriginal<typeof import('@/data/attendance')>()
  return {
    ...mod,
    loadAttendanceEmployees: vi.fn().mockResolvedValue(undefined),
    saveAttendanceBalance: vi.fn().mockResolvedValue(undefined),
  }
})
vi.mock('@/data/attendanceBalanceBatch', async (importOriginal) => {
  const mod = await importOriginal<typeof import('@/data/attendanceBalanceBatch')>()
  return { ...mod, saveAttendanceBalances: vi.fn().mockResolvedValue(undefined) }
})
vi.mock('@/data/leave', async (importOriginal) => {
  const mod = await importOriginal<typeof import('@/data/leave')>()
  return {
    ...mod,
    loadLeaveTypes: vi.fn().mockResolvedValue(undefined),
    adjustLeaveBalances: vi.fn().mockResolvedValue(undefined),
  }
})

import { createApp, h, nextTick, ref } from 'vue'
import type { App, Ref } from 'vue'
import { createPinia } from 'pinia'
import AttendanceBalanceModal from '@/components/AttendanceBalanceModal.vue'
import AttendanceBalanceAdjustModal from '@/components/AttendanceBalanceAdjustModal.vue'
import { vOaTip } from '@/components/oaTip'
import { ATT_EMPLOYEES, saveAttendanceBalance, type AttendanceBalanceRow } from '@/data/attendance'
import { saveAttendanceBalances } from '@/data/attendanceBalanceBatch'
import { ATT_LEAVE_TYPES, adjustLeaveBalances } from '@/data/leave'
import { clearToasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'
import { todayText } from '@/utils/format'

const saveBatchMock = vi.mocked(saveAttendanceBalances)
const saveSingleMock = vi.mocked(saveAttendanceBalance)
const adjustBatchMock = vi.mocked(adjustLeaveBalances)

async function settle(): Promise<void> {
  await flushPromises()
  await nextTick()
  await nextTick()
}

function employee(id: string, name: string, workStatus: number): typeof ATT_EMPLOYEES[number] {
  return { id, name, departmentId: '10', departmentName: '技术部', workStatus }
}

async function selectMultiEmployees(el: HTMLElement, names: string[]): Promise<string[]> {
  const ppk = el.querySelector('.ppk')
  ppk?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await nextTick()
  const popId = ppk?.getAttribute('aria-controls')
  const pop = (popId ? document.getElementById(popId) : null) ?? document.body.querySelector('.oa-pop') ?? el
  const labels = [...pop.querySelectorAll<HTMLElement>('.oa-opt')]
    .map((o) => o.textContent?.trim() ?? '')
  for (const name of names) {
    const opt = [...pop.querySelectorAll<HTMLElement>('.oa-opt')]
      .find((o) => o.textContent?.includes(name))
    if (!opt) throw new Error(`找不到员工候选 ${name}`)
    opt.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true }))
    await nextTick()
  }
  return labels
}

interface Mounted { el: HTMLElement; app: App; open: Ref<boolean> }

async function mountModal(component: unknown, props: Record<string, unknown> = {}): Promise<Mounted> {
  const open = ref(false)
  const pinia = createPinia()
  const app = createApp({
    render: () => h(component as never, {
      open: open.value,
      ...props,
      'onUpdate:open': (v: boolean) => { open.value = v },
    }),
  })
  app.use(pinia)
  app.directive('oaTip', vOaTip)
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  open.value = true
  await settle()
  return { el, app, open }
}

describe('假期余额多选员工', () => {
  beforeEach(() => {
    ATT_EMPLOYEES.splice(0, ATT_EMPLOYEES.length,
      employee('e1', '张三', 1), employee('e2', '李四', 2), employee('e3', '已离职', 4))
    ATT_LEAVE_TYPES.splice(0, ATT_LEAVE_TYPES.length)
    saveBatchMock.mockClear()
    saveSingleMock.mockClear()
    adjustBatchMock.mockClear()
    clearToasts()
  })

  afterEach(() => {
    document.body.innerHTML = ''
    ATT_EMPLOYEES.splice(0, ATT_EMPLOYEES.length)
    ATT_LEAVE_TYPES.splice(0, ATT_LEAVE_TYPES.length)
  })

  it('分配额度按钮: 员工多选 (仅在职), 多选后一次批量提交', async () => {
    const { el, app, open } = await mountModal(AttendanceBalanceModal)
    expect(el.querySelector('.ppk')).not.toBeNull()
    const labels = await selectMultiEmployees(el, ['张三', '李四'])
    expect(labels).toContain('张三')
    expect(labels).not.toContain('已离职') // 候选只列在职
    const daysInp = el.querySelector<HTMLInputElement>('input[type="number"][max="366"]')
    if (!daysInp) throw new Error('找不到授予天数输入框')
    daysInp.value = '5'
    daysInp.dispatchEvent(new Event('input', { bubbles: true }))
    await nextTick()
    const btn = [...el.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('保存'))
    btn?.click()
    await settle()
    expect(saveBatchMock).toHaveBeenCalledTimes(1)
    expect(saveBatchMock.mock.calls[0]?.[0]).toMatchObject({
      employeeIds: ['e1', 'e2'], leaveType: 5, year: todayText().slice(0, 4),
      grantedDays: 5,
    })
    expect(saveSingleMock).not.toHaveBeenCalled()
    expect(open.value).toBe(false)
    app.unmount()
  })

  it('行级预填/编辑: 员工保持单选, 走单笔保存', async () => {
    const row: AttendanceBalanceRow = {
      id: '', employeeId: 'e1', employeeName: '张三', leaveType: 5, leaveTypeText: '年假',
      statYear: 2026, grantedDays: 0, usedDays: 0, remainingDays: 0, remark: '',
    }
    const { el, app } = await mountModal(AttendanceBalanceModal, { editRow: row })
    expect(el.querySelector('.ppk')).toBeNull()
    const btn = [...el.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('保存'))
    btn?.click()
    await settle()
    expect(saveSingleMock).toHaveBeenCalledTimes(1)
    expect(saveSingleMock.mock.calls[0]?.[0]).toMatchObject({ employeeId: 'e1', leaveType: 5 })
    expect(saveBatchMock).not.toHaveBeenCalled()
    app.unmount()
  })

  it('手动调整按钮: 员工多选, 填原因后一次批量提交', async () => {
    const { el, app, open } = await mountModal(AttendanceBalanceAdjustModal)
    expect(el.querySelector('.ppk')).not.toBeNull()
    await selectMultiEmployees(el, ['张三', '李四'])
    const ta = el.querySelector<HTMLTextAreaElement>('textarea')
    if (!ta) throw new Error('找不到调整原因输入框')
    ta.value = '批量补贴'
    ta.dispatchEvent(new Event('input', { bubbles: true }))
    await nextTick()
    const btn = [...el.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('确认调整'))
    btn?.click()
    await settle()
    expect(adjustBatchMock).toHaveBeenCalledTimes(1)
    expect(adjustBatchMock.mock.calls[0]?.[0]).toMatchObject({
      employeeIds: ['e1', 'e2'], leaveType: 5, statYear: todayText().slice(0, 4),
      action: 1, days: 1, remark: '批量补贴',
    })
    expect(open.value).toBe(false)
    app.unmount()
  })
})