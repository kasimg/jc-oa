<script setup lang="ts">
// 任务详情抽屉 — 行内就地完成 / 撤回 / 编辑改期 (计划定稿「详情=抽屉内就地完成/撤回/改期」)。
// 动作可见性由打开来源页签决定 (我收到的 = canComplete / 我发起的 = canManage), 与审批详情
// 抽屉同口径; 后端仍是最终闸: 非目标人 TASK-1009、非发起人 TASK-1008、非进行中 TASK-1010,
// 拒因原句经 data 层折 Error、视图 submitWithToast 上屏 (红线 A9/A10)。
// 行数据直接读 TASK_ROWS (写后 data 层已重拉), 抽屉不另开详情端点 —— 提醒计划随行下发。
import { computed, reactive, ref, watch } from 'vue'
import { Pencil, Save, Undo2, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import TaskFormFields from './TaskFormFields.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  TASK_ROWS, batchText, completeTask, dueAtInputFrom, dueMark, editTask, priorityTone,
  reminderInputsFrom, retractTask, statusBadge, type TaskEditInput, type TaskRow,
} from '@/data/task'
import { submitWithToast } from '@/stores/toast'

const props = withDefaults(defineProps<{
  taskId: string
  /** 从「我收到的」页签打开且进行中: 出完成区 */
  canComplete?: boolean
  /** 从「我发起的」页签打开且进行中: 出编辑/撤回区 */
  canManage?: boolean
}>(), { canComplete: false, canManage: false })

const open = defineModel<boolean>('open', { default: false })

const row = computed<TaskRow | null>(() => TASK_ROWS.find((r) => r.id === props.taskId) ?? null)

const busy = ref(false)
const mode = ref<'view' | 'edit'>('view')
const note = ref('')
const reason = ref('')
const confirmBatch = ref(false)
const draft = reactive<TaskEditInput>({
  id: '', title: '', description: '', priority: '1', dueAt: '', reminders: [],
})
const { isDirty, capture: captureDirty, refill } = useFormDirty(
  () => ({
    note: note.value,
    reason: reason.value,
    title: draft.title,
    description: draft.description,
    priority: draft.priority,
    dueAt: draft.dueAt,
    reminders: draft.reminders,
  }),
  open,
)

watch([open, () => props.taskId], ([v]) => {
  if (!v) return
  mode.value = 'view'
  note.value = ''
  reason.value = ''
  confirmBatch.value = false
})

function startEdit(): void {
  const r = row.value
  if (!r) return
  refill(() => {
    Object.assign(draft, {
      id: r.id,
      title: r.title,
      description: r.description,
      priority: String(r.priority),
      // 行视图 dueAt 是分钟级展示文案 (无值空串), 归一成带秒线上形再进控件
      dueAt: dueAtInputFrom(r),
      // 只回填未发出的规则: 已发的提醒留作历史, 再存不该重算出一条新提醒
      reminders: reminderInputsFrom(r),
    })
  })
  mode.value = 'edit'
}

async function saveEdit(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const ok = await submitWithToast(
    () => editTask({ ...draft, reminders: draft.reminders.map((r) => ({ ...r })) }),
    '任务已保存',
  )
  busy.value = false
  if (ok) {
    mode.value = 'view'
    captureDirty()
  }
}

async function doComplete(): Promise<void> {
  const r = row.value
  if (!r || busy.value) return
  busy.value = true
  const ok = await submitWithToast(() => completeTask(r.id, note.value), '任务已完成')
  busy.value = false
  if (ok) open.value = false
}

