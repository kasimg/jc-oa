<script setup lang="ts">
// 公司资料树 根目录密码抽屉 (2026-12-17 追加): unlock (输入目录密码解锁本会话查看/下载) 与
// manage (创建人/管理员 设/改/清密码) 双模式共用 sm Drawer (照 KbDirFormDrawer / sysadmin 重置密码
// 先例: useResetOnOpen + busy 守卫 + 提交唯一出口 submitWithToast; 后端 KBF-0018~0020 原句经 toast 上屏)。
import { nextTick, reactive, shallowRef } from 'vue'
import { KeyRound, Lock } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { dirSetPwd, dirUnlock } from '@/data/kbfiletree'
import { submitWithToast } from '@/stores/toast'

const open = defineModel<boolean>('open', { default: false })

/** 目标: 目录 id/name/创建人名 (解锁态展示, 方便向创建人索取密码)/是否已设密码 (manage 态显清除钮) */
const props = defineProps<{
  mode: 'unlock' | 'manage'
  target: { id: string, name: string, createdByName: string, hasPassword: boolean }
}>()
const emit = defineEmits<{ done: [], clear: [] }>()

const busy = shallowRef(false)
const formErr = shallowRef('')
const form = reactive<{ password: string }>({ password: '' })
const pwdInp = shallowRef<HTMLInputElement | null>(null)
const { isDirty } = useFormDirty(form, open)

/** 打开即重置 (不做草稿保留), 聚焦密码框 */
useResetOnOpen(open, () => {
  formErr.value = ''
  form.password = ''
  void nextTick(() => pwdInp.value?.focus())
})

async function save(): Promise<void> {
  if (busy.value) return
  const pwd = form.password
  if (!pwd || !pwd.trim()) {
    formErr.value = '目录密码不能为空'
    void nextTick(() => pwdInp.value?.focus())
    return
  }
  if (props.mode === 'manage' && (pwd.length < 4 || pwd.length > 20)) {
    formErr.value = '目录密码长度须为 4–20 位'
    return
  }
  formErr.value = ''
  busy.value = true
  const isUnlock = props.mode === 'unlock'
  const ok = isUnlock
    ? await submitWithToast(() => dirUnlock({ id: props.target.id, password: pwd }), '目录已解锁')
    : await submitWithToast(() => dirSetPwd({ id: props.target.id, password: pwd }), '目录密码已保存')
  if (ok) {
    emit('done')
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
    :title="mode === 'unlock' ? '输入目录密码' : (target.hasPassword ? '修改目录密码' : '设置目录密码')"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      <template v-if="mode === 'unlock'">
        目录「{{ target.name }}」已设密码
      </template>
      <template v-else>
        密码 4–20 位；设置后未解锁同事只看到目录结构，看不到文件也无法下载
      </template>
    </template>
    <OaModalCard
      v-if="mode === 'unlock'"
      tone="accent"
      body-class="flex items-start gap-2 px-3.5 py-2.5 text-[12.5px] text-ink-2"
    >
      <Lock class="mt-0.5 h-4 w-4 shrink-0 text-accent" />
      <span>创建人：{{ target.createdByName || '—' }}，可向其索取密码</span>
    </OaModalCard>
    <OaModalCard>
      <OaFormField
        :label="mode === 'unlock' ? '目录密码' : '新密码'"
        required
        :error="formErr"
      >
        <input
          ref="pwdInp"
          v-model="form.password"
          type="password"
          class="inp h-9 w-full text-[13px]"
          maxlength="20"
          :placeholder="mode === 'unlock' ? '输入目录密码' : '输入新密码（4–20 位）'"
        >
      </OaFormField>
    </OaModalCard>
    <template #footer>
      <div class="flex items-center justify-between gap-2">
        <button
          v-if="mode === 'manage' && target.hasPassword"
          class="btn"
          :disabled="busy"
          @click="emit('clear')"
        >
          清除密码
        </button>
        <span v-else />
        <div class="flex gap-2">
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
            <KeyRound class="h-3.5 w-3.5" />{{ busy ? '提交中…' : (mode === 'unlock' ? '解锁' : '保存') }}
          </button>
        </div>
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