import { describe, expect, it } from 'vitest'

import { myBidOutcome } from './myBidOutcome'

describe('myBidOutcome', () => {
  it('tells a live auction apart by who is leading', () => {
    expect(myBidOutcome({ status: 'ACTIVE', leading: true }).label).toBe('Leading')
    expect(myBidOutcome({ status: 'ACTIVE', leading: false }).label).toBe('Outbid')
  })

  it('turns leading into winning once the auction has closed', () => {
    expect(myBidOutcome({ status: 'COMPLETED', leading: true }).label).toBe('Won')
    expect(myBidOutcome({ status: 'COMPLETED', leading: false }).label).toBe('Lost')
  })

  it('says cancelled whoever was leading', () => {
    expect(myBidOutcome({ status: 'CANCELLED', leading: true }).label).toBe('Cancelled')
  })
})
