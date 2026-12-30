<script setup lang="ts">
// 客户详情(独立路由 /customer/:id) — 样式统一刀3: 原两栏(左卡堆 + 右 320px 应收概览)拆掉,
// 收敛成 PageTabs(概览/合同/项目/开票, 概览居首), 概览 = 看板形态(KpiStrip 可点跳签 + 开票趋势图 + KvGrid 信息卡)。
// 0924-01: 基础信息键序照 SRC CustomerDetail —— 删 对接人/联系电话, 加「商务负责人」(空=未指定);
// 2026-12-07: 合作信息加「对接人」(新姓名名单, 顿号连接; 旧单值 contact 不展示)
//          开票信息按「整条空白不算」计数与渲染, 与列表同一口径 (刀3 并入概览 KvGrid 分节)。
// 客户合同卡(F01): 读写复用 contracts.ts 单源, 新建/编辑复用 ContractModal(客户锁定); 刀3 起「新建合同」落合同签工具行(按钮铁律)。
// 接线后(D-cust): CUSTOMERS 是 reactive 数组, 换水/回灌都原地 mutate → 不再需要 tick 手动踢重算(评审 L88 债)
// 开票签 = 本客户销项发票台账 (data/invoices 单源, ar 域; 「年度开票」指标与趋势图同源)。
import { computed, ref, shallowRef } from 'vue'
import { FileText, FolderKanban, Lock, Pencil, Plus, ReceiptText, Unlock, Wallet } from 'lucide-vue-next'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import PageHeader from '@/components/PageHeader.vue'
import Banner from '@/components/Banner.vue'
import MasterDeleteModal from '@/components/MasterDeleteModal.vue'
import CustomerOverviewTab from '@/views/customer/CustomerOverviewTab.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import type { KvSectionData } from '@/components/KvGrid.vue'
import ListPane from '@/components/ListPane.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ContractModal from '@/components/ContractModal.vue'
import CustomerDrawer from '@/components/CustomerDrawer.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import type { PaneJump } from '@/composables/usePaneJump'
import type { ColumnFilterMap } from '@/biz/tableFilter'
import { useDetailHeader, useDetailRail } from '@/components/detailRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { CUSTOMER_DETAIL_TABS, buildCustomerDetailSubTabs } from '@/views/customer/customerDetailTabs'
import {
  CONTRACT_ACTIVE,
  CONTRACT_STATUS_BADGE,
  contractProgress,
  contractStatus,
} from '@/biz/contracts'
import { arIsOverdue } from '@/biz/receivables'
import { CONTRACTS, type Contract, refreshContracts } from '@/data/contracts'
import {
  CUSTOMERS,
  compactInvoices,
  ensureCustomersBoot,
  refreshCustomers,
  setCustomerStatus,
} from '@/data/customers';
import {
  AR_STATES,
  CUSTOMER_STATES,
  INVOICE_DIRS,
  PAY_STATES,
  PROJECT_STATES,
} from '@/biz/state-texts.gen';
import { custBizOwners } from '@/biz/people'
import { submitWithToast } from '@/stores/toast'
import { applyMasterDelete } from '@/data/masterDelete'
import { PROJECTS, pmText, projPms } from '@/data/projects'
import { projectDone } from '@/biz/pricing'
import { RECEIVABLES } from '@/data/receivables'
import { INVOICES, refreshArs, type Invoice } from '@/data/invoices'
import { custShortText, intFmt as money, todayText } from '@/utils/format'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'
import type { BucketRow } from '@/biz/chart'

const auth = useAuthStore()
const router = useRouter()

/** 关联项目整行进项目详情 (名称列不做链接) */
function goProject(id: string): void {
  void router.push(`/project/${id}`)
} // P2 按钮闸: 客户编辑/停启 = customer.edit, 合同编辑 = contract.edit (后端端点挂点)

const route = useRoute()

const cust = computed(() => CUSTOMERS.find((c) => c.id === String(route.params.id)))
/** 删除审批在途 (V327): 主档+子表全锁, 页头标「删除审核中」 */
const delPending = computed(() => Boolean(cust.value?.deletePending))

/** 商务负责人 (0924-01): 可多位, 顿号连接; 空 = 未指定 */
const bizText = computed(() => custBizOwners(cust.value).join('、'))
/** 开票资料(抬头): 整条空白的不算 —— 与列表「N 条」同一口径 */
const invRows = computed(() => compactInvoices(cust.value?.invoices))

