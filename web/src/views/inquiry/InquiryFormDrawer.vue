<script setup lang="ts">
// 询报价记录新建/编辑/查看抽屉 (coding-write-modal 配方): Drawer + useFormDirty + useResetOnOpen +
// submitWithToast; 校验先行, 查库/状态机仍归服务端. 客户可选已有档案或潜在客户名称;
// 高频计价条件分项录入, 原始备注/附件保留原文与凭证; 编辑改价或业务时间须填变更原因.
// 只读角色 (如财务无写点) 复用本抽屉查看详情: readOnly 时整表禁编且不落保存钮.
import { computed, reactive, shallowRef } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaFormField from '@/components/OaFormField.vue'
import AttachPicker from '@/components/AttachPicker.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import type { AttachFile } from '@/biz/attach'
import {
  INQUIRY_ATTACH_MAX, INQUIRY_CONDITION_MAX, INQUIRY_RAW_NOTE_MAX, inquiryProjectText,
} from '@/biz/inquiry'
import { CUSTOMERS, ensureCustomersBoot } from '@/data/customers'
import {
  INQUIRY_API_ON, inquiryAttachInputs, saveInquiry,
  type InquiryAttach, type InquiryCondition, type InquiryRow,
} from '@/data/inquiries'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { submitWithToast } from '@/stores/toast'
import { todayText } from '@/utils/format'

const props = defineProps<{ row?: InquiryRow | null; readOnly?: boolean }>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })

interface FormState {
  customerId: string
  customerName: string
  bizDate: string
  stage: string
  dataType: string
  unit: string
  queue: string
  quotePrice: string
  quoteAmount: string
  conditions: InquiryCondition[]
  rawNote: string
  attachments: AttachFile[]
  source: string
  reason: string
}

function freshForm(): FormState {
  return {
    customerId: '', customerName: '', bizDate: todayText(), stage: '', dataType: '', unit: '',
    queue: '', quotePrice: '', quoteAmount: '', conditions: [], rawNote: '', attachments: [],
    source: '询报价记录', reason: '',
  }
}

const form = reactive<FormState>(freshForm())
const err = shallowRef('')
const busy = shallowRef(false)
const { isDirty } = useFormDirty(form, open)

const isEdit = computed(() => Boolean(props.row))
const title = computed(() => (props.readOnly
  ? '询报价记录详情'
  : isEdit.value ? '编辑询报价记录' : '新建询报价记录'))
const customerOptions = computed(() => CUSTOMERS.map((c) => ({ v: c.id, t: c.name })))

function attachFilesOf(attachments: InquiryAttach[]): AttachFile[] {
  return attachments
    .filter((a) => a.path)
    .map((a) => ({ id: a.id, name: a.name, size: a.size ?? 0, type: a.type, path: a.path, at: '', by: '' }))
}

useResetOnOpen(open, () => {
  Object.assign(form, freshForm())
  err.value = ''
  const row = props.row
  if (row) {
    Object.assign(form, {
      customerId: row.customerId,
      customerName: row.customerName,
      bizDate: row.bizDate,
      stage: row.stage,
      dataType: row.dataType,
      unit: row.unit,
      queue: row.queue,
      quotePrice: row.quotePrice,
      quoteAmount: row.quoteAmount,
      conditions: row.conditions.map((c) => ({ ...c })),
      rawNote: row.rawNote,
      attachments: attachFilesOf(row.attachments),
      source: row.source || '询报价记录',
      reason: '',
    })
  }
  void ensureCustomersBoot().catch(() => {})
})

function onCustomerPick(v: string): void {
  form.customerId = v
  const hit = CUSTOMERS.find((c) => c.id === v)
  if (hit) form.customerName = hit.name
}

function addCondition(): void {
  if (form.conditions.length >= INQUIRY_CONDITION_MAX) {
    err.value = `计价条件最多 ${INQUIRY_CONDITION_MAX} 条`
    return
  }
  form.conditions.push({ name: '', value: '' })
}

function removeCondition(idx: number): void {
  form.conditions.splice(idx, 1)
}

function moneyError(value: string, label: string): string {
  const text = value.trim()
  if (!text) return ''
  const n = Number(text)
  if (!Number.isFinite(n)) return `${label}须为数字`
  if (n < 0) return `${label}不能为负数`
  return ''
}

function changedSensitive(row: InquiryRow | null | undefined): boolean {
  if (!row) return false
  return Number(row.quotePrice || 0) !== Number(form.quotePrice.trim() || 0)
    || Number(row.quoteAmount || 0) !== Number(form.quoteAmount.trim() || 0)
    || row.bizDate !== form.bizDate.trim()
}

