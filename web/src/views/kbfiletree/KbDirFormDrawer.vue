<script setup lang="ts">
// 公司资料树 新增/重命名目录抽屉 (任务计划 2026-12-16 S4): 新增与改名共用 sm Drawer, open/形态由父层控制
// (照 orgworkplace 区域弹窗「新增/改名一壳」; coding-write-modal 骨架纪律: useResetOnOpen + busy 守卫
// + 提交唯一出口 submitWithToast)。字段级前置闸: 名必填 ≤100 (与后端 KBF-0006/0007 同口径),
// 查库/业务类 (同层重名) 由后端唯一事实源裁决, 拒因走 toast 原句上屏。
import { nextTick, reactive, shallowRef } from 'vue'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { dirAdd, dirRename, KBFILETREE } from '@/data/kbfiletree'
import { submitWithToast } from '@/stores/toast'

const open = defineModel<boolean>('open', { default: false })

/** 父层送进来的目标: id 空 = 新增 (parentId 空 = 根 / 非空 = 子目录); id 非空 = 改名 */
const props = defineProps<{ target: { id: string, parentId: string } }>()
const emit = defineEmits<{ saved: [] }>()

const busy = shallowRef(false)
const formErr = shallowRef('')
const form = reactive<{ name: string }>({ name: '' })
const nameInp = shallowRef<HTMLInputElement | null>(null)
const { isDirty } = useFormDirty(form, open)

/** 改名态的当前名 (target.id 行现值): factory 回填用 */
const currentName = (): string => {
  const id = props.target.id
  if (!id) return ''
  return KBFILETREE.find((r) => r.id === id)?.name ?? ''
}

/** 打开即重置 (不做草稿保留): 抹回初值; 改名态回填当前名 (按 target.id 现查) */
useResetOnOpen(open, () => {
  formErr.value = ''
  form.name = currentName()
  void nextTick(() => nameInp.value?.focus())
})

async function save(): Promise<void> {
  if (busy.value) return
  const name = form.name.trim()
  if (!name) {
    formErr.value = '目录名称不能为空'
    void nextTick(() => nameInp.value?.focus())
    return
  }
  if (name.length > 100) {
    formErr.value = '目录名称不能超过 100 字'
    return
  }
  formErr.value = ''
  busy.value = true
  const isRename = !!props.target.id
  const ok = isRename
    ? await submitWithToast(() => dirRename({ id: props.target.id, name }), '目录已改名')
    : await submitWithToast(() => dirAdd({ parentId: props.target.parentId, name }), '目录已新建')
  if (ok) {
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
    module="admin"
    :title="target.id ? '重命名目录' : (target.parentId ? '新增子目录' : '新增根目录')"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      目录名最长 100 字，同级不能重名
    </template>
    <OaModalCard>
      <OaFormField
        label="目录名称"
        required
        :error="formErr"
      >
        <input
          ref="nameInp"
          v-model="form.name"
          class="inp h-9 w-full text-[13px]"
          maxlength="100"
          placeholder="如：规章制度"
        >
      </OaFormField>
    </OaModalCard>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          取消
        </button>
        <button
          class="btn primary"
          :disabled="busy"
          @click="save"
        >
          {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
    <template
      v-if="formErr"
      #footer-hint
    >
      <span class="text-down">{{ formErr }}</span>
    </template>
  </Drawer>
</template>