// —— 页签 (概览居首; 「联系人」签不做: 页面本来就没有联系人数据, 不新造) ——
const TABS = CUSTOMER_DETAIL_TABS
const pane = shallowRef<string>('overview')

const projRows = computed(() => {
  const cu = cust.value
  if (!cu) return []
  return PROJECTS.filter((p) => p.customer === cu.id).map((p) => ({
    p,
    done: projectDone(p),
    ar: RECEIVABLES.filter((r) => r.proj === p.id).reduce((s, r) => s + r.amount, 0),
  }))
})

/** 本客户的合同 (contracts.ts 单源现算过滤) */
const custContracts = computed(() => {
  const cu = cust.value
  return cu ? CONTRACTS.filter((c) => c.customer === cu.id) : []
})

const arRows = computed(() => {
  const cu = cust.value
  if (!cu) return []
  return RECEIVABLES.filter((r) => r.customer === cu.id)
})

const totalAr = computed(() => arRows.value.reduce((s, r) => s + r.amount, 0))
/** 未回款应收 (余额口径) 与超期笔数 —— 原右栏应收概览的数字并入概览 KpiStrip */
const openArRows = computed(() => arRows.value.filter((r) => r.state !== AR_STATES.paid))
const overdueArRows = computed(() => openArRows.value.filter((r) => arIsOverdue(r)))

/** 本客户销项发票台账 (data/invoices 单源; 开票签、年度开票指标与趋势图共用) */
const custInvoices = computed(() => {
  const cu = cust.value
  if (!cu) return []
  return INVOICES
    .filter((v) => v.dir === INVOICE_DIRS.out && v.customer === cu.id)
    .sort((a, b) => b.date.localeCompare(a.date))
})

/** 年度开票 = 今年开票合计 (今天取 utils/format 单源, 前缀比对年份) */
const yearInvRows = computed(() => {
  const y = todayText().slice(0, 4)
  return custInvoices.value.filter((v) => v.date.startsWith(y))
})

/** 开票趋势: 按月合计 (含税), 取最近 6 个月 */
const invTrend = computed<BucketRow[]>(() => {
  const by = new Map<string, number>()
  for (const v of custInvoices.value) {
    const m = v.date.slice(0, 7)
    by.set(m, (by.get(m) ?? 0) + v.amount)
  }
  return [...by.entries()]
    .sort((a, b) => a[0].localeCompare(b[0]))
    .slice(-6)
    .map(([m, sum]) => ({ label: m.slice(2), value: sum }))
})

// —— 开票签极简顶栏搜索 + 表头筛选 (KpiStrip 下钻直写 invColFilters.pay 联动收窄其余列候选) ——
const invKeyword = ref('')
const invColFilters = ref<ColumnFilterMap>({})
const invBaseRows = computed(() => {
  const kw = invKeyword.value.trim()
  return kw ? custInvoices.value.filter((v) => v.no.includes(kw)) : custInvoices.value
})

function jump(t: PaneJump): void {
  const payTarget = typeof t.patch?.pay === 'string' ? t.patch.pay : ''
  if (payTarget) {
    const cur = invColFilters.value.pay?.values ?? []
    const alreadyOn = pane.value === t.pane && cur.length === 1 && cur[0] === payTarget
    if (alreadyOn) {
      const next = { ...invColFilters.value }
      delete next.pay
      invColFilters.value = next
      return
    }
    invColFilters.value = { ...invColFilters.value, pay: { values: [payTarget] } }
  }
  pane.value = t.pane
}

/** 概览 KPI 带 (看板签同款): 点卡 ↗ 跳本页业务签, 再点取消该卡写入的筛选 */
const kpiItems = computed<KpiStripItem[]>(() => {
  const open = openArRows.value
  const overdue = overdueArRows.value.length
  return [
    {
      label: '应收余额',
      value: money(open.reduce((s, r) => s + r.amount, 0)),
      unit: '元',
      subs: [`累计 ${money(totalAr.value)}`, `未回 ${open.length} 笔`, ...(overdue ? [`超期 ${overdue} 笔`] : [])],
      tone: overdue ? 'warn' : '',
      icon: Wallet,
      iconSoft: overdue ? 'bg-warn-soft' : 'bg-info-soft',
      iconText: overdue ? 'text-warn' : 'text-accent',
      jump: { pane: 'invoices', patch: { pay: PAY_STATES.unpaid } },
    },
    {
      label: '生效合同',
      value: custContracts.value.filter((c) => contractStatus(c) === CONTRACT_ACTIVE).length,
      unit: '份',
      subs: [`共 ${custContracts.value.length} 份`],
      icon: FileText,
      jump: { pane: 'contracts' },
    },
    {
      label: '在跟项目',
      value: projRows.value.filter((r) => r.p.state !== PROJECT_STATES.done).length,
      unit: '个',
      subs: [`合计 ${projRows.value.length} 个`],
      icon: FolderKanban,
      jump: { pane: 'projects' },
    },
    {
      label: '年度开票',
      value: money(yearInvRows.value.reduce((s, v) => s + v.amount, 0)),
      unit: '元',
      subs: [`${yearInvRows.value.length} 张`],
      icon: ReceiptText,
      jump: { pane: 'invoices' },
    },
  ]
})

