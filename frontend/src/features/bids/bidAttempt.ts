/**
 * One "Place bid" attempt and its Idempotency-Key (R23).
 * Pressing the button again for the same amount, for example after a network error, is the same attempt:
 * it reuses the key, so the server can answer with the bid it already placed instead of placing a second one.
 * The bidder is whoever is signed in; the server keeps keys per bidder, so another account never matches.
 */
export interface BidAttempt {
  amount: number
  idempotencyKey: string
}

export function nextAttempt(
  previous: BidAttempt | null,
  amount: number,
  newKey: () => string = () => crypto.randomUUID(),
): BidAttempt {
  if (previous && previous.amount === amount) return previous
  return { amount, idempotencyKey: newKey() }
}
