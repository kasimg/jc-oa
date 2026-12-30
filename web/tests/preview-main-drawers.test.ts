// @vitest-environment jsdom
// 主站明细四件双钮 (任务计划-附件预览全量对齐-2026-12-22 §3.1 P5 / 案例 M1–M5):
// M1 ApprovalDetailDrawer 整单附件 + 明细行内附件: 可预览「预览」+「下载」(预览在前), zip 仅「下载」, 行内格逐件可点;
// M2 WorkReportList 详情附件 / ReimDetailDrawer 发票: 同双钮口径;
// M3 attendanceleave 余额流水多附件行钮: 预览排下载前且逐件对应, 超 3 钮走「更多」, 无附件无钮;
// M4 不可预览与空路径: zip/txt 仅下载, 空 path 不出死链不显预览;
// M5 历史空 path 报销: 不显预览, 下载钮仍给原提示句不崩。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
  patch: vi.fn(),
  upload: vi.fn(),
  fetchBlob: vi.fn(),
  http: vi.fn(),
  setUnauthorizedHandler: vi.fn(),
  ApiError: class ApiError extends Error {},
}))

import { createApp, nextTick } from 'vue'
import type { App } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import { createPinia } from 'pinia'
import ApprovalDetailDrawer from '@/components/ApprovalDetailDrawer.vue'
import WorkReportList from '@/components/WorkReportList.vue'
import ReimDetailDrawer from '@/components/ReimDetailDrawer.vue'
import AttendanceLeavePage from '@/views/attendanceleave/index.vue'
import { get } from '@/api/http'
import { MY_REPORTS, type WorkReportRow } from '@/data/report'
import type { Reimbursement } from '@/data/reimbursements'
import { vOaTip } from '@/components/oaTip'
import { clearToasts, toasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
  await nextTick()
}

const hosts: Array<{ app: App, el: HTMLDivElement }> = []
function mountWith(el: HTMLDivElement, app: App): void {
  document.body.appendChild(el)
  hosts.push({ app, el })
}

/** 行内按钮 aria-label 序 (OaTable 行钮文案即 aria-label) */
function btnLabels(root: ParentNode): string[] {
  return [...root.querySelectorAll<HTMLButtonElement>('button')].map((b) => b.getAttribute('aria-label') ?? '')
}

function rowByText(el: HTMLElement, text: string): HTMLTableRowElement {
  const tr = [...el.querySelectorAll<HTMLTableRowElement>('tbody tr')].find((r) => (r.textContent ?? '').includes(text))
  if (!tr) throw new Error(`找不到行「${text}」`)
  return tr
}

beforeEach(() => {
  document.body.innerHTML = ''
  getMock.mockReset()
  getMock.mockResolvedValue(ok({ rows: [], hiddenColumns: {} }))
  vi.stubGlobal('scrollTo', () => undefined)
})

afterEach(() => {
  for (const { app, el } of hosts.splice(0)) {
    app.unmount()
    el.remove()
  }
  clearToasts()
  MY_REPORTS.splice(0)
  vi.unstubAllGlobals()
})

