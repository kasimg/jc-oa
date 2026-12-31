<script setup lang="ts">
// 公司账户 /coacct —— 原站同步 F97（diff-R15 §5），页面结构逐块照 SRC web/src/pages/CoAccounts.vue
// 这一页登记的是「对方账号」口径：哪个账号是我们自己的（互转不算支出）、哪个是某银行的贷款还款户（命中即判贷款流水）。
// 双轨（上线线 L07，契约 docs/api-contracts/fin.md §2）：读侧 CO_ACCOUNTS 由 ensureFinBoot 用后端
// coAccounts 键换水；写侧 save/remove 转 /api/coacct/*，失败文案走行内错误条 / toast（后端原句）。
// 本页写闸在后端 (act:coacct.edit 越权 403)；前端按钮显隐 = 后端 resolved 权限集纯映射
// (2026-10-18 Q2 定案替代旧「不灰化不隐藏」句)。
import { computed, ref, shallowRef } from 'vue'
import { Plus, Save, X } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useSubTabs } from '@/components/subTabsBridge'
import type { RailSubTab } from '@/layouts/railLayout'
import CoacctOverviewTab from './CoacctOverviewTab.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import Drawer from '@/components/Drawer.vue'
import DictQuickAdd from '@/components/DictQuickAdd.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { CO_ACCOUNTS, coAcctDeleteBlock, coAcctRemove, coAcctSave, coAcctStats } from '@/data/coaccts'
import type { CoAcct, CoAcctDraft, CoAcctRef } from '@/data/coaccts'
import { BANK_ACCOUNTS, BANK_FLOWS } from '@/data/banks'
import { PAYER_VALUES, findDictRow } from '@/data/system'
import { ensureFinBoot, refreshFin } from '@/data/costledger'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { intFmt, sessionName } from '@/utils/format'
import { useFormDirty } from '@/composables/useFormDirty'
import { toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { dictLabels } from '@/biz/dict'
import { PT } from '@/permPoints'

// P2 按钮闸 (刀5-F6): 页头新增 + 行内编辑/删除 = coacct.edit (POST /api/coacct/save|remove);
// 抽屉内提交钮不重复闸。seed 树点 act:coacct.edit 同名对齐。
const auth = useAuthStore()

/** 下拉取值同 SRC：开户银行/账户类型吃系统配置字典；公司主体是独立值域 PAYER_VALUES
 *  （bootstrap DICT.payer —— F116 裁决 payer 不进字典管理页，故不走 DICT_ROWS，见 system.ts） */
const dictVals = (code: string): string[] => dictLabels(findDictRow(code))
const PAYER_OPTIONS = PAYER_VALUES
// computed 现读 (T3): dictLabels 每次返回新数组, 快照会吃掉就地新增的值 —— 包一层 reactive 联动
const BANK_OPTIONS = computed(() => dictVals('bankList'))
const KIND_OPTIONS = computed(() => dictVals('acctKind'))
// 表单下拉换装 OaSelect (2026-11-05 全仓统一刀): 原空 option「请选择」改走 placeholder (不再落选项,
// 必填判据在数据层不变); 银行/类型吃字典留打字搜索, 公司主体是固定值域关搜索; kind 默认「普通账户」无空槽

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11, 含首挂): 直达本页时 import 链不经过
// costledger 的模块级换水 (换水缺口, 契约 §3), 原视图挂载兜底挪进 activated 并升级为
// refreshFin 真发 GET —— 公司账户露面见最新; 失败静默走 BOOT_ERRORS 警示条
useKeepAliveRefresh(() => void refreshFin())

const stats = computed(() => coAcctStats(CO_ACCOUNTS))
const KPIS = computed(() => [
  { label: '账户总数', value: intFmt(stats.value.total) },
  { label: '普通账户', value: intFmt(stats.value.normal) },
  { label: '还款账户', value: intFmt(stats.value.repay) },
])

