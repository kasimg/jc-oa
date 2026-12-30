<script setup lang="ts">
// 客户侧单月应收录入主表卡 (工单 03; 与 SettleCustomerExecCard 对偶, 自 SettleCustomerDetailDrawer 拆出):
// 承载 SettleModalCard(tone="table") + OaTable + 9/10 列单元格录入与合计 tfoot, 保持零行为改动。
import { shallowRef } from 'vue'
import { Plus } from 'lucide-vue-next'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import SettleCustomerPriceCell from '@/components/SettleCustomerPriceCell.vue'
import SettleModalCard from '@/components/SettleModalCard.vue'
import {
  customerLineAmount,
  customerLineFinal,
  type CustomerCellDraft,
} from '@/biz/settleCustomer'
import type { PricingHistoryRow } from '@/data/pricingHistory'
import type { SettleCustomerLine } from '@/data/settleCustomer'
import { money } from '@/utils/format'

defineProps<{
  cols: OaCol<SettleCustomerLine>[]
  rows: SettleCustomerLine[]
  drafts: Record<string, CustomerCellDraft>
  priceChanges: Record<string, PricingHistoryRow[]>
  gross: boolean
  loading: boolean
  totals: {
    amount: number
    scaled: number
    bonus: number
    final: number
  }
  total: number
}>()

const emit = defineEmits<{
  qtyInput: [row: SettleCustomerLine, event: Event]
  arInput: [row: SettleCustomerLine, event: Event]
  coefInput: [row: SettleCustomerLine, event: Event]
  bonusInput: [row: SettleCustomerLine, event: Event]
  remarkInput: [row: SettleCustomerLine, event: Event]
  addSplit: [row: SettleCustomerLine]
  hintOpenChange: [isOpen: boolean]
}>()

const page = shallowRef(1)
const pageSize = shallowRef(20)

function lineTip(row: SettleCustomerLine): string {
  const head = [row.type, row.unit, row.queue, row.pricingRemark].filter((s) => s.trim() !== '').join(' · ')
  return head || row.type
}
</script>

