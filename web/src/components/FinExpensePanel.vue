<script setup lang="ts">
// 财务费用登记面板 (operating-accounts ticket 05, 成本管理页内嵌):
// 项目专项费用 / 待归属费用 / 公司公共费用分签独立列示; 财务可直接登记、确认承担方转项目或公共、
// 更正/退款/记实际收付/关联凭证; 写按钮只看后端权限点 (cost.edit 点)。
// shortcut: 费用面板不内置银行流水选择器, 流水核销在 /bank 页以费用单号核销; 银行页候选接入费用单时补交互。
import { computed, reactive, ref, shallowRef } from 'vue'
import { Plus } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useAuthStore } from '@/stores/auth'
import { submitWithToast } from '@/stores/toast'
import { useFormDirty } from '@/composables/useFormDirty'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { PT } from '@/permPoints'
import { EXPENSE_KINDS } from '@/biz/state-texts.gen'
import {
  APPROVAL_PROJECT_CANDIDATES, loadApprovalProjectCandidates,
} from '@/data/approvalCandidates'
import {
  EXPENSES, EXPENSES_API_ON, attributeExpense, correctExpense, ensureExpensesBoot, linkExpense,
  payExpense, refundExpense, resetExpensesBoot, saveExpense, type ExpenseRow,
} from '@/data/expenses'
import { money } from '@/utils/format'

type Mode = 'create' | 'attribute' | 'correct' | 'refund' | 'pay' | 'link'

const auth = useAuthStore()
const canEdit = computed(() => EXPENSES_API_ON && auth.hasPoint(PT['cost.edit']))
useKeepAliveRefresh(() => { resetExpensesBoot(); void ensureExpensesBoot() })

const kindTab = ref('')
const kindTabs = computed(() => [
  { value: '', label: '全部' },
  ...Object.entries(EXPENSE_KINDS).map(([value, label]) => ({ value, label })),
])
const rows = computed(() => kindTab.value
  ? EXPENSES.filter((r) => r.kindCode === kindTab.value)
  : EXPENSES)

const TITLES: Record<Mode, string> = {
  create: '登记费用', attribute: '归属调整', correct: '费用更正',
  refund: '费用退款', pay: '实际收付登记', link: '关联凭证',
}
const open = ref(false)
const mode = ref<Mode>('create')
const target = ref<ExpenseRow | null>(null)
const emptyForm = () => ({
  kind: 'project', project: '', attributionMonth: '', occurredOn: '', amount: '', category: '',
  payee: '', remark: '', paidOn: '', paidAmount: '', voucherType: 'invoice', voucherRef: '', note: '', reason: '',
})
const form = reactive(emptyForm())
const formErr = ref('')
const fErr = ref<Record<string, string>>({})
const { isDirty } = useFormDirty(() => ({ ...form, mode: mode.value, id: target.value?.id ?? '' }), () => open.value)

function clearErrs(): void {
  formErr.value = ''
  fErr.value = {}
}

function openCreate(): void {
  void loadApprovalProjectCandidates().catch(() => {})
  target.value = null
  mode.value = 'create'
  Object.assign(form, emptyForm())
  clearErrs()
  open.value = true
}

function openAction(m: Mode, row: ExpenseRow): void {
  void loadApprovalProjectCandidates().catch(() => {})
  target.value = row
  mode.value = m
  Object.assign(form, emptyForm(), {
    kind: row.kindCode, project: row.project, attributionMonth: row.attributionMonth,
    occurredOn: row.occurredOn, amount: row.amount, category: row.category, payee: row.payee,
    remark: row.remark, paidOn: row.paidOn, paidAmount: row.paidAmount,
  })
  clearErrs()
  open.value = true
}

function close(): void { open.value = false }

