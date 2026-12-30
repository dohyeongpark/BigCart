package com.bigcart.core.network

import com.bigcart.core.model.ItemStatus
import com.bigcart.core.model.OrderStatus
import com.bigcart.core.network.dto.CartItemDto
import com.bigcart.core.network.dto.CartQuantityRequest
import com.bigcart.core.network.dto.FcmTokenRequest
import com.bigcart.core.network.dto.LoginResponse
import com.bigcart.core.network.dto.LogoutRequest
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.NicknameRule
import com.bigcart.core.network.dto.OrderDeliveryDto
import com.bigcart.core.network.dto.OrderDetailDto
import com.bigcart.core.network.dto.PhoneRule
import com.bigcart.core.network.dto.ReceiptSummaryRequest
import com.bigcart.core.network.dto.Role
import com.bigcart.core.network.dto.ShopperLocationRequest
import com.bigcart.core.network.dto.ShopperLocationResponse
import com.bigcart.core.network.dto.ShopperOrderDetailDto
import com.bigcart.core.network.dto.ShopperSettlementDto
import com.bigcart.core.network.dto.SignupRequest
import com.bigcart.core.network.dto.StoreDto
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 앱 DTO 가 서버(Spring, Jackson) 응답 모양을 그대로 읽는지 확인한다.
 * JSON 은 서버 record 의 필드 순서·이름대로 손으로 적었다(서버 dto 패키지, 2026-12-14 기준).
 * 서버가 주는데 앱이 모르는 필드(receiveType, lockerName 등)는 무시돼야 한다.
 */
class ApiContractTest {

    // NetworkModule.provideJson 과 같은 설정
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    // ---- 오류 응답 ----

    @Test fun `server error code maps to same enum`() {
        val e = parseApiError(409, """{"code":"ORDER_ALREADY_ASSIGNED","message":"이미 배정된 주문이에요."}""")
        assertEquals(ApiErrorCode.ORDER_ALREADY_ASSIGNED, e.code)
        assertEquals("이미 배정된 주문이에요.", e.serverMessage)
        assertEquals(409, e.httpStatus)
    }

    @Test fun `validation error keeps app message for display`() {
        val e = parseApiError(400, """{"code":"INVALID_INPUT","message":"email: must be a well-formed email address"}""")
        assertEquals(ApiErrorCode.INVALID_INPUT, e.code)
        assertEquals(ApiErrorCode.INVALID_INPUT.message, e.message)
    }

    @Test fun `unknown code falls back to http status`() {
        assertEquals(ApiErrorCode.FORBIDDEN, parseApiError(403, """{"code":"SOMETHING_NEW"}""").code)
        assertEquals(ApiErrorCode.UNAUTHORIZED, parseApiError(401, null).code)
        assertEquals(ApiErrorCode.INTERNAL_ERROR, parseApiError(502, "<html>Bad Gateway</html>").code)
        assertEquals(ApiErrorCode.UNKNOWN, parseApiError(418, "").code)
    }

    // 로그인을 5번 틀렸을 때와 인증번호를 여러 번 받았을 때 서버가 같은 코드(429)를 준다. 서버 문구는 둘이 다르다.
    @Test fun `too many requests maps to its own code`() {
        val login = parseApiError(429, """{"code":"TOO_MANY_REQUESTS","message":"로그인을 여러 번 틀렸어요. 10분 뒤에 다시 시도해 주세요."}""")
        assertEquals(ApiErrorCode.TOO_MANY_REQUESTS, login.code)
        assertEquals("시도 횟수를 넘었어요. 10분 뒤에 다시 시도해 주세요.", login.message)
        assertEquals(ApiErrorCode.TOO_MANY_REQUESTS, parseApiError(429, null).code)
    }

    // 사진 올리기가 몰려 서버가 사진을 열 자리가 없을 때(503). 10분을 기다리라는 429 문구와 달라야 한다.
    @Test fun `server busy maps to its own code and message`() {
        val busy = parseApiError(503, """{"code":"SERVER_BUSY","message":"지금 요청이 많아요. 잠시 후 다시 시도해 주세요."}""")
        assertEquals(ApiErrorCode.SERVER_BUSY, busy.code)
        assertEquals("지금 요청이 많아요. 잠시 후 다시 시도해 주세요.", busy.message)
        // 본문이 없는 503(서버 앞단이 준 것)은 전처럼 일반 서버 오류로 본다.
        assertEquals(ApiErrorCode.INTERNAL_ERROR, parseApiError(503, null).code)
    }

