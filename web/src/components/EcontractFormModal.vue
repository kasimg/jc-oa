<script setup lang="ts">
// 电子合同登记/编辑弹窗 — 照 coding-write-modal 钦定模板 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// 字段面照后端 EcontractSaveRequest 实有键 (员工/编号/类型/期限/起止日/备注); status 不经本口 ——
// 登记恒落履行中, 解除只走列表行的「解除」动作。撞号 CON-1002、员工查无 CON-1005、日期闸 CON-1006~1009
// 与已解除终态拒改 CON-1011 以后端原句为准, 前端只做必填与期限一致性薄预检。
import { computed, reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  CONTRACT_TYPE_OPTIONS, TERM_TYPES, TERM_TYPE_OPTIONS, findEcontract, saveEcontract,
  type EcontractForm,
} from '@/data/econtract'
import { fetchEmployeeOptions, type EmployeeOption } from '@/data/personnel'
import { submitWithToast, toast } from '@/stores/toast'

const props = defineProps<{
  /** 打开时的编辑对象行 id ('' = 新增); 弹窗按 id 回查当前页行, 不吃列表行对象 (翻页即失效) */
  editId: string
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

const EMPTY: EcontractForm = {
  id: '', employeeId: '', contractNo: '', contractType: 1, termType: 1,
  startDate: '', endDate: '', remark: '',
}
const form = reactive<EcontractForm>({ ...EMPTY })
const { isDirty } = useFormDirty(form, open)

watch(() => props.editId, (id) => {
  const row = id ? findEcontract(id) : null
  if (!row) {
    Object.assign(form, EMPTY)
    return
  }
  Object.assign(form, {
    id: row.id,
    employeeId: row.employeeId,
    contractNo: row.contractNo,
    contractType: row.contractType || 1,
    termType: row.termType || 1,
    startDate: row.startDate,
    endDate: row.endDate,
    remark: row.remark,
  })
}, { immediate: true })

// 员工下拉候选 (打开弹窗时现拉; 列表页筛选同款数据源, 失败显式 toast 不静默)
const employeeOptions = ref<EmployeeOption[]>([])
/** 员工单选挂 OaSelect: 空值槽照原占位词面, 其余 值=id/标签=姓名 (H6: 映射走 computed) */
const employeeSelectOptions = computed(() => [
  { v: '', t: '请选择员工' },
  ...employeeOptions.value.map((e) => ({ v: e.id, t: e.name })),
])

// 两类型下拉换装 OaSelect (2026-11-05 全仓统一刀): code 数字桥接 String 入 / Number 出
// (照 PayrollItemModal 示范); 词面真值仍是 data 层常量
const contractTypeSelectOpts = CONTRACT_TYPE_OPTIONS.map((t) => ({ v: String(t.code), t: t.label }))
const termTypeSelectOpts = TERM_TYPE_OPTIONS.map((t) => ({ v: String(t.code), t: t.label }))
function onContractType(v: string): void { form.contractType = Number(v) }
function onTermType(v: string): void { form.termType = Number(v) }

watch(open, (v) => {
  if (!v) return
  // 再次打开新增窗 = 清掉上一笔未保存成功的残值 (保存失败留窗原地改, 取消后再开是干净表单)
  if (!props.editId) Object.assign(form, EMPTY)
  if (employeeOptions.value.length) return
  fetchEmployeeOptions().then((rows) => {
    employeeOptions.value = rows
  }).catch((e: unknown) => {
    toast(e instanceof Error && e.message ? e.message : '读取员工名单失败，请重试', 'err')
  })
}, { immediate: true })

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const okMsg = form.id ? '合同已保存' : '合同已登记'
  if (await submitWithToast(() => saveEcontract({ ...form }), okMsg)) {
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
    :title="form.id ? '编辑合同' : '登记合同'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      已解除为终态，再编辑会被服务端拒绝。
    </template>
    <div class="mt-4 space-y-3.5">
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">员工<span class="text-down">*</span></label>
        <OaSelect
          v-model="form.employeeId"
          class="w-full"
          size="md"
          :options="employeeSelectOptions"
        />
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">合同编号<span class="text-down">*</span></label>
        <input
          v-model="form.contractNo"
          class="inp h-9 w-full text-[13px]"
          maxlength="50"
          placeholder="如 HT-2026-0001"
        >
      </div>
      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">合同类型</label>
          <OaSelect
            class="w-full"
            size="md"
            :options="contractTypeSelectOpts"
            :model-value="String(form.contractType)"
            @update:model-value="onContractType"
          />
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">期限类型</label>
          <OaSelect
            class="w-full"
            size="md"
            :options="termTypeSelectOpts"
            :model-value="String(form.termType)"
            @update:model-value="onTermType"
          />
        </div>
      </div>
      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">起始日<span class="text-down">*</span></label>
          <OaDateField
            v-model="form.startDate"
            class="h-9 w-full text-[13px]"
          />
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">到期日</label>
          <OaDateField
            v-model="form.endDate"
            class="h-9 w-full text-[13px]"
            :disabled="form.termType === TERM_TYPES.open"
          />
        </div>
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">备注</label>
        <OaTextarea
          v-model="form.remark"
          maxlength="200"
          placeholder="可留空"
        />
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
