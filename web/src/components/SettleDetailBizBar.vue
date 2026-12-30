<script setup lang="ts">
// 结算申请详情·客户侧与全月经营对照条 (2026-12-30 详情重构):
// 置主明细表正下方、与列表等宽对齐; 默认单行 KPI 摘要条 (多周期胶囊切换), 点击原位展开 OaTable 对照表 (带列间竖线)。
import { computed, shallowRef, watch } from 'vue'
import Banner from '@/components/Banner.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import SettleModalCard from '@/components/SettleModalCard.vue'
import { bootErrorText } from '@/data/helpers'
import {
  readSettleSummary,
  type SettleSummary,
  type SettleSummaryCustomerLine,
  type SettleSummarySupplierLine,
} from '@/data/settleSummary'
import { hasCustomerSide, summaryColumns, summaryRowsOf, type SettleSummaryCol, type SettleSummaryRow } from '@/biz/settleSummary'
import { diffClass, signedMoney } from '@/biz/settleCustomer'
import { centsAdd, centsSum } from '@/biz/money'
import { money } from '@/utils/format'
import { decText } from '@/biz/decimal'
import { reqSeq } from '@/utils/reqSeq'

const props = withDefaults(defineProps<{
  project: string
  months: string[]
  refreshKey?: string
}>(), { refreshKey: '' })

const activeMonth = shallowRef('')
const expanded = shallowRef(false)
const openRows = shallowRef<(string | number)[]>([])
const page = shallowRef(1)
const pageSize = shallowRef(50)
const subPage = shallowRef(1)
const subPageSize = shallowRef(50)
const loading = shallowRef(false)
const err = shallowRef('')
const data = shallowRef<SettleSummary | null>(null)
const seq = reqSeq()

watch(
  () => props.months,
  (list) => {
    if (!list.length) activeMonth.value = ''
    else if (!list.includes(activeMonth.value)) activeMonth.value = list[0]!
  },
  { immediate: true },
)

async function load(): Promise<void> {
  if (!props.project || !activeMonth.value) {
    data.value = null
    return
  }
  const my = seq.next()
  loading.value = true
  err.value = ''
  try {
    const res = await readSettleSummary(props.project, activeMonth.value, true)
    if (!seq.isLatest(my)) return
    data.value = res
  } catch (e) {
    if (!seq.isLatest(my)) return
    data.value = null
    err.value = bootErrorText(e)
  } finally {
    if (seq.isLatest(my)) loading.value = false
  }
}

watch(
  () => [props.project, activeMonth.value, props.refreshKey] as const,
  () => {
    openRows.value = []
    page.value = 1
    void load()
  },
  { immediate: true },
)

const rows = computed<SettleSummaryRow[]>(() => (data.value ? summaryRowsOf(data.value, true) : []))
const bizData = computed(() => (data.value && hasCustomerSide(data.value) ? data.value : null))
const showCust = computed(() => !!bizData.value)
const pendingTotal = computed(() => Number(data.value?.pendingTotal) || 0)
const supplierAllTotal = computed(() => centsAdd(data.value?.supplierTotal ?? 0, pendingTotal.value))
const hasBalanceDiff = computed(() => !!bizData.value && bizData.value.balance !== null && bizData.value.balance !== undefined && bizData.value.balance !== bizData.value.diff)

function lineSum(lines: ReadonlyArray<{ amount: number }>): number {
  return centsSum(lines.map((l) => l.amount))
}

function colOf(c: SettleSummaryCol): OaCol<SettleSummaryRow> {
  if (c.key === 'name') {
    return { key: c.key, title: c.title, text: (r) => (r.kind === 'group' ? r.name : r.stage) }
  }
  if (c.key === 'customer') {
    return {
      key: c.key,
      title: c.title,
      num: true,
      width: 'w-[140px]',
      text: (r) => (r.customerAmount === null ? '未录入' : money(r.customerAmount)),
    }
  }
  if (c.key === 'supplier') {
    return { key: c.key, title: c.title, num: true, width: 'w-[132px]', text: (r) => money(r.supplierAmount) }
  }
  if (c.key === 'pending') {
    return { key: c.key, title: c.title, num: true, width: 'w-[136px]', text: (r) => money(r.pendingAmount) }
  }
  if (c.key === 'supplierAll') {
    return { key: c.key, title: c.title, num: true, width: 'w-[132px]', strong: true, text: (r) => money(r.supplierAllAmount) }
  }
  if (c.key === 'diff') {
    return { key: c.key, title: c.title, num: true, width: 'w-[168px]', text: (r) => signedMoney(r.diff) }
  }
  return {
    key: c.key,
    title: c.title,
    type: 'actions',
    width: 'w-[86px]',
    acts: (r): OaRowAct[] => r.kind === 'stage'
      ? [{ k: 'expand', t: openRows.value.includes(r.key) ? '收起' : '展开', icon: 'chev' }]
      : [],
  }
}

