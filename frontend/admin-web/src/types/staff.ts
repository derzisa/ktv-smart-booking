// 员工字段以 openapi v1.4.0 + backend user-service Staff*DTO/VO 为准。
export type StaffRole = 1 | 2
export type AccountStatus = 'ACTIVE' | 'DISABLED'

export interface StaffVO {
  id: string
  phone: string
  name: string
  role: StaffRole
  storeId: string | null
  status: AccountStatus
  createdAt: string
}

export interface StaffSaveDTO {
  phone: string
  password: string
  name: string
  role: StaffRole
  storeId?: string | null
}

export interface StaffUpdateDTO {
  name?: string
  storeId?: string | null
  status?: AccountStatus
}

export interface StaffQuery {
  page?: number
  size?: number
  role?: StaffRole
  storeId?: string
  status?: AccountStatus
  phone?: string
}
