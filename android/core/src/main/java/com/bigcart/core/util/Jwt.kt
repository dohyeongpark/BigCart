package com.bigcart.core.util

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Base64

/**
 * JWT 의 sub(서버 JwtProvider 가 넣는 회원 id). 읽을 수 없는 토큰이면 null.
 * 서명은 확인하지 않는다. 기기 안 데이터를 회원별로 나누는 열쇠로만 쓰고, 누구인지는 서버가 판단한다.
 */
fun memberIdOf(jwt: String): Long? = runCatching {
    val payload = Base64.getUrlDecoder().decode(jwt.split('.')[1]).decodeToString()
    Json.parseToJsonElement(payload).jsonObject.getValue("sub").jsonPrimitive.content.toLong()
}.getOrNull()
