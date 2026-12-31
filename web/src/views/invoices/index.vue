<script setup lang="ts">
// 票据管理 (/invoices) — F94 明细主体: 发票明细表 (销项+进项一张表, 方向可筛)
// 数据单源: 销项直读 invoices.ts INVOICES, 进项走 settles.ts inputInvoiceRows() (含结算单附件合成行, 金额只挂第一张)
// 开票汇总表 / 客户名称映射抽屉 / 上传 PDF 入口由 F95 承接; /ar 销项·/ap 进项页签暂保留不删, 规范入口为本页
import { computed, ref, shallowRef } from 'vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { AlertTriangle, ArrowLeftRight, FileText, Plus, X } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useSubTabs } from '@/components/subTabsBridge'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail } from '@/components/filterRailBridge'
import type { RailSubTab } from '@/layouts/railLayout'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import type { OaCol } from '@/components/OaTable.vue'
import InvoiceSummaryPanel from '@/components/InvoiceSummaryPanel.vue'
import CustMapPanel from '@/components/CustMapPanel.vue'
import Drawer from '@/components/Drawer.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import {
  INVOICES,
  invoiceFileWhere,
  refreshArs,
} from '@/data/invoices';
import { PAY_STATES } from '@/biz/state-texts.gen';
import { inputInvoiceRows, refreshSettles } from '@/data/settles'
import { money } from '@/utils/format'
import { toast } from '@/stores/toast'

const tick = ref(0)
function bump(): void {
  tick.value += 1
}

// —— 合并明细行 (SRC Invoices.vue allInvoices + _who 同语义) ——
interface InvRow {
  key: string
  no: string
  date: string
  dir: '销项' | '进项'
  type: string
  who: string // 购方 / 销方显示名: 客户取简称, 进项取供应商名
  amount: number
  tax: string
  deduct: string
  pay: string
  proj: string
  from: string // 「来自结算单 …」副行; '' = 无
  file: string // 票面文件名; '' = 无票面 (本表只从结算单附件取名字、不带落盘 path，预览/下载走指路 toast)
}
function custShort(v: { customerShort?: string, customer: string }): string {
  return v.customerShort || v.customer // B5 Q-C: 吃发票行内简称 (服务端解析), 禁拉客户主档拼
}
const rows = computed<InvRow[]>(() => {
  void tick.value
  const out: InvRow[] = INVOICES
    .filter((v) => v.dir === '销项')
    .map((v) => ({
      key: `out-${v.no}`, no: v.no, date: v.date, dir: v.dir, type: v.type, who: custShort(v),
      amount: v.amount, tax: v.tax, deduct: v.deduct, pay: v.pay, proj: v.proj, from: '', file: '',
    }))
  const inn: InvRow[] = inputInvoiceRows().map((r) => ({
    key: `in-${r.key}`, no: r.no, date: r.date, dir: '进项', type: r.type, who: r.seller,
    amount: r.amount, tax: r.tax, deduct: r.deduct, pay: r.pay, proj: r.proj, from: r.from, file: r.file,
  }))
  return [...out, ...inn]
})

// —— 搜索 + 表头合并排序筛选 (默认开票日期倒序) ——
const kw = ref('')
const PAY_OPTIONS: string[] = [PAY_STATES.unpaid, PAY_STATES.paid, PAY_STATES.reversed]
const baseList = computed(() => {
  const q = kw.value.trim()
  if (!q) return rows.value
  const lq = q.toLowerCase()
  return rows.value.filter((r) => r.no.toLowerCase().includes(lq) || r.who.includes(q))
})

const page = shallowRef(1)
const pageSize = shallowRef(20)

