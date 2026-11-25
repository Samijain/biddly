import type { AuctionStatus, SellerSummary } from '../auctions/types'

/** Mirrors com.biddly.bid.dto.BidResponse. Keep the two in sync. */
export interface Bid {
  id: number
  auctionId: number
  amount: number
  bidder: SellerSummary
  placedAt: string
}

/** Mirrors com.biddly.bid.dto.PlaceBidRequest. The bidder is the signed-in user, never part of the body. */
export interface PlaceBidInput {
  amount: number
}

/** Mirrors com.biddly.bid.dto.MyBidResponse: one auction the signed-in user has bid on (US-24). */
export interface MyBid {
  auctionId: number
  title: string
  status: AuctionStatus
  endTime: string
  currentPrice: number
  myHighestBid: number
  myLastBidAt: string
  leading: boolean
}
