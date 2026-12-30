<script setup lang="ts">
// 组合模板维护抽屉 (抄 coding-write-modal 模板): 模板名称 + 因子集多选。
// 因子候选 = 因子池台账 PRICING_CONFIG.factors 的 code (码值存 factorCodes, 词面给 label 现读);
// 必填类字段前端先拦 (formErr), 同名/被项目一级明细引用的锁改 (PRJ-0049) 由 data/后端原句上屏。
// 写反馈唯一出口 submitWithToast (A10)。
import { computed, nextTick, reactive, shallowRef } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import SysPricingFactorDrawer from '@/components/SysPricingFactorDrawer.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { isReqLen } from '@/biz/validators'
import { PRICING_CONFIG, saveComboTemplate, type PricingComboTemplate } from '@/data/pricingConfig'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{ row: PricingComboTemplate | null }>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = shallowRef(false)
/** 字段级红字闸 (2026-11-14): 存错字段键, 空串 = 通过 */
const formErr = shallowRef('')
const nameInp = shallowRef<HTMLInputElement | null>(null)

interface ComboForm {
  name: string
  factorCodes: string[]
}
const form = reactive<ComboForm>({ name: '', factorCodes: [] })
const { isDirty } = useFormDirty(form, open)
/** 默认模板锁定: 后端 PRJ-0064 拒改删, 抽屉收起保存入口并全部置灰 */
const locked = computed(() => props.row?.locked === true)

/** 因子候选 = 因子池 (台账现读; 因子池换水后 computed 重算) */
const factorOpts = computed(() => PRICING_CONFIG.factors.map((f) => ({ v: f.code, t: f.label })))

// ──── 因子里就地新增 (二级多选): 弹因子抽屉预填当前输入, 保存后新行 code 并入已选 ────
const factorOpen = shallowRef(false)
const newFactorLabel = shallowRef('')
/** 开因子抽屉前记下已有因子 id 集, 保存后据此定位新建行 (code 即唯一键) */
let factorIdsBefore: string[] = []
const factorQuickAdd = computed(() => ({
  text: '+ 新增因子',
  act: async (q: string): Promise<void> => {
    factorIdsBefore = PRICING_CONFIG.factors.map((f) => f.id)
    newFactorLabel.value = q
    factorOpen.value = true
  },
}))
function onFactorSaved(): void {
  const before = new Set(factorIdsBefore)
  const created = PRICING_CONFIG.factors.find((f) => !before.has(f.id))
  if (created && !form.factorCodes.includes(created.code)) form.factorCodes = [...form.factorCodes, created.code]
}

// 打开即重置: 先抹回初值, 编辑态再按当前 row 回填
useResetOnOpen(open, () => {
  const row = props.row
  form.name = row?.name ?? ''
  form.factorCodes = row ? [...row.factorCodes] : []
  formErr.value = ''
  factorOpen.value = false
  newFactorLabel.value = ''
})

async function save(): Promise<void> {
  if (busy.value || locked.value) return
  formErr.value = !isReqLen(form.name) ? 'name' : form.factorCodes.length ? '' : 'factorCodes'
  if (formErr.value) {
    if (formErr.value === 'name') nextTick(() => nameInp.value?.focus())
    return
  }
  const row = props.row
  const input = row
    ? { id: row.id, name: form.name, factorCodes: form.factorCodes }
    : { name: form.name, factorCodes: form.factorCodes }
  const okMsg = row ? `组合模板「${form.name.trim()}」已保存` : `已新建组合模板「${form.name.trim()}」`
  busy.value = true
  if (await submitWithToast(() => saveComboTemplate(input), okMsg)) {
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
    :title="row ? '编辑组合模板' : '新增组合模板'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      模板定义维度组合（引用若干因子，不含取值）；被项目一级明细引用后因子集锁定。
    </template>

    <div class="mt-4 space-y-3.5">
      <p
        v-if="locked"
        class="text-[12px] font-semibold text-ink-2"
      >
        默认模板已锁定，不可修改或删除（PRJ-0064）。
      </p>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">模板名称<span class="text-down">*</span></label>
        <input
          ref="nameInp"
          v-model="form.name"
          class="inp h-9 w-full text-[13px]"
          maxlength="60"
          :disabled="locked"
          placeholder="如 数据类型×单位"
        >
        <p
          v-if="formErr === 'name'"
          class="mt-1 text-[12px] text-down"
        >
          模板名称为必填
        </p>
      </div>

      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">因子组合<span class="text-down">*</span></label>
        <MultiSelect
          v-model="form.factorCodes"
          class="w-full"
          :options="factorOpts"
          :disabled="locked"
          placeholder="打字搜索因子，可多选"
          empty-text="因子池暂无因子"
          :quick-add="locked ? undefined : factorQuickAdd"
        />
        <p
          v-if="formErr === 'factorCodes'"
          class="mt-1 text-[12px] text-down"
        >
          因子组合至少选一个
        </p>
      </div>
    </div>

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

  <!-- 嵌套因子抽屉: 同 z-50 但 DOM 在本抽屉之后, 叠层盖住本抽屉 -->
  <SysPricingFactorDrawer
    v-model:open="factorOpen"
    :row="null"
    :initial-label="newFactorLabel"
    @saved="onFactorSaved"
  />
</template>