function validate(): string {
  if (!form.customerName.trim()) return '请填写客户名称或选择客户档案'
  if (!form.bizDate.trim()) return '请选择业务时间'
  if (!form.dataType.trim()) return '请填写数据类型'
  if (!form.unit.trim()) return '请填写计价单位'
  if (!form.quotePrice.trim() && !form.quoteAmount.trim()) return '请至少填写报价单价或报价金额'
  const priceErr = moneyError(form.quotePrice, '报价单价') || moneyError(form.quoteAmount, '报价金额')
  if (priceErr) return priceErr
  const bad = form.conditions.find((c) => !c.name.trim() && c.value.trim())
  if (bad) return '计价条件名称不能为空'
  if (isEdit.value && changedSensitive(props.row) && !form.reason.trim()) {
    return '修改报价单价、报价金额或业务时间须填写变更原因'
  }
  return ''
}

async function save(): Promise<void> {
  if (busy.value) return
  const msg = validate()
  if (msg) {
    err.value = msg
    return
  }
  err.value = ''
  busy.value = true
  const ok = await submitWithToast(
    () => saveInquiry({
      id: props.row?.id ?? '',
      customerId: form.customerId,
      customerName: form.customerName.trim(),
      bizDate: form.bizDate.trim(),
      stage: form.stage.trim(),
      dataType: form.dataType.trim(),
      unit: form.unit.trim(),
      queue: form.queue.trim(),
      quotePrice: form.quotePrice.trim(),
      quoteAmount: form.quoteAmount.trim(),
      conditions: form.conditions.filter((c) => c.name.trim() || c.value.trim()),
      rawNote: form.rawNote.trim(),
      attachments: inquiryAttachInputs(form.attachments),
      source: form.source.trim(),
      reason: form.reason.trim(),
    }),
    isEdit.value ? '询报价记录已保存' : '询报价记录已创建',
  )
  busy.value = false
  if (ok) {
    emit('saved')
    open.value = false
  }
}
</script>

