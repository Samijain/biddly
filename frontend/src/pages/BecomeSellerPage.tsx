import AddRounded from '@mui/icons-material/AddRounded'
import StorefrontRounded from '@mui/icons-material/StorefrontRounded'
import Alert from '@mui/material/Alert'
import Button from '@mui/material/Button'
import Container from '@mui/material/Container'
import Skeleton from '@mui/material/Skeleton'
import { Link as RouterLink } from 'react-router'

import { EmptyState } from '../components/EmptyState'
import { useAuth } from '../features/auth/hooks'
import { useMyAccount, useRequestSellerAccess } from '../features/seller/hooks'
import { sellerStatusCopy } from '../features/seller/sellerStatus'
import { ApiError } from '../lib/http'

/** Only reached through RequireAuth, so there is always an account. */
export function BecomeSellerPage() {
  const { account: signedIn } = useAuth()
  const { data: account, error } = useMyAccount(signedIn!.id)
  const request = useRequestSellerAccess(signedIn!.id)

  if (error) {
    return (
      <Container maxWidth="md" sx={{ py: { xs: 4, md: 6 } }}>
        <Alert severity="error">{error.message}</Alert>
      </Container>
    )
  }
  if (!account) {
    return (
      <Container maxWidth="md" sx={{ py: { xs: 4, md: 6 } }}>
        <Skeleton variant="rounded" height={240} />
      </Container>
    )
  }

  const copy = sellerStatusCopy(account.sellerStatus)
  return (
    <Container maxWidth="md" sx={{ py: { xs: 4, md: 6 } }}>
      {request.error && <RequestError error={request.error} />}
      <EmptyState
        icon={<StorefrontRounded />}
        title={copy.title}
        description={copy.description}
        action={
          account.sellerStatus === 'APPROVED' ? (
            <Button variant="contained" startIcon={<AddRounded />} component={RouterLink} to="/auctions/new">
              Sell an item
            </Button>
          ) : copy.canRequest ? (
            <Button variant="contained" loading={request.isPending} onClick={() => request.mutate()}>
              Ask to become a seller
            </Button>
          ) : undefined
        }
      />
    </Container>
  )
}

function RequestError({ error }: { error: Error }) {
  const message =
    error instanceof ApiError && error.code === 'NOT_IMPLEMENTED'
      ? "The server can't take seller requests yet. It's one of your backend challenges!"
      : error.message
  return (
    <Alert severity={error instanceof ApiError && error.code === 'NOT_IMPLEMENTED' ? 'info' : 'error'} sx={{ mb: 3 }}>
      {message}
    </Alert>
  )
}
