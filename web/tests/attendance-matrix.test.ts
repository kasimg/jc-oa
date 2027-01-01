// 刀 E 考勤人×日矩阵 · 组件行为钉 (I2 测行为): ① OaEditableCell select 编辑器 (点格开原生
// select / 显示折 label / 提交值收码 / 锁态不进编辑 / dirty 检查); ② OaTable editable 列
// options 配置即 select 编辑器 + cell-editable 格内定制槽透传; ③ AttendanceMatrixPanel
// 平铺渲染 / 封账锁灰 / ▲调整标记 / 排班制班次徽标与换班弹窗入口。
// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, reactive } from 'vue'
import type { Component, VNode } from 'vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

/** 矩阵台账 mock (factory 自包含, 测试经 mock 模块 import 断言; 两行: 排班制可换班行 / 封账锁行) */
vi.mock('@/data/attendanceMatrix', () => {
  const MATRIX_ROWS = reactive([
    {
      employeeId: '7', empName: '甲', groupId: '1', groupName: '排班组', attendanceType: 2,
      locked: false,
      days: [
        { date: '2026-11-02', status: 1, statusText: '正常', adjustValue: null, adjustValueText: '', shiftId: '3', shiftName: '早班' },
        { date: '2026-11-03', status: 5, statusText: '旷工', adjustValue: 3, adjustValueText: '免计正常', shiftId: '3', shiftName: '早班' },
        { date: '2026-11-04', status: null, statusText: '', adjustValue: null, adjustValueText: '', shiftId: '', shiftName: '' },
      ],
    },
    {
      employeeId: '8', empName: '乙', groupId: '2', groupName: '固定班', attendanceType: 1,
      locked: true,
      days: [
        { date: '2026-11-02', status: 2, statusText: '迟到', adjustValue: null, adjustValueText: '', shiftId: '', shiftName: '' },
        { date: '2026-11-03', status: 1, statusText: '正常', adjustValue: null, adjustValueText: '', shiftId: '', shiftName: '' },
        { date: '2026-11-04', status: null, statusText: '', adjustValue: null, adjustValueText: '', shiftId: '', shiftName: '' },
      ],
    },
  ])
  return {
    ATT_MATRIX: MATRIX_ROWS,
    loadAttendanceMatrix: vi.fn(() => Promise.resolve()),
    fetchAttendanceAdjustLogs: vi.fn(() => Promise.resolve([
      { id: '9', adjustValue: 3, adjustValueText: '免计正常', derivedStatus: 5, derivedStatusText: '旷工',
        reason: '入职当日录入延迟', source: 1, sourceText: '矩阵手改', createdAt: '2026-11-12 10:00:00' },
    ])),
    setAttendanceDayAdjust: vi.fn(() => Promise.resolve()),
    setAttendanceDayShift: vi.fn(() => Promise.resolve()),
  }
})

vi.mock('@/data/attendance', () => ({
  ATT_GROUP_OPTIONS: [{ id: '9', name: '排班组', attendanceType: 2, enabled: true, memberCount: 2 }],
  loadAttendanceGroupOptions: vi.fn(async () => {}),
  dailyStatusCellBg: () => '',
}))

vi.mock('@/data/attendanceconfig', () => ({
  SHIFT_OPTIONS: [{ id: '3', name: '早班', span: '', cardStart: '', cardEnd: '', workHours: 8 }],
  loadShiftOptions: vi.fn(async () => {}),
}))

vi.mock('@/composables/useKeepAliveRefresh', () => ({
  useKeepAliveRefresh: vi.fn(),
}))

import OaEditableCell from '@/components/OaEditableCell.vue'
import type { OaCellOption } from '@/components/OaEditableCell.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import AttendanceMatrixPanel from '@/components/AttendanceMatrixPanel.vue'
import { fetchAttendanceAdjustLogs, loadAttendanceMatrix } from '@/data/attendanceMatrix'

const OPTIONS: OaCellOption[] = [
  { v: '1', t: '出差' },
  { v: '3', t: '免计正常' },
  { v: '4', t: '缺勤' },
]

const flush = async (): Promise<void> => {
  await Promise.resolve()
  await nextTick()
  await nextTick()
}

function mountCell(props: {
  value: string | number
  type?: 'text' | 'select'
  options?: OaCellOption[]
  locked?: boolean
  onSave: (v: string | number) => Promise<void>
}): { host: HTMLElement; unmount: () => void } {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const Shell = defineComponent(() => () => h(OaEditableCell as Component, props))
  const app = createApp(Shell)
  app.mount(host)
  return { host, unmount: () => app.unmount() }
}

function mountPanel(): { host: HTMLElement; unmount: () => void } {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp(AttendanceMatrixPanel as Component)
  app.mount(host)
  return { host, unmount: () => app.unmount() }
}

