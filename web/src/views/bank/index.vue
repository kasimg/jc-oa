<script setup lang="ts">
// 银行流水 — 对照 docs/shots/ref-bank*.png (2026-09-22 原站实测)
// 四页签: 流水明细(账户表+流水表+分页) / 导入批次(上传→确认) / 解析规则(CRUD) / 支出核销·未归类池。
// 悬空告警/核销候选/页签计数全部现算(见 data/banks.ts); 写动作双轨 (D-fin 契约 §2/§3, E4):
// 开关开时转 /api/bank/* 并由返回行原地回灌, 关闭时走本地 mutate 回归轨 —— 写失败一律抛异常, 视图经 submitWithToast 门面响。
// 换水触发在本视图 (banks.ts 刻意不 import costledger, 单向依赖不成环): 直达 /bank 时也要拉五键快照,
// 否则页面上是 mock 种子, 写动作却真落库 —— 刷新即「库里有、页面没有」。
import { computed, onMounted, ref, shallowRef } from 'vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { Crosshair, Plus, Upload } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import PageHeader from '@/components/PageHeader.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol } from '@/components/OaTable.vue'
import ListPane from '@/components/ListPane.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import BankParseFlowModal from './BankParseFlowModal.vue'
import BankBatchPanel from '@/components/BankBatchPanel.vue'
import BankManualModal from '@/components/BankManualModal.vue'
import BankRulesPanel from '@/components/BankRulesPanel.vue'
import BankWriteoffPanel from '@/components/BankWriteoffPanel.vue'
import {
  BANK_ACCOUNTS, BANK_FLOWS, FLOW_DIRS,
  type BankFlow,
  addBatch, confirmWriteOff, confirmWriteOffNoDoc, flowL1, flowStats,
  writeOffCandidates, type WriteOffCandidate,
} from '@/data/banks'
import { PROJECTS } from '@/data/projects'
import { ensureFinBoot, refreshFin } from '@/data/costledger'
import { expNodeName } from '@/data/reimbursements'
// projName 字典仅剩写侧链消费 (核销候选归属提示); 流水行显示已断奶吃行内 projName (B7a Q-C)
import { projName } from '@/data/settles'
import { useFormDirty } from '@/composables/useFormDirty'
import { centsSum } from '@/biz/money'
import { downloadCsv } from '@/utils/csv'
import { money, todayText } from '@/utils/format'
import { RECON_STATES } from '@/biz/state-texts.gen';
import { projOptionText } from '@/biz/proj'
import { submitWithToast, toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

// P2 按钮闸 (刀5-F3): 逐钮对 writeAcl —— 导入流水/手工录入/支出解析流程=bank.import (batch-add/
// flow-add/flow-exclude)、核销两入口=flow.match (writeoff); seed 树点 act:bank.import/act:flow.match
// 同名对齐。树点 act:bank.classify「流水解析」与 act:bank.pull 无 writeAcl 端点对应, 不发明闸留档;
// 导出 CSV 纯前端不闸。子面板 BankBatchPanel/BankRulesPanel/BankWriteoffPanel 各自同款闸。
const auth = useAuthStore()

onMounted(() => void ensureFinBoot())

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11): 首挂数据拉取走 onMounted 原路 (视图触发
// 换水契约被 bank-view-hydration 钉住), 这里跳过首挂、再露面才 refreshFin 真发 GET —— 五键快照
// (账户/流水/规则/批次/成本) 露面见最新, 失败静默走 BOOT_ERRORS 警示条
let bankSeen = false
useKeepAliveRefresh(() => {
  if (!bankSeen) {
    bankSeen = true
    return
  }
  void refreshFin()
})

const tab = ref<'ledger' | 'batch' | 'rules' | 'writeoff'>('ledger')
// 页签换装 PageTabs (列表控件统一刀3批3: 页壳挂 page-bounded, bounded 穿收缩链; 词面带计数照原)
const TAB_DEFS = computed<{ key: 'ledger' | 'batch' | 'rules' | 'writeoff', label: string }[]>(() => [
  { key: 'ledger', label: '流水明细' },
  { key: 'batch', label: st.value.batchesTodo ? `导入批次 · ${st.value.batchesTodo}` : '导入批次' },
  { key: 'rules', label: '解析规则' },
  { key: 'writeoff', label: st.value.unsortedCount ? `支出核销 / 未归类池 · ${st.value.unsortedCount}` : '支出核销 / 未归类池' },
])

async function upload(ev: Event): Promise<void> {
  const input = ev.target as HTMLInputElement
  const f = input.files?.[0]
  if (!f) return
  const acct = BANK_ACCOUNTS.find((a) => f.name.includes(a.bank.slice(0, 2)))?.name ?? '嘉创工商银行'
  // 页头导入的失败回显走 toast 门面 (批次页签内的 batchErr 在子组件里, 够不着)
  await submitWithToast(() => addBatch(acct, f.name, Math.max(1, Math.floor(f.size / 400))), '导入批次已登记')
  input.value = ''
}

// 页签计数按数组现算: 写动作回灌后必须跟着重算, 故用 computed 而非 setup 一次性求值
const st = computed(() => flowStats())

// —— 页头三动作: 导入流水 / 手工录入 / 支出解析流程 ——
const fileInput = ref<HTMLInputElement | null>(null)
function pickFile(): void {
  fileInput.value?.click()
}
const parseModal = ref(false)
const manualModal = ref(false)
function openManual(): void {
  manualModal.value = true
}

// 面板动作把手 (刀4 签级卡头退役): batch/rules 两签卡头钮住页头 #tab-actions, 逻辑留各面板直调
const batchRef = ref<InstanceType<typeof BankBatchPanel> | null>(null)
const rulesRef = ref<InstanceType<typeof BankRulesPanel> | null>(null)

/** 导出 CSV: 行拼装本页自理, BOM 与下载收编 utils/csv downloadCsv */
function exportCsv(name: string, head: string[], rows: (string | number)[][]): void {
  downloadCsv(name, [head, ...rows].map((r) => r.map((v) => `"${String(v).replaceAll('"', '""')}"`).join(',')).join('\n'))
  toast(`已导出 ${name}`)
}

function exportFlows(): void {
  exportCsv('流水统计表.csv', ['交易日期', '方向', '摘要', '细目节点', '流水状态', '金额', '对方户名', '对公账户', '项目归属'], filtered.value.map((f) => [f.date, f.dir, f.summary, f.detailNode, f.state, money(f.amount), f.payer, f.account, f.proj ? (f.projName || f.proj) : '']))
}

// —— 流水明细: 极简顶栏全局搜索 + 月份开关 + 表头合并排序筛选 ——
const q = ref('')
const fMonth = ref('')
const monthOptions = computed(() => [...new Set(BANK_FLOWS.map((f) => f.date.slice(0, 7)))].sort().reverse())
const monthFilterOpts = computed(() => monthOptions.value.map((m) => ({ v: m, t: m })))
// 默认月份筛选 = 当月, 当月无流水退最近月 (原站 default-filters 语义, 只应用一次, 清空后不复位)
{
  const cur = todayText().slice(0, 7)
  const opts = monthOptions.value
  fMonth.value = opts.includes(cur) ? cur : (opts[0] ?? '')
}
const baseFlows = computed(() => {
  const k = q.value.trim()
  return BANK_FLOWS
    .filter((f) => !k || (f.summary + f.payer + f.account).includes(k))
    .filter((f) => !fMonth.value || f.date.slice(0, 7) === fMonth.value)
})

const acctPage = shallowRef(1)
const acctPageSize = shallowRef(20)
const page = shallowRef(1)
const pageSize = shallowRef(20)

const acctCols: OaCol<(typeof BANK_ACCOUNTS)[number]>[] = [
  { key: 'entity', title: '公司主体', strong: true, filterType: 'enum', tdClass: 'text-[13px]' },
  { key: 'bank', title: '银行', filterType: 'enum', tdClass: 'text-[12.5px]' },
  { key: 'name', title: '账户简称', filterType: 'enum', tdClass: 'text-[12.5px]' },
  { key: 'rule', title: '解析规则', filterType: 'enum', tdClass: 'text-[12.5px] text-ink-2', text: (a) => a.rule || '未配置' },
  { key: 'monthIn', title: '本月收入', num: true, filterType: 'num', text: (a) => money(a.monthIn), filterValue: (a) => a.monthIn, sortValue: (a) => a.monthIn },
  { key: 'monthOut', title: '本月支出', num: true, filterType: 'num', text: (a) => money(a.monthOut), filterValue: (a) => a.monthOut, sortValue: (a) => a.monthOut },
  { key: 'balance', title: '余额', num: true, strong: true, filterType: 'num', text: (a) => money(a.balance), filterValue: (a) => a.balance, sortValue: (a) => a.balance },
]

const NC = 'text-[12.5px]'
const flowCols: OaCol<BankFlow>[] = [
  { key: 'date', title: '交易日期', filterType: 'date', tdClass: `${NC} whitespace-nowrap` },
  { key: 'dir', title: '方向', type: 'badge', filterType: 'enum', text: (f) => f.dir, tone: (f) => (f.dir === FLOW_DIRS.income ? 'up' : 'down') },
  { key: 'summary', title: '摘要', filterType: 'text', tdClass: NC },
  { key: 'l1', title: '第一层分类', filterType: 'enum', filterValue: (f) => (f.dir === FLOW_DIRS.income ? '收入不归类' : flowL1(f) ? expNodeName(flowL1(f)) : '') },
  { key: 'detailNode', title: '细目节点', filterType: 'enum', filterValue: (f) => (f.dir === FLOW_DIRS.income ? '' : f.detailNode ? expNodeName(f.detailNode) : '') },
  { key: 'state', title: '流水状态', filterType: 'enum', filterValue: (f) => (f.state === RECON_STATES.toWrite ? f.source || '待核销' : f.state === RECON_STATES.dropped ? '已剔除' : `已核销 · ${f.writeOffTo || '无单据'}`) },
  { key: 'amount', title: '金额', num: true, strong: true, filterType: 'num', text: (f) => money(f.amount), filterValue: (f) => f.amount, sortValue: (f) => f.amount },
  { key: 'payer', title: '对方户名', filterType: 'enum', tdClass: NC },
  { key: 'account', title: '对公账户', filterType: 'enum', tdClass: `${NC} text-ink-2` },
  { key: 'batch', title: '批次号', filterType: 'enum', filterValue: (f) => f.batch || '手工录入' },
  { key: 'proj', title: '项目归属', filterType: 'enum', filterValue: (f) => (f.proj ? (f.projName || f.proj) : '') },
]

const {
  colFilters: flowColFilters,
  sort: flowSort,
  filteredRows: filtered,
  conflictCols: flowConflictCols,
  facetLoader: flowFacetLoader,
  hasActiveColFilters: hasFlowColFilters,
  filterEpoch: flowFilterEpoch,
  clearColFilters: clearFlowColFilters,
} = useTableHeaderFilter(() => baseFlows.value, () => flowCols, {
  topFilterKey: () => [q.value, fMonth.value],
})

const hasAnyFlowFilter = computed(() => hasFlowColFilters.value || q.value.trim() !== '' || fMonth.value !== '')

function clearFilters(): void {
  q.value = ''
  fMonth.value = ''
  clearFlowColFilters()
}

// 表底支出合计: 按当前筛选行集, 排除收入与已剔除 (定点精度)
const expenseSum = computed(() => centsSum(
  filtered.value.filter((f) => f.dir !== FLOW_DIRS.income && f.state !== RECON_STATES.dropped).map((f) => f.amount),
))

// —— 核销弹窗 ——
const woFlow = ref<BankFlow | null>(null)
/** 无单据核销的表态输入 (OPT-08): 手工指定项目 或 核销备注, 守卫在数据层入口 */
const woProj = ref('')
const woNote = ref('')
const { isDirty: woDirty } = useFormDirty(() => ({ proj: woProj.value, note: woNote.value }), () => !!woFlow.value)
/** 无单据核销手工指定项目选项 (通用单选下拉 OaSelect): 空值槽词面照原 select 逐字, 不指定 = 归非项目支出 */
const woProjOptions = computed(() => [
  { v: '', t: '手工指定项目：（不指定 · 归非项目支出）' },
  ...PROJECTS.map((p) => ({ v: p.id, t: projOptionText(p) })),
])
const woCandidates = computed(() => (woFlow.value ? writeOffCandidates(woFlow.value) : []))
function openWriteOff(f: BankFlow): void {
  woFlow.value = f
  woProj.value = ''
  woNote.value = ''
}
async function doWriteOff(c: WriteOffCandidate): Promise<void> {
  if (!woFlow.value) return
  const id = woFlow.value.id
  // 成功后流水行由返回行原地回灌, 表格与告警自动重算
  if (await submitWithToast(() => confirmWriteOff(id, c), '流水已核销')) woFlow.value = null
}
async function doWriteOffNoDoc(): Promise<void> {
  if (!woFlow.value) return
  const id = woFlow.value.id
  // 归属与状态由返回行现算回灌, 表态备注不落流水行 (文案已在弹窗写明)
  if (await submitWithToast(() => confirmWriteOffNoDoc(id, { proj: woProj.value, note: woNote.value }), '流水已核销')) woFlow.value = null
}

const batchFileInput = ref<HTMLInputElement | null>(null)
function pickBatchFile(): void {
  batchFileInput.value?.click()
}
function clearAllFlowFilters(): void {
  clearFilters()
  page.value = 1
}

useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = []
  if (tab.value === 'ledger') {
    items.push({ id: 'bank-export', label: '导出流水统计表', onClick: exportFlows })
  }
  if (tab.value === 'batch' && auth.hasPoint(PT['bank.import'])) {
    items.push({ id: 'bank-batch-upload', label: '上传银行流水', icon: Upload, primary: true, onClick: pickBatchFile })
  }
  if (tab.value === 'rules' && auth.hasPoint(PT['bank.rule'])) {
    items.push({ id: 'bank-rule-new', label: '新增规则', icon: Plus, primary: true, onClick: () => rulesRef.value?.openRuleNew() })
  }
  if (auth.hasPoint(PT['bank.import'])) {
    items.push(
      { id: 'bank-import', label: '导入流水', icon: Upload, primary: tab.value === 'ledger', onClick: pickFile },
      { id: 'bank-manual', label: '手工录入', icon: Plus, onClick: openManual },
      { id: 'bank-parse-flow', label: '支出解析流程', icon: Crosshair, onClick: () => { parseModal.value = true } },
    )
  }
  return items
}))