const cols = computed<OaCol<SettleSummaryRow>[]>(() => summaryColumns(showCust.value).map(colOf))

const customerCols: OaCol<SettleSummaryCustomerLine>[] = [
  { key: 'type', title: '数据类型', strong: true, text: (l) => l.type },
  { key: 'qty', title: '数量', num: true, width: 'w-[100px]', text: (l) => `${decText(l.qty)}${l.unit}` },
  { key: 'ar', title: 'AR', num: true, width: 'w-[90px]', text: (l) => (l.ar === '' ? '价未定' : decText(l.ar)) },
  { key: 'amount', title: '金额', num: true, width: 'w-[110px]', strong: true, text: (l) => money(l.amount) },
]

const supplierCols: OaCol<SettleSummarySupplierLine>[] = [
  { key: 'supplierName', title: '供应商', strong: true, text: (l) => l.supplierName || l.sup },
  { key: 'applyCode', title: '单号', width: 'w-[120px]', text: (l) => l.applyCode },
  { key: 'type', title: '数据类型', text: (l) => l.type },
  { key: 'qty', title: '数量', num: true, width: 'w-[100px]', text: (l) => `${decText(l.qty)}${l.unit}` },
  { key: 'amount', title: '小计', num: true, width: 'w-[110px]', strong: true, text: (l) => money(l.amount) },
]

function onAct(row: SettleSummaryRow, key: string): void {
  if (key !== 'expand') return
  openRows.value = openRows.value.includes(row.key)
    ? openRows.value.filter((k) => k !== row.key)
    : [...openRows.value, row.key]
}
</script>

