import type { SellerStatus } from '../auth/types'

/** Mirrors com.biddly.seller.dto.SellerRequestResponse. */
export interface SellerRequest {
  userId: number
  displayName: string
  email: string
  sellerStatus: SellerStatus
  requestedAt: string | null
}

export type SellerDecision = 'approve' | 'reject'
