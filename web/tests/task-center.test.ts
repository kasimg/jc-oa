// 任务中心 (2026-10-30): data 层判码 + 纯展示函数 + 两个抽屉的写反馈收口。
// 钉四件事:
//   ① 读轨: tab/status/keyword 拼参、行归一 (Long→字符串/缺键退化/reminders 非数组)、
//      rows=null 保持现值不清空、[] 合法清空、迟到响应丢弃、信封非 OK 挂 BOOT_ERRORS;
//   ② 写轨: 前端只拦「标题空 / 无人 / 超上限」三句人话, 其余吃后端原句; 写后按最近查询态重拉 (D4①);
//   ③ 抽屉写反馈只走 submitWithToast (A10), 视图层不自己拼 toast;
//   ④ (2026-10-31) 期望完成时间走 OaDateTimeField 统一控件, 提醒规则跟着时间走 (没时间加不了、清时间清规则、
//      从空选好自动补默认一条), 编辑回填经 dueAtInputFrom 归一成带秒线上形。
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

vi.mock('@/api/http', () => ({ get: vi.fn(), post: vi.fn() }))

import { get, post } from '@/api/http'
import { BOOT_ERRORS } from '@/data/helpers'
import {
  DEFAULT_REMINDER,
  TASK_ASSIGNEE_MAX,
  TASK_COUNTS,
  TASK_ROWS,
  TASK_STATES,
  TASK_VIEWS,
  batchText,
  completeTask,
  currentQuery,
  dispatchTask,
  dueAtInputFrom,
  dueMark,
  editTask,
  emptyDraft,
  focusIdOf,
  isRunning,
  loadTasks,
  priorityTone,
  reminderInputsFrom,
  reminderInputsOf,
  remindersOnDueChange,
  retractTask,
  rowOf,
  statusBadge,
  type TaskRow,
} from '@/data/task'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)

const ok = <T>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

/** 后端 TaskRowView 的最小实样 (多数字段留空由本测补齐) */
function raw(over: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    id: '7',
    title: '补录十月台账',
    description: '',
    priority: 1,
    priorityText: '普通',
    initiatorId: '1',
    initiatorName: '演示经理甲',
    assigneeId: '2',
    assigneeName: '梁婉',
    assigneeDept: '财务部',
    dueAt: '2026-11-02 23:59',
    status: 1,
    statusText: '进行中',
    completedAt: '',
    completeNote: '',
    retractedAt: '',
    retractReason: '',
    createdAt: '2026-10-30 09:00',
    overdue: false,
    dueSoon: false,
    self: false,
    batchNo: 'B1',
    batchTotal: 1,
    batchDone: 0,
    reminders: [],
    ...over,
  }
}

function page(rows: Record<string, unknown>[] | null, pending = 0): Record<string, unknown> {
  return {
    rows,
    hiddenColumns: [],
    counts: { pending, dueSoon: 0, overdue: 0 },
  }
}

/** 让 TaskRow 的必填键都齐的本地构造 (纯函数测用) */
function row(over: Partial<TaskRow> = {}): TaskRow {
  return rowOf(raw(over)) as TaskRow
}

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  getMock.mockResolvedValue(ok(page([], 0)))
  postMock.mockResolvedValue(ok({ rows: [] }))
  TASK_ROWS.splice(0)
  TASK_COUNTS.pending = 0
  TASK_COUNTS.dueSoon = 0
  TASK_COUNTS.overdue = 0
  delete BOOT_ERRORS.task
})