// 页签 (判据 page.banned-stat-top: 统计进概览签, 不得压在列表签上方);
// 账户列表居第一签并作缺省签 —— 原单页露面内容/顺序 1:1
const TABS = [
  { key: 'accounts', label: '账户列表' },
  { key: 'overview', label: '概览' },
] as const
type TabKey = typeof TABS[number]['key']
const tab = ref<TabKey>('accounts')

/* ═══ 搜索 + 表头合并排序筛选 + 分页 (默认插入序倒序) ═══ */
const kw = ref('')
const baseAccounts = computed(() => {
  // newestFirst: 这张表没有创建时间，按插入序倒序 —— 新建的排最前
  const list = CO_ACCOUNTS.slice().reverse()
  const q = kw.value.trim().toLowerCase()
  if (!q) return list
  return list.filter((a) => [a.payer, a.bank, a.acctNo, a.kind].some((v) => String(v).toLowerCase().includes(q)))
})
const page = shallowRef(1)
const pageSize = shallowRef(20)

/** 6 列表 (ADR 0018 表头合并排序筛选): 行钮「编辑/删除」收编 actions 随 coacct.edit 点出列 */
const coAcctCols: OaCol<CoAcct>[] = [
  { key: 'payer', title: '公司主体', filterType: 'enum', tdClass: 'whitespace-nowrap font-bold text-ink' },
  { key: 'bank', title: '开户银行', filterType: 'enum', tdClass: 'whitespace-nowrap text-ink-2' },
  { key: 'acctNo', title: '银行账号', width: 'min-w-[190px]', filterType: 'text', tdClass: 'font-mono text-ink-2' },
  { key: 'kind', title: '账户类型', filterType: 'enum' },
  { key: 'lastLog', title: '最近变更', width: 'min-w-[170px]', filterType: 'text', tdClass: 'whitespace-nowrap text-[12.5px] text-ink-3', text: lastLog, filterValue: lastLog, sortValue: lastLog },
  { key: 'op', title: '操作', width: 'w-[110px]', type: 'actions', acts: () => (auth.hasPoint(PT['coacct.edit']) ? [{ k: 'edit', t: '编辑', icon: 'pencil' }, { k: 'del', t: '删除', icon: 'trash', danger: true }] : []) },
]

const {
  colFilters,
  sort,
  filteredRows: filtered,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseAccounts.value, () => coAcctCols, {
  topFilterKey: () => [kw.value, CO_ACCOUNTS.length],
})

function resetFilters(): void {
  kw.value = ''
  clearColFilters()
}

function onCoAcctAct(a: CoAcct, k: string): void {
  if (k === 'edit') open(a)
  else if (k === 'del') tryKill(a)
}

/* ═══ 引用面 (删除拦截): 口径适配 —— 本仓 BANK_FLOWS 无「对方账号」列, 折成 主体 · 银行 现算 ═══ */
const flowRefs = computed<CoAcctRef[]>(() => {
  const out: CoAcctRef[] = []
  for (const f of BANK_FLOWS) {
    const a = BANK_ACCOUNTS.find((x) => x.name === f.account)
    if (a) out.push({ payer: a.entity, bank: a.bank })
  }
  return out
})
function lastLog(a: CoAcct): string {
  const l = a.logs[0]
  return l ? `${l.at} ${l.who}` : '—'
}

