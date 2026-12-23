package com.bigcart.customer

import com.bigcart.core.model.ItemStatus
import com.bigcart.core.network.ApiErrorCode
import com.bigcart.core.network.ApiException
import com.bigcart.core.network.dto.Role
import com.bigcart.core.network.dto.MemberDto
import com.bigcart.core.network.dto.NotificationDto
import com.bigcart.core.network.dto.OrderItemDto
import com.bigcart.customer.data.repository.AuthRepository
import com.bigcart.customer.data.fake.FakeProductRepository
import com.bigcart.customer.data.repository.MemberRepository
import com.bigcart.customer.ui.mypage.MyPageViewModel
import com.bigcart.customer.ui.mypage.orderTitle
import com.bigcart.customer.ui.mypage.profileImageError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 마이 화면: 스탬프는 서버가 준 회원 값 그대로, 못 읽었을 때 0개로 꾸미지 않는다. */
@OptIn(ExperimentalCoroutinesApi::class)
class MyPageViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `회원마다 자기 스탬프 수를 보여 준다`() = runTest(dispatcher) {
        for (count in listOf(0, 1, 12)) {
            val vm = vm(Members(Result.success(member(count))))
            vm.loadMember()
            advanceUntilIdle()
            assertEquals(count, vm.state.value.member?.stampCount)
        }
    }

    @Test fun `처음부터 못 읽으면 실패로 표시하고 스탬프 값은 없다`() = runTest(dispatcher) {
        val vm = vm(Members(Result.failure(IllegalStateException("network"))))
        vm.loadMember()
        advanceUntilIdle()
        assertNull(vm.state.value.member)
        assertTrue(vm.state.value.memberFailed)
    }

    @Test fun `다시 읽다가 실패하면 전에 읽은 스탬프를 유지한다`() = runTest(dispatcher) {
        val members = Members(Result.success(member(3)))
        val vm = vm(members)
        vm.loadMember()
        advanceUntilIdle()
        members.me = Result.failure(IllegalStateException("network"))
        vm.loadMember()
        advanceUntilIdle()
        assertEquals(3, vm.state.value.member?.stampCount)
        assertFalse(vm.state.value.memberFailed)
    }

    @Test fun `프로필 사진을 올리면 서버가 준 사진으로 바뀐다`() = runTest(dispatcher) {
        val members = Members(Result.success(member(3)))
        members.uploaded = Result.success(member(3).copy(profileImageUrl = "/uploads/profile/1-new.jpg"))
        val vm = vm(members)
        vm.loadMember()
        advanceUntilIdle()
        vm.changeProfileImage(byteArrayOf(1))
        assertTrue(vm.state.value.photoUploading)
        vm.changeProfileImage(byteArrayOf(2)) // 올리는 중에 또 누르면 무시한다
        advanceUntilIdle()
        assertEquals(1, members.uploadCount)
        assertFalse(vm.state.value.photoUploading)
        assertEquals("/uploads/profile/1-new.jpg", vm.state.value.member?.profileImageUrl)
    }

    @Test fun `프로필 사진을 못 올리면 전 사진을 그대로 둔다`() = runTest(dispatcher) {
        val members = Members(Result.success(member(3).copy(profileImageUrl = "/uploads/profile/1-old.jpg")))
        members.uploaded = Result.failure(ApiException(ApiErrorCode.INVALID_INPUT))
        val vm = vm(members)
        vm.loadMember()
        advanceUntilIdle()
        vm.changeProfileImage(byteArrayOf(1))
        advanceUntilIdle()
        assertFalse(vm.state.value.photoUploading)
        assertEquals("/uploads/profile/1-old.jpg", vm.state.value.member?.profileImageUrl)
        assertEquals("이 사진은 올릴 수 없어요. 다른 사진을 골라 주세요.", profileImageError(ApiException(ApiErrorCode.INVALID_INPUT)))
        assertEquals(ApiErrorCode.NETWORK.message, profileImageError(ApiException(ApiErrorCode.NETWORK)))
    }

    @Test fun `주문 품목을 한 줄로 줄인다`() {
        assertNull(orderTitle(emptyList()))
        assertEquals("특란", orderTitle(listOf(item("특란"))))
        assertEquals("특란 외 2종", orderTitle(listOf(item("특란"), item("우유"), item("베이글"))))
    }

    private fun member(stamps: Int) = MemberDto(1, "a@b.c", "김민지", "010", Role.CUSTOMER, stamps, grade = "WELCOME")
    private fun item(name: String) = OrderItemDto(1, name, 1, 1_000, ItemStatus.PICKED)
    /** 이 테스트는 로그인·로그아웃을 부르지 않는다. 부르면 실패한다. */
    private val noAuth = java.lang.reflect.Proxy.newProxyInstance(
        AuthRepository::class.java.classLoader, arrayOf(AuthRepository::class.java),
    ) { _, method, _ -> error("부르면 안 됨: ${method.name}") } as AuthRepository

    private fun vm(members: MemberRepository) = MyPageViewModel(members, noAuth, FakeProductRepository(), offlineCart())

    private class Members(var me: Result<MemberDto>) : MemberRepository {
        var uploaded: Result<MemberDto> = Result.failure(IllegalStateException("no upload"))
        var uploadCount = 0
        override suspend fun getMe() = me
        override suspend fun updateProfileImage(jpeg: ByteArray): Result<MemberDto> {
            uploadCount++
            kotlinx.coroutines.yield()
            return uploaded
        }
        override suspend fun updateNickname(nickname: String): Result<Unit> = Result.success(Unit)
        override suspend fun getNotifications(): Result<List<NotificationDto>> = Result.success(emptyList())
        override suspend fun markAllNotificationsRead(): Result<Unit> = Result.success(Unit)
        override suspend fun deleteNotification(notificationId: Long): Result<Unit> = Result.success(Unit)
        override suspend fun registerFcmToken(token: String): Result<Unit> = Result.success(Unit)
    }
}
