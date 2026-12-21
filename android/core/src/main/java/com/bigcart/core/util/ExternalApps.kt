package com.bigcart.core.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/*
 * F18 길 찾기·전화 공통 Intent. 고객·쇼퍼 화면이 같이 쓴다.
 * 통화 권한은 필요 없다(다이얼 화면만 열고 사용자가 직접 누른다).
 */

/** 전화 앱의 다이얼 화면을 연다. 번호가 없으면 [missingMessage] 를 보여 준다. */
fun openDialer(context: Context, phone: String?, missingMessage: String = "연락처가 없어요.") {
    if (phone.isNullOrBlank()) {
        Toast.makeText(context, missingMessage, Toast.LENGTH_SHORT).show()
        return
    }
    try {
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${phone.filter { it.isDigit() || it == '+' }}")))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "전화 앱을 열 수 없어요.", Toast.LENGTH_SHORT).show()
    }
}

/** 지도 앱으로 장소를 연다. 지도 앱이 없으면 웹 지도로. */
fun openMapSearch(context: Context, label: String, address: String? = null) {
    val query = listOfNotNull(label.takeIf { it.isNotBlank() }, address?.takeIf { it.isNotBlank() }).joinToString(" ")
    if (query.isBlank()) {
        Toast.makeText(context, "주소 정보가 없어요.", Toast.LENGTH_SHORT).show()
        return
    }
    val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(query)}"))
    try {
        context.startActivity(geo)
    } catch (_: ActivityNotFoundException) {
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(query)}"))
        runCatching { context.startActivity(web) }
            .onFailure { Toast.makeText(context, "지도 앱을 열 수 없어요.", Toast.LENGTH_SHORT).show() }
    }
}
