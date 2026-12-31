// @vitest-environment jsdom
// 基地业务组件 (审批表单与流程整理 v2 刀②) 渲染面钉:
// ApprovalCustomCtrlFields 的 base 行 = 单选下拉 (候选吃 APPROVAL_BASE_CANDIDATES 台账),
// 选中拼 JSON {id,name} 文本快照 (服务端权威按基地档案重写 name) —— 照 project/coAccount
// 实体控件先例; 存量实体值回显取 id 对候选、显示 name。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, h, nextTick, reactive } from 'vue'
import type { App } from 'vue'
import ApprovalCustomCtrlFields from '@/components/ApprovalCustomCtrlFields.vue'
import { APPROVAL_BASE_CANDIDATES } from '@/data/approvalCandidates'
import { entityValueJson, parseEntityValue } from '@/data/approvalComponents'
import type { ApprovalCtrlMeta } from '@/data/approval'

let app: App | null = null
let host: HTMLElement

const META: Record<string, ApprovalCtrlMeta> = {
  base: { name: '作业基地', required: false, hint: '', content: '' },
}

/** 挂 base 控件行 (required=false + 空值槽, 值回写走 change 事件) */
async function mountBase(value = ''): Promise<{ changes: [string, string][] }> {
  const changes: [string, string][] = []
  app = createApp({
    render: () => h(ApprovalCustomCtrlFields, {
      controls: ['base'],
      meta: META,
      values: reactive({ base: value }),
      onChange: (key: string, v: string) => { changes.push([key, v]) },
    }),
  })
  app.mount(host)
  await nextTick()
  return { changes }
}

beforeEach(() => {
  host = document.createElement('div')
  document.body.appendChild(host)
  APPROVAL_BASE_CANDIDATES.splice(0, APPROVAL_BASE_CANDIDATES.length,
    { id: '42', name: '云谷作业基地' }, { id: '43', name: '临安作业基地' })
})

afterEach(() => {
  app?.unmount()
  app = null
  host.remove()
  APPROVAL_BASE_CANDIDATES.splice(0, APPROVAL_BASE_CANDIDATES.length)
})

describe('基地业务组件 · 发起渲染', () => {
  it('单选下拉行: 标签取控件名, 候选来自基地台账, 选中拼 {id,name} JSON', async () => {
    const { changes } = await mountBase()
    expect(host.textContent).toContain('作业基地')
    const box = host.querySelector('.oas')
    box?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    const popId = box?.getAttribute('aria-controls')
    const pop = popId ? document.getElementById(popId) : null
    const opt = [...(pop?.querySelectorAll('.oa-opt') ?? [])]
      .find((o) => (o.textContent ?? '').includes('云谷作业基地'))
    expect(opt, '基地候选出现在下拉里').toBeTruthy()
    opt!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await nextTick()
    expect(changes).toEqual([['base', entityValueJson('42', '云谷作业基地')]])
    expect(parseEntityValue(changes[0]?.[1])).toEqual({ id: '42', name: '云谷作业基地' })
  })

  it('存量实体值回显: {id,name} 按 id 命中候选并显示基地名 (重提/旧单同路)', async () => {
    await mountBase(entityValueJson('43', '临安作业基地'))
    expect(host.textContent).toContain('临安作业基地')
    expect(parseEntityValue(entityValueJson('43', '临安作业基地'))?.id).toBe('43')
  })
})