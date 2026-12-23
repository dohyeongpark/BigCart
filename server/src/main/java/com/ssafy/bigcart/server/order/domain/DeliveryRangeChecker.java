package com.ssafy.bigcart.server.order.domain;

/**
 * 문 앞 배송 가능 판정 (명세서 5장 "장바구니·주문").
 * 선택한 매장 좌표와 배송지 좌표의 직선거리(하버사인)가 매장 delivery_radius_km 이하이면 배송 가능하다.
 */
public class DeliveryRangeChecker {

    /** 지구 평균 반지름 (km). */
    static final double EARTH_RADIUS_KM = 6371.0;

    /** 부동소수 오차 허용치 (km, 1mm). 반경과 딱 같은 거리가 오차로 아주 조금 넘어도 가능으로 본다. */
    static final double EPSILON_KM = 1e-6;

    /**
     * 배송 가능 여부를 판정한다. 범위 밖이면 예외 대신 available=false 와 사유를 돌려준다.
     *
     * @throws IllegalArgumentException 위도·경도가 범위를 벗어나거나 반경이 0 이하일 때
     */
    public DeliveryAvailability check(double storeLat, double storeLng, int radiusKm,
                                      double destLat, double destLng) {
        if (radiusKm <= 0) {
            throw new IllegalArgumentException("배송 반경은 0보다 커야 합니다: " + radiusKm);
        }
        double distanceKm = distanceKm(storeLat, storeLng, destLat, destLng);
        if (distanceKm <= radiusKm + EPSILON_KM) {
            return new DeliveryAvailability(true, distanceKm, radiusKm, null);
        }
        String reason = String.format("선택한 매장에서 %dkm 이내만 문 앞 배송돼요 (배송지까지 약 %.1fkm)",
                radiusKm, distanceKm);
        return new DeliveryAvailability(false, distanceKm, radiusKm, reason);
    }

    /** 두 좌표 사이 직선거리 (하버사인 공식, km). */
    public static double distanceKm(double lat1, double lng1, double lat2, double lng2) {
        validate(lat1, lng1);
        validate(lat2, lng2);
        double phi1 = Math.toRadians(lat1);
        double phi2 = Math.toRadians(lat2);
        double dPhi = Math.toRadians(lat2 - lat1);
        double dLambda = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dPhi / 2) * Math.sin(dPhi / 2)
                + Math.cos(phi1) * Math.cos(phi2) * Math.sin(dLambda / 2) * Math.sin(dLambda / 2);
        return 2 * EARTH_RADIUS_KM * Math.asin(Math.min(1.0, Math.sqrt(a)));
    }

    /**
     * 두 좌표 사이 직선거리 (m, 반올림). 소분 방의 배송 순서는 매장에서 이 거리가 가까운 순이고,
     * 쇼퍼 화면과 고객 화면의 순서가 같도록 둘 다 이 값으로 줄 세운다.
     */
    public static int distanceM(double lat1, double lng1, double lat2, double lng2) {
        return (int) Math.round(1000 * distanceKm(lat1, lng1, lat2, lng2));
    }

    private static void validate(double lat, double lng) {
        if (Double.isNaN(lat) || Double.isNaN(lng) || lat < -90 || lat > 90 || lng < -180 || lng > 180) {
            throw new IllegalArgumentException("좌표가 범위를 벗어났습니다: " + lat + ", " + lng);
        }
    }
}
