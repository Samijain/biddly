import { http } from '../../lib/http'
import type { SellerDecision, SellerRequest } from './types'

export async function requestSellerAccess(): Promise<SellerRequest> {
  return http<SellerRequest>('/api/v1/me/seller-request', { method: 'POST' })
}

/** Admin only. The server refuses everyone else with 403, whatever the UI shows. */
export async function fetchSellerRequests(): Promise<SellerRequest[]> {
  return http<SellerRequest[]>('/api/v1/admin/seller-requests')
}

export async function decideSellerRequest(userId: number, decision: SellerDecision): Promise<SellerRequest> {
  return http<SellerRequest>(`/api/v1/admin/seller-requests/${userId}/${decision}`, { method: 'POST' })
}