async function doRetract(batch: boolean): Promise<void> {
  const r = row.value
  if (!r || busy.value) return
  busy.value = true
  const target = batch ? { batchNo: r.batchNo } : { id: r.id }
  const ok = await submitWithToast(
    () => retractTask(target, reason.value),
    batch ? '这一批已撤回' : '任务已撤回',
  )
  busy.value = false
  if (ok) {
    confirmBatch.value = false
    open.value = false
  }
}
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    module="personal"
    :title="row ? row.title : '任务详情'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      <span v-if="row">发起人 {{ row.initiatorName || '—' }} · 创建于 {{ row.createdAt || '—' }}</span>
    </template>

    <OaModalCard v-if="!row">
      <div class="py-6 text-center text-[12.5px] text-ink-3">
        这条任务已不在当前列表里，可能刚被撤回或整批刷新过。
      </div>
    </OaModalCard>

    <div
      v-else
      class="space-y-2.5"
    >
      <!-- 状态带: 持久态 + 紧急度 + 临期/逾期现算标 -->
      <OaModalCard body-class="flex flex-wrap items-center gap-1.5">
        <span
          class="badge"
          :class="statusBadge(row.status)"
        >{{ row.statusText }}</span>
        <span
          class="text-[12.5px] font-semibold"
          :class="priorityTone(row.priority) === 'down' ? 'text-down' : priorityTone(row.priority) === 'warn' ? 'text-warn' : 'text-ink-2'"
        >{{ row.priorityText }}</span>
        <span
          v-if="dueMark(row)"
          class="badge"
          :class="dueMark(row) === '逾期' ? 'down' : 'warn'"
        >{{ dueMark(row) }}</span>
        <span
          v-if="row.self"
          class="tag-chip"
        >我自己</span>
        <span
          v-if="batchText(row)"
          class="tag-chip"
        >{{ batchText(row) }}</span>
      </OaModalCard>

      <!-- 编辑态: 就地换表单 (发起人视角, 目标人不可改) -->
      <OaModalCard
        v-if="mode === 'edit'"
        title="编辑任务"
        body-class="space-y-3.5"
      >
        <TaskFormFields
          v-model:title="draft.title"
          v-model:description="draft.description"
          v-model:priority="draft.priority"
          v-model:due-at="draft.dueAt"
          v-model:reminders="draft.reminders"
        />
      </OaModalCard>

      <!-- 只读态: 说明 + 关键信息 + 提醒 + 终态留痕 -->
      <template v-else>
        <OaModalCard
          title="任务详情"
          body-class="space-y-3"
        >
          <p
            v-if="row.description"
            class="whitespace-pre-wrap text-[13px] leading-[1.8] text-ink-2"
          >
            {{ row.description }}
          </p>

          <dl class="grid grid-cols-2 gap-x-4 gap-y-2 text-[12.5px]">
            <div>
              <dt class="text-ink-3">
                目标人
              </dt>
              <dd class="mt-0.5 text-ink">
                {{ row.assigneeName || '—' }}<span
                  v-if="row.assigneeDept"
                  class="ml-1 text-ink-3"
                >· {{ row.assigneeDept }}</span>
              </dd>
            </div>
            <div>
              <dt class="text-ink-3">
                期望完成时间
              </dt>
              <dd class="mt-0.5 text-ink">
                {{ row.dueAt || '未设置' }}
              </dd>
            </div>
            <div>
              <dt class="text-ink-3">
                发起人
              </dt>
              <dd class="mt-0.5 text-ink">
                {{ row.initiatorName || '—' }}
              </dd>
            </div>
            <div>
              <dt class="text-ink-3">
                批内进度
              </dt>
              <dd class="mt-0.5 text-ink">
                {{ batchText(row) || '单人任务' }}
              </dd>
            </div>
          </dl>
        </OaModalCard>

        <OaModalCard title="提醒计划">
          <div
            v-if="row.reminders.length"
            class="flex flex-wrap gap-1.5"
          >
            <span
              v-for="(rm, i) in row.reminders"
              :key="`${rm.position}-${rm.offsetValue}-${i}`"
              class="tag-chip"
              :title="`触发时刻 ${rm.fireAt}`"
            >
              {{ rm.text }} · {{ rm.fireAt }}<span
                v-if="rm.sent"
                class="ml-1 text-ink-3"
              >已发出</span>
            </span>
          </div>
          <p
            v-else
            class="text-[12.5px] text-ink-3"
          >
            没有待触发的提醒
          </p>
        </OaModalCard>

        <OaModalCard
          v-if="row.completedAt"
          tone="accent"
          body-class="text-[12.5px] leading-[1.7]"
        >
          <div class="font-semibold text-ink">
            完成于 {{ row.completedAt }}
          </div>
          <p
            v-if="row.completeNote"
            class="mt-1 whitespace-pre-wrap text-ink-2"
          >
            {{ row.completeNote }}
          </p>
          <p
            v-else
            class="mt-1 text-ink-3"
          >
            没有填完成备注。
          </p>
        </OaModalCard>

        <OaModalCard
          v-if="row.retractedAt"
          tone="accent"
          body-class="text-[12.5px] leading-[1.7]"
        >
          <div class="font-semibold text-ink">
            撤回于 {{ row.retractedAt }}
          </div>
          <p
            v-if="row.retractReason"
            class="mt-1 whitespace-pre-wrap text-ink-2"
          >
            {{ row.retractReason }}
          </p>
          <p
            v-else
            class="mt-1 text-ink-3"
          >
            没有填撤回原因。
          </p>
        </OaModalCard>

        <!-- 完成区 (目标人视角) -->
        <OaModalCard
          v-if="canComplete"
          title="完成任务"
          body-class="space-y-2.5"
        >
          <OaFormField
            label="完成备注（选填，完成后不可改）"
            span="full"
          >
            <OaTextarea
              v-model="note"
              maxlength="500"
              placeholder="补一句完成情况，发起人会收到完成通知"
            />
          </OaFormField>
          <div class="flex justify-end">
            <button
              class="btn primary sm"
              :disabled="busy"
              @click="doComplete"
            >
              标记完成
            </button>
          </div>
        </OaModalCard>

        <!-- 管理区 (发起人视角) -->
        <OaModalCard
          v-if="canManage"
          title="任务管理"
          body-class="space-y-2.5"
        >
          <OaFormField
            label="撤回原因（选填）"
            span="full"
          >
            <input
              v-model="reason"
              class="inp h-9 w-full text-[13px]"
              maxlength="200"
              placeholder="比如：发错人了、事情已经取消"
            >
          </OaFormField>
          <div class="flex flex-wrap justify-end gap-2">
            <button
              class="btn sm"
              :disabled="busy"
              @click="startEdit"
            >
              <Pencil class="mr-1 h-3.5 w-3.5" />编辑 / 改期
            </button>
            <button
              v-if="row.batchTotal > 1"
              class="btn sm"
              :disabled="busy"
              @click="confirmBatch = true"
            >
              <Undo2 class="mr-1 h-3.5 w-3.5" />撤回这一批
            </button>
            <button
              class="btn danger sm"
              :disabled="busy"
              @click="doRetract(false)"
            >
              撤回任务
            </button>
          </div>
        </OaModalCard>
      </template>
    </div>

    <template #footer>
      <div class="flex justify-end gap-2">
        <template v-if="mode === 'edit'">
          <button
            class="btn"
            @click="mode = 'view'"
          >
            <X class="mr-1 h-3.5 w-3.5" />取消
          </button>
          <button
            class="btn primary"
            :disabled="busy"
            @click="saveEdit"
          >
            <Save class="mr-1 h-3.5 w-3.5" />{{ busy ? '保存中…' : '保存' }}
          </button>
        </template>
        <button
          v-else
          class="btn"
          @click="open = false"
        >
          <X class="mr-1 h-3.5 w-3.5" />关闭
        </button>
      </div>
    </template>
  </Drawer>

  <!-- 整批撤回二次确认 (影响别人手里的多条任务, 给一句后果说明) -->
  <ConfirmBox
    v-if="confirmBatch && row"
    title="撤回这一批任务"
    ok-text="确认整批撤回"
    cancel-text="再想想"
    @close="confirmBatch = false"
    @ok="doRetract(true)"
  >
    <p class="mt-2 text-[12.5px] leading-[1.7] text-ink-2">
      这一批包含 {{ row.batchTotal }} 条任务，其中进行中的会全部标成「已撤回」，目标人会收到撤回通知；已完成的行原地保留、不受影响。
    </p>
  </ConfirmBox>
</template>
