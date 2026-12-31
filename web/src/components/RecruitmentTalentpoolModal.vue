<script setup lang="ts">
// 人才库入池/整新弹窗 — add 与 update 合一复用, 照 coding-write-modal 钦定模板
// 字段面照 RecruitmentTalentpoolAddRequest / UpdateRequest: 入池带 candidateId, 整新带池位 id (不换候选人挂靠);
// tags 为全量覆盖语义 (空数组 = 清标签), 单项 ≤20 字由输入框 maxlength 兜、后端 REC-1083/@Size 双闸;
// 入池档位闸 (只终局档 32/43/54, REC-1081) 与一人一池位 (REC-1082) 以后端为准 ——
// 下拉默认只列终局档候选人 (展示侧预判少点一次死钮), 另留直填 id 入口, 被拒原句经 submitWithToast 上屏。
import { computed, reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  POOLABLE_STAGES, addRecruitmentTalentpool, loadStageCandidateOptions, REC_STAGE_CANDIDATE_OPTIONS,
  stageLabel, updateRecruitmentTalentpool,
  type RecruitmentCandidateRow, type RecruitmentStageCandidateOption, type RecruitmentTalentpoolRow,
} from '@/data/recruitment'
import { reqSeq } from '@/utils/reqSeq'
import { submitWithToast, toast } from '@/stores/toast'

const props = defineProps<{
  /** 打开时的编辑对象行 (人才库列表「编辑」传入); null = 入池新建 */
  editRow?: RecruitmentTalentpoolRow | null
  /** 候选人行快捷入口预带 (候选人页签「入池」钮传入); null = 未预选 */
  presetCandidate?: RecruitmentCandidateRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

const form = reactive<{ id: string; candidateId: string; remark: string }>({ id: '', candidateId: '', remark: '' })
const tags = ref<string[]>([])
const tagDraft = ref('')

const manualId = ref(false)
const manualCandidateId = ref('')
const { isDirty } = useFormDirty(
  () => ({
    ...form,
    tags: tags.value,
    tagDraft: tagDraft.value,
    manualId: manualId.value,
    manualCandidateId: manualCandidateId.value,
  }),
  open,
)

// 终局档候选人 (数据源单源刀: 候选端点全阶段一次下发, 前端按档位过滤)
const poolableOptions = computed<Record<number, RecruitmentStageCandidateOption[]>>(() =>
  Object.fromEntries(POOLABLE_STAGES.map((s) => [s,
    REC_STAGE_CANDIDATE_OPTIONS.filter((c) => c.status === s)])))
const optionsBusy = ref(false)
const optionsSeq = reqSeq()

const isEdit = computed(() => Boolean(form.id))

const candidateSelectValue = computed({
  get: () => (manualId.value ? '' : form.candidateId),
  set: (v: string) => { if (!manualId.value) form.candidateId = v },
})

/** 候选人下拉选项 (OaSelect): 空值槽词面随加载态切换; 原 optgroup 档位分组摊平成标签前缀
 *  (档位 · 姓名 · 手机, 信息不丢且可打字搜档位)。选中但不在已加载终局档列表里时
 *  (预带行过期/读失败), 合成一枚兜底选项避免显示空白 */
const candidateSelectOptions = computed(() => {
  const head = { v: '', t: optionsBusy.value ? '候选人加载中…' : '请选择候选人（仅终局档）' }
  const flat = POOLABLE_STAGES.flatMap((code) => (poolableOptions.value[code] ?? []).map((c) => ({
    v: c.id, t: `${stageLabel(code)} · ${c.name} · ${c.mobile}`,
  })))
  const currentId = manualId.value ? '' : form.candidateId
  if (currentId && !flat.some((o) => o.v === currentId)) {
    const name = props.editRow?.candidateName ?? props.presetCandidate?.name ?? `id ${currentId}`
    return [head, { v: currentId, t: name }, ...flat]
  }
  return [head, ...flat]
})

async function loadPoolable(): Promise<void> {
  const my = optionsSeq.next()
  optionsBusy.value = true
  try {
    await loadStageCandidateOptions()
  } catch (e) {
    if (!optionsSeq.isLatest(my)) return // 竞态守卫: 晚到失败不再弹错
    toast(e instanceof Error && e.message ? e.message : '读取终局档候选人失败，可改用直填候选人 id', 'err')
  } finally {
    if (optionsSeq.isLatest(my)) optionsBusy.value = false // 晚到不关新请求的 loading
  }
}

watch(() => [open.value, props.editRow?.id, props.presetCandidate?.id] as const, ([isOpen]) => {
  if (!isOpen) return
  manualId.value = false
  manualCandidateId.value = ''
  tagDraft.value = ''
  const row = props.editRow
  if (row) {
    Object.assign(form, { id: row.id, candidateId: row.candidateId, remark: row.remark })
    tags.value = [...row.tags]
    return
  }
  Object.assign(form, { id: '', candidateId: props.presetCandidate?.id ?? '', remark: '' })
  tags.value = []
  void loadPoolable()
}, { immediate: true })

function addTagDraft(): void {
  const t = tagDraft.value.trim()
  if (!t) return
  if (tags.value.includes(t)) {
    tagDraft.value = ''
    return
  }
  tags.value = [...tags.value, t]
  tagDraft.value = ''
}

function removeTag(t: string): void {
  tags.value = tags.value.filter((x) => x !== t)
}

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const candidateId = manualId.value ? manualCandidateId.value.trim() : form.candidateId
  const okMsg = form.id ? '人才库信息已更新' : '候选人已入池'
  const act = form.id
    ? () => updateRecruitmentTalentpool({ id: form.id, candidateId: '', tags: tags.value, remark: form.remark })
    : () => addRecruitmentTalentpool({ id: '', candidateId, tags: tags.value, remark: form.remark })
  const passed = await submitWithToast(act, okMsg)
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
    :title="isEdit ? '整新人才库信息' : '候选人入池'"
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
          <!-- 整新不换人 (池位 = 沉淀位); 入池态可选/直填 -->
          <input
            v-if="editRow"
            class="inp h-9 w-full text-[13px]"
            :value="`${editRow.candidateName}（${editRow.mobile || '—'}）编辑不换人，换人须出池重入`"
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
        <OaFormField label="标签">
          <div
            v-if="tags.length"
            class="mb-2 flex flex-wrap gap-1.5"
          >
            <span
              v-for="t in tags"
              :key="t"
              class="tag-chip"
            >
              {{ t }}
              <button
                class="text-ink-3 hover:text-down"
                :title="`移除标签「${t}」`"
                @click="removeTag(t)"
              >
                <X class="h-3 w-3" />
              </button>
            </span>
          </div>
          <div class="flex gap-2">
            <input
              v-model="tagDraft"
              class="inp h-9 w-full text-[13px]"
              maxlength="20"
              placeholder="输入标签后回车添加（每项 ≤20 字，最多 50 项）"
              @keyup.enter.prevent="addTagDraft"
            >
            <button
              class="btn sm shrink-0"
              @click="addTagDraft"
            >
              添加
            </button>
          </div>
        </OaFormField>
        <OaFormField label="备注">
          <OaTextarea
            v-model="form.remark"
            maxlength="500"
            :placeholder="isEdit ? '池内整新说明（留空 = 清空备注）' : '入池原因，如下次可捞的岗位方向（可空）'"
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