function dirDot(dir: string): string {
  return dir === '销项' ? 'text-accent' : 'text-accent-2'
}
function payDot(pay: string): string {
  if (pay === PAY_STATES.paid) return 'text-up'
  if (pay === PAY_STATES.reversed) return 'text-down'
  return 'text-warn'
}
/** 票面预览/下载: 如实指路结算单附件 (文案单源 data/invoices invoiceFileWhere, /ap 进项发票同句) */
function fileTodo(action: string): void {
  toast(invoiceFileWhere(action))
}
/** 11 列表 (ADR 0018 表头合并排序筛选): 方向/收款状态/抵扣三色点格与票面混合格走 cell 槽 */
const invCols: OaCol<InvRow>[] = [
  { key: 'no', title: '发票号码 / 文件', width: 'w-[128px]', filterType: 'text' },
  { key: 'date', title: '开票日期', width: 'w-[94px]', filterType: 'date', tdClass: 'whitespace-nowrap text-ink-2' },
  { key: 'dir', title: '方向', width: 'w-[54px]', filterType: 'enum' },
  { key: 'type', title: '类型', width: 'w-[84px]', filterType: 'enum', tdClass: 'text-ink-2' },
  { key: 'who', title: '购方 / 销方', width: 'w-[144px]', filterType: 'enum', tdClass: 'text-ink-2' },
  { key: 'amount', title: '价税合计（含税）', width: 'w-[88px]', num: true, filterType: 'num', filterValue: (r) => r.amount, sortValue: (r) => r.amount },
  { key: 'tax', title: '税率', width: 'w-[46px]', num: true, filterType: 'enum', tdClass: 'whitespace-nowrap text-ink-2' },
  { key: 'deduct', title: '抵扣方式', width: 'w-[72px]', filterType: 'enum' },
  { key: 'pay', title: '收款状态', width: 'w-[80px]', filterType: 'enum', sortValue: (r) => PAY_OPTIONS.indexOf(r.pay) },
  { key: 'proj', title: '关联项目', width: 'w-[72px]', filterType: 'enum', filterValue: (r) => r.proj || '' },
  { key: 'file', title: '票面', width: 'w-[110px]', filterable: false, sortable: false },
]

const {
  colFilters,
  sort,
  filteredRows: filtered,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseList.value, () => invCols, {
  defaultCompare: (a, b) => b.date.localeCompare(a.date),
  topFilterKey: () => [kw.value, tick.value],
})

function resetFilters(): void {
  kw.value = ''
  clearColFilters()
}

// —— 页签 + 客户名称映射抽屉 + 上传 PDF 弹窗 (F95) ——
// P2 按钮闸 (刀5-F6) 划界: 本页写按钮不挂点闸。「上传 PDF 发票并解析」弹窗明示解析未接通、
// 不读文件不落库, writeAcl 无对应端点不发明闸; 「客户名称映射」入口=打开抽屉 (读), 抽屉内
// 行内编辑/新增按钮已在刀5-F3 挂 ar.entry (CustMapPanel 共用组件同收); 预览/下载 fileTodo 纯前端提示。
const TABS = [
  { key: 'detail', label: '发票明细' },
  { key: 'summary', label: '开票汇总表' },
] as const
type TabKey = typeof TABS[number]['key']
const tab = shallowRef<TabKey>('detail')
const mapOpen = ref(false)
const parseOpen = ref(false)
const custMapRef = ref<InstanceType<typeof CustMapPanel> | null>(null)

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11, 含首挂): 原回调只跑已备忘 boot 形同缓存
// (2026-11-05 TODO 登记点名的假接线模式) —— 改 refreshArs+refreshSettles 作废备忘真发 GET,
// 销项行 (ar 域) 与进项合成行 (settle 域) 露面见最新, 落表后 bump 踢非响应依赖重算;
// 失败静默走 BOOT_ERRORS 警示条, 滚动随签存/恢复照旧
useKeepAliveRefresh(() => {
  void Promise.all([refreshArs(), refreshSettles()]).then(() => bump())
})

useTopbarActions(computed<TopbarActionItem[]>(() => [
  { id: 'invoices-cust-map', label: '客户名称映射', icon: ArrowLeftRight, onClick: () => { mapOpen.value = true } },
  { id: 'invoices-parse-pdf', label: '上传 PDF 发票并解析', icon: FileText, primary: true, onClick: () => { parseOpen.value = true } },
]))

