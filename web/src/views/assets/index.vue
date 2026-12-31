<script setup lang="ts">
// 固定资产 — 对照 docs/shots/ref-assets*.png (2026-09-23 原站侦察: docs/dom/assets.md)
// 三页签: 资产台账 / 流转记录 / 维修记录。持有人/状态/统计/分组全部从
// assets.ts 现算 (折旧已随 AS2 下线, 入库审核已随 AS5 下线)。
// 双轨接线 (上线线 L21, 后端契约 docs/api-contracts/asset.md): 读 = 四键各走读端点换水
// (assets.ts 模块自挂 + 本页 onMounted await 同一 Promise, 失败警示条挂 DataLoadBanner·L23);
// 建档/编辑/导入/删除/预警配置/登记修复写动作走真端点, 成功吃「写后整键」原地重注, 业务失败折
// 服务端原句落 formErr/importErr 或 toast。mock 轨 ('mock' 显式) 行为与接线前一致。
// 流转收口 (2026-10-20): 流转登记一律走申请单 (V168 起五单走审批中心回写); 手工受限入口
// 只剩「登记修复」(asset.repairClose) 与「手动分配」(asset.issue, 闲置且不在借才可分)。
import { computed, ref, shallowRef } from 'vue'
import { AlertTriangle, ArrowLeftRight, BarChart3, Download, Package, Pencil, Plus, Upload, Wrench, X } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useSubTabs } from '@/components/subTabsBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { ensureOrgBoot } from '@/data/org'
import AssetFormModal from '@/components/AssetFormModal.vue'
import AssetImportModal from '@/components/AssetImportModal.vue'
import AssetIssueModal from '@/components/AssetIssueModal.vue'
import AssetRepairCloseModal from '@/components/AssetRepairCloseModal.vue'
import ApprovalApplyModal from '@/components/ApprovalApplyModal.vue'
import AssetWarnModal from '@/components/AssetWarnModal.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Banner from '@/components/Banner.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import Drawer from '@/components/Drawer.vue'
import {
  ASSET_BADGE,
  ASSET_ITEMS,
  ASSET_LOGS,
  ASSET_RETIRED,
  LOAN_STATES,
  type AssetItem,
  assetCanDelete,
  assetConsumable,
  assetPublic,
  assetDue,
  assetDueLabel,
  assetLease,
  catNameOf,
  ensureAssetBoot,
  exportLedger as exportLedgerFile,
  groupByHolder,
  holderOf,
  loanOf,
  orgNameOf,
  refreshAssets,
  removeAsset,
  statusOf,
} from '@/data/assets';
import { ASSET_HOLDERS } from '@/biz/state-texts.gen';
import { ASSET_STATES } from '@/biz/state-texts.gen';
import { useAssetBoardJump, type AssetTabKey } from './useAssetBoardJump'
import { BOARD_JUMP, boardFilterMatch } from '@/data/assetboard'
import AssetBoardPanel from '@/components/AssetBoardPanel.vue'
import KvGrid, { type KvRow } from '@/components/KvGrid.vue'
import AssetFlowLogTab from '@/components/AssetFlowLogTab.vue'
import AssetRepairTab from '@/components/AssetRepairTab.vue'
import { money, money0, todayText } from '@/utils/format'
import { toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

// 独立「按人」页签 2026-11-04 裁撤: 持有人下拉(全员精确匹配)+表底合计已覆盖按人盘点 (决策 #7)
const TABS = [
  { key: 'ledger', label: '资产台账' },
  { key: 'flow', label: '流转记录' },
  { key: 'repair', label: '维修记录' },
] as const
const tab = shallowRef<AssetTabKey>('ledger')
const repairApplyOpen = ref(false)
const auth = useAuthStore() // P2 按钮闸: 资产写端点 save/remove/import/warn 同挂 asset.edit; repairClose 独挂专属点
const canEdit = computed(() => auth.hasPoint(PT['asset.edit']))
const canIssue = computed(() => auth.hasPoint(PT['asset.issue'])) // 手动分配钮 (V80 授权先只 admin)

/** 分配钮显隐: 闲置 且 不在借 (loanOf 查派生表; 服务端 AST-0031/0032 同闸兜底) */
function canIssueOf(a: AssetItem): boolean {
  return canIssue.value && statusOf(a) === ASSET_STATES.idle && !loanOf(a)
}

// —— 弹窗开关 (表单/弹窗内部状态在各组件内, 这里只持行目标与开关) ——
const formOpen = ref(false)
const editId = ref('')
const warnOpen = ref(false) // AS6 库存预警设置

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11, 含首挂): refreshAssets 作废 boot 备忘真发
// GET —— 台账/流转/维修/预警四键露面见最新; 原页面挂载兜底挪进 activated (首启不双请求),
// 失败已由 makeBoot 落降级日志并清槽可重试, 页级警示条由 DataLoadBanner 读 BOOT_ERRORS 显式 (L23)
// 组织树同露面拉 (V306 org 引部门 id): 使用部门列/筛选/表单候选吃 ORG_DEPT_TREE, 不拉会回退显数字 id
useKeepAliveRefresh(() => {
  void refreshAssets()
  void ensureOrgBoot().catch(() => {})
})

