// 样式统一刀5 守卫 — 切片1 三组断言: 裸 textarea / 裸 fieldset 全仓零基线 (仅唯一件自身豁免),
// 以及 MultiSelect 的 option disabled + quickAdd 能力锚点 (唯一档, 防回潮成手写第二套)。
// 基线数组恒空 (只减不增); 扫描器咬合自检用临时夹具喂违规/合规样本。
import { readFileSync, readdirSync, statSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'

const WEB_ROOT = fileURLToPath(new URL('..', import.meta.url))

function listFiles(dir: string, exts: string[]): string[] {
  const out: string[] = []
  const walk = (d: string): void => {
    for (const name of readdirSync(join(WEB_ROOT, d))) {
      const rel = join(d, name).split(/[\\/]/).join('/')
      if (statSync(join(WEB_ROOT, rel)).isDirectory()) walk(rel)
      else if (exts.some((e) => name.endsWith(e))) out.push(rel)
    }
  }
  walk(dir)
  return out
}

interface SrcFile { name: string, src: string }

/** 裸开标签命中文件 (小写原生标签; `<OaTextarea` 大写 T 不在射程), 豁免 = 唯一件自身文件 */
function bareTagFiles(files: SrcFile[], tag: 'textarea' | 'fieldset', exempt: string): string[] {
  const re = new RegExp(`<${tag}\\b`)
  return files.filter((f) => f.name !== exempt && re.test(f.src)).map((f) => f.name)
}

const BARE_TEXTAREA_BASELINE: string[] = []
const BARE_FIELDSET_BASELINE: string[] = []

describe('样式统一刀5 守卫 (切片1)', () => {
  const files: SrcFile[] = listFiles('src', ['.vue'])
    .map((f) => ({ name: f, src: readFileSync(join(WEB_ROOT, f), 'utf8') }))

  it('全仓 .vue 禁裸 <textarea> (仅 OaTextarea.vue 自身豁免, 基线恒空)', () => {
    expect(bareTagFiles(files, 'textarea', 'src/components/OaTextarea.vue')).toEqual(BARE_TEXTAREA_BASELINE)
  })

  it('全仓 .vue 禁裸 <fieldset> (仅 OaFieldGroup.vue 自身豁免, 基线恒空)', () => {
    expect(bareTagFiles(files, 'fieldset', 'src/components/OaFieldGroup.vue')).toEqual(BARE_FIELDSET_BASELINE)
  })

  it('MultiSelect 唯一档能力钉: option disabled + quickAdd 脚本/底项', () => {
    const src = readFileSync(join(WEB_ROOT, 'src/components/MultiSelect.vue'), 'utf8')
    expect(src).toMatch(/options\?: \(string \| \{ v: string, t: string, disabled\?: boolean \}\)\[\]/)
    expect(src).toMatch(/quickAdd\?: \{ text\?: string, act: \(q: string\) => Promise<void> \}/)
    expect(src).toMatch(/const canQuickAdd = computed/)
    expect(src).toMatch(/async function doQuickAdd\(\): Promise<void>/)
    expect(src).toContain('新增中…')
    expect(src).toContain("'+ 新增'")
    // 不可加入双闸: add()/toggle() 首行守卫 + 键盘回车判 disabled
    expect(src).toMatch(/isDisabled\(v\)\) return/)
    expect(src).toMatch(/if \(o && !o\.disabled\) toggle\(o\.value\)/)
  })

  it('反例咬合: 裸标签扫描器报违规、豁免唯一件自身、放行组件用法', () => {
    const fixture: SrcFile[] = [
      { name: 'A.vue', src: '<template>\n  <textarea v-model="x" />\n</template>' },
      { name: 'B.vue', src: '<template>\n  <fieldset><legend>x</legend></fieldset>\n</template>' },
      { name: 'src/components/OaTextarea.vue', src: '<textarea v-model="x" />' },
      { name: 'src/components/OaFieldGroup.vue', src: '<fieldset>x</fieldset>' },
      { name: 'C.vue', src: '<OaTextarea v-model="x" /><OaFieldGroup legend="x" />' },
    ]
    expect(bareTagFiles(fixture, 'textarea', 'src/components/OaTextarea.vue')).toEqual(['A.vue'])
    expect(bareTagFiles(fixture, 'fieldset', 'src/components/OaFieldGroup.vue')).toEqual(['B.vue'])
  })
})

describe('样式统一刀5 守卫 (切片2)', () => {
  const srcFiles: SrcFile[] = listFiles('src', ['.vue', '.ts'])
    .map((f) => ({ name: f, src: readFileSync(join(WEB_ROOT, f), 'utf8') }))

  it('旧附件选择器全仓零残余 (旧两件已删, 唯一档 = AttachPicker)', () => {
    const re = /ApprovalAttachPicker|WorkReportAttachPicker/
    expect(srcFiles.filter((f) => re.test(f.src)).map((f) => f.name)).toEqual([])
  })

  it('DictQuickAdd 不再挂行业/项目标签/验收环节 (已换 MultiSelect quickAdd)', () => {
    const re = /<DictQuickAdd\b[^>]*\bcode="(?:industry|tag_project|acceptStage)"/
    expect(srcFiles.filter((f) => re.test(f.src)).map((f) => f.name)).toEqual([])
  })

  it('三表单文件禁 tag-chip (选择 chip 已换装; 展示标签不在射程)', () => {
    const files = [
      'src/components/CustomerDrawer.vue',
      'src/components/ProjNewModal.vue',
      'src/components/ProjEditDrawer.vue',
    ]
    expect(files.filter((f) => readFileSync(join(WEB_ROOT, f), 'utf8').includes('tag-chip'))).toEqual([])
  })
})