describe('rowOf 行归一', () => {
  it('Long 主键经 wire 变字符串; 缺键退化空串/0; batchTotal 缺省按 1', () => {
    const r = rowOf({ id: 42, title: 'a', batchTotal: 0 })
    expect(r.id).toBe('42')
    expect(r.title).toBe('a')
    expect(r.assigneeName).toBe('')
    expect(r.dueAt).toBe('')
    expect(r.priority).toBe(0)
    expect(r.batchTotal).toBe(1)
    expect(r.reminders).toEqual([])
  })

  it('布尔只看严格 true (后端 true / 字符串不发都只认真布尔)', () => {
    expect(rowOf(raw({ overdue: true, dueSoon: true, self: true }))).toMatchObject({
      overdue: true, dueSoon: true, self: true,
    })
    expect(rowOf(raw({ overdue: 'yes', dueSoon: 1, self: 'true' }))).toMatchObject({
      overdue: false, dueSoon: false, self: false,
    })
  })

  it('提醒行非数组退化 []; 行内字段同样归一', () => {
    expect(rowOf(raw({ reminders: null })).reminders).toEqual([])
    const r = rowOf(raw({
      reminders: [{ position: 1, positionText: '截止前', offsetValue: 1, offsetUnit: 3, offsetUnitText: '天', text: '截止前 1 天', fireAt: '2026-11-01 23:59', sent: true }],
    }))
    expect(r.reminders[0]).toMatchObject({ position: 1, text: '截止前 1 天', sent: true })
  })
})

describe('loadTasks 读轨', () => {
  it('拼参: tab 恒带, status/keyword 空则不传, 关键字去首尾空格', async () => {
    await loadTasks({ view: TASK_VIEWS.init, status: '', keyword: '  台账  ' })
    expect(getMock.mock.lastCall?.[0]).toBe('/tasks?tab=init&keyword=%E5%8F%B0%E8%B4%A6')
    await loadTasks({ view: TASK_VIEWS.all, status: '2', keyword: '' })
    expect(getMock.mock.lastCall?.[0]).toBe('/tasks?tab=all&status=2')
  })

  it('换水 + 统计卡跟随同一请求; 记录查询态供写后重拉', async () => {
    getMock.mockResolvedValueOnce(ok(page([raw({ id: '8' }), raw({ id: '9' })], 4)))
    await loadTasks({ view: TASK_VIEWS.recv, status: '1', keyword: '周报' })
    expect(TASK_ROWS.map((r) => r.id)).toEqual(['8', '9'])
    expect(TASK_COUNTS.pending).toBe(4)
    expect(currentQuery()).toEqual({ view: 'recv', status: '1', keyword: '周报' })
  })

  it('rows=null (供应商基线整键不发) 保持现值; rows=[] 是合法真空态照常清空', async () => {
    TASK_ROWS.splice(0, TASK_ROWS.length, row({ id: 'keep' }))
    TASK_COUNTS.pending = 3
    getMock.mockResolvedValueOnce(ok(page(null)))
    await loadTasks({ view: TASK_VIEWS.recv, status: '', keyword: '' })
    expect(TASK_ROWS.map((r) => r.id)).toEqual(['keep'])
    expect(TASK_COUNTS.pending).toBe(3)

    getMock.mockResolvedValueOnce(ok(page([])))
    await loadTasks({ view: TASK_VIEWS.recv, status: '', keyword: '' })
    expect(TASK_ROWS).toEqual([])
    expect(TASK_COUNTS.pending).toBe(0)
  })

  it('迟到响应丢弃: 先发的请求后回, 不许盖掉后发的结果', async () => {
    let releaseFirst: (v: unknown) => void = () => {}
    getMock.mockReturnValueOnce(new Promise((r) => { releaseFirst = r }) as never)
    getMock.mockResolvedValueOnce(ok(page([raw({ id: 'new' })], 5)))

    const stale = loadTasks({ view: TASK_VIEWS.recv, status: '', keyword: '' })
    await loadTasks({ view: TASK_VIEWS.init, status: '', keyword: '' })
    releaseFirst(ok(page([raw({ id: 'old' })], 99)))
    await stale

    expect(TASK_ROWS.map((r) => r.id)).toEqual(['new'])
    expect(TASK_COUNTS.pending).toBe(5)
  })

  it('信封非 OK / 网络错: 挂 BOOT_ERRORS 走 DataLoadBanner, 不回落假数据', async () => {
    TASK_ROWS.splice(0, TASK_ROWS.length, row({ id: 'hold' }))
    getMock.mockResolvedValueOnce({ code: 'TASK-1015', message: '没有查看全部任务的权限', data: null })
    await loadTasks({ view: TASK_VIEWS.all, status: '', keyword: '' })
    expect(BOOT_ERRORS.task).toContain('没有查看全部任务的权限')
    expect(TASK_ROWS.map((r) => r.id)).toEqual(['hold'])

    getMock.mockRejectedValueOnce(new Error('连不上服务器，请检查网络或稍后再试'))
    await loadTasks({ view: TASK_VIEWS.recv, status: '', keyword: '' })
    expect(BOOT_ERRORS.task).toContain('连不上服务器')
  })
})

