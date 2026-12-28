/**
 * 账号域模型 —— 对齐 `docs/api/openapi.yaml` v1.4.0
 */

export interface RegisterDTO {
  phone: string
  password: string
  nickname?: string
}

export interface LoginDTO {
  phone: string
  password: string
}

export interface LoginVO {
  token: string
  accountType: 'CUSTOMER' | 'STAFF'
  /** 仅 STAFF */
  role?: number
  /** 仅 STAFF role=2 */
  storeId?: string
}

/** 登录成功后本地记住的展示信息（LoginVO 不含昵称/手机号，手机号由用户输入，本地留存） */
export interface AuthProfile {
  phone: string
  nickname: string
}
