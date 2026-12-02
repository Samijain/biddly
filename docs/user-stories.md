# User stories

Format: *As a [role], I want [goal] so that [benefit].* Each story lists acceptance criteria (AC) and the milestone that delivers it.

## Browsing

**US-01 Browse live auctions** (M0 ✅)
As a visitor, I want to see all active auctions so that I can find something to bid on.
- AC: Shows image, title, category, current price, minimum increment and a live countdown.
- AC: Sorted by "ending soon" by default.
- AC: Shows skeleton cards while loading and a friendly message if the server is unreachable.

**US-05 Browse upcoming and ended auctions** (M4 ✅)
As a visitor, I want to see auctions that open soon and auctions that have closed so that I can plan my bids and see what things sold for.
- AC: The auctions page has **Live**, **Upcoming** and **Ended** tabs; the tab is in the URL (`?tab=upcoming`), and search, category and sort work on every tab.
- AC: Upcoming cards say when bidding opens; ended cards say "Sold for ₹Y" or "Closed, no bids". Drafts and cancelled auctions never appear (R33, R34).

**US-02 Search and filter** (M3 ✅, Challenge 3)
As a visitor, I want to search by keyword, filter by category and change the sort order so that I quickly find relevant items.

**US-03 View auction details** (M0 ✅)
As a visitor, I want to see the full description, the price rules and the closing time so that I can decide whether to bid.

**US-04 View bid history** (M6 ✅, built with the Challenge 7 starter)
As a visitor, I want to see every accepted bid in order so that I can trust the auction is fair.
- AC: Newest bid first, showing amount, bidder display name and time in my local time zone.

## Selling

**US-10 Create a draft auction** (M4, Challenge 2)
As a seller, I want to create an auction with a title, description, image, starting price, minimum increment and time window so that I can sell an item.
- AC: Saved as DRAFT; invalid input shows a message next to the right field.

**US-11 Publish an auction** (M4 ✅, Challenge 5)
As a seller, I want to publish my draft so that bidders can see it.

**US-12 Cancel an auction** (M4 ✅, Challenge 5)
As a seller, I want to cancel my auction before anyone has bid.
- AC ✅: Blocked once a valid bid exists (R10, `AUCTION_HAS_BIDS`); the **Cancel auction** button is hidden then.

**US-13 Edit a draft auction** (M4 ✅, Challenge 6)
As a seller, I want to change my draft before publishing so that I can fix mistakes.
- AC: Only the owner can edit (R1, added in M5), and only while the auction is `DRAFT` (R18). Price rules are locked after publishing (R2).

**US-15 Manage my auctions** (M4 ✅)
As a seller, I want one page with everything I've put up for sale so that I can come back to a draft and publish it, and keep an eye on the rest.
- AC: **My auctions** (`/me/auctions`, in the account menu for approved sellers) groups my auctions as Drafts, Upcoming, Live, Ended and Cancelled, with drafts first.
- AC: A draft has **Edit** and **Publish** buttons right in the list; every auction links to its details page.
- AC: Only I can see my drafts; anyone else gets "not found" (R33).

**US-14 See the result** (Challenge 9, pulled forward from M7)
As a seller, I want to see when my auction has closed and who won so that I can complete the sale.
- AC ✅ (Challenge 9): Moves to `COMPLETED` automatically at `endTime`, with one winner (R7) or none if nobody bid (R8). A `SCHEDULED` auction becomes `ACTIVE` at `startTime` (R22).
- AC ✅ (UI ready): The details page shows "Sold to X for ₹Y" or "closed without any bids", and the price label reads "Final price".

## Bidding

**US-20 Place a bid** (M6 🟡)
As a bidder, I want to place a bid and get an immediate yes/no answer with the reason so that I know where I stand.
- AC ✅ (Challenge 7): Rejection codes: `AUCTION_NOT_ACTIVE`, `AUCTION_CLOSED`, `SELF_BIDDING_NOT_ALLOWED`, `BID_TOO_LOW`; the `BID_TOO_LOW` message names the minimum.
- AC ✅ (Challenge 8): When bids race, exactly one wins. The others get a clear answer (`422 BID_TOO_LOW` with the new minimum, or `409 CONCURRENT_UPDATE`), never a `500`.
- AC ✅ (Challenge 10): Double-clicking or retrying "Place bid" never creates two bids. A retry gets the original bid back (idempotency key, R23).

