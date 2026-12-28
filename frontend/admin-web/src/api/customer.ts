import type { PageResult } from '@/types/api'
import type { CustomerQuery, CustomerStatus, CustomerVO } from '@/types/customer'
import { get, patch } from '@/utils/request'

export function getCustomerList(params: CustomerQuery = {}): Promise<PageResult<CustomerVO>> {
  return get<PageResult<CustomerVO>>('/customers', { ...params })
}

export function getCustomer(id: string): Promise<CustomerVO> {
  return get<CustomerVO>(`/customers/${id}`)
}

/** 禁用/解禁顾客（openapi v1.4.0：PATCH /api/customers/{id}/status） */
export function updateCustomerStatus(id: string, status: CustomerStatus): Promise<null> {
  return patch<null>(`/customers/${id}/status`, { status })
}