    // 한도 숫자(100가지, 1,000만 원)는 서버가 정한다. 앱 문구에는 숫자가 없고 화면에는 서버 문구를 보여 준다.
    @Test fun `limit errors show the server message and other errors keep the app message`() {
        val kinds = parseApiError(400, """{"code":"ORDER_ITEM_LIMIT_EXCEEDED","message":"한 번에 주문할 수 있는 상품은 100가지까지예요."}""")
        assertEquals(ApiErrorCode.ORDER_ITEM_LIMIT_EXCEEDED, kinds.code)
        assertTrue(kinds.code.isOrderLimit)
        assertEquals("한 번에 주문할 수 있는 상품은 100가지까지예요.", kinds.displayMessage)

        val amount = parseApiError(400, """{"code":"ORDER_AMOUNT_LIMIT_EXCEEDED","message":"한 번에 주문할 수 있는 상품 금액은 1,000만 원까지예요."}""")
        assertTrue(amount.code.isOrderLimit)
        assertEquals("한 번에 주문할 수 있는 상품 금액은 1,000만 원까지예요.", amount.displayMessage)

        val full = parseApiError(400, """{"code":"CART_FULL","message":"장바구니에는 상품을 100가지까지 담을 수 있어요."}""")
        assertEquals(ApiErrorCode.CART_FULL, full.code)
        assertFalse(full.code.isOrderLimit)
        assertEquals("장바구니에는 상품을 100가지까지 담을 수 있어요.", full.displayMessage)

        // 서버 문구가 없으면 숫자 없는 앱 문구
        assertEquals(ApiErrorCode.ORDER_ITEM_LIMIT_EXCEEDED.message, parseApiError(400, """{"code":"ORDER_ITEM_LIMIT_EXCEEDED"}""").displayMessage)
        // 다른 코드는 서버 문구(필드명이 섞인다)를 쓰지 않는다
        val invalid = parseApiError(400, """{"code":"INVALID_INPUT","message":"items: must not be empty"}""")
        assertEquals(ApiErrorCode.INVALID_INPUT.message, invalid.displayMessage)
        // 이 코드를 모르는 옛 앱처럼 code 가 없으면 400 은 INVALID_INPUT 이다
        assertEquals(ApiErrorCode.INVALID_INPUT, parseApiError(400, null).code)
    }

    @Test fun `every server ErrorCode name exists in app enum`() {
        // 서버 global.error.ErrorCode 의 이름 목록. 서버에 코드가 늘면 여기와 ApiErrorCode 에 같이 추가한다.
        val server = listOf(
            "INVALID_INPUT", "UNAUTHORIZED", "FORBIDDEN", "NOT_FOUND", "INTERNAL_ERROR", "SERVER_BUSY",
            "EMAIL_DUPLICATED", "NICKNAME_DUPLICATED", "NICKNAME_NOT_ALLOWED",
            "INVALID_CREDENTIALS", "MEMBER_NOT_FOUND", "MEMBERSHIP_NOT_APPROVED", "MEMBERSHIP_REVIEW_BUSY",
            "INVALID_VERIFICATION_CODE", "VERIFICATION_CODE_EXPIRED", "TOO_MANY_REQUESTS",
            "INVALID_PASSWORD", "WITHDRAWAL_BLOCKED",
            "ADDRESS_LIMIT_EXCEEDED",
            "ORDER_NOT_CANCELABLE", "OUT_OF_DELIVERY_RANGE", "INVALID_STATUS", "DELIVERY_SLOT_CLOSED",
            "ORDER_AMOUNT_CHANGED", "ORDER_ITEM_LIMIT_EXCEEDED", "ORDER_AMOUNT_LIMIT_EXCEEDED", "CART_FULL",
            "SPLIT_ROOM_CLOSED", "SPLIT_QUANTITY_EXCEEDED", "SPLIT_ALREADY_JOINED", "SPLIT_ROOM_HAS_MEMBERS",
            "ORDER_ALREADY_ASSIGNED", "NOT_AT_STORE", "ITEMS_PENDING", "RECEIPT_MISMATCH",
            "REVIEW_WRITE_EXPIRED", "REVIEW_EDIT_EXPIRED", "REVIEW_ALREADY_WRITTEN",
            "REVIEW_ALREADY_REPORTED", "REVIEW_REPORT_OWN", "REVIEW_REPORT_LIMIT_EXCEEDED",
        )
        assertEquals("서버 ErrorCode 는 41개다. 늘었으면 위 목록에 더한다", 41, server.size)
        val missing = server.filter { ApiErrorCode.fromOrNull(it) == null }
        assertTrue("앱에 없는 서버 오류 코드: $missing", missing.isEmpty())
    }

