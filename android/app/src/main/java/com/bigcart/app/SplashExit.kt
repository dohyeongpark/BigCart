package com.bigcart.app

import android.animation.TimeAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

// ── 아이콘 그림 안의 위치(너비·높이 비율). splash_icon.png(동그란 배경 포함)와 splash_cart.png(카트만)는 같은 배치다. ──
/** 동그란 배경의 지름. */
private const val ICON_CIRCLE = 0.655f
/** 뒷바퀴가 땅에 닿는 점. 윌리의 회전축이자 먼지가 나오는 곳. */
private const val REAR_WHEEL_X = 0.426f
private const val REAR_WHEEL_Y = 0.746f
/** 두 바퀴의 가운데(그림자 중심). */
private const val WHEELS_CENTER_X = 0.51f
/** 카트 몸통의 뒤쪽 끝(속도선이 시작하는 곳). */
private const val BODY_BACK_X = 0.36f

// ── 시간표(ms). 시작 화면이 끝나는 순간이 0. ──
private const val SPREAD_MS = 420f
private const val CROUCH_START = 340f
private const val CROUCH_MS = 300f
private const val RUN_START = 720f // 웅크린 채 잠깐 멈췄다가 출발
private const val RUN_MS = 580f
private const val FADE_MS = 260L
private const val TOTAL_MS = RUN_START + RUN_MS + FADE_MS

/** Android 12 이상에서 시스템이 아이콘 그림을 틀보다 크게 그리는 비율(288dp ÷ 192dp). */
private const val SYSTEM_ICON_OVERDRAW = 1.5f

// ── 애니메이션을 시작하기 전에 화면이 안정되길 기다리는 기준 ──
private const val SMOOTH_FRAMES = 12
private const val SMOOTH_FRAME_MS = 24f
private const val SETTLE_LIMIT_MS = 2500f
/** 한 프레임에 애니메이션 시간이 나아갈 수 있는 최대치. */
private const val MAX_STEP_MS = 34f

// ── 첫 화면을 기다리는 동안의 시동(부릉부릉) ──
private const val IDLE_FADE_IN_MS = 120f
/** "부릉" 한 번의 길이. 앞쪽 [REV_ATTACK] 동안 확 올라갔다가 [REV_END] 까지 잦아들고 나머지는 숨을 고른다. */
private const val REV_MS = 620f
private const val REV_ATTACK = 0.16f
private const val REV_END = 0.72f
/** 부릉할 때 뒤로 젖혀지는 각도(앞이 들린다)와, 잦아든 뒤 앞으로 살짝 꾸벅하는 각도. */
private const val REV_LEAN_DEGREES = -6.5f
private const val REV_NOD_DEGREES = 1.6f
/** 부릉할 때 몸이 위로 부풀고 옆으로 홀쭉해지는 정도. */
private const val REV_PUFF_UP = 0.045f
private const val REV_SQUEEZE = 0.025f
/** 엔진 떨림: 한 번 떠는 시간과 폭(아이콘 크기 비율). 부릉할 때 세지고 쉴 때는 [ENGINE_REST] 만큼만 남는다. */
private const val ENGINE_BUZZ_MS = 44f
private const val ENGINE_BUZZ = 0.0055f
private const val ENGINE_REST = 0.22f
/** 부릉 한 번에 뒤로 뿜는 연기 수. */
private const val REV_PUFFS = 4
private const val TWO_PI = (2 * PI).toFloat()

/** 웅크릴 때 뒤로 물러나는 거리(화면 너비 비율). */
private const val PULL_BACK = 0.06f

/** 출발한 뒤 시간(ms)별 기울기(도). 음수가 앞바퀴를 든 것. 확 들렸다가 출렁이며 자리 잡는다. */
private val WHEELIE = floatArrayOf(0f, 3f, 130f, -27f, 260f, -17f, 390f, -22f, 520f, -19f)
/** 출발한 뒤 가로·세로 늘어남. 웅크렸던 몸이 튕기듯 펴졌다가 제 모양으로 돌아온다. */
private val STRETCH_X = floatArrayOf(0f, 1.05f, 110f, 1.08f, 330f, 1f)
private val STRETCH_Y = floatArrayOf(0f, 0.93f, 110f, 1.04f, 330f, 1f)

