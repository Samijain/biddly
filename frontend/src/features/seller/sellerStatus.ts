import type { Account, SellerStatus } from '../auth/types'

/** R32: only approved sellers create auctions. Signed-out visitors are sent to sign in first, so they count as "maybe". */
export function canSell(account: Account | null): boolean {
  return account === null || account.sellerStatus === 'APPROVED'
}

export interface SellerStatusCopy {
  title: string
  description: string
  /** Whether the "Ask to become a seller" button is offered. */
  canRequest: boolean
}

export function sellerStatusCopy(status: SellerStatus): SellerStatusCopy {
  switch (status) {
    case 'NONE':
      return {
        title: 'Become a seller',
        description: 'Anyone can bid. To sell, ask once and an admin reviews your request.',
        canRequest: true,
      }
    case 'PENDING':
      return {
        title: 'Your request is waiting for review',
        description: 'An admin will approve or reject it. This page updates when they do.',
        canRequest: false,
      }
    case 'APPROVED':
      return { title: "You're a seller", description: 'You can put items up for auction.', canRequest: false }
    case 'REJECTED':
      return {
        title: 'Your last request was not approved',
        description: 'You can still bid on anything, and you can ask again.',
        canRequest: true,
      }
  }
}