describe('写轨: 前端先拦三句人话, 其余吃后端原句', () => {
  it('标题空 / 无人 / 超上限都在本地拦下, 一个请求都不发', async () => {
    await expect(dispatchTask({ ...emptyDraft(), title: '   ' })).rejects.toThrow('任务标题不能为空')
    await expect(dispatchTask({ ...emptyDraft(), title: '写周报' })).rejects.toThrow('请至少选择一个任务目标人')
    const ids = Array.from({ length: TASK_ASSIGNEE_MAX + 1 }, (_, i) => `u${i + 1}`)
    await expect(dispatchTask({ ...emptyDraft(), title: '写周报', assigneeIds: ids }))
      .rejects.toThrow(`单次下发最多 ${TASK_ASSIGNEE_MAX} 人`)
    expect(postMock).not.toHaveBeenCalled()
  })

  it('下发: 目标人去重去空、描述/截止空串不发、空提醒行丢掉', async () => {
    await dispatchTask({
      title: ' 写周报 ',
      description: '   ',
      priority: '2',
      dueAt: ' 2026-11-02 18:00 ',
      assigneeIds: [' u1 ', 'u1', '', 'u2'],
      reminders: [{ position: '1', value: '1', unit: '3' }, { position: '', value: '', unit: '' }],
    })
    expect(postMock).toHaveBeenCalledTimes(1)
    const [path, body] = postMock.mock.calls[0]!
    expect(path).toBe('/task/dispatch')
    expect(body).toEqual({
      title: '写周报',
      description: undefined,
      priority: '2',
      dueAt: '2026-11-02 18:00',
      assigneeIds: ['u1', 'u2'],
      reminders: [{ position: '1', value: '1', unit: '3' }],
    })
  })

  it('写后按最近查询态重拉 (D4①, 视图不手动补拉)', async () => {
    await loadTasks({ view: TASK_VIEWS.init, status: '1', keyword: '台账' })
    getMock.mockClear()
    await completeTask('7', ' 已补完 ')
    expect(postMock.mock.calls[0]?.[0]).toBe('/task/complete')
    expect(postMock.mock.calls[0]?.[1]).toEqual({ id: '7', note: '已补完' })
    expect(getMock.mock.lastCall?.[0]).toBe('/tasks?tab=init&status=1&keyword=%E5%8F%B0%E8%B4%A6')
  })

  it('完成备注空串不发 (备注选填, 完成后不可改由后端兜)', async () => {
    await completeTask('7', '   ')
    expect(postMock.mock.calls[0]?.[1]).toEqual({ id: '7', note: undefined })
  })

  it('撤回: 单条 / 整批二选一, 原因空串不发', async () => {
    await retractTask({ id: '7' }, ' ')
    expect(postMock.mock.calls[0]).toEqual(['/task/retract', { id: '7', batchNo: undefined, reason: undefined }])
    await retractTask({ batchNo: 'B9' }, '重复下发')
    expect(postMock.mock.calls[1]).toEqual(['/task/retract', { id: undefined, batchNo: 'B9', reason: '重复下发' }])
  })

  it('编辑表单不含目标人 (换人=撤回重发), 信封非 OK 抛后端原句', async () => {
    postMock.mockResolvedValueOnce({ code: 'TASK-1008', message: '只有发起人能修改任务', data: null })
    await expect(editTask({
      id: '7', title: '改标题', description: '', priority: '3', dueAt: '', reminders: [],
    })).rejects.toThrow('只有发起人能修改任务')
    expect(postMock.mock.calls[0]?.[1]).not.toHaveProperty('assigneeIds')
  })
})

