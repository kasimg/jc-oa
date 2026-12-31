<script setup lang="ts">
// 消息模板编辑抽屉 (右侧 wide 抽屉, 原站 .drawer.wide = min(880px,96vw)) — 对照 docs/shots/sync/sync-ref-system-msgtpl-edit.png
// 变量白名单制: 只能插入该模板的变量; 后端按代码登记契约校验占位符集合, 保存成功后立即对下一条消息生效。
import { computed, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useDialogForm } from '@/composables/useDialogForm'
import { useFormDirty } from '@/composables/useFormDirty'
import { toast } from '@/stores/toast'
import { renderTpl, saveMsgTplRow, type MsgTplRow } from '@/data/system'

const props = defineProps<{ tpl: MsgTplRow | null }>()
const emit = defineEmits<{ close: []; saved: [msg: string] }>()

const title = ref('')
const body = ref('')
const same = ref('')
const bodyEl = ref<HTMLTextAreaElement | null>(null)
const { isDirty } = useFormDirty(
  () => ({ title: title.value, body: body.value }),
  () => !!props.tpl,
)

const { err, saving: busy, reset: resetErr, run: submitTpl } = useDialogForm({
  act: async () => {
    const t = props.tpl!
    await saveMsgTplRow(t.k, title.value, body.value)
    return t.name
  },
  after: (name) => {
    toast('模板文案已保存')
    emit('saved', `${name}：文案已保存，下一条触发的消息即使用新文案`)
  },
  onError: (msg) => toast(msg, 'err'),
})

watch(() => props.tpl, (t) => {
  if (!t) return
  title.value = t.title
  body.value = t.content
  same.value = ''
  resetErr()
}, { immediate: true })

const sample = computed<Record<string, string>>(() => Object.fromEntries(
  (props.tpl?.varContracts ?? []).map((v) => [v.name, v.sample || `〈${v.name}〉`]),
))
const previewTitle = computed(() => (props.tpl ? renderTpl(title.value, sample.value) : ''))
const previewBody = computed(() => (props.tpl ? renderTpl(body.value, sample.value) : ''))

function insert(v: string): void {
  body.value += varToken(v)
  bodyEl.value?.focus()
}

/** 变量占位写法 {变量名} — 抽成函数避免模板插值里的花括号撞 vue 解析 */
function varToken(v: string): string {
  return `{${v}}`
}

async function save(): Promise<void> {
  const t = props.tpl
  if (!t || busy.value) return
  same.value = ''
  if (title.value.trim() === t.title.trim() && body.value.trim() === t.content.trim()) {
    same.value = '文案没有变化'
    return
  }
  await submitTpl()
}
</script>

<template>
  <!-- 壳收编通用 Drawer (Z2e): size=md 宽 880 / 窄窗封顶已进壳 (K1) / 头字号随壳 22px→20px / 内容区自滚 (max-h-full 内滚, header·footer 定住) -->
  <Drawer
    v-if="tpl"
    :open="true"
    module="system"
    :title="`编辑消息模板： ${tpl.name}`"
    size="md"
    :dirty="isDirty"
    :busy="busy"
    @close="emit('close')"
  >
    <template #subtitle>
      {{ tpl.k }} · 消息类型「{{ tpl.type }}」
    </template>

    <OaModalCard
      title="模板文案"
      body-class="space-y-3.5"
    >
      <OaFormField
        label="标题"
        required
        span="full"
      >
        <input
          v-model="title"
          class="inp h-9 w-full text-[13px]"
        >
      </OaFormField>
      <OaFormField
        label="正文"
        required
        span="full"
      >
        <OaTextarea
          ref="bodyEl"
          v-model="body"
          placeholder="正文，可用下方变量"
        />
      </OaFormField>
    </OaModalCard>

    <OaModalCard title="可用变量">
      <div class="flex flex-wrap gap-x-3 gap-y-2">
        <button
          v-for="v in tpl.varContracts"
          :key="v.name"
          class="inline-flex h-[28px] cursor-pointer items-center gap-[5px] rounded-[9px] px-[10px] text-[12px] font-semibold text-accent transition-colors hover:bg-panel-2"
          :title="`${v.label} · ${v.type}`"
          @click="insert(v.name)"
        >
          {{ varToken(v.name) }}
          <span class="font-normal text-ink-3">{{ v.label }}</span>
        </button>
      </div>
    </OaModalCard>

    <OaModalCard
      tone="accent"
      body-class="space-y-1.5"
    >
      <div class="text-[12px] font-semibold text-ink-2">
        预览
      </div>
      <div class="text-[13px] font-semibold text-ink">
        {{ previewTitle }}
      </div>
      <div class="text-[13px] leading-[1.7] text-ink-3">
        {{ previewBody }}
      </div>
    </OaModalCard>

    <template
      v-if="err || same"
      #footer-hint
    >
      <span
        class="text-[12px] font-semibold"
        :class="err ? 'text-down' : 'text-ink-3'"
      >{{ err || same }}</span>
    </template>

    <template #footer>
      <div class="flex items-center justify-end gap-2">
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-4 w-4" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="busy"
          @click="save"
        >
          <Check class="h-4 w-4" /> {{ busy ? '保存中…' : '保存并生效' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
