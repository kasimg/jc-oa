<script setup lang="ts">
// 客户结算月份总览宽弹窗 (工单 02): 复用 SettleWideModal 居中宽弹窗 (z-50)、SettleModalCard 与 .sd-grid;
// 页头右侧提供「+ 录入客户结算」入口 (原地展开紧凑选月条, 默认最近未录月, 支持补录早于启动日历史月, 拦未来月);
// 月份表 7 列仅「客户结算」淡青蓝高亮 + 表尾对齐累计行 → 下置累计对账条 → 底部默认折叠周期设置卡;
// 点行/选月确认进入第二层单月录入 (z-[60]); 关窗连带收起子层, 保存成功回本层刷新。
import { computed, shallowRef, watch } from 'vue'
import { Plus } from 'lucide-vue-next'
import Banner from '@/components/Banner.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import SettleCustomerDetailDrawer from '@/components/SettleCustomerDetailDrawer.vue'
import SettleCustomerPeriodPanel from '@/components/SettleCustomerPeriodPanel.vue'
import SettleModalCard from '@/components/SettleModalCard.vue'
import SettleWideModal from '@/components/SettleWideModal.vue'
import { applyTone } from '@/biz/settle'
import {
  currentMonth,
  customerDiff,
  defaultEntryMonth,
  diffClass,
  entryMonthInputError,
  monthActionLabel,
  signedMoney,
} from '@/biz/settleCustomer'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { bootErrorText } from '@/data/helpers'
import {
  readSettleCustomerMonths,
  type SettleCustomerCycle,
  type SettleCustomerMonthRow,
  type SettleCustomerMonthsView,
} from '@/data/settleCustomer'
import type { Project } from '@/data/projects'
import { money } from '@/utils/format'
import { reqSeq } from '@/utils/reqSeq'

const props = defineProps<{ project: Project | null }>()
const open = defineModel<boolean>('open', { default: false })
const seq = reqSeq()

const view = shallowRef<SettleCustomerMonthsView | null>(null)
const loading = shallowRef(false)
const loadErr = shallowRef('')
const page = shallowRef(1)
const pageSize = shallowRef(20)
const detailOpen = shallowRef(false)
const detailMonth = shallowRef('')
const entryPickerOpen = shallowRef(false)
const entryMonth = shallowRef('')
const entryErr = shallowRef('')

const maxMonth = computed(() => currentMonth())
const months = computed(() => view.value?.months ?? [])
const projectName = computed(() => view.value?.projectName || props.project?.name || '')
const cycleType = computed(() => view.value?.customerCycle?.type ?? 'monthly')
const summary = computed(() => {
  const customerTotal = view.value?.customerTotal ?? 0
  const supplierPayable = view.value?.supplierPayable ?? 0
  return {
    customerTotal,
    supplierPayable,
    pending: view.value?.pendingTotal ?? 0,
    diff: view.value?.diff ?? customerDiff(customerTotal, supplierPayable),
  }
})
const { isDirty, capture } = useFormDirty(() => months.value, open)
/** 第二层明细叠层打开时拦截第一层壳 Esc / 遮罩关闭, 避免抢关子层 */
const ignoreChildEsc = (): void => {}

function enteredOf(r: SettleCustomerMonthRow): boolean {
  return r.entered === true || r.exists
}
function rowSupplierPayable(r: SettleCustomerMonthRow): number {
  return r.supplierPayable ?? 0
}
function rowPending(r: SettleCustomerMonthRow): number {
  return r.pendingTotal ?? 0
}
function rowDiff(r: SettleCustomerMonthRow): number | null {
  if (r.diff !== undefined) return r.diff
  return enteredOf(r) ? customerDiff(r.total, rowSupplierPayable(r)) : null
}
function periodTextOf(r: SettleCustomerMonthRow): string {
  if (r.startOn && r.endOn) return `${r.startOn} ~ ${r.endOn}`
  if (r.exists) return '待核实'
  return cycleType.value === 'manual' ? '手动指定' : '—'
}

const cols: OaCol<SettleCustomerMonthRow>[] = [
  { key: 'month', title: '归属月', strong: true, width: 'w-[110px]', text: (r) => r.month },
  { key: 'period', title: '期间', width: 'w-[240px]', text: periodTextOf },
  {
    key: 'total',
    title: '客户结算',
    num: true,
    width: 'w-[150px]',
    thClass: 'sub-col',
    tdClass: 'sub-cell',
    text: (r) => (enteredOf(r) ? money(r.total) : '未录'),
  },
  {
    key: 'supplierPayable',
    title: '供应商应付',
    num: true,
    width: 'w-[150px]',
    text: (r) => money(rowSupplierPayable(r)),
  },
  {
    key: 'diff',
    title: '双侧差额',
    num: true,
    width: 'w-[140px]',
    text: (r) => signedMoney(rowDiff(r)),
  },
  { key: 'applyState', title: '供应商申请', width: 'w-[140px]' },
  { key: 'actions', title: '操作', width: 'w-[100px]' },
]