**US-21 See live price changes** (M7)
As a bidder, I want the price to update without refreshing so that I can react to competing bids.

**US-22 Outbid notification** (M7)
As a bidder, I want to be told when I've been outbid.

**US-23 Win an auction** (M7)
As a bidder, I want to know when I've won and see it in "My wins".

**US-24 My bids** (moved to M5: needs the signed-in user; ✅ Challenge 11c)
As a bidder, I want a list of auctions I've bid on, showing whether I'm currently winning, so that I can follow them in one place.
- AC ✅: one entry per auction I've bid on, whatever its status, with my highest bid, the current price and whether I'm leading.
- AC ✅: the auction I bid on most recently comes first. Only my own bids count.
- AC ✅: the page and its header link are only for signed-in users.

**US-25 Watch an auction** (M7)
As a bidder, I want to save auctions to a watchlist so that I can come back before they end.

## Accounts

**US-30 Register / sign in / sign out** (M5, Challenges 11a and 11b)
As a visitor, I want to create an account with my email and a password so that I can bid and sell.
- AC ✅ (Challenge 11a): Registering with an email that's already used gives a clear error (R27). The password is never stored, only its BCrypt hash (R28).
- AC ✅ (Challenge 11b): A wrong email and a wrong password get the same message, so nobody can test which emails have accounts (R28).
- AC ✅ (Challenge 11b): I stay signed in after a page refresh (refresh cookie). Signing out ends the session on the server too.

**US-31 Protected pages redirect to sign-in** (M5, ✅ Challenge 11c)
- AC ✅ (11c starter): Creating, editing, publishing and cancelling auctions, and bidding, need a signed-in user. The seller and the bidder come from the token, never from the request body (R29).
- AC ✅ (11c starter): The create, edit and My bids pages send a signed-out visitor to sign-in, then back. Signed out, the bid panel says "Sign in to bid".
- AC ✅ (Challenge 11c): Only the owner can edit, publish or cancel an auction (R1). Only the owner sees the seller buttons.

**US-32 Sign in with Google** (M5, ✅ Challenge 11d)
As a visitor, I want to sign up or sign in with my Google account so that I don't need another password.
- AC: The first Google sign-in creates an account with my Google name and email, and no password. Later sign-ins find the same account by Google's account ID (R30).
- AC: Only a valid Google ID token for Biddly, with a verified email, is accepted (R30).
- AC: If my email already has a password account, Google sign-in is refused with "This email already has an account, sign in with your password" (R31).

**US-33 Request seller access** (M5, ✅ Challenge 11e)
As a user, I want to ask to become a seller so that I can list items once an admin approves me.
- AC: A new account can bid straight away, but can't create auctions until approved (R32).
- AC: I can see my seller status (none, pending, approved, rejected). After a rejection I can ask again.
- Done (2026-12-01): `POST /api/v1/me/seller-request` and the `/become-a-seller` page.

## Administration

**US-43 Approve seller requests** (M5, ✅ Challenge 11e)
As an administrator, I want to approve or reject seller requests so that only trusted people can list items.
- AC: I see the pending requests, oldest first. Only an `ADMIN` can approve or reject, and only a `PENDING` request (R32).
- Done (2026-12-01): the `/admin/seller-requests` page and endpoints, with Approve and Reject. The first admin comes from `BIDDLY_BOOTSTRAP_ADMIN_EMAIL`.

**US-44 See all auctions** (✅ 2026-12-02)
As an administrator, I want to see every seller's auctions in one place so that I can keep an eye on the whole marketplace.
- AC: **All auctions** (`/admin/auctions`, in an admin's account menu instead of My auctions) groups every auction as Drafts, Upcoming, Live, Ended and Cancelled, and names the seller on each row.
- AC: I can open any auction, drafts included (R35). Edit and Publish show only on my own drafts, because R1 still applies.
- AC: Ended auctions that sold show the winner ("Won by …"), here, in My auctions and on the Ended tab.

**US-40 Suspend a user** (post-MVP)
**US-41 View audit history** (post-MVP)

**US-42 Review reported auctions** (post-MVP)
As an administrator, I want to review auctions that users have reported so that I can remove fraudulent listings.
