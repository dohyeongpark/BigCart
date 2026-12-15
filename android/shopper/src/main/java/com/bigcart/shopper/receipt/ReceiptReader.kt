package com.bigcart.shopper.receipt

/**
 * 기기 안 영수증 읽기(A03). 실제 구현은 device 패키지의 MlKitReceiptReader(ML Kit 한국어, 모델이 앱에 들어 있어 오프라인 동작).
 * 원본 사진은 기기 밖으로 보내지 않는다. 서버로는 [crop] 결과만 올린다.
 */
interface ReceiptReader {
    /** JPEG 한 장의 글자 조각. 좌표는 [image] 를 회전 보정해 디코드한 픽셀 기준. */
    suspend fun read(image: ByteArray): List<OcrFragment>

    /** 사진들에서 [bands] 구간만 잘라 위→아래로 이어 붙인 JPEG. 잘라낼 구간이 없으면 null. */
    suspend fun crop(images: List<ByteArray>, bands: List<CropBand>): ByteArray?
}