async function loadMonths(): Promise<void> {
  const p = props.project
  if (!p) return
  const my = seq.next()
  loading.value = true
  loadErr.value = ''
  try {
    const v = await readSettleCustomerMonths(p.id)
    if (!seq.isLatest(my)) return
    view.value = v
    capture()
  } catch (e) {
    if (!seq.isLatest(my)) return
    view.value = null
    loadErr.value = bootErrorText(e)
    capture()
  } finally {
    if (seq.isLatest(my)) loading.value = false
  }
}

useResetOnOpen(open, () => {
  view.value = null
  loadErr.value = ''
  loading.value = false
  page.value = 1
  pageSize.value = 20
  detailOpen.value = false
  detailMonth.value = ''
  entryPickerOpen.value = false
  entryMonth.value = ''
  entryErr.value = ''
  void loadMonths()
})

watch(open, (v) => {
  if (!v) detailOpen.value = false
})

function openMonth(row: SettleCustomerMonthRow): void {
  detailMonth.value = row.month
  detailOpen.value = true
}

function toggleEntryPicker(): void {
  if (entryPickerOpen.value) {
    entryPickerOpen.value = false
    entryErr.value = ''
    return
  }
  entryMonth.value = defaultEntryMonth(months.value)
  entryErr.value = ''
  entryPickerOpen.value = true
}

function onEntryMonthInput(val: string): void {
  entryErr.value = /^\d{4}-\d{2}$/.test(val.trim()) ? entryMonthInputError(val) : ''
}

function confirmEntryMonth(): void {
  const err = entryMonthInputError(entryMonth.value)
  if (err) {
    entryErr.value = err
    return
  }
  entryErr.value = ''
  entryPickerOpen.value = false
  detailMonth.value = entryMonth.value.trim()
  detailOpen.value = true
}

function onCycleSaved(cycle: SettleCustomerCycle): void {
  if (view.value) view.value = { ...view.value, customerCycle: cycle }
  void loadMonths()
}
</script>