useFilterRail(computed<FilterRailConfig | null>(() => {
  if (tab.value !== 'ledger') return null
  return {
    searchEnabled: true,
    search: q.value,
    searchPlaceholder: '搜索摘要 / 对方户名 / 对公账户…',
    onUpdateSearch: (v) => { q.value = v; page.value = 1 },
    cols: flowCols,
    colFilters: flowColFilters.value,
    conflictCols: flowConflictCols.value,
    facetLoader: flowFacetLoader,
    onUpdateColFilters: (next) => { flowColFilters.value = next; page.value = 1 },
    onClearAll: clearAllFlowFilters,
  }
}))
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="银行流水" />

    <DataLoadBanner
      tag="fin"
      :retry="() => void ensureFinBoot()"
    />
    <input
      ref="fileInput"
      type="file"
      class="hidden"
      accept=".csv,.xls,.xlsx"
      @change="upload"
    >
    <input
      ref="batchFileInput"
      type="file"
      class="hidden"
      accept=".csv,.xls,.xlsx"
      @change="batchRef?.upload($event)"
    >

    <OptionalPageTabs
      :enabled="true"
      wrapper-class="flex min-h-0 flex-1 flex-col"
      :tabs="TAB_DEFS"
      :active="tab"
      bounded
      @select="tab = $event"
    >
      <!-- ═══ 页签: 流水明细 ═══ -->
      <div
        v-if="tab === 'ledger'"
        class="flex min-h-0 flex-1 flex-col gap-5"
      >
        <div class="flex flex-none flex-col gap-3">
          <h2 class="text-[15px] font-bold text-ink">
            银行账户
          </h2>
          <!-- 列表签 (ListPane 表头合并排序筛选): 账户表直接内建交叉分面 -->
          <ListPane
            v-model:page="acctPage"
            v-model:page-size="acctPageSize"
            header-filter
            hide-top-bar
            :cols="acctCols"
            :rows="BANK_ACCOUNTS"
            :row-key="(a: (typeof BANK_ACCOUNTS)[number]) => a.id"
            empty-text="暂无银行账户"
          />
        </div>

        <div class="flex min-h-0 flex-col gap-2">
          <div class="flex flex-none items-center gap-2">
            <OaSelect
              v-model="fMonth"
              size="md"
              :options="monthFilterOpts"
              placeholder="月份：全部"
            />
          </div>
          <ListPane
            v-model:search="q"
            v-model:col-filters="flowColFilters"
            v-model:sort="flowSort"
            v-model:page="page"
            v-model:page-size="pageSize"
            header-filter
            hide-top-bar
            :has-extra-active="fMonth !== ''"
            :cols="flowCols"
            :rows="filtered"
            :facet-loader="flowFacetLoader"
            :conflict-cols="flowConflictCols"
            :filter-epoch="flowFilterEpoch"
            :row-key="(f: BankFlow) => f.id"
            empty-text="还没有流水"
            @reset="clearFilters"
          >
            <template #cell-summary="{ row }">
              {{ row.summary }}
              <span
                v-if="row.corrected"
                class="ml-1 text-[11px] text-ink-3"
              >已校正</span>
            </template>
            <template #cell-l1="{ row }">
              <span
                v-if="row.dir === FLOW_DIRS.income"
                class="text-[11.5px] text-ink-3"
              >收入不归类</span>
              <span
                v-else-if="flowL1(row)"
                class="text-[12.5px]"
              >{{ expNodeName(flowL1(row)) }}</span>
              <span
                v-else
                class="text-[11.5px] text-ink-3"
              >—</span>
            </template>
            <template #cell-detailNode="{ row }">
              <span
                v-if="row.dir === FLOW_DIRS.income"
                class="text-[11.5px] text-ink-3"
              >—</span>
              <span
                v-else-if="row.detailNode"
                class="text-[12.5px]"
              >{{ expNodeName(row.detailNode) }}</span>
              <span
                v-else
                class="text-[11.5px] text-ink-3"
              >分类由单据带出</span>
            </template>
            <template #cell-state="{ row }">
              <span
                v-if="row.source && row.state !== RECON_STATES.dropped"
                class="badge plain mr-1"
              >存量分类</span>
              <span
                v-if="row.state === RECON_STATES.toWrite"
                class="text-[11.5px] text-ink-3"
              >{{ row.source }}</span>
              <span
                v-else-if="row.state === RECON_STATES.dropped"
                class="badge plain"
              >已剔除</span>
              <span
                v-else
                class="badge teal"
                :title="row.matchNote || undefined"
              >已核销 · {{ row.writeOffTo || '无单据' }}</span>
            </template>
            <template #cell-batch="{ row }">
              <span
                v-if="row.batch"
                class="font-mono text-[12px]"
              >{{ row.batch }}</span>
              <span
                v-else
                class="text-[11.5px] text-ink-3"
              >手工录入</span>
            </template>
            <template #cell-proj="{ row }">
              <span
                v-if="row.proj"
                class="text-[12px]"
              >{{ row.projName || row.proj }}</span>
              <button
                v-else-if="row.state === RECON_STATES.toWrite && auth.hasPoint(PT['flow.match'])"
                class="btn blue sm"
                @click="openWriteOff(row)"
              >
                核销
              </button>
              <span
                v-else
                class="text-[11px] text-ink-3"
              >—</span>
            </template>
            <template #empty>
              <div class="text-[13px] font-semibold text-ink">
                还没有流水
              </div>
              <p class="mt-1 text-[12px] text-ink-3">
                换个月份 / 账户筛选，或从「导入流水」建一个批次
              </p>
              <button
                v-if="hasAnyFlowFilter"
                type="button"
                class="btn warn mt-2.5"
                @click="clearFilters"
              >
                清空全部筛选
              </button>
            </template>
            <template #foot>
              <tr class="border-t-2 border-line font-bold text-ink">
                <td colspan="6">
                  支出合计
                </td>
                <td class="num">
                  {{ money(expenseSum) }}
                </td>
                <td colspan="4" />
              </tr>
            </template>
          </ListPane>
        </div>
      </div>

      <!-- ═══ 页签: 导入批次 ═══ -->
      <BankBatchPanel
        v-if="tab === 'batch'"
        ref="batchRef"
      />

      <!-- ═══ 页签: 解析规则 ═══ -->
      <BankRulesPanel
        v-if="tab === 'rules'"
        ref="rulesRef"
      />

      <!-- ═══ 页签 + 明细尾区: 支出核销 / 未归类池 ═══ -->
      <BankWriteoffPanel
        v-if="tab === 'ledger' || tab === 'writeoff'"
        @write-off="openWriteOff"
      />
    </OptionalPageTabs>

    <!-- ═══ 核销候选抽屉 (K8: 自绘居中壳收编 Drawer lg; 行内「确认核销」是行级动作留内容区不迁 #footer) ═══ -->
    <Drawer
      v-if="woFlow"
      :open="true"
      module="finance"
      title="核销这笔流水"
      size="lg"
      :dirty="woDirty"
      @close="woFlow = null"
    >
      <template #subtitle>
        {{ woFlow.date }} · {{ woFlow.payer }} · {{ money(woFlow.amount) }} · {{ woFlow.summary }}
      </template>
      <div class="space-y-3">
        <OaModalCard
          title="匹配候选"
          :palette-index="0"
        >
          <div class="space-y-2">
            <div
              v-for="c in woCandidates"
              :key="c.kind + c.docId"
              class="rounded-lg bg-panel-2 px-4 py-3"
            >
              <div class="flex items-center justify-between">
                <span class="badge info">{{ c.kind }}</span>
                <button
                  class="btn sm primary"
                  @click="doWriteOff(c)"
                >
                  确认核销
                </button>
              </div>
              <div class="mt-2 text-[12.5px] font-semibold text-ink">
                {{ c.docId }} · {{ c.target }} · {{ money(c.amount) }}
              </div>
              <div class="mt-0.5 text-[11.5px] text-ink-3">
                {{ c.basis }}{{ c.proj ? ` · 归属 ${projName(c.proj)}` : '' }}
              </div>
            </div>
            <div
              v-if="!woCandidates.length"
              class="rounded-lg bg-panel-2 px-4 py-6 text-center"
            >
              <div class="text-[13px] font-semibold text-ink">
                没有匹配候选
              </div>
            </div>
          </div>
        </OaModalCard>
        <OaModalCard
          title="都不挂 —— 无单据核销（强制表态）"
          :palette-index="1"
        >
          <div class="grid grid-cols-2 gap-3">
            <OaFormField label="手工指定项目">
              <OaSelect
                v-model="woProj"
                class="w-full"
                size="md"
                :options="woProjOptions"
                placeholder="（不指定 · 归非项目支出）"
              />
            </OaFormField>
            <OaFormField label="处理备注">
              <input
                v-model="woNote"
                class="inp h-9 w-full text-[12.5px]"
                placeholder="处理备注，如：与供应商电话核对，本笔为月末批"
              >
            </OaFormField>
          </div>
          <div class="mt-3 flex justify-end">
            <button
              class="btn sm"
              @click="doWriteOffNoDoc"
            >
              确认无单据核销
            </button>
          </div>
        </OaModalCard>
      </div>
    </Drawer>

    <BankManualModal v-model:open="manualModal" />
    <BankParseFlowModal
      v-if="parseModal"
      @close="parseModal = false"
    />
  </div>
</template>
