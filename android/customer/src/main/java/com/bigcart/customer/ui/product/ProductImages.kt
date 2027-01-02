package com.bigcart.customer.ui.product

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bigcart.core.designsystem.BcColor
import com.bigcart.core.designsystem.BcSpace
import com.bigcart.core.designsystem.ProductArt
import com.bigcart.core.designsystem.ProductThumb
import com.bigcart.core.network.dto.ProductDetailDto

/**
 * 상세 화면에 띄울 사진 주소들. 서버가 준 순서를 지키고, 빈 값·중복은 뺀다.
 * 지금 서버는 사진을 1장(`imageUrl`)만 주므로 보통 0~1개다.
 */
fun productImages(p: ProductDetailDto): List<String> =
    (p.imageUrls + listOfNotNull(p.imageUrl)).map { it.trim() }.filter { it.isNotEmpty() }.distinct()

/**
 * 상품 사진 영역. 사진이 2장 이상일 때만 옆으로 넘기기와 페이지 점을 보여 준다.
 * 1장 이하면 넘길 수 있는 것처럼 보이지 않게 점을 숨긴다.
 */
@Composable
fun ProductImagePager(art: ProductArt, images: List<String>, modifier: Modifier = Modifier) {
    Box(modifier) {
        if (images.size <= 1) {
            ProductThumb(art, Modifier.align(Alignment.Center).size(160.dp), iconSize = 56, imageUrl = images.firstOrNull())
        } else {
            val pager = rememberPagerState { images.size }
            HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ProductThumb(art, Modifier.size(160.dp), iconSize = 56, imageUrl = images[page])
                }
            }
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = BcSpace.md.dp)
                    .semantics { contentDescription = "사진 ${pager.currentPage + 1} / ${images.size}" },
                horizontalArrangement = Arrangement.spacedBy(BcSpace.xs.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(images.size) { i ->
                    if (i == pager.currentPage) {
                        Box(Modifier.width(16.dp).height(4.dp).clip(CircleShape).background(BcColor.Text))
                    } else {
                        Box(Modifier.size(4.dp).clip(CircleShape).background(BcColor.Disabled))
                    }
                }
            }
        }
    }
}