    // ---- 인증 경로 ----

    @Test fun `auth endpoints skip token except logout`() {
        assertTrue(AuthInterceptor.isAuthEndpoint("/api/auth/login"))
        assertTrue(AuthInterceptor.isAuthEndpoint("/api/auth/signup"))
        assertFalse(AuthInterceptor.isAuthEndpoint("/api/auth/logout"))
        assertFalse(AuthInterceptor.isAuthEndpoint("/api/members/me"))
    }

    // ---- 요청 본문 ----

    @Test fun `fcm token request uses server field name`() {
        assertEquals("""{"token":"abc"}""", json.encodeToString(FcmTokenRequest.serializer(), FcmTokenRequest("abc")))
    }

    // 서버 LogoutRequestDto: 기기 토큰이 있으면 fcmToken 으로, 없으면 빈 객체(본문은 항상 보낸다).
    @Test fun `logout request sends this device fcm token or an empty object`() {
        assertEquals("""{"fcmToken":"abc"}""", json.encodeToString(LogoutRequest.serializer(), LogoutRequest("abc")))
        assertEquals("{}", json.encodeToString(LogoutRequest.serializer(), LogoutRequest(null)))
    }

    // 서버 SignupRequestDto 의 phone @Pattern 과 같은 결과여야 한다(서버 AuthApiIntegrationTest 와 같은 예).
    @Test fun `phone rule matches server signup rule`() {
        listOf("01012345678", "010-1234-5678", "010 1234 5678", "011-123-4567", "0161234567", " 010-1234-5678 ")
            .forEach { assertTrue(it, PhoneRule.isValid(it)) }
        listOf("", "없음", "1234", "02-123-4567", "010-1234-567", "010-12345-6789", "+82 10-1234-5678", "010--1234-5678")
            .forEach { assertFalse(it, PhoneRule.isValid(it)) }
    }

    @Test fun `signup omits role when null`() {
        val body = json.encodeToString(SignupRequest.serializer(), SignupRequest("a@b.c", "password1", "홍길동", "01012345678"))
        assertFalse(body.contains("role"))
        val shopper = json.encodeToString(
            SignupRequest.serializer(),
            SignupRequest("a@b.c", "password1", "홍길동", "01012345678", Role.SHOPPER),
        )
        assertTrue(shopper.contains("\"role\":\"SHOPPER\""))
        assertFalse(body.contains("nickname"))
        val named = json.encodeToString(
            SignupRequest.serializer(),
            SignupRequest("a@b.c", "password1", "홍길동", "01012345678", nickname = "장보기왕"),
        )
        assertTrue(named.contains("\"nickname\":\"장보기왕\""))
    }

    // 영수증 요약(SCRUM-36): 사진 없이 JSON. 품목별 금액의 키는 orderItemId 문자열.
    @Test fun `receipt summary matches server request shape`() {
        val full = json.encodeToString(
            ReceiptSummaryRequest.serializer(),
            ReceiptSummaryRequest(matchedCount = 2, recognizedTotal = 61380, itemPrices = mapOf(101L to 24990, 102L to 36390)),
        )
        assertEquals("""{"matchedCount":2,"recognizedTotal":61380,"itemPrices":{"101":24990,"102":36390}}""", full)
        // 합계 줄을 못 읽었고 읽은 품목 금액도 없으면 일치 수만 보낸다(서버는 빠진 itemPrices 를 빈 맵으로 본다).
        assertEquals("""{"matchedCount":0}""", json.encodeToString(ReceiptSummaryRequest.serializer(), ReceiptSummaryRequest(matchedCount = 0)))
    }

