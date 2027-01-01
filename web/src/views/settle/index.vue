<script setup lang="ts">
// 结算管理 — 对照 docs/dom/settle.md 与 ref-settle*.png
// unit①: 结算记录页签(0924-2 第 7 条改名; 列表 7 列/明细弹窗/审批链动作), 发起入口在项目详情、与本页双入口同一份 settles.ts 数据
// unit②: 结算单页签(结算单表; 0924-01 齐套许可模型下线, 发起入口待 F82) · unit③: 催促记录(催促留痕)
import { computed, nextTick, onMounted, ref, shallowRef, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { BellRing, ClipboardList, Download, FileSpreadsheet } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useSubTabs } from '@/components/subTabsBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ProjSettleInitModal from '@/components/ProjSettleInitModal.vue'
import SettleRecordPanel from '@/components/SettleRecordPanel.vue'
import SettleUrgePanel from '@/components/SettleUrgePanel.vue'
import SettleBillActModal from '@/components/SettleBillActModal.vue'
import SettleBillDetailModal from '@/components/SettleBillDetailModal.vue'
import SettleBillRemarkModal from '@/components/SettleBillRemarkModal.vue'
import ListPane from '@/components/ListPane.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import type { OaCol } from '@/components/OaTable.vue'
import type { OaActIcon } from '@/components/oaActIcons'
import { downloadLink, previewLink } from '@/biz/preview'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { tableFilterPayload } from '@/biz/tableFilter'
import { toast } from '@/stores/toast'
import { downloadCsv } from '@/utils/csv'
import { money, sessionName } from '@/utils/format'
import { PROJECTS, ensureProjectsBoot, refreshProjects } from '@/data/projects'
import { billRowActs, billTone, billUnpaid } from '@/biz/settle'
import { billBizRowsOf, billTabsOf, defaultBillTab, type BillTab } from '@/biz/settleTabs'
import { moneySum } from '@/biz/money'
import { SETTLE_SEARCH_PLACEHOLDER, matchesSettleSearch, settleSearchQuery } from '@/biz/settleSearch'
import type { BillActKey } from '@/biz/settle'
import { APPLY_STATES } from '@/biz/state-texts.gen'
import { SETTLE_BILLS, draftDelete, downloadBillDoc, ensureSettlesBoot, refreshSettles, setBillPayNote } from '@/data/settles'
import { BILL_TAB_ROWS, SETTLE_API_ON, SETTLE_APPLIES, billApplySearchFields, ensureBillTabBoot, ensureMySettlesBoot, refreshLoadedBillTabs, refreshLoadedMySettles } from '@/data/settleStore'
import type { SettleApply, SettleBill } from '@/data/settles'
import { billRest, exportBillsXlsx, settleBillCsv } from '@/data/settleExport'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useSelfQueryWatch } from '@/composables/useSelfQueryWatch'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const auth = useAuthStore() // P2 按钮闸: 行级审批/付款/上传/备注由 billRowActs holds 注入各对 writeAcl 点 (刀5-F1 收 F90 欠账); 发起结算单入口已单源收供应商门户 (2026-10-20)

// 页签换装 PageTabs (列表控件统一刀3批2: 页壳挂 page-bounded, bounded 穿收缩链; 深链词照旧)
// 数据域页签权限 (ticket 06 下线两旧月报签): 一级 3 签各挂 act:settle.tab.<签>, 无权签不渲染; 默认第一个有权限签
const TAB_DEFS = [
  { key: 'record', label: '结算记录', point: PT['settle.tab.record'] },
  { key: 'bill', label: '结算单', point: PT['settle.tab.bill'] },
  { key: 'urge', label: '催促记录', point: PT['settle.tab.urge'] },
] as const
type TabKey = typeof TAB_DEFS[number]['key']
const tabs = computed(() => TAB_DEFS.filter((t) => auth.hasPoint(t.point)))
const tab = ref<TabKey>(tabs.value[0]?.key ?? 'record')
/** 深链无权/非法时留在顶部的报错条 (原句提示, 不回落别的签) */
const tabErr = ref('')
function canSeeTab(k: TabKey): boolean { return tabs.value.some((t) => t.key === k) }
function denyTab(msg: string): void {
  tabErr.value = msg
  toast(msg, 'err')
}
/** 催办签内层深链: 'records' 直开催促记录; 未知值/缺省折 ''(未完成情况), 只在 ?tab=urge 时消费 */
const urgeSub = shallowRef<'records' | ''>('')
const tick = ref(0)
function bump(): void { tick.value += 1 }

