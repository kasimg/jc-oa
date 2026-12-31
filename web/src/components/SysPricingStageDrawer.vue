<script setup lang="ts">
// 客户环节维护抽屉 (抄 coding-write-modal 模板): 名称 + 执行环节多选。
// 执行环节值域 = acceptStage 字典 (biz/dict 的 dictLabels 单源, 消费点现读, 字典换水后 computed 自然跟上);
// 必填类字段前端先拦 (formErr 红字 + 聚焦首错, 2026-11-14 表单校验补齐), 名称重复/被项目引用的结构锁
// (PRJ-0042) 等业务规则仍由 data/后端原句上屏。写反馈唯一出口 submitWithToast (A10)。
import { computed, nextTick, reactive, shallowRef } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { dictLabels } from '@/biz/dict'
import { isReqLen } from '@/biz/validators'
import { appendDictValue, findDictRow } from '@/data/system'
import { saveCustomerStage, type PricingCustomerStage } from '@/data/pricingConfig'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{ row: PricingCustomerStage | null }>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = shallowRef(false)
/** 字段级红字闸 (2026-11-14): 存错字段键, 空串 = 通过 */
const formErr = shallowRef('')
const nameInp = shallowRef<HTMLInputElement | null>(null)
const errText = computed(() => (formErr.value === 'name' ? '客户环节名称为必填' : formErr.value === 'stages' ? '执行环节至少选一个' : ''))

interface StageForm {
  name: string
  stages: string[]
}
const form = reactive<StageForm>({ name: '', stages: [] })
const { isDirty } = useFormDirty(form, open)

/** 执行环节候选 = 验收环节字典值 (现读; 字典台账换水后 computed 重算) */
const stageOpts = computed<string[]>(() => dictLabels(findDictRow('acceptStage')))

/** 就地新增 (二级多选): 写 acceptStage 字典并把新值并入已选; 失败原句上屏 (submitWithToast 唯一出口) */
const stageQuickAdd = computed(() => ({
  act: async (q: string): Promise<void> => {
    await submitWithToast(async () => {
      await appendDictValue('acceptStage', q)
      if (!form.stages.includes(q)) form.stages = [...form.stages, q]
    }, `已添加「${q}」`)
  },
}))

// 打开即重置: 先抹回初值, 编辑态再按当前 row 回填 (二次打开不残留上一个环节的字)
useResetOnOpen(open, () => {
  const row = props.row
  form.name = row?.name ?? ''
  form.stages = row ? [...row.stages] : []
  formErr.value = ''
})

async function save(): Promise<void> {
  if (busy.value) return
  formErr.value = !isReqLen(form.name) ? 'name' : form.stages.length ? '' : 'stages'
  if (formErr.value) {
    if (formErr.value === 'name') nextTick(() => nameInp.value?.focus())
    return
  }
  const row = props.row
  const input = row
    ? { id: row.id, name: form.name, stages: form.stages }
    : { name: form.name, stages: form.stages }
  const okMsg = row ? `客户环节「${form.name.trim()}」已保存` : `已新建客户环节「${form.name.trim()}」`
  busy.value = true
  if (await submitWithToast(() => saveCustomerStage(input), okMsg)) {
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
    :title="row ? '编辑客户环节' : '新增客户环节'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      执行环节集合 = 项目选定此客户环节后自动带出的执行环节行；被项目引用后改结构由后端拒绝。
    </template>

    <OaModalCard>
      <div class="space-y-3.5">
        <OaFormField
          label="客户环节名称"
          required
          :error="formErr === 'name' ? '客户环节名称为必填' : ''"
        >
          <input
            ref="nameInp"
            v-model="form.name"
            class="inp h-9 w-full text-[13px]"
            maxlength="60"
            placeholder="如 数据采集+标注"
          >
        </OaFormField>

        <OaFormField
          label="执行环节"
          required
          :error="formErr === 'stages' ? '执行环节至少选一个' : ''"
        >
          <MultiSelect
            v-model="form.stages"
            class="w-full"
            :options="stageOpts"
            placeholder="打字搜索执行环节，可多选"
            empty-text="验收环节字典暂无值域"
            :quick-add="stageQuickAdd"
          />
        </OaFormField>
      </div>
    </OaModalCard>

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
