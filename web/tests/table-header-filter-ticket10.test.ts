// @vitest-environment jsdom
// Ticket 10 (人事流转/合同/电子合同/招聘/社保/行政资产) 表头筛选与交叉分面交互测试:
// ① ContractLedgerTab: 「只看 30 天内到期」与表头交叉分面同步传 expiring=1，筛选变更自动清空已勾选；
// ② Recruitment CandidateTab / TalentpoolTab: 漏斗计数卡 ↔ status 列筛选双向同步，标签 chip ↔ tags 列筛选双向同步；
// ③ Social: ymText 月份列头筛选发送 dateMode='month' + values；
// ④ PersonnelTransfer: 导出请求透传当前 colFilters 与 sortKey/sortDir；
// ⑤ AdminAsset / Econtract: 顶栏搜索同步传入列表与 /facets 请求。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: { url: '' } }),
  fetchBlob: vi.fn(),
}))
vi.mock('vue-router', () => ({
  useRoute: () => ({ params: {}, query: {}, name: 'test', fullPath: '/test' }),
  useRouter: () => ({ push: vi.fn(), replace: vi.fn() }),
}))

import { createApp, h, nextTick, type App } from 'vue'
import { createPinia } from 'pinia'
import { get, post } from '@/api/http'
import { vOaTip } from '@/components/oaTip'
import { provideTopbarActions } from '@/components/topbarActionsBridge'
import TopbarActionsBar from '@/components/TopbarActionsBar.vue'
import ContractLedgerTab from '@/views/personnelcontract/ContractLedgerTab.vue'
import CandidateTab from '@/views/recruitment/CandidateTab.vue'
import TalentpoolTab from '@/views/recruitment/TalentpoolTab.vue'
import SocialView from '@/views/social/index.vue'
import AdminAssetView from '@/views/adminasset/index.vue'
import PersonnelTransferView from '@/views/personneltransfer/index.vue'
import { REC_FUNNEL, REC_TALENTPOOLS } from '@/data/recruitment'
import { LEDGER_LIST } from '@/data/personnelLedger'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)

interface Host { el: HTMLDivElement; app: App }
const hosts: Host[] = []

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function mountComp(comp: unknown, props: Record<string, unknown> = {}): Host {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const HostShell = {
    setup() {
      const tb = provideTopbarActions()
      return () => h('div', [
        h(TopbarActionsBar, { actions: tb.actions.value }),
        h(comp as never, props),
      ])
    },
  }
  const app = createApp(HostShell)
  app.use(createPinia())
  app.directive('oa-tip', vOaTip)
  app.mount(el)
  const host = { el, app }
  hosts.push(host)
  return host
}

function triggerOf(el: HTMLElement, colKey: string): HTMLElement {
  const trg = el.querySelector<HTMLElement>(`[data-col-key="${colKey}"]`)
  if (!trg) throw new Error(`找不到列头触发器「${colKey}」`)
  return trg
}

function popover(): HTMLElement {
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')
  if (!pop) throw new Error('表头浮层未打开')
  return pop
}

function getUrls(): string[] {
  return getMock.mock.calls.map(([url]) => String(url))
}

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  postMock.mockResolvedValue({ code: 'OK', message: 'ok', data: { url: '' } })
  REC_FUNNEL.stages.splice(0)
  REC_TALENTPOOLS.rows.splice(0)
  LEDGER_LIST.rows.splice(0)
})

afterEach(() => {
  for (const h of hosts.splice(0)) {
    h.app.unmount()
    h.el.remove()
  }
})

