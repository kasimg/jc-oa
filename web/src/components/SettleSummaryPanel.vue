<script setup lang="ts">
// 结算聚合面板 (2026-12-18 刀): 结算申请详情抽屉 (非门户) 内「结算明细」上方。
// 按项目 → 客户环节 → 执行环节聚合: 组头行 + 执行环节行 + 展开明细 (商务多客户金额/差额/客户明细;
// PM 无客户列, 只显供应商金额与明细)。数据分支由调用方按是否商务负责人/admin 传入 biz。
import { computed, shallowRef, watch } from 'vue'
import Banner from '@/components/Banner.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { bootErrorText } from '@/data/helpers'
import {
  readSettleSummary,
  type SettleSummary,
  type SettleSummaryCustomerLine,
  type SettleSummarySupplierLine,
} from '@/data/settleSummary'
import {
  hasCustomerSide,
  summaryColumns,
  summaryRowsOf,
  type SettleSummaryCol,
  type SettleSummaryRow,
} from '@/biz/settleSummary'
import { centsAdd, centsSum } from '@/biz/money'
import { money } from '@/utils/format'
import { decText } from '@/biz/decimal'
import { reqSeq } from '@/utils/reqSeq'

const props = defineProps<{
  project: string
  month: string
  biz: boolean
}>()

const seq = reqSeq()
const data = shallowRef<SettleSummary | null>(null)
const loading = shallowRef(false)
const err = shallowRef('')
const expanded = shallowRef<(string | number)[]>([])
const page = shallowRef(1)
const pageSize = shallowRef(20)
const subPage = shallowRef(1)
const subPageSize = shallowRef(50)