/* ═══ 新增/编辑抽屉 ═══ */
const drawer = ref(false)
const editing = ref<CoAcct | null>(null)
const isNew = ref(false)
const form = ref<CoAcctDraft>({ payer: '', bank: '', acctNo: '', kind: '普通账户' })
const { isDirty } = useFormDirty(() => form.value, drawer)
function open(a: CoAcct | null): void {
  isNew.value = !a
  editing.value = a
  form.value = a
    ? { payer: a.payer, bank: a.bank, acctNo: a.acctNo, kind: a.kind }
    : { payer: '', bank: '', acctNo: '', kind: '普通账户' }
  drawer.value = true // 新增态 editing 为 null，可见性不能挂在它上面
}
function close(): void {
  drawer.value = false
}
/** 编辑态抽屉底部的变更留痕列表：新增态没有历史，读空数组 */
const editingLogs = computed(() => (isNew.value || !editing.value ? [] : editing.value.logs))
/** 必填三条 + 账号唯一（归一化后比）都卡在数据层，页面只转述原因（API 轨即后端原句） */
async function save(): Promise<void> {
  const bad = await coAcctSave(form.value, isNew.value ? null : editing.value, sessionName())
  if (bad) {
    toast(bad, 'err')
    return
  }
  toast('已保存')
  close()
}

/* ═══ 删除: 拦截原因由业务层给 —— 人才知道该先去动哪张表 ═══ */
const killing = ref<CoAcct | null>(null)
function tryKill(a: CoAcct): void {
  const block = coAcctDeleteBlock(CO_ACCOUNTS, a.id, flowRefs.value)
  if (block) {
    toast(block, 'err')
    return
  }
  killing.value = a
}
async function doKill(): Promise<void> {
  if (!killing.value) return
  const bad = await coAcctRemove(killing.value.id)
  if (bad) {
    toast(bad, 'err')
    killing.value = null
    return
  }
  toast('已删除')
  killing.value = null
}

useTopbarActions(computed<TopbarActionItem[]>(() => (
  auth.hasPoint(PT['coacct.edit'])
    ? [{ id: 'coacct-new', label: '新增账户', icon: Plus, primary: true, onClick: () => open(null) }]
    : []
)))

const subTabsInRail = useSubTabs(computed<RailSubTab[]>(() => TABS.map((t) => ({
  name: `coacct:${t.key}`,
  title: t.label,
  shortLabel: t.label.slice(0, 2),
  active: tab.value === t.key,
  onSelect: () => { tab.value = t.key },
}))))

useFilterRail(computed<FilterRailConfig | null>(() => {
  if (tab.value !== 'accounts') return null
  return {
    searchEnabled: true,
    search: kw.value,
    searchPlaceholder: '搜索公司主体 / 银行 / 账号 / 类型…',
    onUpdateSearch: (v) => { kw.value = v; page.value = 1 },
    cols: coAcctCols,
    colFilters: colFilters.value,
    conflictCols: conflictCols.value,
    facetLoader,
    onUpdateColFilters: (next) => { colFilters.value = next; page.value = 1 },
    onClearAll: resetFilters,
  }
}))
</script>