const route = useRoute()
const router = useRouter()

/** 路由 query 消费单源: 站内消息链接落点。首挂由 onMounted 调; 页签缓存期间再点一条消息
 *  组件不重新挂载 (onMounted 不重跑), 由下面那只 watch 调同一份。读完就清 query, 否则刷新会重复弹窗。
 *  ?tab=bill|urge 直达页签 / ?new=1 开发起弹窗 (0924-2 摘了页头按钮, 老链接还得能用) /
 *  ?id= 申请详情 / ?billId= 结算单详情 (V171 起消息 jump_url 带单号, app 早已直达, web 补齐)。 */
function consumeQuery(): void {
  // 自域守卫: KeepAlive 失活期 watch 照常触发, useRoute() 读到的是别页 query ——
  // 不判本页名就会把别页的 ?tab= 当成自家的, 顺手 replace 回 /settle (2026-11-16 员工中心点签被弹回)
  if (route.name !== 'settle') return
  const q = route.query
  if (q.tab === 'bill') {
    if (canSeeTab('bill')) tab.value = 'bill'
    else denyTab('无权查看该页签')
  } else if (q.tab === 'urge') {
    if (canSeeTab('urge')) {
      tab.value = 'urge'
      // 内层二级签深链: 'records' 直开催促记录, 未知值折空回默认未完成 (不报错)
      urgeSub.value = q.sub === 'records' ? 'records' : ''
    } else denyTab('无权查看该页签')
  } else if (q.tab === 'record') {
    if (canSeeTab(q.tab)) tab.value = q.tab
    else denyTab('无权查看该页签')
  } else if (typeof q.tab === 'string' && q.tab) {
    denyTab('结算页签不合法')
  }
  const applyId = typeof q.id === 'string' && q.id ? q.id : ''
  const billId = typeof q.billId === 'string' && q.billId ? q.billId : ''
  if (applyId) {
    if (canSeeTab('record')) tab.value = 'record'
    else denyTab('无权查看该页签')
    // boot 后 nextTick 开抽屉: 申请行未换水时 SettleRecordPanel 的 openDetail 找不到单
    void ensureSettlesBoot().then(() => nextTick(() => recordRef.value?.openDetail(applyId)))
  }
  if (billId) {
    if (canSeeTab('bill')) {
      tab.value = 'bill'
      billDetailId.value = billId
    } else denyTab('无权查看该页签')
  }
  // 发起/重提表单按 settle.apply 闸 (?new=1 老链接入口; 「修改重提」行按钮那一路已在 applyRowActs 闸过)
  if (q.new === '1' && auth.hasPoint(PT['settle.apply'])) {
    applyOpen.value = true
    if (typeof q.sup === 'string') applyPresetSup.value = q.sup
    if (typeof q.proj === 'string') applyPresetProj.value = q.proj
  }
  if (q.tab || q.new || q.proj || q.sup || applyId || billId) {
    void router.replace({ path: '/settle', query: {} })
  }
}

/**
 * 手工切顶层签 (刀4): 内层二级签深链残值归空 —— 手工点「催促记录」回默认未完成;
 * 深链由 consumeQuery 直接置 tab, 不经这里。
 */
function selectTab(k: TabKey): void {
  tabErr.value = ''
  urgeSub.value = ''
  tab.value = k
}

// 权限快照变化 (刷权限回灌): 现签已无权 → 落第一个有权限签
watch(tabs, (next) => {
  if (next.length && !next.some((t) => t.key === tab.value)) tab.value = next[0]?.key ?? 'record'
})

onMounted(() => {
  // API 轨兜一次换水(首屏未登录失败的在这里重试); mock 轨 Promise.resolve 行为不变
  void ensureSettlesBoot()
  void ensureProjectsBoot()
  consumeQuery()
})

