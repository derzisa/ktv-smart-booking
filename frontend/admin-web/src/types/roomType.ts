// 包厢类型为全局配置（VO.storeId 恒为 null），字段以 backend RoomType*DTO/VO 为准。
export interface RoomTypeVO {
  id: string
  storeId: string | null
  name: string
  minCapacity: number
  maxCapacity: number
}

export interface RoomTypeSaveDTO {
  name: string
  minCapacity: number
  maxCapacity: number
  remark?: string
}

export interface RoomTypeUpdateDTO {
  name?: string
  minCapacity?: number
  maxCapacity?: number
  remark?: string
}

export interface RoomTypeQuery {
  name?: string
}
