import AddRounded from '@mui/icons-material/AddRounded'
import ExpandMoreRounded from '@mui/icons-material/ExpandMoreRounded'
import AppBar from '@mui/material/AppBar'
import Avatar from '@mui/material/Avatar'
import Box from '@mui/material/Box'
import Button from '@mui/material/Button'
import Container from '@mui/material/Container'
import Divider from '@mui/material/Divider'
import Menu from '@mui/material/Menu'
import MenuItem from '@mui/material/MenuItem'
import Stack from '@mui/material/Stack'
import Toolbar from '@mui/material/Toolbar'
import Typography from '@mui/material/Typography'
import { useState } from 'react'
import { NavLink, Outlet } from 'react-router'

import { useAuth, useSignOut } from '../../features/auth/hooks'
import type { Account } from '../../features/auth/types'
import { canSell } from '../../features/seller/sellerStatus'
import { BrandLogo } from '../BrandLogo'
import { ColorModeToggle } from '../ColorModeToggle'

const currentYear = new Date().getFullYear()

const navItems = [
  { to: '/', label: 'Home', end: true },
  { to: '/auctions', label: 'Auctions', end: false },
]

/** An admin's "All auctions" includes their own, with Edit and Publish on their drafts, so it replaces "My auctions". */
function accountItemsFor(account: Account) {
  if (account.role === 'ADMIN') {
    return [
      { to: '/me/bids', label: 'My bids' },
      { to: '/admin/auctions', label: 'All auctions' },
      { to: '/admin/seller-requests', label: 'Seller requests' },
    ]
  }
  return [
    { to: '/me/bids', label: 'My bids' },
    ...(account.sellerStatus === 'APPROVED' ? [{ to: '/me/auctions', label: 'My auctions' }] : []),
  ]
}

function AccountMenu({ account }: { account: Account }) {
  const signOut = useSignOut()
  const [anchor, setAnchor] = useState<HTMLElement | null>(null)
  const close = () => setAnchor(null)

  return (
    <>
      <Button
        color="inherit"
        aria-haspopup="menu"
        aria-expanded={anchor !== null}
        onClick={(event) => setAnchor(event.currentTarget)}
        endIcon={<ExpandMoreRounded />}
        sx={{ color: 'text.primary', whiteSpace: 'nowrap', px: 1 }}
      >
        <Avatar sx={{ width: 28, height: 28, fontSize: 14, mr: { md: 1 }, bgcolor: 'primary.main' }}>
          {account.displayName.charAt(0).toUpperCase()}
        </Avatar>
        <Box component="span" sx={{ display: { xs: 'none', md: 'inline' }, fontWeight: 600 }}>
          {account.displayName}
        </Box>
      </Button>
      <Menu
        anchorEl={anchor}
        open={anchor !== null}
        onClose={close}
        anchorOrigin={{ vertical: 'bottom', horizontal: 'right' }}
        transformOrigin={{ vertical: 'top', horizontal: 'right' }}
        slotProps={{ paper: { sx: { mt: 1, minWidth: 200 } } }}
      >
        <Box sx={{ px: 2, py: 1 }}>
          <Typography variant="subtitle2">{account.displayName}</Typography>
          <Typography variant="body2" color="text.secondary">
            {account.email}
          </Typography>
        </Box>
        <Divider />
        {/* The browsing links are hidden on small screens, so the menu offers them there. */}
        {navItems.map((item) => (
          <MenuItem key={item.to} component={NavLink} to={item.to} onClick={close} sx={{ display: { sm: 'none' } }}>
            {item.label}
          </MenuItem>
        ))}
        {accountItemsFor(account).map((item) => (
          <MenuItem key={item.to} component={NavLink} to={item.to} onClick={close}>
            {item.label}
          </MenuItem>
        ))}
        <Divider />
        <MenuItem
          onClick={() => {
            close()
            signOut.mutate()
          }}
        >
          Sign out
        </MenuItem>
      </Menu>
    </>
  )
}

/** Nothing while the session is being restored, so the header doesn't flash "Sign in" for a signed-in user. */
function AccountActions() {
  const { status, account } = useAuth()

  if (status === 'loading') return null
  if (account) return <AccountMenu account={account} />
  return (
    <>
      <Button component={NavLink} to="/sign-in" color="inherit" sx={{ color: 'text.secondary', whiteSpace: 'nowrap' }}>
        Sign in
      </Button>
      <Button
        component={NavLink}
        to="/register"
        color="inherit"
        sx={{ color: 'text.secondary', whiteSpace: 'nowrap', display: { xs: 'none', md: 'inline-flex' } }}
      >
        Create account
      </Button>
    </>
  )
}

export function AppLayout() {
  const { account } = useAuth()

  return (
    <Box sx={{ minHeight: '100vh', display: 'flex', flexDirection: 'column', bgcolor: 'background.default' }}>
      <AppBar
        position="sticky"
        color="transparent"
        elevation={0}
        sx={(theme) => ({
          backdropFilter: 'saturate(180%) blur(14px)',
          backgroundColor: `rgba(${theme.vars.palette.background.defaultChannel} / 0.72)`,
          borderBottom: `1px solid ${theme.vars.palette.divider}`,
        })}
      >
        <Container maxWidth="lg">
          <Toolbar disableGutters sx={{ gap: { xs: 1, sm: 2 } }}>
            <BrandLogo />
            <Stack direction="row" spacing={0.5} component="nav" sx={{ display: { xs: 'none', sm: 'flex' }, ml: 1 }}>
              {navItems.map((item) => (
                <Button
                  key={item.to}
                  component={NavLink}
                  to={item.to}
                  end={item.end}
                  color="inherit"
                  sx={{
                    color: 'text.secondary',
                    whiteSpace: 'nowrap',
                    '&.active': { color: 'text.primary', bgcolor: 'action.selected' },
                  }}
                >
                  {item.label}
                </Button>
              ))}
            </Stack>
            <Box sx={{ flexGrow: 1 }} />
            <ColorModeToggle />
            <AccountActions />
            <Button
              variant="contained"
              startIcon={<AddRounded />}
              component={NavLink}
              to={canSell(account) ? '/auctions/new' : '/become-a-seller'}
              aria-label="Sell an item"
              sx={{
                whiteSpace: 'nowrap',
                flexShrink: 0,
                minWidth: 0,
                px: { xs: 1.25, sm: 2 },
                '& .MuiButton-startIcon': { ml: { xs: 0, sm: -0.5 }, mr: { xs: 0, sm: 1 } },
              }}
            >
              <Box component="span" sx={{ display: { xs: 'none', sm: 'inline' } }}>
                Sell an item
              </Box>
            </Button>
          </Toolbar>
        </Container>
      </AppBar>

      <Box component="main" sx={{ flexGrow: 1 }}>
        <Outlet />
      </Box>

      <Box component="footer" sx={{ py: 4, borderTop: 1, borderColor: 'divider' }}>
        <Container maxWidth="lg">
          <Typography variant="body2" color="text.secondary">
            © {currentYear} Biddly. Built with React, Spring Boot and PostgreSQL.
          </Typography>
        </Container>
      </Box>
    </Box>
  )
}
