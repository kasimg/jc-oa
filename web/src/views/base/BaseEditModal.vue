<script setup lang="ts">
// 基地新建/编辑弹窗 (抄 coding-write-modal 钦定模板): 表单与栏位自包含, open 由父层控制。
// 基地优化 A (2026-11-15): 挂接组织节点转必填 —— 只能选边界类型 (分支机构/子公司/分公司,
// BASE_DEPT_CATEGORIES) 且未被其他基地占用的节点 (已占剔除 = 后端 BASE-1004 一对一闸的前端预筛);
// 编码仍服务端自动生成 (BASE-NNN, 建档后稳定不随编辑变更), 状态默认启用 (启停走列表行内开关)。
// 打开即取组织树 (D4②), 失败静默留旧树 —— 候选空时后端闸兜底。
import { computed, reactive, shallowRef } from 'vue'
import { Save, X } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { baseDeptOptions, saveBase, type BaseRow, type BaseSaveInput } from '@/data/base'
import { ensureOrgBoot } from '@/data/org'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{ editId?: string, row?: BaseRow | null }>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = shallowRef(false)
const rebindConfirmOpen = shallowRef(false)
const form = reactive<BaseSaveInput>({ id: '', name: '', deptId: '', status: 1, remark: '' })
const { isDirty } = useFormDirty(form, open)

const deptOpts = computed(() => baseDeptOptions(form.deptId))
const needsRebindConfirm = computed(() =>
  Boolean(props.row?.operatingEnabled && form.id && form.deptId && form.deptId !== props.row.deptId),
)

// 打开即重置: 先抹初值再按父层传来的行回填 (同 cms 模板; 不做草稿保留)
useResetOnOpen(open, () => {
  rebindConfirmOpen.value = false
  void ensureOrgBoot().catch(() => {}) // 挂接候选打开即拉 (D4②), 失败静默留旧树
  if (props.row) {
    Object.assign(form, {
      id: props.row.id, name: props.row.baseName, deptId: props.row.deptId,
      status: props.row.status, remark: props.row.remark,
    })
  } else {
    Object.assign(form, { id: '', name: '', deptId: '', status: 1, remark: '' })
  }
})

async function commitSave(confirmRebind: boolean): Promise<void> {
  if (busy.value) return
  busy.value = true
  const okMsg = form.id ? '基地档案已保存' : '基地已建档'
  if (await submitWithToast(() => saveBase({ ...form, confirmRebind }), okMsg)) {
    rebindConfirmOpen.value = false
    emit('saved')
    open.value = false
  }
  busy.value = false
}

async function save(): Promise<void> {
  if (busy.value) return
  if (needsRebindConfirm.value) {
    rebindConfirmOpen.value = true
    return
  }
  await commitSave(false)
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    :title="form.id ? '编辑基地' : '新建基地'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      编码自动生成, 新建基地默认启用; 挂接组织决定成员候选范围
    </template>
    <OaModalCard>
      <div class="space-y-3.5">
        <OaFormField
          label="基地名称"
          required
        >
          <input
            v-model="form.name"
            class="inp h-9 w-full text-[13px]"
            maxlength="100"
            placeholder="如 肇庆基地"
          >
        </OaFormField>
        <OaFormField
          label="挂接组织"
          required
        >
          <OaSelect
            v-model="form.deptId"
            class="w-full"
            size="md"
            placeholder="选分公司/子公司/分支机构"
            :options="deptOpts"
          />
        </OaFormField>
        <OaFormField label="备注">
          <OaTextarea
            v-model="form.remark"
            maxlength="500"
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
          <X class="mr-1 h-3.5 w-3.5" />取消
        </button>
        <button
          class="btn primary"
          :disabled="busy"
          @click="save"
        >
          <Save class="mr-1 h-3.5 w-3.5" />{{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>

  <ConfirmBox
    v-if="rebindConfirmOpen"
    title="确认调整已启用基地的绑定组织？"
    ok-text="确认调整"
    ok-variant="primary"
    consequence="改绑须通过三互斥校验，且仅影响后续实时花名册与新考勤组圈人，不改写任何历史业务记录与封账快照的基地归属。"
    :busy="busy"
    @close="rebindConfirmOpen = false"
    @ok="commitSave(true)"
  />
</template>
