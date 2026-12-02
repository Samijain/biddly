import EmojiEventsRounded from '@mui/icons-material/EmojiEventsRounded'
import Chip from '@mui/material/Chip'

import type { Auction } from '../types'

/** The winner of an ended auction (R7): the leading bidder at the close. Nothing for one that closed without bids (R8). */
export function WinnerChip({ auction }: { auction: Auction }) {
  if (auction.status !== 'COMPLETED' || !auction.leadingBidder) return null
  return (
    <Chip
      size="small"
      color="success"
      icon={<EmojiEventsRounded />}
      label={`Won by ${auction.leadingBidder.displayName}`}
      sx={{ fontWeight: 600, maxWidth: '100%' }}
    />
  )
}
