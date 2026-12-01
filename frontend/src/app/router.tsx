import { createBrowserRouter } from 'react-router'

import { AppLayout } from '../components/layout/AppLayout'
import { RequireAuth } from '../features/auth/components/RequireAuth'
import { AdminSellerRequestsPage } from '../pages/AdminSellerRequestsPage'
import { AuctionDetailsPage } from '../pages/AuctionDetailsPage'
import { AuctionsPage } from '../pages/AuctionsPage'
import { BecomeSellerPage } from '../pages/BecomeSellerPage'
import { CreateAuctionPage } from '../pages/CreateAuctionPage'
import { EditAuctionPage } from '../pages/EditAuctionPage'
import { HomePage } from '../pages/HomePage'
import { MyBidsPage } from '../pages/MyBidsPage'
import { NotFoundPage } from '../pages/NotFoundPage'
import { RegisterPage } from '../pages/RegisterPage'
import { SignInPage } from '../pages/SignInPage'

export const router = createBrowserRouter([
  {
    element: <AppLayout />,
    children: [
      { index: true, element: <HomePage /> },
      { path: 'auctions', element: <AuctionsPage /> },
      { path: 'auctions/:auctionId', element: <AuctionDetailsPage /> },
      { path: 'register', element: <RegisterPage /> },
      { path: 'sign-in', element: <SignInPage /> },
      {
        element: <RequireAuth />,
        children: [
          { path: 'auctions/new', element: <CreateAuctionPage /> },
          { path: 'auctions/:auctionId/edit', element: <EditAuctionPage /> },
          { path: 'me/bids', element: <MyBidsPage /> },
          { path: 'become-a-seller', element: <BecomeSellerPage /> },
          { path: 'admin/seller-requests', element: <AdminSellerRequestsPage /> },
        ],
      },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
])
