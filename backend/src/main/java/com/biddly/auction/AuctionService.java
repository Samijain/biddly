package com.biddly.auction;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.biddly.category.Category;
import com.biddly.common.ForbiddenException;
import com.biddly.user.SellerStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.biddly.auction.dto.AuctionResponse;
import com.biddly.auction.dto.CreateAuctionRequest;
import com.biddly.auction.dto.UpdateAuctionRequest;
import com.biddly.category.CategoryRepository;
import com.biddly.common.PageResponse;
import com.biddly.common.ResourceNotFoundException;
import com.biddly.user.UserRepository;
import com.biddly.common.BadRequestException;
import com.biddly.common.BusinessRuleException;

@Service
@Transactional(readOnly = true)
public class AuctionService {

    /** R24. "4 months" is a fixed 120 days, because calendar months differ in length. */
    static final Duration MIN_LENGTH = Auction.MIN_LENGTH;
    static final Duration MAX_LENGTH = Duration.ofDays(120);

    private final AuctionRepository auctionRepository;
    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;
    private final AuctionMapper auctionMapper;
    private final Clock clock;

    public AuctionService(AuctionRepository auctionRepository, UserRepository userRepository,
            CategoryRepository categoryRepository, AuctionMapper auctionMapper, Clock clock) {
        this.auctionRepository = auctionRepository;
        this.userRepository = userRepository;
        this.categoryRepository = categoryRepository;
        this.auctionMapper = auctionMapper;
        this.clock = clock;
    }

    /** R34: what anyone may browse. Drafts are private (R33); cancelled auctions are of no use to bidders. */
    static final Set<AuctionStatus> PUBLIC_STATUSES = EnumSet.of(AuctionStatus.SCHEDULED, AuctionStatus.ACTIVE, AuctionStatus.COMPLETED);

    public PageResponse<AuctionResponse> listByStatus(AuctionStatus status, Pageable pageable) {
        if (!PUBLIC_STATUSES.contains(status)) {
            throw new BadRequestException("STATUS_NOT_PUBLIC",
                    "Only SCHEDULED, ACTIVE and COMPLETED auctions can be listed. Your own drafts are at /api/v1/me/auctions.");
        }
        var now = clock.instant();
        return PageResponse.from(
                auctionRepository.findByStatus(status, pageable),
                auction -> auctionMapper.toResponse(auction, now));
    }

    /**
     * R33: a draft is visible to its seller and to admins only. Everyone else gets the same 404 as for an id that
     * doesn't exist, so nobody can even learn that the draft is there. {@code viewerId} is null for a visitor who
     * isn't signed in.
     */
    public AuctionResponse getById(Long id, Long viewerId, boolean viewerIsAdmin) {
        return auctionRepository.findWithDetailsById(id)
                .filter(auction -> auction.getStatus() != AuctionStatus.DRAFT || viewerIsAdmin
                        || auction.getSeller().getId().equals(viewerId))
                .map(auction -> auctionMapper.toResponse(auction, clock.instant()))
                .orElseThrow(() -> new ResourceNotFoundException("Auction", id));
    }

    /** "My auctions": everything the signed-in seller has created, drafts included, newest first. */
    public List<AuctionResponse> listMine(Long sellerId) {
        var now = clock.instant();
        return auctionRepository.findBySellerIdOrderByCreatedAtDescIdDesc(sellerId).stream()
                .map(auction -> auctionMapper.toResponse(auction, now))
                .toList();
    }

    /** "All auctions" for admins (R35): every seller's auctions in every status, newest first. */
    public List<AuctionResponse> listAll() {
        var now = clock.instant();
        return auctionRepository.findAllByOrderByCreatedAtDescIdDesc().stream()
                .map(auction -> auctionMapper.toResponse(auction, now))
                .toList();
    }

    /**
     * Creates a draft auction (rules R13, R14, R24, R32):
     *   CHALLENGE 11e: first find the seller (step 3 below), and refuse anyone whose getSellerStatus() isn't APPROVED
     *      -> ForbiddenException("SELLER_NOT_APPROVED", ...). This comes before every 422 rule: someone who may not
     *      sell at all shouldn't be told their start time is wrong.
     *   1. startTime must not be in the past              -> BusinessRuleException("START_TIME_IN_PAST", ...)
     *   2. endTime must be after startTime                -> BusinessRuleException("INVALID_TIME_WINDOW", ...)
     *      and the auction must last 10 minutes to 120 days -> AUCTION_TOO_SHORT, AUCTION_TOO_LONG
     *   3. the seller (the signed-in user) must exist     -> ResourceNotFoundException("User", sellerId)
     *   4. if categoryId is given, the category must exist -> ResourceNotFoundException("Category", categoryId)
     *   5. save a new DRAFT auction and return it as an AuctionResponse
     */
    @Transactional
    public AuctionResponse createAuction(CreateAuctionRequest request, Long sellerId) {
        var now = clock.instant();
        var seller = userRepository.findById(sellerId)
                .orElseThrow(() -> new ResourceNotFoundException("User", sellerId));
        if(!seller.getSellerStatus().equals(SellerStatus.APPROVED))
            throw new ForbiddenException("SELLER_NOT_APPROVED","Seller is not approved");
        validateTimeWindow(request.startTime(), request.endTime(), now);
        var category = findCategory(request.categoryId());
        var auction = auctionRepository.save(
            new Auction(seller, category, request.title(), request.description(), request.coverImageUrl(), request.startingPrice(), request.minimumIncrement(), request.startTime(), request.endTime()));
        return auctionMapper.toResponse(auction, now);
    }