<template>
  <SettleWideModal
    v-model:open="open"
    title="客户结算"
    :dirty="isDirty"
    :before-close="detailOpen ? ignoreChildEsc : null"
    @close="open = false"
  >
    <template #crumb>
      <span>客户结算</span>
      <span>/</span>
      <b class="text-[12.5px] text-ink">{{ projectName || '项目' }}</b>
    </template>

    <!-- 页头 + 顶部录入入口 -->
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div class="flex flex-col gap-1">
        <div class="flex flex-wrap items-center gap-2">
          <span class="inline-flex h-6 w-6 shrink-0 items-center justify-center rounded-[7px] bg-accent-soft text-[12px] font-extrabold text-accent">客</span>
          <h2 class="text-[17px] font-bold tracking-[-0.01em] text-ink">
            客户结算
          </h2>
          <span
            v-if="months.length"
            class="rounded-full bg-accent-soft px-2.5 py-0.5 text-[11.5px] font-semibold text-accent"
          >{{ months.length }} 个月</span>
        </div>
        <div class="text-[12px] text-ink-3">
          {{ projectName }} · 选择归属月录入或修改
        </div>
      </div>

      <button
        type="button"
        class="btn primary"
        :disabled="loading"
        @click="toggleEntryPicker"
      >
        <Plus
          class="h-3.5 w-3.5"
          aria-hidden="true"
        /> 录入客户结算
      </button>
    </div>

    <!-- 紧凑选月条（原地展开，支持补录早于项目启动月的历史月，拦截晚于当月） -->
    <SettleModalCard
      v-if="entryPickerOpen"
      tone="accent"
      body-class="flex flex-wrap items-center gap-2.5 px-3.5 py-2.5 text-[12.5px]"
    >
      <span class="font-semibold text-accent">选择归属月</span>
      <OaDateField
        v-model="entryMonth"
        kind="month"
        class="h-8 w-[156px] text-[12.5px]"
        aria-label="录入归属月"
        :max="maxMonth"
        @update:model-value="onEntryMonthInput"
      />
      <span class="text-[11.5px] text-ink-3">支持补录项目启动前历史月（不晚于当月）</span>
      <div class="ml-auto flex items-center gap-2">
        <span
          v-if="entryErr"
          class="text-[12px] font-semibold text-down"
        >{{ entryErr }}</span>
        <button
          type="button"
          class="btn sm"
          @click="entryPickerOpen = false; entryErr = ''"
        >
          取消
        </button>
        <button
          type="button"
          class="btn primary sm"
          @click="confirmEntryMonth"
        >
          进入录入
        </button>
      </div>
    </SettleModalCard>

    <Banner
      v-if="loadErr"
      tone="down"
    >
      客户结算加载失败：{{ loadErr }}
      <template #actions>
        <button
          type="button"
          class="btn xs"
          @click="loadMonths"
        >
          重试
        </button>
      </template>
    </Banner>

    <!-- 1. 月份总览主表卡 -->
    <SettleModalCard
      tone="table"
      body-class="sd-grid"
    >
      <OaTable
        v-model:page="page"
        v-model:page-size="pageSize"
        :cap="false"
        :cols="cols"
        :rows="months"
        :row-key="(r: SettleCustomerMonthRow) => r.month"
        :empty-text="loading ? '加载中…' : '暂无结算月份'"
        :row-click="openMonth"
      >
        <template #cell-period="{ row }">
          <span v-if="row.startOn && row.endOn">{{ row.startOn }} ~ {{ row.endOn }}</span>
          <span
            v-else-if="row.exists"
            class="text-warn"
          >待核实</span>
          <span
            v-else
            class="text-ink-3"
          >{{ cycleType === 'manual' ? '手动指定' : '—' }}</span>
          <span
            v-if="(row.periodCount ?? 0) > 1"
            class="badge ml-1"
          >存量{{ row.periodCount }}笔</span>
          <span
            v-if="row.needsVerify && row.startOn && row.endOn"
            class="badge warn ml-1"
          >待核实</span>
        </template>
        <template #cell-total="{ row }">
          <span
            v-if="!enteredOf(row)"
            class="badge mute"
          >未录</span>
          <span
            v-else
            class="font-mono font-semibold tabular-nums text-ink"
          >{{ money(row.total) }}</span>
        </template>
        <template #cell-supplierPayable="{ row }">
          <span class="font-mono tabular-nums">{{ money(rowSupplierPayable(row)) }}</span>
          <span
            v-if="rowPending(row) > 0"
            class="block text-[11.5px] text-ink-3"
          >待结算 {{ money(rowPending(row)) }}</span>
        </template>
        <template #cell-diff="{ row }">
          <span
            class="font-mono font-semibold tabular-nums"
            :class="diffClass(rowDiff(row))"
          >{{ signedMoney(rowDiff(row)) }}</span>
        </template>
        <template #cell-applyState="{ row }">
          <span
            v-if="row.applyState === null"
            class="text-ink-3"
          >无申请</span>
          <span
            v-else-if="row.applyState === ''"
            class="text-ink-3"
          >—</span>
          <span
            v-else
            class="badge"
            :class="applyTone(row.applyState)"
          >{{ row.applyState }}</span>
        </template>
        <template #cell-actions="{ row }">
          <button
            type="button"
            class="btn xs"
            @click.stop="openMonth(row)"
          >
            {{ monthActionLabel(row) }}
          </button>
        </template>

        <template
          v-if="months.length"
          #foot
        >
          <tr class="text-[12.5px]">
            <td
              colspan="2"
              class="font-bold text-ink"
            >
              项目累计
              <span class="ml-2 text-[11.5px] font-normal text-ink-3">共 {{ months.length }} 个月</span>
            </td>
            <td class="sub-foot num">
              {{ money(summary.customerTotal) }}
            </td>
            <td class="num font-mono font-bold tabular-nums text-ink">
              <div>{{ money(summary.supplierPayable) }}</div>
              <div
                class="text-[11px] font-semibold"
                :class="summary.pending > 0 ? 'text-warn' : 'font-normal text-ink-3'"
              >
                待结算 {{ money(summary.pending) }}
              </div>
            </td>
            <td
              class="num font-mono font-bold tabular-nums"
              :class="diffClass(summary.diff)"
            >
              {{ signedMoney(summary.diff) }}
            </td>
            <td />
            <td />
          </tr>
        </template>
      </OaTable>
    </SettleModalCard>

    <!-- 2. 表下项目累计对账条 -->
    <SettleModalCard
      tone="accent"
      aria-label="项目累计结算"
      body-class="flex flex-wrap items-center gap-x-5 gap-y-1.5 px-3.5 py-2.5 text-[12.5px] text-ink-2"
    >
      <span class="font-bold text-accent">项目累计对账</span>
      <span>累计客户结算：<b class="font-mono font-bold tabular-nums text-ink">{{ money(summary.customerTotal) }}</b> 元</span>
      <span>供应商应付：<b class="font-mono font-bold tabular-nums text-ink">{{ money(summary.supplierPayable) }}</b> 元</span>
      <span v-if="summary.pending > 0">待结算（审批中）：<b class="font-mono font-bold tabular-nums text-warn">{{ money(summary.pending) }}</b> 元</span>
      <span class="font-semibold text-ink">
        双侧结算差额：<b
          class="font-mono font-bold tabular-nums"
          :class="diffClass(summary.diff)"
        >{{ signedMoney(summary.diff) }}</b> 元
      </span>
    </SettleModalCard>

    <!-- 3. 底部客户结算周期设置卡（默认折叠为单行摘要条） -->
    <SettleCustomerPeriodPanel
      v-if="view && props.project"
      :project="props.project.id"
      :cycle="view.customerCycle ?? null"
      @cycle-saved="onCycleSaved"
    />
  </SettleWideModal>

  <SettleCustomerDetailDrawer
    v-model:open="detailOpen"
    :project="project"
    :month="detailMonth"
    @saved="loadMonths"
  />
</template>
