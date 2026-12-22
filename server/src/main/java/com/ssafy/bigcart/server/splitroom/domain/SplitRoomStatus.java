package com.ssafy.bigcart.server.splitroom.domain;

/** 소분 방 상태. 이름은 split_room.status 의 CHECK 값, 앱이 받는 값과 같다. */
public enum SplitRoomStatus {
    /** 모집 중. closes_at 이 지났으면 자동 취소가 돌기 전이라도 모집이 끝난 방으로 본다. */
    OPEN,
    /** 다 참. OPEN 으로 돌아가지 않고, 배송이 모두 끝나도 FULL 로 남는다. */
    FULL,
    /** 닫힘: 삭제, 마감까지 안 참, 쇼퍼 없음, 품절. */
    CANCELED
}