/** 概览信息卡 = KvGrid V2 分节: 基本信息 / 合作信息 / 每条开票抬头 (每节 ≤6 字段) */
const kvSections = computed<KvSectionData[]>(() => {
  const c = cust.value
  const secs: KvSectionData[] = [
    {
      title: '基本信息',
      items: [
        { k: '客户名称', v: c?.name ?? '' },
        { k: '客户简称', v: custShortText(c?.short, c?.name) },
        { k: '客户代号', v: c?.code ?? '' },
        { k: '行业', v: c?.industry.join('、') ?? '' },
      ],
    },
    {
      title: '合作信息',
      items: [
        { k: '商务负责人', v: bizText.value || '未指定' },
        { k: '对接人', v: c?.contacts.map((x) => x.name).join('、') || '—' },
        { k: '状态', v: c?.status ?? '' },
        { k: '备注', v: c?.note || '—' },
      ],
    },
  ]
  if (!invRows.value.length) {
    secs.push({ title: '开票信息', items: [{ k: '开票抬头', v: '还没有开票信息', wide: true }] })
    return secs
  }
  for (const [n, inv] of invRows.value.entries()) {
    const title = `开票信息 ${n + 1}${n === 0 ? '（默认）' : ''}`
    secs.push({
      title,
      items: [
        { k: '发票抬头', v: inv.title || '—', wide: true },
        { k: '纳税人识别号', v: inv.taxNo || '—' },
        { k: '开票电话', v: inv.tel || '—' },
        { k: '开户行', v: inv.bank || '—' },
        { k: '银行账号', v: inv.acct || '—' },
      ],
    })
    secs.push({
      title: `${title} · 地址`,
      items: [
        { k: '开票地址', v: inv.addr || '—', wide: true },
        { k: '邮寄地址', v: inv.mail || '—', wide: true },
      ],
    })
  }
  return secs
})

/** 签角标 (顺序对齐 TABS; 0 不显示) */
const tabBadges = computed<(number | undefined)[]>(() => [
  undefined,
  custContracts.value.length || undefined,
  projRows.value.length || undefined,
  custInvoices.value.length || undefined,
])

// —— 列表 (OaTable 刀3批3; 详情页不挂视口帽, 无分页小列表迁后带统一分页 —— 批2 personneldetail 先例) ——
const projPage = shallowRef(1)
const projPageSize = shallowRef(20)
const ctPage = shallowRef(1)
const ctPageSize = shallowRef(20)
const invPage = shallowRef(1)
const invPageSize = shallowRef(20)

/** 关联项目行 = 项目 + 现算完成量/应收 (模板 rowKey 也要引, 收具名类型 —— 模板属性里写不开对象类型字面量) */
type ProjRow = { p: (typeof PROJECTS)[number], done: number, ar: number }

const projCols: OaCol<ProjRow>[] = [
  { key: 'name', title: '项目', filterType: 'text', filterValue: (r) => r.p.name, sortValue: (r) => r.p.name },
  { key: 'pm', title: '负责人', filterType: 'multi', text: (r) => pmText(r.p) || '—', filterValues: (r) => projPms(r.p) },
  { key: 'state', title: '状态', filterType: 'enum', filterValue: (r) => r.p.state },
  { key: 'done', title: '完成量', num: true, filterType: 'num', filterValue: (r) => r.done, sortValue: (r) => r.done, text: (r) => money(r.done) },
  { key: 'ar', title: '应收', num: true, filterType: 'num', filterValue: (r) => r.ar, sortValue: (r) => r.ar, text: (r) => money(r.ar) },
]

