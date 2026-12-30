<script setup lang="ts">
// 招聘职位新增/编辑弹窗 — 照 coding-write-modal 钦定模板
// 字段面照 RecruitmentJobSaveRequest 实有键 (岗位/对外名/人数/职责文案/投放渠道)。
// 在招开关不在本表单 —— 只经列表「停招/开始招聘」toggle 改 (同候选人档位只经流转的纪律);
// 岗位查无 (REC-1051)/一岗一在招档 (REC-1052)/人数 1~999 (REC-1053)/渠道失效 (REC-1056)
// 以后端原句为准, 前端只做必填与值域薄预检。岗位下拉吃 org 现成读接口 GET /api/org/positions。
import { computed, reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaChoiceField from '@/components/OaChoiceField.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { loadOrgPositionOptions, ORG_DEPT_TREE, ORG_POSITION_OPTIONS } from '@/data/org'
import { REC_CHANNELS, saveRecruitmentJob, type RecruitmentJobForm, type RecruitmentJobRow } from '@/data/recruitment'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 打开时的编辑对象行 (职位列表「编辑」传入); null = 新增 */
  editRow?: RecruitmentJobRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

const EMPTY: RecruitmentJobForm = {
  id: '', positionId: '', title: '', headcount: 1, dutyRequire: '', channelIds: [],
}
const form = reactive<RecruitmentJobForm>({ ...EMPTY })
const { isDirty } = useFormDirty(form, open)

/** 部门 id → 名称 (候选行窄投影只带 departmentId, 词面用 org 树反查) */
const deptName = (id: string): string => {
  const find = (nodes: typeof ORG_DEPT_TREE): string => {
    for (const n of nodes) {
      if (n.id === id) return n.name
      const hit = find(n.children)
      if (hit) return hit
    }
    return ''
  }
  return find(ORG_DEPT_TREE)
}

/** 关联岗位下拉选项 (OaSelect): 空值槽 = 请选择岗位; 标签带部门词面 (原 option 同款) */
const positionSelectOptions = computed(() => [
  { v: '', t: '请选择岗位' },
  ...ORG_POSITION_OPTIONS.map((p) => ({ v: p.id, t: `${p.name}（${deptName(p.departmentId) || '未挂部门'}）` })),
])

/** 启用中的投放渠道 (REC_CHANNELS 响应式, 过滤收 computed; 派生不进模板) */
const enabledChannels = computed(() => REC_CHANNELS.filter((x) => x.enabled))

/** 投放渠道勾选组选项 (OaChoiceField 契约 { v, t }) */
const channelOpts = computed(() => enabledChannels.value.map((c) => ({ v: c.id, t: c.name })))

watch(() => [open.value, props.editRow?.id] as const, ([isOpen]) => {
  if (!isOpen) return
  const row = props.editRow
  if (row) {
    Object.assign(form, {
      id: row.id,
      positionId: row.positionId,
      title: row.title,
      headcount: row.headcount,
      dutyRequire: row.dutyRequire,
      channelIds: [...row.channelIds],
    })
  } else {
    Object.assign(form, EMPTY)
    form.channelIds = []
  }
  // 岗位候选换水 (数据源单源刀): 打开即拉候选端点, 静默兜底 (D4②)
  void loadOrgPositionOptions().catch(() => undefined)
}, { immediate: true })

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const okMsg = form.id ? '招聘职位已保存' : '招聘职位已新建'
  if (await submitWithToast(() => saveRecruitmentJob({ ...form }), okMsg)) {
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
    :title="form.id ? '编辑招聘职位' : '新增招聘职位'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="mt-4 space-y-3.5">
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">关联岗位<span class="text-down">*</span></label>
        <OaSelect
          v-model="form.positionId"
          class="w-full"
          size="md"
          :options="positionSelectOptions"
        />
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">对外职位名称</label>
        <input
          v-model="form.title"
          class="inp h-9 w-full text-[13px]"
          maxlength="100"
          placeholder="留空 = 用岗位名"
        >
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">招聘人数<span class="text-down">*</span></label>
        <input
          v-model.number="form.headcount"
          class="inp h-9 iw-s text-[13px]"
          type="number"
          min="1"
          max="999"
        >
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">职责与要求</label>
        <OaTextarea
          v-model="form.dutyRequire"
          maxlength="1000"
          placeholder="岗位职责、任职要求（可空）"
        />
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">投放渠道</label>
        <p
          v-if="!REC_CHANNELS.length"
          class="text-[12px] text-ink-3"
        >
          还没有招聘渠道。
        </p>
        <OaChoiceField
          v-else
          v-model="form.channelIds"
          type="check"
          layout="row"
          :options="channelOpts"
        />
      </div>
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
          :disabled="busy"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
