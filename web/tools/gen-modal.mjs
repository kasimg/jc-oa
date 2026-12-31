// 写操作弹窗骨架生成器（配方 W1 coding-write-modal 的可执行派生，2026-10-20 刀3）。
// 模板正文单源在 web/AGENTS.md —— 改骨架必须两处同改，
// tests/toast-t5.test.ts「模板与生成器不分叉」钉住共同不变量（门面在场、手写 catch 不在场）。
// 用法: node tools/gen-modal.mjs --name ProjFooModal --title 新增XX --ok 已建档 --edit-ok XX已保存 \
//         --fn saveFoo --mod foo --fields 名称:text,金额:number,备注:textarea
// 只落新组件文件（已存在即拒，不覆盖）；data 层函数与父层接线打印到 stdout 由人粘 ——
// 生成器不猜域内已有符号，也不改已有文件，骨架里的 TODO 必须手工补完再提交。
import { existsSync, writeFileSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const WEB = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const REQUIRED = ['name', 'title', 'ok', 'fn', 'mod', 'fields']
const FIELD_TYPES = { text: 'input', number: 'input', textarea: 'textarea', date: 'OaDateField', select: 'OaSelect' }

function fail(msg) {
  console.error(`gen-modal: ${msg}`)
  process.exit(1)
}

function parseArgs(argv) {
  const out = { 'edit-ok': '' }
  for (let i = 0; i < argv.length; i += 1) {
    const key = argv[i]
    if (!key.startsWith('--')) continue
    const value = argv[i + 1]
    if (value === undefined || value.startsWith('--')) fail(`${key} 缺值`)
    out[key.slice(2)] = value
    i += 1
  }
  for (const k of REQUIRED) {
    if (!out[k]) fail(`缺 --${k}（看本文件头注释的用法行）`)
  }
  if (!/^[A-Z][A-Za-z0-9]*$/.test(out.name)) fail('--name 必须大驼峰，如 ProjFooModal')
  if (!/^[a-z][A-Za-z0-9]*$/.test(out.fn)) fail('--fn 必须小驼峰（data 层写函数名），如 saveFoo')
  if (!/^[a-z][a-z0-9-]*$/.test(out.mod)) fail('--mod 是 data 模块文件名，如 foo / projfoos')
  if (!out.ok.includes('已')) fail('--ok 回执按红线句式「已+动词+对象」或「对象+已+动词」，如 已建档 / 档案已保存')
  return out
}

/** 字段三项式 标签:键:类型 / 两项式 标签:类型 / 一项式 标签 —— 中文标签猜不出英文标识符，缺键就退成 fieldN 并提示改名 */
function parseFields(raw) {
  const fields = raw.split(',').map((s) => s.trim()).filter(Boolean).map((piece, i) => {
    const parts = piece.split(':')
    const label = parts[0]
    if (!label) fail(`字段写成 标签[:键[:类型]]，收到「${piece}」`)
    let key = ''
    let type = 'text'
    for (const p of parts.slice(1)) {
      if (p in FIELD_TYPES) type = p
      else if (/^[a-z][A-Za-z0-9]*$/.test(p)) key = p
      else fail(`字段键要小驼峰、类型只认 ${Object.keys(FIELD_TYPES).join('/')}，收到「${piece}」`)
    }
    if (!key) key = /^[A-Za-z][A-Za-z0-9]*$/.test(label) ? camel(label) : `field${i + 1}`
    return { label, type, key, guessed: !parts.slice(1).some((p) => /^[a-z]/.test(p) && !(p in FIELD_TYPES)) }
  })
  if (!fields.length) fail('--fields 至少一项')
  return fields
}

function camel(label) {
  return label.replace(/[^A-Za-z0-9\u4e00-\u9fa5]/g, '').replace(/^./, (c) => c.toLowerCase())
}

function fieldBlock({ label, key, type }) {
  const head = `        <OaFormField label="${label}" required>`
  if (type === 'textarea') {
    // 多行文本唯一档 OaTextarea（裸 textarea / rows 由 web/tests/style-unify-d5.test.ts 全量拦）
    return `${head}\n          <OaTextarea v-model="form.${key}" />\n        </OaFormField>`
  }
  if (type === 'select') {
    // 下拉唯一锚点 OaSelect（红线 E7 打字框常驻）
    return `${head}\n          <!-- TODO: options 吃本域选项常量（值/标签分离 {v,t}）；候选数据从 data 层引（红线 A1 禁组件里造业务判定） -->\n          <OaSelect\n            v-model="form.${key}"\n            class="w-full"\n            size="md"\n            :options="[]"\n          />\n        </OaFormField>`
  }
  if (type === 'date') {
    // 日期唯一锚点 OaDateField
    return `${head}\n          <OaDateField\n            v-model="form.${key}"\n            class="h-9 w-full text-[13px]"\n          />\n        </OaFormField>`
  }
  const extra = type === 'number' ? '\n            type="number"\n            min="0"' : ''
  const model = type === 'number' ? `v-model.number="form.${key}"` : `v-model="form.${key}"`
  return `${head}\n          <input\n            ${model}${extra}\n            class="inp h-9 w-full text-[13px]"\n          >\n        </OaFormField>`
}

function renderVue(a, fields) {
  const init = fields.map((f) => `${f.key}: ${f.type === 'number' ? '0' : "''"}`).join(', ')
  const editOk = a['edit-ok'] || `${a.title.replace(/^新增|^编辑/, '')}已保存`
  const ctlImports = [
    fields.some((f) => f.type === 'date') ? "import OaDateField from '@/components/OaDateField.vue'\n" : '',
    fields.some((f) => f.type === 'select') ? "import OaSelect from '@/components/OaSelect.vue'\n" : '',
    fields.some((f) => f.type === 'textarea') ? "import OaTextarea from '@/components/OaTextarea.vue'\n" : '',
  ].join('')
  return `<script setup lang="ts">
// ${a.title} —— 骨架由 tools/gen-modal.mjs 生成（预设 1 · 清透白卡，ADR 0025）。
// 表单与栏位自包含，open 由父层按钮控制；写反馈只走 submitWithToast 一个出口（红线 A10）。
import { reactive, shallowRef } from 'vue'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaFormField from '@/components/OaFormField.vue'
${ctlImports}import { ${a.fn} } from '@/data/${a.mod}'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{ editId?: string }>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = shallowRef(false)
const form = reactive({ ${init} })

// 打开即重置（SKILL.md §2 不可变形点；不做草稿保留）
useResetOnOpen(open, () => {
  Object.assign(form, { ${init} })
  // TODO: 编辑态回填 —— 按 props.editId 从 data 层取行再 Object.assign(form, ...)；无编辑态就删掉这行
})

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const okMsg = props.editId ? '${editOk}' : '${a.ok}'
  if (await submitWithToast(() => ${a.fn}({ ...form }), okMsg)) {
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
    :title="props.editId ? '编辑' : '${a.title}'"
    @close="open = false"
  >
    <template #subtitle>
      TODO: 一句话说清这栏填什么、填错了会怎样
    </template>
    <OaModalCard>
      <div class="space-y-3">
${fields.map(fieldBlock).join('\n')}
      </div>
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
  </Drawer>
</template>
`
}

function renderDataStub(a, fields) {
  const iface = `${a.fn.charAt(0).toUpperCase()}${a.fn.slice(1)}Input`
  const bars = fields.map((f) => `!draft.${f.key}`).join(' || ')
  const route = a.fn.replace(/([a-z0-9])([A-Z])/g, '$1-$2').toLowerCase()
  return [
    `// 粘进 src/data/${a.mod}.ts（配方 W1 §1）：失败一律 throw，mock 轨与真轨共用同一文案常量`,
    `// 判码收口从 '@/data/helpers' 引 unwrapVoid 与 type Envelope（唯一实现，本地拷贝即红）`,
    `export interface ${iface} {`,
    ...fields.map((f) => `  ${f.key}: ${f.type === 'number' ? 'number' : 'string'}`),
    `}`,
    ``,
    `export async function ${a.fn}(input: ${iface}): Promise<void> {`,
    `  const draft = { ...input }`,
    `  if (${bars}) throw new Error('${fields.map((f) => f.label).join('、')}为必填')`,
    `  if (!${a.mod.toUpperCase().replace(/-/g, '_')}_API_ON) {`,
    `    // TODO: mock 轨原地改（种子数组 unshift/splice）`,
    `    return`,
    `  }`,
    `  const env = await post<Envelope<unknown>>('/${a.mod}/${route}', draft)`,
    `  unwrapVoid(env, '保存')`,
    `  // TODO: 真轨局部换水（只更新受影响的那几行，别整域重注）`,
    `}`,
  ].join('\n')
}

function main() {
  const a = parseArgs(process.argv.slice(2))
  const fields = parseFields(a.fields)
  const target = join(WEB, 'src/components', `${a.name}.vue`)
  if (existsSync(target)) fail(`${target} 已存在 —— 生成器不覆盖已有文件，手工改它或换个 --name`)
  writeFileSync(target, renderVue(a, fields))
  const rel = target.slice(WEB.length + 1)
  const guessed = fields.filter((f) => f.guessed).map((f) => `${f.label}→${f.key}`)
  console.log(`已落骨架 ${rel} —— TODO 补完再提交，别把没接线的骨架当成果。`)
  if (guessed.length) console.log(`注意: 这些字段没给英文键，临时用了 ${guessed.join(', ')} —— 中文标签猜不出标识符，粘进 data 前改成域内契约名。`)
  console.log('')
  console.log(renderDataStub(a, fields))
  console.log(`\n// 父层接线两行:`)
  console.log(`//   const ${camel(a.name)}Open = shallowRef(false)`)
  console.log(`//   <${a.name} v-model:open="${camel(a.name)}Open" @saved="tick += 1" />`)
}

main()
