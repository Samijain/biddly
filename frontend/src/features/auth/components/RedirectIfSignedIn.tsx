import Box from '@mui/material/Box'
import CircularProgress from '@mui/material/CircularProgress'
import { Navigate, Outlet, useLocation } from 'react-router'

import { useAuth } from '../hooks'

/**
 * The opposite of RequireAuth, for sign-in and register: a signed-in user has nothing to do there, so they go where
 * they were heading (the `from` that RequireAuth passed along) or to the auctions. It must pick the same target as
 * SignInPage's own redirect after signing in, or the two would race.
 */
export function RedirectIfSignedIn() {
  const { status } = useAuth()
  const location = useLocation()

  // Wait for the session to be restored, so a signed-in user doesn't see the form flash first.
  if (status === 'loading') {
    return (
      <Box sx={{ display: 'grid', placeItems: 'center', py: 12 }}>
        <CircularProgress aria-label="Loading" />
      </Box>
    )
  }
  if (status === 'signedIn') {
    const from = (location.state as { from?: string } | null)?.from ?? '/auctions'
    return <Navigate to={from} replace />
  }
  return <Outlet />
}