const ctCols: OaCol<Contract>[] = [
  { key: 'name', title: '合同', filterType: 'text', filterValue: (c) => c.name, sortValue: (c) => c.name },
  { key: 'amount', title: '合同额', num: true, strong: true, filterType: 'num', filterValue: (c) => Number(c.amount), sortValue: (c) => Number(c.amount), text: (c) => money(Number(c.amount)) },
  { key: 'got', title: '已回款', num: true, filterType: 'num', filterValue: (c) => contractProgress(c, RECEIVABLES).got, sortValue: (c) => contractProgress(c, RECEIVABLES).got },
  { key: 'st', title: '状态', type: 'badge', filterType: 'enum', text: (c) => contractStatus(c), tone: (c) => CONTRACT_STATUS_BADGE[contractStatus(c)] },
  { key: 'op', title: '操作', width: 'w-[70px]', type: 'actions', acts: () => (auth.hasPoint(PT['contract.edit']) ? [{ k: 'edit', t: '编辑', icon: 'pencil' }] : []) },
]

const invCols: OaCol<Invoice>[] = [
  { key: 'no', title: '发票号', strong: true, filterType: 'text' },
  { key: 'date', title: '开票日期', filterType: 'date' },
  { key: 'proj', title: '关联项目', filterType: 'enum', filterValue: (v) => v.proj || '', text: (v) => v.proj || '—' },
  { key: 'type', title: '类型', filterType: 'enum' },
  { key: 'amount', title: '金额（元）', num: true, filterType: 'num', filterValue: (v) => v.amount, sortValue: (v) => v.amount, text: (v) => money(v.amount) },
  { key: 'pay', title: '收款状态', filterType: 'enum' },
]

function onCtAct(c: Contract, k: string): void {
  if (k === 'edit') editContract(c)
}

// —— 客户合同 新建/编辑弹窗 (客户锁定当前详情页客户) ——
const contractModal = ref(false)
const editingContract = ref<Contract | null>(null)

function newContract(): void {
  if (delPending.value) return
  editingContract.value = null
  contractModal.value = true
}

function editContract(c: Contract): void {
  if (delPending.value) return
  editingContract.value = c
  contractModal.value = true
}

const drawerOpen = ref(false)
const statusBusy = ref(false)
const deleteOpen = shallowRef(false)

/** 删除申请已提交: 重拉客户行拿到 deletePending 锁态 */
function onDeleteSubmitted(): void {
  void refreshCustomers()
}

function submitDelete(id: string, reason: string): Promise<void> {
  return applyMasterDelete('customer', id, reason)
}

/** 停/启用走数据层: mock 轨原地改, API 轨等 /api/customer/status 返回行回灌; 成败响由门面收口 */
async function toggleStatus(): Promise<void> {
  const c = cust.value
  if (!c || statusBusy.value) return
  statusBusy.value = true
  const target = c.status === CUSTOMER_STATES.active ? '停用' : '启用' // 目标值 await 前定 (原地改后 c.status 已是新值)
  await submitWithToast(() => setCustomerStatus(c.id, target), `已${target}`)
  statusBusy.value = false
}

const hasDetailHeader = useDetailHeader(() => {
  const c = cust.value
  if (!c) return null
  return {
    title: custShortText(c.short, c.name),
    backTo: '/customers',
    badges: [
      { label: `代号 ${c.code}`, tone: 'teal' },
      { label: c.status, tone: c.status === CUSTOMER_STATES.active ? 'up' : 'down' },
      ...(delPending.value ? [{ label: '删除审核中', tone: 'warn' }] : []),
    ],
  }
})

const hasDetailRail = useDetailRail(() => {
  if (!cust.value) return null
  return {
    items: buildCustomerDetailSubTabs(custContracts.value.length, projRows.value.length, custInvoices.value.length),
    activeKey: pane.value,
    onSelect: (key: string) => { pane.value = key },
  }
})

