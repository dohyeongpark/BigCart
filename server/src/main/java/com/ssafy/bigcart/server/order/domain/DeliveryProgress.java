package com.ssafy.bigcart.server.order.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * 배송 중인 쇼퍼가 매장에서 내 문 앞까지 얼마나 왔는지 계산한다.
 * 길은 매장 → 먼저 받는 배송지들 → 내 배송지를 직선으로 이은 것이고, 내 배송지가 100% 다.
 * 쇼퍼 앱이 보낸 위치가 방금 것이면 그 위치를 그대로 쓴다(다음 배송지까지 남은 직선 거리만큼 구간 끝에서 뺀다).
 * 위치가 없거나 오래됐으면 마지막으로 확실한 지점(출발한 매장, 배달을 마친 앞 배송지, 마지막으로 받은 위치)에서
 * 지난 시간만큼 일정한 속도로 왔다고 추정한다. 추정으로는 구간의 90% 를 넘지 않아 다음 배송지에 미리 닿지 않는다.
 */
public final class DeliveryProgress {

    /** 추정할 때 쓰는 직선 거리 기준 이동 속도 (km/h). 신호·골목·주차를 감안해 느리게 잡았다. */
    static final double SPEED_KMH = 20.0;

    /** 한 구간의 최소 길이 (km). 같은 건물 이웃처럼 거리가 0 에 가까워도 막대에서 겹치지 않게 한다. */
    static final double MIN_LEG_KM = 0.3;

    /** 추정만으로 갈 수 있는 구간의 비율. */
    static final double LEG_CAP = 0.9;

    /** 쇼퍼 앱은 10초마다 위치를 보낸다. 이보다 오래된 위치는 지금 위치로 보지 않고 추정의 출발점으로만 쓴다. */
    static final long FRESH_FIX_SECONDS = 60;

    private DeliveryProgress() {
    }

    public record Point(double lat, double lng) {
    }

    /**
     * 배송지 하나.
     *
     * @param secondsSinceDelivered 배달 완료 뒤 지난 초. 아직 배달하지 않았으면 null
     */
    public record Stop(Point point, Long secondsSinceDelivered) {
    }

    /**
     * 쇼퍼 앱이 보낸 위치.
     *
     * @param secondsAgo 받은 뒤 지난 초
     */
    public record Fix(Point point, long secondsAgo) {
    }

    /**
     * @param shopperPercent 쇼퍼의 위치 0~99
     * @param stopPercents   배송지마다의 위치. 마지막(나)은 100, 그 앞은 1~99
     * @param estimated      방금 받은 위치가 없어 시간으로 추정했으면 true
     */
    public record Result(int shopperPercent, List<Integer> stopPercents, boolean estimated) {
    }

    /**
     * @param route                배송 순서대로의 배송지. 마지막이 내 배송지다
     * @param secondsSinceDeparted 배송 출발 뒤 지난 초
     * @param fix                  쇼퍼가 마지막으로 보낸 위치. 없으면 null
     * @throws IllegalArgumentException route 가 비었을 때
     */
    public static Result of(Point store, List<Stop> route, long secondsSinceDeparted, Fix fix) {
        if (route.isEmpty()) {
            throw new IllegalArgumentException("배송지가 하나는 있어야 합니다");
        }
        double[] reachedKm = new double[route.size()];
        Point from = store;
        double km = 0;
        for (int i = 0; i < route.size(); i++) {
            Point to = route.get(i).point();
            km += Math.max(MIN_LEG_KM, distanceKm(from, to));
            reachedKm[i] = km;
            from = to;
        }
        double totalKm = km;

        // 내 앞에서 마지막으로 배달을 마친 곳이 쇼퍼가 확실히 있었던 지점이다. 없으면 매장.
        int next = 0;
        double knownKm = 0;
        long knownSeconds = Math.max(0, secondsSinceDeparted);
        for (int i = route.size() - 2; i >= 0; i--) {
            Long sinceDelivered = route.get(i).secondsSinceDelivered();
            if (sinceDelivered != null) {
                next = i + 1;
                knownKm = reachedKm[i];
                knownSeconds = Math.max(0, sinceDelivered);
                break;
            }
        }
        double legStartKm = knownKm;
        double legEndKm = reachedKm[next];

        // 방금 받은 위치는 그대로 쓴다. 오래된 위치는 그 지점을 떠난 뒤에 받은 것만 추정의 출발점으로 쓴다.
        long fixSeconds = fix == null ? Long.MAX_VALUE : Math.max(0, fix.secondsAgo());
        boolean estimated = fixSeconds > FRESH_FIX_SECONDS;
        if (!estimated || fixSeconds <= knownSeconds) {
            double leftKm = Math.min(distanceKm(fix.point(), route.get(next).point()), legEndKm - legStartKm);
            knownKm = legEndKm - leftKm;
            knownSeconds = fixSeconds;
        }
        double shopperKm = knownKm;
        if (estimated) {
            double capKm = legStartKm + (legEndKm - legStartKm) * LEG_CAP;
            shopperKm += Math.min(knownSeconds / 3600.0 * SPEED_KMH, Math.max(0, capKm - knownKm));
        }

        List<Integer> stopPercents = new ArrayList<>();
        for (int i = 0; i < route.size() - 1; i++) {
            stopPercents.add(Math.clamp(percent(reachedKm[i], totalKm), 1, 99));
        }
        stopPercents.add(100);
        return new Result(Math.clamp(percent(shopperKm, totalKm), 0, 99), List.copyOf(stopPercents), estimated);
    }

    private static double distanceKm(Point a, Point b) {
        return DeliveryRangeChecker.distanceKm(a.lat(), a.lng(), b.lat(), b.lng());
    }

    private static int percent(double km, double totalKm) {
        return (int) Math.round(100 * km / totalKm);
    }
}