async function load(): Promise<void> {
  if (!props.project || !props.month) {
    data.value = null
    return
  }
  const my = seq.next()
  loading.value = true
  err.value = ''
  try {
    const res = await readSettleSummary(props.project, props.month, props.biz)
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
  () => [props.project, props.month, props.biz] as const,
  () => {
    expanded.value = []
    page.value = 1
    void load()
  },
  { immediate: true },
)

const rows = computed<SettleSummaryRow[]>(() => (data.value ? summaryRowsOf(data.value, props.biz) : []))
const pendingTotal = computed(() => Number(data.value?.pendingTotal) || 0)
const supplierAllTotal = computed(() => centsAdd(data.value?.supplierTotal ?? 0, pendingTotal.value))

function lineSum(lines: ReadonlyArray<{ amount: number }>): number {
  return centsSum(lines.map((l) => l.amount))
}

function colOf(c: SettleSummaryCol): OaCol<SettleSummaryRow> {
  if (c.key === 'op') {
    return {
      key: c.key,
      title: c.title,
      type: 'actions',
      width: 'w-[90px]',
      acts: (r): OaRowAct[] => r.kind === 'stage'
        ? [{ k: 'expand', t: expanded.value.includes(r.key) ? '收起' : '展开', icon: 'chev' }]
        : [],
    }
  }
  if (c.key === 'name') {
    return { key: c.key, title: c.title, text: (r) => (r.kind === 'group' ? r.name : r.stage) }
  }
  if (c.key === 'customer') {
    return {
      key: c.key,
      title: c.title,
      num: true,
      text: (r) => (r.customerAmount === null ? '未录入' : money(r.customerAmount)),
    }
  }
  if (c.key === 'supplier') {
    return { key: c.key, title: c.title, num: true, text: (r) => money(r.supplierAmount) }
  }
  if (c.key === 'pending') {
    return { key: c.key, title: c.title, num: true, text: (r) => money(r.pendingAmount) }
  }
  if (c.key === 'supplierAll') {
    return { key: c.key, title: c.title, num: true, strong: true, text: (r) => money(r.supplierAllAmount) }
  }
  return {
    key: c.key,
    title: c.title,
    num: true,
    text: (r) => (r.diff === null ? '—' : `${r.diff > 0 ? '+' : ''}${money(r.diff)}`),
  }
}

const cols = computed<OaCol<SettleSummaryRow>[]>(() => summaryColumns(props.biz).map(colOf))

const customerCols: OaCol<SettleSummaryCustomerLine>[] = [
  { key: 'type', title: '数据类型', strong: true, text: (l) => l.type },
  { key: 'unit', title: '单位', width: 'w-[70px]', text: (l) => l.unit },
  { key: 'qty', title: '数量', num: true, width: 'w-[90px]', text: (l) => decText(l.qty) },
  { key: 'ar', title: 'AR', num: true, width: 'w-[100px]', text: (l) => (l.ar === '' ? '价未定' : decText(l.ar)) },
  { key: 'amount', title: '金额', num: true, width: 'w-[110px]', strong: true, text: (l) => money(l.amount) },
  { key: 'remark', title: '备注', tdClass: 'max-w-[180px] truncate', text: (l) => l.remark || '—' },
]

const supplierCols: OaCol<SettleSummarySupplierLine>[] = [
  { key: 'supplierName', title: '供应商', strong: true, text: (l) => l.supplierName || l.sup },
  { key: 'applyCode', title: '申请单号', width: 'w-[120px]', text: (l) => l.applyCode },
  { key: 'type', title: '数据类型', text: (l) => l.type },
  { key: 'unit', title: '单位', width: 'w-[70px]', text: (l) => l.unit },
  { key: 'qty', title: '数量', num: true, width: 'w-[90px]', text: (l) => decText(l.qty) },
  { key: 'price', title: '定价', num: true, width: 'w-[100px]', text: (l) => decText(l.price) },
  { key: 'amount', title: '小计', num: true, width: 'w-[110px]', strong: true, text: (l) => money(l.amount) },
]

function onAct(row: SettleSummaryRow, key: string): void {
  if (key !== 'expand') return
  expanded.value = expanded.value.includes(row.key)
    ? expanded.value.filter((k) => k !== row.key)
    : [...expanded.value, row.key]
}
</script>

<template>
  <div>
    <div class="mb-2 flex items-center gap-2">
      <span class="text-[13.5px] font-bold text-ink">结算聚合</span>
      <span
        v-if="loading"
        class="text-[12px] text-ink-3"
      >加载中…</span>
      <span
        v-if="data"
        class="ml-auto text-[12px] text-ink-2"
      >
        已结算（应付） {{ money(data.supplierTotal) }} · 待结算（审批中） {{ money(pendingTotal) }}
        · 含待结算合计 {{ money(supplierAllTotal) }}
        · 其他应付 {{ money(data.otherPayable ?? 0) }} · 项目应付 {{ money(data.payable ?? 0) }}
        <template v-if="biz && hasCustomerSide(data)">
          · 项目应收 {{ data.customerEntered ? money(data.customerTotal ?? 0) : '未结算' }}
          · 双侧差额（应收−已结算） {{ data.diff === null ? '—' : money(data.diff) }}
          · 项目结余 {{ data.balance === null || data.balance === undefined ? '—' : money(data.balance) }}
        </template>
      </span>
    </div>

    <Banner
      v-if="err"
      tone="down"
    >
      读取结算聚合失败：{{ err }}
      <template #actions>
        <button
          type="button"
          class="btn xs"
          @click="load"
        >
          重试
        </button>
      </template>
    </Banner>

    <OaTable
      v-else
      v-model:page="page"
      v-model:page-size="pageSize"
      v-model:expanded-keys="expanded"
      :cap="false"
      :cols="cols"
      :rows="rows"
      :row-key="(r: SettleSummaryRow) => r.key"
      :row-class="(r: SettleSummaryRow) => (r.kind === 'group' ? 'bg-panel-2' : (r.kind === 'source' ? 'bg-page/60' : ''))"
      :empty-text="loading ? '加载中…' : '本月暂无结算数据'"
      @act="onAct"
    >
      <template #cell-name="{ row }">
        <template v-if="row.kind === 'group'">
          <span class="font-semibold text-ink">{{ row.name }}</span>
          <span
            v-if="row.groupId === ''"
            class="badge warn ml-2"
          >未归类</span>
        </template>
        <template v-else-if="row.kind === 'source'">
          <span class="pl-3 font-medium text-ink-2">{{ row.sourceLabel || row.name }}</span>
          <span class="ml-2 text-[11px] text-ink-3">来源小计</span>
        </template>
        <template v-else>
          <span class="pl-6">{{ row.stage || '—' }}</span>
          <span
            v-if="row.sourceLabel"
            class="ml-2 text-[11px] text-ink-3"
          >{{ row.sourceLabel }}</span>
        </template>
      </template>
      <template #expand="{ row }">
        <div class="space-y-3 py-1">
          <div v-if="biz">
            <div class="mb-1.5 text-[12.5px] font-semibold text-ink-2">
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
                    colspan="4"
                    class="border-t-2 border-t-line-2 px-2.5 py-2 text-ink"
                  >
                    客户侧合计
                  </td>
                  <td class="num border-t-2 border-t-line-2 px-2.5 py-2 font-mono tabular-nums text-ink">
                    {{ money(lineSum(row.customerLines)) }}
                  </td>
                  <td class="border-t-2 border-t-line-2 px-2.5 py-2" />
                </tr>
              </template>
            </OaTable>
          </div>
          <div>
            <div class="mb-1.5 text-[12.5px] font-semibold text-ink-2">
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
                    colspan="6"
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
            v-if="biz && hasCustomerSide(data)"
            class="num border-t-2 border-t-line-2 px-2.5 py-2.5 font-mono tabular-nums text-ink"
          >
            {{ data.customerEntered ? money(data.customerTotal ?? 0) : '未录入' }}
          </td>
          <td class="num border-t-2 border-t-line-2 px-2.5 py-2.5 font-mono tabular-nums text-ink">
            {{ money(data.supplierTotal) }}
          </td>
          <td class="num border-t-2 border-t-line-2 px-2.5 py-2.5 font-mono tabular-nums text-ink">
            {{ money(pendingTotal) }}
          </td>
          <td class="num border-t-2 border-t-line-2 px-2.5 py-2.5 font-mono font-extrabold tabular-nums text-ink">
            {{ money(supplierAllTotal) }}
          </td>
          <td
            v-if="biz && hasCustomerSide(data)"
            class="num border-t-2 border-t-line-2 px-2.5 py-2.5 font-mono tabular-nums text-ink"
          >
            {{ data.diff === null ? '—' : `${data.diff > 0 ? '+' : ''}${money(data.diff)}` }}
          </td>
          <td class="border-t-2 border-t-line-2 px-2.5 py-2.5" />
        </tr>
      </template>
    </OaTable>
  </div>
</template>