useFilterRail(computed(() => {
  if (tab.value !== 'detail') return null
  const dirVals = colFilters.value.dir?.values ?? []
  const activeScope = dirVals.length === 1 ? dirVals[0]! : ''
  return {
    scopes: [
      { key: '', label: '全部方向', shortLabel: '全部' },
      { key: '销项', label: '销项', shortLabel: '销项' },
      { key: '进项', label: '进项', shortLabel: '进项' },
    ],
    activeScope,
    onSelectScope: (k: string) => {
      const next = { ...colFilters.value }
      if (!k) delete next.dir
      else next.dir = { values: [k] }
      colFilters.value = next
    },
    searchEnabled: true,
    search: kw.value,
    searchPlaceholder: '搜索发票号码 / 购方 / 销方…',
    onUpdateSearch: (v: string) => { kw.value = v },
    cols: invCols,
    priorityCols: ['dir', 'date', 'pay', 'who', 'type', 'amount', 'tax', 'deduct', 'proj', 'no'],
    colFilters: colFilters.value,
    conflictCols: conflictCols.value,
    facetLoader,
    onUpdateColFilters: (next) => { colFilters.value = next },
    onClearAll: resetFilters,
  }
}))

const subTabsInRail = useSubTabs(computed<RailSubTab[]>(() => TABS.map((t) => ({
  name: `invoices:${t.key}`,
  title: t.label,
  shortLabel: t.label.slice(0, 2),
  active: tab.value === t.key,
  onSelect: () => { tab.value = t.key },
}))))
</script>

