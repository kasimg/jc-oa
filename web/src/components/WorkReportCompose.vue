<script setup lang="ts">
// 填报表单 (工作汇报面板「我的汇报」签的填报抽屉) — 仿企微: 今日工作(必填)/明日计划/其他事项/附件/汇报给。
// 上下文 (当前周期/是否已交) 与当期已交内容全由 tab=today 一次带回: 已交 = 覆盖模式 (表单预填,
// 再提交同 id 原地更新); 汇报对象记住配置 —— 空表单默认带 receiverCfg, 提交成功后静默回存。
// 校验只在 data 层 (REPORT-1001/1003/1004 同口径三句人话), 视图写反馈唯一出口 submitWithToast (A10)。
import { computed, ref, shallowRef, watch } from 'vue'
import { CalendarClock, Send, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import AttachPicker from '@/components/AttachPicker.vue'
import OaInfoBar from '@/components/OaInfoBar.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { appParam } from '@/data/appParams'
import {
  REPORT_API_ON, REPORT_CONTEXT, TODAY, saveReportReceiverCfg,
  submitWorkReport, windowStateBadgeClass, type WorkReportAttach,
} from '@/data/report'
import { loadPersonCandidates, PERSON_ACCOUNTS } from '@/data/personSource'
import { submitWithToast } from '@/stores/toast'

const emit = defineEmits<{ submitted: [] }>()
// 抽屉壳收进组件 (抽屉内滚刀): 与全仓写表单组件同形状 (表单自包含 Drawer), 提交钮走 #footer
// 恒定可见 —— 原提交钮沉在表单卡底部, 填长文后要滚到底才见 (coding-write-modal「内滚交给壳」)
const open = defineModel<boolean>('open', { default: false })

const today = shallowRef('')
const plan = shallowRef('')
const others = shallowRef('')
const receivers = shallowRef<string[]>([])
const attaches = shallowRef<WorkReportAttach[]>([])
const busy = ref(false)
/** 用户动过选人控件后不再吃配置回填 (只回填一次, 防覆盖用户选择) */
let receiversTouched = false
const { isDirty, refill } = useFormDirty(() => ({
  today: today.value,
  plan: plan.value,
  others: others.value,
  attaches: attaches.value.map((a) => ({ name: a.name, size: a.size, type: a.type, path: a.path })),
  receivers: receivers.value,
}), open)

// 候选人 (personSource 账号域 PERSON_ACCOUNTS, 绑定且启用的在册真人) 打开即重拉 (D4②), 失败旧名单留原地
void loadPersonCandidates().catch(() => {})

/**
 * 当期已交 = 覆盖模式: 预填已交内容与附件; 空表单 = 预填记住的默认汇报对象。
 * 预填只在「用户没动过」时做 —— 防止后台重拉把用户正在输入的内容冲掉 (D4② 同心态)。
 */
function prefillFromRow(): void {
  if (!TODAY.present || today.value || plan.value || others.value || attaches.value.length) return
  refill(() => {
    today.value = TODAY.row.today
    plan.value = TODAY.row.plan
    others.value = TODAY.row.others
    attaches.value = TODAY.row.attachments.map((a) => ({ ...a }))
  })
}

watch(() => TODAY.present, prefillFromRow, { immediate: true })

// 记住的默认汇报对象: 只在用户没动过选人时回填 (首次进页); 失效默认不吃 (按候选名单滤, 服务端已剔除失效项)
let autoFilled: string[] = []
watch([() => REPORT_CONTEXT.receiverCfg, () => PERSON_ACCOUNTS.length], () => {
  if (receiversTouched || receivers.value.length) return
  const valid = new Set(PERSON_ACCOUNTS.map((r) => r.userId))
  const ids = REPORT_CONTEXT.receiverCfg.map((r) => r.id).filter((id) => valid.has(id))
  if (!ids.length) return
  autoFilled = ids
  refill(() => { receivers.value = ids })
}, { immediate: true })

const options = computed(() => PERSON_ACCOUNTS.map((r) => ({ v: r.userId, t: r.nickname })))
const receiverNames = computed(() =>
  receivers.value.map((id) => PERSON_ACCOUNTS.find((r) => r.userId === id)?.nickname || id))

// 用户一动选人控件就标记 touched, 配置回填不再介入 (v-model 单向, 触摸检测在 watch; 程序回填同一数组不算)
watch(receivers, (v) => {
  if (v !== autoFilled) receiversTouched = true
})

/** 提交 (写反馈唯一出口; 成功后清表单回填报态 + 静默回存默认汇报对象) */
async function onSubmit(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const ok = await submitWithToast(() => submitWorkReport({
    today: today.value,
    plan: plan.value,
    others: others.value,
    attachments: attaches.value.map((a) => ({ name: a.name, size: a.size, type: a.type, path: a.path })),
    receiverIds: receivers.value,
  }), REPORT_CONTEXT.submitted ? '工作汇报已更新' : '工作汇报已提交')
  busy.value = false
  if (!ok) return
  today.value = ''
  plan.value = ''
  others.value = ''
  attaches.value = []
  // 配置记忆是便利性写入: 失败静默 (下次仍可重选), 不打断提交回执 (F2 主回执已弹)
  void saveReportReceiverCfg(receivers.value).catch(() => {})
  emit('submitted')
}

const mockBlocked = computed(() => !REPORT_API_ON)

/** 状态行 (V287 日报结算口径): 窗口当前开着的那一篇 + 状态 + 截止时间, 服务端单源 */
const windowLine = computed(() => {
  const c = REPORT_CONTEXT
  if (!c.windowState || c.windowState === '非应交日') return '今天不需要提交工作汇报'
  return `${c.dueDateText} 的日报`
})
const deadlineLine = computed(() => {
  const c = REPORT_CONTEXT
  if (!c.deadlineText || c.windowState === '非应交日') return ''
  return `${c.windowState} · 截至 ${c.deadlineText}`
})
</script>

<template>
  <Drawer
    :open="open"
    title="填报工作汇报"
    size="md"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="space-y-4">
      <OaInfoBar>
        <CalendarClock class="h-4 w-4 text-accent" />
        <span class="text-[13px] text-ink-2">当前填写</span>
        <span class="text-[13px] font-semibold text-ink">{{ windowLine }}</span>
        <span
          v-if="deadlineLine"
          :class="windowStateBadgeClass(REPORT_CONTEXT.windowState)"
        >{{ deadlineLine }}</span>
        <template #right>
          汇报给 {{ receiverNames.length ? receiverNames.join('、') : '（未选择）' }}
        </template>
      </OaInfoBar>

      <OaInfoBar v-if="REPORT_CONTEXT.receiverCfgStale">
        <span class="text-[12.5px] text-ink-2">默认汇报对象已失效并已移除，请重新选择</span>
      </OaInfoBar>

      <OaInfoBar v-if="mockBlocked">
        <span class="text-[12.5px] text-ink-3">工作汇报未开启真实接口轨，无法提交</span>
      </OaInfoBar>

      <section class="card card-pad space-y-5">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink"><span class="text-down">*</span> 今日工作</label>
          <OaTextarea
            v-model="today"
            placeholder="今天做了什么（必填）"
          />
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">明日计划</label>
          <OaTextarea
            v-model="plan"
            placeholder="明天打算做什么（可空）"
          />
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">其他事项</label>
          <OaTextarea
            v-model="others"
            placeholder="需要协调 / 求助的事项（可空）"
          />
        </div>
        <AttachPicker
          v-model="attaches"
          :api-on="REPORT_API_ON"
          biz="report"
          :limit="appParam('report.maxAttachments')"
        />
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink"><span class="text-down">*</span> 汇报给（可多选，提交后记住这份名单）</label>
          <MultiSelect
            v-model="receivers"
            class="w-full"
            :options="options"
            placeholder="打字搜索同事，可多选"
          />
        </div>
      </section>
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
          :disabled="busy || mockBlocked"
          @click="onSubmit"
        >
          <Send class="mr-1.5 h-3.5 w-3.5" />{{ busy ? '提交中…' : (REPORT_CONTEXT.submitted ? '覆盖提交' : '提交') }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
