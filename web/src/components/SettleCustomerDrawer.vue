<script setup lang="ts">
// 客户结算首页抽屉 (ticket 06): 展示项目累计客户结算/供应商应付/双侧结算差额 + 项目周期设置
// (自然月/跨月/手动指定与连续月份预览, 以项目为界) + 月份列表 (归属月/期间/客户结算/供应商应付/
// 双侧差额/供应商申请/适用操作, 空月与已录零元可区分); 点行直接进入该归属月录入或修改 (z-[60]);
// 保存成功回本层刷新列表, 取消/关闭不刷新。
import { computed, shallowRef, watch } from 'vue'
import Banner from '@/components/Banner.vue'
import Drawer from '@/components/Drawer.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import SettleCustomerDetailDrawer from '@/components/SettleCustomerDetailDrawer.vue'
import SettleCustomerPeriodPanel from '@/components/SettleCustomerPeriodPanel.vue'
import { applyTone } from '@/biz/settle'
import { customerDiff, monthActionLabel } from '@/biz/settleCustomer'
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
function signed(n: number): string {
  return `${n > 0 ? '+' : ''}${money(n)}`
}
function periodTextOf(r: SettleCustomerMonthRow): string {
  if (r.startOn && r.endOn) return `${r.startOn} ~ ${r.endOn}`
  if (r.exists) return '待核实'
  return cycleType.value === 'manual' ? '手动指定' : '—'
}

const cols: OaCol<SettleCustomerMonthRow>[] = [
  { key: 'month', title: '归属月', strong: true, width: 'w-[100px]', text: (r) => r.month },
  { key: 'period', title: '期间', width: 'w-[220px]', text: periodTextOf },
  {
    key: 'total',
    title: '客户结算',
    num: true,
    width: 'w-[120px]',
    text: (r) => (enteredOf(r) ? money(r.total) : '未录'),
  },
  {
    key: 'supplierPayable',
    title: '供应商应付',
    num: true,
    width: 'w-[120px]',
    text: (r) => money(rowSupplierPayable(r)),
  },
  {
    key: 'diff',
    title: '双侧差额',
    num: true,
    width: 'w-[120px]',
    text: (r) => {
      const d = rowDiff(r)
      return d === null ? '—' : signed(d)
    },
  },
  { key: 'applyState', title: '供应商申请', width: 'w-[140px]' },
  { key: 'actions', title: '操作', width: 'w-[96px]' },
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
  void loadMonths()
})

watch(open, (v) => {
  if (!v) detailOpen.value = false
})

function openMonth(row: SettleCustomerMonthRow): void {
  detailMonth.value = row.month
  detailOpen.value = true
}

function onCycleSaved(cycle: SettleCustomerCycle): void {
  if (view.value) view.value = { ...view.value, customerCycle: cycle }
  void loadMonths()
}
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    title="客户结算"
    :dirty="isDirty"
    @close="open = false"
  >
    <template #subtitle>
      {{ projectName }} · 选择归属月录入或修改
    </template>

    <div class="mt-4 space-y-4">
      <div
        class="flex flex-wrap items-center gap-x-5 gap-y-1 rounded border border-line bg-panel-2 px-3 py-2 text-[13px] text-ink-2"
        aria-label="项目累计结算"
      >
        <span>累计客户结算：<b class="text-ink">{{ money(summary.customerTotal) }}</b> 元</span>
        <span>供应商应付：<b class="text-ink">{{ money(summary.supplierPayable) }}</b> 元</span>
        <span v-if="summary.pending > 0">待结算（审批中）：<b class="text-ink">{{ money(summary.pending) }}</b> 元</span>
        <span class="font-semibold text-ink">双侧结算差额：<b>{{ signed(summary.diff) }}</b> 元</span>
      </div>

      <SettleCustomerPeriodPanel
        v-if="view && props.project"
        :project="props.project.id"
        :cycle="view.customerCycle ?? null"
        @cycle-saved="onCycleSaved"
      />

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
            class="font-semibold text-ink"
          >{{ money(row.total) }}</span>
        </template>
        <template #cell-supplierPayable="{ row }">
          <span>{{ money(rowSupplierPayable(row)) }}</span>
          <span
            v-if="rowPending(row) > 0"
            class="block text-[11.5px] text-ink-3"
          >待结算 {{ money(rowPending(row)) }}</span>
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
      </OaTable>
    </div>
  </Drawer>

  <SettleCustomerDetailDrawer
    v-model:open="detailOpen"
    :project="project"
    :month="detailMonth"
    @saved="loadMonths"
  />
</template>
