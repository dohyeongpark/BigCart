package com.bigcart.ai.harness

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/** 서버 GET /api/catalog 응답(v7, 2026-12-21 받음, 391개)을 그대로 읽는다. 사전·검색 품질은 이 데이터로 확인한다. */
object ServerCatalog {
    val items: List<CatalogItem> by lazy {
        val text = javaClass.classLoader!!.getResourceAsStream("server_catalog_v7.json")!!.bufferedReader(Charsets.UTF_8).readText()
        Json.parseToJsonElement(text).jsonObject["items"]!!.jsonArray.map { e ->
            val o = e.jsonObject
            CatalogItem(
                id = o["id"]!!.jsonPrimitive.long,
                name = o["name"]!!.jsonPrimitive.content,
                category = o["category"]!!.jsonPrimitive.content,
                price = o["price"]!!.jsonPrimitive.int,
                popularity = o["popularity"]!!.jsonPrimitive.int,
                keywords = o["keywords"]!!.jsonArray.map { it.jsonPrimitive.content },
                unitDesc = o["unitDesc"]?.jsonPrimitive?.content.orEmpty(),
            )
        }
    }
    val byId by lazy { items.associateBy { it.id } }
}
