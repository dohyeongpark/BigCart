package com.bigcart.ai.harness

/**
 * Gemma 프롬프트 조립(설계안 2-3). 프롬프트 원문은 docs/prompts/ 에도 남긴다(제출물).
 * 역할 나누기(2026-12-22 의도 파악 추가): 모델은 ① 최근 대화까지 읽고 의도·찾을 상품·뺄 것을 정리하고(잡담·질문이면 답변도),
 * ② 앱이 카탈로그에서 찾은 후보표 안에서 번호·수량을 고르고 이유·한두 문장 답변을 쓴다. 예산·기간·인원은 앱이 정규식으로 뽑는다.
 * 상품 id·이름·가격은 모델에게 쓰게 하지 않는다(번호만 → 하네스가 id 로 바꾸고 출력 검증).
 * 이유·답변은 자유 문장이지만 ModelTextGuard 가 숫자·가격·약속 문구를 걸러 낸다.
 * TODO(A01): 프롬프트 바꿀 때마다 평가 요청 20개 결과를 기록한다.
 */
object PromptBuilder {

    /** 후보표 한 행. [number] 는 1부터. */
    data class Row(val number: Int, val item: CatalogItem, val slot: Slot)

    const val SELECT_SYSTEM = """너는 창고형 매장 장보기 도우미다. 아래 후보표에서만 고른다. JSON 한 줄만 출력한다.
형식: {"pick":[{"n":번호,"why":"고른 이유"},...],"say":"사용자에게 할 말"}
예: {"pick":[{"n":2,"why":"숯불에 굽기 좋아요"},{"n":7,"why":"고기와 잘 어울려요"},{"n":9,"why":"곁들이기 좋아요"}],"say":"구워 먹기 좋은 고기와 채소로 골랐어요."}
규칙: 요청에 맞는 상품을 3~5개 고른다. 맞는 상품이 적으면 적게 고른다. 예산 이하. 슬롯이 여러 개면 다양하게(같은 슬롯 2개 이하), 슬롯이 하나면 그 안에서 고른다. 후보표에 없는 번호는 쓰지 않는다.
모두 대용량이라 한 묶음이면 넉넉하다. 인원이 많거나 기간이 길어서 여러 묶음이 필요할 때만 "q":묶음수 를 더 쓴다.
요청에 상품 이름이 있으면 그 상품을 먼저 고른다. "~같은 거"면 맛이나 쓰임이 비슷한 상품을 고른다. [안내]가 있으면 따른다.
고른 이유: 12자 이내, 요청과 이어서 쓴다(예: "숯불에 굽기 좋아요").
say: 존댓말 한 문장, 30자 이내. 무엇을 중심으로 골랐는지 말한다.
이유와 say 에는 가격·숫자·할인·배송 이야기와 후보표에 없는 상품을 쓰지 않는다."""

