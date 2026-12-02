import { formatDateTime } from '../../lib/format'
import type { Auction, AuctionStatus } from './types'

/** What the price on a card means, which depends on where the auction is in its life. */
export function priceLabel(auction: Auction): string {
  switch (auction.status) {
    case 'ACTIVE':
      return 'Current bid'
    case 'COMPLETED':
      return auction.leadingBidder ? 'Sold for' : 'Closed, no bids'
    case 'DRAFT':
    case 'SCHEDULED':
    case 'CANCELLED':
      return 'Starting price'
  }
}

/** The badge on a card. `null` means "show the live countdown" (only while bidding is open). */
export function statusBadge(auction: Auction): string | null {
  switch (auction.status) {
    case 'ACTIVE':
      return null
    case 'SCHEDULED':
      return `Opens ${formatDateTime(auction.startTime)}`
    case 'COMPLETED':
      return 'Ended'
    case 'DRAFT':
      return 'Draft'
    case 'CANCELLED':
      return 'Cancelled'
  }
}

export interface AuctionGroup {
  status: AuctionStatus
  title: string
  auctions: Auction[]
}

const groupOrder: readonly { status: AuctionStatus; title: string }[] = [
  { status: 'DRAFT', title: 'Drafts' },
  { status: 'SCHEDULED', title: 'Upcoming' },
  { status: 'ACTIVE', title: 'Live' },
  { status: 'COMPLETED', title: 'Ended' },
  { status: 'CANCELLED', title: 'Cancelled' },
]

/** "My auctions": drafts first, because they're the ones waiting for the seller. Empty groups are left out. */
export function groupByStatus(auctions: readonly Auction[]): AuctionGroup[] {
  return groupOrder
    .map(({ status, title }) => ({ status, title, auctions: auctions.filter((auction) => auction.status === status) }))
    .filter((group) => group.auctions.length > 0)
}
