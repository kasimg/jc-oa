<script setup lang="ts">
// 发起任务抽屉 (抄 coding-write-modal 模板): 目标人多选 + 公共表单段 + submitWithToast 收口。
// 目标人候选 = personSource 账号域 PERSON_ACCOUNTS (绑定且启用的在册真人, 2026-11-07 人员入口
// 统一刀收紧, 原 /approval/candidates 全账号池退役); 一次多选 = 同一批下发, 每人一份独立任务
// (组只是批量选人入口)。提交值仍 = sys_user id, 值域不变只换候选源。
import { computed, reactive, ref, watch } from 'vue'
import { Send, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { appParam } from '@/data/appParams'
import TaskFormFields from './TaskFormFields.vue'
import { BOOT_ERRORS } from '@/data/helpers'
import { loadPersonCandidates, PERSON_ACCOUNTS } from '@/data/personSource'
import { accountPersonOption } from '@/biz/people'
import { dispatchTask, emptyDraft, type TaskDispatchInput } from '@/data/task'
import { submitWithToast } from '@/stores/toast'

const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const draft = reactive<TaskDispatchInput>(emptyDraft())
const { isDirty } = useFormDirty(draft, open)

const peopleOptions = computed(() => PERSON_ACCOUNTS.map(accountPersonOption))
const peopleEmpty = computed(() => BOOT_ERRORS.personCandidates || '通讯录还没有可选的人')

watch(open, (v) => {
  if (!v) return
  Object.assign(draft, emptyDraft())
  void loadPersonCandidates().catch(() => {})
})

/** 提交: 拷贝一份再进 data 层 (草稿对象留原地, 失败可原样改后重试) */
async function submit(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const ok = await submitWithToast(
    () => dispatchTask({
      ...draft,
      assigneeIds: [...draft.assigneeIds],
      reminders: draft.reminders.map((r) => ({ ...r })),
    }),
    '任务已下发',
  )
  busy.value = false
  if (ok) open.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    module="personal"
    title="发起任务"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard body-class="space-y-3.5">
      <OaFormField
        label="目标人"
        required
        span="full"
      >
        <MultiSelect
          v-model="draft.assigneeIds"
          class="w-full"
          :options="peopleOptions"
          :empty-text="peopleEmpty"
          :placeholder="`搜姓名，可多选（单次最多 ${appParam('task.maxAssignees')} 人）`"
        />
      </OaFormField>

      <TaskFormFields
        v-model:title="draft.title"
        v-model:description="draft.description"
        v-model:priority="draft.priority"
        v-model:due-at="draft.dueAt"
        v-model:reminders="draft.reminders"
      />
    </OaModalCard>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="mr-1 h-3.5 w-3.5" />取消
        </button>
        <button
          class="btn primary"
          :disabled="busy"
          @click="submit"
        >
          <Send class="mr-1 h-3.5 w-3.5" />{{ busy ? '下发中…' : '下发任务' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