    @Test fun `cart quantity request uses server field name`() {
        assertEquals("""{"quantity":3}""", json.encodeToString(CartQuantityRequest.serializer(), CartQuantityRequest(3)))
    }

    // ---- 응답 본문 ----

    // 서버 CartItemDto(2026-12-22): 상품 목록의 상품과 같은 필드 + quantity
    @Test fun `my cart`() {
        val r = json.decodeFromString(
            ListSerializer(CartItemDto.serializer()),
            """
            [{"id":61,"name":"동물복지란","category":"계란","price":16990,"imageUrl":"https://img.example/61.jpg","unit":"20ea x 2","orderCount":120,"quantity":999},
             {"id":2,"name":"아몬드","category":"견과류","price":21990,"imageUrl":null,"unit":null,"orderCount":0,"quantity":1}]
            """.trimIndent(),
        )
        assertEquals(CartItemDto(61, "동물복지란", "계란", 16990, "https://img.example/61.jpg", "20ea x 2", 120, 999), r[0])
        assertEquals(CartItemDto(2, "아몬드", "견과류", 21990, null, null, 0, 1), r[1])
        assertEquals(emptyList<CartItemDto>(), json.decodeFromString(ListSerializer(CartItemDto.serializer()), "[]"))
    }

    @Test fun `login response`() {
        val r = json.decodeFromString(LoginResponse.serializer(), """{"accessToken":"jwt","role":"SHOPPER","approved":false}""")
        assertEquals(Role.SHOPPER, r.role)
        assertFalse(r.approved)
    }

    @Test fun `me response with stamp`() {
        val r = json.decodeFromString(
            MemberDto.serializer(),
            """{"id":1,"email":"bigcart@gmail.com","name":"국가희","phone":"01000000000","role":"CUSTOMER","stampCount":3}""",
        )
        assertEquals(3, r.stampCount)
        assertNull(r.nickname)
        val named = json.decodeFromString(
            MemberDto.serializer(),
            """{"id":1,"email":"a@b.c","name":"홍길동","nickname":"장보기왕","phone":"010","role":"CUSTOMER","stampCount":0,"grade":"WELCOME"}""",
        )
        assertEquals("장보기왕", named.nickname)
        assertEquals(0, named.stampCount)
        assertEquals("웰컴", named.gradeLabel)
        assertNull(r.gradeLabel)
    }

    @Test fun `nickname length rule matches server`() {
        assertFalse(NicknameRule.isValidLength("가"))
        assertFalse(NicknameRule.isValidLength("  가  "))
        assertTrue(NicknameRule.isValidLength("가나"))
        assertTrue(NicknameRule.isValidLength("가".repeat(20)))
        assertFalse(NicknameRule.isValidLength("가".repeat(21)))
    }

    @Test fun `store with tel`() {
        val r = json.decodeFromString(
            StoreDto.serializer(),
            """{"id":1,"name":"코스트코 대구점","address":"대구 북구","latitude":35.9,"longitude":128.6,"tel":"1899-9900"}""",
        )
        assertEquals("1899-9900", r.tel)
    }

    @Test fun `customer order detail ignores pickup leftovers`() {
        val r = json.decodeFromString(
            OrderDetailDto.serializer(),
            """
            {"id":7,"storeName":"코스트코 대구점","status":"SHOPPING","receiveType":"DELIVERY",
             "shopperName":"박도형","shopperPhone":"01011112222",
             "items":[{"productId":3,"name":"우유","quantity":2,"price":5990,"status":"SOLD_OUT"}],
             "itemsAmount":11980,"serviceFee":1000,"deliveryFee":3000,"refundAmount":11980,"totalAmount":4000,
             "address":"대구 동구","lockerName":null,"createdAt":"2026-12-14T13:00:00.123456",
             "requestNote":null,"approvedAmount":15980,
             "history":[{"status":"PLACED","changedAt":"2026-12-14T13:00:00"},{"status":"SHOPPING","changedAt":"2026-12-14T13:20:00"}]}
            """.trimIndent(),
        )
        assertEquals(OrderStatus.SHOPPING, r.status)
        assertEquals(ItemStatus.SOLD_OUT, r.items.single().status)
        assertEquals(15980, r.approvedAmount)
        assertEquals(listOf(OrderStatus.PLACED, OrderStatus.SHOPPING), r.history.map { it.status })
        assertNull(r.requestNote)
    }

