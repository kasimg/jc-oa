<script setup lang="ts">
// 面试新建/改档期弹窗 — 照 coding-write-modal 钦定模板
// 字段面照 RecruitmentInterviewSaveRequest 实有键 (候选人/时刻/形式/地点/备注)。
// 新建的候选人下拉默认只列 31 初筛通过 / 40 面试中 两档 (轻闸 REC-1064 的展示侧预判, 少点一次死钮);
// 另留「直接填候选人 id」入口 —— 列表可能已过期或要试挂其它档位, 提交被拒时后端原句上屏、以后端为准。
// 编辑 (改档期) 只改时刻/形式/地点/备注, 候选人定格不动; 时刻送「yyyy-MM-dd HH:mm」严格词面 (REC-1061)。
import { computed, reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateTimeField from '@/components/OaDateTimeField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  INTERVIEW_WAYS, INTERVIEW_WAY_OPTIONS, INTERVIEWABLE_STAGES, loadStageCandidateOptions,
  REC_STAGE_CANDIDATE_OPTIONS, saveRecruitmentInterview,
  stageLabel, type RecruitmentInterviewRow, type RecruitmentStageCandidateOption,
} from '@/data/recruitment'
import { reqSeq } from '@/utils/reqSeq'
import { submitWithToast, toast } from '@/stores/toast'

const props = defineProps<{
  /** 打开时的编辑对象行 (面试列表「改档期」传入); null = 新建 */
  editRow?: RecruitmentInterviewRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

const form = reactive({
  id: '', candidateId: '', interviewAt: '', way: INTERVIEW_WAYS.onsite as number, place: '', remark: '',
})

/** 直填 id 模式 (下拉里没有想要的候选人时勾选; 被 REC-1064 拒就原句上屏) */
const manualId = ref(false)
const manualCandidateId = ref('')
const { isDirty } = useFormDirty(() => ({
  ...form,
  manualId: manualId.value,
  manualCandidateId: manualCandidateId.value,
}), open)

// 可排面候选人 (数据源单源刀: 候选端点全阶段一次下发, 前端按档位过滤; 读失败行内空列表 + toast, 不拦手动直填)
const stageOptions = computed<Record<number, RecruitmentStageCandidateOption[]>>(() =>
  Object.fromEntries(INTERVIEWABLE_STAGES.map((s) => [s,
    REC_STAGE_CANDIDATE_OPTIONS.filter((c) => c.status === s)])))
const optionsBusy = ref(false)
const optionsSeq = reqSeq()

const candidateSelectValue = computed({
  get: () => (manualId.value ? '' : form.candidateId),
  set: (v: string) => { if (!manualId.value) form.candidateId = v },
})

// 下拉换装 OaSelect (2026-11-05 统一刀): optgroup 摊平「档位 · 姓名 · 手机」; 空值槽词面照原首项
// (含加载中文案), 模型 string 直挂原 computed; 候选来自接口保持默认可搜索
const candidateSelectOptions = computed(() => [
  { v: '', t: optionsBusy.value ? '候选人加载中…' : '请选择候选人（仅初筛通过/面试中）' },
  ...INTERVIEWABLE_STAGES.flatMap((s) =>
    (stageOptions.value[s] ?? []).map((c) => ({ v: c.id, t: `${stageLabel(s)} · ${c.name} · ${c.mobile}` })),
  ),
])
// 面试形式下拉: 数字 code 桥接 String 入 / Number 出, 词面照原 option
const wayOpts = INTERVIEW_WAY_OPTIONS.map((w) => ({ v: String(w.code), t: w.label }))
function onWay(v: string): void { form.way = Number(v) }

async function loadInterviewable(): Promise<void> {
  const my = optionsSeq.next()
  optionsBusy.value = true
  try {
    await loadStageCandidateOptions()
  } catch (e) {
    if (!optionsSeq.isLatest(my)) return // 竞态守卫: 晚到失败不再弹错
    toast(e instanceof Error && e.message ? e.message : '读取可排面候选人失败，可改用直填候选人 id', 'err')
  } finally {
    if (optionsSeq.isLatest(my)) optionsBusy.value = false // 晚到不关新请求的 loading
  }
}

watch(() => [open.value, props.editRow?.id] as const, ([isOpen]) => {
  if (!isOpen) return
  manualId.value = false
  manualCandidateId.value = ''
  const row = props.editRow
  if (row) {
    // 改档期: 时刻线上形原串直填 (OaDateTimeField 两形都认, 控件单源规整 —— 时间控件全局迁移刀吸收原手拼)
    Object.assign(form, {
      id: row.id,
      candidateId: row.candidateId,
      interviewAt: row.interviewAt,
      way: row.way,
      place: row.place,
      remark: row.remark,
    })
  } else {
    Object.assign(form, {
      id: '', candidateId: '', interviewAt: '', way: INTERVIEW_WAYS.onsite as number, place: '', remark: '',
    })
    void loadInterviewable()
  }
}, { immediate: true })

/** 时刻 v-model 即线上形 (控件单源规整); REC-1061 严格词面只收「yyyy-MM-dd HH:mm」, 提交前截到分钟
 * (原 normalizeInterviewAt 的 T→空格互转已收进控件, 此处只剩后端词面口径 —— 时间控件全局迁移刀) */
async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const candidateId = manualId.value ? manualCandidateId.value.trim() : form.candidateId
  const okMsg = form.id ? '面试档期已更新' : '面试已安排'
  const passed = await submitWithToast(
    () => saveRecruitmentInterview({
      id: form.id,
      candidateId,
      interviewAt: form.interviewAt.slice(0, 16),
      way: form.way,
      place: form.place,
      remark: form.remark,
    }),
    okMsg,
  )
  if (passed) {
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
    module="hr"
    :title="form.id ? '改面试档期' : '新建面试'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <div class="space-y-3.5">
        <OaFormField
          label="候选人"
          required
        >
          <!-- 编辑态候选人定格 (界面上不可改, 提交时照原值带上 —— DTO 必填) -->
          <input
            v-if="editRow"
            class="inp h-9 w-full text-[13px]"
            :value="`${editRow.candidateName}（档位不变）`"
            disabled
          >
          <template v-else>
            <OaSelect
              v-if="!manualId"
              v-model="candidateSelectValue"
              class="w-full"
              size="md"
              :options="candidateSelectOptions"
            />
            <input
              v-else
              v-model="manualCandidateId"
              class="inp h-9 w-full text-[13px]"
              maxlength="20"
              placeholder="候选人 id（数字）"
            >
            <label class="mt-1.5 flex cursor-pointer items-center gap-1.5 text-[12px] text-ink-3">
              <input
                v-model="manualId"
                type="checkbox"
                class="h-4 w-4 accent-accent"
              >
              直接填候选人 id
            </label>
          </template>
        </OaFormField>
        <OaFormField
          label="面试时间"
          required
        >
          <OaDateTimeField
            v-model="form.interviewAt"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>
        <OaFormField
          label="面试形式"
          required
        >
          <OaSelect
            :model-value="String(form.way)"
            class="iw-m"
            size="md"
            :options="wayOpts"
            placeholder=""
            @update:model-value="onWay"
          />
        </OaFormField>
        <OaFormField
          label="面试地点或链接"
          required
        >
          <input
            v-model="form.place"
            class="inp h-9 w-full text-[13px]"
            maxlength="200"
            placeholder="如 总部三楼会议室 A / 视频会议号"
          >
        </OaFormField>
        <OaFormField label="备注">
          <OaTextarea
            v-model="form.remark"
            maxlength="500"
            placeholder="面试官、流程说明等（可空）"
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
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '提交中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
