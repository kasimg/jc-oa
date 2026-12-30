<script setup lang="ts">
// 基地薪酬·项目绩效规则面板 (V465 ticket 08):
// 按「基地 × 执行计价明细」维护唯一当前规则 (按日/按月、保底量 t、基础绩效 b 允许 0、超额单价 x)，
// 不设生效月份或月中分段；每次变更自动写入 append-only 变更日志并展示前后参数。
import { computed, reactive, ref, shallowRef, watch } from 'vue'
import { History, SlidersHorizontal } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  BASE_PAYROLL_PERF_RULES,
  BASE_PAYROLL_PERF_RULE_LOGS,
  deleteBasePayrollPerfRule,
  loadBasePayrollPerfRuleLogs,
  loadBasePayrollPerfRules,
  queryBasePayrollPerfRulesFacets,
  saveBasePayrollPerfRule,
  type BasePerfRuleRow,
  type PerfCycleType,
} from '@/data/baseOperatingPayrollPerf'
import { readWithToast, submitWithToast, toast } from '@/stores/toast'
import { money } from '@/utils/format'

const props = defineProps<{ baseId: string }>()

const busy = shallowRef(false)
const keyword = shallowRef('')
const editOpen = shallowRef(false)
const logsOpen = shallowRef(false)
const logsTitle = shallowRef('绩效规则变更日志')
const deleteTarget = ref<BasePerfRuleRow | null>(null)
const deleteReason = shallowRef('')

const ruleForm = reactive<{
  id: string
  pricingDetailId: string
  label: string
  cycleType: PerfCycleType
  floorQty: number
  basePerf: number
  overUnitPrice: number
  reason: string
}>({
  id: '',
  pricingDetailId: '',
  label: '',
  cycleType: 'DAILY',
  floorQty: 0,
  basePerf: 0,
  overUnitPrice: 0,
  reason: '',
})

const { isDirty } = useFormDirty(ruleForm, editOpen)
const resetRuleForm = useResetOnOpen(editOpen, () => {
  Object.assign(ruleForm, {
    id: '',
    pricingDetailId: '',
    label: '',
    cycleType: 'DAILY' as PerfCycleType,
    floorQty: 0,
    basePerf: 0,
    overUnitPrice: 0,
    reason: '',
  })
})

const unconfiguredCount = computed(() =>
  BASE_PAYROLL_PERF_RULES.filter((r) => !r.configured).length,
)

const cols: OaCol<BasePerfRuleRow>[] = [
  {
    key: 'projectName',
    title: '项目 / 执行计价明细',
    strong: true,
    filterType: 'text',
    text: (r) => `${r.projectName} (${r.projectCode}) · ${r.stage ? `${r.stage} / ` : ''}${r.dataType} (${r.unit})`,
  },
  {
    key: 'configured',
    title: '配置状态',
    type: 'badge',
    filterType: 'enum',
    text: (r) => (r.configured ? `已配置 · v${String(r.version ?? 1)}` : '未配置规则'),
    tone: (r) => (r.configured ? 'up' : 'warn'),
  },
  {
    key: 'cycleTypeText',
    title: '核算周期',
    width: 'w-[90px]',
    filterType: 'enum',
    text: (r) => (r.configured ? r.cycleTypeText : '—'),
  },
  {
    key: 'floorQty',
    title: '保底量 (t)',
    num: true,
    filterType: 'num',
    text: (r) => (r.configured && r.floorQty != null ? String(r.floorQty) : '—'),
  },
  {
    key: 'basePerf',
    title: '基础绩效 (b)',
    num: true,
    filterType: 'num',
    text: (r) => (r.configured && r.basePerf != null ? money(r.basePerf) : '—'),
  },
  {
    key: 'overUnitPrice',
    title: '超额单价 (x)',
    num: true,
    filterType: 'num',
    text: (r) => (r.configured && r.overUnitPrice != null ? String(r.overUnitPrice) : '—'),
  },
  {
    key: 'updatedAt',
    title: '最近更新',
    width: 'w-[175px]',
    filterType: 'date',
    text: (r) => (r.configured ? `${r.updatedByName ? `${r.updatedByName} · ` : ''}${r.updatedAt}` : '—'),
  },
  {
    key: 'actions',
    title: '操作',
    type: 'actions',
    acts: (r) => [
      { k: 'edit', t: r.configured ? '编辑规则' : '配置规则', icon: 'pencil' },
      { k: 'logs', t: '日志', icon: 'eye' },
      ...(r.configured ? [{ k: 'del', t: '删除', icon: 'trash' as const, danger: true }] : []),
    ],
  },
]

