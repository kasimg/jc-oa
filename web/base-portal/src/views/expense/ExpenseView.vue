<script setup lang="ts">
// 基地支出页面（09 号工单）：
// - 左侧 BasePortalFilterRail 承载月份/10 项分类/有效态/关键词筛选
// - 主表复用 BasePortalGrid（:show-footer="true"，纯底色无胶囊），并列呈现财务原值/实付与第二条线微调汇总
// - 顶栏 #bp-topbar-page-actions 放置「发起支出审批」（仅 9 项可选）与「+ 第二条线微调」（全部 10 项可选）
import { computed, onMounted, ref, watch } from 'vue'
import BasePortalFilterRail from '../../components/BasePortalFilterRail.vue'
import BasePortalGrid from '../../components/BasePortalGrid.vue'
import { activeBaseId, portalContext } from '../../context'
import ExpenseActionModals from './ExpenseActionModals.vue'
import { loadPortalExpenses } from './expenseApi'
import {
  FIXED_EXPENSE_CATEGORIES,
  buildExpenseGridColumns,
  buildOperatingLedgerGridColumns,
  filterExpenseRows,
  formatMoney,
  formatSignedMoney,
  summarizeExpenseDualLine,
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
const onlyActive = ref(true)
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

const expenseColumns = buildExpenseGridColumns()
const summaryColumns = buildOperatingLedgerGridColumns()

const filteredExpenses = computed(() =>
  filterExpenseRows(expenses.value, {
    categoryName: selectedCategory.value,
    kw: keyword.value,
    onlyActive: onlyActive.value,
  }),
)

const dualLineSummary = computed(() =>
  summarizeExpenseDualLine(expenses.value, adjustments.value, payrollAggregatedTotal.value),
)

const activeFilterCount = computed(() => {
  let count = 0
  if (selectedCategory.value !== 'all') count += 1
  if (!onlyActive.value) count += 1
  if (keyword.value.trim()) count += 1
  return count
})

function clearFilters(): void {
  selectedCategory.value = 'all'
  onlyActive.value = true
  keyword.value = ''
}

async function refreshData(): Promise<void> {
  if (!activeBaseId.value) return
  loading.value = true
  errorText.value = ''
  try {
    const snap = await loadPortalExpenses({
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
    errorText.value = err instanceof Error ? err.message : '加载基地支出失败'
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
      title="支出筛选"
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
          <label class="mb-1 block text-[11.5px] font-medium text-ink-3">关键词</label>
          <input
            v-model="keyword"
            type="text"
            placeholder="单号 / 事由 / 状态"
            class="h-9 w-full rounded border border-line bg-bg px-2.5 text-[12.5px] text-ink focus:border-accent focus:outline-none"
          >
        </div>

        <label class="flex cursor-pointer items-center gap-2 text-[12px] text-ink-2">
          <input
            v-model="onlyActive"
            type="checkbox"
            class="h-3.5 w-3.5 rounded border-line"
          >
          <span>仅显示有效单据</span>
        </label>
      </div>
    </BasePortalFilterRail>

    <div class="flex min-h-0 flex-1 flex-col gap-3 overflow-y-auto p-4">
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-3">
        <div class="rounded-lg border border-line bg-bg px-4 py-3">
          <div class="text-[11.5px] text-ink-3">
            财务审批 / 计薪归集口径
          </div>
          <div class="mt-1 font-mono text-[20px] font-semibold text-ink tabular-nums">
            ¥{{ formatMoney(dualLineSummary.totals.financialTotal) }}
          </div>
          <div class="mt-0.5 text-[11px] text-ink-3">
            含自营工资自动归集 ¥{{ formatMoney(payrollAggregatedTotal) }}
          </div>
        </div>
        <div class="rounded-lg border border-line bg-bg px-4 py-3">
          <div class="text-[11.5px] text-ink-3">
            第二条线微调合计（Append-Only）
          </div>
          <div class="mt-1 font-mono text-[20px] font-semibold text-ink tabular-nums">
            {{ formatSignedMoney(dualLineSummary.totals.adjustmentTotal) }}
          </div>
          <div class="mt-0.5 text-[11px] text-ink-3">
            共 {{ dualLineSummary.totals.adjustmentCount }} 笔，不改写原审批/实付
          </div>
        </div>
        <div class="rounded-lg border border-accent/40 bg-accent-soft/40 px-4 py-3">
          <div class="text-[11.5px] text-accent">
            经营最终统计口径（原值 + 微调）
          </div>
          <div class="mt-1 font-mono text-[20px] font-semibold text-accent tabular-nums">
            ¥{{ formatMoney(dualLineSummary.totals.operatingFinalTotal) }}
          </div>
          <div class="mt-0.5 text-[11px] text-ink-3">
            实时汇总，双线严格隔离
          </div>
        </div>
      </div>

      <div class="rounded border border-line bg-panel px-3 py-2 text-[12px] text-ink-2">
        门户支出分类严格限定为固定 10 项，不提供自定义审批链或分类入口。「自营工资支出」仅由月度计薪单/发薪批自动归集，禁手动发起审批；其余 9 项（含「常规工资支出」）可发起审批；全部 10 项均支持第二条线微调。
      </div>

      <div
        v-if="errorText"
        class="rounded border border-bad/40 bg-bad/5 px-3 py-2 text-[12.5px] text-bad"
      >
        {{ errorText }}
      </div>

      <section class="flex flex-col gap-2">
        <div class="text-[13px] font-semibold text-ink">
          支出明细流水（财务原值冻结）
        </div>
        <BasePortalGrid
          :columns="expenseColumns"
          :rows="filteredExpenses"
          :row-key="(r) => r.id"
          :show-footer="true"
          :loading="loading"
          empty-text="当月暂无支出明细记录"
        />
      </section>

      <section class="flex flex-col gap-2">
        <div class="text-[13px] font-semibold text-ink">
          10 项分类双线并行汇总
        </div>
        <BasePortalGrid
          :columns="summaryColumns"
          :rows="dualLineSummary.rows"
          :row-key="(r) => r.categoryName"
          :show-footer="true"
          :loading="loading"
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
