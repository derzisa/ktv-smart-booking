// 与 AGENTS §5.2 / §5.4 对齐
export interface ApiResponse<T> {
  code: number
  message: string
  data: T
}

export interface PageResult<T> {
  records: T[]
  total: number
  page: number
  size: number
}

export interface StaffLoginDTO {
  phone: string
  password: string
}

export interface LoginVO {
  token: string
  accountType: string
  role: number | null
  storeId: string | null
}

export interface LoginUserVO {
  id: string
  accountType: string
  role: number | null
  storeId: string | null
}
