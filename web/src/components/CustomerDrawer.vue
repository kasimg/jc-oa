<script setup lang="ts">
// 客户新增/编辑抽屉 — 对照 docs/shots/sync/sync-ref-customer-new.png / -customer-edit.png
// 职责边界(D-cust 接线后): 本组件只管表单与即时校验; 落库/唯一性/留痕/两轨切换全在 @/data/customers
// 校验: 名称与代号必填(唯一性由数据层与后端判); 商务负责人恒必填(后端 CUS-0011 同闸双侧,
// 2026-10-28 口径收紧: 缺商务负责人=业务错误, 离职交接=「换成接手人」而非清空, 原 Q13=B 编辑可清空定案作废);
// 开票信息成组(填了任一项则抬头+税号必填, 且只复查改动过的行)
// 0924-01: 单值 对接人/联系电话 两栏去掉了 —— 存量值原样留在行上, 不在这里抹(数据层 normalize 也不带这两键);
// 2026-12-07 起另设「对接人（可留空）」姓名名单 (只记姓名, 保存按整单名单落)
import { computed, nextTick, reactive, ref, shallowRef, watch } from 'vue'
import { getActivePinia } from 'pinia'
import { Check, Plus, Trash2, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaSelect from '@/components/OaSelect.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { emptyCustomerInvoice, saveCustomer, type CustContact, type CustInvoice, type Customer } from '@/data/customers'
import { appendDictValue, findDictRow } from '@/data/system'
import { ensurePersonBoot } from '@/data/personSource'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'
import { custBizOptions, custBizOwners } from '@/biz/people'
import { dictLabels } from '@/biz/dict'
import { isAcctNo, isInvoiceTel, isUscc } from '@/biz/validators'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{ open: boolean; customer: Customer | null }>()
const emit = defineEmits<{ close: []; saved: [] }>()

type SimpleKey = 'name' | 'code' | 'short' | 'status' | 'note'
type Form = { [K in SimpleKey]: string } & { industries: string[]; bizOwners: string[]; contacts: ContactRow[]; invoices: InvoiceRow[] }

/** 开票行带前端专用 uid: 列表用 index 当 key 时, 中间删行会让输入框串行(评审 L78 债) */
type InvoiceRow = CustInvoice & { uid: number }

/** 对接人行同款 uid: 删中间一行不让后行输入框串行; id 是后端行号 (空串 = 新增), 出表单只剥 uid */
type ContactRow = CustContact & { uid: number }

let uidSeq = 0
function nextUid(): number {
  uidSeq += 1
  return uidSeq
}

function blankInvoice(): InvoiceRow {
  return { ...emptyCustomerInvoice(), uid: nextUid() }
}

function blankContact(): ContactRow {
  return { id: '', name: '', uid: nextUid() }
}

/** uid 只在表单里活着, 出表单(送后端/落库)前剥掉 */
function toInvoice(r: InvoiceRow): CustInvoice {
  return { title: r.title, taxNo: r.taxNo, tel: r.tel, bank: r.bank, acct: r.acct, addr: r.addr, mail: r.mail }
}

const form = reactive<Form>({
  name: '', code: '', short: '', status: '启用', note: '',
  industries: [],
  bizOwners: [],
  contacts: [blankContact()],
  invoices: [blankInvoice()],
})
const { isDirty } = useFormDirty(form, () => props.open)
const fieldErr = ref('')
const contactErr = ref('')
const invoiceErr = ref('')
const secBasicOpen = ref(true)
const secContactOpen = ref(true)
const secInvoiceOpen = ref(true)
const footerErr = computed(() => {
  if (fieldErr.value === 'req') {
    if (!form.name.trim()) return '请填写客户名称'
    if (!form.code.trim()) return '请填写客户代号'
  }
  if (fieldErr.value === 'biz' && !form.bizOwners.length) return '请选择商务负责人'
  if (contactErr.value) return contactErr.value
  if (invoiceErr.value) return invoiceErr.value
  return ''
})
const basicErrCount = computed(() => {
  let n = 0
  if (fieldErr.value === 'req' && !form.name.trim()) n += 1
  if (fieldErr.value === 'req' && !form.code.trim()) n += 1
  if (fieldErr.value === 'biz' && !form.bizOwners.length) n += 1
  return n
})
const contactErrCount = computed(() => (contactErr.value ? 1 : 0))
const invoiceErrCount = computed(() => (invoiceErr.value ? 1 : 0))
const nameInp = ref<HTMLInputElement | null>(null)
const codeInp = ref<HTMLInputElement | null>(null)
const bizPick = shallowRef<InstanceType<typeof MultiSelect> | null>(null)
const saving = ref(false)
// 打开时的开票行快照: 成组校验只针对被改动的行(原站存量数据本身就有「只有抬头」的, 不该挡住编辑其他字段)
let origInvoices: InvoiceRow[] = [blankInvoice()]

watch(() => [props.open, props.customer] as const, () => {
  if (!props.open) return
  // bizOpts 池 2026-11-07 起吃 PERSON_ACCOUNTS (personSource 无模块自挂, 打开即拉兜水; 单飞幂等)
  void ensurePersonBoot().catch(() => {})
  fieldErr.value = ''
  contactErr.value = ''
  invoiceErr.value = ''
  secBasicOpen.value = true
  secContactOpen.value = true
  secInvoiceOpen.value = true
  const c = props.customer
  const contacts = c && c.contacts.length
    ? c.contacts.map((x) => ({ ...x, uid: nextUid() }))
    : [blankContact()]
  const invoices = c && c.invoices.length
    ? c.invoices.map((i) => ({ ...i, uid: nextUid() }))
    : [blankInvoice()]
  origInvoices = invoices.map((i) => ({ ...i }))
  Object.assign(form, {
    name: c?.name ?? '', code: c?.code ?? '', short: c?.short ?? '',
    industries: [...(c?.industry ?? [])],
    bizOwners: [...custBizOwners(c)],
    status: c?.status ?? '启用', note: c?.note ?? '',
    contacts,
    invoices,
  })
})

/** 简称留空时保存会补成客户名称 (0924-01) —— placeholder 当面把这条默认值说清楚 */
const shortPh = computed(() => {
  const n = form.name.trim()
  return n ? `不填默认为「${n}」` : '不填默认为客户名称'
})

/** 商务负责人候选 —— UI5 (2026-10-15) 口径放开: 全员可选, 池 = directory 全员, 判据单源在 biz/people */
const bizOpts = computed(() => custBizOptions(form.bizOwners))

/** 行业选项现读字典轨 (CT4): mock 轨=种子行, API 轨=bootstrap 回灌覆写后的同一行; 就地新增后 reactive 直达重算 */
const industryOpts = computed(() => dictLabels(findDictRow('industry')))

/** 行业多选 chips: 点一下切换选中 (R01 同步, 原站单选下拉已废) */
function toggleIndustry(tag: string): void {
  const at = form.industries.indexOf(tag)
  if (at >= 0) form.industries.splice(at, 1)
  else form.industries.push(tag)
}

// 快捷新增行业 (权限闸照 DictQuickAdd): 无字典权限不注入 act = 面板不渲染新增入口;
// 写走 submitWithToast 回执, 成功后把新词面选进表单
const auth = getActivePinia() ? useAuthStore() : null
const canAddDict = computed(() => auth?.hasAnyPoint([PT['dict.add'], PT['dict']]) === true)
const industryQuickAdd = computed(() => (canAddDict.value
  ? {
      act: async (q: string): Promise<void> => {
        await submitWithToast(async () => {
          await appendDictValue('industry', q)
          toggleIndustry(q)
        }, `已添加「${q}」`)
      },
    }
  : undefined))

const filled = (i: CustInvoice): boolean => Object.values(i).some((v) => typeof v === 'string' && v.trim() !== '')

// 客户状态固定两档 (2026-11-05 统一刀换装), 词面照原 select
const statusOpts = ['启用', '停用']

async function save(): Promise<void> {
  if (saving.value) return
  const name = form.name.trim()
  const code = form.code.trim()
  contactErr.value = ''
  invoiceErr.value = ''
  // 必填落字段旁红字 + 折叠卡头红标 + 底栏 #footer-hint + 自动展开聚焦首错 (不重复弹 toast)
  fieldErr.value = !name || !code ? 'req' : (!form.bizOwners.length ? 'biz' : '')
  if (fieldErr.value) {
    secBasicOpen.value = true
    nextTick(() => {
      if (fieldErr.value === 'biz') bizPick.value?.focus()
      else if (!name) nameInp.value?.focus()
      else codeInp.value?.focus()
    })
    return
  }
  // 对接人: trim 后同名即拦 (后端部分唯一索引兜底, 这里先给人话); 空白行忽略
  const contactNames = form.contacts.map((r) => r.name.trim()).filter(Boolean)
  if (new Set(contactNames).size !== contactNames.length) {
    contactErr.value = '对接人不能重名'
    secContactOpen.value = true
    return
  }
  const touchedIncomplete = form.invoices.some((inv) => {
    const o = origInvoices.find((x) => x.uid === inv.uid)
    if (o && JSON.stringify(toInvoice(o)) === JSON.stringify(toInvoice(inv))) return false // 未改动的存量行不复查
    return filled(inv) && (!inv.title.trim() || !inv.taxNo.trim())
  })
  if (touchedIncomplete) {
    invoiceErr.value = '开票信息可留空，填了就要「发票抬头 + 纳税人识别号」齐全'
    secInvoiceOpen.value = true
    return
  }
  // 格式闸 (CUS-0012 前置): 同改动行口径, 文案与后端兜底闸逐字同源
  const touchedBadFormat = form.invoices.some((inv) => {
    const o = origInvoices.find((x) => x.uid === inv.uid)
    if (o && JSON.stringify(toInvoice(o)) === JSON.stringify(toInvoice(inv))) return false
    if (!filled(inv)) return false
    return (inv.taxNo.trim() !== '' && !isUscc(inv.taxNo.trim()))
      || (inv.acct.trim() !== '' && !isAcctNo(inv.acct.trim()))
      || (inv.tel.trim() !== '' && !isInvoiceTel(inv.tel.trim()))
  })
  if (touchedBadFormat) {
    invoiceErr.value = '开票信息格式不对：税号须为 18 位统一社会信用代码，银行账号须为 9-25 位数字，开票电话须为 5-20 位数字或横线'
    secInvoiceOpen.value = true
    return
  }
  saving.value = true
  // 唯一性、留痕、两轨分流都在数据层: mock 轨同步改数组, API 轨等后端返回行再回灌; 失败经门面必响
  const ok = await submitWithToast(() => saveCustomer({
    id: props.customer?.id ?? '',
    name,
    code,
    short: form.short.trim(),
    industry: [...form.industries],
    bizOwners: [...form.bizOwners],
    contacts: form.contacts.map((r) => ({ id: r.id, name: r.name.trim() })).filter((c) => c.name),
    status: form.status as Customer['status'],
    note: form.note.trim(),
    invoices: form.invoices.map(toInvoice),
  }), '客户档案已保存')
  saving.value = false
  if (ok) emit('saved')
}
</script>

<template>
  <!-- 壳收编通用 Drawer (Z2f): 宽 860 / z-50 缺省 / 面板级滚动(壳原生) -->
  <Drawer
    v-if="open"
    :open="true"
    :title="customer ? '编辑客户' : '新增客户'"
    size="md"
    :dirty="isDirty"
    :busy="saving"
    @close="emit('close')"
  >
    <div class="space-y-2.5">
      <OaModalCard
        v-model:expanded="secBasicOpen"
        title="基础信息"
        desc="必填项已标 *"
        :error-count="basicErrCount"
      >
        <div class="grid grid-cols-1 gap-x-4 gap-y-3 sm:grid-cols-2">
          <OaFormField
            label="客户名称"
            required
            :error="fieldErr === 'req' && !form.name.trim() ? '必填' : ''"
          >
            <input
              ref="nameInp"
              v-model="form.name"
              class="inp h-9 w-full rounded-[9px] px-3 text-[13px]"
              placeholder="工商全称，系统内唯一"
            >
          </OaFormField>
          <OaFormField
            label="客户代号"
            required
            :error="fieldErr === 'req' && !form.code.trim() ? '必填' : ''"
          >
            <input
              ref="codeInp"
              v-model="form.code"
              class="inp h-9 w-full rounded-[9px] px-3 text-[13px]"
              placeholder="如 K1、星辰"
            >
          </OaFormField>
          <OaFormField label="客户简称">
            <input
              v-model="form.short"
              class="inp h-9 w-full rounded-[9px] px-3 text-[13px]"
              :placeholder="shortPh"
            >
          </OaFormField>
          <OaFormField
            v-if="customer"
            label="状态"
            required
          >
            <OaSelect
              v-model="form.status"
              class="w-full"
              size="md"
              :options="statusOpts"
            />
          </OaFormField>
          <OaFormField
            label="行业"
            span="full"
          >
            <MultiSelect
              v-model="form.industries"
              :options="industryOpts"
              class="w-full"
              placeholder="打字搜索行业，可多选"
              :quick-add="industryQuickAdd"
            />
          </OaFormField>
          <OaFormField
            label="商务负责人"
            required
            span="full"
            :error="fieldErr === 'biz' && !form.bizOwners.length ? '必填' : ''"
          >
            <MultiSelect
              ref="bizPick"
              v-model="form.bizOwners"
              :options="bizOpts"
              class="w-full"
              placeholder="打字搜索商务负责人"
              empty-text="没有可选的启用账号 —— 候选是绑定且启用的在册真人"
            />
          </OaFormField>
          <OaFormField
            label="备注"
            span="full"
          >
            <OaTextarea v-model="form.note" />
          </OaFormField>
        </div>
      </OaModalCard>

      <OaModalCard
        v-model:expanded="secContactOpen"
        title="对接人（可留空）"
        :error-count="contactErrCount"
      >
        <div class="space-y-3">
          <div
            v-for="(ct, n) in form.contacts"
            :key="ct.uid"
            class="flex items-end gap-3"
          >
            <OaFormField
              label="姓名"
              class="flex-1"
            >
              <input
                v-model="ct.name"
                class="inp h-9 w-full rounded-[9px] px-3 text-[13px]"
                placeholder="只记姓名"
              >
            </OaFormField>
            <button
              v-if="form.contacts.length > 1"
              class="flex h-9 cursor-pointer items-center gap-1 text-[12px] text-ink-3 hover:text-down"
              @click="form.contacts.splice(n, 1)"
            >
              <Trash2 class="h-[13px] w-[13px]" /> 删除
            </button>
          </div>
          <p
            v-if="contactErr"
            class="oa-field-error text-[11px] font-medium text-down"
          >
            {{ contactErr }}
          </p>
          <div>
            <button
              class="btn"
              @click="form.contacts.push(blankContact())"
            >
              <Plus class="h-[14px] w-[14px]" /> 再加一位对接人
            </button>
          </div>
        </div>
      </OaModalCard>

      <OaModalCard
        v-model:expanded="secInvoiceOpen"
        title="开票信息（1 对多，可留空）"
        :error-count="invoiceErrCount"
      >
        <div class="space-y-3">
          <div
            v-for="(inv, n) in form.invoices"
            :key="inv.uid"
            class="rounded-[9px] border border-line bg-page/55 p-3.5"
          >
            <div class="mb-3 flex items-center justify-between">
              <span class="text-[12.5px] font-bold text-ink">开票信息 {{ n + 1 }}</span>
              <button
                v-if="form.invoices.length > 1"
                class="flex cursor-pointer items-center gap-1 text-[12px] text-ink-3 hover:text-down"
                @click="form.invoices.splice(n, 1)"
              >
                <Trash2 class="h-[13px] w-[13px]" /> 删除
              </button>
            </div>
            <div class="grid grid-cols-1 gap-x-4 gap-y-3 sm:grid-cols-2">
              <OaFormField label="发票抬头">
                <input
                  v-model="inv.title"
                  class="inp h-9 w-full rounded-[9px] bg-panel px-3 text-[13px]"
                  placeholder="与营业执照一致"
                >
              </OaFormField>
              <OaFormField label="纳税人识别号">
                <input
                  v-model="inv.taxNo"
                  class="inp h-9 w-full rounded-[9px] bg-panel px-3 text-[13px]"
                  placeholder="18 位统一社会信用代码"
                >
              </OaFormField>
              <OaFormField label="开票电话">
                <input
                  v-model="inv.tel"
                  class="inp h-9 w-full rounded-[9px] bg-panel px-3 text-[13px]"
                  placeholder="5-20 位数字"
                >
              </OaFormField>
              <OaFormField label="开户行">
                <input
                  v-model="inv.bank"
                  class="inp h-9 w-full rounded-[9px] bg-panel px-3 text-[13px]"
                >
              </OaFormField>
              <OaFormField label="银行账号">
                <input
                  v-model="inv.acct"
                  class="inp h-9 w-full rounded-[9px] bg-panel px-3 text-[13px]"
                  placeholder="9-25 位数字"
                >
              </OaFormField>
              <OaFormField label="开票地址">
                <input
                  v-model="inv.addr"
                  class="inp h-9 w-full rounded-[9px] bg-panel px-3 text-[13px]"
                >
              </OaFormField>
              <OaFormField
                label="邮寄地址"
                span="full"
              >
                <input
                  v-model="inv.mail"
                  class="inp h-9 w-full rounded-[9px] bg-panel px-3 text-[13px]"
                  placeholder="纸质发票寄送地址"
                >
              </OaFormField>
            </div>
          </div>
          <p
            v-if="invoiceErr"
            class="oa-field-error text-[11px] font-medium text-down"
          >
            {{ invoiceErr }}
          </p>
          <div>
            <button
              class="btn"
              @click="form.invoices.push(blankInvoice())"
            >
              <Plus class="h-[14px] w-[14px]" /> 再加一条开票信息
            </button>
          </div>
        </div>
      </OaModalCard>
    </div>

    <template #footer>
      <div class="flex items-center justify-end gap-2">
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-[14px] w-[14px]" /> 取消
        </button>
        <button
          class="btn primary disabled:opacity-60"
          :disabled="saving"
          @click="save"
        >
          <Check class="h-[15px] w-[15px]" /> {{ saving ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
    <template
      v-if="footerErr"
      #footer-hint
    >
      <span class="font-medium text-down">{{ footerErr }}</span>
    </template>
  </Drawer>
</template>

<style scoped>
/* scoped 样式里 @apply 需 @reference, 这里直接用设计令牌 */
.lbl {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--color-ink-2);
}
</style>