async function submit(): Promise<void> {
  clearErrs()
  const id = target.value?.id ?? ''
  if (mode.value === 'create') {
    if (form.kind === 'project' && !form.project) return submitFail('project', '请选择项目')
    if (!form.amount.trim()) return submitFail('amount', '请填写费用金额')
    const ok = await submitWithToast(() => saveExpense({
      kind: form.kind, project: form.kind === 'project' ? form.project : undefined,
      attributionMonth: form.attributionMonth, occurredOn: form.occurredOn, amount: form.amount,
      category: form.category, payee: form.payee, remark: form.remark, paidOn: form.paidOn,
      paidAmount: form.paidAmount,
    }), '费用已登记')
    if (ok) close()
    return
  }
  if (!id) return
  if (mode.value === 'attribute') {
    if (form.kind === 'project' && !form.project) return submitFail('project', '请选择目标项目')
    const ok = await submitWithToast(() => attributeExpense({
      id, kind: form.kind, project: form.kind === 'project' ? form.project : undefined,
      attributionMonth: form.attributionMonth, reason: form.reason,
    }), '费用归属已调整')
    if (ok) close()
    return
  }
  if (mode.value === 'correct') {
    if (!form.reason.trim()) return submitFail('reason', '更正须填写原因')
    const ok = await submitWithToast(() => correctExpense({
      id, amount: form.amount, occurredOn: form.occurredOn, category: form.category,
      payee: form.payee, remark: form.remark, reason: form.reason,
    }), '费用已更正')
    if (ok) close()
    return
  }
  if (mode.value === 'refund') {
    if (!form.reason.trim()) return submitFail('reason', '退款须填写原因')
    const ok = await submitWithToast(() => refundExpense({
      id, amount: form.amount, refundDate: form.occurredOn, reason: form.reason,
    }), '退款已登记')
    if (ok) close()
    return
  }
  if (mode.value === 'pay') {
    if (!form.paidOn.trim()) return submitFail('paidOn', '请选择实际收付日期')
    const ok = await submitWithToast(() => payExpense({
      id, paidOn: form.paidOn, paidAmount: form.paidAmount || undefined, reason: form.reason,
    }), '实际收付已登记')
    if (ok) close()
    return
  }
  if (!form.voucherRef.trim()) return submitFail('voucherRef', '请填写凭证引用')
  const ok = await submitWithToast(() => linkExpense({
    id, voucherType: form.voucherType, voucherRef: form.voucherRef, amount: form.amount || undefined,
    note: form.note,
  }), '凭证已关联')
  if (ok) close()
}

/** 前端格式/必填闸失败落字段下方 + #footer-hint (业务规则留给后端裁决) */
function submitFail(field: string, msg: string): void {
  fErr.value[field] = msg
  formErr.value = msg
}

const page = shallowRef(1)
const pageSize = shallowRef(20)
const cols: OaCol<ExpenseRow>[] = [
  { key: 'id', title: '单号', filterType: 'text', tdClass: 'font-mono' },
  { key: 'kind', title: '类别', filterType: 'enum' },
  { key: 'project', title: '项目', filterType: 'enum', text: (r) => (r.project ? `${r.project} · ${r.projName}` : '—'), filterValue: (r) => (r.project ? `${r.project} · ${r.projName}` : '') },
  { key: 'attributionMonth', title: '费用归属月', filterType: 'month', text: (r) => r.attributionMonth || '—', filterValue: (r) => r.attributionMonth || '' },
  { key: 'amount', title: '金额', num: true, strong: true, filterType: 'num', text: (r) => money(Number(r.amount)), filterValue: (r) => r.amount, sortValue: (r) => r.amount },
  { key: 'paid', title: '实际收付', filterType: 'text', text: (r) => (r.paidOn ? `${r.paidOn} · ${money(Number(r.paidAmount))}` : '—'), filterValue: (r) => (r.paidOn ? `${r.paidOn} · ${money(Number(r.paidAmount))}` : '') },
  { key: 'remark', title: '事由', filterType: 'text', text: (r) => r.remark || r.category || '—', filterValue: (r) => r.remark || r.category || '', tip: (r) => r.remark },
  { key: 'vouchers', title: '凭证/留痕', filterType: 'text', text: (r) => `${r.vouchers.length} / ${r.logs.length}` },
  {
    key: 'op', title: '操作', type: 'actions',
    acts: () => (canEdit.value ? [
      { k: 'attribute', t: '归属', icon: 'branch' },
      { k: 'correct', t: '更正', icon: 'pencil' },
      { k: 'refund', t: '退款', icon: 'undo' },
      { k: 'pay', t: '收付', icon: 'banknote' },
      { k: 'link', t: '凭证', icon: 'link' },
    ] : []),
  },
]
function onAct(r: ExpenseRow, k: string): void {
  openAction(k as Mode, r)
}
</script>

