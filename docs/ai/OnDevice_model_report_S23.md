# AI 장보기 온디바이스 모델 추천 (Galaxy S23 기준, 2026-12-14)

AI 장보기를 서버(GMS) 없이 기기 안에서만 돌리기 위해, Galaxy S23 256GB 에서 쓸 수 있는 온디바이스 LLM 을 웹으로 조사해 비교했다. 기준(baseline)은 예전 "온디바이스 AI 관통(O2O 스마트 스토어)" 프로젝트에서 쓴 **Gemma 4 E2B (`gemma-4-E2B-it.litertlm`, LiteRT-LM)** 이다.

- 이 문서는 웹 조사 결과다. **S23 실기기에서 직접 잰 값은 아직 없다.** 마지막 절의 측정 계획으로 확인해야 한다.
- 수치 표시: **✅ 확인** = 출처에 적힌 실측값(측정 기기 명시), **≈ 추정** = 다른 기기 실측값을 S23 으로 환산한 값(환산 방법은 2절).
- 같은 폴더의 [AI_model_analysis.md](AI_model_analysis.md)(GMS 모델 20개 비교)와 같은 하네스·요청 6개(S1~S3, C1~C3)로 나중에 비교할 수 있게 정리했다.

## 1. 기준 기기와 기준 모델

### Galaxy S23 256GB

