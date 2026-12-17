package com.bigcart.shopper.receipt

/**
 * 기기 안 글자 읽기(A03 영수증, 회원권 뒷면 공용). 실제 구현은 device 패키지의 MlKitReceiptReader(ML Kit 한국어, 모델이 앱에 들어 있어 오프라인 동작).
 * 엔진은 교체할 수 있게 이 인터페이스 뒤에 둔다(S23 온디바이스 모델 비교 후 di/ReceiptReaderModule 바인딩만 바꾼다).
 * 원본 사진은 기기 밖으로 보내지 않는다. 영수증은 서버로 [crop] 결과만 올린다.
 */
interface ReceiptReader {
    /** JPEG 한 장의 글자 조각. 좌표는 [image] 를 회전 보정해 디코드한 픽셀 기준. */
    suspend fun read(image: ByteArray): List<OcrFragment>

    /** 사진들에서 [bands] 구간만 잘라 위→아래로 이어 붙인 JPEG. 잘라낼 구간이 없으면 null. */
    suspend fun crop(images: List<ByteArray>, bands: List<CropBand>): ByteArray?

    /** 사진 긴 변(px). 글자 크기 판단([PhotoQuality])에 쓴다. 모르면 null. */
    fun longSide(image: ByteArray): Int? = null
}
