<script setup lang="ts">
// 消息模板编辑抽屉 (右侧 wide 抽屉, 原站 .drawer.wide = min(880px,96vw)) — 对照 docs/shots/sync/sync-ref-system-msgtpl-edit.png
// 变量白名单制: 只能插入该模板的变量; 后端按代码登记契约校验占位符集合, 保存成功后立即对下一条消息生效。
import { computed, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { toast } from '@/stores/toast'
import { renderTpl, saveMsgTplRow, type MsgTplRow } from '@/data/system'

const props = defineProps<{ tpl: MsgTplRow | null }>()
const emit = defineEmits<{ close: []; saved: [msg: string] }>()

const title = ref('')
const body = ref('')
const same = ref('')
const err = ref('')
const busy = ref(false)
const bodyEl = ref<HTMLTextAreaElement | null>(null)
const { isDirty } = useFormDirty(
  () => ({ title: title.value, body: body.value }),
  () => !!props.tpl,
)

watch(() => props.tpl, (t) => {
  if (!t) return
  title.value = t.title
  body.value = t.content
  same.value = ''
  err.value = ''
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
  err.value = ''
  if (title.value.trim() === t.title.trim() && body.value.trim() === t.content.trim()) {
    same.value = '文案没有变化'
    return
  }
  busy.value = true
  try {
    await saveMsgTplRow(t.k, title.value, body.value)
    toast('模板文案已保存')
    emit('saved', `${t.name}：文案已保存，下一条触发的消息即使用新文案`)
  } catch (e) {
    const text = e instanceof Error ? e.message : String(e)
    err.value = text
    toast(text, 'err')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <!-- 壳收编通用 Drawer (Z2e): size=md 宽 880 / 窄窗封顶已进壳 (K1) / 头字号随壳 22px→20px / 内容区自滚 (max-h-full 内滚, header·footer 定住) -->
  <Drawer
    v-if="tpl"
    :open="true"
    :title="`编辑消息模板： ${tpl.name}`"
    size="md"
    :dirty="isDirty"
    :busy="busy"
    @close="emit('close')"
  >
    <template #subtitle>
      {{ tpl.k }} · 消息类型「{{ tpl.type }}」
    </template>

    <div class="max-h-full overflow-y-auto">
      <div class="mb-4">
        <label class="text-[12.5px] font-semibold text-ink-2">标题 <span class="text-down">*</span></label>
        <input
          v-model="title"
          class="inp mt-1.5 h-9 w-full text-[13px]"
        >
      </div>
      <div class="mb-5">
        <label class="text-[12.5px] font-semibold text-ink-2">正文 <span class="text-down">*</span></label>
        <OaTextarea
          ref="bodyEl"
          v-model="body"
          class="mt-1.5"
          placeholder="正文，可用下方变量"
        />
      </div>

      <div class="mb-5">
        <div class="mb-3 text-[13px] text-ink-2">
          可用变量
        </div>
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
      </div>

      <div class="rounded-[10px] bg-panel-2 px-4 py-3.5">
        <div class="mb-2 text-[13px] text-ink-2">
          预览
        </div>
        <div class="text-[13px] font-semibold text-ink">
          {{ previewTitle }}
        </div>
        <div class="mt-1 text-[13px] leading-[1.7] text-ink-3">
          {{ previewBody }}
        </div>
      </div>
      <div
        v-if="same"
        class="mt-3 text-[12.5px] font-semibold text-ink-3"
      >
        {{ same }}
      </div>
      <div
        v-if="err"
        class="mt-3 text-[12.5px] font-semibold text-down"
      >
        {{ err }}
      </div>
    </div>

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