| 항목 | 값 | 출처 |
|---|---|---|
| 칩셋 | Snapdragon 8 Gen 2 for Galaxy (SM8550-AC, 4nm) | ✅ [GSMArena](https://m.gsmarena.com/_galaxy_s23-12082.php) |
| CPU | 1×3.36GHz Cortex-X3 + 2×2.8GHz A715 + 2×2.8GHz A710 + 3×2.0GHz A510 | ✅ GSMArena |
| GPU | Adreno 740 | ✅ GSMArena |
| RAM | 8GB (256GB 모델은 UFS 4.0) | ✅ GSMArena |
| NPU | Hexagon. 단, LiteRT-LM 공개 NPU 모델은 최신 칩(SM8750 등) 전용이라 S23 에선 사용 불가로 본다 | ≈ 추정 |
| Gemini Nano (AICore / ML Kit GenAI) | **지원 기기 목록에 S23 없음** (Samsung 은 S25 이상만) | ✅ [ML Kit GenAI](https://developers.google.com/ml-kit/genai) |

**메모리 예산.** RAM 8GB 중 Android·One UI·다른 앱이 3~4GB 를 쓰므로, 앱이 모델에 안정적으로 쓸 수 있는 건 대략 **2.5~3.5GB** 로 본다(≈ 추정). 그래서 이 문서는 "모델 파일 3GB 이하 + 실행 중 최대 메모리 3GB 이하"를 S23 안전선으로 잡는다.

### 기준 모델: Gemma 4 E2B (관통 PDF)

관통 PDF 는 Hugging Face `litert-community/gemma-4-E2B-it-litert-lm` 을 내려받아 앱 `files/` 에 올리고 **LiteRT-LM Inference API** 로 돌리게 되어 있다. PDF 의 제약사항도 그대로 참고한다: 소형 모델이라 한국어 처리와 답변 품질이 대형 모델보다 떨어지고, 무료 Colab 으로는 직접 양자화가 어려워 **커뮤니티가 변환해 둔 `.litertlm` 만 현실적으로 쓸 수 있다.** 이 문서도 같은 이유로 "변환된 파일이 이미 있는 모델"을 우선했다.

## 2. S23 속도 추정 방법

S23(Snapdragon 8 Gen 2)으로 공식 벤치마크를 낸 모델 카드는 없다. 대부분 S24 Ultra(8 Gen 3), S25 Ultra(8 Elite), S26 계열 실측이다. 그래서 다음 비율로 환산했다(≈ 추정).

| 원래 측정 기기 | Decode(생성) 배율 | Prefill(입력 처리) 배율 | 근거 |
|---|---|---|---|
| S26 / S26 Ultra | ×0.4~0.6 | ×0.3~0.45 | 생성은 메모리 대역폭, 입력 처리는 GPU 연산량에 비례. 3세대 차이 |
| S25 Ultra / S25 Edge | ×0.5~0.7 | ×0.35~0.5 | 2세대 차이 |
| S24 Ultra | ×0.6~0.8 | ×0.5~0.65 | 1세대 차이 |

**실측 기준점 하나.** Loci 앱 사용자 데이터로 Gemma 4 E2B 가 **Galaxy S23 Ultra(8 Gen 2)에서 중앙값 13 tok/s(중간 50% 9~18), 첫 글자까지 1.5초** 가 나왔다(✅ [askloci.ai](https://askloci.ai/speed/galaxy-s23-ultra-snapdragon-8-gen-2/gemma-4-e2b/), 22대). 다만 엔진·CPU/GPU·양자화가 안 적혀 있고 "4글자=1토큰"으로 셌기 때문에, LiteRT-LM GPU 백엔드 값의 **하한선** 정도로만 본다. 같은 데이터에서 S22 Ultra(8 Gen 1)는 12 tok/s 였다.

또 Pixel 8a(Tensor G3, S23 보다 약한 편) 실측값이 있는 모델은 그것도 함께 적었다. S23 은 Pixel 8a 이상으로 본다.

## 3. 하네스 관점에서 중요한 것

현재 A01 하네스는 `입력 가드 → RAG(상품 검색) → 도구 호출 → 출력 검증 → 규칙 기반 폴백` 구조다. 도구 호출은 네이티브 function calling 이 아니라 모델이 `{"tool":"...","args":{...}}` JSON 텍스트를 쓰면 `ModelOutputParser` 가 읽는 방식이다. 그래서 모델 선택 기준은 다음 순서로 잡았다.

1. **S23 메모리에 들어가는가** (안 들어가면 탈락)
2. **한국어 이해** (요청이 전부 한국어)
3. **JSON 형식을 지키는 능력** (도구 호출 정확도. 모델 카드의 function calling/BFCL/Tau2 점수와 IFEval 참고)
4. **속도**. 요청 하나에 도구 호출이 평균 5~7번(GMS 결과 기준)이고, 현재 `generate(prompt)` 는 매 턴 전체 프롬프트를 다시 넣는다. 그래서 **입력 처리(prefill) 속도가 생성 속도만큼 중요하다.**
5. **라이선스·다운로드** (동의 절차가 있는지, 상업 제한이 있는지)
6. **런타임**. LiteRT-LM 이면 지금 연결 중인 엔진을 그대로 쓴다. llama.cpp 등은 엔진을 새로 붙여야 한다.

## 4. 후보별 정리

### 4.1 Gemma 4 E2B — 기준 모델 (LiteRT-LM)

- 파일: `gemma-4-E2B-it.litertlm` **2,583MB** ✅. 실효 2.3B(임베딩 포함 5.1B), 컨텍스트 128K ✅ [모델 카드](https://ai.google.dev/gemma/docs/core/model_card_4)
- 실측(✅ [HF](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm), S26 Ultra): GPU prefill 3,808 / decode 52.1 tok/s, 첫 토큰 0.3초, CPU 메모리 676MB. CPU 백엔드는 557 / 46.9 tok/s, 1,733MB. 추측 디코딩(speculative decoding)을 켜면 GPU decode 66~92 tok/s.
- **S23 추정(≈): GPU prefill 1,100~1,700 / decode 21~31 tok/s.** 실사용 실측 하한 13 tok/s(Loci).
- 한국어: MMMLU **67.4** ✅. 35개 이상 언어 기본 지원, 140개 이상 언어로 사전학습 ✅
- 도구 호출: Gemma 4 가 네이티브 function calling 지원, LiteRT-LM 은 constrained decoding 으로 함수 호출 정확도를 높이는 기능이 있음 ✅ [LiteRT-LM](https://developers.google.com/edge/litert-lm/overview). Tau2 24.5 ✅
- 라이선스: **Apache 2.0, 동의 절차 없음** ✅
- S23 메모리: 파일 2.6GB 로 안전선 안. GPU 백엔드 기준 무리 없음(≈). 다만 다른 앱이 많이 떠 있으면 로드 실패 가능성이 있어 폴백이 필요하다.

### 4.2 Gemma 4 E4B (LiteRT-LM)

- 파일: **3,654MB** ✅. 실효 4.5B(임베딩 포함 8B)
- 실측(✅ [HF](https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm), S26 Ultra): GPU 1,293 / 22.1 tok/s, 첫 토큰 0.8초. CPU 195 / 17.7 tok/s, **CPU 메모리 3,283MB**
- **S23 추정(≈): GPU 390~580 / 9~13 tok/s**
- 한국어 MMMLU **76.6**, Tau2 **42.2** ✅ — 품질은 후보 중 최고
- 라이선스: Apache 2.0, 동의 없음 ✅
- **S23 판단: 위험.** 파일이 안전선(3GB)을 넘고 CPU 실행 시 3.3GB 를 쓴다. 생성 속도도 10 tok/s 안팎이라 도구 호출 6번이면 요청 하나에 1분이 넘을 수 있다(≈).

### 4.3 Gemma 3 1B IT (LiteRT-LM / MediaPipe `.task`)

- 파일: int4 QAT `gemma3-1b-it-int4.litertlm` **529MB**, int8 1,005MB ✅
- 실측(✅ [HF](https://huggingface.co/litert-community/Gemma3-1B-IT), S24 Ultra, int4): LiteRT-LM GPU 2,531 / 49 tok/s, 1,205MB. CPU 379 / 55 tok/s, 1,009MB
- **S23 추정(≈): GPU 1,250~1,650 / 30~40 tok/s.** 후보 중 가장 빠른 축
- 한국어: 1B 는 Gemma 3 중 다국어가 가장 약한 크기라 한국어 이해가 부족할 가능성이 크다(≈ 추정, 실측 필요)
- 라이선스: Gemma Terms of Use. **HF 로그인 후 약관 동의해야 다운로드 가능** ✅
- 메모: 다른 스레드에서 연결 중인 후보. 관통 PDF 이전 세대 모델이라 Gemma 4 E2B 보다 낫다고 볼 근거는 속도·크기뿐이다.

### 4.4 Qwen2.5-1.5B-Instruct (LiteRT-LM / `.task`)

- 파일: int8 `..._q8_ekv4096.litertlm`/`.task` **1,598MB** ✅ (컨텍스트 1280 또는 4096 버전)
- 실측(✅ [HF](https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct), S25 Ultra, int8): GPU ctx4096 933 / 27.3 tok/s, 첫 토큰 4.8초, 1,869MB. CPU ctx1280 298 / 34.3 tok/s, 1,997MB
- **S23 추정(≈): GPU 330~470 / 14~19 tok/s**, CPU(ctx1280) 17~24 tok/s
- 한국어: Qwen2.5 는 한국어 포함 29개 이상 언어 지원. 1.5B 치고 한국어 JSON 출력은 무난한 편(≈)
- 도구 호출: Qwen 계열은 도구 호출 학습이 되어 있어 JSON 지시를 잘 따르는 편(≈)
- 라이선스: Apache 2.0, 동의 없음 ✅. LiteRT-LM 공식 지원 모델 목록에 있음 ✅
- 메모: 다른 스레드에서 연결 중인 후보. 첫 토큰이 S25 Ultra 에서도 4.8초라 S23 에서는 입력 처리가 병목이 될 수 있다.

### 4.5 Qwen3-0.6B (LiteRT-LM)

- 파일: 추천 int4 `Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm` **328MB**, int8 586MB ✅
- 실측(✅ [HF](https://huggingface.co/litert-community/Qwen3-0.6B), Samsung SM-S937U1 = S25 Edge, int8): GPU 646 / 25.3 tok/s, 첫 토큰 0.44초, 2,940MB. CPU 212 / 13.0 tok/s, 2,697MB
- **S23 추정(≈): GPU 230~320 / 13~18 tok/s.** 크기에 비해 LiteRT GPU 경로가 빠르지 않다(측정 버전 v0.13.1, 최신 버전은 더 빠를 수 있음)
- 한국어: 100개 이상 언어 지원 ✅. 0.6B 라 한국어 맥락 이해(알레르기 제외, 예산)는 약할 것(≈)
- 주의: **thinking 모드가 기본으로 켜져 있다** ✅. `/no_think` 또는 `enable_thinking=False` 로 꺼야 출력 토큰이 폭증하지 않는다
- 라이선스: Apache 2.0, 동의 없음 ✅
- 메모: 다른 스레드에서 연결 중인 후보. 메모리가 가장 작아 "저사양·로드 실패 시 폴백 모델"로 의미가 있다.

### 4.6 Qwen3.5-0.8B (LiteRT-LM, 커뮤니티 변환)

- 파일: int8 **965MB** (이미지 포함 VL 버전 1.30GB) ✅
- 실측(✅ [HF](https://huggingface.co/litert-community/Qwen3.5-0.8B), Galaxy S26): CPU 729 / 44.5 tok/s, 2,043MB. GPU 488 / 31.1 tok/s 지만 **GPU 최대 메모리 4,723MB**. Pixel 8a CPU 8~13.6 tok/s, Pixel 8a GPU 는 엔진 생성 실패
- **S23 추정(≈): CPU 330~440 / 18~27 tok/s.** GPU 는 메모리 때문에 비권장
- 한국어 MMMLU **34.1**(비추론) ✅ — Gemma 4 E2B(67.4)의 절반 수준
- 도구 호출: 변환 파일의 채팅 템플릿에서 tool-calling 부분이 빠져 있다 ✅. 우리 하네스는 JSON 텍스트 방식이라 치명적이진 않다
- 라이선스: Apache 2.0 ✅. 단, LiteRT-LM 공식 지원 목록에는 없다(커뮤니티 변환)

### 4.7 Qwen3.5-2B (LiteRT-LM, 커뮤니티 변환)

- 파일: int8 **1.97GB** ✅
- 실측(✅ [HF](https://huggingface.co/litert-community/Qwen3.5-2B), Galaxy S26): CPU 567 / 22.9 tok/s, **3.16GB**. GPU 308 / 19.2 tok/s, **4.22GB**
- **S23 추정(≈): CPU 250~340 / 9~14 tok/s.** 메모리 3.2GB 로 안전선 경계
- 한국어 MMMLU **56.9**(비추론), IFEval 61.2 ✅. 추론 모드 BFCL-V4 43.6 ✅
- 라이선스: Apache 2.0 ✅
- 판단: 품질은 E2B 아래, 메모리는 E2B 이상. S23 에서 E2B 를 대신할 이유가 없다.

### 4.8 LFM3-1.7B (LiteRT-LM, Liquid AI)

- 파일: mixed int4 **1.44GB**, int8 1.80GB ✅
- 실측(✅ [HF](https://huggingface.co/litert-community/LFM3-1.7B-LiteRT), Galaxy S26 GPU): 1,309 / 32.4 tok/s, 첫 토큰 0.81초, 약 1,000MB. **Pixel 8a GPU 266 / 15.1 tok/s** (S23 하한 참고)
- **S23 추정(≈): GPU 400~590 / 15~20 tok/s**
- 한국어: "16개 언어"라고만 적혀 있고 한국어 포함 여부 미확인 ✅
- 도구 호출: `<tool_call>` XML 텍스트로 출력하고 LiteRT-LM 이 파싱하지 않는다 ✅
- 라이선스: **LFM Open License v1.0 — 연매출 1천만 달러 이상 조직의 상업 이용 불가** ✅
- 판단: 속도·메모리는 좋지만 한국어 미확인과 라이선스 때문에 후순위.

### 4.9 EXAONE 4.0 1.2B (LG AI연구원, llama.cpp GGUF)

- 파일: 공식 GGUF 제공 ✅. Q4 기준 약 0.8GB(≈)
- 속도: S23 실측 없음. llama.cpp CPU 기준 **decode 15~25 tok/s, prefill 50~150 tok/s(≈ 추정, 근거 약함)**. CPU prefill 이 느려 긴 프롬프트에 불리
- 한국어: **영어·한국어·스페인어 전용 모델.** KMMLU-Redux 40.4, KMMLU-Pro 37.5(비추론) ✅
- 도구 호출: 지원, BFCL-v3 **55.7**(비추론) ✅ — 1B급에서 가장 높다
- 라이선스: **EXAONE AI Model License 1.2 - NC(비상업)** ✅. 교육용 프로젝트는 가능, 상용 불가
- 런타임: **LiteRT-LM `.litertlm` 변환본 없음.** llama.cpp(JNI)나 별도 런타임을 붙여야 한다 → 현재 엔진 작업과 따로 가야 함
- 판단: 한국어만 보면 가장 매력적이지만 런타임 교체 비용 + 비상업 라이선스. "한국어 품질이 E2B 로 부족할 때 검토할 카드"로 남긴다.

### 4.10 참고만 하고 제외한 것

| 모델/방식 | 제외 이유 |
|---|---|
| **Gemini Nano (AICore, ML Kit GenAI Prompt API)** | S23 이 지원 기기 목록에 없음 ✅. Samsung 은 S25 이상 |
| FunctionGemma 270M | 함수 호출 특화지만 **대화용 아님·파인튜닝 전제·영어 평가만** ✅. S25 Ultra CPU 126 tok/s, 288MB 로 매우 빠름. 한국어 장보기 요청 해석엔 부적합 |
| Phi-4-mini (3.8B) | LiteRT-LM 지원 목록에 있지만 크기가 E4B 급이라 S23 8GB 에서 위험, 한국어도 약한 편(≈) |
| Gemma 3n E2B/E4B | Gemma 4 E2B/E4B 의 이전 세대. 같은 크기에서 Gemma 4 로 대체 |
| Qwen2.5-0.5B | Qwen3-0.6B 보다 이전 세대, 0.6B 로 대체 |
| Gemma 4 26B-A4B, Qwen4-35B-A3B | 전체 가중치가 수십 GB 라 S23 불가 |
| MLC LLM / ExecuTorch | 같은 모델을 직접 컴파일·변환해야 한다. 관통 PDF 제약(Colab 에서 변환 어려움)과 같은 문제가 있고, LiteRT-LM 대비 이점이 확인되지 않음 |

## 5. 전체 비교표

속도는 LiteRT-LM 기준, S23 값은 모두 ≈ 추정이다. "요청당 예상 시간"은 도구 호출 6턴 × (프롬프트 1,500토큰 prefill + 출력 50토큰 decode) 로 계산한 대략값이다(≈).

| 모델 | 런타임/파일 | 크기(✅) | 양자화 | 실행 메모리(✅, 측정 기기) | 출처 실측 decode(✅) | **S23 decode(≈)** | **S23 prefill(≈)** | 요청당 예상(≈) | 한국어 | 도구 호출 | 라이선스/동의 | S23 적합 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| **Gemma 4 E2B (기준)** | LiteRT-LM `.litertlm` | 2.58GB | 혼합 저비트 | GPU 0.7GB / CPU 1.7GB (S26U) | 52.1 GPU (S26U) | **21~31** (실사용 하한 13) | 1,100~1,700 | **약 15~20초** | 상 (MMMLU 67.4) | 네이티브 FC + 제약 디코딩, Tau2 24.5 | Apache 2.0, 동의 없음 | ◎ |
| Gemma 4 E4B | LiteRT-LM | 3.65GB | 혼합 저비트 | GPU 0.7GB / CPU 3.3GB (S26U) | 22.1 GPU (S26U) | 9~13 | 390~580 | 40~55초 | 최상 (76.6) | 네이티브 FC, Tau2 42.2 | Apache 2.0, 동의 없음 | △ 메모리 위험 |
| Gemma 3 1B | LiteRT-LM / `.task` | 0.53GB | int4 QAT | GPU 1.2GB (S24U) | 49 GPU (S24U) | 30~40 | 1,250~1,650 | 약 15초 | 하 (≈) | 텍스트 JSON | Gemma 약관, **HF 동의 필요** | ○ 속도만 |
| Qwen2.5-1.5B | LiteRT-LM / `.task` | 1.60GB | int8 | GPU 1.9GB (S25U) | 27.3 GPU (S25U) | 14~19 | 330~470 | 40~45초 | 중 (≈) | 텍스트 JSON, 지시 따름 양호(≈) | Apache 2.0, 동의 없음 | ○ |
| Qwen3-0.6B | LiteRT-LM | 0.33GB(int4) / 0.59GB(int8) | int4/int8 | GPU 2.9GB (S25 Edge) | 25.3 GPU (S25 Edge) | 13~18 | 230~320 | 45~55초 | 하~중 (≈) | 텍스트 JSON, thinking 꺼야 함 | Apache 2.0, 동의 없음 | ○ 폴백용 |
| Qwen3.5-0.8B | LiteRT-LM (커뮤니티) | 0.97GB | int8 | CPU 2.0GB / GPU 4.7GB (S26) | 44.5 CPU (S26) | 18~27 (CPU) | 330~440 | 35~40초 | 하 (34.1) | 템플릿에 도구 부분 없음 | Apache 2.0 | △ |
| Qwen3.5-2B | LiteRT-LM (커뮤니티) | 1.97GB | int8 | CPU 3.2GB / GPU 4.2GB (S26) | 22.9 CPU (S26) | 9~14 (CPU) | 250~340 | 55~65초 | 중 (56.9) | BFCL-V4 43.6(추론) | Apache 2.0 | △ 메모리 경계 |
| LFM3-1.7B | LiteRT-LM | 1.44GB | 혼합 int4 | GPU 1.0GB (S26) | 32.4 GPU (S26), 15.1 (Pixel 8a) | 15~20 | 400~590 | 35~40초 | 미확인 | `<tool_call>` 직접 파싱 | **LFM 라이선스(상업 제한)** | △ |
| EXAONE 4.0 1.2B | **llama.cpp GGUF** | ~0.8GB(≈) | Q4(≈) | 미확인 | 미확인 | 15~25 (CPU, 근거 약함) | 50~150 | 1분 이상 | **최상급(한·영 전용)** KMMLU-Redux 40.4 | BFCL-v3 55.7 | **비상업(NC)** | △ 런타임 교체 |
| Gemini Nano | AICore | — | — | — | — | — | — | — | — | — | — | ✕ S23 미지원 |
| FunctionGemma 270M | LiteRT-LM | 0.29GB | int8 | 0.55GB (S25U) | 126 CPU (S25U) | 60~85 | — | — | ✕ 영어 평가만 | 특화(파인튜닝 전제) | Gemma 약관 | ✕ 용도 다름 |

◎ 추천 · ○ 가능 · △ 조건부 · ✕ 제외

## 6. 선정 이유와 최종 추천

### 1순위: Gemma 4 E2B (기준 모델 유지)

- **S23 에서 무리 없이 돌아가는 모델 중 한국어가 가장 강하다.** MMMLU 67.4 로, 같은 메모리대의 Qwen3.5-2B(56.9)·Qwen3.5-0.8B(34.1)보다 확실히 높다.
- **GPU prefill 이 압도적으로 빠르다.** 우리 하네스는 턴마다 상품 목록이 든 긴 프롬프트를 다시 넣기 때문에, 생성 속도보다 입력 처리 속도가 체감 시간을 좌우한다. E2B 는 S26 Ultra 에서 3,808 tok/s 로 Qwen2.5-1.5B(933), Qwen3-0.6B(646)보다 4~6배 빠르다. 그래서 파라미터는 더 커도 **요청당 예상 시간은 오히려 가장 짧은 축(약 15~20초)** 이다.
- **네이티브 function calling 과 LiteRT-LM 제약 디코딩**을 쓸 수 있어, 지금의 JSON 형식 오류(GMS 비교에서 약한 모델의 주된 실패 원인)를 줄일 수단이 있다.
- **Apache 2.0, 다운로드 동의 절차 없음.** 관통 PDF 에서 이미 S22·S23 장비로 쓰도록 지정한 모델이라 실기기 호환성 근거도 있다.
- 주의: 실사용 실측(Loci, S23 Ultra)은 13 tok/s 로 추정보다 낮다. 반드시 **GPU 백엔드**로 돌리고, 가능하면 speculative decoding 지원 파일(2026-05-05 이후 버전)을 받는다.

### 대안 1: Qwen2.5-1.5B-Instruct (E2B 가 메모리·로드 문제로 안 될 때)

- LiteRT-LM 공식 지원 모델이고 Apache 2.0, 1.6GB 로 E2B 보다 1GB 가볍다. 한국어와 JSON 지시 따르기가 1B 급 중에선 무난하다.
- 단점은 입력 처리가 느려(S25 Ultra 에서도 첫 토큰 4.8초) 요청당 40초 이상 걸릴 수 있다는 것. 프롬프트를 줄이거나(상품 후보 수 축소) ekv1280 파일을 쓰는 방식으로 보완한다.

### 대안 2: Qwen3-0.6B int4 (최소 메모리 폴백)

- 328MB 로 거의 어떤 상황에서도 로드된다. thinking 을 끄고 쓴다.
- 품질이 약하므로 "AI 추천이 불가능할 때 규칙 기반으로 바로 떨어지기 전 마지막 단계" 정도로만 쓴다.

### 그 외 판단

- **Gemma 3 1B**: 속도는 가장 좋지만 한국어가 약할 가능성이 크고 HF 약관 동의가 필요하다. E2B 와 실측 비교 후, 한국어 결과가 비슷할 때만 의미가 있다.
- **Gemma 4 E4B**: 품질은 최고지만 S23 8GB 에서 메모리 위험과 1분 가까운 응답 시간 때문에 비추천. S25 이상 기기를 쓰게 되면 1순위로 다시 본다.
- **EXAONE 4.0 1.2B**: 한국어와 도구 호출 점수만 보면 가장 좋지만, LiteRT-LM 변환본이 없어 엔진을 새로 붙여야 하고 비상업 라이선스다. E2B 의 한국어가 부족하다고 확인되면 그때 검토한다.

### 다른 스레드 작업에 대한 제안

지금 PC 에서 LiteRT-LM 엔진에 Qwen3-0.6B · Qwen2.5-1.5B · Gemma 3 1B 를 연결 중인데, **비교 목록에 Gemma 4 E2B 를 꼭 넣는 걸 권한다.** 이 문서 기준으로는 E2B 가 1순위이고, 세 후보는 대안·폴백 역할이다.

## 7. S23 실측 계획 (추정치를 확인값으로 바꾸기)

1. 테스트 기기: Galaxy S23 256GB 실기기(에뮬레이터는 GPU 백엔드 성능이 달라 의미 없음). 다른 앱을 닫고 절전 모드 해제.
2. 모델: Gemma 4 E2B, Qwen2.5-1.5B(int8 ekv4096), Qwen3-0.6B(int4), Gemma 3 1B(int4). 여유가 있으면 E4B 로드 성공 여부만 확인.
3. 백엔드: 각 모델 GPU 와 CPU 둘 다.
4. 요청: [AI_model_analysis.md](AI_model_analysis.md) 의 S1~S3, C1~C3 6개를 같은 하네스로.
5. 기록: 모델 로드 시간, 첫 토큰 시간, prefill/decode tok/s, 최대 메모리(`adb shell dumpsys meminfo <패키지>`), 요청당 총 시간, 모델 성공(규칙 기반 폴백 안 함) 수, 알레르기·예산 위반 여부.
6. 결과를 이 문서 5절 표의 ≈ 칸에 ✅ 값으로 채운다.

## 출처

- 관통 PDF: `Mobile_O2OSmartStore_16_07.pdf` (O2O 기반 스마트 스토어 시스템, On Device AI PJT, 2026-11-06)
- [Galaxy S23 사양 — GSMArena](https://m.gsmarena.com/_galaxy_s23-12082.php)
- [ML Kit GenAI / Gemini Nano 지원 기기](https://developers.google.com/ml-kit/genai)
- [LiteRT-LM 개요](https://developers.google.com/edge/litert-lm/overview)
- [litert-community 모델 목록](https://huggingface.co/litert-community)
- [Gemma 4 E2B LiteRT-LM](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm) · [Gemma 4 E4B LiteRT-LM](https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm) · [Gemma 4 모델 카드](https://ai.google.dev/gemma/docs/core/model_card_4)
- [Gemma 3 1B IT LiteRT](https://huggingface.co/litert-community/Gemma3-1B-IT)
- [Qwen2.5-1.5B-Instruct LiteRT](https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct) · [Qwen3-0.6B LiteRT](https://huggingface.co/litert-community/Qwen3-0.6B) · [Qwen3-0.6B 원본](https://huggingface.co/Qwen/Qwen3-0.6B)
- [Qwen3.5-0.8B LiteRT](https://huggingface.co/litert-community/Qwen3.5-0.8B) · [Qwen3.5-2B LiteRT](https://huggingface.co/litert-community/Qwen3.5-2B) · [Qwen3.5 원본 벤치마크](https://huggingface.co/Qwen/Qwen3.5-0.8b)
- [LFM3-1.7B LiteRT](https://huggingface.co/litert-community/LFM3-1.7B-LiteRT)
- [EXAONE 4.0 1.2B](https://huggingface.co/LGAI-EXAONE/EXAONE-4.0-1.2B)
- [FunctionGemma 모델 카드](https://ai.google.dev/gemma/docs/functiongemma/model_card)
- [Gemma 4 E2B 의 Galaxy S23 Ultra 실사용 속도 — askloci.ai](https://askloci.ai/speed/galaxy-s23-ultra-snapdragon-8-gen-2/gemma-4-e2b/)
