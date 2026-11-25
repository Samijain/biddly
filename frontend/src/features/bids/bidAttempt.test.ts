import { describe, expect, it } from 'vitest'

import { nextAttempt } from './bidAttempt'

describe('nextAttempt', () => {
  let counter = 0
  const newKey = () => `key-${++counter}`

  it('starts a new attempt with a fresh key', () => {
    expect(nextAttempt(null, 1000, newKey)).toEqual({ amount: 1000, idempotencyKey: 'key-1' })
  })

  it('reuses the key when the same bid is sent again', () => {
    const first = nextAttempt(null, 1000, newKey)
    expect(nextAttempt(first, 1000, newKey).idempotencyKey).toBe(first.idempotencyKey)
  })

  it('uses a new key when the amount changes', () => {
    const first = nextAttempt(null, 1000, newKey)
    expect(nextAttempt(first, 1050, newKey).idempotencyKey).not.toBe(first.idempotencyKey)
  })
})