// 页签缓存期间再点一条消息: 路由 query 变了但组件不重新挂载, 靠这只看门
useSelfQueryWatch('settle', () => [route.query.id, route.query.billId], () => consumeQuery())

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11): 首挂数据拉取走 onMounted 原路 (深链参数
// 一次性逻辑住那), 这里跳过首挂再露面才 refreshSettles 真发 GET —— 三键申请/结算单/催办留痕
// 露面见最新, 失败静默走 BOOT_ERRORS 警示条
let settleSeen = false
useKeepAliveRefresh(() => {
  if (!settleSeen) {
    settleSeen = true
    return
  }
  void refreshSettles()
  void refreshLoadedMySettles()
  void refreshLoadedBillTabs()
  void refreshProjects()
})

// —— ① 结算记录已抽 SettleRecordPanel; 发起弹窗留父页: 站内消息 ?new=1 老链接与「修改重提」共用同一份表单
const applyOpen = ref(false)
const applyPresetProj = ref('') // ?new=1 旧链接带过来的项目/供应商(发起入口只有项目详情, 这里是站内消息的老链接)
const applyPresetSup = ref('')
/** 带过来的项目认得就锁项目(同项目详情入口), 认不出就给全局的多项目下拉 */
const applyProject = computed(() => PROJECTS.find((p) => p.id === applyPresetProj.value) ?? null)
const editApply = ref<SettleApply | null>(null) /** 行上「修改重提」带着的那张已回退的单（null = 发起形态） */
/** 汇总行「编辑」带着的那批草稿 (V236 刀③, null = 非编辑批次): 表单按批预填, 保存后旧批由本页 draft-delete 收 */
const editBatch = ref<SettleApply[] | null>(null)
function openEdit(rows: SettleApply[]): void {
  const first = rows[0]
  if (!first) return
  // 单张已回退沿用原单条目形态 (exist), 多家批走整批重提 (batch 全已回退)
  editApply.value = rows.length === 1 ? first : null
  editBatch.value = rows.length > 1 ? rows : null
  applyPresetProj.value = first.proj
  applyOpen.value = true
}
function openEditBatch(rows: SettleApply[]): void {
  editApply.value = null
  editBatch.value = rows
  applyPresetProj.value = rows[0]?.proj ?? ''
  applyOpen.value = true
}
/** 编辑批次两步保存的第二步: 表单已 create-batch 立了新批, 这里删旧批草稿 (失败 toast, 旧批留着可手删) */
async function onApplySaved(): Promise<void> {
  const olds = editBatch.value
  // 只有编辑草稿批才删旧批 (立新批+删旧批两步); 已回退批走整批重提, 不删旧行
  const dropOlds = !!olds?.length && olds.every((r) => r.state === APPLY_STATES.draft)
  closeApply()
  // if (dropOlds && olds): 别名条件收窄后 dropOlds 为真即 olds 非空, && olds 恒真
  if (dropOlds) {
    try {
      await draftDelete(olds)
    } catch (e) {
      toast(e instanceof Error ? e.message : String(e), 'err')
    }
  }
  // 发起/编辑保存后新读口自闭环 (API 轨列表吃 mySettleApplies, 不靠老台账重注)
  void refreshLoadedMySettles()
  bump()
}
function closeApply(): void {
  applyOpen.value = false
  applyPresetProj.value = ''
  applyPresetSup.value = ''
  editApply.value = null
  editBatch.value = null
}
const recordRef = ref<InstanceType<typeof SettleRecordPanel> | null>(null)


// —— ② 结算单页签 (ADR 0018 表头合并排序筛选与交叉分面联动) ——
const billMsg = ref('')
const bKeyword = ref('')
const billCols: OaCol<SettleBill>[] = [
  { key: 'id', title: '结算单号', filterType: 'text', width: 'w-[100px]', strong: true, filterValue: (b) => b.id, sortValue: (b) => b.id },
  { key: 'sup', title: '供应商', filterType: 'enum', width: 'w-[110px]', text: (b) => b.supplierName || b.sup },
  { key: 'payer', title: '打款公司', filterType: 'enum', width: 'w-[54px]' },
  { key: 'payMonth', title: '付款月份', filterType: 'month', width: 'w-[60px]', filterValue: (b) => b.payMonth, sortValue: (b) => b.payMonth },
  { key: 'applies', title: '关联申请', filterType: 'num', width: 'w-[48px]', text: (b) => `${b.applies.length} 张`, filterValue: (b) => b.applies.length, sortValue: (b) => b.applies.length },
  { key: 'amount', title: '金额（元）', num: true, filterType: 'num', width: 'w-[86px]', strong: true, text: (b) => money(b.amount), filterValue: (b) => b.amount, sortValue: (b) => b.amount },
  { key: 'batch', title: '拆批（月中 / 月末）', filterType: 'text', width: 'w-[90px]', filterValue: (b) => `${money(b.mid)} / ${money(b.end)}${b.batchNote ? ` ${b.batchNote}` : ''}`, sortValue: (b) => b.mid + b.end },
  { key: 'mats', title: '材料', filterType: 'enum', width: 'w-[80px]', filterValue: (b) => `盖章件${b.stampFiles.length ? `${b.stampFiles.length}份` : '缺'} · 发票${b.invFiles.length ? `${b.invFiles.length}张` : '缺'}` },
  { key: 'payNote', title: '付款备注', filterType: 'text', width: 'w-[80px]', filterValue: (b) => b.payNote || '' },
  { key: 'state', title: '当前节点 / 后续', filterType: 'enum', width: 'w-[118px]', filterValue: (b) => b.state, sortValue: (b) => b.state },
  {
    key: 'op',
    title: '操作',
    width: 'w-[210px]',
    type: 'actions',
    acts: (b) => [
      { k: 'detail', t: '详情', icon: 'eye' },
      // 行级预览发票: 只当单上真有可预览发票时才出现, 排在「下载」前 (双钮口径 2026-12-22)
      ...(b.invFiles.some((f) => !!previewLink(f)) ? [{ k: 'pvInv', t: '预览发票', icon: BILL_ACT_ICON.pvInv }] : []),
      ...billRowActs(b, auth.hasPoint).map((x) => ({ k: x.k, t: x.t, icon: BILL_ACT_ICON[x.k], primary: x.primary })),
    ],
  },
]

/** billRowActs 动作键 → 行钮图标 (SettleBillDetailModal 页脚文字钮不用图标, 表只服务本页行钮) */
const BILL_ACT_ICON = {
  pvInv: 'eye',
  download: 'download',
  invoices: 'download',
  aprOk: 'check',
  aprNo: 'undo',
  upload: 'upload',
  finOk: 'check',
  finNo: 'x',
  mark: 'banknote',
  fail: 'x',
  repay: 'banknote',
  note: 'pencil',
  void: 'x',
} as const satisfies Record<string, OaActIcon>
function onBillAct(b: SettleBill, k: string): void {
  if (k === 'detail') openBillDetail(b)
  else if (k === 'pvInv') previewInv(b)
  else runBillAct(k as BillActKey, b)
}
// —— ② 结算单: 子页签 (biz|all, 无 mine) / 表头筛选 / 分页 / 勾选 / 详情弹窗入口 ——
const billTabs = computed(() => billTabsOf((p) => auth.hasPoint(p)))
const billTab = ref<BillTab | null>(defaultBillTab(billTabs.value))
function pickBillTab(k: BillTab): void {
  billTab.value = k
  void ensureBillTabBoot(k).catch((e: unknown) => toast((e as Error).message, 'err'))
}
watch(billTabs, (next) => {
  if (!next.some((t) => t.key === billTab.value)) {
    billTab.value = defaultBillTab(next)
  }
})
watch([tab, billTab], ([t, bt]) => {
  if (t === 'bill' && bt && SETTLE_API_ON) {
    void ensureBillTabBoot(bt).catch(() => {})
  }
}, { immediate: true })
const baseBills = computed<SettleBill[]>(() => {
  void tick.value
  const activeTab = billTab.value
  const source = !activeTab
    ? []
    : SETTLE_API_ON
      ? BILL_TAB_ROWS[activeTab]
      : activeTab === 'biz'
        ? billBizRowsOf(SETTLE_BILLS, SETTLE_APPLIES, PROJECTS, sessionName())
        : SETTLE_BILLS
  const rows = source.map((b) => ({ ...b }))
  const q = settleSearchQuery(bKeyword.value)
  if (!q) return rows
  const projectNames = new Map(PROJECTS.map((p) => [p.id, p.name]))
  return rows.filter((b) => {
    if (matchesSettleSearch(q, b.id, b.supplierName || b.sup, b.payer)) return true
    return b.applies.some((id) => {
      const apply = billApplySearchFields.value.get(id)
      return apply && matchesSettleSearch(q, projectNames.get(apply.proj), apply.pm)
    })
  })
})
const {
  colFilters: bColFilters,
  sort: bSort,
  filteredRows: filteredBills,
  conflictCols: bConflictCols,
  facetLoader: bFacetLoader,
  filterEpoch: bFilterEpoch,
  clearColFilters: clearBillColFilters,
} = useTableHeaderFilter(() => baseBills.value, () => billCols, {
  defaultCompare: (x, y) => y.payMonth.localeCompare(x.payMonth) || y.id.localeCompare(x.id),
  topFilterKey: () => bKeyword.value,
})
function clearBillFilters(): void {
  bKeyword.value = ''
  clearBillColFilters()
}
const billTotal = computed(() => moneySum(filteredBills.value.map((b) => b.amount)))
const unpaidOf = (b: SettleBill): number => billUnpaid(b)
const bPage = shallowRef(1)
const bPageSize = shallowRef(20)
const bSelected = ref<string[]>([])
/** 导出所选: 勾中的结算单, 列与本页表格同源 (data/settleExport); 「已选 N 项」条只在有勾选时出现 */
function exportBills(): void {
  const rows = filteredBills.value.filter((b) => bSelected.value.includes(b.id))
  if (!rows.length) return
  downloadCsv('结算单.csv', settleBillCsv(rows))
  toast('已导出 结算单.csv')
}
/** 页头「导出」: 按当前筛选跨页全量 → 两 sheet xlsx (明细+汇总, 服务端 POI); mock 轨回落明细 CSV。
 *  与「导出所选」并存: 勾选导 CSV 十列, 页头导筛选全量 Excel (billDownloadWord 同 try/catch+toast 习语) */
async function exportBillsFiltered(): Promise<void> {
  try {
    const singleVal = (k: string): string => {
      const f = bColFilters.value[k]
      if (f?.values?.length !== 1 || f.contains) return ''
      const v = f.values[0] ?? ''
      return v === '__BLANK__' ? '' : v
    }
    const name = await exportBillsXlsx(
      {
        kw: bKeyword.value,
        state: singleVal('state'),
        month: singleVal('payMonth'),
        payer: singleVal('payer'),
        ...tableFilterPayload(bColFilters.value, bSort.value),
      },
      filteredBills.value,
    )
    toast(`已导出 ${name}`)
  } catch (e) {
    toast(e instanceof Error ? e.message : String(e), 'err')
  }
}
const billDetailId = ref('')
const billRemarkId = ref('')
function openBillDetail(b: SettleBill): void { billDetailId.value = b.id }
function openBillRemark(b: SettleBill): void { billRemarkId.value = b.id }
const billDetail = computed<SettleBill | null>(() => SETTLE_BILLS.find((x) => x.id === billDetailId.value) ?? null)
const billRemark = computed<SettleBill | null>(() => SETTLE_BILLS.find((x) => x.id === billRemarkId.value) ?? null)
/** 账单两动作的错误出口: API 轨失败经全局 toast 回显、弹窗留着重试; bump 放 finally——
 *  失效信号不因失败漏跳, 否则视图停在脏渲染 */
async function saveBillPayNote(note: string): Promise<void> {
  const b = billRemark.value
  if (!b) return
  try {
    await setBillPayNote(b, note)
    billRemarkId.value = ''
    toast('付款备注已保存')
  } catch (e) {
    toast(e instanceof Error ? e.message : String(e), 'err')
  } finally {
    bump()
  }
}
/**
 * 下载结算单（服务端按模板生成 .docx，2026-11-25 起不再前端拼 Word HTML）。
 * 本仓不做角色闸，主站这一枚一律按「内部留档」说话：
 * 正式件由供应商在门户自己下载盖章回传，内部下一份自己盖章的，回头和供应商传上来的对不上。
 */
async function billDownloadWord(b: SettleBill | null): Promise<void> {
  if (!b) return
  try {
    await downloadBillDoc(b)
    toast(`已下载（内部留档）—— 正式件由供应商下载盖章回传：${b.id}`)
  } catch (e) {
    toast(e instanceof Error ? e.message : String(e), 'err')
  }
}
function downloadInv(b: SettleBill): void {
  const f = b.invFiles.find((x) => x.path)
  const href = f ? downloadLink(f) : ''
  if (!href) {
    billMsg.value = `该结算单的发票没有实体附件可下载（E5 前的历史档只存了元数据）：${b.id} · ${b.supplierName || b.sup}`
    return
  }
  window.open(href, '_blank')
}
// shortcut: 行钮只开第一张可预览发票, 多张时逐张看在打款月报/结算单详情; 要逐张开就看放大到行内发票列表再说
function previewInv(b: SettleBill): void {
  const href = b.invFiles.map((f) => previewLink(f)).find((u) => !!u)
  if (href) window.open(href, '_blank')
}

/* —— ② 结算单动作弹窗 (发起结算单已单源收供应商门户, 2026-10-20; 主站零入口) —— */
/** 动作弹窗状态: 只存动作 + 单号，账单行每次现查——写完一关后状态变了，弹窗不能还拿着旧快照 */
const actState = ref<{ k: BillActKey, id: string } | null>(null)
const actBill = computed<SettleBill | null>(() =>
  actState.value ? SETTLE_BILLS.find((x) => x.id === actState.value?.id) ?? null : null)
function onActSaved(): void {
  actState.value = null
  bump()
}
function runBillAct(k: BillActKey, b: SettleBill): void {
  // 两枚下载是纯前端动作，备注沿用既有弹窗（付款备注只有正文可填，不需要抽屉）
  if (k === 'download') {
    void billDownloadWord(b)
    return
  }
  if (k === 'invoices') {
    downloadInv(b)
    return
  }
  if (k === 'note') {
    openBillRemark(b)
    return
  }
  actState.value = { k, id: b.id }
}
/** 详情抽屉页脚的动作: 抽屉只对当前这张单发事件，落点回到行按钮同一份判据 */
function onDrawerAct(k: BillActKey): void {
  const b = billDetail.value
  if (b) runBillAct(k, b)
}
function onDrawerInvoices(): void {
  const b = billDetail.value
  if (b) downloadInv(b)
}

const TAB_RAIL_META = {
  record: { shortLabel: '记录', icon: ClipboardList },
  bill: { shortLabel: '结算单', icon: FileSpreadsheet },
  urge: { shortLabel: '催促', icon: BellRing },
} as const

const hasSubTabsRail = useSubTabs(computed(() => tabs.value.map((t) => ({
  name: `settle:${t.key}`,
  title: t.label,
  shortLabel: TAB_RAIL_META[t.key].shortLabel,
  icon: TAB_RAIL_META[t.key].icon,
  active: tab.value === t.key,
  onSelect: () => selectTab(t.key),
}))))

const hasFilterRail = useFilterRail(computed<FilterRailConfig | null>(() => (
  tab.value === 'bill'
    ? {
      searchEnabled: true,
      search: bKeyword.value,
      searchPlaceholder: SETTLE_SEARCH_PLACEHOLDER,
      onUpdateSearch: (v) => { bKeyword.value = v },
      cols: billCols,
      colFilters: bColFilters.value,
      conflictCols: bConflictCols.value,
      facetLoader: bFacetLoader,
      priorityCols: ['payMonth', 'state', 'payer', 'sup'],
      onUpdateColFilters: (next) => { bColFilters.value = next },
      onClearAll: clearBillFilters,
    }
    : null
)))

useTopbarActions(computed<TopbarActionItem[]>(() => (
  tab.value === 'bill' && auth.hasPoint(PT['bill.note'])
    ? [{
      id: 'export-bills',
      label: '导出筛选结果',
      icon: Download,
      onClick: exportBillsFiltered,
    }]
    : []
)))
</script>

<template>
  <div class="page-bounded">
    <!-- 0924-2 第 6 条：页头的「发起结算申请」去掉了 —— 发起一律从项目详情走（项目详情「结算申请」
         页签 / 供应商行上的「发起结算」），那里项目与供应商是现成的。被退回的单「重新提交」仍在
         行上，站内消息的 ?new=1 老链接照旧能开表单（见 onMounted） -->
    <PageHeader title="结算管理" />

    <DataLoadBanner
      tag="settles"
      :retry="() => void ensureSettlesBoot()"
    />
    <!-- 结算记录新读口 (按发起人隔离) 失败显式化; 与面板同走 mySettles 标签 -->
    <DataLoadBanner
      tag="mySettles"
      :retry="() => void ensureMySettlesBoot()"
    />
    <div
      v-if="tabErr"
      class="flex-none rounded-[9px] border border-down/30 bg-down/5 px-4 py-2.5 text-[12.5px] font-semibold text-down"
    >
      {{ tabErr }}
    </div>

    <OptionalPageTabs
      v-if="tabs.length"
      :enabled="!hasSubTabsRail"
      wrapper-class="contents"
      :tabs="tabs"
      :active="tab"
      bounded
      @select="selectTab"
    >
      <!-- 一级签组件面板包 KeepAlive: 互切回来筛选/排序/页码保留 (2026-12-18 列表筛选返回保留刀);
           结算单筛选状态住父页内联, 不在此缓存面 -->
      <KeepAlive>
        <SettleRecordPanel
          v-if="tab === 'record'"
          ref="recordRef"
          @edit="openEdit"
          @edit-batch="openEditBatch"
        />

        <SettleUrgePanel
          v-else-if="tab === 'urge'"
          :sub="urgeSub"
        />
      </KeepAlive>

      <!-- ② 结算单 (F82 发起入口在本页签；「待申请」二级子标签按甲方 0923-2#1 落在页签①申请列表内，
         草稿=待申请、非草稿合并按流程节点区分 —— 付款许可模型的旧「待申请」区不复活，见 F154) -->
      <template v-if="tab === 'bill'">
        <div
          v-if="billTabs.length > 0"
          class="mb-2.5 flex items-center gap-1.5"
        >
          <button
            v-for="bt in billTabs"
            :key="bt.key"
            type="button"
            class="btn xs"
            :class="billTab === bt.key ? 'blue' : 'ghost'"
            @click="pickBillTab(bt.key)"
          >
            {{ bt.label }}
          </button>
        </div>
        <!-- 发起横幅与按钮已随发起权单源收供应商摘除 (2026-10-20 拍板): 主站零入口连「待发」提示
           也不留, 财务看进度走申请行「已结算」状态 (挂单号=已成单); 发起只在供应商门户 -->
        <!-- 结算单签: 筛选迁至左侧 182px 筛选栏 (hide-top-bar), 导出所选收编至底部悬浮批量操作栏 -->
        <ListPane
          v-model:search="bKeyword"
          v-model:col-filters="bColFilters"
          v-model:sort="bSort"
          v-model:page="bPage"
          v-model:page-size="bPageSize"
          v-model:selected="bSelected"
          header-filter
          :search-enabled="!hasFilterRail"
          :hide-top-bar="hasFilterRail"
          :search-placeholder="SETTLE_SEARCH_PLACEHOLDER"
          selectable
          :cols="billCols"
          :rows="filteredBills"
          :facet-loader="bFacetLoader"
          :conflict-cols="bConflictCols"
          :filter-epoch="bFilterEpoch"
          :row-key="(b: SettleBill) => b.id"
          min-width="min-w-[940px]"
          empty-text="没有符合条件的结算单"
          @reset="clearBillFilters"
          @act="onBillAct"
        >
          <template #batch-actions>
            <button
              type="button"
              class="btn blue xs"
              @click="exportBills"
            >
              导出所选
            </button>
          </template>
          <template #cell-id="{ row }">
            {{ row.id }}
            <span
              v-if="row.supplement"
              v-oa-tip="'延期完成的申请事后再结：同一供应商 × 付款月 × 打款公司的第二张及以后，独立盖章、独立付款'"
              class="badge warn plain ml-1.5"
            >补结算</span>
          </template>
          <template #cell-payMonth="{ row }">
            <div>{{ row.payMonth }}</div>
            <div class="text-[11.5px] text-ink-3">
              周期 {{ row.periods.join('、') }}
            </div>
          </template>
          <template #cell-amount="{ row }">
            <div class="num">
              {{ money(row.amount) }}
            </div>
            <div
              v-if="(row.paidAmount ?? 0) > 0"
              class="text-[11.5px] leading-[1.6] text-ink-3"
            >
              已付 {{ money(row.paidAmount ?? 0) }}{{ unpaidOf(row) > 0 ? ` / 待付 ${money(unpaidOf(row))}` : '' }}
            </div>
          </template>
          <template #cell-batch="{ row }">
            <div class="num">
              {{ money(row.mid) }} / {{ money(row.end) }}
            </div>
            <div
              v-if="row.batchNote"
              class="text-[11.5px] leading-[1.6] text-ink-3"
            >
              {{ row.batchNote }}
            </div>
          </template>
          <template #cell-mats="{ row }">
            <div class="text-[12px]">
              盖章件
              <span
                class="badge plain ml-1"
                :class="row.stampFiles.length ? 'up' : ''"
              >{{ row.stampFiles.length ? `${row.stampFiles.length} 份` : '缺' }}</span>
            </div>
            <div class="mt-1 text-[12px]">
              发票
              <span
                class="badge plain ml-1"
                :class="row.invFiles.length ? 'up' : ''"
              >{{ row.invFiles.length ? `${row.invFiles.length} 张` : '缺' }}</span>
            </div>
          </template>
          <template #cell-payNote="{ row }">
            <span
              v-if="row.payNote"
              class="block break-words text-ink-2"
            >{{ row.payNote }}</span>
            <span
              v-else
              class="text-ink-3"
            >—</span>
          </template>
          <template #cell-state="{ row }">
            <span
              class="badge"
              :class="billTone(row.state)"
            >{{ row.state }}</span>
            <div
              v-if="billRest(row)"
              class="mt-1 text-[11.5px] leading-[1.6] text-ink-3"
            >
              后续：{{ billRest(row) }}
            </div>
            <div
              v-if="row.rejectNote"
              class="mt-1 text-[11.5px] leading-[1.6] text-ink-3"
            >
              {{ row.rejectNote }}
            </div>
          </template>
          <template #foot>
            <tr class="border-t border-line font-semibold text-ink">
              <td />
              <td colspan="5">
                合计
              </td>
              <td class="num">
                {{ money(billTotal) }}
              </td>
              <td colspan="5" />
            </tr>
          </template>
        </ListPane>
        <div
          v-if="billMsg"
          class="flex-none rounded-[9px] bg-info-soft px-4 py-2.5 text-[12.5px] font-semibold text-accent"
        >
          {{ billMsg }}
        </div>
      </template>
    </OptionalPageTabs>

    <!-- 无页签权限空态: 一个一级页签点都没有 (红线 E5 事实陈述, 不写指引词面; 照 payroll 先例) -->
    <div
      v-else
      class="rounded-[10px] border border-dashed border-line px-6 py-16 text-center text-[13px] text-ink-3"
    >
      当前账号没有结算页面的访问权限
    </div>


    <!-- 发起弹窗：页头按钮已删（0924-2 第 6 条），这里剩三个入口 —— 站内消息 ?new=1 的老链接、
         行上「修改重提」（传 exist）、汇总行「编辑」（传 batch 按批预填, V236 刀③）, 同一份表单的三个形态 -->
    <ProjSettleInitModal
      :open="applyOpen"
      :project="applyProject"
      :sup-id="applyPresetSup"
      :exist="editApply"
      :batch="editBatch"
      @close="closeApply"
      @saved="onApplySaved"
    />


    <!-- 结算单详情抽屉（F82 重建为 SRC billOpen 形态）: 页脚动作往外发事件，写动作在 SettleBillActModal -->
    <SettleBillDetailModal
      :bill="billDetail"
      @close="billDetailId = ''"
      @act="onDrawerAct"
      @download-word="void billDownloadWord(billDetail)"
      @download-invoices="onDrawerInvoices"
    />

    <!-- 待付款记录备注弹窗 -->
    <SettleBillRemarkModal
      :bill="billRemark"
      @close="billRemarkId = ''"
      @save="saveBillPayNote"
    />

    <!-- 结算单动作: 财务审批通过/退回、上传材料并确认、财务确认/驳回、标记付款结果、重新发起付款 -->
    <SettleBillActModal
      :act="actState?.k ?? ''"
      :bill="actBill"
      @close="actState = null"
      @saved="onActSaved"
    />
  </div>
</template>