useTopbarActions(() => {
  const c = cust.value
  if (!c) return []
  const items: TopbarActionItem[] = []
  if (pane.value === 'contracts' && auth.hasPoint(PT['contract.edit'])) {
    items.push({ id: 'cust-new-contract', label: '新建合同', icon: Plus, primary: true, disabled: delPending.value, onClick: newContract })
  }
  if (pane.value === 'projects') {
    items.push({ id: 'cust-all-projects', label: '全部项目', onClick: () => void router.push('/projects') })
  }
  if (auth.hasPoint(PT['customer.edit'])) {
    items.push({ id: 'cust-edit', label: '编辑', icon: Pencil, disabled: delPending.value, onClick: () => { drawerOpen.value = true } })
    items.push({
      id: 'cust-toggle',
      label: statusBusy.value ? '处理中…' : (c.status === CUSTOMER_STATES.active ? '停用' : '启用'),
      icon: c.status === CUSTOMER_STATES.active ? Lock : Unlock,
      disabled: statusBusy.value || delPending.value,
      loading: statusBusy.value,
      secondary: true,
      onClick: () => void toggleStatus(),
    })
  }
  if (auth.hasPoint(PT['customer.delete']) && !delPending.value) {
    items.push({
      id: 'cust-delete',
      label: '申请删除',
      disabled: c.status !== CUSTOMER_STATES.disabled,
      secondary: true,
      onClick: () => { deleteOpen.value = true },
    })
  }
  return items
})

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11, 含首挂): 客户主档 + 合同 + ar 域(应收/发票台账)一起重发 GET,
// 原首屏兜底换水挪进 activated (首启不双请求); 失败静默走 BOOT_ERRORS 警示条
useKeepAliveRefresh(() => {
  void refreshCustomers()
  void refreshContracts() // 合同签读 GET /api/contracts(customers 域开关, 关闭时空操作)
  void refreshArs() // 概览指标/开票签读 GET /api/receivables + /api/invoices(ar 域开关)
})
</script>

