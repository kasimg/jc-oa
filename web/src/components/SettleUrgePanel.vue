<script setup lang="ts">
// 催促记录页签 (2026-10-14 自 views/settle/index.vue 抽出, A4 巨页拆分): 未完成按 PM 现算 + 催促留痕记录 + 催促弹窗
import { computed, ref, shallowRef, watch } from 'vue'
import { AlertTriangle, CircleCheck } from 'lucide-vue-next'
import ListPane from '@/components/ListPane.vue'
import OaSelect from '@/components/OaSelect.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import SettleUrgeModal from '@/components/SettleUrgeModal.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { settleParams } from '@/data/system'
import { URGE_LOGS, SETTLE_APPLIES, urgePm, urgeRows } from '@/data/settles'
import type { SettleApply, UrgeLog, UrgeMessage, UrgeRow } from '@/data/settles'
import { PT } from '@/permPoints'

const props = defineProps<{
  /** 深链初值: 'records' 直开催促记录; 未知/缺省 = 未完成情况 */
  sub?: string
}>()

// ──── 面板内二级签 (刀4 催促记录): 未完成情况 / 催促记录; 切签只改本地态, 地址栏归父页 ────
const SUB_TABS = [
  { key: 'undone', label: '未完成情况' },
  { key: 'records', label: '催促记录' },
] as const
type SubKey = typeof SUB_TABS[number]['key']
const active = shallowRef<SubKey>(props.sub === 'records' ? 'records' : 'undone')
// 深链重入: 缓存期 query 再消费父页只改 prop, 这里跟一手
watch(() => props.sub, (v) => { active.value = v === 'records' ? 'records' : 'undone' })

const tick = ref(0)
function bump(): void { tick.value += 1 }
// P2 按钮闸 (刀5-F1): 催促走 /settle/urge-pm = settle.urge (seed 只挂财务与管理线)
const auth = useAuthStore()
/** 每次 tick 重算并浅克隆, 保证对象级变更触发重渲染 */
const all = computed<SettleApply[]>(() => {
  void tick.value
  return SETTLE_APPLIES.map((a) => ({ ...a }))
})
const saving = ref(false) // ⑤ 自己的提交忙态 (页签互斥, 与①不再共用)

const urgeMonths = computed(() => [...new Set(all.value.map((a) => a.month))].sort((x, y) => y.localeCompare(x)))
// 催促月份下拉换装 OaSelect (2026-11-05 统一刀): 候选随台账月份走, 无空值槽 (必有选中月)
const urgeMonthOpts = computed(() => urgeMonths.value.map((m) => ({ v: m, t: m })))
const urgeMonth = ref('2026-12')
const uRows = computed<UrgeRow[]>(() => {
  void tick.value
  return urgeRows(all.value, urgeMonth.value)
})
/** 催促弹窗当前行（SRC urging 同位）；null = 没开 */
const urging = ref<UrgeRow | null>(null)
/** 弹窗内那条失败提示（SRC aerr 同位）；每次开弹窗清空 */
const urgeErr = ref('')
function openUrge(r: UrgeRow): void {
  urgeErr.value = ''
  urging.value = r
}
/**
 * 弹窗「确定」：服务端组装站内信发给被催的项目负责人 + 落留痕 (2026-11-07 起真发; 渠道恒为站内消息)。
 * preview = 弹窗刚展示的那份, 带回服务端逐字对账 (内容刚变则拒发, 弹窗按新数据重出预览)。
 * 出错时弹窗不关、错误在弹窗里说（SRC Modal 的 onOk 返回 false + aerr 同语义）——
 * 关掉等于没说，用户以为催过了；成功才关窗并 toast。
 */
async function submitUrge(note: string, preview: UrgeMessage | null): Promise<void> {
  const r = urging.value
  if (!r || saving.value) return
  saving.value = true
  try {
    await urgePm(r, urgeMonth.value, note, preview)
    urgeErr.value = ''
    urging.value = null
    bump()
    toast(`已向 ${r.pm} 发送站内催办消息`)
  } catch (e) {
    urgeErr.value = e instanceof Error ? e.message : String(e)
  } finally {
    saving.value = false
  }
}

