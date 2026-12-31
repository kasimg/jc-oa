<script setup lang="ts">
// 项目全期预估维护抽屉 (operating-accounts ticket 07):
// 原始预估每项目每类仅可录一次 (录入后锁死, 后端 ACC-0002 兜底); 剩余预估每次调整追加历史;
// 人工确认仅对自动事实未覆盖的核算项补确认 (收入/供应商成本/其他费用), 须填业务依据.
import { computed, reactive, shallowRef } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { FORECAST_ITEM_OPTIONS, FORECAST_KIND_OPTIONS } from '@/biz/projectForecast'
import {
  adjustForecastRemaining, confirmForecastItem, saveForecastOriginal,
  type ProjectForecastRow,
} from '@/data/projectForecast'
import { trimText } from '@/data/helpers'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{ projectCode: string; row: ProjectForecastRow }>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = shallowRef(false)
const err = shallowRef('')

const actionOpts = computed(() => {
  const revenueLocked = props.row.revenueOriginalKnown && props.row.revenueOriginalAt !== ''
  const expenseLocked = props.row.expenseOriginalKnown && props.row.expenseOriginalAt !== ''
  const opts = [
    { v: 'remaining', t: '调整剩余预估' },
    { v: 'confirm', t: '人工确认核算项' },
  ]
  if (!(revenueLocked && expenseLocked)) opts.unshift({ v: 'original', t: '录入原始预估' })
  return opts
})
const kindOpts = FORECAST_KIND_OPTIONS.map((o) => ({ v: o.value, t: o.label }))
const itemOpts = FORECAST_ITEM_OPTIONS.map((o) => ({ v: o.value, t: o.label }))

const form = reactive({
  action: 'remaining',
  kind: 'revenue',
  item: 'other_expense',
  amount: '',
  unknown: false,
  basis: '',
})
const { isDirty } = useFormDirty(form, open)

useResetOnOpen(open, () => {
  err.value = ''
  Object.assign(form, {
    action: actionOpts.value.some((o) => o.v === 'original') ? 'original' : 'remaining',
    kind: 'revenue', item: 'other_expense', amount: '', unknown: false, basis: '',
  })
})

const isForecastAction = computed(() => form.action !== 'confirm')

async function submit(): Promise<void> {
  if (busy.value) return
  err.value = ''
  const basis = trimText(form.basis)
  if (!basis) {
    err.value = '须填写业务依据'
    return
  }
  if (isForecastAction.value) {
    if (!form.unknown) {
      const amount = trimText(form.amount)
      if (!amount) {
        err.value = '请填写金额，或勾选金额未知'
        return
      }
      if (!Number.isFinite(Number(amount)) || Number(amount) < 0) {
        err.value = '金额须为不小于 0 的数字'
        return
      }
    }
  }
  const project = props.projectCode
  const amount = trimText(form.amount)
  busy.value = true
  let ok = false
  if (form.action === 'original') {
    ok = await submitWithToast(() => saveForecastOriginal(project, {
      kind: form.kind, amount: form.unknown ? undefined : amount, unknown: form.unknown, basis,
    }), '原始预估已录入')
  } else if (form.action === 'remaining') {
    ok = await submitWithToast(() => adjustForecastRemaining(project, {
      kind: form.kind, amount: form.unknown ? undefined : amount, unknown: form.unknown, basis,
    }), '剩余预估已调整')
  } else {
    ok = await submitWithToast(() => confirmForecastItem(project, {
      item: form.item, basis,
    }), '核算项已确认')
  }
  if (ok) {
    emit('saved')
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    title="维护全期预估与核算确认"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      原始预估录入后不可覆盖；剩余预估只覆盖尚未确认部分，每次调整留痕；全期预估不进入应收应付。
    </template>

    <OaModalCard>
      <div class="space-y-3.5">
        <OaFormField
          label="动作"
          required
        >
          <OaSelect
            v-model="form.action"
            class="w-full"
            size="md"
            :options="actionOpts"
            placeholder="选择维护动作"
          />
        </OaFormField>

        <OaFormField
          v-if="isForecastAction"
          label="预估类别"
          required
        >
          <OaSelect
            v-model="form.kind"
            class="w-full"
            size="md"
            :options="kindOpts"
          />
        </OaFormField>
        <OaFormField
          v-else
          label="确认核算项"
          required
        >
          <OaSelect
            v-model="form.item"
            class="w-full"
            size="md"
            :options="itemOpts"
          />
        </OaFormField>

        <template v-if="isForecastAction">
          <div class="flex items-center gap-2">
            <input
              id="forecast-unknown"
              v-model="form.unknown"
              type="checkbox"
              class="h-4 w-4 accent-accent"
            >
            <label
              for="forecast-unknown"
              class="text-[12.5px] text-ink-2"
            >金额未知（明确标记未知，不按 0 元补齐）</label>
          </div>
          <OaFormField
            v-if="!form.unknown"
            label="金额"
            required
          >
            <input
              v-model="form.amount"
              class="inp h-9 w-full text-[13px]"
              inputmode="decimal"
              placeholder="0.00"
            >
          </OaFormField>
        </template>

        <OaFormField
          label="业务依据"
          required
        >
          <OaTextarea
            v-model="form.basis"
            placeholder="合同/报价/补充协议/确认依据"
          />
        </OaFormField>
      </div>
    </OaModalCard>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          type="button"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          type="button"
          :disabled="busy"
          @click="submit"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '提交中…' : '提交' }}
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
