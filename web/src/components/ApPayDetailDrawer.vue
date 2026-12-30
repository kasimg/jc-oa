<script setup lang="ts">
// AP 付款待办行详情抽屉 — 对照 docs/shots/sync/sync-ref-ap-bill-detail.png 与 diff-R06 §二 AP-6
// 三类付款共用一张抽屉(结算/报销/工资): 字段行 + 不可标付警示 + 流程留痕
import { computed } from 'vue'
import { AlertTriangle, CreditCard, X } from 'lucide-vue-next'
import { RouterLink } from 'vue-router'
import Drawer from '@/components/Drawer.vue'
import { PAY_KINDS, PAYROLL_PAYMENTS, SETTLE_BILLS, payGroupOf, payTodoBlock, reimDetailKv } from '@/data/settles'
import type { BillLog, PayTodoRow, PayrollLog } from '@/data/settles'
import { REIMBURSEMENTS, type ReimLog } from '@/data/reimbursements'
import { approverText, money } from '@/utils/format'
import {
  PAY_GROUPS,
  billUnpaid,
  diffHolderWarningText,
  isDiffAccountHolder,
} from '@/biz/settle';
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const props = defineProps<{ row: PayTodoRow | null }>()
const emit = defineEmits<{ close: []; mark: [row: PayTodoRow] }>()
// P2 按钮闸 (刀5-F3): 标记走 markPaid 域路由两端点 (结算=settle.pay / 报销=reim.pay), 与 ap 页
// 行钮/批量钮同一份判据 (hasAnyPoint any-of; 工资行本地置态无端点随行)
const auth = useAuthStore()
const canMarkPay = computed(() => auth.hasAnyPoint([PT['settle.pay'], PT['reim.pay']]))

const bill = computed(() => {
  const r = props.row
  return r && r.kind === PAY_KINDS.settle ? SETTLE_BILLS.find((b) => b.id === r.id) : undefined
})
const reim = computed(() => {
  const r = props.row
  return r && r.kind === PAY_KINDS.reim ? REIMBURSEMENTS.find((x) => x.id === r.id) : undefined
})
const payroll = computed(() => {
  const r = props.row
  return r && r.kind === PAY_KINDS.salary ? PAYROLL_PAYMENTS.find((p) => p.id === r.id) : undefined
})

const items = computed<Array<[string, string]>>(() => {
  const r = props.row
  if (!r) return []
  if (r.kind === PAY_KINDS.settle) {
    return [
      ['状态', r.state],
      ['供应商', r.payee],
      ['付款月份', `${bill.value?.payMonth || '—'}${bill.value?.supplement ? '（补结算）' : ''}`],
      ['付款主体', bill.value?.payer || '—'],
      ['金额', `${money(r.amount)} 元`],
      ['已付 / 待付', `${money(bill.value?.paidAmount ?? 0)} / ${money(billUnpaid({ amount: r.amount, paidAmount: bill.value?.paidAmount }))} 元`],
      ['拆批（月中 / 月末）', `${money(r.mid)} / ${money(r.end)}`],
      ['材料', `盖章 ${r.stampCount} 份 · 发票 ${r.invCount} 份`],
      ['收款银行', bill.value?.bank || '—'],
      ['银行行号', bill.value?.bankNo || '—'],
      ['收款账号', bill.value?.acct || '—'],
      ['开户名', bill.value?.holder || '—'],
      ['网银打款备注', r.payNote || '未定档'],
    ]
  }
  if (r.kind === PAY_KINDS.reim) return reimDetailKv(r)
  // 工资 7 行(SRC Ap.vue:245-247, F137): 人数/付款主体/批次说明从代付记录补齐
  return [
    ['状态', r.state],
    ['工资月份', payroll.value?.month || '—'],
    ['人数', `${payroll.value?.nameCount ?? 0} 人`],
    ['金额', `${money(r.amount)} 元`],
    ['付款主体', payroll.value?.payer || '—'],
    ['批次说明', payroll.value?.batchNote || '—'],
    ['网银打款备注', r.payNote || '未定档'],
  ]
})

/** 不可标付原因：复用数据层公共拦截判据（支付中与待付款同可续登，不再误报阻塞） */
const block = computed(() => (props.row ? payTodoBlock(props.row) : ''))