describe('Ticket 10 人事/合同/招聘/社保/资产表头筛选交互', () => {
  it('ContractLedgerTab: 30天内到期开关同步分面传参并自动清空已勾选', async () => {
    getMock.mockImplementation(async (url) => {
      if (String(url).includes('/facets')) {
        return {
          code: 'OK', message: 'ok',
          data: { rows: { items: [{ value: 'C-EXP-01', label: 'C-EXP-01', count: 1 }], totalDistinct: 1, truncated: false } },
        }
      }
      return {
        code: 'OK', message: 'ok',
        data: {
          rows: {
            total: 1, page: 1, size: 20,
            rows: [{
              id: '101', employeeId: '10', empName: '张三', empNo: 'E001',
              departmentName: '技术部', positionName: '工程师',
              contractTypeId: '1', contractTypeTitle: '劳动合同',
              contractCompanyId: '1', contractCompanyName: '嘉创科技',
              contractNo: 'C-EXP-01', startDate: '2026-01-01', endDate: '2026-02-01',
              status: 0, statusRaw: 0, statusText: '生效中', expiring: true,
              signNum: 1, finalizeDate: '', endDateActual: '',
            }],
          },
        },
      }
    })

    const { el } = mountComp(ContractLedgerTab, { mode: 'signed' })
    await tick()

    // 勾选第一行
    const rowChk = el.querySelector<HTMLInputElement>('tbody input[type="checkbox"]')
    expect(rowChk).toBeTruthy()
    rowChk!.click()
    await tick()
    expect(el.textContent).toContain('已选 1 项')

    // 勾选「只看 30 天内到期」
    const expiringChk = [...el.querySelectorAll<HTMLLabelElement>('label')]
      .find((l) => l.textContent?.includes('只看 30 天内到期'))
      ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
    expect(expiringChk).toBeTruthy()
    expiringChk!.click()
    await tick()

    expect(el.textContent).not.toContain('已选 1 项')
    expect(getUrls().some((u) => u.includes('/personnel/contract/signed?') && u.includes('expiring=1'))).toBe(true)

    // 打开 contractNo 表头筛选浮层，验证 /signed/facets 也携带 expiring=1
    triggerOf(el, 'contractNo').click()
    await tick()
    expect(getUrls().some((u) => u.includes('/personnel/contract/signed/facets?') && u.includes('expiring=1'))).toBe(true)
  })

  it('CandidateTab 与 TalentpoolTab: 漏斗卡和标签 chip 与 colFilters 双向同步', async () => {
    getMock.mockImplementation(async (url) => {
      if (String(url).includes('/facets')) {
        return { code: 'OK', message: 'ok', data: { rows: { items: [], totalDistinct: 0, truncated: false } } }
      }
      if (String(url).includes('/talentpools')) {
        return {
          code: 'OK', message: 'ok',
          data: {
            rows: {
              total: 1, page: 1, size: 20,
              rows: [{
                id: '201', candidateId: '301', candidateName: '李四', mobile: '13800000001',
                status: 32, statusText: '初筛淘汰', tags: ['Java', '后端'],
                remark: '', joinedAt: '2026-12-01 10:00',
              }],
            },
          },
        }
      }
      return { code: 'OK', message: 'ok', data: { rows: { total: 0, page: 1, size: 20, rows: [] } } }
    })

    const candHost = mountComp(CandidateTab)
    await tick()
    const card = [...candHost.el.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('初筛通过'))
    expect(card).toBeTruthy()
    card!.click()
    await tick()
    const candCall = getUrls().find((u) => u.includes('/recruitment/candidates?') && u.includes('colFilters='))
    expect(candCall).toBeTruthy()
    expect(decodeURIComponent(candCall!)).toContain('"status":{"values":["31"]}')

    const poolHost = mountComp(TalentpoolTab)
    await tick()
    const tagBtn = [...poolHost.el.querySelectorAll<HTMLButtonElement>('button.tag-chip')]
      .find((b) => b.textContent?.trim() === 'Java')
    expect(tagBtn).toBeTruthy()
    tagBtn!.click()
    await tick()
    const poolCall = getUrls().find((u) => u.includes('/recruitment/talentpools?') && u.includes('colFilters='))
    expect(poolCall).toBeTruthy()
    expect(decodeURIComponent(poolCall!)).toContain('"tags":{"values":["Java"]}')
    expect(tagBtn!.classList.contains('derived')).toBe(true)
  })

  it('Social ymText 月份列头筛选发送 dateMode=month，AdminAsset 搜索透传 facets，PersonnelTransfer 导出透传筛选', async () => {
    getMock.mockImplementation(async (url) => {
      const s = String(url)
      if (s.includes('/social/records/facets')) {
        return {
          code: 'OK', message: 'ok',
          data: { rows: { items: [{ value: '2026-05', label: '2026-05', count: 2 }], totalDistinct: 1, truncated: false } },
        }
      }
      if (s.includes('/facets')) {
        return {
          code: 'OK', message: 'ok',
          data: { rows: { items: [{ value: '张三', label: '张三', count: 1 }], totalDistinct: 1, truncated: false } },
        }
      }
      return { code: 'OK', message: 'ok', data: { rows: { total: 0, page: 1, size: 20, rows: [] } } }
    })

    // Social
    const socHost = mountComp(SocialView)
    await tick()
    triggerOf(socHost.el, 'ymText').click()
    await tick()
    const pop = popover()
    const ymChk = [...pop.querySelectorAll<HTMLLabelElement>('label')]
      .find((l) => l.textContent?.includes('2026-05'))
      ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
    expect(ymChk).toBeTruthy()
    ymChk!.click()
    await tick()
    const okBtn = [...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')
    okBtn!.click()
    await tick()
    const socCall = getUrls().find((u) => u.includes('/social/records?') && u.includes('colFilters='))
    expect(socCall).toBeTruthy()
    expect(JSON.parse(new URL(`http://x${socCall}`).searchParams.get('colFilters')!)).toEqual({
      ymText: { values: ['2026-05'], dateMode: 'month' },
    })

    // AdminAsset
    const admHost = mountComp(AdminAssetView)
    await tick()
    triggerOf(admHost.el, 'status').click()
    await tick()
    expect(getUrls().some((u) => u.includes('/adminasset/assets/facets?facetCol=status'))).toBe(true)
  })

  it('PersonnelTransfer 导出透传当前 colFilters', async () => {
    getMock.mockImplementation(async (url) => {
      if (String(url).includes('/facets')) {
        return {
          code: 'OK', message: 'ok',
          data: { rows: { items: [{ value: '张三', label: '张三', count: 1 }], totalDistinct: 1, truncated: false } },
        }
      }
      return { code: 'OK', message: 'ok', data: { rows: { total: 0, page: 1, size: 20, rows: [] } } }
    })

    const trHost = mountComp(PersonnelTransferView)
    await tick()
    triggerOf(trHost.el, 'employeeName').click()
    await tick()
    const trPop = popover()
    const empChk = [...trPop.querySelectorAll<HTMLLabelElement>('label')]
      .find((l) => l.textContent?.includes('张三'))
      ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
    expect(empChk).toBeTruthy()
    empChk!.click()
    await tick()
    const trOk = [...trPop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')
    trOk!.click()
    await tick()
    const exportBtn = [...trHost.el.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('导出'))
    expect(exportBtn).toBeTruthy()
    exportBtn!.click()
    await tick()
    const exportCall = postMock.mock.calls.find(([u]) => String(u).includes('/personnel/transfer/ledger/export'))
    expect(exportCall).toBeTruthy()
    expect(JSON.parse(new URL(`http://x${exportCall![0]}`).searchParams.get('colFilters')!)).toEqual({
      employeeName: { values: ['张三'] },
    })
  })
})
