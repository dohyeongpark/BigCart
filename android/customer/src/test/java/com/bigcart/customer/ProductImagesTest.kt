package com.bigcart.customer

import com.bigcart.core.network.dto.ProductDetailDto
import com.bigcart.customer.ui.product.productImages
import org.junit.Assert.assertEquals
import org.junit.Test

/** 상품 상세 사진 수 = 넘김 점 개수. 1장 이하면 점을 숨긴다. */
class ProductImagesTest {
    private fun dto(imageUrl: String?, imageUrls: List<String> = emptyList()) =
        ProductDetailDto(id = 1, name = "우유", category = "유제품", price = 5_990, imageUrl = imageUrl, imageUrls = imageUrls)

    @Test fun `no photo gives empty list`() = assertEquals(emptyList<String>(), productImages(dto(null)))
    @Test fun `blank photo is ignored`() = assertEquals(emptyList<String>(), productImages(dto("  ")))
    @Test fun `single server photo gives one page`() = assertEquals(listOf("a"), productImages(dto("a")))
    @Test fun `list keeps server order and drops duplicate main photo`() =
        assertEquals(listOf("a", "b", "c"), productImages(dto("a", listOf("a", "b", "", "c"))))
    @Test fun `main photo not in list is appended`() =
        assertEquals(listOf("b", "c", "a"), productImages(dto("a", listOf("b", "c"))))
}