<template>
  <DataLoadBanner
    tag="customers"
    :retry="() => void ensureCustomersBoot()"
  />
  <DataLoadBanner
    tag="contracts"
    :retry="() => void refreshContracts()"
  />
  <DataLoadBanner
    tag="ar"
    :retry="() => void refreshArs()"
  />
  <div v-if="cust">
    <!-- 详情页头: 主框架内收敛至单行顶栏，独立挂载保留 PageHeader -->
    <PageHeader
      v-if="!hasDetailHeader"
      class="mb-5"
      :title="custShortText(cust.short, cust.name)"
      back="/customers"
      :subtitle="cust.name"
      detail
    >
      <template #title-side>
        <span class="badge teal">代号 {{ cust.code }}</span>
        <span :class="cust.status === CUSTOMER_STATES.active ? 'badge up' : 'badge down'">{{ cust.status }}</span>
        <span
          v-if="delPending"
          class="badge warn"
        >删除审核中</span>
      </template>
      <template #tab-actions>
        <button
          v-if="pane === 'contracts' && auth.hasPoint(PT['contract.edit'])"
          class="btn primary"
          :disabled="delPending"
          @click="newContract"
        >
          <Plus class="h-4 w-4" />新建合同
        </button>
        <RouterLink
          v-if="pane === 'projects'"
          to="/projects"
          class="btn"
        >
          全部项目 →
        </RouterLink>
      </template>
      <button
        v-if="auth.hasPoint(PT['customer.edit'])"
        class="btn"
        :disabled="delPending"
        @click="drawerOpen = true"
      >
        <Pencil class="h-4 w-4" /> 编辑
      </button>
      <button
        v-if="auth.hasPoint(PT['customer.edit'])"
        class="disabled:opacity-60"
        :class="cust.status === CUSTOMER_STATES.active ? 'btn danger' : 'btn blue'"
        :disabled="statusBusy || delPending"
        @click="toggleStatus"
      >
        <Lock
          v-if="cust.status === CUSTOMER_STATES.active"
          class="h-4 w-4"
        />
        <Unlock
          v-else
          class="h-4 w-4"
        />
        {{ statusBusy ? '处理中…' : (cust.status === CUSTOMER_STATES.active ? '停用' : '启用') }}
      </button>
      <button
        v-if="auth.hasPoint(PT['customer.delete']) && !delPending"
        v-oa-tip="cust.status !== CUSTOMER_STATES.disabled ? '客户须先停用才能申请删除' : ''"
        class="btn danger"
        :disabled="cust.status !== CUSTOMER_STATES.disabled"
        @click="deleteOpen = true"
      >
        申请删除
      </button>
    </PageHeader>

    <OptionalPageTabs
      :enabled="!hasDetailRail"
      :tabs="TABS"
      :active="pane"
      :badges="tabBadges"
      @select="pane = $event"
    >
      <Banner
        v-if="delPending"
        tone="warn"
      >
        删除审核中：该客户及开票信息/对接人/合同已锁定，暂不可修改
      </Banner>
      <!-- 概览签 = 看板形态 (子件 CustomerOverviewTab): 抽出后本页不再 KpiStrip 与表格共现 -->
      <CustomerOverviewTab
        v-if="pane === 'overview'"
        :kpis="kpiItems"
        :trend="invTrend"
        :sections="kvSections"
        @pick="jump"
      />

      <!-- 合同签: 一卡两段 ListPane (新建合同在页头签级槽, 计数归 TablePager) -->
      <template v-else-if="pane === 'contracts'">
        <ListPane
          v-model:page="ctPage"
          v-model:page-size="ctPageSize"
          header-filter
          :cols="ctCols"
          :rows="custContracts"
          :row-key="(c: Contract) => c.id"
          :row-click="editContract"
          empty-text="暂无客户合同"
          @act="onCtAct"
        >
          <template #empty>
            <div class="py-6">
              <div class="mx-auto grid h-11 w-11 place-items-center rounded-[9px] bg-accent-soft">
                <FileText class="h-5 w-5 text-accent" />
              </div>
              <div class="mt-2.5 text-[13px] font-semibold text-ink">
                还没有合同
              </div>
            </div>
          </template>
          <template #cell-name="{ row }">
            <div class="text-[13px] font-semibold text-ink">
              {{ row.name }}
            </div>
            <div class="mt-0.5 text-[11.5px] text-ink-3">
              {{ row.no }} · {{ row.kind }} · {{ row.projectIds.length ? `挂 ${row.projectIds.length} 个项目` : '未挂项目' }}
            </div>
          </template>
          <template #cell-got="{ row }">
            <div class="num">
              {{ money(contractProgress(row, RECEIVABLES).got) }}
            </div>
            <div class="mt-0.5 text-[11px] text-ink-3">
              {{ contractProgress(row, RECEIVABLES).plan ? Math.round(contractProgress(row, RECEIVABLES).got / contractProgress(row, RECEIVABLES).plan * 100) : 0 }}%
            </div>
          </template>
        </ListPane>
      </template>

      <!-- 项目签: 一卡两段 ListPane (「全部项目 →」在页头签级槽, 计数归 TablePager) -->
      <template v-else-if="pane === 'projects'">
        <ListPane
          v-model:page="projPage"
          v-model:page-size="projPageSize"
          header-filter
          :cols="projCols"
          :rows="projRows"
          :row-key="(r: ProjRow) => r.p.id"
          :row-click="(r: ProjRow) => goProject(r.p.id)"
          empty-text="暂无关联项目"
        >
          <template #cell-name="{ row }">
            <div class="font-semibold text-ink">
              {{ row.p.name }}
            </div>
            <div class="mt-0.5 text-[11.5px] text-ink-3">
              {{ row.p.id }}
            </div>
          </template>
          <template #cell-state="{ row }">
            <span class="tag-chip">{{ row.p.state }}</span>
          </template>
        </ListPane>
      </template>

      <!-- 开票签: 本客户销项发票台账 (极简顶栏 + 表头合并排序筛选; 应收余额 KPI 下钻写入 invColFilters.pay) -->
      <ListPane
        v-else
        v-model:search="invKeyword"
        v-model:col-filters="invColFilters"
        v-model:page="invPage"
        v-model:page-size="invPageSize"
        header-filter
        search-enabled
        search-placeholder="搜索发票号…"
        :cols="invCols"
        :rows="invBaseRows"
        :row-key="(v: Invoice) => v.no"
        empty-text="暂无开票记录"
      />
    </OptionalPageTabs>

    <CustomerDrawer
      :open="drawerOpen"
      :customer="cust"
      @close="drawerOpen = false"
      @saved="drawerOpen = false"
    />

    <!-- 客户合同 新建/编辑弹窗: lockCustomerId 锁定当前客户 (原站详情内弹窗形态) -->
    <ContractModal
      :open="contractModal"
      :editing="editingContract"
      :lock-customer-id="cust.id"
      @close="contractModal = false"
      @saved="contractModal = false"
    />

    <MasterDeleteModal
      v-model:open="deleteOpen"
      kind-label="客户"
      :target-id="cust.id"
      :target-name="cust.name"
      :submit-fn="submitDelete"
      @submitted="onDeleteSubmitted"
    />
  </div>

  <div
    v-else
    class="card p-10 text-center text-[13px] text-ink-3"
  >
    客户不存在或已删除 ·
    <RouterLink
      to="/customers"
      class="text-accent hover:underline"
    >
      返回客户列表
    </RouterLink>
  </div>
</template>
