<script setup lang="ts">
// 经营看板金额下钻抽屉 (operating-accounts ticket 09):
// 一级: 当前期间与筛选下的项目×月台账行 + 供应商应付行 + 费用/报销明细;
// 二级: 单项目单月原始单据来源 (客户结算期/发票/应收回款/供应商申请结算付款/银行流水/时间线).
// 数据全部沿用既有域读面, 权限/范围/客户侧脱敏由服务端裁好; 期间与筛选随下钻透传不重置.
import { computed, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { ArrowLeft, ExternalLink } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import { BOOT_ERRORS } from '@/data/helpers'
import type { OperatingFilters } from '@/data/operating'
import {
  OPERATING_PAYABLE_ROWS, loadOperatingDrillPayables,
} from '@/data/operating'
import {
  RECONCILE_DETAIL, RECONCILE_ROWS, loadReconcile, loadReconcileDetail,
} from '@/data/reconcile'
import { reconcileMoney } from '@/biz/reconcile'
import { EXPENSES, refreshExpenses } from '@/data/expenses'
import { REIMBURSEMENTS, refreshReims } from '@/data/reimbursements'
import { BANK_FLOWS } from '@/data/banks'
import { refreshFin } from '@/data/costledger'
import { timelineDocLink, timelineDocText, timelineOccurredText } from '@/biz/bizTimeline'
import { OPERATING_STATE_OPTIONS, operatingMoney } from '@/biz/operating'

const props = defineProps<{
  open: boolean
  filters: OperatingFilters
  period: { from: string; to: string }
  metric: string
  metricTitle: string
  context: {
    project?: string
    customer?: string
    supplier?: string
    industry?: string
    owner?: string
    label?: string
  }
}>()

const emit = defineEmits<{ close: [] }>()

const level = ref<1 | 2>(1)
const sourceProj = ref('')
const sourceMonth = ref('')
const sourceName = ref('')
const loaded = ref(false)

const months = computed<string[]>(() => {
  const from = props.period.from
  const to = props.period.to
  if (!from || !to) return []
  const out: string[] = []
  const [fy, fm] = from.split('-').map(Number)
  const [ty, tm] = to.split('-').map(Number)
  if (!fy || !fm || !ty || !tm) return out
  let y = fy
  let m = fm
  while (y < ty || (y === ty && m <= tm)) {
    out.push(`${y}-${String(m).padStart(2, '0')}`)
    m += 1
    if (m > 12) { m = 1; y += 1 }
    if (out.length > 60) break
  }
  return out
})

const effectiveProject = computed(() => props.context.project || props.filters.project)
const effectiveCustomer = computed(() => props.context.customer || props.filters.customer)
const effectiveIndustry = computed(() => props.context.industry || props.filters.industry)
const effectiveOwner = computed(() => props.context.owner || props.filters.owner)
const effectiveSupplier = computed(() => props.context.supplier || props.filters.supplier)
const effectiveState = computed(() => props.filters.accountingState)
const stateLabel = computed(() => OPERATING_STATE_OPTIONS
  .find((o) => o.v === effectiveState.value)?.t || (effectiveState.value || '全部'))

const ledgerRows = computed(() => RECONCILE_ROWS.filter((r) => {
  if (effectiveProject.value && r.proj !== effectiveProject.value) return false
  if (months.value.length && !months.value.includes(r.month)) return false
  return true
}))

// 供应商/核算状态/客户/行业/负责人等筛选命中项目集 (台账服务端已过滤); 费用/报销/应付明细服务端不支持这些条件, 按命中项目裁行
const projectScoped = computed(() => Boolean(effectiveProject.value || effectiveCustomer.value
  || effectiveSupplier.value || effectiveIndustry.value || effectiveOwner.value || effectiveState.value))
const allowedProjects = computed<Set<string> | null>(() => {
  if (!projectScoped.value) return null
  const set = new Set(ledgerRows.value.map((r) => r.proj))
  if (effectiveProject.value) set.add(effectiveProject.value)
  return set
})

const expenseRows = computed(() => EXPENSES.filter((r) => {
  if (effectiveProject.value && r.project !== effectiveProject.value) return false
  if (allowedProjects.value && !allowedProjects.value.has(r.project)) return false
  if (!months.value.length) return true
  const attr = r.attributionMonth || (r.occurredOn || '').slice(0, 7)
  return months.value.includes(attr)
}))

const reimRows = computed(() => REIMBURSEMENTS.filter((r) => {
  if (effectiveProject.value && r.proj !== effectiveProject.value && r.projName !== effectiveProject.value) return false
  if (allowedProjects.value && !allowedProjects.value.has(r.proj) && !allowedProjects.value.has(r.projName)) return false
  if (!months.value.length) return true
  const attr = r.attributionMonth || r.month || (r.occurredOn || '').slice(0, 7)
  return months.value.includes(attr)
}))

const payableRows = computed(() => OPERATING_PAYABLE_ROWS.filter((p) => {
  if (effectiveProject.value && p.proj !== effectiveProject.value) return false
  if (allowedProjects.value && !allowedProjects.value.has(p.proj)) return false
  return true
}))

const bankRows = computed(() => BANK_FLOWS.filter((f) => {
  if (sourceProj.value && f.proj !== sourceProj.value) return false
  return sourceMonth.value ? (f.date || '').slice(0, 7) === sourceMonth.value : true
}))

const detail = computed(() => RECONCILE_DETAIL.value)

async function loadLevel1(): Promise<void> {
  loaded.value = true
  await loadReconcile({
    from: props.period.from,
    to: props.period.to,
    project: effectiveProject.value,
    customer: effectiveCustomer.value,
    industry: effectiveIndustry.value,
    owner: effectiveOwner.value,
    supplier: effectiveSupplier.value,
    accountingState: effectiveState.value,
  })
  await loadOperatingDrillPayables(
    { ...props.filters, supplier: effectiveSupplier.value }, props.period,
    effectiveProject.value)
  await refreshExpenses().catch(() => {})
  await refreshReims().catch(() => {})
}

async function loadSource(proj: string, month: string, name = ''): Promise<void> {
  sourceProj.value = proj
  sourceMonth.value = month
  sourceName.value = name
  level.value = 2
  await loadReconcileDetail(proj, month)
  await refreshFin().catch(() => {})
}

function backToLevel1(): void {
  level.value = 1
}

function openSource(proj: string, month: string, name = ''): void {
  void loadSource(proj, month, name)
}

watch(() => props.open, (open) => {
  if (!open) return
  level.value = 1
  sourceProj.value = ''
  sourceMonth.value = ''
  void loadLevel1()
}, { immediate: true })

watch(() => [props.metric, effectiveProject.value, effectiveCustomer.value,
  effectiveSupplier.value, effectiveIndustry.value, effectiveOwner.value, effectiveState.value,
  props.period.from, props.period.to].join('|'), () => {
  if (props.open) {
    level.value = 1
    void loadLevel1()
  }
})
</script>

<template>
  <Drawer
    v-if="open"
    :open="true"
    :title="level === 1 ? `金额下钻 · ${metricTitle}` : `原始单据 · ${sourceName || sourceProj} · ${sourceMonth}`"
    size="lg"
    module="finance"
    @close="emit('close')"
  >
    <template #subtitle>
      <span data-test="drill-period">统计期间 {{ period.from || '—' }} ~ {{ period.to || '—' }}</span>
      · 项目 {{ effectiveProject || '全部' }}
      · 客户 {{ effectiveCustomer || '全部' }}
      · 供应商 {{ effectiveSupplier || '全部' }}
      · 行业 {{ effectiveIndustry || '全部' }}
      · 负责人 {{ effectiveOwner || '全部' }}
      · 核算状态 {{ stateLabel }}
      <span v-if="context.label"> · {{ context.label }}</span>
    </template>

    <div
      class="space-y-4"
      data-test="operating-drill-drawer"
    >
      <template v-if="level === 1">
        <div class="flex items-center justify-between rounded-[10px] border border-line p-3 text-[12.5px] text-ink-2">
          <span>指标：{{ metricTitle }}（{{ metric }}）</span>
          <span class="text-ink-3">下钻沿用当前统计期间与筛选，不重置为项目全周期</span>
        </div>

        <div class="rounded-[10px] border border-line p-4">
          <div class="mb-2 text-[12px] font-bold text-ink-3">
            项目月度对账明细（{{ ledgerRows.length }}）
          </div>
          <div
            v-for="r in ledgerRows"
            :key="`${r.month}|${r.proj}`"
            class="mt-1.5 flex flex-wrap items-center gap-x-3 gap-y-1 rounded-[8px] bg-panel-2 px-3 py-2 text-[12.5px] text-ink-2"
          >
            <span class="font-bold text-ink">{{ r.projectName || r.proj }}</span>
            <span>{{ r.month }}</span>
            <span>应收 {{ reconcileMoney(r.projectReceivable) }}</span>
            <span>开票 {{ reconcileMoney(r.ourInvoiced) }}</span>
            <span>回款 {{ reconcileMoney(r.customerReceived) }}</span>
            <span>供应商应付 {{ reconcileMoney(r.supplierPayable) }}</span>
            <span>待结算 {{ reconcileMoney(r.pendingTotal) }}</span>
            <span>供应商实付 {{ reconcileMoney(r.supplierPaid) }}</span>
            <span>其他应付 {{ reconcileMoney(r.otherPayable) }}</span>
            <span>项目应付 {{ reconcileMoney(r.projectPayable) }}</span>
            <span>内部基地成本 {{ reconcileMoney(r.internalBaseCost) }}</span>
            <span>差额 {{ reconcileMoney(r.dualDiff) }}</span>
            <span>结余 {{ reconcileMoney(r.projectBalance) }}</span>
            <button
              class="btn xs ml-auto"
              type="button"
              data-test="drill-source-open"
              @click="openSource(r.proj, r.month, r.projectName)"
            >
              查看原单
            </button>
          </div>
          <div
            v-if="BOOT_ERRORS.reconcile"
            class="mt-1 text-[12.5px] text-warn"
          >
            {{ BOOT_ERRORS.reconcile }}
          </div>
          <div
            v-if="!ledgerRows.length && !BOOT_ERRORS.reconcile"
            class="text-[12.5px] text-ink-3"
          >
            当前期间与筛选下无对账明细行
          </div>
        </div>

        <div class="rounded-[10px] border border-line p-4">
          <div class="mb-2 text-[12px] font-bold text-ink-3">
            供应商应付 / 实付明细（{{ payableRows.length }}）
          </div>
          <div
            v-for="p in payableRows"
            :key="`${p.month}|${p.proj}|${p.sup}`"
            class="mt-1.5 flex flex-wrap items-center gap-x-3 gap-y-1 rounded-[8px] bg-panel-2 px-3 py-2 text-[12.5px] text-ink-2"
          >
            <span class="font-bold text-ink">{{ p.projectName || p.proj }}</span>
            <span>{{ p.month }}</span>
            <span>供应商 {{ p.supplierName || p.sup }}</span>
            <span>应付 {{ operatingMoney(p.settledPayable) }}</span>
            <span>待结算 {{ operatingMoney(p.pendingTotal) }}</span>
            <span>项目实付 {{ operatingMoney(p.supplierPaid) }}</span>
            <span>未付清 {{ operatingMoney(p.projectUnsettled) }}</span>
            <button
              v-if="p.month && p.proj"
              class="btn xs ml-auto"
              type="button"
              data-test="drill-payable-source-open"
              @click="openSource(p.proj, p.month, p.projectName)"
            >
              查看原单
            </button>
          </div>
          <div
            v-if="!payableRows.length"
            class="text-[12.5px] text-ink-3"
          >
            当前期间与筛选下无供应商应付明细
          </div>
        </div>

        <div class="rounded-[10px] border border-line p-4">
          <div class="mb-2 text-[12px] font-bold text-ink-3">
            直接费用明细（{{ expenseRows.length }}）
          </div>
          <div
            v-for="e in expenseRows"
            :key="e.id"
            class="mt-1.5 rounded-[8px] bg-panel-2 px-3 py-2 text-[12.5px] text-ink-2"
          >
            <div>
              {{ e.project || '—' }} · 归属月 {{ e.attributionMonth || '—' }} · 类别 {{ e.kindCode || e.kind }}
              · 金额 {{ operatingMoney(e.amount) }} · 发生日 {{ e.occurredOn || '—' }}
              · 实付 {{ operatingMoney(e.paidAmount) }}（{{ e.paidOn || '—' }}）· {{ e.remark || '—' }}
            </div>
            <div
              v-for="v in e.vouchers"
              :key="`${e.id}|${v.type}|${v.ref}`"
              class="pl-2 text-ink-3"
            >
              凭证 {{ v.typeText || v.type }} {{ v.ref }} · {{ operatingMoney(v.amount) }}
            </div>
          </div>
          <div
            v-if="!expenseRows.length"
            class="text-[12.5px] text-ink-3"
          >
            当前期间与筛选下无直接费用
          </div>
          <RouterLink
            :to="`/cost?project=${encodeURIComponent(effectiveProject || '')}`"
            class="mt-2 inline-flex items-center gap-1 text-[12px] text-accent"
          >
            前往成本管理 <ExternalLink class="h-3 w-3" />
          </RouterLink>
        </div>

        <div class="rounded-[10px] border border-line p-4">
          <div class="mb-2 text-[12px] font-bold text-ink-3">
            报销单明细（{{ reimRows.length }}）
          </div>
          <div
            v-for="r in reimRows"
            :key="r.id"
            class="mt-1.5 rounded-[8px] bg-panel-2 px-3 py-2 text-[12.5px] text-ink-2"
          >
            单号 {{ r.id }} · {{ r.projName || r.proj || '—' }} · 报销人 {{ r.person || '—' }}
            · 归属月 {{ r.attributionMonth || r.month || '—' }} · 发生日 {{ r.occurredOn || '—' }}
            · 金额 {{ operatingMoney(String(r.amount ?? '')) }} · 状态 {{ r.state || '—' }}
            · 实付日 {{ r.payAt || '—' }} · 附件 {{ (r.invFiles || []).length }}
          </div>
          <div
            v-if="!reimRows.length"
            class="text-[12.5px] text-ink-3"
          >
            当前期间与筛选下无报销单
          </div>
          <RouterLink
            to="/reim"
            class="mt-2 inline-flex items-center gap-1 text-[12px] text-accent"
          >
            前往报销管理 <ExternalLink class="h-3 w-3" />
          </RouterLink>
        </div>
      </template>

      <template v-else>
        <div class="flex items-center gap-2">
          <button
            class="btn ghost xs"
            type="button"
            data-test="drill-back"
            @click="backToLevel1"
          >
            <ArrowLeft class="h-3.5 w-3.5" />返回明细
          </button>
          <span class="text-[12.5px] text-ink-3">
            项目 {{ sourceProj }} · 月份 {{ sourceMonth }} · 数据源项目月度对账下钻
          </span>
          <RouterLink
            :to="`/reconcile?month=${encodeURIComponent(sourceMonth)}&project=${encodeURIComponent(sourceProj)}`"
            class="ml-auto inline-flex items-center gap-1 text-[12px] text-accent"
          >
            在对账台账中查看 <ExternalLink class="h-3 w-3" />
          </RouterLink>
        </div>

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

        <template v-if="detail">
          <div
            v-if="!detail.customerVisible"
            class="rounded-[10px] border border-line px-4 py-3 text-[12.5px] text-ink-3"
          >
            当前身份无权查看客户侧结算与回款，来源仅展示执行侧单据
          </div>

          <div
            v-if="detail.customerVisible && detail.settlement"
            class="rounded-[10px] border border-line p-4"
          >
            <div class="mb-2 text-[12px] font-bold text-ink-3">
              客户结算期与计价依据
            </div>
            <div class="text-[13px] text-ink">
              合计 {{ detail.settlement.total || '0.00' }} · 状态 {{ detail.settlement.state || '—' }}
            </div>
            <div
              v-for="(p, i) in (detail.settlement.periods ?? [])"
              :key="p.id || i"
              class="mt-2 rounded-[8px] bg-panel-2 p-3 text-[12.5px] text-ink-2"
            >
              归属月 {{ p.attributionMonth || '—' }} · 周期 {{ p.startOn || '待核实' }} ~ {{ p.endOn || '待核实' }}
              · 金额 {{ reconcileMoney(p.amount) }}
              <span
                v-if="p.needsVerify"
                class="badge warn ml-1"
              >待核实</span>
            </div>
          </div>

          <div
            v-if="detail.invoices"
            class="rounded-[10px] border border-line p-4"
          >
            <div class="mb-2 text-[12px] font-bold text-ink-3">
              销项发票（{{ detail.invoices.count ?? 0 }} 张 · 合计 {{ detail.invoices.total || '0.00' }}）
            </div>
            <div
              v-for="(inv, i) in (detail.invoices.items ?? [])"
              :key="inv.id || i"
              class="mt-1.5 text-[12.5px] text-ink-2"
            >
              发票 {{ inv.no || '—' }} · 开票日 {{ inv.issuedOn || '待核实' }} · 价税合计 {{ reconcileMoney(inv.amountIncl) }}
              · 状态 {{ inv.payState || '—' }} · 应收单 {{ inv.receivableCode || '—' }}
              · 到账日 {{ inv.receivedOn || '待核实' }}
            </div>
            <div
              v-if="!(detail.invoices.items ?? []).length"
              class="text-[12.5px] text-ink-3"
            >
              当期无销项发票
            </div>
          </div>

          <div
            v-if="detail.customerVisible && detail.receivables"
            class="rounded-[10px] border border-line p-4"
          >
            <div class="mb-2 text-[12px] font-bold text-ink-3">
              应收单与回款记录
            </div>
            <div
              v-for="(ar, i) in (detail.receivables.items ?? [])"
              :key="ar.id || i"
              class="mt-1 text-[12.5px] text-ink-2"
            >
              应收单 {{ ar.code || '—' }} · 发票 {{ ar.invoiceNo || '—' }} · 金额 {{ reconcileMoney(ar.amount) }}
              · 状态 {{ ar.state || '—' }} · 到期 {{ ar.dueOn || '—' }} · 到账 {{ ar.receivedOn || '待核实' }}
            </div>
            <div
              v-for="(rc, i) in (detail.receivables.receipts ?? [])"
              :key="rc.id || i"
              class="mt-1 text-[12.5px] text-ink-2"
            >
              回款 {{ rc.receivableCode || '—' }} · {{ reconcileMoney(rc.amount) }} · 到账日 {{ rc.receivedOn || '待核实' }}
              · 归月 {{ rc.receivedMonth || '—' }} · 操作人 {{ rc.operatorName || '—' }}
            </div>
            <div
              v-if="!(detail.receivables.items ?? []).length && !(detail.receivables.receipts ?? []).length"
              class="text-[12.5px] text-ink-3"
            >
              当期无应收单与回款记录
            </div>
          </div>

          <div class="rounded-[10px] border border-line p-4">
            <div class="mb-2 text-[12px] font-bold text-ink-3">
              供应商结算申请 / 结算单 / 付款流水
            </div>
            <div
              v-for="(ap, i) in (detail.supplier.applies ?? [])"
              :key="ap.id || i"
              class="mt-1.5 text-[12.5px] text-ink-2"
            >
              结算申请 {{ ap.id || '—' }} · {{ ap.supplierName || '—' }}（{{ ap.sup || '—' }}）
              · 归属月 {{ ap.period || '—' }} · 状态 {{ ap.state || '—' }} · 金额 {{ reconcileMoney(ap.amount) }}
            </div>
            <div
              v-for="(bill, i) in (detail.supplier.bills ?? [])"
              :key="`bill-${bill.id || i}`"
              class="mt-1.5 text-[12.5px] text-ink-2"
            >
              结算单 {{ bill.id || '—' }} · 状态 {{ bill.state || '—' }} · 金额 {{ reconcileMoney(bill.amount) }}
              · 截至月末已付 {{ reconcileMoney(bill.paidAsOf) }} · 未付余额 {{ reconcileMoney(bill.unpaidBalance) }}
              <div
                v-for="(pay, pi) in (bill.payments ?? [])"
                :key="pi"
                class="pl-2 text-ink-3"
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
              v-if="!(detail.supplier.applies ?? []).length && !(detail.supplier.bills ?? []).length"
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
              基地内部结算（{{ detail.internalBaseSettlements.length }} 基地 · 合计 {{ reconcileMoney(detail.row.internalBaseCost) }}）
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

          <div
            v-if="bankRows.length"
            class="rounded-[10px] border border-line p-4"
          >
            <div class="mb-2 text-[12px] font-bold text-ink-3">
              银行流水（{{ bankRows.length }}）
            </div>
            <div
              v-for="f in bankRows"
              :key="f.id"
              class="mt-1 text-[12.5px] text-ink-2"
            >
              {{ f.date }} · {{ f.dir }} · {{ operatingMoney(String(f.amount ?? '')) }} · 对方 {{ f.payer || '—' }}
              · 摘要 {{ f.summary || '—' }} · 状态 {{ f.state || '—' }}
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
              <span class="text-ink-3">{{ timelineOccurredText(t) }}</span>
              · {{ timelineDocText(t) }} · {{ t.kindText || t.kind || '—' }}
              · {{ t.actionText || t.action || '—' }} · 操作人 {{ t.actorName || '—' }}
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
      </template>
    </div>
  </Drawer>
</template>