// ──── 未完成情况表 (ADR 0018 表头合并排序筛选与交叉分面联动) ────
const uPage = shallowRef(1)
const uPageSize = shallowRef(20)
const uKeyword = ref('')
const uBaseRows = computed<UrgeRow[]>(() => {
  const q = uKeyword.value.trim().toLowerCase()
  if (!q) return uRows.value
  return uRows.value.filter((r) =>
    r.pm.toLowerCase().includes(q)
    || r.undone.some((a) => `${a.id}（${a.state}）`.toLowerCase().includes(q))
    || r.heldSups.some((s) => s.toLowerCase().includes(q)))
})
const urgeCols: OaCol<UrgeRow>[] = [
  { key: 'pm', title: '项目经理', strong: true, filterType: 'enum' },
  {
    key: 'undone',
    title: '未完成 / 总数',
    num: true,
    filterType: 'num',
    text: (r) => `${r.undone.length}/${r.total}`,
    filterValue: (r) => r.undone.length,
    sortValue: (r) => r.undone.length,
  },
  {
    key: 'apps',
    title: '未完成申请',
    filterType: 'multi',
    filterValues: (r) => r.undone.map((a) => `${a.id}（${a.state}）`),
    sortValue: (r) => r.undone.map((a) => a.id).join('、'),
  },
  {
    key: 'held',
    title: '牵连等待的供应商',
    filterType: 'multi',
    filterValues: (r) => r.heldSups,
    sortValue: (r) => r.heldSups.join('、'),
  },
  {
    key: 'op',
    title: '操作',
    width: 'w-[90px]',
    type: 'actions',
    acts: () => (auth.hasPoint(PT['settle.urge']) ? ([{ k: 'urge', t: '催促', icon: 'bell', primary: true, disabled: saving.value }] as OaRowAct[]) : []),
  },
]
const {
  colFilters: uColFilters,
  sort: uSort,
  filteredRows: uFilteredRows,
  conflictCols: uConflictCols,
  facetLoader: uFacetLoader,
  filterEpoch: uFilterEpoch,
  clearColFilters: clearUColFilters,
} = useTableHeaderFilter(() => uBaseRows.value, () => urgeCols, {
  topFilterKey: () => [uKeyword.value, urgeMonth.value],
})
const urgeEmpty = computed(() => (uKeyword.value.trim() || Object.keys(uColFilters.value).length
  ? '没有符合条件的未完成记录'
  : `${urgeMonth.value} 全部结完，没有要催的人`))
function resetUFilters(): void {
  uKeyword.value = ''
  clearUColFilters()
}
function onUrgeAct(r: UrgeRow, k: string): void {
  if (k === 'urge') openUrge(r)
}

// ──── 催促记录表 (ADR 0018 表头合并排序筛选与交叉分面联动) ────
const logPage = shallowRef(1)
const logPageSize = shallowRef(20)
const logKeyword = ref('')
const logBaseRows = computed<UrgeLog[]>(() => {
  void tick.value
  const q = logKeyword.value.trim().toLowerCase()
  if (!q) return [...URGE_LOGS]
  return URGE_LOGS.filter((r) =>
    r.month.toLowerCase().includes(q)
    || r.pm.toLowerCase().includes(q)
    || r.by.toLowerCase().includes(q)
    || r.channels.some((c) => c.toLowerCase().includes(q)))
})
const logCols: OaCol<UrgeLog>[] = [
  { key: 'month', title: '月份', filterType: 'month' },
  { key: 'pm', title: '项目经理', strong: true, filterType: 'enum' },
  { key: 'channels', title: '催促方式', filterType: 'multi', text: (r) => (r.channels.length ? r.channels.join('、') : '—'), filterValues: (r) => r.channels },
  { key: 'at', title: '发送时间', filterType: 'date', filterValue: (r) => r.at, sortValue: (r) => r.at },
  { key: 'by', title: '操作人', filterType: 'enum' },
]
const {
  colFilters: logColFilters,
  sort: logSort,
  filteredRows: logFilteredRows,
  conflictCols: logConflictCols,
  facetLoader: logFacetLoader,
  filterEpoch: logFilterEpoch,
  clearColFilters: clearLogColFilters,
} = useTableHeaderFilter(() => logBaseRows.value, () => logCols, {
  defaultCompare: (a, b) => b.at.localeCompare(a.at),
  topFilterKey: () => logKeyword.value,
})
function resetLogFilters(): void {
  logKeyword.value = ''
  clearLogColFilters()
}

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => (
  active.value === 'undone'
    ? {
      scopes: SUB_TABS.map((t) => ({ key: t.key, label: t.label })),
      activeScope: active.value,
      onSelectScope: (k) => { active.value = k as SubKey },
      searchEnabled: true,
      search: uKeyword.value,
      searchPlaceholder: '搜索项目经理 / 申请 / 供应商…',
      onUpdateSearch: (v) => { uKeyword.value = v },
      cols: urgeCols,
      colFilters: uColFilters.value,
      conflictCols: uConflictCols.value,
      facetLoader: uFacetLoader,
      onUpdateColFilters: (next) => { uColFilters.value = next },
      onClearAll: resetUFilters,
    }
    : {
      scopes: SUB_TABS.map((t) => ({ key: t.key, label: t.label })),
      activeScope: active.value,
      onSelectScope: (k) => { active.value = k as SubKey },
      searchEnabled: true,
      search: logKeyword.value,
      searchPlaceholder: '搜索月份 / 项目经理 / 操作人…',
      onUpdateSearch: (v) => { logKeyword.value = v },
      cols: logCols,
      colFilters: logColFilters.value,
      conflictCols: logConflictCols.value,
      facetLoader: logFacetLoader,
      priorityCols: ['month', 'pm', 'by'],
      onUpdateColFilters: (next) => { logColFilters.value = next },
      onClearAll: resetLogFilters,
    }
)))
</script>