<template>
  <!-- 刀3批4 视口帽: 页根 page-bounded 收缩链, 列表卡 flex-1 内滚, KPI/搜索钉住 -->
  <div class="page-bounded">
    <PageHeader title="公司账户" />

    <DataLoadBanner
      class="flex-none"
      tag="fin"
      :retry="() => void ensureFinBoot()"
    />

    <OptionalPageTabs
      :enabled="!subTabsInRail"
      wrapper-class="flex min-h-0 flex-1 flex-col"
      :tabs="TABS"
      :active="tab"
      bounded
      @select="tab = $event"
    >
      <template v-if="tab === 'accounts'">
        <!-- 账户列表签: 筛选卡 + 表格卡由 ListPane 一体承载 (筛选值经值袋桥接, 过滤仍走本页 filtered) -->
        <!-- 6 列表 (刀3批4 迁 OaTable): 三列排序受控键走 useSort 单源 (newestFirst 插入序倒序兜底留在 filtered), 行钮收编 actions -->
        <ListPane
          v-model:search="kw"
          v-model:col-filters="colFilters"
          v-model:sort="sort"
          v-model:page="page"
          v-model:page-size="pageSize"
          header-filter
          hide-top-bar
          :cols="coAcctCols"
          :rows="filtered"
          :facet-loader="facetLoader"
          :conflict-cols="conflictCols"
          :filter-epoch="filterEpoch"
          :row-key="(a: CoAcct) => a.id"
          empty-text="还没有录入公司账户"
          @reset="resetFilters"
          @act="onCoAcctAct"
        >
          <template #cell-kind="{ row }">
            <!-- SRC 表内 badge.plain 被 .tbl .badge 抹成纯文本 (还款=ink-1 / 普通=ink-3)，故不渲染胶囊 -->
            <span :class="row.kind === '还款账户' ? 'text-[12.5px] font-medium text-ink' : 'text-[12.5px] text-ink-3'">{{ row.kind }}</span>
          </template>
        </ListPane>
      </template>

      <!-- 概览签 (看板形态: 子件 CoacctOverviewTab, 抽出后本页不再 KpiStrip 与表格壳共现) -->
      <template v-else>
        <CoacctOverviewTab :kpis="KPIS" />
      </template>
    </OptionalPageTabs>

    <!-- 新增/编辑抽屉 (壳收编通用 Drawer, Z3): 宽 620 / z-50 缺省 / 内容区自滚保真 (max-h-full 内滚, header·footer 定住) -->
    <Drawer
      v-if="drawer"
      :open="drawer"
      module="finance"
      :title="isNew ? '新增公司账户' : '编辑公司账户'"
      size="sm"
      :dirty="isDirty"
      @close="close"
    >
      <div class="space-y-3">
        <OaModalCard>
          <div class="grid grid-cols-2 gap-3.5">
            <OaFormField
              label="公司主体"
              required
            >
              <OaSelect
                v-model="form.payer"
                class="w-full"
                size="md"
                :options="PAYER_OPTIONS"
                placeholder="请选择"
              />
            </OaFormField>
            <OaFormField
              label="开户银行"
              required
            >
              <OaSelect
                v-model="form.bank"
                class="w-full"
                size="md"
                :options="BANK_OPTIONS"
                placeholder="请选择"
              />
              <DictQuickAdd
                code="bankList"
                @added="form.bank = $event"
              />
            </OaFormField>
            <OaFormField
              label="银行账号"
              required
              :span="2"
            >
              <input
                v-model="form.acctNo"
                class="inp h-9 w-full text-[13px]"
              >
            </OaFormField>
            <OaFormField
              label="账户类型"
              required
            >
              <OaSelect
                v-model="form.kind"
                class="w-full"
                size="md"
                :options="KIND_OPTIONS"
              />
              <DictQuickAdd
                code="acctKind"
                @added="form.kind = $event"
              />
            </OaFormField>
          </div>
        </OaModalCard>
        <OaModalCard
          v-if="editingLogs.length"
          title="变更记录"
          :palette-index="1"
        >
          <div
            v-for="(l, i) in editingLogs"
            :key="i"
            class="mt-2 first:mt-0 text-[12.5px] leading-[1.7] text-ink-2"
          >
            <span class="text-ink-3">{{ l.at }} {{ l.who }}</span>
            {{ l.field }}：{{ l.from || '（空）' }} → {{ l.to }}
          </div>
        </OaModalCard>
      </div>

      <template #footer>
        <div class="flex items-center justify-end gap-2">
          <button
            class="btn"
            @click="close"
          >
            <X class="h-[15px] w-[15px]" /> 取消
          </button>
          <button
            class="btn primary"
            @click="save"
          >
            <Save class="h-[15px] w-[15px]" /> 保存
          </button>
        </div>
      </template>
    </Drawer>

    <!-- 删除确认 (K2: 自绘居中壳收编 ConfirmBox, 取消钮走「再想想」缺省文案) -->
    <ConfirmBox
      v-if="killing"
      title="删除公司账户"
      :consequence="`删除「${killing.payer} · ${killing.bank} · ${killing.acctNo}」，该账号将不再参与互转剔除与贷款识别。`"
      ok-text="删除"
      cancel-text="再想想"
      @close="killing = null"
      @ok="doKill"
    />
  </div>
</template>
