package com.bigcart.customer.ui.notification

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcIcons
import com.bigcart.core.network.dto.NotificationDto

/** 알림 한 줄의 아이콘과 원 바탕. 읽음 여부와 상관없이 종류만 본다. */
internal data class NotificationLook(val icon: ImageVector, val tint: Color, val background: Color)

/**
 * 서버 notification.type 과 제목으로 아이콘을 고른다.
 * type 은 STATUS_CHANGED, ITEM_SOLD_OUT, ITEM_PICKED, AUTO_CANCELED, STORE_ARRIVED, MEMBERSHIP_RESULT, REVIEW_REMOVED
 * 이거나, 예전 값 ORDER_STATUS_CHANGED / ITEM_STATUS_CHANGED 이다.
 */
internal fun notificationLook(n: NotificationDto): NotificationLook {
    val title = n.title
    val body = n.body
    return when {
        n.type == "ITEM_SOLD_OUT" || n.type == "ITEM_STATUS_CHANGED" || "품절" in title ->
            NotificationLook(BcIcons.box, BcColor.Star, BcColor.PeachSurface)
        n.type == "AUTO_CANCELED" || "취소" in title ->
            NotificationLook(BcIcons.warning, BcColor.ErrorText, BcColor.ErrorSurface)
        n.roomId != null || "소분" in title ->
            NotificationLook(BcIcons.groups, BcColor.Primary, BcColor.InfoSurface)
        "배송을 시작" in title || "배달을 시작" in title || "배송 중" in title ->
            NotificationLook(BcIcons.truck, BcColor.Primary, BcColor.InfoSurface)
        "완료" in title || "수령" in title || "배달이 끝났" in title || "문 앞" in body && "완료" in title ->
            NotificationLook(BcIcons.checkCircle, BcColor.SuccessText, BcColor.SuccessSurface)
        "접수" in title ->
            NotificationLook(BcIcons.receipt, BcColor.Primary, BcColor.InfoSurface)
        n.type == "STORE_ARRIVED" || "장보기" in title || "도착" in title ->
            NotificationLook(BcIcons.cart, BcColor.Primary, BcColor.InfoSurface)
        n.type == "MEMBERSHIP_RESULT" || n.type == "NOTICE" ->
            NotificationLook(BcIcons.shield, BcColor.Navy, BcColor.PinkSurface)
        n.type == "REVIEW_REMOVED" ->
            NotificationLook(BcIcons.warning, BcColor.ErrorText, BcColor.ErrorSurface)
        n.type == "ITEM_PICKED" ->
            NotificationLook(BcIcons.checkCircle, BcColor.SuccessText, BcColor.SuccessSurface)
        else ->
            NotificationLook(BcIcons.notifications, BcColor.Primary, BcColor.InfoSurface)
    }
}
