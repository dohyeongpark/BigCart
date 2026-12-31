package com.bigcart.server.auth.service;

import com.bigcart.server.address.service.AddressService;
import com.bigcart.server.auth.dto.WithdrawRequestDto;
import com.bigcart.server.cart.service.CartService;
import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.auth.LoginAttemptLimiter;
import com.bigcart.server.global.auth.Role;
import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import com.bigcart.server.member.domain.WithdrawnMember;
import com.bigcart.server.member.dto.MemberDto;
import com.bigcart.server.member.service.MemberAccountService;
import com.bigcart.server.member.service.ProfileImageStorage;
import com.bigcart.server.membership.service.MembershipService;
import com.bigcart.server.notification.service.NotificationService;
import com.bigcart.server.order.service.OrderService;
import com.bigcart.server.splitroom.service.SplitRoomService;
import com.bigcart.server.wishlist.service.WishlistService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class WithdrawalServiceImpl implements WithdrawalService {

    private static final Logger log = LoggerFactory.getLogger(WithdrawalServiceImpl.class);

    private final MemberAccountService memberAccountService;
    private final PasswordEncoder passwordEncoder;
    private final LoginAttemptLimiter loginAttemptLimiter;
    private final OrderService orderService;
    private final SplitRoomService splitRoomService;
    private final AddressService addressService;
    private final CartService cartService;
    private final WishlistService wishlistService;
    private final NotificationService notificationService;
    private final MembershipService membershipService;
    private final ProfileImageStorage profileImageStorage;
    /**
     * 지우는 일을 묶는 트랜잭션. READ_COMMITTED 로 연다: 회원 행을 잠근 뒤의 확인이 그때까지 커밋된 주문과 방을 모두 봐야 한다.
     * 기본 격리 수준(REPEATABLE_READ)에서는 트랜잭션이 처음 읽은 시점의 것만 보여서,
     * 잠그기 전에 읽는 것이 하나라도 있으면 잠금을 기다리는 동안 들어온 주문을 놓친다.
     */
    private final TransactionTemplate readCommitted;

    public WithdrawalServiceImpl(MemberAccountService memberAccountService, PasswordEncoder passwordEncoder,
                                 LoginAttemptLimiter loginAttemptLimiter, OrderService orderService,
                                 SplitRoomService splitRoomService, AddressService addressService,
                                 CartService cartService, WishlistService wishlistService,
                                 NotificationService notificationService, MembershipService membershipService,
                                 ProfileImageStorage profileImageStorage,
                                 PlatformTransactionManager transactionManager) {
        this.memberAccountService = memberAccountService;
        this.passwordEncoder = passwordEncoder;
        this.loginAttemptLimiter = loginAttemptLimiter;
        this.orderService = orderService;
        this.splitRoomService = splitRoomService;
        this.addressService = addressService;
        this.cartService = cartService;
        this.wishlistService = wishlistService;
        this.notificationService = notificationService;
        this.membershipService = membershipService;
        this.profileImageStorage = profileImageStorage;
        this.readCommitted = new TransactionTemplate(transactionManager);
        this.readCommitted.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /**
     * 이 메서드에는 트랜잭션을 걸지 않는다(로그인과 같다). 비밀번호 확인은 일부러 느린 해시 계산이라
     * DB 연결과 회원 행 잠금을 쥐지 않고 끝내고, 지우는 일만 트랜잭션 하나로 묶는다.
     */
    @Override
    public void withdraw(AuthUser user, WithdrawRequestDto request, String clientIp) {
        if (user.role() == Role.ADMIN) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "관리자 계정은 탈퇴할 수 없어요.");
        }
        long userId = user.id();
        MemberDto member = requireActive(memberAccountService.findById(userId));
        // 확인하기 전에 시도를 센다. 로그인과 같은 횟수를 쓴다(같은 주소에서 10분에 5번).
        loginAttemptLimiter.acquire(userId, clientIp);
        if (!passwordEncoder.matches(request.password(), member.getPasswordHash())) {
            throw new BusinessException(ErrorCode.INVALID_PASSWORD);
        }
        loginAttemptLimiter.reset(userId, clientIp);
        // 잠그기 전에 먼저 본다. 진행 중인 주문이 있는 회원의 행은 그 주문을 처리하는 쇼퍼 동작도 쓰므로(알림, 스탬프) 잠그지 않고 끝낸다.
        // 이 확인은 아래 트랜잭션 밖에 둔다. 한 트랜잭션에서 같은 조회를 두 번 하면 MyBatis 가 DB 를 다시 읽지 않고
        // 첫 결과를 돌려줘서, 잠근 뒤의 확인이 그사이 들어온 주문을 보지 못한다.
        requireNothingInProgress(user);
        String checkedPasswordHash = member.getPasswordHash();
        readCommitted.executeWithoutResult(status -> erase(user, checkedPasswordHash));
    }

    /** 트랜잭션 안에서 부른다. 진행 중인 일이 없으면 회원의 데이터를 지우고 users 행의 개인정보를 비운다. */
    private void erase(AuthUser user, String checkedPasswordHash) {
        long userId = user.id();
        // 회원 행을 잠근다. 이 회원의 주문·방 저장과 주문 수락은 저장 직전에 같은 행을 공유 잠금으로 읽으므로
        // (MemberService.requireNotWithdrawn) 먼저 들어온 쪽이 끝난 뒤의 값을 서로 본다.
        MemberDto member = requireActive(memberAccountService.findByIdForUpdate(userId));
        if (!checkedPasswordHash.equals(member.getPasswordHash())) {
            // 비밀번호를 확인한 뒤 잠그기 전에 비밀번호가 바뀌었다(재설정). 확인한 것은 지금 비밀번호가 아니다.
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        // 잠금을 기다리는 동안 들어온 주문과 방을 본다. 이 트랜잭션에서 처음 하는 조회라 지금 커밋된 것을 읽는다.
        requireNothingInProgress(user);

        addressService.deleteAllOnWithdrawal(userId);
        cartService.deleteAllOnWithdrawal(userId);
        wishlistService.deleteAllOnWithdrawal(userId);
        notificationService.deleteAllOnWithdrawal(userId);
        // 심사 대기 중인 회원권을 닫고 커밋 뒤에 그 사진을 지운다. 승인된 회원권 행은 기록으로 남는다.
        membershipService.closePendingForWithdrawal(userId);
        // TODO: 주문 기록(orders 에 복사된 주소 포함)과 후기를 탈퇴 뒤 언제까지 둘지 정해지지 않았다.
        //  정해지면 그 기간이 지난 것을 지우거나 가리는 작업을 더한다.
        profileImageStorage.deleteAfterCommit(member.getProfileImageUrl());
        memberAccountService.withdraw(userId, WithdrawnMember.emailOf(userId), WithdrawnMember.NAME,
                WithdrawnMember.PHONE, WithdrawnMember.PASSWORD_HASH);
        log.info("회원 탈퇴: userId={}, role={}", userId, member.getRole());
    }

    /** 끝나지 않은 주문(고객으로 한 주문, 쇼퍼로 맡은 주문)이나 방장으로 모집 중인 소분 방이 있으면 WITHDRAWAL_BLOCKED. */
    private void requireNothingInProgress(AuthUser user) {
        if (orderService.hasUnfinishedOrders(user.id())) {
            throw new BusinessException(ErrorCode.WITHDRAWAL_BLOCKED, user.role() == Role.SHOPPER
                    ? "맡은 주문이 끝나지 않아 탈퇴할 수 없어요. 배달을 마친 뒤에 다시 시도해 주세요."
                    : "끝나지 않은 주문이 있어 탈퇴할 수 없어요. 주문을 받거나 취소한 뒤에 다시 시도해 주세요.");
        }
        if (splitRoomService.hasOpenRoomAsHost(user.id())) {
            throw new BusinessException(ErrorCode.WITHDRAWAL_BLOCKED,
                    "모집 중인 소분 방이 있어 탈퇴할 수 없어요. 방을 삭제한 뒤에 다시 시도해 주세요.");
        }
    }

    private static MemberDto requireActive(MemberDto member) {
        if (member == null || member.getWithdrawnAt() != null) {
            // 토큰은 유효하지만 그사이 탈퇴했거나 계정이 없어진 경우
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        return member;
    }
}
