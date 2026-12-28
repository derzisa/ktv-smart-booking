// 门店字段以 openapi v1.4.0（读）+ backend StoreSaveDTO/StoreUpdateDTO（写）为准。
export type StoreStatus = 'OPEN' | 'CLOSED'

export interface StoreVO {
  id: string
  name: string
  province: string
  city: string
  district: string
  address: string
  longitude: number
  latitude: number
  status: StoreStatus
  contactNumber: string
  openTime: string
  closeTime: string
  isArchive?: number | null
}

/** 对应 backend StoreSaveDTO；status 在后端字段名为 businessStatus */
export interface StoreSaveDTO {
  name: string
  province: string
  city: string
  district: string
  address: string
  longitude: number
  latitude: number
  businessStatus: StoreStatus
  contactNumber: string
  openTime: string
  closeTime: string
}

/** PATCH 局部更新：只传要改的字段 */
export interface StoreUpdateDTO {
  name?: string
  province?: string
  city?: string
  district?: string
  address?: string
  longitude?: number
  latitude?: number
  businessStatus?: StoreStatus
  contactNumber?: string
  openTime?: string
  closeTime?: string
}

export interface StoreQuery {
  page?: number
  size?: number
  city?: string
  /** v2.1.3：门店名称模糊筛选（管理端） */
  name?: string
  /** v2.1.3：详细地址模糊筛选（管理端；区县包含在 address） */
  address?: string
  status?: StoreStatus
}
