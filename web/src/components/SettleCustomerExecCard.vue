<script setup lang="ts">
// 执行侧供应商应付对照卡 (工单 03):
// 有结算申请时以 SettleModalCard(tone="accent") 默认展开展示 9 列定宽执行对照表, 支持一键收起;
// 头部保留申请单号、批次状态、供应商家数、双侧汇总指标与「审批结算申请」快捷入口;
// 无结算申请时收为单行轻量提示。
import { shallowRef } from 'vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import SettleModalCard from '@/components/SettleModalCard.vue'
import type { ExecTableRow } from '@/components/useSettleCustomerTable'
import { applyTone } from '@/biz/settle'
import { diffClass, signedMoney } from '@/biz/settleCustomer'
import type { SettleCustomerApply } from '@/data/settleCustomer'
import { money } from '@/utils/format'

const expanded = defineModel<boolean>('expanded', { default: true })

defineProps<{
  apply: SettleCustomerApply | null
  cols: OaCol<ExecTableRow>[]
  rows: ExecTableRow[]
  execTotals: {
    count: number
    unmatchedCount: number
    hasRawAmount: boolean
    rawAmount: number
    bonus: number
    amount: number
  }
  supplierTotal: number
  pendingTotal: number
  totalDiff: number | null
  showApprovalBtn: boolean
}>()

const emit = defineEmits<{ approve: [] }>()

const page = shallowRef(1)
const pageSize = shallowRef(200)
</script>

