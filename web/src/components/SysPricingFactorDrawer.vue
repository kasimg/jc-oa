<script setup lang="ts">
// 因子池维护抽屉 (抄 coding-write-modal 模板): 因子标识 / 因子文案 / 值域字典 / 状态。
// 因子标识 (code) 是稳定引用键 —— 新增态可填, 编辑态禁用不可改 (改由后端 PRJ-0053 拒);
// 值域字典候选 = 字典台账 (DICT_ROWS 现读, 字典换水后 computed 跟上)。必填类字段前端先拦 (formErr),
// 标识重复/被组合模板引用的锁删 (PRJ-0048) 由 data/后端原句上屏。写反馈唯一出口 submitWithToast (A10)。
import { computed, nextTick, reactive, shallowRef } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { isReqLen } from '@/biz/validators'
import { DICT_ROWS } from '@/data/system'
import { saveFactor, type PricingFactor } from '@/data/pricingConfig'
import { submitWithToast } from '@/stores/toast'

/** initialLabel: 新增态因子文案预填 (组件外就地新增带当前输入进来; 缺省空串, 既有调用不传零感知) */
const props = withDefaults(defineProps<{ row: PricingFactor | null; initialLabel?: string }>(), { initialLabel: '' })
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = shallowRef(false)
/** 字段级红字闸 (2026-11-14): 存错字段键, 空串 = 通过 */
const formErr = shallowRef('')
const codeInp = shallowRef<HTMLInputElement | null>(null)
const labelInp = shallowRef<HTMLInputElement | null>(null)
const errText = computed(() => (
  formErr.value === 'code' ? '因子标识为必填'
    : formErr.value === 'label' ? '因子文案为必填'
      : formErr.value === 'dictType' ? '值域字典为必填' : ''
))

interface FactorForm {
  code: string
  label: string
  dictType: string
  active: boolean
}
const form = reactive<FactorForm>({ code: '', label: '', dictType: '', active: true })
const { isDirty } = useFormDirty(form, open)
/** 种子因子锁定: 后端 PRJ-0064 拒改删, 抽屉收起保存入口并全部置灰 */
const locked = computed(() => props.row?.locked === true)

/** 值域字典候选 = 字典 code 全量 (码值存 dictType, 词面给字典中文名) */
const dictTypeOpts = computed(() => DICT_ROWS.map((d) => ({ v: d.code, t: `${d.name}（${d.code}）` })))
const activeOpts = [
  { v: 'true', t: '启用' },
  { v: 'false', t: '停用' },
]

// 打开即重置: 先抹回初值, 编辑态再按当前 row 回填 (码值冻结, 文案/值域/状态可改)
useResetOnOpen(open, () => {
  const row = props.row
  form.code = row?.code ?? ''
  form.label = row?.label ?? props.initialLabel
  form.dictType = row?.dictType ?? ''
  form.active = row?.active ?? true
  formErr.value = ''
})

function onActive(v: string): void {
  form.active = v === 'true'
}

async function save(): Promise<void> {
  if (busy.value || locked.value) return
  formErr.value = !isReqLen(form.code)
    ? 'code'
    : !isReqLen(form.label) ? 'label' : form.dictType ? '' : 'dictType'
  if (formErr.value) {
    if (formErr.value === 'code') nextTick(() => codeInp.value?.focus())
    else if (formErr.value === 'label') nextTick(() => labelInp.value?.focus())
    return
  }
  const row = props.row
  const input = row
    ? { id: row.id, code: form.code, label: form.label, dictType: form.dictType, active: form.active }
    : { code: form.code, label: form.label, dictType: form.dictType, active: form.active }
  const okMsg = row ? `因子「${form.label.trim()}」已保存` : `已新建因子「${form.label.trim()}」`
  busy.value = true
  if (await submitWithToast(() => saveFactor(input), okMsg)) {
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
    :title="row ? '编辑因子' : '新增因子'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      因子标识是组合模板与组合行的引用键，建好后不可改；因子文案与值域字典可改。
    </template>

    <div class="space-y-3">
      <OaModalCard
        v-if="locked"
        tone="accent"
        body-class="px-3.5 py-2.5 text-[12px] font-semibold text-ink-2"
      >
        种子因子已锁定，不可修改或删除（PRJ-0064）。
      </OaModalCard>

      <OaModalCard>
        <div class="space-y-3.5">
          <OaFormField
            label="因子标识"
            required
            :error="formErr === 'code' ? '因子标识为必填' : ''"
            :hint="row ? '标识已冻结，不可修改（PRJ-0053）' : ''"
          >
            <input
              ref="codeInp"
              v-model="form.code"
              class="inp h-9 w-full font-mono text-[13px]"
              maxlength="40"
              :disabled="!!row || locked"
              placeholder="如 data_type"
            >
          </OaFormField>

          <OaFormField
            label="因子文案"
            required
            :error="formErr === 'label' ? '因子文案为必填' : ''"
          >
            <input
              ref="labelInp"
              v-model="form.label"
              class="inp h-9 w-full text-[13px]"
              maxlength="40"
              :disabled="locked"
              placeholder="如 数据类型"
            >
          </OaFormField>

          <OaFormField
            label="值域字典"
            required
            :error="formErr === 'dictType' ? '值域字典为必填' : ''"
          >
            <OaSelect
              v-model="form.dictType"
              class="w-full"
              size="md"
              :options="dictTypeOpts"
              placeholder="选字典"
              :disabled="locked"
            />
          </OaFormField>

          <OaFormField label="状态">
            <OaSelect
              class="w-full"
              size="md"
              :options="activeOpts"
              :model-value="String(form.active)"
              :disabled="locked"
              @update:model-value="onActive"
            />
          </OaFormField>
        </div>
      </OaModalCard>
    </div>

    <template
      v-if="errText"
      #footer-hint
    >
      <span class="font-semibold text-down">{{ errText }}</span>
    </template>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          v-if="!locked"
          class="btn primary"
          :disabled="busy"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