    // 서버 ShopperSettlementDto (SCRUM-122)
    @Test fun `shopper settlement`() {
        val day = json.decodeFromString(
            ShopperSettlementDto.serializer(),
            """{"period":"DAY","startDate":"2026-12-19","endDate":"2026-12-19","deliveryCount":1,"totalAmount":3500,
              "deliveries":[{"orderId":12,"storeName":"코스트코 대구점","completedAt":"2026-12-19T18:00:00","amount":3500}],"groups":[]}""",
        )
        assertEquals(12L, day.deliveries.single().orderId)
        val month = json.decodeFromString(
            ShopperSettlementDto.serializer(),
            """{"period":"MONTH","startDate":"2026-12-01","endDate":"2026-12-31","deliveryCount":2,"totalAmount":7000,"deliveries":[],
              "groups":[{"startDate":"2026-12-01","endDate":"2026-12-06","deliveryCount":2,"amount":7000}]}""",
        )
        assertEquals(7000, month.totalAmount)
        assertEquals("2026-12-06", month.groups.single().endDate)
    }

    // 서버 OrderItemDto·ShopperOrderItemDto·CatalogItemDto.imageUrl (2026-12-18 master 반영)
    @Test fun `item imageUrl is read when server sends it and null when absent`() {
        val withImage = json.decodeFromString(
            com.bigcart.core.network.dto.OrderItemDto.serializer(),
            """{"productId":3,"name":"우유","quantity":2,"price":5990,"status":"PICKED","reviewId":null,"imageUrl":"https://img.example/3.jpg"}""",
        )
        assertEquals("https://img.example/3.jpg", withImage.imageUrl)
        val shopper = json.decodeFromString(
            com.bigcart.core.network.dto.ShopperOrderItemDto.serializer(),
            """{"orderItemId":9,"productId":3,"name":"우유","quantity":2,"price":5990,"zone":"냉장","status":"PENDING","imageUrl":null}""",
        )
        assertNull(shopper.imageUrl)
        val catalog = json.decodeFromString(
            com.bigcart.core.network.dto.CatalogItemDto.serializer(),
            """{"id":3,"name":"우유","category":"유제품","price":5990,"keywords":[]}""",
        )
        assertNull(catalog.imageUrl)
    }

    @Test fun `shopper order detail before payment`() {
        val r = json.decodeFromString(
            ShopperOrderDetailDto.serializer(),
            """
            {"id":7,"storeName":"코스트코 대구점","status":"ASSIGNED","receiveType":"DELIVERY",
             "customerName":"장보기왕","customerPhone":"01000000000","address":"대구 동구",
             "lockerName":null,"lockerAddress":null,"requestNote":"문 앞에 두세요","arrivedAt":null,
             "items":[{"orderItemId":11,"productId":3,"name":"우유","quantity":2,"price":5990,"zone":"냉장","status":"PENDING"}],
             "itemsAmount":11980,"refundAmount":0,"paidAmount":null,"paidAt":null,"completedAt":null,
             "createdAt":"2026-12-14T13:00:00"}
            """.trimIndent(),
        )
        assertEquals(OrderStatus.ASSIGNED, r.status)
        assertEquals("장보기왕", r.customerName) // 닉네임(없으면 서버가 가린 이름, SCRUM-77)
        assertNull(r.paidAmount)
        assertEquals("냉장", r.items.single().zone)
    }