const {
  page, pageSize, colFilters, sort, filterEpoch,
  visibleCols, conflictCols, facetLoader, resetAll,
} = useServerTableFilter<BasePerfRuleRow>({
  cols: () => cols,
  total: () => BASE_PAYROLL_PERF_RULES.length,
  topFilterKey: () => `${props.baseId}|${keyword.value}`,
  immediate: true,
  loadPage: async (q) => {
    if (!props.baseId) return
    await readWithToast(
      () => loadBasePayrollPerfRules(props.baseId, keyword.value, q.colFilters, q.sort),
      '读取项目绩效规则失败',
    )
  },
  loadFacets: (colKey, kw, active) => queryBasePayrollPerfRulesFacets(props.baseId, colKey, kw, active, keyword.value),
})

function resetFilters(): void {
  keyword.value = ''
  resetAll()
}

function openEdit(row: BasePerfRuleRow): void {
  resetRuleForm()
  Object.assign(ruleForm, {
    id: row.id || '',
    pricingDetailId: row.pricingDetailId,
    label: `${row.projectName} · ${row.dataType}（${row.unit}）`,
    cycleType: (row.cycleType || 'DAILY') as PerfCycleType,
    floorQty: row.floorQty ?? 0,
    basePerf: row.basePerf ?? 0,
    overUnitPrice: row.overUnitPrice ?? 0,
    reason: '',
  })
  editOpen.value = true
}

async function openLogs(pricingDetailId = '', title = '全部绩效规则变更日志'): Promise<void> {
  logsTitle.value = title
  await readWithToast(async () => {
    await loadBasePayrollPerfRuleLogs(props.baseId, pricingDetailId)
    logsOpen.value = true
  }, '读取绩效规则变更日志失败')
}

function onAct(row: BasePerfRuleRow, key: string): void {
  if (key === 'edit') {
    openEdit(row)
  } else if (key === 'logs') {
    void openLogs(row.pricingDetailId, `变更日志 · ${row.projectName} · ${row.dataType}`)
  } else if (key === 'del') {
    deleteReason.value = ''
    deleteTarget.value = row
  }
}

async function saveRule(): Promise<void> {
  if (!ruleForm.pricingDetailId) return
  if (ruleForm.floorQty < 0 || ruleForm.basePerf < 0 || ruleForm.overUnitPrice < 0) {
    toast('保底量、基础绩效和超额单价须大于等于 0', 'err')
    return
  }
  busy.value = true
  try {
    const ok = await submitWithToast(
      () => saveBasePayrollPerfRule(props.baseId, {
        id: ruleForm.id || undefined,
        pricingDetailId: ruleForm.pricingDetailId,
        cycleType: ruleForm.cycleType,
        floorQty: Number(ruleForm.floorQty),
        basePerf: Number(ruleForm.basePerf),
        overUnitPrice: Number(ruleForm.overUnitPrice),
        reason: ruleForm.reason.trim() || undefined,
      }),
      '项目绩效规则已保存',
    )
    if (ok) editOpen.value = false
  } finally {
    busy.value = false
  }
}

