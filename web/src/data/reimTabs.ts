// 报销页签数据层 (ADR 0027 工单 04): 照 projectTabs.ts 模式，按签缓存 + 失败只清本签 + 原句挂 BOOT_ERRORS。
import { reactive } from 'vue'
import { get } from '@/api/http'
import { BOOT_ERRORS, bootErrorText, logHydrate, stringsOf, unwrap, withArrayKeys, type Envelope } from '@/data/helpers'
import { REIM_API_ON, REIMBURSEMENTS, type Reimbursement } from '@/data/reimbursements'
import { sessionName } from '@/utils/format'
import type { ReimTabKey } from '@/biz/reimTabs'

/** 按签行缓存: 每签一份互不污染 */
export const REIM_TAB_ROWS = reactive<Record<ReimTabKey, Reimbursement[]>>({ mine: [], all: [] })

/** 按签字段 ACL 隐藏列缓存 */
export const REIM_TAB_HIDDEN = reactive<Record<ReimTabKey, string[]>>({ mine: [], all: [] })

const tabLoaded: Record<ReimTabKey, boolean> = { mine: false, all: false }
const tabInflight: Partial<Record<ReimTabKey, Promise<void>>> = {}
const tabSeq: Record<ReimTabKey, number> = { mine: 0, all: 0 }

export function reimTabErrorTag(tab: ReimTabKey): string {
  return `reimbursements:${tab}`
}

function normalizeRow(raw: Reimbursement): Reimbursement {
  return withArrayKeys(raw, ['logs', 'invFiles'])
}

function fillMockTab(tab: ReimTabKey): void {
  const me = sessionName()
  const rows = tab === 'all' ? REIMBURSEMENTS : REIMBURSEMENTS.filter((r) => r.person === me)
  REIM_TAB_ROWS[tab].splice(0, REIM_TAB_ROWS[tab].length, ...rows)
}

function fetchReimTab(tab: ReimTabKey): Promise<void> {
  const tag = reimTabErrorTag(tab)
  if (!REIM_API_ON) {
    fillMockTab(tab)
    REIM_TAB_HIDDEN[tab].splice(0)
    tabLoaded[tab] = true
    delete BOOT_ERRORS[tag]
    return Promise.resolve()
  }
  const rows = REIM_TAB_ROWS[tab]
  const hidden = REIM_TAB_HIDDEN[tab]
  const n = ++tabSeq[tab]
  const p = get<Envelope<{ rows?: Reimbursement[] | null; hiddenColumns?: Record<string, unknown> }>>(`/reimTabs?tab=${encodeURIComponent(tab)}`)
    .then((env) => {
      const d = unwrap(env, '读取报销单')
      if (tabSeq[tab] !== n) return
      if (d.rows) rows.splice(0, rows.length, ...d.rows.map(normalizeRow))
      const hc = d.hiddenColumns ?? {}
      const nextHidden = stringsOf(hc.reimbursements ?? hc.reimTabs)
      hidden.splice(0, hidden.length, ...nextHidden)
      tabLoaded[tab] = true
      delete BOOT_ERRORS[tag]
    })
    .catch((e: unknown) => {
      const msg = bootErrorText(e)
      if (tabSeq[tab] === n) {
        rows.splice(0)
        hidden.splice(0)
        BOOT_ERRORS[tag] = msg
        logHydrate(tag, e)
      }
      throw new Error(msg)
    })
    .finally(() => {
      if (tabInflight[tab] === p) delete tabInflight[tab]
    })
  tabInflight[tab] = p
  return p
}

export function ensureReimTabBoot(tab: ReimTabKey): Promise<void> {
  return tabInflight[tab] ?? fetchReimTab(tab)
}

export function refreshReimTab(tab: ReimTabKey): Promise<void> {
  return fetchReimTab(tab)
}

/** 写操作后刷新所有已加载页签缓存 */
export async function refreshLoadedReimTabs(): Promise<void> {
  const keys = (Object.keys(tabLoaded) as ReimTabKey[]).filter((k) => tabLoaded[k])
  await Promise.allSettled(keys.map((k) => fetchReimTab(k)))
}