<template>
  <SettleModalCard
    v-if="months.length"
    v-model:expanded="expanded"
    tone="accent"
    collapsible
    expand-label="展开明细"
    collapse-label="收起"
    header-class="overflow-x-auto whitespace-nowrap"
    :force-body="!!err"
    :body-class="err ? 'p-3' : 'sd-grid p-3'"
  >
    <template #header>
      <span class="inline-flex shrink-0 items-center gap-1.5 font-bold text-accent">
        <span>结算聚合</span>
        <span
          class="inline-flex items-center gap-1"
          @click.stop
        >
          <button
            v-for="m in months"
            :key="m"
            type="button"
            class="rounded-full border px-2 py-0.5 text-[11px] font-semibold transition-colors"
            :class="m === activeMonth ? 'border-accent bg-accent-soft text-accent' : 'border-accent/25 bg-bg text-ink-2 hover:border-accent'"
            @click="activeMonth = m"
          >
            {{ m }}
          </button>
        </span>
      </span>

      <span
        v-if="loading"
        class="shrink-0 text-ink-3"
      >加载中…</span>
      <template v-else-if="data">
        <span
          v-if="bizData"
          class="shrink-0 text-ink-2"
        >应收 <b class="font-mono font-bold tabular-nums text-ink">{{ bizData.customerEntered ? money(bizData.customerTotal ?? 0) : '未结算' }}</b></span>
        <span
          v-oa-tip="'仅计已结算申请（供应商应付）'"
          class="shrink-0 text-ink-2"
        >已结算 <b class="font-mono font-bold tabular-nums text-ink">{{ money(data.supplierTotal) }}</b></span>
        <span
          v-oa-tip="'审批中及待供应商确认申请'"
          class="shrink-0 text-ink-2"
        >待结算 <b
          class="font-mono font-bold tabular-nums"
          :class="pendingTotal > 0 ? 'text-warn' : 'text-ink'"
        >{{ money(pendingTotal) }}</b></span>
        <span
          v-if="data.otherPayable"
          class="shrink-0 text-ink-2"
        >其他应付 <b class="font-mono font-bold tabular-nums text-ink">{{ money(data.otherPayable) }}</b></span>
        <span
          v-if="bizData"
          v-oa-tip="'应收 − 已结算应付'"
          class="shrink-0 text-ink-2"
        >差额 <b
          class="font-mono font-bold tabular-nums"
          :class="diffClass(bizData.diff)"
        >{{ signedMoney(bizData.diff) }}</b></span>
        <span
          v-if="hasBalanceDiff"
          v-oa-tip="'应收 − 项目应付（含其他应付）'"
          class="shrink-0 text-ink-2"
        >结余 <b
          class="font-mono font-bold tabular-nums"
          :class="diffClass(bizData?.balance)"
        >{{ signedMoney(bizData?.balance) }}</b></span>
      </template>
    </template>

    <Banner
      v-if="err"
      tone="down"
    >
      读取结算聚合失败：{{ err }}
      <template #actions>
        <button
          type="button"
          class="btn"
          @click.stop="load"
        >
          重试
        </button>
      </template>
    </Banner>

    <OaTable
      v-else
      v-model:page="page"
      v-model:page-size="pageSize"
      v-model:expanded-keys="openRows"
      :cap="false"
      :pager="false"
      :cols="cols"
      :rows="rows"
      :row-key="(r: SettleSummaryRow) => r.key"
      :row-class="(r: SettleSummaryRow) => (r.kind === 'group' ? 'bg-panel-2/70 font-semibold' : '')"
      :empty-text="loading ? '加载中…' : '本月暂无结算聚合数据'"
      @act="onAct"
    >
      <template #cell-name="{ row }">
        <template v-if="row.kind === 'group'">
          <span class="font-semibold text-ink">{{ row.name }}</span>
          <span
            v-if="row.groupId === ''"
            class="badge warn ml-1.5"
          >未归类</span>
        </template>
        <template v-else>
          <span class="pl-4 text-ink-2">{{ row.stage || '—' }}</span>
        </template>
      </template>
      <template #cell-pending="{ row }">
        <span
          class="font-mono tabular-nums"
          :class="row.pendingAmount > 0 ? 'font-semibold text-warn' : 'text-ink-3'"
        >{{ money(row.pendingAmount) }}</span>
      </template>
      <template #cell-diff="{ row }">
        <span
          class="font-mono font-bold tabular-nums"
          :class="diffClass(row.diff)"
        >{{ signedMoney(row.diff) }}</span>
      </template>
      <template #expand="{ row }">
        <div class="grid gap-2.5 py-1 lg:grid-cols-2">
          <div v-if="showCust">
            <div class="mb-1 text-[11.5px] font-semibold text-ink-2">
              客户明细
            </div>
            <OaTable
              v-model:page="subPage"
              v-model:page-size="subPageSize"
              :cap="false"
              :pager="false"
              :cols="customerCols"
              :rows="row.customerLines"
              :empty-text="row.customerEntered ? '无客户明细' : '本月客户结算未录入'"
            >
              <template
                v-if="row.customerLines.length"
                #foot
              >
                <tr class="bg-panel-2/60 text-[12px] font-bold">
                  <td
                    colspan="3"
                    class="border-t-2 border-t-line-2 px-2.5 py-2 text-ink"
                  >
                    客户侧合计
                  </td>
                  <td class="num border-t-2 border-t-line-2 px-2.5 py-2 font-mono tabular-nums text-ink">
                    {{ money(lineSum(row.customerLines)) }}
                  </td>
                </tr>
              </template>
            </OaTable>
          </div>
          <div>
            <div class="mb-1 text-[11.5px] font-semibold text-ink-2">
              已结算供应商明细
            </div>
            <OaTable
              v-model:page="subPage"
              v-model:page-size="subPageSize"
              :cap="false"
              :pager="false"
              :cols="supplierCols"
              :rows="row.supplierLines"
              :empty-text="row.pendingAmount > 0 ? '当前仅有审批中待结算金额，暂无已结算明细' : '无供应商明细'"
            >
              <template
                v-if="row.supplierLines.length"
                #foot
              >
                <tr class="bg-panel-2/60 text-[12px] font-bold">
                  <td
                    colspan="4"
                    class="border-t-2 border-t-line-2 px-2.5 py-2 text-ink"
                  >
                    执行侧合计
                  </td>
                  <td class="num border-t-2 border-t-line-2 px-2.5 py-2 font-mono tabular-nums text-ink">
                    {{ money(lineSum(row.supplierLines)) }}
                  </td>
                </tr>
              </template>
            </OaTable>
          </div>
        </div>
      </template>
      <template
        v-if="data && rows.length"
        #foot
      >
        <tr class="bg-panel-2/60 text-[12.5px] font-bold">
          <td class="border-t-2 border-t-line-2 px-2.5 py-2.5 text-ink">
            全月合计
          </td>
          <td
            v-if="showCust && bizData"
            class="num border-t-2 border-t-line-2 px-2.5 py-2.5 font-mono tabular-nums text-ink"
          >
            {{ bizData.customerEntered ? money(bizData.customerTotal ?? 0) : '未录入' }}
          </td>
          <td class="num border-t-2 border-t-line-2 px-2.5 py-2.5 font-mono tabular-nums text-ink">
            {{ money(data.supplierTotal) }}
          </td>
          <td
            class="num border-t-2 border-t-line-2 px-2.5 py-2.5 font-mono tabular-nums"
            :class="pendingTotal > 0 ? 'text-warn' : 'text-ink-3'"
          >
            {{ money(pendingTotal) }}
          </td>
          <td class="num border-t-2 border-t-line-2 px-2.5 py-2.5 font-mono font-extrabold tabular-nums text-ink">
            {{ money(supplierAllTotal) }}
          </td>
          <td
            v-if="showCust && bizData"
            class="num border-t-2 border-t-line-2 px-2.5 py-2.5 font-mono tabular-nums"
            :class="diffClass(bizData.diff)"
          >
            {{ signedMoney(bizData.diff) }}
          </td>
          <td class="border-t-2 border-t-line-2 px-2.5 py-2.5" />
        </tr>
      </template>
    </OaTable>
  </SettleModalCard>
</template>
