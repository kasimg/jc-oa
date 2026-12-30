<!-- 销假原单号字段 (审批表单与流程整理 v5 拆件: 名字/必填/提示按设计器组件字段设置;
     必填闸在服务端, 前端只展示星号) -->
<script setup lang="ts">
import { computed } from 'vue'
import { CANCEL_LEAVE_FORM_TYPE, componentFieldSetting, ctrlPlaceholder } from '@/data/approval'

const originFormId = defineModel<string>({ required: true })
/** 字段设置 (缺行回退现标签与现提示) */
const setting = computed(() => componentFieldSetting(CANCEL_LEAVE_FORM_TYPE, 'originFormId'))
</script>

<template>
  <div>
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">{{ setting.name || '原单号' }}<span
      v-if="setting.required"
      class="text-down"
    >*</span></label>
    <input
      v-model="originFormId"
      class="inp h-9 w-full text-[13px]"
      maxlength="50"
      :placeholder="ctrlPlaceholder(setting.hint, setting.required, '要销掉的请假单编号（可留空）')"
    >
  </div>
</template>