// 基地任务接口按项目编号收发 (2026-11-09): 项目对外 id 就是编号 (形如 project-20261109-1),
// 曾被 Number() 转成 NaN → JSON null 致「projectId 不能为null」, 列表被前端数字闸拦成「任务参数不合法」。
// V238 定案 20① 下发调形 (刀A-2): 保底量不随下发 (floorQty 字段退役), estQty 可空仅参考。
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { get, post } from '@/api/http'
import { BASE_TASK_ROWS, loadBaseTasks, saveBaseTask } from '@/data/base'
import { BOOT_ERRORS } from '@/data/helpers'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

const PROJECT_CODE = 'project-20261109-1'
const TASK_ROW = {
  id: 1, projectCode: PROJECT_CODE, projectName: '项目甲', baseId: 9, baseName: '基地甲', title: '任务',
  status: 1, statusText: '进行中', comboText: '语音转写/条/标注', floorQty: '10', estQty: '500',
  leaderName: '', memberCount: 0, settledMonths: 0, remark: '',
}

describe('基地任务按项目编号收发', () => {
  beforeEach(() => {
    getMock.mockReset()
    postMock.mockReset()
    getMock.mockResolvedValue(ok({ rows: [TASK_ROW], hiddenColumns: {} }))
    postMock.mockResolvedValue(ok({ id: 1 }))
    delete BOOT_ERRORS.baseTask
    BASE_TASK_ROWS.splice(0, BASE_TASK_ROWS.length)
  })

  it('页签按项目编号取任务, 不再被前端拦下', async () => {
    await loadBaseTasks({ tab: 'byProject', projectCode: PROJECT_CODE, baseId: '', status: '' })

    expect(BOOT_ERRORS.baseTask).toBeUndefined()
    expect(String(getMock.mock.calls.at(0)?.[0])).toContain(`projectCode=${PROJECT_CODE}`)
    expect(BASE_TASK_ROWS.map((r) => r.projectCode)).toEqual([PROJECT_CODE])
    expect(BASE_TASK_ROWS[0]?.estQty).toBe('500')
  })

  it('下发任务带项目编号/计价配置/预估量, 不再带保底量 (V238 定案 20①)', async () => {
    await saveBaseTask({
      id: '', projectCode: PROJECT_CODE, baseId: '9', title: '',
      dataType: '语音转写', unit: '条', stage: '标注', estQty: 500,
      leaderEmpId: '', remark: '',
    })

    const [path, body] = postMock.mock.calls.at(0) ?? []
    expect(path).toBe('/base/task/save')
    expect(body).toMatchObject({ projectCode: PROJECT_CODE, baseId: 9, dataType: '语音转写', estQty: 500 })
    expect(body).not.toHaveProperty('floorQty')
  })

  it('预估量留空 = 不传 (可空仅参考); 编辑只带标题/备注/预估量, 不动计价组合', async () => {
    await saveBaseTask({
      id: '1', projectCode: PROJECT_CODE, baseId: '9', title: '改',
      dataType: '', unit: '', stage: '', estQty: undefined,
      leaderEmpId: '', remark: '备注',
    })

    const [path, body] = postMock.mock.calls.at(0) ?? []
    expect(path).toBe('/base/task/save')
    expect(body).toMatchObject({ id: 1, title: '改', remark: '备注' })
    expect(body).not.toHaveProperty('dataType')
    expect((body as { estQty?: number }).estQty).toBeUndefined() // 线上 JSON 不带 estQty 键
  })
})