// —— 离职仍持有人 (F123): 页头告警条数据源 (SRC Assets.vue:386-391); 告警条留台账顶部 ——
const leftHolders = computed(() => groupByHolder().filter((g) => g.left))
/** 签行清单: 「看板」页签 = act:asset.board 整页签闸 (P2 单源), 无点不出 */
const tabs = computed<readonly { key: AssetTabKey, label: string }[]>(() => (
  auth.hasPoint(PT['asset.board']) ? [...TABS, { key: 'board', label: '看板' }] : TABS
))

// —— 页签1 台账: 全局搜索 + 表头合并排序筛选与交叉分面 (默认建档时间倒序) ——
const q = ref('')
const page = shallowRef(1)
const pageSize = shallowRef(20)
const { jumpKey, applyJump } = useAssetBoardJump(tab, warnOpen, canEdit, page) // 看板卡跳转落地 (AB7)

/** 租借状态列文案 (AB3): 在借与否由流转日志现算 (loanOf 查派生表), 不落列 */
function loanText(a: AssetItem): string {
  return loanOf(a) ? LOAN_STATES.onLoan : LOAN_STATES.notRented
}

const baseRows = computed(() => {
  const k = q.value.trim()
  const jf = jumpKey.value ? BOARD_JUMP[jumpKey.value].f : undefined
  return ASSET_ITEMS.filter((a) =>
    (!jf || boardFilterMatch(a, jf, ASSET_LOGS, todayText()))
    && (!k || `${a.id}${a.name}${a.sn}${a.model}${a.dept}${holderOf(a)}`.includes(k)))
})

function onLedgerAct(a: AssetItem, k: string): void {
  if (k === 'detail') detail.value = a
  else if (k === 'issue') openIssue(a)
  else if (k === 'edit') openEdit(a)
  else if (k === 'del') askDel(a)
}

const NC = 'text-[12.5px] whitespace-nowrap' // 原表 tbl whitespace-nowrap 全表不折行 + 12.5px 字号, 逐列随迁

