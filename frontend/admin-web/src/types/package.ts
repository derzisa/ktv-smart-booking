// 套餐为全局配置（VO.storeId 恒为 null）；字段以 backend SetMeal*DTO/VO 为准。
export type PackageStatus = 'ON_SALE' | 'OFF_SALE'

export interface PackageVO {
  id: string
  storeId: string | null
  name: string
  priceAmount: number
  durationMinutes: number
  status: PackageStatus
  roomTypeIds: string[]
}

export interface PackageSaveDTO {
  name: string
  durationMinutes: number
  priceAmount: number
  status: PackageStatus
  roomTypeIds: string[]
}

export interface PackageUpdateDTO {
  name?: string
  durationMinutes?: number
  priceAmount?: number
  status?: PackageStatus
  roomTypeIds?: string[]
}

export interface PackageQuery {
  name?: string
  status?: PackageStatus
}
