<script setup lang="ts">
// 经营台账页面（09 号工单）：
// - 左侧 BasePortalFilterRail 承载归属月 / 固定 10 项分类 / 来源线 / 仅看有微调 / 关键词筛选
// - 主表复用 BasePortalGrid（:show-footer="true"，纯底色无胶囊）并列呈现财务原值/归集值、第二条线微调额与经营最终统计口径
// - 附带第二条线微调 append-only 追溯明细表，可逐笔核查带符号金额、必填原因与操作留痕
import { computed, onMounted, ref, watch } from 'vue'
import BasePortalFilterRail from '../../components/BasePortalFilterRail.vue'
import BasePortalGrid from '../../components/BasePortalGrid.vue'
import { activeBaseId, portalContext } from '../../context'
import ExpenseActionModals from './ExpenseActionModals.vue'
import { loadPortalOperatingLedger } from './expenseApi'
import {
  FIXED_EXPENSE_CATEGORIES,
  buildAdjustmentTraceGridColumns,
  buildOperatingLedgerGridColumns,
  filterLedgerSummaryRows,
  formatMoney,
  formatSignedMoney,
  summarizeExpenseDualLine,
  type ExpenseSourceLine,
  type PortalAdjustmentItem,
  type PortalExpenseItem,
} from './expenseModel'
import OaSelect from '@/components/OaSelect.vue'
import OaDateField from '@/components/OaDateField.vue'

