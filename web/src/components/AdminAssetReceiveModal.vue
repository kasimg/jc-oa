<script setup lang="ts">
// 行政资产领用弹窗 — 照 coding-write-modal 钦定模板 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// 领用是状态动作不是编辑: 只选「领用员工」一个字段, POST /api/adminasset/asset/receive;
// 前置状态判据全在后端 (非闲置拒 ADM-1005 出现态词面、员工查无 ADM-1004、缺员工 ADM-1007),
// 报废终态拒 ADM-1006 —— 一律服务端原句经门面弹回原地可见, 前端不预判不重复造文案。
import { computed, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { findAdminAsset, receiveAdminAsset } from '@/data/adminasset'
import { fetchEmployeeOptions, type EmployeeOption } from '@/data/personnel'
import { submitWithToast, toast } from '@/stores/toast'

const props = defineProps<{
  /** 要领用的资产行 id (列表行「领用」钮写入) */
  assetId: string
}>()
const emit = defineEmits<{ done: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const employeeId = ref('')

// 弹窗展示当前资产名 (按 id 回查当前页行, 行不在 = 空串不碍事, 后端仍会按 id 校验)
const assetName = ref('')
const { isDirty } = useFormDirty(() => ({ employeeId: employeeId.value }), open)

watch(open, (v) => {
  if (!v) return
  employeeId.value = ''
  assetName.value = props.assetId ? findAdminAsset(props.assetId)?.assetName ?? '' : ''
})

// 员工下拉候选 (打开时现拉一次; 失败显式 toast 不静默)
const employeeOptions = ref<EmployeeOption[]>([])
/** 领用员工单选挂 OaSelect: 空值槽照原占位词面, 其余 值=id/标签=姓名 (H6: 映射走 computed) */
const employeeSelectOptions = computed(() => [
  { v: '', t: '请选择员工' },
  ...employeeOptions.value.map((e) => ({ v: e.id, t: e.name })),
])

watch(open, (v) => {
  if (!v || employeeOptions.value.length) return
  fetchEmployeeOptions().then((rows) => {
    employeeOptions.value = rows
  }).catch((e: unknown) => {
    toast(e instanceof Error && e.message ? e.message : '读取员工名单失败，请重试', 'err')
  })
}, { immediate: true })

async function confirm(): Promise<void> {
  if (busy.value) return
  busy.value = true
  // 领用提交 (id/员工空值由 data 层抛人话, 后端 ADM-1007/1004/1005 原句仍为准)
  if (await submitWithToast(() => receiveAdminAsset(props.assetId, employeeId.value), '资产已领用')) {
    emit('done')
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="admin"
    title="领用资产"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <div class="space-y-3.5">
        <OaFormField label="资产">
          <input
            class="inp h-9 w-full text-[13px]"
            :value="assetName"
            disabled
          >
        </OaFormField>
        <OaFormField
          label="领用员工"
          required
        >
          <OaSelect
            v-model="employeeId"
            class="w-full"
            size="md"
            :options="employeeSelectOptions"
          />
        </OaFormField>
      </div>
    </OaModalCard>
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
          @click="confirm"
        >
          <Check class="h-3.5 w-3.5" /> {{ busy ? '提交中…' : '确认领用' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