    /**
     * Publishes an auction (rules R15, R16 live on {@link Auction#publish}).
     *   1. load it with auctionRepository.findById(id); unknown id -> ResourceNotFoundException("Auction", id)
     *   CHALLENGE 11c: only its seller may publish it (R1)  -> ForbiddenException("NOT_AUCTION_OWNER", ...)
     *   2. let the entity apply the rules: auction.publish(now)
     *   3. return the auction as an AuctionResponse
     */
    @Transactional
    public AuctionResponse publishAuction(Long id, Long userId) {
        Auction auction = auctionRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Auction", id));
        Instant clockNow = clock.instant();
        if(auction.getSeller().getId().compareTo(userId) != 0)
            throw new ForbiddenException("NOT_AUCTION_OWNER","Only its seller may publish the auction");
        auction.publish(clockNow);
        return auctionMapper.toResponse(auction, clockNow);
    }

    /**
     * Cancels an auction (rule R17 lives on {@link Auction#cancel}).
     *   1. load it with auctionRepository.findById(id); unknown id -> ResourceNotFoundException("Auction", id)
     *   CHALLENGE 11c: only its seller may cancel it (R1)   -> ForbiddenException("NOT_AUCTION_OWNER", ...)
     *   2. let the entity apply the rules: auction.cancel()
     *   3. return the auction as an AuctionResponse
     */
    @Transactional
    public AuctionResponse cancelAuction(Long id, Long userId) {
        Auction auction= auctionRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Auction", id));
        if(auction.getSeller().getId().compareTo(userId) != 0)
            throw new ForbiddenException("NOT_AUCTION_OWNER","Only its seller may cancel the auction");
        auction.cancel();
        return auctionMapper.toResponse(auction, clock.instant());
    }

    /**
     * Replaces the details of a draft (rules R14, R18; the status rule lives on {@link Auction#updateDetails}).
     *   1. load it with auctionRepository.findById(id); unknown id -> ResourceNotFoundException("Auction", id)
     *   CHALLENGE 11c: only its seller may edit it (R1)     -> ForbiddenException("NOT_AUCTION_OWNER", ...)
     *   2. the same time-window rules as createAuction (R14, R24): START_TIME_IN_PAST, INVALID_TIME_WINDOW,
     *      AUCTION_TOO_SHORT, AUCTION_TOO_LONG
     *   3. if categoryId is given, the category must exist -> ResourceNotFoundException("Category", categoryId)
     *   4. let the entity apply its rules: auction.updateDetails(...)
     *   5. return the auction as an AuctionResponse
     */
    @Transactional
    public AuctionResponse updateAuction(Long id, UpdateAuctionRequest request, Long userId) {
        Auction auction = auctionRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Auction", id));

        if(auction.getSeller().getId().compareTo(userId) != 0)
            throw new ForbiddenException("NOT_AUCTION_OWNER","Only its seller may edit the auction");

        var now = clock.instant();
        validateTimeWindow(request.startTime(), request.endTime(), now);
        var category = findCategory(request.categoryId());

        auction.updateDetails(category,request.title(),request.description(),request.coverImageUrl(),
                request.startingPrice(),request.minimumIncrement(),request.startTime(),request.endTime());

        return auctionMapper.toResponse(auction,now);
    }

    private Category findCategory(Long categoryId) {
        return  categoryId != null ? categoryRepository.findById(categoryId)
                                                      .orElseThrow(() -> new ResourceNotFoundException("Category", categoryId))
                : null;
    }

    private void validateTimeWindow(Instant startTime, Instant endTime, Instant now){
        if (startTime.isBefore(now)) {
            throw new BusinessRuleException("START_TIME_IN_PAST","The auction can't start in the past.");
        }
        if (!endTime.isAfter(startTime)) {
            throw new BusinessRuleException("INVALID_TIME_WINDOW","endTime must be after startTime");
        }
        var length = Duration.between(startTime, endTime);
        if (length.compareTo(MIN_LENGTH) < 0) {
            throw new BusinessRuleException("AUCTION_TOO_SHORT", "An auction must last at least 10 minutes.");
        }
        if (length.compareTo(MAX_LENGTH) > 0) {
            throw new BusinessRuleException("AUCTION_TOO_LONG", "An auction can last at most 4 months (120 days).");
        }
    }
}
