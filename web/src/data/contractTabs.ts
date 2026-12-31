// 合同页签数据层 (ADR 0027 工单 04): 照 projectTabs.ts 模式，按签缓存 + 失败只清本签 + 原句挂 BOOT_ERRORS。
import { reactive } from 'vue'
import { get } from '@/api/http'
import { BOOT_ERRORS, bootErrorText, logHydrate, stringsOf, unwrap, type Envelope } from '@/data/helpers'
import { CUSTOMERS_API_ON } from '@/data/customers'
import { CONTRACTS, rowToContract, type Contract } from '@/data/contracts'
import { sessionName } from '@/utils/format'
import type { ContractTabKey } from '@/biz/contractTabs'

/** 按签行缓存: 每签一份互不污染 */
export const CONTRACT_TAB_ROWS = reactive<Record<ContractTabKey, Contract[]>>({ owner: [], all: [] })

/** 按签字段 ACL 隐藏列缓存 */
export const CONTRACT_TAB_HIDDEN = reactive<Record<ContractTabKey, string[]>>({ owner: [], all: [] })

const tabLoaded: Record<ContractTabKey, boolean> = { owner: false, all: false }
const tabInflight: Partial<Record<ContractTabKey, Promise<void>>> = {}
const tabSeq: Record<ContractTabKey, number> = { owner: 0, all: 0 }

export function contractTabErrorTag(tab: ContractTabKey): string {
  return `contracts:${tab}`
}

function fillMockTab(tab: ContractTabKey): void {
  const me = sessionName()
  const rows = tab === 'all' ? CONTRACTS : CONTRACTS.filter((c) => c.owner === me)
  CONTRACT_TAB_ROWS[tab].splice(0, CONTRACT_TAB_ROWS[tab].length, ...rows)
}

function fetchContractTab(tab: ContractTabKey): Promise<void> {
  const tag = contractTabErrorTag(tab)
  if (!CUSTOMERS_API_ON) {
    fillMockTab(tab)
    CONTRACT_TAB_HIDDEN[tab].splice(0)
    tabLoaded[tab] = true
    delete BOOT_ERRORS[tag]
    return Promise.resolve()
  }
  const rows = CONTRACT_TAB_ROWS[tab]
  const hidden = CONTRACT_TAB_HIDDEN[tab]
  const n = ++tabSeq[tab]
  const p = get<Envelope<{ rows?: unknown[] | null; hiddenColumns?: Record<string, unknown> }>>(`/contractTabs?tab=${encodeURIComponent(tab)}`)
    .then((env) => {
      const d = unwrap(env, '读取合同')
      if (tabSeq[tab] !== n) return
      if (d.rows) rows.splice(0, rows.length, ...d.rows.map((r) => rowToContract(r as Parameters<typeof rowToContract>[0])))
      const hc = d.hiddenColumns ?? {}
      const nextHidden = stringsOf(hc.contracts ?? hc.contractTabs)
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

export function ensureContractTabBoot(tab: ContractTabKey): Promise<void> {
  return tabInflight[tab] ?? fetchContractTab(tab)
}

export function refreshContractTab(tab: ContractTabKey): Promise<void> {
  return fetchContractTab(tab)
}

/** 写操作后刷新所有已加载页签缓存 */
export async function refreshLoadedContractTabs(): Promise<void> {
  const keys = (Object.keys(tabLoaded) as ContractTabKey[]).filter((k) => tabLoaded[k])
  await Promise.allSettled(keys.map((k) => fetchContractTab(k)))
}