/**
 * 시작 화면이 끝날 때: 흰 바탕의 동그란 아이콘에서 아이콘 배경색이 화면 전체로 퍼지고,
 * 카트가 뒤로 물러나며 웅크렸다가 튕기듯 앞바퀴를 들고(윌리) 오른쪽 화면 밖으로 달려 나간다.
 * 뒷바퀴에서는 먼지 구름과 자갈이 튀고 뒤로 속도선이 남는다.
 * 시스템이 띄운 아이콘과 똑같은 자리·크기에서 시작하므로 위치가 어긋나지 않는다. 다 나가면 시작 화면을 걷어 앱 화면이 보인다.
 */
// 첫 화면이 뜰 때까지는 카트가 제자리에서 부릉부릉 시동을 건다(로딩 중이라는 표시).
fun SplashScreen.runCartOutOnExit() = setOnExitAnimationListener { splash ->
    val screen = splash.view
    val fadeOut = {
        screen.animate().alpha(0f).setDuration(FADE_MS).withEndAction { splash.remove() }
        Unit
    }
    // 알림 등으로 열려 아이콘 없이 뜬 시작 화면이면 아이콘을 못 꺼낼 수 있다. 그때는 배경만 걷는다.
    val icon = runCatching { splash.iconView }.getOrNull()
    val root = screen as? ViewGroup
    if (icon == null || root == null || icon.width == 0) {
        fadeOut()
        return@setOnExitAnimationListener
    }

    val iconAt = IntArray(2).also(icon::getLocationInWindow)
    val rootAt = IntArray(2).also(root::getLocationInWindow)
    val centerX = iconAt[0] - rootAt[0] + icon.width / 2f
    val centerY = iconAt[1] - rootAt[1] + icon.height / 2f
    // 아이콘 그림이 실제로 그려진 크기. Android 12 이상은 그림(288dp)을 그보다 작은 틀(192dp) 가운데에 넘치게 그린다.
    val size = icon.width * if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) SYSTEM_ICON_OVERDRAW else 1f
    val iconLeft = centerX - size / 2
    val iconTop = centerY - size / 2

    val spreadView = SpreadView(root.context, centerX, centerY)
    val effects = CartEffectsView(root.context, iconLeft, iconTop, size)
    // 시스템 아이콘은 동그란 배경과 한 장이라 그대로 움직이면 원 테두리가 따라다닌다.
    // 그래서 같은 자리에 배경 없이 오려 낸 카트를 올리고 시스템 아이콘은 숨긴다. 동그란 배경은 spreadView 가 이어서 그린다.
    val cart = ImageView(root.context).apply {
        setImageResource(R.drawable.splash_cart)
        layoutParams = ViewGroup.LayoutParams(size.toInt(), size.toInt())
        translationX = iconLeft
        translationY = iconTop
        pivotX = size * REAR_WHEEL_X
        pivotY = size * REAR_WHEEL_Y
    }
    root.addView(spreadView)
    root.addView(cart)
    root.addView(effects)
    icon.alpha = 0f

    val startRadius = size * ICON_CIRCLE / 2
    spreadView.radius = startRadius
    val fullRadius = hypot(max(centerX, root.width - centerX), max(centerY, root.height - centerY))
    val pullBackX = -PULL_BACK * root.width
    val runOutX = (root.width + size) / 2 + size * 0.2f // 기울어진 채로도 완전히 나가게 여유를 둔다

    // 시계 하나로 전부 움직인다. 처음에는 제자리에서 시동을 걸며 기다리고(idle), 출발 신호가 오면 그때부터 시간표(ms)가 흐른다.
    var nowMs = 0f
    var startedAt = -1f
    var fading = false
    TimeAnimator().apply {
        setTimeListener { ticker, _, deltaTime ->
            // 앱이 바빠 화면이 한동안 못 그려졌으면 그만큼 건너뛰지 않고 멈췄던 자리에서 이어 간다(장면이 툭 넘어가지 않게).
            nowMs += deltaTime.toFloat().coerceAtMost(MAX_STEP_MS)
            val idleMs = nowMs
            val ms = if (startedAt < 0f) -1f else idleMs - startedAt
            spreadView.radius = lerp(startRadius, fullRadius, easeOut(ms / SPREAD_MS))
            spreadView.invalidate()

            val runMs = ms - RUN_START
            val crouch = easeInOut((ms - CROUCH_START) / CROUCH_MS)
            val x: Float
            if (runMs < 0f) {
                // 웅크리기: 뒤로 물러나며 납작해지고 앞이 살짝 숙여진다. 출발 신호 전에는 crouch 가 0 이라 제자리.
                x = pullBackX * crouch
                cart.rotation = WHEELIE[1] * crouch
                cart.scaleX = lerp(1f, STRETCH_X[1], crouch)
                cart.scaleY = lerp(1f, STRETCH_Y[1], crouch)
            } else {
                x = lerp(pullBackX, runOutX, (runMs / RUN_MS).coerceAtMost(1f).pow(2.4f)) // 점점 빨라진다
                cart.rotation = keyframes(WHEELIE, runMs)
                cart.scaleX = keyframes(STRETCH_X, runMs)
                cart.scaleY = keyframes(STRETCH_Y, runMs)
            }
            // 시동: 부릉할 때마다 뒤로 젖혀지며 부풀고 부르르 떤다. 잦아들면 앞으로 살짝 꾸벅한다. 웅크리면서 멎는다.
            val idle = (idleMs / IDLE_FADE_IN_MS).coerceAtMost(1f) * (1f - crouch)
            val beat = (idleMs % REV_MS) / REV_MS
            val rev = revStrength(beat)
            val buzz = idle * size * ENGINE_BUZZ * (ENGINE_REST + (1f - ENGINE_REST) * rev)
            cart.translationX = iconLeft + x + buzz * 0.6f * sin(idleMs * TWO_PI / (ENGINE_BUZZ_MS * 1.37f))
            cart.translationY = iconTop + buzz * sin(idleMs * TWO_PI / ENGINE_BUZZ_MS)
            cart.rotation += idle * (REV_LEAN_DEGREES * rev + REV_NOD_DEGREES * revNod(beat))
            cart.scaleX *= 1f - idle * REV_SQUEEZE * rev
            cart.scaleY *= 1f + idle * REV_PUFF_UP * rev
            effects.update(idleMs = idleMs, idle = idle, runMs = runMs, cartX = x, tilt = cart.rotation)

            if (runMs >= RUN_MS && !fading) {
                fading = true
                fadeOut()
            }
            if (ms >= TOTAL_MS) ticker.cancel()
        }
        // 앱은 지금 저장된 로그인을 읽고 첫 화면을 그리느라 바쁘다. 이때 출발하면 앞부분이 뚝뚝 끊기므로
        // 첫 화면이 뜨고 화면이 매끄럽게 그려지기 시작하면 출발한다.
        whenFramesAreSmooth { startedAt = nowMs }
    }.start()
}