<template>
  <Drawer
    :open="open"
    :title="title"
    :dirty="isDirty"
    :busy="busy"
    size="md"
    @close="open = false"
  >
    <template #subtitle>
      {{ readOnly ? '只读查看（当前账号无询报价编辑权限）' : '立项前即可登记；成交后可在列表按项目编号关联项目，未成交记录长期保留' }}
    </template>
    <div class="space-y-2.5">
      <div
        v-if="readOnly && row"
        class="grid grid-cols-2 gap-2 rounded-[10px] border border-accent/25 bg-accent/[0.05] px-3.5 py-2.5 text-[12.5px]"
      >
        <div>
          <span class="text-ink-3">单号：</span>
          <span class="font-semibold text-ink">{{ row.code }}</span>
        </div>
        <div>
          <span class="text-ink-3">状态：</span>
          <span class="font-semibold text-ink">{{ row.statusText }}</span>
        </div>
        <div class="col-span-2">
          <span class="text-ink-3">关联项目：</span>
          {{ inquiryProjectText(row) }}
        </div>
        <div
          v-if="row.lostReason"
          class="col-span-2"
        >
          <span class="text-ink-3">未成交原因：</span>
          {{ row.lostReason }}
        </div>
      </div>

      <OaModalCard title="基础信息">
        <div class="grid grid-cols-1 gap-x-4 gap-y-3 sm:grid-cols-2">
          <OaFormField label="客户档案">
            <OaSelect
              :model-value="form.customerId"
              class="w-full"
              size="md"
              :disabled="readOnly"
              :options="customerOptions"
              placeholder="选择已有客户（可留空按潜在客户登记）"
              @update:model-value="onCustomerPick"
            />
          </OaFormField>
          <OaFormField
            label="客户 / 潜在客户名称"
            required
          >
            <input
              v-model="form.customerName"
              class="inp h-9 w-full text-[13px]"
              maxlength="200"
              :disabled="readOnly"
              placeholder="客户全称或潜在客户名称"
            >
          </OaFormField>
        </div>
        <div class="mt-3 grid grid-cols-1 gap-x-4 gap-y-3 sm:grid-cols-3">
          <OaFormField
            label="业务时间"
            required
          >
            <OaDateField
              v-model="form.bizDate"
              class="h-9 w-full text-[13px]"
              :disabled="readOnly"
            />
          </OaFormField>
          <OaFormField label="环节">
            <input
              v-model="form.stage"
              class="inp h-9 w-full text-[13px]"
              maxlength="100"
              :disabled="readOnly"
              placeholder="如 标注 / 质检"
            >
          </OaFormField>
          <OaFormField label="队列">
            <input
              v-model="form.queue"
              class="inp h-9 w-full text-[13px]"
              maxlength="100"
              :disabled="readOnly"
              placeholder="如 Q-01"
            >
          </OaFormField>
        </div>
      </OaModalCard>

      <OaModalCard title="计价与条件">
        <div class="grid grid-cols-1 gap-x-4 gap-y-3 sm:grid-cols-2">
          <OaFormField
            label="数据类型"
            required
          >
            <input
              v-model="form.dataType"
              class="inp h-9 w-full text-[13px]"
              maxlength="100"
              :disabled="readOnly"
              placeholder="如 语音转写"
            >
          </OaFormField>
          <OaFormField
            label="计价单位"
            required
          >
            <input
              v-model="form.unit"
              class="inp h-9 w-full text-[13px]"
              maxlength="50"
              :disabled="readOnly"
              placeholder="如 小时 / 条 / 张"
            >
          </OaFormField>
          <OaFormField label="报价单价">
            <input
              v-model="form.quotePrice"
              class="inp h-9 w-full text-[13px]"
              :disabled="readOnly"
              placeholder="保留业务精度，如 12.50"
            >
          </OaFormField>
          <OaFormField label="报价金额">
            <input
              v-model="form.quoteAmount"
              class="inp h-9 w-full text-[13px]"
              :disabled="readOnly"
              placeholder="到分，如 1250.00"
            >
          </OaFormField>
        </div>
        <div class="mt-3">
          <div class="mb-1.5 flex items-center justify-between">
            <label class="block text-[12px] font-semibold text-ink">高频计价条件</label>
            <button
              type="button"
              class="btn sm"
              :disabled="readOnly || form.conditions.length >= INQUIRY_CONDITION_MAX"
              @click="addCondition"
            >
              添加条件
            </button>
          </div>
          <div
            v-for="(c, i) in form.conditions"
            :key="i"
            class="mt-1.5 grid grid-cols-[1fr_1.4fr_auto] items-center gap-2"
          >
            <input
              v-model="c.name"
              class="inp h-8 text-[12.5px]"
              maxlength="50"
              :disabled="readOnly"
              placeholder="条件名称，如 人员资质"
            >
            <input
              v-model="c.value"
              class="inp h-8 text-[12.5px]"
              maxlength="200"
              :disabled="readOnly"
              placeholder="条件内容，如 3年以上经验"
            >
            <button
              v-oa-tip="'移除条件'"
              type="button"
              class="icon-btn"
              aria-label="移除条件"
              :disabled="readOnly"
              @click="removeCondition(i)"
            >
              <X class="h-3.5 w-3.5" />
            </button>
          </div>
          <div
            v-if="!form.conditions.length"
            class="mt-1.5 text-[12px] text-ink-3"
          >
            高频条件建议分项记录（字段：内容），特殊要求写入原始计价备注
          </div>
        </div>
      </OaModalCard>

      <OaModalCard title="备注与凭证">
        <div class="space-y-3">
          <OaFormField label="原始计价备注">
            <OaTextarea
              v-model="form.rawNote"
              :maxlength="INQUIRY_RAW_NOTE_MAX"
              :disabled="readOnly"
              placeholder="保留客户原始要求或特殊情况说明"
            />
          </OaFormField>
          <div class="grid grid-cols-1 gap-x-4 gap-y-3 sm:grid-cols-2">
            <OaFormField label="来源">
              <input
                v-model="form.source"
                class="inp h-9 w-full text-[13px]"
                maxlength="64"
                :disabled="readOnly"
                placeholder="如 客户询价单 / 渠道推荐"
              >
            </OaFormField>
            <OaFormField
              v-if="isEdit && !readOnly"
              label="变更原因"
            >
              <input
                v-model="form.reason"
                class="inp h-9 w-full text-[13px]"
                maxlength="500"
                placeholder="改价或改业务时间时必填（记入历史）"
              >
            </OaFormField>
          </div>
          <AttachPicker
            v-model="form.attachments"
            :api-on="INQUIRY_API_ON"
            :read-only="readOnly"
            biz="inquiry"
            :limit="INQUIRY_ATTACH_MAX"
            :label="readOnly ? '凭证附件' : '凭证附件（可空，至多 5 个，单个不超过 30MB）'"
          />
        </div>
      </OaModalCard>
    </div>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="mr-1 h-3.5 w-3.5" />{{ readOnly ? '关闭' : '取消' }}
        </button>
        <button
          v-if="!readOnly"
          class="btn primary"
          :disabled="busy"
          @click="save"
        >
          <Save class="mr-1 h-3.5 w-3.5" />{{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
    <template
      v-if="err"
      #footer-hint
    >
      <span class="font-medium text-down">{{ err }}</span>
    </template>
  </Drawer>
</template>