<template>
  <SettleModalCard
    tone="table"
    body-class="sd-grid"
  >
    <OaTable
      v-model:page="page"
      v-model:page-size="pageSize"
      :cap="false"
      min-width="tbl-wide min-w-[1184px]"
      :cols="cols"
      :rows="rows"
      :row-key="(r: SettleCustomerLine) => r.rowKey ?? r.id ?? r.pricingKey"
      :row-class="() => 'oa-customer-row'"
      :empty-text="loading ? '加载中…' : '暂无客户侧计价行'"
    >
      <template #cell-stageQueue="{ row }">
        <div class="flex flex-wrap items-center gap-1">
          <span class="font-semibold text-ink">{{ row.customerStageName || '—' }}</span>
          <span
            v-if="row.queue"
            class="rounded bg-panel-2 px-1.5 py-0.5 text-[10.5px] leading-none text-ink-2"
          >{{ row.queue }}</span>
        </div>
      </template>

      <template #cell-typeSpec="{ row }">
        <div
          v-oa-tip="lineTip(row)"
          class="truncate font-semibold text-ink"
        >
          {{ row.type }}
        </div>
        <div
          v-oa-tip="lineTip(row)"
          class="mt-0.5 truncate text-[11px] text-ink-3"
        >
          {{ row.unit }}<template v-if="row.pricingRemark">
            · {{ row.pricingRemark }}
          </template>
        </div>
      </template>

      <template #cell-qty="{ row }">
        <input
          v-if="!gross"
          class="inp h-9 w-full text-right font-mono text-[13px] tabular-nums"
          type="number"
          step="any"
          aria-label="数量"
          :value="drafts[row.rowKey ?? '']?.qty ?? ''"
          @input="emit('qtyInput', row, $event)"
        >
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>

      <template #cell-price="{ row }">
        <SettleCustomerPriceCell
          :line="row"
          :gross="gross"
          :value="drafts[row.rowKey ?? '']?.ar ?? ''"
          :changes="priceChanges[row.customerPricingId ?? ''] ?? []"
          @input="emit('arInput', row, $event)"
          @hint-open-change="emit('hintOpenChange', $event)"
        />
      </template>

      <template #cell-customerAmount="{ row }">
        <span v-if="!gross">{{ money(customerLineAmount(row.qty, row.ar)) }}</span>
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>

      <template #cell-coef="{ row }">
        <input
          v-if="!gross"
          class="inp h-9 w-full text-right font-mono text-[13px] tabular-nums"
          type="number"
          min="0"
          max="100"
          step="1"
          aria-label="系数"
          placeholder="100"
          :value="drafts[row.rowKey ?? '']?.coef ?? ''"
          @input="emit('coefInput', row, $event)"
        >
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>

      <template #cell-bonus="{ row }">
        <input
          v-if="!gross"
          class="inp h-9 w-full text-right font-mono text-[13px] tabular-nums"
          type="number"
          step="0.01"
          aria-label="奖惩金额"
          placeholder="0（罚填负数）"
          :value="drafts[row.rowKey ?? '']?.bonus ?? ''"
          @input="emit('bonusInput', row, $event)"
        >
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>

      <template #cell-finalAmount="{ row }">
        <span v-if="!gross">{{ money(customerLineFinal(row)) }}</span>
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>

      <template #cell-remark="{ row }">
        <input
          v-if="!gross"
          v-oa-tip="drafts[row.rowKey ?? '']?.remark ?? ''"
          class="inp h-9 w-full truncate text-[12.5px]"
          maxlength="500"
          aria-label="备注"
          placeholder="选填"
          :value="drafts[row.rowKey ?? '']?.remark ?? ''"
          @input="emit('remarkInput', row, $event)"
        >
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>

      <template #cell-addRow="{ row }">
        <button
          v-if="!gross"
          v-oa-tip="'同项加一行'"
          type="button"
          class="inline-flex h-7 w-7 items-center justify-center rounded-[6px] text-ink-3 transition-colors hover:bg-accent-soft hover:text-accent"
          aria-label="同项加一行"
          @click="emit('addSplit', row)"
        >
          <Plus
            class="h-3.5 w-3.5"
            aria-hidden="true"
          />
        </button>
      </template>

      <template #foot>
        <tr class="oa-customer-foot text-[12.5px]">
          <td
            colspan="4"
            class="px-[9px] py-2 font-bold text-ink"
          >
            合计
            <span
              v-if="!gross"
              class="ml-2 text-[11.5px] font-normal text-ink-3"
            >共 {{ rows.length }} 项</span>
          </td>
          <td class="num px-[9px] py-2 font-mono font-bold tabular-nums text-ink">
            {{ gross ? '—' : money(totals.amount) }}
          </td>
          <td class="num px-[9px] py-2 font-mono text-[11.5px] tabular-nums text-ink-2">
            <span v-if="!gross && totals.scaled !== totals.amount">×后 {{ money(totals.scaled) }}</span>
            <span
              v-else
              class="text-ink-3"
            >—</span>
          </td>
          <td
            class="num px-[9px] py-2 font-mono font-bold tabular-nums"
            :class="!gross && totals.bonus < 0 ? 'text-down' : (!gross && totals.bonus > 0 ? 'text-up' : 'text-ink-3')"
          >
            {{ gross ? '—' : money(totals.bonus) }}
          </td>
          <td class="sub-foot num px-[9px] py-2">
            {{ money(total) }}
          </td>
          <td class="px-[9px] py-2" />
          <td
            v-if="!gross"
            class="px-[9px] py-2"
          />
        </tr>
      </template>
    </OaTable>
  </SettleModalCard>
</template>

<style scoped>
/* 数字输入框去浏览器上下微调钮 (照 OaEditableCell 先例); 键盘上下键行为不动 */
.inp[type='number']::-webkit-inner-spin-button,
.inp[type='number']::-webkit-outer-spin-button {
  -webkit-appearance: none;
  margin: 0;
}
.inp[type='number'] { appearance: textfield; }
</style>
