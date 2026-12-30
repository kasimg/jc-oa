<script setup lang="ts">
// 项目月度对账下钻详情内容体 (自 reconcile/index.vue 抽出，保单文件 ≤ 800 行)
import { computed } from 'vue'
import { RouterLink } from 'vue-router'
import {
  reconcileCustomerMoney, reconcileJsonText, reconcileMoney,
  reconcileSettlementText, reconcileStateTone, reconcileVerifyText, reconcileVerifyTone,
} from '@/biz/reconcile'
import { timelineDocLink, timelineDocText, timelineOccurredText } from '@/biz/bizTimeline'
import type { reconcileDetailOf } from '@/data/reconcile'
import { BOOT_ERRORS } from '@/data/helpers'

type ReconcileDetail = ReturnType<typeof reconcileDetailOf>

const props = defineProps<{
  detail: ReconcileDetail | null
}>()

const row = computed(() => props.detail?.row ?? null)
const settlement = computed(() => props.detail?.settlement ?? null)
const invoices = computed(() => props.detail?.invoices ?? null)
const receivables = computed(() => props.detail?.receivables ?? null)
const supplier = computed(() => props.detail?.supplier ?? null)
</script>

<template>
  <div class="space-y-4">
    <div
      v-if="BOOT_ERRORS.reconcileDetail"
      class="rounded-[10px] border border-line px-4 py-3 text-[13px] text-warn"
    >
      {{ BOOT_ERRORS.reconcileDetail }}
    </div>
    <div
      v-else-if="!detail"
      class="text-[13px] text-ink-3"
    >
      加载中…
    </div>

    <template v-if="detail && row">
      <div class="rounded-[10px] border border-line p-4">
        <div class="mb-2 text-[12px] font-bold text-ink-3">
          台账口径与金额
        </div>
        <div class="grid grid-cols-2 gap-x-4 gap-y-1.5 text-[13px] text-ink-2">
          <div>项目：{{ detail.projectName || '—' }}（{{ detail.proj }}）</div>
          <div>客户：{{ row.customerName || row.customerShort || '—' }}</div>
          <div>行业：{{ row.industry || '—' }} · 标签：{{ row.tags.join('、') || '—' }}</div>
          <div>业务发生时负责人：{{ row.owner || '—' }} · 快照来源：{{ row.metadataSource || '—' }}</div>
          <div>项目应收：{{ reconcileCustomerMoney(row, row.projectReceivable) }}（{{ reconcileSettlementText(row.customerSettled, row.customerSettlementState) }}）</div>
          <div>我方开票：{{ reconcileMoney(row.ourInvoiced) }} · 客户回款：{{ reconcileMoney(row.customerReceived) }}</div>
          <div>供应商应付：{{ reconcileMoney(row.supplierPayable) }} · 待结算：{{ reconcileMoney(row.pendingTotal) }}</div>
          <div>供应商实付（项目口径）：{{ reconcileMoney(row.supplierPaid) }}</div>
          <div>客户结算减实付：{{ reconcileCustomerMoney(row, row.customerSettleMinusPaid) }} · 回款减实付：{{ reconcileMoney(row.receivedMinusPaid) }}</div>
          <div>双侧结算差额：{{ reconcileCustomerMoney(row, row.dualDiff) }} · 项目结余：{{ reconcileCustomerMoney(row, row.projectBalance) }}</div>
          <div>其他应付：{{ reconcileMoney(row.otherPayable) }} · 项目应付：{{ reconcileMoney(row.projectPayable) }}</div>
          <div>内部基地成本：{{ reconcileMoney(row.internalBaseCost) }} · 项目未付清结算金额：{{ reconcileMoney(row.projectUnsettled) }}</div>
          <div class="col-span-2">
            核实状态：<span
              class="badge"
              :class="reconcileVerifyTone(row)"
            >{{ reconcileVerifyText(row) }}</span>
          </div>
        </div>
      </div>

      <div
        v-if="!detail.customerVisible"
        class="rounded-[10px] border border-line px-4 py-3 text-[12.5px] text-ink-3"
      >
        当前身份无客户侧金额查看权限：客户结算期、销项发票与应收回款分节不返回，时间线已按角色裁客户敏感侧。
      </div>

      <div
        v-if="settlement"
        class="rounded-[10px] border border-line p-4"
      >
        <div class="mb-2 flex items-center justify-between text-[12px] font-bold text-ink-3">
          <span>客户结算期与计价依据</span>
          <span
            class="badge"
            :class="reconcileStateTone(reconcileSettlementText(settlement.settled === true, settlement.state))"
          >{{ reconcileSettlementText(settlement.settled === true, settlement.state) }}</span>
        </div>
        <div class="text-[13px] text-ink">
          合计 {{ settlement.total || '0.00' }}
          <span
            v-if="settlement.needsVerify"
            class="badge warn ml-2"
          >待核实</span>
        </div>
        <div
          v-for="(p, i) in (settlement.periods ?? [])"
          :key="p.id || i"
          class="mt-2 rounded-[8px] bg-panel-2 p-3 text-[12.5px] text-ink-2"
        >
          <div>
            归属月 {{ p.attributionMonth || '—' }} · 周期 {{ p.startOn || '待核实' }} ~ {{ p.endOn || '待核实' }}
            · 金额 {{ reconcileMoney(p.amount) }}
            <span
              v-if="p.needsVerify"
              class="badge warn ml-2"
            >待核实</span>
          </div>
          <div v-if="p.snapshot">
            归属快照：客户 {{ p.snapshot.customerName || '—' }}（{{ p.snapshot.customerShort || '—' }}）
            · 行业 {{ p.snapshot.industry || '—' }} · 负责人 {{ p.snapshot.owner || '—' }}
          </div>
          <div
            v-for="(ln, li) in (p.lines ?? [])"
            :key="li"
            class="mt-1 pl-2"
          >
            {{ ln.type || '—' }} · 数量 {{ reconcileMoney(ln.qty) }} × 单价 {{ reconcileMoney(ln.price) }}
            · 系数 {{ ln.coef ?? '—' }} · 奖惩 {{ reconcileMoney(ln.bonus) }}
            · 最终 {{ reconcileMoney(ln.finalAmount) }}
            · 计算依据 <span class="font-mono">{{ reconcileJsonText(ln.calc) }}</span>
          </div>
        </div>
      </div>

      <div
        v-if="invoices"
        class="rounded-[10px] border border-line p-4"
      >
        <div class="mb-2 text-[12px] font-bold text-ink-3">
          销项发票与开票主体（{{ invoices.count ?? 0 }} 张 · 合计 {{ invoices.total || '0.00' }} · 开票主体 {{ invoices.invoicingEntityCount || '0' }} 个）
        </div>
        <div
          v-for="(inv, i) in (invoices.items ?? [])"
          :key="inv.id || i"
          class="mt-2 rounded-[8px] bg-panel-2 p-3 text-[12.5px] text-ink-2"
        >
          <div>
            {{ inv.no || '—' }} · 开票日 {{ inv.issuedOn || '待核实' }} · {{ inv.invoiceType || '销项' }}
            · 价税合计 {{ reconcileMoney(inv.amountIncl) }}（不含税 {{ reconcileMoney(inv.amountExcl) }} / 税额 {{ reconcileMoney(inv.taxAmount) }} / 税率 {{ inv.taxRate || '—' }}）
            · 状态 {{ inv.payState || '—' }} · 版本 v{{ inv.version ?? 1 }}
          </div>
          <div>开票主体：{{ inv.sellerName || '—' }}（税号 {{ inv.sellerTaxId || '—' }}） · 购方：{{ inv.buyerName || '—' }}（{{ inv.buyerTaxId || '—' }}）</div>
          <div>
            关联结算：{{ inv.linkStatus || '—' }} · 关联金额 {{ reconcileMoney(inv.linkedAmount) }}
            · 应收单 {{ inv.receivableCode || '—' }}（{{ inv.receivableState || '—' }} / {{ reconcileMoney(inv.receivableAmount) }} / 到账日 {{ inv.receivedOn || '待核实' }}）
          </div>
          <div
            v-for="(lk, li) in (inv.links ?? [])"
            :key="li"
          >
            关联结算期 {{ lk.attributionMonth || '—' }}（{{ lk.startOn || '—' }} ~ {{ lk.endOn || '—' }}）
            · 关联金额 {{ reconcileMoney(lk.linkAmount) }} · 结算金额 {{ reconcileMoney(lk.settleAmount) }}
          </div>
          <div v-if="inv.source">
            凭证来源：附件 {{ (inv.source.attachments ?? []).map((a) => a.name).join('、') || '无' }}
            · OCR 原值 {{ reconcileJsonText(inv.source.ocrRaw) }} · 确认值 {{ reconcileJsonText(inv.source.confirmed) }}
          </div>
        </div>
        <div
          v-if="!(invoices.items ?? []).length"
          class="text-[12.5px] text-ink-3"
        >
          当期无销项发票
        </div>
      </div>

      <div
        v-if="receivables"
        class="rounded-[10px] border border-line p-4"
      >
        <div class="mb-2 text-[12px] font-bold text-ink-3">
          应收单与回款记录
        </div>
        <div
          v-for="(ar, i) in (receivables.items ?? [])"
          :key="ar.id || i"
          class="mt-1 text-[12.5px] text-ink-2"
        >
          应收 {{ ar.code || '—' }} · 发票 {{ ar.invoiceNo || '—' }} · 金额 {{ reconcileMoney(ar.amount) }}
          · 状态 {{ ar.state || '—' }} · 到期 {{ ar.dueOn || '—' }} · 到账 {{ ar.receivedOn || '待核实' }}
          · 备注 {{ ar.remark || '—' }}
        </div>
        <div
          v-for="(rc, i) in (receivables.receipts ?? [])"
          :key="rc.id || i"
          class="mt-1 text-[12.5px] text-ink-2"
        >
          回款 {{ rc.receivableCode || '—' }} · {{ reconcileMoney(rc.amount) }} · 到账日 {{ rc.receivedOn || '待核实' }}
          · 归月 {{ rc.receivedMonth || '—' }} · 来源 {{ rc.source || '—' }} · 操作人 {{ rc.operatorName || '—' }}
          · 操作时间 {{ rc.operatedAt || '—' }}
          <span
            v-if="rc.legacy"
            class="badge warn ml-1"
          >{{ rc.verifyStatus || '待核实' }}</span>
        </div>
        <div
          v-for="(rc, i) in (receivables.unattributedReceipts ?? [])"
          :key="`u-${rc.id || i}`"
          class="mt-1 text-[12.5px] text-ink-2"
        >
          未归月存量回款 {{ rc.receivableCode || '—' }} · {{ reconcileMoney(rc.amount) }}
          · 到账日 {{ rc.receivedOn || '待核实' }}
          <span class="badge warn ml-1">{{ rc.verifyStatus || '待核实' }}</span>
        </div>
        <div
          v-if="!(receivables.items ?? []).length && !(receivables.receipts ?? []).length && !(receivables.unattributedReceipts ?? []).length"
          class="text-[12.5px] text-ink-3"
        >
          当期无应收单与回款记录
        </div>
      </div>

      <div
        v-if="supplier"
        class="rounded-[10px] border border-line p-4"
      >
        <div class="mb-2 text-[12px] font-bold text-ink-3">
          供应商结算申请 / 执行明细 / 结算单 / 打款主体 / 付款流水
        </div>
        <div
          v-for="(ap, i) in (supplier.applies ?? [])"
          :key="ap.id || i"
          class="mt-2 rounded-[8px] bg-panel-2 p-3 text-[12.5px] text-ink-2"
        >
          <div>
            申请 {{ ap.id || '—' }} · 供应商 {{ ap.supplierName || '—' }}（{{ ap.sup || '—' }}）
            · 归属月 {{ ap.period || '—' }} · 状态 {{ ap.state || '—' }} · 金额 {{ reconcileMoney(ap.amount) }}
            · 打款主体 {{ ap.payer || '—' }}
          </div>
          <div
            v-for="(ln, li) in (ap.lines ?? [])"
            :key="li"
            class="mt-1 pl-2"
          >
            {{ ln.type || '—' }} · 数量 {{ reconcileMoney(ln.qty) }} × 单价 {{ reconcileMoney(ln.price) }}
            · 有效金额 {{ reconcileMoney(ln.effectiveAmount) }} · 系数 {{ ln.coef ?? '—' }}
            · 奖惩 {{ reconcileMoney(ln.bonus) }} · 最终 {{ reconcileMoney(ln.finalAmount) }}
            · 备注 {{ ln.note || '—' }}
            · 计算依据 <span class="font-mono">{{ reconcileJsonText(ln.calc) }}</span>
          </div>
        </div>
        <div
          v-for="(pd, i) in (supplier.paidDetails ?? [])"
          :key="`pd-${pd.bill || i}`"
          class="mt-1 text-[12.5px] text-ink-2"
        >
          实付归集：结算单 {{ pd.bill || '—' }}（{{ pd.billState || '—' }}） · 项目 {{ pd.proj || '—' }}
          · 申请 {{ pd.apply || '—' }} · 金额 {{ reconcileMoney(pd.amount) }} · 付清日 {{ pd.paidDate || '待核实' }}
          · 归月 {{ pd.paidMonth || '—' }} · 打款主体 {{ pd.payer || '—' }}
        </div>
        <div
          v-for="(ud, i) in (supplier.unsettledDetails ?? [])"
          :key="`ud-${ud.apply || i}`"
          class="mt-1 text-[12.5px] text-ink-2"
        >
          未付清：申请 {{ ud.apply || '—' }} · 供应商 {{ ud.supplierName || '—' }} · 归属月 {{ ud.period || '—' }}
          · 金额 {{ reconcileMoney(ud.amount) }} · 结算单 {{ ud.bill || '—' }}（{{ ud.billState || '—' }}）
          <span
            v-if="ud.paidDateStatus"
            class="badge warn ml-1"
          >{{ ud.paidDateStatus }}</span>
        </div>
        <div
          v-for="(bill, i) in (supplier.bills ?? [])"
          :key="`bill-${bill.id || i}`"
          class="mt-2 text-[12.5px] text-ink-2"
        >
          结算单 {{ bill.id || '—' }} · 状态 {{ bill.state || '—' }} · 金额 {{ reconcileMoney(bill.amount) }}
          · 截至月末已付 {{ reconcileMoney(bill.paidAsOf) }} · 未付余额 {{ reconcileMoney(bill.unpaidBalance) }}
          · 打款主体 {{ bill.payer || '—' }} · 付款月 {{ bill.payMonth || '—' }}
          · 付清日 {{ bill.paidDate || '待核实' }}（{{ bill.paidMonth || '—' }}
          <span
            v-if="bill.paidDateStatus"
            class="badge warn ml-1"
          >{{ bill.paidDateStatus }}</span>）
          <div
            v-for="(pay, pi) in (bill.payments ?? [])"
            :key="pi"
            class="pl-2"
          >
            付款流水 {{ pay.date || '—' }} · {{ reconcileMoney(pay.amount) }} · 操作人 {{ pay.who || '—' }}
            · 备注 {{ pay.note || '—' }}
            <span
              v-if="pay.reversed"
              class="badge warn ml-1"
            >红冲</span>
          </div>
        </div>
        <div
          v-if="!(supplier.applies ?? []).length && !(supplier.paidDetails ?? []).length && !(supplier.unsettledDetails ?? []).length && !(supplier.bills ?? []).length"
          class="text-[12.5px] text-ink-3"
        >
          当期无供应商结算或付款
        </div>
      </div>

      <div
        v-if="detail.internalBaseSettlements.length"
        class="rounded-[10px] border border-line p-4"
      >
        <div class="mb-2 text-[12px] font-bold text-ink-3">
          基地内部结算（{{ detail.internalBaseSettlements.length }} 基地 · 合计 {{ reconcileMoney(row.internalBaseCost) }}）
        </div>
        <div
          v-for="ibs in detail.internalBaseSettlements"
          :key="ibs.id || `${ibs.baseId}-${ibs.month}`"
          class="mt-1 text-[12.5px] text-ink-2"
        >
          基地 {{ ibs.baseName || ibs.baseId || '—' }} · 归属月 {{ ibs.month || '—' }}
          · 有效明细 {{ ibs.activeLineCount }} 条 · 入账金额 {{ reconcileMoney(ibs.amount) }}
        </div>
      </div>

      <div class="rounded-[10px] border border-line p-4">
        <div class="mb-2 text-[12px] font-bold text-ink-3">
          统一业务时间线（{{ detail.timeline.length }}）
        </div>
        <div
          v-for="t in detail.timeline"
          :key="t.id"
          class="mt-1.5 text-[12.5px] text-ink-2"
        >
          <span class="text-ink-3">{{ timelineOccurredText(t) }} / {{ t.operatedAt || '—' }}</span>
          · {{ timelineDocText(t) }} · {{ t.kindText || t.kind || '—' }}
          · {{ t.actionText || t.action || '—' }} · 操作人 {{ t.actorName || '—' }}
          <span v-if="t.reason"> · {{ t.reason }}</span>
          <RouterLink
            v-if="timelineDocLink(t)"
            :to="timelineDocLink(t) || ''"
            class="ml-1 text-accent"
          >
            原单据
          </RouterLink>
        </div>
        <div
          v-if="!detail.timeline.length"
          class="text-[12.5px] text-ink-3"
        >
          暂无业务时间线
        </div>
      </div>
    </template>
  </div>
</template>
