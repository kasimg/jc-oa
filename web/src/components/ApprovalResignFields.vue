<script setup lang="ts">
// 离职本人发起四栏 (刀⑤ D29): 部门只读自动带出 + 离职日期必填 + 离职原因选填(≤200) + 离职备注必填;
// 员工/离职类型/原因类别不再由客户端选 (服务器定本人与主动型)。
import OaDateField from '@/components/OaDateField.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { RESIGN_DESC_MAX } from '@/data/approval'

defineProps<{
  deptName: string
  deptLoading: boolean
}>()

const startDate = defineModel<string>('startDate', { default: '' })
const reasonDesc = defineModel<string>('reasonDesc', { default: '' })
const remark = defineModel<string>('remark', { default: '' })
</script>

<template>
  <div class="grid grid-cols-2 gap-3">
    <div>
      <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">部门</label>
      <input
        :value="deptLoading ? '读取中…' : (deptName || '未关联部门')"
        class="inp h-9 w-full bg-panel-2 text-[13px] text-ink-3"
        disabled
        readonly
      >
    </div>
    <div>
      <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">离职日期<span class="text-down">*</span></label>
      <OaDateField
        v-model="startDate"
        class="h-9 w-full text-[13px]"
      />
    </div>
  </div>
  <div>
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">离职原因</label>
    <OaTextarea
      v-model="reasonDesc"
      class="w-full"
      :maxlength="RESIGN_DESC_MAX"
      placeholder="选填，将写入离职单的原因说明"
    />
  </div>
  <div>
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">离职备注<span class="text-down">*</span></label>
    <OaTextarea
      v-model="remark"
      class="w-full"
      maxlength="500"
      placeholder="必填，交接事项等"
    />
  </div>
</template>