describe('纯展示函数', () => {
  it('紧急程度上色只认三档码, 其余落普通', () => {
    expect(priorityTone(1)).toBe('')
    expect(priorityTone(2)).toBe('warn')
    expect(priorityTone(3)).toBe('down')
    expect(priorityTone(9)).toBe('')
  })

  it('状态牌色档: 进行中橙 / 已完成绿 / 已撤回灰', () => {
    expect(statusBadge(TASK_STATES.running)).toBe('warn')
    expect(statusBadge(TASK_STATES.done)).toBe('up')
    expect(statusBadge(TASK_STATES.retracted)).toBe('mute')
  })

  it('批内进度只在多人批出现; 到期标记逾期优先于临期', () => {
    expect(batchText(row({ batchTotal: 1, batchDone: 0 }))).toBe('')
    expect(batchText(row({ batchTotal: 3, batchDone: 1 }))).toBe('这批 1/3 已完成')
    expect(dueMark(row({ overdue: true, dueSoon: true }))).toBe('逾期')
    expect(dueMark(row({ dueSoon: true }))).toBe('临期')
    expect(dueMark(row())).toBe('')
  })

  it('isRunning 比较引码常量键 (A8: 不写字面量)', () => {
    expect(isRunning(row({ status: 1 }))).toBe(true)
    expect(isRunning(row({ status: 2 }))).toBe(false)
    expect(isRunning(row({ status: 3 }))).toBe(false)
  })

  it('深链聚焦参数: 空白 = 无聚焦意图, 数字也收敛成串', () => {
    expect(focusIdOf({ focus: ' 12 ' })).toBe('12')
    expect(focusIdOf({ focus: 0 })).toBe('0')
    expect(focusIdOf({})).toBe('')
    expect(focusIdOf({ focus: '   ' })).toBe('')
  })

  it('提醒规则归一: 三格全空的槽丢掉, 有值就 trim 保留', () => {
    expect(reminderInputsOf([
      { position: '1', value: '1', unit: '3' },
      { position: '', value: '', unit: '' },
      { position: '2', value: ' 30 ', unit: '1' },
    ])).toEqual([
      { position: '1', value: '1', unit: '3' },
      { position: '2', value: '30', unit: '1' },
    ])
  })

  it('提醒数量被 Vue number 输入转成数字也能归一成串 (槽 1 走查缺陷 F1: 改过数量就下发失败)', () => {
    expect(reminderInputsOf([
      { position: '1', value: 2, unit: '2' },
      { position: '2', value: 30, unit: '1' },
    ])).toEqual([
      { position: '1', value: '2', unit: '2' },
      { position: '2', value: '30', unit: '1' },
    ])
  })

  it('下发: 改过数量 (数字) 的规则照常发出去, 不再炸', async () => {
    await dispatchTask({
      title: '改过数量',
      description: '',
      priority: '1',
      dueAt: '2026-11-05 18:00:00',
      assigneeIds: ['u1'],
      reminders: [{ position: '1', value: 2, unit: '2' }],
    })
    const [, body] = postMock.mock.calls[0]!
    expect((body as { reminders: unknown }).reminders).toEqual([{ position: '1', value: '2', unit: '2' }])
  })

  it('编辑回填只捞未发出的规则 (已发过的不再产新提醒)', () => {
    const r = row({
      reminders: [
        { position: 1, positionText: '截止前', offsetValue: 1, offsetUnit: 3, offsetUnitText: '天', text: '截止前 1 天', fireAt: 'x', sent: true },
        { position: 2, positionText: '截止后', offsetValue: 30, offsetUnit: 1, offsetUnitText: '分钟', text: '截止后 30 分钟', fireAt: 'y', sent: false },
      ],
    })
    expect(reminderInputsFrom(r)).toEqual([{ position: '2', value: '30', unit: '1' }])
  })

  it('空表单零拷贝: 提醒不预填 (没时间就没锚点), 改一条草稿不污染下一份', () => {
    const a = emptyDraft()
    const b = emptyDraft()
    a.reminders.push({ ...DEFAULT_REMINDER, value: '9' })
    a.assigneeIds.push('u1')
    expect(b.reminders).toEqual([])
    expect(b.assigneeIds).toEqual([])
    expect(emptyDraft().dueAt).toBe('')
    expect(emptyDraft().priority).toBe('1')
  })

  it('编辑回填的期望完成时间: 分钟级文案归一成带秒线上形, 空串/兜底文案/纯日期一律回空', () => {
    expect(dueAtInputFrom(row({ dueAt: '2026-11-02 23:59' }))).toBe('2026-11-02 23:59:00')
    expect(dueAtInputFrom(row({ dueAt: '2026-11-02 18:30:15' }))).toBe('2026-11-02 18:30:15')
    expect(dueAtInputFrom(row({ dueAt: '未设置' }))).toBe('')
    expect(dueAtInputFrom(row({ dueAt: '' }))).toBe('')
    expect(dueAtInputFrom(row({ dueAt: '2026-11-02' }))).toBe('')
  })

  it('提醒跟着时间走: 清空清规则 / 从空选好自动补默认一条 / 其余原样', () => {
    const custom = [{ position: '2', value: '30', unit: '1' }]
    // 清空期望完成时间 → 规则一并清掉, 不留没有锚点的提醒装样子
    expect(remindersOnDueChange('2026-11-02 18:00:00', '', custom)).toEqual([])
    // 从空到有且还没加过规则 → 自动补一条默认「截止前 1 天」
    expect(remindersOnDueChange('', '2026-11-02 18:00:00', [])).toEqual([DEFAULT_REMINDER])
    // 从空到有但用户已先手动加过 → 不覆盖
    expect(remindersOnDueChange('', '2026-11-02 18:00:00', custom)).toBe(custom)
    // 改时间 (有→有) → 原样; 用户删光了规则再改时间也不补回来
    expect(remindersOnDueChange('2026-11-02 18:00:00', '2026-11-03 18:00:00', custom)).toBe(custom)
    expect(remindersOnDueChange('2026-11-02 18:00:00', '2026-11-03 18:00:00', [])).toEqual([])
  })
})