<template>
  <!-- 刀3批4 视口帽: 页根 page-bounded 收缩链, 明细卡 flex-1 内滚 -->
  <div class="page-bounded">
    <!-- 页面级动作钉页头默认槽最右 (页面模板统一线刀6: ToolRow 退役, 两钮无闸原样) -->
    <PageHeader title="票据管理" />

    <OptionalPageTabs
      :enabled="!subTabsInRail"
      wrapper-class="flex min-h-0 flex-1 flex-col"
      :tabs="TABS"
      :active="tab"
      bounded
      @select="tab = $event"
    >
      <template v-if="tab === 'detail'">
        <!-- 明细签: 筛选卡 + 表格卡由 ListPane 一体承载 (筛选值经值袋桥接, 过滤仍走本页 computed) -->
        <ListPane
          v-model:search="kw"
          v-model:col-filters="colFilters"
          v-model:sort="sort"
          v-model:page="page"
          v-model:page-size="pageSize"
          header-filter
          hide-top-bar
          :cols="invCols"
          :rows="filtered"
          :facet-loader="facetLoader"
          :conflict-cols="conflictCols"
          :filter-epoch="filterEpoch"
          :row-key="(r: InvRow) => r.key"
          empty-text="还没有发票"
          @reset="resetFilters"
        >
          <template #cell-no="{ row }">
            <span class="font-mono font-bold text-ink">{{ row.no }}</span>
            <div
              v-if="row.from"
              class="mt-0.5 text-[11.5px] text-ink-3"
            >
              {{ row.from }}
            </div>
          </template>
          <template #cell-dir="{ row }">
            <span
              class="inline-flex items-center gap-1.5 text-[12.5px] font-semibold"
              :class="dirDot(row.dir)"
            ><span
              class="h-[7px] w-[7px] rounded-full"
              :class="row.dir === '销项' ? 'bg-accent' : 'bg-accent-2'"
            />{{ row.dir }}</span>
          </template>
          <template #cell-amount="{ row }">
            <span
              class="font-semibold"
              :class="row.amount < 0 ? 'text-down' : 'text-ink'"
            >{{ money(row.amount) }}</span>
          </template>
          <template #cell-deduct="{ row }">
            <span class="inline-flex items-center gap-1.5 text-[12.5px] text-ink-2"><span class="h-[7px] w-[7px] rounded-full bg-ink-3" />{{ row.deduct }}</span>
          </template>
          <template #cell-pay="{ row }">
            <span
              class="inline-flex items-center gap-1.5 text-[12.5px] font-semibold"
              :class="payDot(row.pay)"
            ><span
              class="h-[7px] w-[7px] rounded-full"
              :class="row.pay === PAY_STATES.paid ? 'bg-up' : row.pay === PAY_STATES.reversed ? 'bg-down' : 'bg-warn'"
            />{{ row.pay }}</span>
          </template>
          <template #cell-proj="{ row }">
            <!-- 名称不做单独链接: 行无独立详情目标, 纯文本列 (样式漏网清剿刀A rowclick-policy) -->
            <span
              v-if="row.proj"
              class="font-mono text-[12px] font-semibold text-ink-2"
            >
              {{ row.proj }}
            </span>
            <span
              v-else
              class="text-ink-3"
            >—</span>
          </template>
          <template #cell-file="{ row }">
            <div
              v-if="row.file"
              class="flex flex-wrap items-center justify-end gap-1.5"
            >
              <button
                class="btn blue sm"
                @click="fileTodo('预览')"
              >
                预览
              </button>
              <button
                class="btn blue sm"
                @click="fileTodo('下载')"
              >
                下载
              </button>
            </div>
            <span
              v-else
              v-oa-tip="'这张票没有上传的票面文件'"
              class="text-[12.5px] text-ink-3"
            >—</span>
          </template>
        </ListPane>
      </template>

      <!-- 页签二: 开票汇总表（与 /ar 共用 InvoiceSummaryPanel） -->
      <InvoiceSummaryPanel v-else />
    </OptionalPageTabs>

    <!-- 客户名称映射抽屉（与 /ar 共用 CustMapPanel）— 壳收编通用 Drawer (Z3): 宽 720 / z-50 缺省 / 内容区自滚保真 (max-h-full 内滚, header·footer 定住) -->
    <Drawer
      v-if="mapOpen"
      :open="mapOpen"
      title="客户名称映射"
      size="md"
      module="finance"
      @close="mapOpen = false"
    >
      <div>
        <CustMapPanel ref="custMapRef" />
      </div>

      <template #footer>
        <div class="flex items-center justify-end gap-2">
          <button
            class="btn"
            @click="mapOpen = false"
          >
            <X class="h-[14px] w-[14px]" /> 关闭
          </button>
          <button
            class="btn primary"
            @click="custMapRef?.openAdd()"
          >
            <Plus class="h-[14px] w-[14px]" /> 新增映射
          </button>
        </div>
      </template>
    </Drawer>

    <!-- 上传 PDF 发票并解析（入口留着，解析未接通）
         (K3: 自绘居中壳收编 ConfirmBox 单钮形态 —— cancel-text="" 不渲染取消钮, 副题与三段说明走默认 slot) -->
    <ConfirmBox
      v-if="parseOpen"
      title="上传 PDF 发票"
      ok-text="知道了"
      cancel-text=""
      ok-variant="primary"
      @ok="parseOpen = false"
    >
      <div class="mt-4 rounded-[10px] bg-panel-2 p-7 text-center">
        <div class="text-[13px] font-semibold text-ink">
          点击或拖拽 PDF 到此处
        </div>
        <div class="mt-1 text-[12px] text-ink-3">
          支持多页
        </div>
      </div>
      <div class="mt-3 flex items-start gap-2.5 rounded-[10px] bg-warn-soft px-4 py-3 text-[12.5px] leading-[1.7] text-ink-2">
        <AlertTriangle class="mt-[3px] h-[15px] w-[15px] shrink-0 text-warn" />
        <span><b>PDF 解析尚未接通</b>，接通前请走手工录入。</span>
      </div>
    </ConfirmBox>
  </div>
</template>

