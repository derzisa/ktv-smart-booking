// 顾客字段以 openapi v1.4.0 + backend user-service CustomerVO 为准。
export type CustomerStatus = 'ACTIVE' | 'DISABLED'

export interface CustomerVO {
  id: string
  phone: string
  nickname: string | null
  avatarUrl: string | null
  status: CustomerStatus
  createdAt: string
}

export interface CustomerQuery {
  page?: number
  size?: number
  phone?: string
  status?: CustomerStatus
}