const ledgerCols: OaCol<AssetItem>[] = [
  { key: 'id', title: '编号', filterType: 'text', tdClass: NC },
  { key: 'name', title: '名称', filterType: 'text', tdClass: NC },
  { key: 'org', title: '使用部门', filterType: 'enum', filterValue: (a) => orgNameOf(a), text: (a) => orgNameOf(a), tdClass: NC },
  { key: 'cat', title: '类别', filterType: 'enum', filterValue: (a) => catNameOf(a.cat), text: (a) => catNameOf(a.cat), tdClass: NC },
  { key: 'holder', title: '当前持有人', filterType: 'multi', filterValue: (a) => holderOf(a) || ASSET_HOLDERS.inStock, sortValue: (a) => holderOf(a) || '', tdClass: NC },
  { key: 'status', title: '状态', type: 'badge', filterType: 'enum', filterValue: (a) => statusOf(a), text: (a) => statusOf(a), tone: (a) => `plain ${ASSET_BADGE[statusOf(a)]}` },
  { key: 'loan', title: '租借状态', filterType: 'enum', filterValue: loanText, tdClass: NC },
  { key: 'dept', title: '使用区域', filterType: 'enum', filterValue: (a) => a.dept || '', tdClass: NC },
  { key: 'lease', title: '是否租赁', filterType: 'enum', filterValue: (a) => assetLease(a), text: (a) => assetLease(a), tdClass: NC },
  { key: 'consumable', title: '易耗品', filterType: 'enum', filterValue: (a) => assetConsumable(a), text: (a) => assetConsumable(a), tdClass: NC },
  { key: 'isPublic', title: '是否公共', filterType: 'enum', filterValue: (a) => assetPublic(a), text: (a) => assetPublic(a), tdClass: NC },
  { key: 'due', title: '到期时间', filterType: 'date', filterValue: (a) => assetDue(a) || '', sortValue: (a) => assetDue(a) || '', tdClass: NC },
  { key: 'price', title: '价格（元） ', num: true, filterType: 'num', filterValue: (a) => a.price, sortValue: (a) => a.price, text: (a) => (a.price == null ? '—' : money0(a.price)) },
  { key: 'op', title: '操作', width: 'w-[240px]', type: 'actions', acts: (a) => [
      { k: 'detail', t: '详情', icon: 'eye' },
      ...(canIssueOf(a) ? ([{ k: 'issue', t: '分配', icon: 'users' }] as OaRowAct[])  : []),
      ...(canEdit.value ? ([{ k: 'edit', t: '编辑', icon: 'pencil' }] as OaRowAct[])  : []),
      ...(canEdit.value ? ([{ k: 'del', t: '删除', icon: 'trash', danger: true }] as OaRowAct[])  : []),
    ] },
]

const {
  colFilters,
  sort,
  filteredRows: rows,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseRows.value, () => ledgerCols, {
  defaultCompare: (a, b) => b.at.localeCompare(a.at),
  topFilterKey: () => [q.value, jumpKey.value],
})

const totals = computed(() => ({
  n: rows.value.length,
  dead: rows.value.filter((a) => ASSET_RETIRED.includes(statusOf(a))).length,
  price: rows.value.reduce((s, a) => s + a.price, 0),
}))

function clearFilters(): void {
  q.value = ''
  jumpKey.value = null
  clearColFilters()
}

// —— 建档/编辑开窗 (表单状态在 AssetFormModal 内, 这里只给 editId 与开关) ——
function openCreate(): void {
  editId.value = ''
  formOpen.value = true
}
const openEdit = (a: AssetItem): void => { editId.value = a.id; formOpen.value = true }

// —— 详情抽屉 ——
const detail = ref<AssetItem | null>(null)
const detailLogs = computed(() => {
  const d = detail.value
  return d ? ASSET_LOGS.filter((l) => l.assetId === d.id) : []
})
// 在借信息行 (AB3): 归还日期 + 领用人, 不在借不显
const detailLoan = computed(() => (detail.value ? loanOf(detail.value) : null))
// 详情抽屉 kv 行 (标签+值): 模板内联数组每次渲染重算 12+ 函数调用, 收 computed 只随详情相关源重算 (文件贴 A6 巨页线, kv 一行两枚不再净增行)
const detailRows = computed<KvRow[]>(() => {
  const d = detail.value
  if (!d) return []
  return [
    { k: '当前状态', v: statusOf(d) }, ...(detailLoan.value ? [{ k: '在借信息', v: `预计 ${detailLoan.value.dueOn} 归还 · 领用人 ${detailLoan.value.who}` }] : []),
    { k: '使用部门', v: orgNameOf(d) || '—' }, { k: '类别 / 型号', v: `${catNameOf(d.cat)} / ${d.model || '—'}` },
    { k: '序列号 SN', v: d.sn || '—' }, { k: '购入日期', v: d.buyOn || '—' },
    { k: '价格', v: `${money(d.price)} 元` }, { k: '易耗品', v: assetConsumable(d) }, { k: '是否公共', v: assetPublic(d) },
    { k: assetDueLabel(assetLease(d)), v: assetDue(d) || '—' }, { k: '存放地', v: d.place || '—' },
    { k: '使用区域 / 项目', v: `${d.dept || '—'} / ${d.projectName || '公共'}` }, { k: '备注', v: d.note || '—' },
  ]
})