/** 시작 화면이 걷히기를 기다리는 동안 앱 쪽 준비 상태. */
object SplashGate {
    /** 자동 로그인 확인이 끝나 첫 화면(로그인 또는 홈)으로 넘어갔으면 true. BigCartNavHost 가 켠다. */
    @Volatile var firstScreenShown = false
}

/**
 * 첫 화면이 뜬 뒤 화면이 연달아 [SMOOTH_FRAMES]번 제때(프레임 간격 [SMOOTH_FRAME_MS] 이내) 그려지면 [action] 을 부른다.
 * 계속 바쁘더라도 [SETTLE_LIMIT_MS] 가 지나면 그냥 부른다.
 */
private fun whenFramesAreSmooth(action: () -> Unit) {
    val choreographer = Choreographer.getInstance()
    var firstNanos = 0L
    var lastNanos = 0L
    var smooth = 0
    choreographer.postFrameCallback(object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (firstNanos == 0L) firstNanos = frameTimeNanos
            val gapMs = (frameTimeNanos - lastNanos) / 1_000_000f
            smooth = if (SplashGate.firstScreenShown && lastNanos != 0L && gapMs <= SMOOTH_FRAME_MS) smooth + 1 else 0
            lastNanos = frameTimeNanos
            val waitedMs = (frameTimeNanos - firstNanos) / 1_000_000f
            if (smooth >= SMOOTH_FRAMES || waitedMs >= SETTLE_LIMIT_MS) action() else choreographer.postFrameCallback(this)
        }
    })
}

