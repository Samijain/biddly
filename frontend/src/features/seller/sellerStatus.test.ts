import type { Account, SellerStatus } from '../auth/types'
import { canSell, sellerStatusCopy } from './sellerStatus'

function account(sellerStatus: SellerStatus): Account {
  return { id: 1, displayName: 'Rohan', email: 'rohan@example.com', role: 'USER', sellerStatus, createdAt: '2026-11-25T10:00:00Z' }
}

describe('canSell', () => {
  it('lets only an approved seller through', () => {
    expect(canSell(account('APPROVED'))).toBe(true)
    expect(canSell(account('NONE'))).toBe(false)
    expect(canSell(account('PENDING'))).toBe(false)
    expect(canSell(account('REJECTED'))).toBe(false)
  })

  it('leaves signed-out visitors to the sign-in redirect', () => {
    expect(canSell(null)).toBe(true)
  })
})

describe('sellerStatusCopy', () => {
  it('offers the request button only when asking is allowed', () => {
    const statuses: SellerStatus[] = ['NONE', 'PENDING', 'APPROVED', 'REJECTED']

    expect(statuses.filter((status) => sellerStatusCopy(status).canRequest)).toEqual(['NONE', 'REJECTED'])
  })
})
