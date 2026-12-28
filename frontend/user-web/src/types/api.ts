/**
 * 统一响应体与分页结构（依据 AGENTS §5.2 / §5.4，v0.1 草案）
 * ⚠ D-03 契约未冻结：后端契约冻结后，本文件按 docs/api/** 对齐，页面不用改。
 */

export interface ApiResponse<T = unknown> {
  /** 0 = 成功；其余见 AGENTS §5.3 错误码段位 */
  code: number
  /** 给用户看的中文提示，禁止用于逻辑判断 */
  message: string
  data: T
}

/** 分页响应中的 data 部分（page 从 1 开始） */
export interface PageResult<T> {
  records: T[]
  total: number
  page: number
  size: number
}
