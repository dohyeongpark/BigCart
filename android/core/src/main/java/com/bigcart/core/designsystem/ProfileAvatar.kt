package com.bigcart.core.designsystem

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.bigcart.core.util.readProfileJpeg
import com.bigcart.core.util.resolveImageUrl
import kotlinx.coroutines.launch

/**
 * 동그란 프로필 사진. [imagePath] 는 서버 profileImageUrl 그대로 넣는다(없거나 못 불러오면 사람 아이콘).
 * [onClick] 이 있으면 눌러서 사진을 바꿀 수 있고 오른쪽 아래에 카메라 표시가 붙는다. [uploading] 동안에는 누를 수 없다.
 */
@Composable
fun ProfileAvatar(
    imagePath: String?,
    modifier: Modifier = Modifier,
    size: Int = 48,
    background: Color = BcColor.Background,
    iconTint: Color = BcColor.Primary,
    uploading: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    // 미리보기·스냅샷에서는 네트워크를 쓰지 않고 아이콘만 그린다.
    val url = resolveImageUrl(imagePath)?.takeIf { !LocalInspectionMode.current }
    var loaded by remember(url) { mutableStateOf(false) }
    Box(modifier.size(size.dp)) {
        Box(
            Modifier.matchParentSize().clip(CircleShape).background(background)
                .then(
                    if (onClick != null) {
                        Modifier.clickable(enabled = !uploading, onClickLabel = "프로필 사진 바꾸기", role = Role.Button, onClick = onClick)
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (!loaded) Icon(BcIcons.person, null, tint = iconTint)
            if (url != null) {
                AsyncImage(
                    model = url,
                    contentDescription = "프로필 사진",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                    onSuccess = { loaded = true },
                    onError = { loaded = false },
                )
            }
            if (uploading) {
                Box(Modifier.matchParentSize().background(BcColor.Background.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = BcColor.Primary, strokeWidth = 2.dp)
                }
            }
        }
        if (onClick != null) {
            Box(
                Modifier.align(Alignment.BottomEnd).size(20.dp).clip(CircleShape).background(BcColor.Primary)
                    .border(1.dp, BcColor.Background, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(BcIcons.camera, null, tint = BcColor.OnPrimary, modifier = Modifier.size(12.dp))
            }
        }
    }
}

/**
 * 시스템 사진 고르기(권한 불필요)를 여는 함수를 돌려준다. 고른 사진은 올리기 좋게 줄인 JPEG 로 [onPicked] 에 준다.
 * 사진을 읽지 못하면 [onUnreadable]. 고르지 않고 닫으면 아무 일도 없다. 사진을 고를 수 없는 곳이면 null.
 */
@Composable
fun rememberProfileImagePicker(onPicked: (ByteArray) -> Unit, onUnreadable: () -> Unit = {}): (() -> Unit)? {
    // 미리보기·스냅샷처럼 Activity 가 없는 곳에서는 사진을 고를 수 없으니 null 을 준다.
    if (LocalActivityResultRegistryOwner.current == null) return null
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picked by rememberUpdatedState(onPicked)
    val unreadable by rememberUpdatedState(onUnreadable)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { readProfileJpeg(context, uri)?.let { picked(it) } ?: unreadable() }
    }
    return { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}