<template>
  <section class="card mt-4 px-[18px] py-4">
    <div class="flex flex-wrap items-center justify-between gap-2">
      <div>
        <div class="text-[15px] font-bold">
          费用登记与归属
        </div>
        <div class="mt-1 text-[12px] text-ink-3">
          项目专项费用计入对应项目其他应付；待归属与公司公共费用独立列示，不分摊到项目。
        </div>
      </div>
      <button
        v-if="canEdit"
        class="btn primary"
        @click="openCreate"
      >
        <Plus class="h-3.5 w-3.5" /> 登记费用
      </button>
    </div>

    <div class="mt-3 flex flex-wrap items-center gap-1 rounded-[8px] bg-panel-2 p-[3px] w-fit">
      <button
        v-for="t in kindTabs"
        :key="t.value"
        class="rounded-[6px] px-3 py-1 text-[12.5px] transition-colors"
        :class="kindTab === t.value ? 'bg-bg font-semibold text-ink shadow-sm' : 'text-ink-3 hover:text-ink'"
        @click="kindTab = t.value"
      >
        {{ t.label }}
      </button>
    </div>

    <OaTable
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      class="mt-3"
      :cols="cols"
      :rows="rows"
      :row-key="(r: ExpenseRow) => r.id"
      empty-text="暂无费用记录"
      @act="onAct"
    />

    <Drawer
      :open="open"
      size="sm"
      module="finance"
      :title="TITLES[mode]"
      :dirty="isDirty"
      @close="close"
    >
      <OaModalCard>
        <div class="flex flex-col gap-3 text-[12.5px]">
          <template v-if="mode === 'create' || mode === 'attribute'">
            <OaFormField label="费用类别">
              <select
                v-model="form.kind"
                class="inp h-9 w-full"
              >
                <option value="project">
                  {{ EXPENSE_KINDS.project }}
                </option>
                <option value="pending">
                  {{ EXPENSE_KINDS.pending }}
                </option>
                <option value="public">
                  {{ EXPENSE_KINDS.public }}
                </option>
              </select>
            </OaFormField>
            <OaFormField
              v-if="form.kind === 'project'"
              label="项目"
              required
              :error="fErr.project"
            >
              <select
                v-model="form.project"
                class="inp h-9 w-full"
              >
                <option value="">
                  请选择项目
                </option>
                <option
                  v-for="p in APPROVAL_PROJECT_CANDIDATES"
                  :key="p.id"
                  :value="p.id"
                >
                  {{ p.id }} · {{ p.name }}
                </option>
              </select>
            </OaFormField>
            <OaFormField label="费用归属月">
              <input
                v-model="form.attributionMonth"
                type="month"
                class="inp h-9 w-full"
              >
            </OaFormField>
          </template>
          <template v-if="mode === 'create'">
            <OaFormField label="发生日期">
              <input
                v-model="form.occurredOn"
                type="date"
                class="inp h-9 w-full"
              >
            </OaFormField>
            <OaFormField
              label="金额（元）"
              required
              :error="fErr.amount"
            >
              <input
                v-model="form.amount"
                class="inp h-9 w-full"
                inputmode="decimal"
              >
            </OaFormField>
            <OaFormField label="费用细类">
              <input
                v-model="form.category"
                class="inp h-9 w-full"
                placeholder="设备采购 / 软件服务等"
              >
            </OaFormField>
            <OaFormField label="对方/收款方">
              <input
                v-model="form.payee"
                class="inp h-9 w-full"
              >
            </OaFormField>
            <OaFormField label="事由">
              <input
                v-model="form.remark"
                class="inp h-9 w-full"
              >
            </OaFormField>
            <div class="grid grid-cols-2 gap-3">
              <OaFormField label="实际收付日">
                <input
                  v-model="form.paidOn"
                  type="date"
                  class="inp h-9 w-full"
                >
              </OaFormField>
              <OaFormField label="实际收付金额">
                <input
                  v-model="form.paidAmount"
                  class="inp h-9 w-full"
                  inputmode="decimal"
                >
              </OaFormField>
            </div>
          </template>
          <template v-if="mode === 'attribute'">
            <OaFormField label="变更原因">
              <input
                v-model="form.reason"
                class="inp h-9 w-full"
                placeholder="确认承担方 / 归属更正"
              >
            </OaFormField>
          </template>
          <template v-if="mode === 'correct'">
            <OaFormField label="金额（元）">
              <input
                v-model="form.amount"
                class="inp h-9 w-full"
                inputmode="decimal"
              >
            </OaFormField>
            <OaFormField label="发生日期">
              <input
                v-model="form.occurredOn"
                type="date"
                class="inp h-9 w-full"
              >
            </OaFormField>
            <OaFormField label="事由">
              <input
                v-model="form.remark"
                class="inp h-9 w-full"
              >
            </OaFormField>
            <OaFormField
              label="更正原因"
              required
              :error="fErr.reason"
            >
              <input
                v-model="form.reason"
                class="inp h-9 w-full"
              >
            </OaFormField>
          </template>
          <template v-if="mode === 'refund'">
            <OaFormField
              label="退款金额（元）"
              required
            >
              <input
                v-model="form.amount"
                class="inp h-9 w-full"
                inputmode="decimal"
              >
            </OaFormField>
            <OaFormField label="退款日期">
              <input
                v-model="form.occurredOn"
                type="date"
                class="inp h-9 w-full"
              >
            </OaFormField>
            <OaFormField
              label="退款原因"
              required
              :error="fErr.reason"
            >
              <input
                v-model="form.reason"
                class="inp h-9 w-full"
              >
            </OaFormField>
          </template>
          <template v-if="mode === 'pay'">
            <OaFormField
              label="实际收付日期"
              required
              :error="fErr.paidOn"
            >
              <input
                v-model="form.paidOn"
                type="date"
                class="inp h-9 w-full"
              >
            </OaFormField>
            <OaFormField label="实际收付金额（空=费用金额）">
              <input
                v-model="form.paidAmount"
                class="inp h-9 w-full"
                inputmode="decimal"
              >
            </OaFormField>
            <OaFormField label="说明">
              <input
                v-model="form.reason"
                class="inp h-9 w-full"
              >
            </OaFormField>
          </template>
          <template v-if="mode === 'link'">
            <OaFormField label="凭证类型">
              <select
                v-model="form.voucherType"
                class="inp h-9 w-full"
              >
                <option value="invoice">
                  发票
                </option>
                <option value="reim">
                  项目报销单
                </option>
                <option value="other">
                  其他补充凭证
                </option>
              </select>
            </OaFormField>
            <OaFormField
              label="凭证引用"
              required
              :error="fErr.voucherRef"
            >
              <input
                v-model="form.voucherRef"
                class="inp h-9 w-full"
                placeholder="发票号 / 报销单号 / 凭证说明"
              >
            </OaFormField>
            <OaFormField label="金额（可选）">
              <input
                v-model="form.amount"
                class="inp h-9 w-full"
                inputmode="decimal"
              >
            </OaFormField>
            <OaFormField label="备注">
              <input
                v-model="form.note"
                class="inp h-9 w-full"
              >
            </OaFormField>
          </template>
        </div>
      </OaModalCard>
      <template
        v-if="formErr"
        #footer-hint
      >
        <span class="text-down">{{ formErr }}</span>
      </template>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="close"
          >
            取消
          </button>
          <button
            class="btn primary"
            @click="submit"
          >
            保存
          </button>
        </div>
      </template>
    </Drawer>
  </section>
</template>