<template>
  <OptionalPageTabs
    :enabled="!hasFilterRail"
    wrapper-class="flex min-h-0 flex-1 flex-col gap-3"
    :tabs="SUB_TABS"
    :active="active"
    flush
    @select="active = $event"
  >
    <template v-if="active === 'undone'">
      <div
        class="flex flex-wrap items-center gap-2.5 rounded-[10px] px-4 py-3 text-[13px] leading-[1.7]"
        :class="uRows.length ? 'border border-warn/30 bg-warn-soft text-warn' : 'bg-info-soft text-ink-2'"
      >
        <AlertTriangle
          v-if="uRows.length"
          class="h-[16px] w-[16px] shrink-0"
        />
        <CircleCheck
          v-else
          class="h-[16px] w-[16px] shrink-0"
        />
        <span class="min-w-0 flex-1">{{ urgeMonth }} 期望完成日为每月 <b>{{ settleParams().dueDay }} 号</b>。<template
          v-if="uRows.length"
        ><b>{{ uRows.length }} 位</b>项目经理尚有未完成的结算申请。</template><template v-else>全部项目经理的结算申请均已完成。</template></span>
        <OaSelect
          v-model="urgeMonth"
          class="iw-s shrink-0"
          size="md"
          :options="urgeMonthOpts"
        />
      </div>
      <ListPane
        v-model:search="uKeyword"
        v-model:col-filters="uColFilters"
        v-model:sort="uSort"
        v-model:page="uPage"
        v-model:page-size="uPageSize"
        header-filter
        :search-enabled="!hasFilterRail"
        :hide-top-bar="hasFilterRail"
        search-placeholder="搜索项目经理 / 申请 / 供应商…"
        :cols="urgeCols"
        :rows="uFilteredRows"
        :facet-loader="uFacetLoader"
        :conflict-cols="uConflictCols"
        :filter-epoch="uFilterEpoch"
        :row-key="(r: UrgeRow) => r.pm"
        :empty-text="urgeEmpty"
        @act="onUrgeAct"
        @reset="resetUFilters"
      >
        <template
          v-if="!hasFilterRail"
          #top-left
        >
          <span class="shrink-0 text-[13.5px] font-bold text-ink">
            未完成情况（按项目经理）
          </span>
        </template>
        <template #cell-apps="{ row }">
          <div
            v-for="a in row.undone"
            :key="a.id"
            class="text-[12.5px] text-ink-2"
          >
            {{ a.id }}（{{ a.state }}）
          </div>
        </template>
        <template #cell-held="{ row }">
          <template v-if="row.heldSups.length">
            <span
              v-for="s in row.heldSups"
              :key="s"
              v-oa-tip="'该供应商当月已先行放行生成结算单；你延期的这部分事后再结，只能另出一张补结算单（独立盖章件、发票与付款）'"
              class="badge warn mr-1"
            >{{ s }}</span>
          </template>
          <span v-else>—</span>
        </template>
      </ListPane>
    </template>
    <ListPane
      v-else
      v-model:search="logKeyword"
      v-model:col-filters="logColFilters"
      v-model:sort="logSort"
      v-model:page="logPage"
      v-model:page-size="logPageSize"
      header-filter
      :search-enabled="!hasFilterRail"
      :hide-top-bar="hasFilterRail"
      search-placeholder="搜索月份 / 项目经理 / 操作人…"
      :cols="logCols"
      :rows="logFilteredRows"
      :facet-loader="logFacetLoader"
      :conflict-cols="logConflictCols"
      :filter-epoch="logFilterEpoch"
      :row-key="(r: UrgeLog) => `${r.pm}|${r.month}|${r.at}|${r.by}`"
      empty-text="暂无催促记录"
      @reset="resetLogFilters"
    >
      <template
        v-if="!hasFilterRail"
        #top-left
      >
        <span class="shrink-0 text-[13.5px] font-bold text-ink">
          催促记录
        </span>
      </template>
    </ListPane>
  </OptionalPageTabs>

  <!-- ⑤ 催促记录行 → 「催促 {PM}」弹窗（说明 + 服务端组装的站内信预览，diff-R13 §6 44） -->
  <SettleUrgeModal
    :row="urging"
    :month="urgeMonth"
    :error="urgeErr"
    @close="urging = null"
    @save="submitUrge"
  />
</template>