function currentMonthIso(): string {
  const now = new Date()
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`
}

const selectedMonth = ref(currentMonthIso())
const selectedCategory = ref('all')
const selectedSourceLine = ref<'all' | ExpenseSourceLine>('all')
const onlyAdjusted = ref(false)
const keyword = ref('')

const loading = ref(false)
const errorText = ref('')
const expenses = ref<PortalExpenseItem[]>([])
const adjustments = ref<PortalAdjustmentItem[]>([])
const payrollAggregatedTotal = ref(0)

const approvalOpen = ref(false)
const adjustmentOpen = ref(false)

const currentBaseName = computed(() => {
  const list = portalContext.value?.bases ?? []
  return list.find((b) => b.id === activeBaseId.value)?.baseName ?? ''
})

const summaryColumns = buildOperatingLedgerGridColumns()
const traceColumns = buildAdjustmentTraceGridColumns()

const dualLineSummary = computed(() =>
  summarizeExpenseDualLine(expenses.value, adjustments.value, payrollAggregatedTotal.value),
)

const filteredSummaryRows = computed(() =>
  filterLedgerSummaryRows(dualLineSummary.value.rows, {
    categoryName: selectedCategory.value,
    kw: keyword.value,
    onlyAdjusted: onlyAdjusted.value,
    sourceLine: selectedSourceLine.value,
  }),
)

const filteredAdjustments = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return adjustments.value.filter((item) => {
    if (selectedCategory.value !== 'all' && item.categoryName !== selectedCategory.value) return false
    if (kw) {
      const hay = `${item.categoryName} ${item.reason} ${item.operatorName}`.toLowerCase()
      if (!hay.includes(kw)) return false
    }
    return true
  })
})

const activeFilterCount = computed(() => {
  let count = 0
  if (selectedCategory.value !== 'all') count += 1
  if (selectedSourceLine.value !== 'all') count += 1
  if (onlyAdjusted.value) count += 1
  if (keyword.value.trim()) count += 1
  return count
})

function clearFilters(): void {
  selectedCategory.value = 'all'
  selectedSourceLine.value = 'all'
  onlyAdjusted.value = false
  keyword.value = ''
}

async function refreshData(): Promise<void> {
  if (!activeBaseId.value) return
  loading.value = true
  errorText.value = ''
  try {
    const snap = await loadPortalOperatingLedger({
      baseId: activeBaseId.value,
      ym: selectedMonth.value,
    })
    expenses.value = snap.expenses
    adjustments.value = snap.adjustments
    payrollAggregatedTotal.value = snap.payrollAggregatedTotal
  } catch (err) {
    expenses.value = []
    adjustments.value = []
    payrollAggregatedTotal.value = 0
    errorText.value = err instanceof Error ? err.message : '加载经营台账失败'
  } finally {
    loading.value = false
  }
}

watch([activeBaseId, selectedMonth], () => {
  void refreshData()
})

onMounted(() => {
  void refreshData()
})
</script>

<template>
  <div class="flex h-full min-h-0 flex-1 overflow-hidden">
    <Teleport to="#bp-topbar-page-actions">
      <div class="flex items-center gap-2">
        <button
          type="button"
          class="h-8 rounded border border-line bg-bg px-3 text-[12.5px] font-medium text-ink hover:bg-panel-2"
          @click="adjustmentOpen = true"
        >
          + 第二条线微调
        </button>
        <button
          type="button"
          class="h-8 rounded bg-accent px-3 text-[12.5px] font-medium text-white hover:opacity-90"
          @click="approvalOpen = true"
        >
          发起支出审批
        </button>
      </div>
    </Teleport>

    <BasePortalFilterRail
      title="台账筛选"
      :active-count="activeFilterCount"
      @clear="clearFilters"
    >
      <div class="space-y-4 p-3">
        <div>
          <label class="mb-1 block text-[11.5px] font-medium text-ink-3">归属月</label>
          <OaDateField
            v-model="selectedMonth"
            kind="month"
            class="h-9 w-full"
          />
        </div>

        <div>
          <label class="mb-1 block text-[11.5px] font-medium text-ink-3">固定分类（10项）</label>
          <OaSelect
            :model-value="selectedCategory"
            size="md"
            :options="[{ v: 'all', t: '全部 10 项分类' }, ...(FIXED_EXPENSE_CATEGORIES).map(cat => ({ v: cat, t: cat }))]"
            placeholder="全部 10 项分类"
            @update:model-value="(v) => { selectedCategory = v as never }"
          />
        </div>

        <div>
          <label class="mb-1 block text-[11.5px] font-medium text-ink-3">归集来源线</label>
          <OaSelect
            :model-value="selectedSourceLine"
            size="md"
            :options="[{ v: 'all', t: '全部来源' }, { v: 'PAYROLL_AUTO', t: '计薪单自动归集' }, { v: 'APPROVAL_OR_FILING', t: '审批/备案线' }]"
            placeholder="全部来源"
            @update:model-value="(v) => { selectedSourceLine = v as never }"
          />
        </div>

        <div>
          <label class="mb-1 block text-[11.5px] font-medium text-ink-3">关键词</label>
          <input
            v-model="keyword"
            type="text"
            placeholder="分类 / 微调原因 / 操作人"
            class="h-9 w-full rounded border border-line bg-bg px-2.5 text-[12.5px] text-ink focus:border-accent focus:outline-none"
          >
        </div>

        <label class="flex cursor-pointer items-center gap-2 text-[12px] text-ink-2">
          <input
            v-model="onlyAdjusted"
            type="checkbox"
            class="h-3.5 w-3.5 rounded border-line"
          >
          <span>仅看含微调分类</span>
        </label>
      </div>
    </BasePortalFilterRail>

    <div class="flex min-h-0 flex-1 flex-col gap-3 overflow-y-auto p-4">
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-3">
        <div class="rounded-lg border border-line bg-bg px-4 py-3">
          <div class="text-[11.5px] text-ink-3">
            财务线（原值 / 计薪归集）
          </div>
          <div class="mt-1 font-mono text-[20px] font-semibold text-ink tabular-nums">
            ¥{{ formatMoney(dualLineSummary.totals.financialTotal) }}
          </div>
          <div class="mt-0.5 text-[11px] text-ink-3">
            累计实付 ¥{{ formatMoney(dualLineSummary.totals.actualPaidTotal) }}
          </div>
        </div>
        <div class="rounded-lg border border-line bg-bg px-4 py-3">
          <div class="text-[11.5px] text-ink-3">
            第二条线微调层合计
          </div>
          <div class="mt-1 font-mono text-[20px] font-semibold text-ink tabular-nums">
            {{ formatSignedMoney(dualLineSummary.totals.adjustmentTotal) }}
          </div>
          <div class="mt-0.5 text-[11px] text-ink-3">
            append-only 共 {{ dualLineSummary.totals.adjustmentCount }} 笔
          </div>
        </div>
        <div class="rounded-lg border border-accent/40 bg-accent-soft/40 px-4 py-3">
          <div class="text-[11.5px] text-accent">
            经营最终统计口径
          </div>
          <div class="mt-1 font-mono text-[20px] font-semibold text-accent tabular-nums">
            ¥{{ formatMoney(dualLineSummary.totals.operatingFinalTotal) }}
          </div>
          <div class="mt-0.5 text-[11px] text-ink-3">
            严格等于 原值/归集值 + 微调层合计
          </div>
        </div>
      </div>

      <div
        v-if="errorText"
        class="rounded border border-bad/40 bg-bad/5 px-3 py-2 text-[12.5px] text-bad"
      >
        {{ errorText }}
      </div>

      <section class="flex flex-col gap-2">
        <div class="text-[13px] font-semibold text-ink">
          经营台账双线汇总（固定 10 项分类）
        </div>
        <BasePortalGrid
          :columns="summaryColumns"
          :rows="filteredSummaryRows"
          :row-key="(r) => r.categoryName"
          :show-footer="true"
          :loading="loading"
          empty-text="当前筛选条件下无匹配分类"
        />
      </section>

      <section class="flex flex-col gap-2">
        <div class="text-[13px] font-semibold text-ink">
          第二条线微调追溯记录（只追加、不改写原单）
        </div>
        <BasePortalGrid
          :columns="traceColumns"
          :rows="filteredAdjustments"
          :row-key="(r) => r.id"
          :show-footer="true"
          :loading="loading"
          empty-text="当月暂无第二条线微调记录"
        />
      </section>
    </div>

    <ExpenseActionModals
      v-model:approval-open="approvalOpen"
      v-model:adjustment-open="adjustmentOpen"
      :base-id="activeBaseId"
      :base-name="currentBaseName"
      :default-month="selectedMonth"
      @submitted="refreshData"
    />
  </div>
</template>