    @Test fun `shopper order detail with receipt summary`() {
        val r = json.decodeFromString(
            ShopperOrderDetailDto.serializer(),
            """
            {"id":7,"storeName":"코스트코 대구점","status":"SHOPPING","customerName":"장보기왕",
             "customerPhone":"01000000000","address":"대구 동구","requestNote":null,"arrivedAt":"2026-12-14T13:10:00",
             "items":[{"orderItemId":101,"productId":3,"name":"우유","quantity":2,"price":5990,"zone":"냉장","status":"PICKED","imageUrl":null,"receiptPrice":11980},
                      {"orderItemId":102,"productId":4,"name":"베이글","quantity":1,"price":8990,"zone":"베이커리","status":"SOLD_OUT","imageUrl":null,"receiptPrice":null}],
             "itemsAmount":20970,"refundAmount":8990,"paidAmount":null,"paidAt":null,"completedAt":null,
             "createdAt":"2026-12-14T13:00:00","receiptMatchCount":1,"receiptTotal":11980}
            """.trimIndent(),
        )
        assertEquals(1, r.receiptMatchCount)
        assertEquals(11980, r.receiptTotal)
        assertEquals(listOf(11980, null), r.items.map { it.receiptPrice })
    }

    // 서버 OrderDeliveryDto (2026-12-23): 배송 중일 때만 온다. 소분 주문에서 먼저 받는 다른 고객은 오지 않고 남은 배송지 수만 온다.
    @Test fun `customer order detail reads delivery progress while delivering`() {
        val r = json.decodeFromString(
            OrderDetailDto.serializer(),
            """
            {"id":7,"storeName":"코스트코 대구점","status":"DELIVERING","receiveType":"DELIVERY",
             "shopperName":"박도형","shopperPhone":"01011112222","items":[],
             "itemsAmount":0,"serviceFee":0,"deliveryFee":0,"refundAmount":0,"totalAmount":0,
             "address":"대구 동구","lockerName":null,"createdAt":"2026-12-23T13:00:00","requestNote":null,"approvedAmount":0,
             "history":[],"deliveryDate":"2026-12-26","deliveryTime":null,"splitRoom":null,
             "delivery":{"progressPercent":40,"estimated":false,"shopperProfileImageUrl":"/uploads/profile/3-a.jpg",
                         "myProfileImageUrl":null,"remainingStopsBeforeMe":2}}
            """.trimIndent(),
        )
        val d = r.delivery!!
        assertEquals(40, d.progressPercent)
        assertFalse(d.estimated)
        assertEquals("/uploads/profile/3-a.jpg", d.shopperProfileImageUrl)
        assertNull(d.myProfileImageUrl)
        assertEquals(2, d.remainingStopsBeforeMe)
    }

    @Test fun `customer order detail delivery progress has no other stops for a regular order`() {
        val d = json.decodeFromString(OrderDeliveryDto.serializer(), """{"progressPercent":0,"estimated":true,"remainingStopsBeforeMe":0}""")
        assertEquals(0, d.remainingStopsBeforeMe)
        assertTrue(d.estimated)
        assertNull(d.shopperProfileImageUrl)
    }

    @Test fun `customer order detail has no delivery progress when server sends null or omits it`() {
        val order = """"id":7,"storeName":"코스트코 대구점","status":"PAID","items":[],"itemsAmount":0,"serviceFee":0,"deliveryFee":0,"totalAmount":0,"createdAt":"2026-12-23T13:00:00""""
        assertNull(json.decodeFromString(OrderDetailDto.serializer(), """{$order,"delivery":null}""").delivery)
        // 배달 현황을 주기 전의 서버
        assertNull(json.decodeFromString(OrderDetailDto.serializer(), "{$order}").delivery)
    }

    // 서버 ShopperLocationRequestDto·ShopperLocationResponseDto (2026-12-23)
    @Test fun `shopper location request sends coordinates or an empty object`() {
        assertEquals(
            """{"latitude":35.90637,"longitude":128.618092}""",
            json.encodeToString(ShopperLocationRequest.serializer(), ShopperLocationRequest(35.90637, 128.618092)),
        )
        // 위치를 못 얻었을 때: 서버는 좌표가 없으면 계속 보낼지만 답한다.
        assertEquals("{}", json.encodeToString(ShopperLocationRequest.serializer(), ShopperLocationRequest()))
        assertFalse(json.decodeFromString(ShopperLocationResponse.serializer(), """{"delivering":false}""").delivering)
    }
}
