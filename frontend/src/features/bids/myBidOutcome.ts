import type { MyBid } from './types'

export interface MyBidOutcome {
  label: string
  color: 'success' | 'warning' | 'default' | 'error'
}

/** How the auction is going for me: the one thing a "My bids" row has to answer at a glance. */
export function myBidOutcome(bid: Pick<MyBid, 'status' | 'leading'>): MyBidOutcome {
  switch (bid.status) {
    case 'ACTIVE':
      return bid.leading ? { label: 'Leading', color: 'success' } : { label: 'Outbid', color: 'warning' }
    case 'COMPLETED':
      return bid.leading ? { label: 'Won', color: 'success' } : { label: 'Lost', color: 'default' }
    case 'CANCELLED':
      return { label: 'Cancelled', color: 'error' }
    default:
      return { label: bid.status, color: 'default' }
  }
}
