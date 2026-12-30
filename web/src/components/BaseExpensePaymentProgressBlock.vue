<script setup lang="ts">
// 基地支出付款进度与收付流水块（供 BaseExpenseDetailDrawer 与 ApprovalDetailDrawer 2140 终审单共用）
import { Paperclip } from 'lucide-vue-next'
import { previewLink } from '@/biz/preview'
import { baseExpensePaymentTone, type BaseExpenseDetail } from '@/data/baseOperatingExpense'
import { moneyText } from '@/utils/format'

defineProps<{
  detail: BaseExpenseDetail
  showStatusBadge?: boolean
}>()
</script>

<template>
  <div
    v-if="detail.needPayment"
    class="rounded-[10px] border border-line px-4 py-3"
    data-test="base-expense-payment-progress"
  >
    <div class="mb-2 flex flex-wrap items-center justify-between gap-2">
      <div class="flex flex-wrap items-center gap-2">
        <span class="text-[12.5px] font-semibold text-ink">
          付款进度与收付流水（{{ detail.paymentCount }} 笔）
        </span>
        <template v-if="showStatusBadge">
          <span
            v-if="detail.voided"
            class="badge down"
          >已作废</span>
          <span
            v-else-if="detail.paymentStatus"
            class="badge"
            :class="baseExpensePaymentTone(detail.paymentStatus)"
          >{{ detail.paymentStatus }}</span>
          <span
            v-if="!detail.voided && detail.followUpStopped"
            class="badge mute"
          >已停止跟进</span>
        </template>
      </div>
      <span
        v-if="detail.followUpStopped && detail.followUpNote"
        class="text-[11.5px] text-ink-3"
      >跟进备注：{{ detail.followUpNote }}</span>
    </div>

    <div
      v-if="showStatusBadge && detail.voided"
      class="mb-2.5 rounded-[8px] bg-down-soft/50 px-3 py-2 text-[12px] text-down"
    >
      已作废：{{ detail.voidReason }}（{{ detail.voidedByName }} · {{ detail.voidedAt }}）
    </div>

    <div class="grid grid-cols-3 gap-3 rounded-[8px] bg-panel-2 px-3 py-2 text-[12px]">
      <div>
        <div class="text-ink-3">
          审批金额
        </div>
        <div class="mt-0.5 font-semibold tabular-nums text-ink">
          {{ moneyText(detail.amount) }} 元
        </div>
      </div>
      <div>
        <div class="text-ink-3">
          累计净实付
        </div>
        <div class="mt-0.5 font-semibold tabular-nums text-ink">
          {{ moneyText(detail.netPaid) }} 元
        </div>
      </div>
      <div>
        <div class="text-ink-3">
          差额（净实付 − 审批）
        </div>
        <div
          class="mt-0.5 font-semibold tabular-nums"
          :class="detail.diffAmount === '0.00' ? 'text-up' : 'text-warn'"
        >
          {{ moneyText(detail.diffAmount) }} 元
        </div>
      </div>
    </div>

    <ul
      v-if="detail.payments.length"
      class="mt-2.5 space-y-2 text-[12px]"
    >
      <li
        v-for="p in detail.payments"
        :key="p.id"
        class="rounded-[8px] border border-line/70 px-3 py-2"
      >
        <div class="flex items-center justify-between gap-2">
          <span class="font-mono text-[12px] text-ink-2">流水号：{{ p.serialNo }} · {{ p.paidOn }}</span>
          <span
            class="font-bold tabular-nums"
            :class="p.amount.startsWith('-') ? 'text-down' : 'text-up'"
          >{{ moneyText(p.amount) }} 元</span>
        </div>
        <div class="mt-1 flex flex-wrap items-center justify-between gap-2 text-ink-3">
          <span>账户：{{ p.payAccount }}</span>
          <span>{{ p.createdByName }} · {{ p.createdAt }}</span>
        </div>
        <div
          v-if="p.remark"
          class="mt-1 text-ink-2"
        >
          备注：{{ p.remark }}
        </div>
        <div
          v-if="p.attachments.length"
          class="mt-1.5 flex flex-wrap items-center gap-2"
        >
          <span
            v-for="a in p.attachments"
            :key="a.id"
            class="inline-flex items-center gap-1 rounded bg-panel-2 px-2 py-0.5 text-[11.5px] text-ink-2"
          >
            <Paperclip class="h-3 w-3" />{{ a.name }}
            <a
              v-if="previewLink(a)"
              class="text-accent underline"
              :href="previewLink(a)"
              target="_blank"
              rel="noopener"
            >预览</a>
          </span>
        </div>
      </li>
    </ul>
    <div
      v-else
      class="mt-2 text-[12px] text-ink-3"
    >
      暂无收付流水记录
    </div>
  </div>
</template>