<template>
  <SettleModalCard
    v-if="apply"
    v-model:expanded="expanded"
    tone="accent"
    collapsible
    expand-label="展开明细"
    collapse-label="收起明细"
    header-class="flex-wrap gap-y-1.5"
    body-class="sd-grid"
  >
    <template #header>
      <span class="font-bold text-accent">执行侧 · 供应商应付对照</span>
      <span class="text-ink-2">申请单号 <b class="font-mono text-ink">{{ apply.key || '—' }}</b></span>
      <span
        class="badge"
        :class="applyTone(apply.state)"
      >{{ apply.state || '—' }}</span>
      <span class="text-ink-2">供应商 {{ apply.supplierCount }} 家</span>
      <span class="text-ink-2">供应商合计：<b class="font-mono font-bold tabular-nums text-ink">{{ money(supplierTotal) }}</b> 元</span>
      <span
        v-if="pendingTotal > 0"
        class="text-ink-2"
      >待结算（审批中）：<b class="font-mono font-bold tabular-nums text-warn">{{ money(pendingTotal) }}</b> 元</span>
      <span class="text-ink-2">
        差额：<b
          class="font-mono font-bold tabular-nums"
          :class="diffClass(totalDiff)"
        >{{ signedMoney(totalDiff) }}</b><template v-if="totalDiff !== null"> 元</template>
      </span>
      <button
        v-if="showApprovalBtn"
        type="button"
        class="btn sm primary shrink-0 print:hidden"
        @click.stop="emit('approve')"
      >
        审批结算申请
      </button>
    </template>

    <OaTable
      v-model:page="page"
      v-model:page-size="pageSize"
      :cap="false"
      :pager="false"
      min-width="tbl-wide min-w-[1184px]"
      :cols="cols"
      :rows="rows"
      :row-key="(r: ExecTableRow) => r.key"
      :row-class="(r: ExecTableRow) => (r.unmatched ? 'oa-subrow bg-warn-soft/30 text-ink-2' : 'oa-subrow text-ink-2')"
      empty-text="本月暂无执行侧结算明细"
    >
      <template #cell-stageQueue="{ row }">
        <div class="flex flex-wrap items-center gap-1">
          <span class="font-medium text-ink-2">{{ row.stage }}</span>
          <span
            v-if="row.queue"
            class="rounded bg-panel-2 px-1.5 py-0.5 text-[10.5px] leading-none text-ink-2"
          >{{ row.queue }}</span>
        </div>
        <div
          v-if="row.unmatched"
          class="mt-0.5"
        >
          <span class="badge warn">未匹配计价行</span>
        </div>
        <div
          v-else
          v-oa-tip="`归属客户环节：${row.customerStageName}`"
          class="mt-0.5 truncate text-[11px] text-ink-3"
        >
          归属：{{ row.customerStageName }}
        </div>
      </template>

      <template #cell-typeSpec="{ row }">
        <div
          v-oa-tip="row.pricingRemark ? `${row.type} · ${row.unit} · ${row.pricingRemark}` : `${row.type} · ${row.unit}`"
          class="truncate font-semibold text-ink"
        >
          {{ row.type }}<template v-if="row.unit">
            · {{ row.unit }}
          </template>
        </div>
        <div
          v-oa-tip="row.supplierLabel"
          class="mt-0.5 truncate text-[11px] text-ink-3"
        >
          {{ row.supplierLabel }}
        </div>
      </template>

      <template #cell-qty="{ row }">
        <span class="font-mono tabular-nums">{{ row.qtyText }}</span>
      </template>

      <template #cell-price="{ row }">
        <span class="font-mono tabular-nums">{{ row.priceText }}</span>
      </template>

      <template #cell-execAmount="{ row }">
        <span class="font-mono tabular-nums">{{ row.rawAmount === null ? '—' : money(row.rawAmount) }}</span>
      </template>

      <template #cell-coef="{ row }">
        <span class="font-mono tabular-nums">{{ row.coefText }}</span>
      </template>

      <template #cell-bonus="{ row }">
        <span class="font-mono tabular-nums">{{ row.kind === 'detail' ? '—' : money(row.bonus) }}</span>
      </template>

      <template #cell-supplierAmount="{ row }">
        {{ money(row.amount) }}
      </template>

      <template #cell-diffNote="{ row }">
        <div
          v-oa-tip="row.tipText"
          class="truncate"
        >
          <span
            v-if="row.unmatched"
            class="text-[11.5px] text-warn"
          >未匹配 · 不分摊</span>
          <span
            v-else-if="row.firstInGroup && row.groupDiff !== null"
            class="font-mono font-semibold tabular-nums"
            :class="diffClass(row.groupDiff)"
          >{{ signedMoney(row.groupDiff) }}</span>
          <span
            v-else-if="!row.firstInGroup"
            class="text-[11.5px] text-ink-3"
          >同项合并计</span>
          <span
            v-else
            class="text-ink-3"
          >—</span>
        </div>
      </template>

      <template
        v-if="rows.length"
        #foot
      >
        <tr class="text-[12.5px]">
          <td
            colspan="4"
            class="px-[9px] py-2 font-bold text-ink"
          >
            执行合计
            <span class="ml-2 text-[11.5px] font-normal text-ink-3">{{ execTotals.count }} 项明细</span>
            <span
              v-if="execTotals.unmatchedCount > 0"
              class="ml-1.5 text-[11.5px] font-normal text-warn"
            >含 {{ execTotals.unmatchedCount }} 项未匹配</span>
          </td>
          <td class="num px-[9px] py-2 font-mono font-bold tabular-nums text-ink">
            {{ execTotals.hasRawAmount ? money(execTotals.rawAmount) : '—' }}
          </td>
          <td class="num px-[9px] py-2 text-ink-3">
            —
          </td>
          <td class="num px-[9px] py-2 font-mono font-bold tabular-nums text-ink">
            {{ money(execTotals.bonus) }}
          </td>
          <td class="sub-foot num px-[9px] py-2">
            {{ money(supplierTotal) }}
          </td>
          <td
            class="num px-[9px] py-2 font-mono font-bold tabular-nums"
            :class="diffClass(totalDiff)"
          >
            {{ signedMoney(totalDiff) }}
          </td>
        </tr>
      </template>
    </OaTable>
  </SettleModalCard>

  <SettleModalCard
    v-else
    tone="accent"
    body-class="flex flex-wrap items-center gap-x-4 gap-y-1 px-3.5 py-2 text-[12px] text-ink-2"
  >
    <span class="font-bold text-accent">执行侧 · 供应商应付对照</span>
    <span class="text-ink-3">当月还没有结算申请</span>
  </SettleModalCard>
</template>