describe('表单接线 (源码扫描)', () => {
  const dir = join(process.cwd(), 'src/views/task')

  it('期望完成时间走 OaDateTimeField 统一控件, 不再手填文本; 提醒按钮没时间就禁用', () => {
    const src = readFileSync(join(dir, 'TaskFormFields.vue'), 'utf8')
    expect(src).toContain("from '@/components/OaDateTimeField.vue'")
    expect(src).toContain('<OaDateTimeField')
    expect(src).not.toContain('placeholder="2026-11-05 18:00"')
    expect(src).not.toContain('type="datetime-local"')
    expect(src).toContain(':disabled="!dueAt"')
    expect(src).toContain('remindersOnDueChange(')
  })

  it('编辑回填走 dueAtInputFrom 归一 (分钟文案 → 带秒线上形, 不直接塞展示串)', () => {
    const src = readFileSync(join(dir, 'TaskDetailDrawer.vue'), 'utf8')
    expect(src).toContain('dueAt: dueAtInputFrom(r)')
    expect(src).not.toContain('dueAt: r.dueAt')
  })
})

describe('抽屉写反馈收口 (A10)', () => {
  const dir = join(process.cwd(), 'src/views/task')

  it('两个抽屉的写动作都经 submitWithToast, 不自己拼 toast', () => {
    for (const f of ['TaskCreateDrawer.vue', 'TaskDetailDrawer.vue']) {
      const src = readFileSync(join(dir, f), 'utf8')
      expect(src).toContain("from '@/stores/toast'")
      expect(src).toContain('submitWithToast')
      expect(src).not.toContain('toasts.push')
    }
  })
})
