import GavelRounded from '@mui/icons-material/GavelRounded'
import LoginRounded from '@mui/icons-material/LoginRounded'
import Alert from '@mui/material/Alert'
import Button from '@mui/material/Button'
import InputAdornment from '@mui/material/InputAdornment'
import Stack from '@mui/material/Stack'
import TextField from '@mui/material/TextField'
import Typography from '@mui/material/Typography'
import { type FormEvent, useRef, useState } from 'react'
import { Link as RouterLink, useLocation } from 'react-router'

import { ApiError } from '../../../lib/http'
import { formatDateTime, formatPrice } from '../../../lib/format'
import type { Auction } from '../../auctions/types'
import { useAuth } from '../../auth/hooks'
import { type BidAttempt, nextAttempt } from '../bidAttempt'
import { usePlaceBid } from '../hooks'
import { minimumNextBid } from '../minimumNextBid'

/** Who may bid is decided by the server (R3, R29); this only avoids offering a form that can't succeed. */
export function BidPanel({ auction }: { auction: Auction }) {
  const placeBid = usePlaceBid(auction.id)
  const { status, account } = useAuth()
  const location = useLocation()
  const [amount, setAmount] = useState('')
  const [placed, setPlaced] = useState<number | null>(null)
  const attempt = useRef<BidAttempt | null>(null)

  const minimum = minimumNextBid(auction)
  const live = auction.status === 'ACTIVE'
  const ownAuction = account?.id === auction.seller.id
  const canBid = live && status === 'signedIn' && !ownAuction
  const hasPaise = amount !== '' && !Number.isInteger(Number(amount))

  const submit = (event: FormEvent) => {
    event.preventDefault()
    setPlaced(null)
    const value = Number(amount)
    attempt.current = nextAttempt(attempt.current, value)
    placeBid.mutate(attempt.current, {
      onSuccess: () => {
        attempt.current = null
        setPlaced(value)
        setAmount('')
      },
    })
  }

  return (
    <Stack component="form" spacing={2.5} onSubmit={submit} noValidate>
      <Typography variant="body2" color="text.secondary">
        {auction.leadingBidder ? `Leading: ${auction.leadingBidder.displayName}` : 'No bids yet'}
      </Typography>

      {live && status === 'signedOut' ? (
        <Button
          size="large"
          variant="contained"
          startIcon={<LoginRounded />}
          component={RouterLink}
          to="/sign-in"
          state={{ from: location.pathname }}
        >
          Sign in to bid
        </Button>
      ) : live && ownAuction ? (
        <Alert severity="info" variant="outlined">
          This is your auction, so you can't bid on it.
        </Alert>
      ) : (
        <>
          <TextField
            label="Your bid"
            type="number"
            value={amount}
            onChange={(event) => setAmount(event.target.value)}
            disabled={!canBid}
            error={hasPaise}
            helperText={hasPaise ? 'Whole rupees only' : `Minimum next bid: ${formatPrice(minimum)}`}
            slotProps={{
              input: { startAdornment: <InputAdornment position="start">₹</InputAdornment> },
              htmlInput: { min: minimum, step: '1' },
            }}
          />
          <Button
            type="submit"
            size="large"
            variant="contained"
            startIcon={<GavelRounded />}
            loading={placeBid.isPending}
            disabled={!canBid || amount === '' || hasPaise}
          >
            Place bid
          </Button>
        </>
      )}

      {!live && (
        <Alert severity={auction.status === 'COMPLETED' ? 'success' : 'info'} variant="outlined">
          {notLiveMessage(auction)}
        </Alert>
      )}
      {placeBid.error && <BidError error={placeBid.error} />}
      {placed !== null && !placeBid.error && <Alert severity="success">Your bid of {formatPrice(placed)} is in.</Alert>}
    </Stack>
  )
}

function notLiveMessage(auction: Auction): string {
  switch (auction.status) {
    case 'COMPLETED':
      return auction.leadingBidder
        ? `Sold to ${auction.leadingBidder.displayName} for ${formatPrice(auction.currentPrice)}.`
        : 'This auction closed without any bids.'
    case 'SCHEDULED':
      return `Bidding opens ${formatDateTime(auction.startTime)}.`
    case 'CANCELLED':
      return 'This auction was cancelled by the seller.'
    default:
      return 'Bids can only be placed while the auction is live.'
  }
}

function BidError({ error }: { error: Error }) {
  if (error instanceof ApiError && error.code === 'NOT_IMPLEMENTED') {
    return <Alert severity="info">The server can't take bids yet. It's one of your backend challenges!</Alert>
  }
  if (error instanceof ApiError && error.code === 'CONCURRENT_UPDATE') {
    return <Alert severity="warning">Someone else bid at the same moment. The price above is now up to date. Check the minimum and try again.</Alert>
  }
  return <Alert severity="error">{error.message}</Alert>
}
