package com.ssafy.bigcart.server.shopper.service;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.auth.Role;
import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;
import com.ssafy.bigcart.server.order.domain.DeliveryProgress;
import com.ssafy.bigcart.server.shopper.dto.ShopperLocationRequestDto;
import com.ssafy.bigcart.server.shopper.dto.ShopperLocationResponseDto;
import com.ssafy.bigcart.server.shopper.mapper.ShopperOrderMapper;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 서버가 한 대뿐이고 위치는 10초마다 새로 오므로 DB 테이블을 두지 않는다(비밀번호 재설정 인증번호와 같은 이유).
 */
@Service
public class ShopperLocationServiceImpl implements ShopperLocationService {

    private record Location(double latitude, double longitude, Instant receivedAt) {
    }

    private final Map<Long, Location> locations = new ConcurrentHashMap<>();
    private final ShopperOrderMapper mapper;
    private final Clock clock;

    public ShopperLocationServiceImpl(ShopperOrderMapper mapper, Clock clock) {
        this.mapper = mapper;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public ShopperLocationResponseDto report(AuthUser user, ShopperLocationRequestDto request) {
        user.requireRole(Role.SHOPPER);
        Double latitude = request == null ? null : request.latitude();
        Double longitude = request == null ? null : request.longitude();
        if ((latitude == null) != (longitude == null) || (latitude != null && !isOnEarth(latitude, longitude))) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "위치를 다시 확인해 주세요.");
        }
        if (!mapper.existsDeliveringOrder(user.id())) {
            locations.remove(user.id());
            return new ShopperLocationResponseDto(false);
        }
        if (latitude != null) {
            locations.put(user.id(), new Location(latitude, longitude, clock.instant()));
        }
        return new ShopperLocationResponseDto(true);
    }

    @Override
    public DeliveryProgress.Fix lastFix(Long shopperId) {
        Location location = shopperId == null ? null : locations.get(shopperId);
        if (location == null) {
            return null;
        }
        return new DeliveryProgress.Fix(new DeliveryProgress.Point(location.latitude(), location.longitude()),
                Duration.between(location.receivedAt(), clock.instant()).toSeconds());
    }

    private static boolean isOnEarth(double latitude, double longitude) {
        return latitude >= -90 && latitude <= 90 && longitude >= -180 && longitude <= 180;
    }
}