async function confirmDelete(): Promise<void> {
  const target = deleteTarget.value
  if (!target?.id) return
  busy.value = true
  try {
    const ok = await submitWithToast(
      () => deleteBasePayrollPerfRule(props.baseId, target.id, deleteReason.value.trim()),
      '项目绩效规则已删除',
    )
    if (ok) deleteTarget.value = null
  } finally {
    busy.value = false
  }
}

watch(() => props.baseId, () => {
  editOpen.value = false
  logsOpen.value = false
  deleteTarget.value = null
})

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜索项目编号 / 项目名 / 数据类型 / 单位',
  onUpdateSearch: (v) => { keyword.value = v },
  cols: visibleCols.value,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: resetFilters,
})))

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => [{
  id: 'bo-pay-perf-logs',
  label: '变更日志',
  icon: History,
  disabled: busy.value,
  onClick: () => { void openLogs('', '全部绩效规则变更日志') },
}]))
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col gap-3">
    <div class="flex flex-wrap items-center justify-between gap-2 rounded-[10px] border border-line bg-panel px-4 py-3">
      <div class="flex flex-wrap items-center gap-2 text-[12px]">
        <span class="inline-flex items-center gap-1.5 font-medium text-ink">
          <SlidersHorizontal class="h-3.5 w-3.5 text-accent" />
          公式：0 量得 0 元；0 &lt; n ≤ t 得 b 元（b 允许为 0）；n &gt; t 得 b + (n − t) × x 元
        </span>
        <span
          v-if="unconfiguredCount > 0"
          class="rounded-full bg-amber-50 px-2.5 py-0.5 text-[11.5px] font-medium text-amber-700"
        >
          {{ unconfiguredCount }} 条已挂载明细未配规则（算薪将暂按 0 计并标红）
        </span>
      </div>
      <button
        v-if="!hasTopbarActions"
        type="button"
        class="btn"
        :disabled="busy"
        @click="openLogs('', '全部绩效规则变更日志')"
      >
        <History class="h-3.5 w-3.5" />变更日志
      </button>
    </div>

    <ListPane
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      :search-enabled="!hasFilterRail"
      :hide-top-bar="hasFilterRail"
      search-placeholder="搜索项目编号 / 项目名 / 数据类型 / 单位"
      :cols="visibleCols"
      :rows="BASE_PAYROLL_PERF_RULES"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(r: BasePerfRuleRow) => r.pricingDetailId"
      :cap="false"
      empty-text="当前基地暂无已挂载的项目执行计价明细"
      @reset="resetFilters"
      @act="onAct"
    />

    <Drawer
      v-model:open="editOpen"
      size="sm"
      :title="ruleForm.id ? '编辑项目绩效规则' : '配置项目绩效规则'"
      :dirty="isDirty"
      :busy="busy"
    >
      <div class="space-y-3">
        <div class="rounded-[10px] border border-line bg-surface-2/40 px-3 py-2 text-[12.5px] text-ink">
          明细：<strong>{{ ruleForm.label }}</strong>
        </div>

        <div>
          <label class="mb-1 block text-[12px] font-semibold text-ink">核算周期</label>
          <OaSelect
            v-model="ruleForm.cycleType"
            class="w-full"
            size="md"
            :options="[
              { v: 'DAILY', t: '按自然日（逐日高精度计算后汇总全月）' },
              { v: 'MONTHLY', t: '按自然月（全月产量合并计算一次）' },
            ]"
          />
        </div>

        <div class="grid grid-cols-3 gap-2">
          <div>
            <label class="mb-1 block text-[12px] font-semibold text-ink">保底量 t</label>
            <input
              v-model.number="ruleForm.floorQty"
              type="number"
              min="0"
              step="0.01"
              class="inp w-full tabular-nums"
            >
          </div>
          <div>
            <label class="mb-1 block text-[12px] font-semibold text-ink">基础绩效 b（可为 0）</label>
            <input
              v-model.number="ruleForm.basePerf"
              type="number"
              min="0"
              step="0.01"
              class="inp w-full tabular-nums"
            >
          </div>
          <div>
            <label class="mb-1 block text-[12px] font-semibold text-ink">超额单价 x</label>
            <input
              v-model.number="ruleForm.overUnitPrice"
              type="number"
              min="0"
              step="0.0001"
              class="inp w-full tabular-nums"
            >
          </div>
        </div>

        <div>
          <label class="mb-1 block text-[12px] font-semibold text-ink">变更说明</label>
          <OaTextarea
            v-model="ruleForm.reason"
            placeholder="可选：说明本次规则配置或调价原因"
          />
        </div>

        <div class="rounded-[10px] border border-line bg-surface-2/40 px-3 py-2 text-[11.5px] text-ink-3">
          唯一当前规则（不设生效月份或月中分段）；保存后立即记入变更日志。未封账算薪将在提示「计算依据已变更」后由操作人选择重算或直封。
        </div>
      </div>

      <template #footer>
        <button
          type="button"
          class="btn"
          :disabled="busy"
          @click="editOpen = false"
        >
          取消
        </button>
        <button
          type="button"
          class="btn primary"
          :disabled="busy"
          @click="saveRule"
        >
          保存规则
        </button>
      </template>
    </Drawer>

    <Drawer
      v-model:open="logsOpen"
      size="md"
      :title="logsTitle"
      :dirty="false"
      :busy="busy"
    >
      <div
        v-if="!BASE_PAYROLL_PERF_RULE_LOGS.length"
        class="rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
      >
        暂无绩效规则变更记录
      </div>
      <div
        v-else
        class="space-y-2.5"
      >
        <div
          v-for="log in BASE_PAYROLL_PERF_RULE_LOGS"
          :key="log.id"
          class="rounded-[10px] border border-line bg-panel p-3 text-[12px]"
        >
          <div class="flex flex-wrap items-center justify-between gap-2">
            <div class="font-semibold text-ink">
              {{ log.actionText }} · {{ log.projectName }} · {{ log.dataType }}（{{ log.unit }}）
            </div>
            <div class="text-ink-3">
              {{ log.operatorName }} · {{ log.createdAt }}
            </div>
          </div>
          <div class="mt-1.5 grid grid-cols-1 gap-1.5 text-[11.5px] text-ink-2 sm:grid-cols-2">
            <div v-if="log.versionBefore != null">
              变更前 (v{{ log.versionBefore }})：{{ log.beforeCycleType === 'DAILY' ? '按日' : '按月' }} /
              t={{ log.beforeFloorQty }} / b={{ money(log.beforeBasePerf ?? 0) }} / x={{ log.beforeOverUnitPrice }}
            </div>
            <div v-if="log.versionAfter != null">
              变更后 (v{{ log.versionAfter }})：{{ log.afterCycleType === 'DAILY' ? '按日' : '按月' }} /
              t={{ log.afterFloorQty }} / b={{ money(log.afterBasePerf ?? 0) }} / x={{ log.afterOverUnitPrice }}
            </div>
          </div>
          <div
            v-if="log.reason"
            class="mt-1 text-[11.5px] text-ink-3"
          >
            说明：{{ log.reason }}
          </div>
        </div>
      </div>
    </Drawer>

    <ConfirmBox
      v-if="deleteTarget"
      :title="`删除「${deleteTarget.projectName} · ${deleteTarget.dataType}」的绩效规则？`"
      consequence="删除后变更日志保留；算薪时该明细有产量将暂按 0 计并标红提示缺规则。"
      ok-text="确认删除"
      ok-variant="danger"
      :busy="busy"
      @close="deleteTarget = null"
      @ok="confirmDelete"
    >
      <div class="mt-2">
        <input
          v-model="deleteReason"
          type="text"
          class="inp w-full"
          placeholder="可选：填写删除原因"
        >
      </div>
    </ConfirmBox>
  </div>
</template>
