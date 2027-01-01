// 客户列表 2 签数据层 (ADR 0027 工单 03, 参照 projectTabs.ts):
// 每签一个服务端裁行分支 + 一个权限点 (customer.tab.biz / customer.tab.all)。
// 真轨切签/刷新一律 GET /api/customerTabs?tab=<tab>, 行直入按签缓存供视图直渲染 (前端不按人过滤);
// 无权签不渲染也不发请求; 失败只清本签为空 + 原句挂 BOOT_ERRORS['customers:<tab>'] 并抛原句。
import { reactive } from 'vue'
import { get } from '@/api/http'
import { BOOT_ERRORS, bootErrorText, logHydrate, stringsOf, unwrap, type Envelope } from '@/data/helpers'
import { sessionName } from '@/utils/format'
import { CUSTOMERS, CUSTOMERS_API_ON, rowToCustomer, type Customer } from '@/data/customers'
import { custBizOwners } from '@/biz/people'

/** 签 key (= GET /api/customerTabs?tab= 取值) */
export type CustTabKey = 'biz' | 'all'

export interface CustTabDef {
  key: CustTabKey
  label: string
}

/** 固定顺序 2 签 (渲染序 = 默认签优先级; 无权签不渲染) */
export const CUST_TABS: readonly CustTabDef[] = [
  { key: 'biz', label: '我负责的(商务负责人)' },
  { key: 'all', label: '全部' },
]

/** 签权限点: `customer.tab.<tab>` (词表见 permPoints.ts) */
export function custTabPoint(tab: CustTabKey): string {
  return `customer.tab.${tab}`
}

/** 有权限点的签 (固定顺序; 纯函数, 单测直接喂同形谓词) */
export function visibleCustTabs(hasPoint: (point: string) => boolean): CustTabDef[] {
  return CUST_TABS.filter((t) => hasPoint(custTabPoint(t.key)))
}

/** 默认签 = 持「全部」点落 all，否则第一个有权限签 (一个都没有 → null, 页面不出签行也不拉数; ADR 0028) */
export function defaultCustTab(hasPoint: (point: string) => boolean): CustTabKey | null {
  const visible = visibleCustTabs(hasPoint)
  return visible.some((t) => t.key === 'all') ? 'all' : visible[0]?.key ?? null
}

/** 按签行缓存: 每签一份互不污染 */
export const CUST_TAB_ROWS = reactive<Record<CustTabKey, Customer[]>>({ biz: [], all: [] })

/** 按签字段 ACL 隐藏列缓存 (customers / customerTabs 同口径) */
export const CUST_TAB_HIDDEN = reactive<Record<CustTabKey, string[]>>({ biz: [], all: [] })

/** 本签换水错位槽键 (BOOT_ERRORS 键): 错误原句按当前签上屏 */
export function custTabErrorTag(tab: CustTabKey): string {
  return `customers:${tab}`
}

const tabInflight: Partial<Record<CustTabKey, Promise<void>>> = {}
const tabSeq: Record<CustTabKey, number> = { biz: 0, all: 0 }

/** mock 轨 (=域开关关): 按签在本地 CUSTOMERS 上裁行 */
function fillMockTab(tab: CustTabKey): void {
  const me = sessionName()
  const next = tab === 'all' ? [...CUSTOMERS] : CUSTOMERS.filter((c) => custBizOwners(c).includes(me))
  CUST_TAB_ROWS[tab].splice(0, CUST_TAB_ROWS[tab].length, ...next)
}

/** 拉一签: 响应行直入按签缓存; 失败清本签 + 挂原句错误槽并抛原句 (迟到响应按 tabSeq 丢弃) */
function fetchCustomerTab(tab: CustTabKey): Promise<void> {
  const tag = custTabErrorTag(tab)
  if (!CUSTOMERS_API_ON) {
    fillMockTab(tab)
    CUST_TAB_HIDDEN[tab].splice(0)
    delete BOOT_ERRORS[tag]
    return Promise.resolve()
  }
  const rows = CUST_TAB_ROWS[tab]
  const hidden = CUST_TAB_HIDDEN[tab]
  const n = ++tabSeq[tab]
  const p = get<Envelope<{ rows?: Parameters<typeof rowToCustomer>[0][] | null; hiddenColumns?: Record<string, unknown> }>>(
    `/customerTabs?tab=${encodeURIComponent(tab)}`,
  )
    .then((env) => {
      const d = unwrap(env, '读取客户')
      if (tabSeq[tab] !== n) return
      if (d.rows) rows.splice(0, rows.length, ...d.rows.map(rowToCustomer))
      const hc = d.hiddenColumns ?? {}
      const nextHidden = stringsOf(hc.customers ?? hc.customerTabs)
      hidden.splice(0, hidden.length, ...nextHidden)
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

/** 切签/露面拉某一签 (同签在飞单飞去重) */
export function ensureCustomerTabBoot(tab: CustTabKey): Promise<void> {
  return tabInflight[tab] ?? fetchCustomerTab(tab)
}

/** 刷新指定签 (保存/删除/手动刷新后调用): 作废在飞槽真发一次 */
export function refreshCustomerTab(tab: CustTabKey): Promise<void> {
  return fetchCustomerTab(tab)
}