describe('M1 审批详情整单附件 + 明细行内附件双钮', () => {
  async function mountApproval(): Promise<HTMLDivElement> {
    const detail = {
      rows: {
        form: {
          id: '501', formType: 9, formTypeText: '请假', status: 1, statusText: '审批中',
          applicantName: '张三', reason: '事假半天', startDate: '2026-12-22', endDate: '2026-12-22',
          ext: JSON.stringify({
            lines: [{
              k: 'L1', n: '明细', cols: [{ t: 'item', n: '物品' }, { t: 'attach', n: '附件' }],
              rows: [{
                item: '笔记本',
                attach: [
                  { name: '现场.pdf', path: 'approval/line/1.pdf' },
                  { name: '说明.txt', path: 'approval/line/2.txt' },
                  { name: '空件.docx', path: '' },
                ],
              }],
            }],
          }),
          ccUserIds: [],
          attachments: JSON.stringify([
            { id: 'A1', name: '合同.docx', size: 2048, type: '', at: '', by: '张三', path: 'approval/202612/a.docx' },
            { id: 'A2', name: '归档.zip', size: 1024, type: '', at: '', by: '张三', path: 'approval/202612/b.zip' },
            { id: 'A3', name: '空件.pdf', size: 512, type: '', at: '', by: '张三', path: '' },
          ]),
          createdAt: '2026-12-22 09:00:00',
        },
        steps: [],
      },
      hiddenColumns: {},
    }
    getMock.mockImplementation((path: string) => {
      if (path.startsWith('/approval/detail')) return Promise.resolve(ok(detail))
      return Promise.resolve(ok({ rows: [], hiddenColumns: {} }))
    })
    const el = document.createElement('div')
    const app = createApp(ApprovalDetailDrawer, { formId: '501', canReview: false, canUndo: false, open: true })
    app.use(createPinia())
    app.directive('oa-tip', vOaTip)
    app.mount(el)
    mountWith(el, app)
    await tick()
    return el
  }

  it('整单附件 docx 双钮 (预览前) / zip 仅下载 / 空 path 无钮; 行内格逐件可点同判据', async () => {
    const el = await mountApproval()

    // 整单附件行: 空 path 行 (li) 不出任何链接
    const emptyLi = [...el.querySelectorAll('li')].find((li) => (li.textContent ?? '').includes('空件.pdf'))
    expect(emptyLi).toBeTruthy()
    expect(emptyLi!.querySelectorAll('a')).toHaveLength(0)

    // 明细行内格: 空 path 附件也不出链接
    const cellTexts = (el.textContent ?? '')
    expect(cellTexts).toContain('合同.docx')
    expect(cellTexts).toContain('归档.zip')

    // 全抽屉链接序: 整单 (合同.docx 预览+下载, 归档.zip 下载) + 行内 (现场.pdf 预览+下载, 说明.txt 下载)
    const anchors = [...el.querySelectorAll('a')]
    expect(anchors.map((a) => a.textContent?.trim()))
      .toEqual(['预览', '下载', '下载', '预览', '下载', '下载'])
    expect(anchors[0]!.getAttribute('href')).toBe('/api/file/preview?path=approval%2F202612%2Fa.docx')
    expect(anchors[1]!.getAttribute('href')).toBe('/api/file/download?path=approval%2F202612%2Fa.docx')
    expect(anchors[2]!.getAttribute('href')).toBe('/api/file/download?path=approval%2F202612%2Fb.zip')
    expect(anchors[3]!.getAttribute('href')).toBe('/api/file/preview?path=approval%2Fline%2F1.pdf')
    expect(anchors[4]!.getAttribute('href')).toBe('/api/file/download?path=approval%2Fline%2F1.pdf')
    expect(anchors[5]!.getAttribute('href')).toBe('/api/file/download?path=approval%2Fline%2F2.txt')
    for (const a of anchors) {
      expect(a.getAttribute('target')).toBe('_blank')
      expect(a.getAttribute('rel')).toBe('noopener')
    }
    // 预览在下载前 (DOM 序)
    expect(anchors[0]!.compareDocumentPosition(anchors[1]!) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    expect(anchors[3]!.compareDocumentPosition(anchors[4]!) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
  })
})

describe('M2 汇报详情附件双钮', () => {
  function reportRow(): WorkReportRow {
    return {
      id: 'R1', periodDate: '2026-12-22', reporterName: '演示经理甲', today: '写日报', plan: '', others: '',
      receivers: [{ id: '2', name: '赵一凡' }],
      attachments: [
        { id: 'a1', name: '周报.docx', size: 2048, type: '', path: 'report/202612/w.docx', at: '', by: '' },
        { id: 'a2', name: '归档.zip', size: 1024, type: '', path: 'report/202612/z.zip', at: '', by: '' },
        { id: 'a3', name: '无实体.pdf', size: 512, type: '', path: '', at: '', by: '' },
      ],
      updatedAt: '2026-12-22 18:00:00',
      departmentName: '',
    }
  }

  it('docx 预览+下载 (预览前), zip 仅下载, 空 path 无钮', async () => {
    MY_REPORTS.splice(0, MY_REPORTS.length, reportRow())
    const el = document.createElement('div')
    const app = createApp(WorkReportList, { mode: 'mine' })
    app.use(createPinia())
    app.directive('oa-tip', vOaTip)
    app.mount(el)
    mountWith(el, app)
    await tick()

    btnLabels(el) // 列表操作列「查看」在场
    el.querySelector<HTMLButtonElement>('button[aria-label="查看"]')!.click()
    await tick()

    const anchors = [...el.querySelectorAll('a')]
    expect(anchors.map((a) => a.textContent?.trim())).toEqual(['预览', '下载', '下载'])
    expect(anchors[0]!.getAttribute('href')).toBe('/api/file/preview?path=report%2F202612%2Fw.docx')
    expect(anchors[1]!.getAttribute('href')).toBe('/api/file/download?path=report%2F202612%2Fw.docx')
    expect(anchors[2]!.getAttribute('href')).toBe('/api/file/download?path=report%2F202612%2Fz.zip')
    for (const a of anchors) expect(a.getAttribute('target')).toBe('_blank')
    // 空 path 行: 无链接 (不出死链)
    const empty = [...el.querySelectorAll('li')].find((li) => (li.textContent ?? '').includes('无实体.pdf'))
    expect(empty).toBeTruthy()
    expect(empty!.querySelectorAll('a')).toHaveLength(0)
  })
})

describe('M2/M5 报销抽屉发票双钮与历史空 path', () => {
  function reimRow(invFiles: Reimbursement['invFiles']): Reimbursement {
    return {
      id: 'BX-T1', ver: 1, person: '陈珊', account: '', dept: '商务部', proj: '', projName: '',
      feeType: '其他', amount: 1280, state: '待财务审批', reason: '差旅', month: '2026-12',
      payNote: '', payAt: '', node: '', rdCat: '', rdProj: '', logs: [], invFiles,
    }
  }

  async function mountReim(row: Reimbursement): Promise<HTMLDivElement> {
    const el = document.createElement('div')
    const app = createApp(ReimDetailDrawer, { row })
    app.use(createPinia())
    app.directive('oa-tip', vOaTip)
    app.mount(el)
    mountWith(el, app)
    await tick()
    return el
  }

  it('发票 docx 显「预览」+「下载」(预览前), zip 仅「下载」', async () => {
    const el = await mountReim(reimRow([
      { id: 'f1', name: '发票.docx', size: 2048, type: '', path: 'reim/202612/f1.docx' },
      { id: 'f2', name: '扫描件.zip', size: 1024, type: '', path: 'reim/202612/f2.zip' },
    ]))
    // 预览是链接 (新标签 previewUrl); 下载是钮 (空 path 历史档要继续给提示句)
    const anchors = [...el.querySelectorAll('a')]
    expect(anchors.map((a) => a.textContent?.trim())).toEqual(['预览'])
    expect(anchors[0]!.getAttribute('href')).toBe('/api/file/preview?path=reim%2F202612%2Ff1.docx')
    expect(anchors[0]!.getAttribute('target')).toBe('_blank')
    expect(anchors[0]!.getAttribute('rel')).toBe('noopener')
    const dlBtns = [...el.querySelectorAll<HTMLButtonElement>('button')].filter((b) => b.textContent?.trim() === '下载')
    expect(dlBtns).toHaveLength(2) // docx + zip 各一枚, zip 无预览
    expect(anchors[0]!.compareDocumentPosition(dlBtns[0]!) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()

    // 下载钮点击新标签开 downloadLink (docx / zip 各一)
    const opened: Array<[string, string | undefined]> = []
    vi.stubGlobal('open', (url: string, target?: string) => { opened.push([url, target]); return null })
    dlBtns[0]!.click()
    dlBtns[1]!.click()
    await tick()
    expect(opened).toEqual([
      ['/api/file/download?path=reim%2F202612%2Ff1.docx', '_blank'],
      ['/api/file/download?path=reim%2F202612%2Ff2.zip', '_blank'],
    ])
  })

  it('历史空 path: 不显预览, 下载钮仍在并弹原提示句, 不崩', async () => {
    const opened: string[] = []
    vi.stubGlobal('open', (url: string) => { opened.push(url); return null })
    const el = await mountReim(reimRow([{ id: 'f3', name: '历史发票.pdf', size: 0, type: '', path: '' }]))
    expect(el.querySelectorAll('a')).toHaveLength(0)
    const dlBtn = [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '下载')
    expect(dlBtn).toBeTruthy()
    dlBtn!.click()
    await tick()
    expect(opened).toEqual([])
    expect(toasts.map((t) => t.msg))
      .toContain('该发票没有实体附件可下载（E5 前的历史档只存了元数据）：历史发票.pdf')
  })
})

describe('M3/M4 余额流水多附件行钮', () => {
  const LOG_ROWS = [
    {
      id: 'L1', employeeId: 'E1', employeeName: '张三', leaveType: 1, days: -1, balanceAfter: 4,
      attachments: [
        { id: 'x1', name: '证明.pdf', path: 'leave/202612/x1.pdf' },
        { id: 'x2', name: '附件.zip', path: 'leave/202612/x2.zip' },
      ],
    },
    {
      id: 'L2', employeeId: 'E2', employeeName: '李四', leaveType: 1, days: -1, balanceAfter: 2,
      attachments: [
        { id: 'y1', name: 'a.pdf', path: 'leave/a.pdf' },
        { id: 'y2', name: 'b.pdf', path: 'leave/b.pdf' },
      ],
    },
    { id: 'L3', employeeId: 'E3', employeeName: '王五', leaveType: 1, days: 1, balanceAfter: 5 },
    {
      id: 'L4', employeeId: 'E4', employeeName: '赵六', leaveType: 1, days: 1, balanceAfter: 5,
      attachments: [
        { id: 'z1', name: '空件.pdf', path: '' },
        { id: 'z2', name: '记录.txt', path: 'leave/t.txt' },
      ],
    },
  ]

  async function mountPage(): Promise<HTMLDivElement> {
    getMock.mockImplementation((path: string) => {
      if (path.startsWith('/attendance/leave-balance-logs')) return Promise.resolve(ok({ rows: { rows: LOG_ROWS } }))
      if (path.startsWith('/attendance/leave-types')) return Promise.resolve(ok({ rows: { rows: [] } }))
      return Promise.resolve(ok({ rows: [] }))
    })
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/attendanceleave', name: 'attendanceleave', component: { template: '<div />' } }],
    })
    await router.push('/attendanceleave')
    await router.isReady()
    const el = document.createElement('div')
    const { defineComponent, h } = await import('vue')
    const { provideFilterRail } = await import('@/components/filterRailBridge')
    const { default: FilterRail } = await import('@/components/FilterRail.vue')
    const HostShell = defineComponent({
      setup() {
        const fr = provideFilterRail()
        return () => h('div', [
          fr.config.value ? h(FilterRail, { config: fr.config.value }) : null,
          h(AttendanceLeavePage),
        ])
      },
    })
    const app = createApp(HostShell)
    app.use(createPinia())
    app.use(router)
    app.directive('oa-tip', vOaTip)
    app.mount(el)
    mountWith(el, app)
    await tick()
    // 切「余额流水」签 → 拉流水
    const logTab = [...el.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.trim() === '余额流水')
    if (!logTab) throw new Error('找不到「余额流水」页签')
    logTab.click()
    await tick()
    return el
  }

  it('多附件行: 预览排下载前且逐件对应; 超 3 钮走「更多」; 无附件无钮', async () => {
    const opened: Array<[string, string | undefined]> = []
    vi.stubGlobal('open', (url: string, target?: string) => { opened.push([url, target]); return null })
    const el = await mountPage()

    // L1: pdf 预览+下载, zip 仅下载 (工单 01 起前 2 显 + 「更多操作」收第 3 枚)
    const l1 = rowByText(el, '张三')
    expect(btnLabels(l1)).toEqual(['预览 证明.pdf', '下载 证明.pdf', '更多操作'])
    // L2: 2 个可预览附件 = 4 钮 → 前 2 显 + 「更多操作」收其余
    const l2 = rowByText(el, '李四')
    expect(btnLabels(l2)).toEqual(['预览 a.pdf', '下载 a.pdf', '更多操作'])
    // L3: 无附件无钮
    expect(btnLabels(rowByText(el, '王五'))).toEqual([])
    // L4: 空 path 无钮, txt 仅下载 (不出死链不显预览)
    expect(btnLabels(rowByText(el, '赵六'))).toEqual(['下载 记录.txt'])

    // 点 L1 预览 → previewUrl; 点 L1 zip 下载 → 经「更多操作」菜单点击
    const l1Btns = [...l1.querySelectorAll<HTMLButtonElement>('button')]
    l1Btns[0]!.click()
    l1Btns[2]!.click()
    await tick()
    const zipItem = [...document.body.querySelectorAll<HTMLButtonElement>('[role="menuitem"]')]
      .find((b) => b.textContent?.trim() === '下载 附件.zip')
    expect(zipItem, '更多操作菜单中应有「下载 附件.zip」').toBeTruthy()
    zipItem!.click()
    await tick()
    expect(opened).toEqual([
      ['/api/file/preview?path=leave%2F202612%2Fx1.pdf', '_blank'],
      ['/api/file/download?path=leave%2F202612%2Fx2.zip', '_blank'],
    ])

    // 「更多」展开后可见被收编的那枚下载钮 (逐件对应)
    const more = [...rowByText(el, '李四').querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.getAttribute('aria-label') === '更多操作')!
    more.click()
    await tick()
    expect(rowByText(el, '李四').textContent).toContain('下载 b.pdf')
  })
})
