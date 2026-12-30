<script setup lang="ts">
// 职级新增/编辑弹窗 — 照 coding-write-modal 钦定模板
// 三层挂载: 通道必选 → 分组可选 → 职等 1..100; 编码唯一 (ORG-1032) 的后端原句经 data 层折 Error 上屏。
// 校验 (2026-11-14 表单校验补齐刀③): 职级名称必填前端先拦 (字段旁红字 + 聚焦), 照后端 @NotBlank 同源。
import { computed, nextTick, reactive, ref, shallowRef, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  ORG_JOB_CHANNELS, ORG_JOB_GROUPS, saveJobLevel,
  type OrgJobLevelForm, type OrgJobLevelRow,
} from '@/data/org'
import { isReqLen } from '@/biz/validators'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 打开时的编辑对象行; null = 新增 */
  editRow?: OrgJobLevelRow | null
  /** 新增时预设的通道/分组 (从通道/分组行跳进来) */
  presetChannelId?: string
  presetGroupId?: string
}>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const form = reactive<OrgJobLevelForm>({
  id: '', name: '', code: '', channelId: '', groupId: '', grade: 1, sort: 0,
})
const { isDirty } = useFormDirty(form, open)
/** 字段级红字闸: 存错字段键, 空串 = 通过; 照 OrgDeptModal 先例 */
const formErr = shallowRef('')
const nameInp = shallowRef<HTMLInputElement | null>(null)

/** 分组下拉只出所选通道下的分组 (空通道 = 无可选分组) */
const groupOptions = computed(() => ORG_JOB_GROUPS.filter(
  (g) => g.supChannelId === form.channelId,
))

// 下拉换装 OaSelect (2026-11-05 全仓统一刀): 通道原 <option value="" disabled> 请选择通道 →
// 改 placeholder 不加空值槽; 分组头留空值槽 (词面照原「不分组（直挂通道）」), 值域不动
const channelSelectOpts = ORG_JOB_CHANNELS.map((c) => ({ v: c.id, t: c.name }))
const groupSelectOpts = computed(() => [
  { v: '', t: '不分组（直挂通道）' },
  ...groupOptions.value.map((g) => ({ v: g.id, t: g.name })),
])

watch(() => props.editRow, (row) => {
  if (row) {
    Object.assign(form, {
      id: row.id, name: row.name, code: row.code,
      channelId: row.channelId, groupId: row.groupId,
      grade: row.grade || row.levelNo || 1, sort: row.sort,
    })
  } else {
    Object.assign(form, {
      id: '', name: '', code: '',
      channelId: props.presetChannelId || ORG_JOB_CHANNELS[0]?.id || '',
      groupId: props.presetGroupId || '', grade: 1, sort: 0,
    })
  }
}, { immediate: true })

/** 换通道: 原分组不属于新通道则清空, 避免提交后撞 ORG-1065 */
function onChannelChange(): void {
  if (!groupOptions.value.some((g) => g.id === form.groupId)) form.groupId = ''
}

async function save(): Promise<void> {
  if (busy.value) return
  // 必填闸: 与后端 @NotBlank 同源; 超长由输入框 maxlength(50) 拦, 不在此重复判
  formErr.value = isReqLen(form.name) ? '' : 'name'
  if (formErr.value) {
    nextTick(() => nameInp.value?.focus())
    return
  }
  busy.value = true
  const okMsg = form.id ? '职级已保存' : '职级已新建'
  if (await submitWithToast(() => saveJobLevel({ ...form }), okMsg)) {
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    :title="form.id ? '编辑职级' : '新增职级'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="mt-4 space-y-3.5">
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">职级名称<span class="text-down">*</span></label>
        <input
          ref="nameInp"
          v-model="form.name"
          class="inp h-9 w-full text-[13px]"
          maxlength="50"
          placeholder="如 高级工程师"
        >
        <p
          v-if="formErr === 'name'"
          class="mt-1 text-[12px] text-down"
        >
          必填
        </p>
      </div>
      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">所属通道<span class="text-down">*</span></label>
          <OaSelect
            v-model="form.channelId"
            class="w-full"
            size="md"
            :options="channelSelectOpts"
            placeholder="请选择通道"
            @update:model-value="onChannelChange"
          />
          <p
            v-if="!ORG_JOB_CHANNELS.length"
            class="mt-1 text-[11.5px] text-warn"
          >
            还没有通道
          </p>
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">所属分组</label>
          <OaSelect
            v-model="form.groupId"
            class="w-full"
            size="md"
            :disabled="!form.channelId || !groupOptions.length"
            :options="groupSelectOpts"
          />
        </div>
      </div>
      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">职等<span class="text-down">*</span></label>
          <input
            v-model.number="form.grade"
            class="inp h-9 w-full text-[13px]"
            type="number"
            min="1"
            max="100"
          >
          <p class="mt-1 text-[11.5px] text-ink-3">
            1~100，数值越大层级越高
          </p>
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">职级编码</label>
          <input
            v-model="form.code"
            class="inp h-9 w-full text-[13px]"
            maxlength="30"
            placeholder="如 P5，可留空"
          >
        </div>
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">排序值</label>
        <input
          v-model.number="form.sort"
          class="inp h-9 w-full text-[13px]"
          type="number"
        >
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
          :disabled="busy || !form.channelId"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