/** 부릉 한 번 안에서의 세기(0~1). [beat] 는 한 번의 진행도(0~1). 확 올라갔다가 천천히 잦아든다. */
private fun revStrength(beat: Float): Float = when {
    beat < REV_ATTACK -> easeOut(beat / REV_ATTACK)
    beat < REV_END -> 1f - easeInOut((beat - REV_ATTACK) / (REV_END - REV_ATTACK))
    else -> 0f
}

/** 부릉이 잦아든 뒤 앞으로 한 번 꾸벅하는 정도(0~1~0). */
private fun revNod(beat: Float): Float =
    if (beat < REV_END) 0f else sin((beat - REV_END) / (1f - REV_END) * PI.toFloat())

private fun lerp(from: Float, to: Float, t: Float) = from + (to - from) * t
private fun easeOut(t: Float): Float = 1f - (1f - t.coerceIn(0f, 1f)).pow(3)
private fun easeInOut(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

/** [frames] 는 (시간, 값) 쌍을 이어 붙인 것. 사이 값은 부드럽게 잇고 범위 밖은 양 끝 값. */
private fun keyframes(frames: FloatArray, ms: Float): Float {
    if (ms <= frames[0]) return frames[1]
    for (i in 2 until frames.size step 2) {
        if (ms < frames[i]) {
            return lerp(frames[i - 1], frames[i + 1], easeInOut((ms - frames[i - 2]) / (frames[i] - frames[i - 2])))
        }
    }
    return frames.last()
}

/** 아이콘의 동그란 배경에서 화면 전체로 퍼지는 아이콘 배경색. */
private class SpreadView(context: Context, private val cx: Float, private val cy: Float) : View(context) {
    var radius = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.ic_launcher_background)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawCircle(cx, cy, radius, paint)
    }
}

/**
 * 카트 앞에 그리는 효과: 바퀴 밑 그림자, 뒷바퀴가 날리는 먼지 구름과 자갈, 뒤로 남는 속도선.
 * 크기는 모두 아이콘 크기([size])에 대한 비율이라 화면이 달라도 같은 모양이다.
 */
