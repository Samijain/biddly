import { groupByStatus, priceLabel, statusBadge } from './auctionDisplay'
import type { Auction, AuctionStatus } from './types'

function auction(id: number, status: AuctionStatus, overrides: Partial<Auction> = {}): Auction {
  return {
    id,
    title: `Lot ${id}`,
    description: null,
    coverImageUrl: null,
    category: null,
    seller: { id: 1, displayName: 'Asha' },
    startingPrice: 1000,
    currentPrice: 1000,
    minimumIncrement: 50,
    leadingBidder: null,
    startTime: '2027-01-02T04:30:00Z',
    endTime: '2027-01-06T15:30:00Z',
    status,
    serverTime: '2026-12-02T10:00:00Z',
    ...overrides,
  }
}

describe('priceLabel', () => {
  it('says what the price means at each stage', () => {
    expect(priceLabel(auction(1, 'ACTIVE'))).toBe('Current bid')
    expect(priceLabel(auction(1, 'SCHEDULED'))).toBe('Starting price')
    expect(priceLabel(auction(1, 'DRAFT'))).toBe('Starting price')
  })

  it('tells a sale from an auction nobody bid on', () => {
    expect(priceLabel(auction(1, 'COMPLETED', { leadingBidder: { id: 2, displayName: 'Rohan' } }))).toBe('Sold for')
    expect(priceLabel(auction(1, 'COMPLETED'))).toBe('Closed, no bids')
  })
})

describe('statusBadge', () => {
  it('shows the countdown only while bidding is open', () => {
    expect(statusBadge(auction(1, 'ACTIVE'))).toBeNull()
    expect(statusBadge(auction(1, 'SCHEDULED'))).toMatch(/^Opens /)
    expect(statusBadge(auction(1, 'COMPLETED'))).toBe('Ended')
  })
})

describe('groupByStatus', () => {
  it('puts drafts first, keeps the order inside a group and leaves out empty groups', () => {
    const groups = groupByStatus([auction(1, 'ACTIVE'), auction(2, 'DRAFT'), auction(3, 'COMPLETED'), auction(4, 'DRAFT')])

    expect(groups.map((group) => group.title)).toEqual(['Drafts', 'Live', 'Ended'])
    expect(groups[0]?.auctions.map((a) => a.id)).toEqual([2, 4])
  })
})
