/** 列表竞态防护单源: 同源并发加载只认最后一次, 晚到响应丢弃不写 store (花名册/薪酬/考勤先例) */
export interface ReqSeq {
  next(): number
  isLatest(n: number): boolean
}

export function reqSeq(): ReqSeq {
  let seq = 0
  return { next: () => ++seq, isLatest: (n) => n === seq }
}