private class CartEffectsView(
    context: Context,
    private val iconLeft: Float,
    private val iconTop: Float,
    private val size: Float,
) : View(context) {

    /** 태어난 뒤 [lifeMs] 동안 보이는 조각. 위치는 태어날 때의 뒷바퀴(또는 카트 뒤)에서 시작한다. */
    private class Piece(val bornMs: Float, val lifeMs: Float, val moveX: Float, val moveY: Float, val big: Float) {
        var x = 0f
        var y = 0f
        var born = false
    }

    private val random = Random(7) // 매번 같은 모양
    private fun between(from: Float, to: Float) = from + random.nextFloat() * (to - from)

    /** 출발하는 순간 한꺼번에 이는 큰 구름 + 달리는 동안 바퀴 뒤로 이어지는 작은 구름. */
    private val clouds: List<Piece> =
        List(11) { Piece(between(0f, 70f), between(520f, 780f), -size * between(0.10f, 0.40f), -size * between(0f, 0.17f), size * between(0.055f, 0.115f)) } +
            List(11) { Piece(90f + it * 34f, between(380f, 520f), -size * between(0.05f, 0.16f), -size * between(0.01f, 0.07f), size * between(0.03f, 0.06f)) }

    /** 뒤로 튀어 올랐다가 떨어지는 자갈. */
    private val pebbles = List(7) {
        Piece(between(0f, 130f), between(360f, 480f), -size * between(0.14f, 0.34f), -size * between(0.10f, 0.24f), size * between(0.006f, 0.012f))
    }

    /** 속도가 붙은 뒤 카트 뒤에 남는 가로선. moveY 는 아이콘 안의 높이(비율), big 은 길이. */
    private val streaks = listOf(0.37f, 0.60f, 0.48f, 0.31f, 0.66f, 0.54f, 0.42f).mapIndexed { i, height ->
        Piece(170f + i * 42f, 260f, 0f, height, size * between(0.16f, 0.34f))
    }

    /** 가운데가 진하고 가장자리로 갈수록 옅어지는 동그란 얼룩. 색만 바꿔 구름과 그림자에 함께 쓴다. */
    private val soft: Bitmap = Bitmap.createBitmap(SOFT_PX, SOFT_PX, Bitmap.Config.ARGB_8888).also { bitmap ->
        val half = SOFT_PX / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                half, half, half,
                intArrayOf(Color.WHITE, Color.argb(215, 255, 255, 255), Color.TRANSPARENT),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        Canvas(bitmap).drawCircle(half, half, half, paint)
    }
    private val inkColor = ContextCompat.getColor(context, R.color.splash_ink)
    private val cloudPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = PorterDuffColorFilter(ContextCompat.getColor(context, R.color.splash_dust), PorterDuff.Mode.SRC_IN)
    }
    private val shadowPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = PorterDuffColorFilter(inkColor, PorterDuff.Mode.SRC_IN)
    }
    private val pebblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = inkColor }
    private val streakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.splash_streak)
        strokeWidth = size * 0.011f
        strokeCap = Paint.Cap.ROUND
    }
    private val rect = RectF()

    /** 기다리는 동안 부릉할 때마다 뒤로 뿜는 연기. bornMs 는 기다리기 시작한 뒤의 시간. */
    private val idlePuffs = ArrayDeque<Piece>()
    private var revsPuffed = 0
    private var idleMs = 0f

    private var appear = 0f
    private var runMs = -1f
    private var cartX = 0f
    private var tilt = 0f

    /**
     * @param idleMs 시작 화면이 끝난 뒤 지난 시간(기다린 시간 포함)
     * @param idle 시동을 거는 정도(0~1). 웅크리기 시작하면 0 으로 줄어든다
     * @param runMs 출발한 뒤 지난 시간. 출발 전이면 음수
     * @param cartX 카트가 처음 자리에서 옮겨 간 거리
     * @param tilt 카트 기울기(도). 음수면 앞바퀴를 든 것
     */
    fun update(idleMs: Float, idle: Float, runMs: Float, cartX: Float, tilt: Float) {
        this.idleMs = idleMs
        this.appear = (idleMs / IDLE_FADE_IN_MS).coerceAtMost(1f)
        this.runMs = runMs
        this.cartX = cartX
        this.tilt = tilt
        val wheelX = iconLeft + cartX + size * REAR_WHEEL_X
        val wheelY = iconTop + size * REAR_WHEEL_Y
        // 부릉이 시작될 때마다 연기를 한 뭉치 뿜는다. 조금씩 늦게 태어나게 해서 줄지어 나온다.
        val revNumber = (idleMs / REV_MS).toInt() + 1
        if (idle > 0.5f && revNumber > revsPuffed) {
            revsPuffed = revNumber
            repeat(REV_PUFFS) { i ->
                val puff = Piece(idleMs + i * 45f, between(420f, 600f), -size * between(0.09f, 0.22f), -size * between(0.01f, 0.08f), size * between(0.028f, 0.05f))
                puff.x = wheelX - size * 0.02f
                puff.y = wheelY - puff.big * 0.6f
                idlePuffs.addLast(puff)
            }
        }
        while (idlePuffs.isNotEmpty() && idleMs - idlePuffs.first().bornMs >= MAX_PUFF_LIFE_MS) idlePuffs.removeFirst()
        for (p in clouds) if (!p.born && runMs >= p.bornMs) { p.born = true; p.x = wheelX; p.y = wheelY - p.big * 0.45f }
        for (p in pebbles) if (!p.born && runMs >= p.bornMs) { p.born = true; p.x = wheelX; p.y = wheelY - p.big }
        for (p in streaks) if (!p.born && runMs >= p.bornMs) {
            p.born = true
            p.x = iconLeft + cartX + size * BODY_BACK_X
            p.y = iconTop + size * p.moveY
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        drawShadow(canvas)
        for (p in streaks) age(p)?.let { age ->
            // 카트 쪽 끝부터 닳아 없어지며 옅어진다.
            streakPaint.alpha = (STREAK_ALPHA * (1f - age)).toInt()
            canvas.drawLine(p.x - p.big, p.y, p.x - p.big * easeOut(age) * 0.7f, p.y, streakPaint)
        }
        for (p in idlePuffs) if (idleMs >= p.bornMs) drawCloud(canvas, p, (idleMs - p.bornMs) / p.lifeMs, IDLE_PUFF_ALPHA)
        for (p in clouds) age(p)?.let { age -> drawCloud(canvas, p, age, CLOUD_ALPHA) }
        for (p in pebbles) age(p)?.let { age ->
            pebblePaint.alpha = (PEBBLE_ALPHA * (1f - age * age)).toInt()
            // 뒤로 날아가며 포물선으로 떨어진다.
            canvas.drawCircle(p.x + p.moveX * age, p.y + p.moveY * age + size * PEBBLE_FALL * age * age, p.big, pebblePaint)
        }
    }

    /** 먼지 구름 하나. 처음에 확 퍼지고 천천히 멎으며 옅어진다. */
    private fun drawCloud(canvas: Canvas, p: Piece, age: Float, maxAlpha: Int) {
        if (age >= 1f) return
        val spread = easeOut(age)
        val radius = lerp(p.big * 0.3f, p.big, spread)
        val x = p.x + p.moveX * spread
        val y = p.y + p.moveY * spread
        cloudPaint.alpha = (maxAlpha * (1f - age).pow(1.5f)).toInt()
        rect.set(x - radius, y - radius, x + radius, y + radius)
        canvas.drawBitmap(soft, null, rect, cloudPaint)
    }

    /** 조각이 보이는 동안 0~1, 아직 안 태어났거나 사라졌으면 null. */
    private fun age(p: Piece): Float? {
        if (!p.born) return null
        return ((runMs - p.bornMs) / p.lifeMs).takeIf { it < 1f }
    }

    /** 바퀴 밑 그림자. 앞바퀴가 들릴수록 뒷바퀴 쪽으로 줄어든다. */
    private fun drawShadow(canvas: Canvas) {
        val lift = (-tilt / 20f).coerceIn(0f, 1f)
        val halfWidth = size * 0.19f * (1f - 0.4f * lift)
        val halfHeight = size * 0.016f
        val x = iconLeft + cartX + size * (WHEELS_CENTER_X - 0.06f * lift)
        val y = iconTop + size * REAR_WHEEL_Y + halfHeight * 0.6f
        shadowPaint.alpha = (SHADOW_ALPHA * appear).toInt()
        rect.set(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight)
        canvas.drawBitmap(soft, null, rect, shadowPaint)
    }

    private companion object {
        const val SOFT_PX = 96
        const val CLOUD_ALPHA = 215
        const val IDLE_PUFF_ALPHA = 185
        /** 기다리는 동안의 연기가 다 사라지고도 남는 시간. 이보다 오래된 것은 목록에서 뺀다. */
        const val MAX_PUFF_LIFE_MS = 800f
        const val PEBBLE_ALPHA = 200
        const val STREAK_ALPHA = 95
        const val SHADOW_ALPHA = 70
        /** 자갈이 사라질 때까지 떨어지는 거리(아이콘 크기 비율). */
        const val PEBBLE_FALL = 0.30f
    }
}