describe('OaEditableCell select 编辑器 (刀 E)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
    vi.clearAllMocks()
  })

  it('display 态按值折 label; 点格开原生 select (options 渲染); change 提交收 String 码', async () => {
    const saved: (string | number)[] = []
    const m = mountCell({ value: 3, type: 'select', options: OPTIONS, onSave: async (v) => { saved.push(v) } })
    const cell = m.host.querySelector('.oa-ecell')!
    expect(cell.textContent).toContain('免计正常') // 显示折 label 而非裸码
    cell.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await flush()
    const sel = m.host.querySelector<HTMLSelectElement>('.oa-ecell-sel')
    expect(sel).not.toBeNull()
    expect([...sel!.options].map((o) => o.textContent?.trim())).toEqual(['出差', '免计正常', '缺勤'])
    sel!.value = '4'
    sel!.dispatchEvent(new Event('change'))
    await flush()
    expect(saved).toEqual(['4']) // 提交值 = String 码, 宿主折数字
  })

  it('锁态点格不进编辑', async () => {
    const m = mountCell({ value: 3, type: 'select', options: OPTIONS, locked: true, onSave: async () => {} })
    m.host.querySelector('.oa-ecell')!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await flush()
    expect(m.host.querySelector('.oa-ecell-sel')).toBeNull()
    expect(m.host.querySelector('.oa-ecell')!.classList.contains('locked')).toBe(true)
  })

  it('值变更才提交 (dirty 检查), 选回原值不发保存', async () => {
    const onSave = vi.fn(async () => {})
    const m = mountCell({ value: 3, type: 'select', options: OPTIONS, onSave })
    const cell = m.host.querySelector('.oa-ecell')!
    cell.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await flush()
    const sel = m.host.querySelector<HTMLSelectElement>('.oa-ecell-sel')!
    sel!.value = '3' // 选回原值
    sel!.dispatchEvent(new Event('change'))
    await flush()
    expect(onSave).not.toHaveBeenCalled()
  })
})

describe('OaTable editable 列 select 配置与格内定制槽 (刀 E)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  function mountTable(): { host: HTMLElement; saves: string[]; unmount: () => void } {
    const host = document.createElement('div')
    document.body.appendChild(host)
    const saves: string[] = []
    const cols: OaCol<{ id: string; d: string }>[] = [
      { key: 'id', title: '员工', frozen: true },
      {
        key: 'd', title: '2', type: 'editable', width: 'w-12',
        options: () => OPTIONS,
        onSave: (_row, _col, v) => { saves.push(String(v)); return Promise.resolve() },
      },
    ]
    const page = { value: 1 }
    const pageSize = { value: 20 }
    const Shell = defineComponent(() => () => h(OaTable as Component, {
      cols,
      rows: [{ id: '7', d: '3' }],
      page: page.value,
      pageSize: pageSize.value,
      'onUpdate:page': (v: number) => { page.value = v },
      'onUpdate:pageSize': (v: number) => { pageSize.value = v },
    }, {
      'cell-editable': ((p: { row: { id: string } }) =>
        h('span', { class: 'shift-badge' }, `徽${p.row.id}`)) as unknown as (p: unknown) => VNode,
    }))
    const app = createApp(Shell)
    app.mount(host)
    return { host, saves, unmount: () => app.unmount() }
  }

  it('options 配置即 select 编辑器 (display 折 label); cell-editable 槽渲染格内定制 (班次徽标)', async () => {
    const m = mountTable()
    const cell = m.host.querySelector('.oa-ecell')!
    expect(cell.textContent).toContain('免计正常') // value=3 折 label
    expect(m.host.querySelector('.shift-badge')).not.toBeNull() // 默认槽透传 (动态列唯一定制通道)
    cell.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await flush()
    const sel = m.host.querySelector<HTMLSelectElement>('.oa-ecell-sel')!
    sel.value = '1'
    sel.dispatchEvent(new Event('change'))
    await flush()
    expect(m.saves).toEqual(['1'])
  })
})

describe('AttendanceMatrixPanel 人×日矩阵', () => {
  afterEach(() => {
    document.body.innerHTML = ''
    vi.clearAllMocks()
  })

  it('挂载即按当月拉矩阵; 首列冻结 + 逐日列 + 平铺行渲染 (贴片格显调整文案)', async () => {
    const m = mountPanel()
    await flush()
    expect(loadAttendanceMatrix).toHaveBeenCalled()
    const ths = [...m.host.querySelectorAll('thead th')].map((t) => t.textContent?.trim())
    expect(ths[0]).toBe('员工')
    expect(ths).toContain('2') // 2026-11-02 → 列头日号
    const firstRow = m.host.querySelector('tbody tr')!
    expect(firstRow.textContent).toContain('甲')
    expect(firstRow.textContent).toContain('免计正常') // 贴片格显示调整值文案
  })

  it('▲调整标记只挂贴片格; 排班制格徽标可点开换班弹窗', async () => {
    const m = mountPanel()
    await flush()
    const bodyRows = [...m.host.querySelectorAll('tbody tr')]
    const rowA = bodyRows[0]!
    // 行甲 11-03 有贴片 (▲), 其余格无; ▲ 浮层点开走 fetchAttendanceAdjustLogs 懒加载
    expect(rowA.querySelectorAll('.oa-ecell-hist')).toHaveLength(1)
    rowA.querySelector<HTMLButtonElement>('.oa-ecell-hist')!.click()
    await flush()
    expect(fetchAttendanceAdjustLogs).toHaveBeenCalledWith('7', '2026-11-03')
    // 排班制徽标钮 (甲 attendanceType=2)
    const badge = rowA.querySelector<HTMLButtonElement>('button.badge')!
    expect(badge.textContent?.trim()).toBe('早班') // 班次名前两字
    badge.click()
    await flush()
    expect(document.body.textContent).toContain('设班 — 甲') // 换班弹窗 (adjustGate 通道)
  })

  it('封账月全格锁灰: locked 行不进编辑; 固定班行无徽标钮', async () => {
    const m = mountPanel()
    await flush()
    const rowB = [...m.host.querySelectorAll('tbody tr')][1]!
    const cell = rowB.querySelector('.oa-ecell')!
    expect(cell.classList.contains('locked')).toBe(true)
    cell.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await flush()
    expect(rowB.querySelectorAll('.oa-ecell-sel')).toHaveLength(0)
    // 固定班行 (attendanceType=1) 无徽标钮 (乙的行无排班 → 无徽标)
    expect(rowB.querySelector('button.badge')).toBeNull()
  })
})
