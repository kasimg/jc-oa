<script setup lang="ts">
// 项目催办弹窗 (F73, 0924-01 起「直落」改弹窗; BR-PRO-20: 纯通知不改流程状态、不限次数、每次留痕)
// 预填取消息模板「项目催办」(系统配置→消息模板); PM 临时改的一句话只影响这一次
// 触达账号按本仓演示口径: 邀约建号档 (createdAt 非空) 有 1 个账号, 存量导入档未开号 (供应商列表页同口径)
import { computed, reactive, ref, watch } from 'vue'
import { Send, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { supName } from '@/data/settles'
import { accountOf, SUPPLIERS } from '@/data/suppliers'
import { msgTplOf, renderTpl } from '@/data/system'
import { urgeSupplier, type Project } from '@/data/projects'
import { sessionName } from '@/utils/format'
import { toast } from '@/stores/toast'

const props = defineProps<{ open: boolean; project: Project | null; sup: string }>()
const emit = defineEmits<{ close: []; saved: [count: number] }>()

const f = reactive({ title: '', body: '' })
const { isDirty } = useFormDirty(f, () => props.open && !!props.project)
const err = ref('')
const titleInp = ref<HTMLInputElement | null>(null)

const supRow = computed(() => SUPPLIERS.find((x) => x.id === props.sup) || null)
/** 主/备对接人 —— 催办只发这两位 (SRC urgeContacts 同口径) */
const urgeNames = computed(() =>
  (supRow.value?.contacts ?? [])
    .filter((c) => c.role === '主对接人' || c.role === '备用对接人')
    .map((c) => `${c.name}（${c.role}）`),
)
/** 触达账号 (演示口径, 见文件头) */
const urgeUsers = computed(() => {
  const s = supRow.value
  if (!s || !s.createdAt) return []
  const acct = accountOf(s.id)
  return acct ? [acct] : []
})
const last = computed(() =>
  (props.project?.urges ?? []).find((u) => u.sup === props.sup) ?? null,
)

watch(() => [props.open, props.sup] as const, () => {
  if (!props.open || !props.project) return
  const tpl = msgTplOf('proj.urge')
  const vars = {
    项目: props.project.name,
    供应商: supName(props.sup),
    发起人: sessionName(),
    事项: '请尽快推进当前进度并按时填报日报',
    期望完成时间: '本周内',
  }
  f.title = tpl ? renderTpl(tpl.title, vars) : ''
  f.body = tpl ? renderTpl(tpl.body, vars) : ''
  err.value = ''
})

async function send(): Promise<void> {
  const p = props.project
  if (!p) return
  const t = f.title.trim()
  const b = f.body.trim()
  if (!t || !b) {
    // 必填落字段旁红字 (显示在缺的那几个字段下), 聚焦第一个
    err.value = 'req'
    if (!t) titleInp.value?.focus()
    return
  }
  const to = urgeUsers.value
  if (!to.length) { toast('该供应商还没有任何账号，催办发不出去 —— 先请商务开通', 'err'); return }
  err.value = ''
  try {
    await urgeSupplier(p.id, { sup: props.sup, supName: supName(props.sup), title: t, body: b, to })
    emit('saved', to.length)
  } catch (e) {
    toast(e instanceof Error ? e.message : String(e), 'err')
  }
}
</script>

<template>
  <Drawer
    :open="open && !!project"
    size="sm"
    title="发起催办"
    :dirty="isDirty"
    @close="emit('close')"
  >
    <template #subtitle>
      {{ project?.name }} · {{ sup ? supName(sup) : '' }}
    </template>

    <OaModalCard>
      <div class="divide-y divide-line rounded-[9px] border border-line">
        <div class="flex items-center justify-between px-4 py-[9px] text-[13px]">
          <span class="text-ink-3">供应商</span>
          <span class="font-semibold text-ink">{{ supName(sup) }}</span>
        </div>
        <div class="flex items-center justify-between gap-6 px-4 py-[9px] text-[13px]">
          <span class="shrink-0 text-ink-3">接收人</span>
          <span class="text-right text-ink">{{ urgeNames.length ? urgeNames.join('、') : '该供应商没维护主 / 备对接人，按规则退回它的全部账号' }}</span>
        </div>
        <div class="flex items-center justify-between px-4 py-[9px] text-[13px]">
          <span class="text-ink-3">触达账号</span>
          <span class="font-semibold text-ink">{{ urgeUsers.length ? `${urgeUsers.length} 个` : '没有可用账号' }}</span>
        </div>
      </div>

      <div class="mt-4 space-y-4">
        <OaFormField
          label="标题"
          required
          :error="err === 'req' && !f.title.trim() ? '标题必填' : ''"
        >
          <input
            ref="titleInp"
            v-model="f.title"
            class="inp h-10 w-full text-[13px]"
          >
        </OaFormField>
        <OaFormField
          label="内容"
          required
          :error="err === 'req' && !f.body.trim() ? '内容必填' : ''"
        >
          <OaTextarea v-model="f.body" />
        </OaFormField>
      </div>

      <div
        v-if="last"
        class="mt-3 text-[12px] text-ink-3"
      >
        上次催办：{{ last.at }} · {{ last.by }} · {{ last.title }}
      </div>
    </OaModalCard>

    <template #footer-hint>
      <span
        v-if="err === 'req' && (!f.title.trim() || !f.body.trim())"
        class="text-[12.5px] font-semibold text-down"
      >请填写必填项</span>
    </template>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          @click="send"
        >
          <Send class="h-3.5 w-3.5" /> 发送催办
        </button>
      </div>
    </template>
  </Drawer>
</template>
