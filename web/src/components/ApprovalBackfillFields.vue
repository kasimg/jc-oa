<script setup lang="ts">
// 管理员历史补录两栏 (企微审批导入试点 v1 · D4 / V277): 原申请人 + 原发起时间。
// 两项都留空 = 正常发起; 值由父层提交时判断 (填了申请人 = 走 /approval/form/backfill)。
import { computed } from 'vue'
import OaDateTimeField from '@/components/OaDateTimeField.vue'
import OaSelect from '@/components/OaSelect.vue'
import { APPROVAL_USERS } from '@/data/approval'

const applicant = defineModel<string>('applicant', { default: '' })
const applyTime = defineModel<string>('applyTime', { default: '' })

/** 补录申请人候选 (原单发起人的账号; 供应商账号不参与, 口径同选人统一刀) */
const applicantOpts = computed(() => APPROVAL_USERS
  .filter((u) => u.type === 'internal')
  .map((u) => ({ v: u.id, t: u.name || u.username })))
</script>

<template>
  <div class="grid grid-cols-2 gap-3">
    <div>
      <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">原申请人（补录）</label>
      <OaSelect
        v-model="applicant"
        class="w-full"
        size="md"
        :options="applicantOpts"
        placeholder="留空 = 正常发起"
      />
    </div>
    <div>
      <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">原发起时间<span
        v-if="applicant"
        class="text-down"
      >*</span></label>
      <OaDateTimeField
        v-model="applyTime"
        class="h-9 w-full text-[13px]"
      />
    </div>
  </div>
</template>