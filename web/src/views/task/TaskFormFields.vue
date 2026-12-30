<script setup lang="ts">
// 任务表单公共段 (发起/编辑共用): 标题 / 说明 / 紧急程度 / 期望完成时间 / 提醒规则。
// 五个字段各走一个 defineModel —— 父层 reactive 草稿直接 v-model 绑定, 子组件不改对象引用,
// 也不碰业务判定 (值域闸全在后端 TASK-1001..1020, data 层只拦必填与人数)。
// 期望完成时间走 OaDateTimeField (值 = 后端线上形); 提醒规则跟着时间走 (data 层 remindersOnDueChange),
// 只在用户动控件时联动 —— 父层预填不触发, 编辑已发过提醒的任务不该凭空长出一条新规则。
import { Plus, X } from 'lucide-vue-next'
import OaDateTimeField from '@/components/OaDateTimeField.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import {
  DEFAULT_REMINDER, TASK_PRIORITY_OPTIONS, TASK_REMINDER_POSITIONS, TASK_REMINDER_UNITS,
  remindersOnDueChange, type TaskReminderRuleInput,
} from '@/data/task'

const title = defineModel<string>('title', { required: true })
const description = defineModel<string>('description', { required: true })
const priority = defineModel<string>('priority', { required: true })
const dueAt = defineModel<string>('dueAt', { required: true })
const reminders = defineModel<TaskReminderRuleInput[]>('reminders', { required: true })

// 下拉换装 OaSelect (2026-11-05 全仓统一刀): 词面真值仍在 data 层常量, 这里只做 code→string 值形换算
const priorityOpts = TASK_PRIORITY_OPTIONS.map((p) => ({ v: String(p.code), t: p.label }))
const positionOpts = TASK_REMINDER_POSITIONS.map((p) => ({ v: String(p.code), t: p.label }))
const unitOpts = TASK_REMINDER_UNITS.map((u) => ({ v: String(u.code), t: u.label }))

/** 用户动了时间控件: 先写回, 再按口径联动提醒 (清空清规则 / 从空选好自动补一条默认) */
function onDueChange(next: string): void {
  const prev = dueAt.value
  dueAt.value = next
  reminders.value = remindersOnDueChange(prev, next, reminders.value)
}

/** 加一条提醒 = 复制默认档 (截止前 1 天), 用户再改数值/方向; 没有期望完成时间时按钮已禁用, 这里再兜一道 */
function addRule(): void {
  if (!dueAt.value) return
  reminders.value = [...reminders.value, { ...DEFAULT_REMINDER }]
}

function removeRule(index: number): void {
  reminders.value = reminders.value.filter((_, i) => i !== index)
}
</script>

<template>
  <div class="space-y-3.5">
    <div>
      <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">任务标题<span class="text-down">*</span></label>
      <input
        v-model="title"
        class="inp h-9 w-full text-[13px]"
        maxlength="60"
        placeholder="一句话说清要做什么，比如：整理 10 月供应商对账单"
      >
    </div>

    <div>
      <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">说明</label>
      <OaTextarea
        v-model="description"
        maxlength="1000"
        placeholder="选填：背景、交付物、注意事项"
      />
    </div>

    <div class="grid grid-cols-2 gap-3">
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">紧急程度</label>
        <OaSelect
          v-model="priority"
          class="w-full"
          size="md"
          :options="priorityOpts"
        />
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">期望完成时间</label>
        <OaDateTimeField
          :model-value="dueAt"
          class="h-9 w-full text-[13px]"
          @update:model-value="onDueChange"
        />
      </div>
    </div>

    <div class="rounded-[10px] border border-line px-3.5 py-3">
      <div class="flex items-center justify-between">
        <div>
          <div class="text-[12.5px] font-semibold text-ink">
            提醒规则
          </div>
        </div>
        <button
          class="btn ghost sm"
          type="button"
          :disabled="!dueAt"
          @click="addRule"
        >
          <Plus class="mr-1 h-3.5 w-3.5" />添加一条
        </button>
      </div>

      <div
        v-if="reminders.length"
        class="mt-2 space-y-2"
      >
        <div
          v-for="(r, i) in reminders"
          :key="i"
          class="flex flex-wrap items-center gap-2"
        >
          <OaSelect
            v-model="r.position"
            class="iw-s"
            size="sm"
            :options="positionOpts"
          />
          <input
            v-model="r.value"
            type="number"
            min="1"
            max="9999"
            class="inp h-8 iw-s text-[12.5px]"
          >
          <OaSelect
            v-model="r.unit"
            class="iw-s"
            size="sm"
            :options="unitOpts"
          />
          <button
            v-oa-tip="'删掉这条提醒'"
            class="icon-btn text-ink-3 hover:text-down"
            type="button"
            @click="removeRule(i)"
          >
            <X class="h-[14px] w-[14px]" />
          </button>
        </div>
      </div>
    </div>
  </div>
</template>