// 留痕的人写「姓名（账号）」(U09 / 甲方 0924-2#4)：报销链与结算单链在这张抽屉里是同一份口径，
// 一半显账号一半只显名最容易让甲方以为「有的节点没做」。说不出账号就是「—」，不猜。
// SRC Ap.vue:249 detailLogs 读 ref.logs 原序(时间正序)三类同一份口径; 工资种子 F137 起带留痕不再恒空
const logs = computed(() => {
  const r = props.row
  if (!r) return []
  const src = (bill.value ?? reim.value ?? payroll.value)?.logs as BillLog[] | ReimLog[] | PayrollLog[] | undefined
  return (src ?? []).map((l) => ({
    text: ('what' in l ? l.what : '') || ('detail' in l ? l.detail : '') || ('act' in l ? l.act : '') || '',
    at: l.at,
    who: approverText(l.who, ('acct' in l ? l.acct : '') || ''),
  }))
})

/** 本仓无工资模块页, 工资行不给跳转链接 */
const link = computed(() => {
  if (props.row?.kind === PAY_KINDS.settle) return { to: '/settle', t: '前往结算管理' }
  if (props.row?.kind === PAY_KINDS.reim) return { to: '/reim', t: '前往报销管理' }
  return null
})
</script>

<template>
  <!-- 壳收编通用 Drawer (Z2f): 宽 860 / z-50 缺省 / 内容区自滚(原 flex-1 overflow 区单层 max-h-full 保真, header·footer 定住) -->
  <Drawer
    v-if="row"
    :open="true"
    :title="`${row.kind} ${row.id}`"
    size="md"
    @close="emit('close')"
  >
    <template #subtitle>
      {{ row.payee }} · {{ money(row.amount) }} 元 · {{ row.state }}
    </template>

    <div class="max-h-full space-y-4 overflow-y-auto">
      <div
        v-if="row.kind === PAY_KINDS.settle && isDiffAccountHolder(bill)"
        class="flex items-start gap-2 rounded-[10px] border border-down/30 bg-down-soft px-3.5 py-2.5 text-[12.5px] leading-[1.6] text-down"
      >
        <AlertTriangle class="mt-[2px] h-[14px] w-[14px] shrink-0" />
        <span><b>异名收款账户：</b>{{ diffHolderWarningText(bill) }}</span>
      </div>
      <div class="overflow-hidden rounded-[10px] bg-panel-2">
        <div
          v-for="it in items"
          :key="it[0]"
          class="flex items-baseline justify-between gap-4 border-b border-line px-4 py-[11px] last:border-b-0"
        >
          <span class="shrink-0 text-[12.5px] text-ink-3">{{ it[0] }}</span>
          <span class="text-right text-[13px] font-semibold text-ink">{{ it[1] }}</span>
        </div>
      </div>

      <div
        v-if="block"
        class="flex items-start gap-2.5 rounded-[10px] bg-warn-soft px-4 py-3 text-[13px] leading-[1.7] text-ink"
      >
        <AlertTriangle class="mt-[3px] h-[16px] w-[16px] shrink-0 text-warn" />
        <div>
          这笔暂时标不了付款：<b class="text-warn">{{ block }}</b>。
        </div>
      </div>

      <div class="card p-[18px]">
        <div class="text-[13.5px] font-bold text-ink">
          流程留痕
        </div>
        <div
          v-if="!logs.length"
          class="mt-2 text-[12px] text-ink-3"
        >
          这张单还没有留痕
        </div>
        <div
          v-for="(l, i) in logs"
          :key="i"
          class="flex items-start gap-2.5 border-b border-line py-1.5 last:border-b-0"
        >
          <span class="text-[13px] font-semibold text-ink">{{ l.text }}</span>
          <span class="text-[12px] text-ink-3">{{ l.at }} · {{ l.who }}</span>
        </div>
      </div>
    </div>

    <template #footer>
      <div class="flex items-center justify-end gap-2">
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-3.5 w-3.5" /> 关闭
        </button>
        <RouterLink
          v-if="link"
          class="btn"
          :to="link.to"
          @click="emit('close')"
        >
          {{ link.t }}
        </RouterLink>
        <!-- SRC :634 canDo && group=== BILL_KEYS.pay: 被 block 的行(材料未齐套)只要还在待付款组按钮就照显,
             点开标记弹窗由 ok/bad 段说明卡在哪; 点维 settle.pay/reim.pay 刀5-F3 收口 (与 ap 页同判据) -->
        <button
          v-if="row && canMarkPay && payGroupOf(row.state) === PAY_GROUPS.pending"
          class="btn primary"
          @click="emit('mark', row)"
        >
          <CreditCard class="h-3.5 w-3.5" /> 标记付款
        </button>
      </div>
    </template>
  </Drawer>
</template>
