// 判码单源守卫 (2026-11-08 刀1 立闸, 刀2 收敛转全禁; 红线 E11): API 信封 code 判定的唯一
// 实现 = src/data/helpers.ts 的 unwrap/unwrapRow/unwrapVoid/assertApiOn。存量 30 份 okData +
// 12 份 okVoid + 27 份 assertApiOn + org.ts 54 处内联已随判码收敛刀2 全量清零 (机械替换,
// 文案统一 unwrap 半角口径), 本守卫自刀2 起全禁: data 层任何本地判码拷贝定义即红。
// 2026-11-09 模板钦定刀扩闸: 裸 code 判定 (`x.code !== 'OK'` 这类内联) 同属判码, 存量 36 行
// 冻结在 envelope-single.baseline.json (只减不增)。
// 2026-11-09 刀C 收编清零后转无基线全禁 (基线文件删除): data 层裸 code 判定零存在,
// helpers.ts 自体除外。
import { readFileSync, readdirSync, statSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { describe, expect, it, vi } from 'vitest'

vi.stubEnv('VITE_API_DOMAINS', 'mock')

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

/** 本地判码拷贝的定义词面 (function/const 两形态; 不咬调用点 —— 调用无前置声明词) */
const DEFS = /\b(?:function|const) (okData|okVoid|assertApiOn)\b/

/** 裸 code 判定词面 (=== / !== / == / != 对字面量 OK|FAIL; 不咬字典码 d.code === 'unit') */
const INLINE = /\.code\s*(?:!==|!=|===|==)\s*['"](?:OK|FAIL)['"]/

/** 单源本体 (守卫自身资产, 不算违规) */
const SINGLE_SOURCE = 'src/data/helpers.ts'

type Hit = { file: string, i: number, code: string }

/** 命中判定: 裸 code 判定 + 非纯注释行 */
function isCodeLine(line: string): boolean {
  return !/^(\/\/|\*|\/\*)/.test(line.trim()) && INLINE.test(line)
}

/** 裸 code 判定命中行 (纯注释行豁免; helpers.ts 豁免) */
function inlineHits(): Hit[] {
  return listFiles('src/data', ['.ts'])
    .filter((f) => f !== SINGLE_SOURCE)
    .flatMap((f) =>
      readFileSync(join(WEB_ROOT, f), 'utf8').split('\n')
        .map((line, i) => ({ line: line.trim(), i }))
        .filter(({ line }) => isCodeLine(line))
        .map(({ line, i }) => ({ file: f, i, code: line })))
}

describe('判码单源 (全禁: helpers 四件套唯一实现)', () => {
  /** 命中行 (纯注释行豁免 —— 头注释复盘词不拦) */
  function hits(): { kind: string, file: string, i: number }[] {
    return listFiles('src/data', ['.ts']).flatMap((f) =>
      readFileSync(join(WEB_ROOT, f), 'utf8').split('\n')
        .map((line, i) => ({ line, i }))
        .filter(({ line }) => !/^\s*(\/\/|\*|\/\*)/.test(line) && DEFS.test(line))
        .flatMap(({ line, i }) => [...line.matchAll(new RegExp(DEFS.source, 'g'))]
          .map((m) => ({ kind: m[1], file: f, i }))))
  }

  it('data 层本地判码拷贝零存在 (存量已清零, 新写即红; helpers 本体除外)', () => {
    const bad = hits()
      .filter(({ file }) => file !== 'src/data/helpers.ts') // 单源本体天然合法 (导出面另钉)
      .map(({ kind, file, i }) => `${file}:${i + 1} 本地判码拷贝 (kind=${kind}) —— 唯一实现 = helpers.unwrap/unwrapRow/unwrapVoid/assertApiOn`)
    expect(bad).toEqual([])
  })

  it('helpers 四件套导出面齐备 (单源在位)', () => {
    const helpers = readFileSync(join(WEB_ROOT, 'src/data/helpers.ts'), 'utf8')
    const missing = ['unwrap', 'unwrapRow', 'unwrapVoid', 'assertApiOn']
      .filter((n) => !helpers.includes(`export function ${n}`))
    expect(missing).toEqual([])
  })

  it('反例咬合: function/const 定义咬得住, 调用点与注释行不误伤', () => {
    expect(DEFS.test('function okData<T>(env: Envelope<T>): T {')).toBe(true)
    expect(DEFS.test('const okVoid = (env: Envelope<unknown>): void => {')).toBe(true)
    expect(DEFS.test("const shell = okData(await get<Envelope<X>>(url), '读取')")).toBe(false)
    expect(DEFS.test('// 存量 okData 拷贝见基线清单')).toBe(false)
    expect([...'x = okVoid(env); y = assertApiOn()'.matchAll(new RegExp(DEFS.source, 'g'))].length).toBe(0)
  })
})

describe('判码内联 (无基线全禁: 裸 code 判定零存在, 刀C 2026-11-09 清零转全禁)', () => {
  it('data 层裸 code 判定零存在 (helpers 本体除外; 特例判断如 AUTH-401 先解 code 外的字段也照拦 —— 判码只认 OK|FAIL)', () => {
    const bad = inlineHits()
      .map(({ file, i }) => `${file}:${i + 1} 裸 code 判定 —— 改走 helpers.unwrap/unwrapRow/unwrapVoid/assertApiOn`)
    expect(bad).toEqual([])
  })

  it('反例咬合: 信封 code 判定咬得住, 字典码与注释行不误伤', () => {
    expect(isCodeLine("if (env.code !== 'OK') throw new Error('x')")).toBe(true)
    expect(isCodeLine('if (shell.code === "FAIL") return null')).toBe(true)
    expect(isCodeLine('const rows = res.code == "OK" ? res.data : []')).toBe(true)
    expect(isCodeLine("DICT_ROWS.find((d) => d.code === 'unit')")).toBe(false)
    expect(isCodeLine("step('供应商确认', 'Ramon', '供应商', '2026-08-26', 'OK')")).toBe(false)
    expect(isCodeLine("// 旧写法 env.code !== 'OK' 已收口")).toBe(false)
  })
})
