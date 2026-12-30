// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp, h, nextTick, reactive } from 'vue'

import type { Project } from '@/data/projects'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'proj'))

// 旧页面被服务端拒绝 (PRJ-0079) 时不显示成功: 真 API 轨 (仅 proj 开真接口) + 假后端。
// 用 jsdom 真 localStorage + 手动还原 fetch, 不碰 unstubAllGlobals (会拔掉同线程后续文件的 jsdom localStorage)。
afterEach(() => {
  localStorage.removeItem('oa-copy.session')
  document.body.innerHTML = ''
})

function stubSession(): void {
  localStorage.setItem('oa-copy.session', JSON.stringify({ user: 'admin', name: '管理员', role: '管理员' }))
}

function fixture(): Project {
  return {
    id: 'project-20261227-1', name: '被拒项目', pm: '沈枭雄', state: '执行中',
    customer: 'CX-1', customerName: '原客户全称', customerShort: '原客户',
    started: '2026-01-01', deadline: '', accuracy: '', createdAt: '2026-01-01',
    parties: [], pricing: [], stages: ['数据采集', '标注'], tags: [], insiders: 0, logs: [],
    pms: ['沈枭雄'], bizOwners: ['林川'], customerStageIds: ['1'], customerStageNames: ['数据采集+标注'],
    pricingRows: [{
      id: 'cp1', customerStageId: '1', customerStageName: '数据采集+标注', type: '语音转写', unit: '条',
      est: 10, people: 1,
      stages: [
        { stage: '数据采集', details: [{ id: 'd1', type: '语音转写', unit: '条', ap: 3, doneManual: 0, done: 0 }] },
        { stage: '标注', details: [{ id: 'd2', type: '语音转写', unit: '条', ap: 3, doneManual: 0, done: 0 }] },
      ],
    }],
    customerLocked: false, customerLockReasons: [], customerChangeGuide: '',
  }
}

async function settle(): Promise<void> {
  for (let i = 0; i < 6; i += 1) {
    await Promise.resolve()
    await nextTick()
  }
}

const envelope = (data: unknown) => ({ ok: true, status: 200, json: async () => ({ code: 'OK', message: 'ok', data }) })
const failure = (code: string, message: string) => ({
  ok: true, status: 200, json: async () => ({ code, message, data: null }),
})

describe('ProjEditDrawer 保存被服务端拒绝', () => {
  beforeEach(() => {
    stubSession()
  })

  it('PRJ-0079 拒绝时展示失败反馈且不弹「已保存」、不 emit saved', async () => {
        const message = '项目已发生业务，不能更换所属客户：已填报项目日报。如需为新客户开展业务，请新建项目。'
    const fetchSpy = vi.fn(async (url: string) => {
      if (url.endsWith('/api/projects')) return envelope({ rows: [], hiddenColumns: {} })
      if (url.endsWith('/api/project/update')) return failure('PRJ-0079', message)
      return envelope({})
    })
    const origFetch = globalThis.fetch
    globalThis.fetch = fetchSpy as unknown as typeof fetch
    const { default: ProjEditDrawer } = await import('@/components/ProjEditDrawer.vue')
    const { toasts } = await import('@/stores/toast')
    let saved = 0
    const state = reactive<{ open: boolean; project: Project | null }>({ open: false, project: null })
    const app = createApp({
      setup() {
        return () => h(ProjEditDrawer as never, {
          open: state.open,
          project: state.project,
          onSaved: () => { saved += 1 },
        })
      },
    })
    app.use(createPinia())
    const el = document.createElement('div')
    document.body.appendChild(el)
    app.mount(el)
    state.project = fixture()
    state.open = true
    await settle()
    const saveBtn = [...el.querySelectorAll('button')].find((b) => b.textContent?.includes('保存'))
    expect(saveBtn).toBeTruthy()
    saveBtn!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    expect(fetchSpy.mock.calls.some(([u]) => String(u).endsWith('/api/project/update'))).toBe(true)
    expect(el.textContent).toContain('已填报项目日报')
    expect(el.textContent).toContain('不能更换所属客户')
    expect(toasts.some((t) => t.kind === 'err' && t.msg.includes('已填报项目日报'))).toBe(true)
    expect(toasts.some((t) => t.msg.includes('已保存'))).toBe(false)
    expect(saved).toBe(0)
    app.unmount()
    el.remove()
    globalThis.fetch = origFetch
  })
})