// —— 删除确认 ——
const delFor = ref<AssetItem | null>(null)
function askDel(a: AssetItem): void {
  const c = assetCanDelete(a)
  if (!c.ok) { toast(c.why ?? '', 'err'); return }
  delFor.value = a
}
async function confirmDelete(): Promise<void> {
  if (!delFor.value) return
  const name = delFor.value.name
  const id = delFor.value.id
  try {
    await removeAsset(id)
  } catch (e) {
    toast(e instanceof Error ? e.message : String(e), 'err') // 服务端 AST-0010/0011 原句
    return
  }
  if (detail.value?.id === id) detail.value = null
  delFor.value = null
  toast(`已删除「${name}」`)
}

// —— 登记修复 (维修记录页签受限写入口, 2026-10-20): 状态与确认框自包含在 AssetRepairCloseModal ——
const repairOpen = ref(false)
const repairModal = ref<InstanceType<typeof AssetRepairCloseModal> | null>(null)

// —— 手动分配 (2026-10-22): 表单状态在 AssetIssueModal 内, 这里只持行目标与开关 ——
const issueOpen = ref(false)
const issueFor = ref<AssetItem | null>(null)
const openIssue = (a: AssetItem): void => { issueFor.value = a; issueOpen.value = true }

// —— 导出台账 / 批量导入 (CSV 真解析: 预览 → 确认落库) ——
const importOpen = ref(false)
function openImport(): void {
  importOpen.value = true
}
async function exportLedger(): Promise<void> {
  try {
    await exportLedgerFile()
  } catch (e) {
    toast(e instanceof Error && e.message ? e.message : '导出失败，请稍后重试', 'err')
    return
  }
  toast(`已导出 ${ASSET_ITEMS.length} 件`)
}

const TAB_RAIL_META: Record<AssetTabKey, { shortLabel: string; icon: typeof Package }> = {
  ledger: { shortLabel: '台账', icon: Package },
  flow: { shortLabel: '流转', icon: ArrowLeftRight },
  repair: { shortLabel: '维修', icon: Wrench },
  board: { shortLabel: '看板', icon: BarChart3 },
}

const hasSubTabsRail = useSubTabs(computed(() => tabs.value.map((t) => ({
  name: `assets:${t.key}`,
  title: t.label,
  shortLabel: TAB_RAIL_META[t.key].shortLabel,
  icon: TAB_RAIL_META[t.key].icon,
  active: tab.value === t.key,
  onSelect: () => { tab.value = t.key },
}))))

const hasFilterRail = useFilterRail(computed<FilterRailConfig | null>(() => (
  tab.value === 'ledger'
    ? {
        searchEnabled: true,
        search: q.value,
        searchPlaceholder: '搜索资产编号 / 名称 / 持有人…',
        onUpdateSearch: (v) => { q.value = v },
        cols: ledgerCols,
        colFilters: colFilters.value,
        conflictCols: conflictCols.value,
        facetLoader,
        priorityCols: ['status', 'cat', 'org', 'holder', 'dept', 'loan'],
        onUpdateColFilters: (next) => { colFilters.value = next },
        onClearAll: clearFilters,
      }
    : null
)))

useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = []
  if (tab.value === 'repair') {
    items.push({
      id: 'repair-apply',
      label: '维修申请',
      icon: Wrench,
      primary: true,
      onClick: () => { repairApplyOpen.value = true },
    })
  }
  if (canEdit.value) {
    items.push(
      {
        id: 'create',
        label: '资产建档',
        icon: Plus,
        primary: tab.value !== 'repair',
        onClick: openCreate,
      },
      {
        id: 'import',
        label: '批量导入',
        icon: Upload,
        secondary: true,
        onClick: openImport,
      },
      {
        id: 'warn',
        label: '库存预警设置',
        icon: AlertTriangle,
        secondary: true,
        onClick: () => { warnOpen.value = true },
      },
    )
  }
  items.push({
    id: 'export',
    label: '导出台账',
    icon: Download,
    secondary: canEdit.value,
    onClick: () => { void exportLedger() },
  })
  return items
}))
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="固定资产" />

    <DataLoadBanner
      tag="asset"
      :retry="() => void ensureAssetBoot()"
    />

    <!-- 离职仍持有人告警条 (F123, SRC :386-391): 横幅展示件 Banner -->
    <OptionalPageTabs
      :enabled="!hasSubTabsRail"
      wrapper-class="flex min-h-0 flex-1 flex-col gap-4"
      :tabs="tabs"
      :active="tab"
      bounded
      @select="tab = $event"
    >
      <Banner
        v-if="leftHolders.length"
        tone="warn"
      >
        有 <b>{{ leftHolders.length }}</b> 位<b>已离职</b>的人名下还挂着资产（{{ leftHolders.map((x) => `${x.who} ${x.count} 件`).join('、') }}）—— 可发起「资产归还申请」逐件收回。
      </Banner>
      <!-- ═══ 页签: 资产台账 ═══ -->
      <div
        v-if="tab === 'ledger'"
        class="flex min-h-0 flex-1 flex-col gap-4"
      >
        <div
          v-if="jumpKey && hasFilterRail"
          class="flex items-center"
        >
          <span class="inline-flex items-center gap-1.5 rounded-[8px] border border-accent/25 bg-accent-soft px-2.5 py-1 text-[12px] font-medium text-accent">
            看板：{{ BOARD_JUMP[jumpKey].label }}
            <button
              type="button"
              class="grid h-4 w-4 place-items-center rounded hover:bg-bg/70"
              aria-label="清除看板筛选"
              @click="jumpKey = null"
            >
              <X class="h-3 w-3" />
            </button>
          </span>
        </div>
        <ListPane
          v-model:search="q"
          v-model:col-filters="colFilters"
          v-model:sort="sort"
          v-model:page="page"
          v-model:page-size="pageSize"
          header-filter
          :search-enabled="!hasFilterRail"
          :hide-top-bar="hasFilterRail"
          search-placeholder="搜索资产编号 / 名称 / 持有人…"
          :cols="ledgerCols"
          :rows="rows"
          :facet-loader="facetLoader"
          :conflict-cols="conflictCols"
          :filter-epoch="filterEpoch"
          :has-extra-active="Boolean(jumpKey)"
          :row-key="(a: AssetItem) => a.id"
          empty-text="没有符合条件的资产"
          @reset="clearFilters"
          @act="onLedgerAct"
        >
          <template
            v-if="jumpKey && !hasFilterRail"
            #top-left
          >
            <span class="inline-flex items-center gap-1.5 rounded-[8px] border border-accent/25 bg-accent-soft px-2.5 py-1 text-[12px] font-medium text-accent">
              看板：{{ BOARD_JUMP[jumpKey].label }}
              <button
                type="button"
                class="grid h-4 w-4 place-items-center rounded hover:bg-bg/70"
                aria-label="清除看板筛选"
                @click="jumpKey = null"
              >
                <X class="h-3 w-3" />
              </button>
            </span>
          </template>
          <template #cell-holder="{ row }">
            <span v-if="holderOf(row)">{{ holderOf(row) }}</span>
            <span
              v-else
              class="text-ink-3"
            >在库</span>
          </template>
          <template #cell-loan="{ row }">
            <span v-if="loanOf(row)">{{ loanText(row) }}</span>
            <span
              v-else
              class="text-ink-3"
            >{{ LOAN_STATES.notRented }}</span>
          </template>
          <template #cell-dept="{ row }">
            <span v-if="row.dept">{{ row.dept }}</span>
            <span
              v-else
              class="text-ink-3"
            >—</span>
          </template>
          <template #cell-due="{ row }">
            <span v-if="assetDue(row)">{{ assetDue(row) }}</span>
            <span
              v-else
              class="text-ink-3"
            >—</span>
          </template>
          <template #foot>
            <tr class="border-t border-line font-semibold">
              <td
                colspan="11"
                class="text-[12.5px]"
              >
                合计 {{ totals.n }} 件
                <span
                  v-if="totals.dead"
                  class="font-normal text-ink-3"
                >（含已报废 / 丢失
                  {{ totals.dead }} 件）</span>
              </td>
              <td class="num">
                {{ money0(totals.price) }}
              </td>
              <td colspan="2" />
            </tr>
          </template>
        </ListPane>
      </div>

      <!-- ═══ 页签: 流转记录 (抽出自包含子件: 搜索/排序/分页在件内, 巨页续拆 2026-11-01) ═══ -->
      <AssetFlowLogTab v-if="tab === 'flow'" />

      <!-- ═══ 页签: 维修记录 (常规写入口 = 维修申请单钩子落账 AB6; 手工闭环 = 受限「登记修复」emit 回父开弹窗 2026-10-20;
           维修申请入口 2026-11-18 刀4 迁页头 #tab-actions 直调 repairApplyOpen) ═══ -->
      <AssetRepairTab
        v-if="tab === 'repair'"
        @repair="repairModal?.ask($event)"
      />

      <!-- ═══ 页签: 看板 (AB7) — 与 /assetboard 独立页同一 Panel, 卡片跳转就地换页签/挂筛选 ═══ -->
      <AssetBoardPanel
        v-if="tab === 'board'"
        @jump="applyJump"
      />
    </OptionalPageTabs>

    <!-- ═══ 详情抽屉 (壳收编通用 Drawer, Z3): 宽 600 / 层级走壳件缺省档 (壳件档位单源, 消费方不写裸 z-*) / 面板级滚动随壳原样 / 无副标题 —— 标题下操作按钮行走默认插槽原位 -->
    <Drawer
      v-if="detail"
      :open="true"
      module="admin"
      :title="`${detail.id} · ${detail.name}`"
      size="sm"
      @close="detail = null"
    >
      <div class="flex gap-2 pb-4">
        <button
          class="btn sm"
          @click="openEdit(detail)"
        >
          <Pencil class="h-[13px] w-[13px]" /> 编辑资料
        </button>
      </div>
      <div class="rounded-lg bg-panel-2 p-4">
        <KvGrid :rows="detailRows" />
      </div>
      <div class="pt-4">
        <div class="text-[13px] font-semibold text-ink">
          流转记录
        </div>
        <div
          v-if="!detailLogs.length"
          class="mt-1.5 text-[12px] text-ink-3"
        >
          还没有流转记录
        </div>
        <div
          v-else
          class="mt-2 space-y-1.5"
        >
          <div
            v-for="l in detailLogs"
            :key="l.id"
            class="text-[12px] text-ink-2"
          >
            {{ l.at }} · {{ l.kind }}{{ l.who ? ` · ${l.who}` : '' }}{{ l.note ? `（${l.note}）` : '' }} · 登记人 {{ l.by }}
          </div>
        </div>
      </div>
    </Drawer>

    <AssetFormModal
      v-model:open="formOpen"
      :edit-id="editId"
    />

    <!-- ═══ 删除确认 (K2: 自绘居中壳收编 ConfirmBox, 后果段带 mono 编号走默认 slot) ═══ -->
    <ConfirmBox
      v-if="delFor"
      title="删除这条台账"
      ok-text="确认删除"
      cancel-text="取消"
      @close="delFor = null"
      @ok="confirmDelete"
    >
      <p class="mt-2 text-[12.5px] leading-[1.7] text-ink-2">
        要删除 <b class="font-mono">{{ delFor.id }}</b>「{{ delFor.name }}」吗？台账删掉之后不可恢复。
      </p>
    </ConfirmBox>

    <!-- ═══ 登记修复确认 (2026-10-20 受限维修闭环; 2026-10-22 拆出 AssetRepairCloseModal) ═══ -->
    <AssetRepairCloseModal
      ref="repairModal"
      v-model:open="repairOpen"
    />

    <AssetImportModal v-model:open="importOpen" />
    <AssetWarnModal v-model:open="warnOpen" />
    <ApprovalApplyModal
      v-model:open="repairApplyOpen"
      :initial-type="43"
    />

    <!-- ═══ 手动分配 (2026-10-22 手工流转「分配」方向复活; asset.issue 独立闸) ═══ -->
    <AssetIssueModal
      v-model:open="issueOpen"
      :asset="issueFor"
    />
  </div>
</template>