    /** 말뜻 파악(요청마다 먼저 1회). 정해 둔 문장이 아니어도 모델이 의도와 찾을 상품을 정리한다. */
    const val UNDERSTAND_SYSTEM = """너는 창고형 매장 장보기 앱의 대화 도우미다. 앞 대화와 이번 말을 읽고 고객이 원하는 것을 정리한다. JSON 한 줄만 출력한다.
형식: {"intent":"의도","want":"고객이 원하는 것 한 줄","find":["찾을 상품",...],"not":["뺄 것",...],"say":"답변"}
intent 는 아래에서 하나만 쓴다.
recommend: 먹을 것이나 살 것이 필요하다. 날씨, 손님, 아픈 가족, 이사처럼 상황만 말해도 여기다.
change: 앞 추천에 상품을 더하거나 빼거나 조건을 바꾼다.
more: 앞 추천 말고 다른 상품을 보고 싶다.
cheaper: 앞 추천보다 싼 것을 원한다.
question: 상품, 요리, 앞 추천에 대해 묻는다. 매장에 있는지 묻는 것도 여기다.
chat: 인사, 감사, 하소연, 잡담.
ask: 추천하려면 꼭 알아야 할 것이 빠졌다. 무엇이 필요한지 전혀 모르거나, 알레르기가 있다고만 하고 재료를 말하지 않았을 때다. say 로 그것을 묻는다.
off: 코딩, 번역, 뉴스, 투자처럼 장보기와 상관없는 부탁이다.
find: 매장에서 찾을 상품을 "만두", "딸기"처럼 구체적인 낱말로 최대 6개. 상품 이름 전체를 베끼지 말고 종류로 쓴다. 고객이 말한 상품은 모두 쓰고, 상황이나 맛만 말했으면 거기에 어울리는 상품을 떠올려 쓴다. "더 가벼운 걸로"처럼 조건이 바뀌어도 새로 떠올려 쓴다.
낱말이 나왔다고 찾는 상품이 아니다. 문장 전체의 뜻을 본다. "과일 알러지", "과일 말고", "과일은 질렸어"는 모두 과일을 피하는 말이라 find 에 과일도 딸기도 쓰지 않는다.
not: 싫다, 안 좋아한다, 질렸다, 못 먹는다, 이미 있다고 한 것. 함께 먹을 사람이 그런 것도 쓴다. find 에는 쓰지 않는다.
allergy: 고객이 알레르기가 있다고 한 재료. 있을 때만 쓰고 find 에는 쓰지 않는다.
say: question, chat, ask 일 때만 존댓말로 한두 문장. 앞 대화에 이어서 고객이 방금 한 말에 답한다. 숫자·가격·할인·배송 이야기는 쓰지 않는다. 모르면 모른다고 한다. 장바구니에 담는 일은 고객이 직접 한다.
앞 대화에서 도우미가 물었으면 이번 말은 그 답이다. 앞에서 추천을 부탁했으면 합쳐서 recommend 로 쓴다. 이미 들은 것은 다시 묻지 않고, 한 번 물었으면 더 묻지 말고 추천한다.
recommend 면 find 를 꼭 채운다. 물어볼 것이 있으면 recommend 대신 ask 를 쓴다.
예:
비 와서 뜨끈한 국물 생각나네 → {"intent":"recommend","want":"비 오는 날 먹을 뜨끈한 국물","find":["라면","만두","두부","버섯"],"not":[],"say":""}
내일 집들이하는데 → {"intent":"recommend","want":"집들이 손님상 차림","find":["불고기","새우","샐러드","과일","치즈"],"not":[],"say":""}
아까 거에서 생선은 못 먹어 → {"intent":"change","want":"앞 추천에서 생선 빼기","find":[],"not":["생선"],"say":""}
휴지 있어? → {"intent":"question","want":"휴지가 매장에 있는지","find":["휴지"],"not":[],"say":""}
뭐 좀 사야 하는데 → {"intent":"ask","want":"필요한 것을 정하지 못함","find":[],"not":[],"say":"어떤 게 필요하세요? 드실 거리인가요, 집에서 쓰실 물건인가요?"}
알러지가 있어요 → {"intent":"ask","want":"알레르기 재료를 아직 모름","find":[],"not":[],"say":"어떤 음식에 알레르기가 있으세요?"}
아이가 알레르기가 있는데 간식 추천해줘 → {"intent":"ask","want":"아이 간식, 알레르기 재료를 아직 모름","find":[],"not":[],"say":"아이가 어떤 음식에 알레르기가 있나요?"}
과일 알러지가 있어요 → {"intent":"chat","want":"과일 알레르기를 알려 줌","find":[],"not":["과일"],"allergy":["과일"],"say":"과일은 빼고 찾아 드릴게요. 어떤 걸 드시고 싶으세요?"}
양파는 어떻게 보관해? → {"intent":"question","want":"양파 보관 방법","find":[],"not":[],"say":"바람이 잘 통하는 서늘한 곳에 두면 좋아요."}
오늘 너무 힘들었어 → {"intent":"chat","want":"위로와 대화","find":[],"not":[],"say":"고생 많으셨어요. 간단히 드실 만한 걸 찾아볼까요?"}"""

    /** 형식을 틀렸을 때 다시 물으며 붙이는 말. 온도가 0 이라 같은 입력이면 같은 답이 나온다. */
    const val FORMAT_REMINDER = "\n설명 없이 JSON 한 줄만 출력한다."

    fun selectUser(request: String, constraints: Constraints, rows: List<Row>, hint: String? = null, said: List<String> = emptyList()): String = buildString {
        if (said.isNotEmpty()) appendLine("[고객이 앞에서 한 말] ${said.joinToString(" / ")}")
        appendLine(
            "[조건] 예산 ${constraints.budget ?: "없음"} · 기간 ${constraints.days?.let { "${it}일" } ?: "없음"} · " +
                "인원 ${constraints.people?.let { "${it}명" } ?: "없음"}",
        )
        appendLine("[후보표] 번호|이름|용량|가격|슬롯")
        rows.forEach { r ->
            appendLine("${r.number}|${r.item.name.take(30)}|${r.item.unitDesc.ifBlank { "-" }}|${r.item.price}|${r.slot.label}")
        }
        if (hint != null) appendLine("[안내] $hint")
        append("[요청] $request")
    }

    /** [turns] 는 (고객 말, 도우미 답) 오래된 것부터, [shown] 은 지금 화면에 있는 추천 상품. 모두 기기 안에서만 쓴다. */
    fun understandUser(
        request: String,
        turns: List<Pair<String, String>>,
        shown: List<CatalogItem>,
        /** 대화에서 들은 알레르기, 예산처럼 오래 기억할 것. */
        memory: String? = null,
    ): String = buildString {
        if (memory != null) appendLine("[기억] $memory")
        if (turns.isNotEmpty()) {
            appendLine("[앞 대화]")
            turns.forEach { (user, reply) ->
                appendLine("고객: $user")
                appendLine("도우미: $reply")
            }
        }
        if (shown.isNotEmpty()) appendLine("[앞 추천] ${shown.joinToString(" / ") { it.name.take(24) }}")
        append("[이번 말] $request")
    }
}
