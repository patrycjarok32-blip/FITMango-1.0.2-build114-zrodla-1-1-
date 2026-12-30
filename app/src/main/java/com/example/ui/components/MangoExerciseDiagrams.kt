package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path

/**
 * Original, lightweight FITMango drawings of positions for movements not in the
 * pinned RepDB catalogue. These illustrate a named example, not a certified
 * technique sequence. For an incomplete movement name, only the equipment is
 * shown; the app never invents its execution.
 */
internal object MangoExerciseDiagrams {
    private enum class Art(val label: String, val twoPoses: Boolean = true) {
        BAND_HIP("Wyprost biodra stojąc z gumą"),
        BAND_TRI("Prostowanie łokci z gumą"),
        NEUTRAL_PRESS("Wyciskanie hantli chwytem neutralnym"),
        BAND_SKIER("Narciarz z gumą zaczepioną wysoko"),
        SIDE_BAND("Odwodzenie nogi w leżeniu bokiem z gumą"),
        BAND_JUMP("Przeskok do przysiadu z mini band"),
        CABLE_ONLY("Wyciąg • dokładny ruch do potwierdzenia", false),
        CABLE_ABDUCTION("Odwodzenie nogi stojąc na wyciągu"),
        ELEVATED_LUNGE("Zakrok z przednią stopą na podwyższeniu"),
        GORILLA("Wiosłowanie naprzemienne z odważnikami"),
        LATERAL_OVERHEAD("Wznosy hantli bokiem do góry"),
        BAND_FACE_PULL("Face pull z gumą"),
        LONG_CRUNCH("Spięcie brzucha z ramionami za głową"),
        DUMBBELL_STIFF("Martwy ciąg na prawie prostych nogach z hantlami")
    }
    private val names = mapOf(
        "Wyprost biodra" to Art.BAND_HIP,
        "Wyprost biodra z gumą" to Art.BAND_HIP,
        "Prostowanie tricepsa z gumą" to Art.BAND_TRI,
        "Wyciskanie młotkowe" to Art.NEUTRAL_PRESS,
        "Narciarz" to Art.BAND_SKIER,
        "Narciarz z gumą" to Art.BAND_SKIER,
        "Side lying z gumą" to Art.SIDE_BAND,
        "Przeskoki do przysiadu z gumą" to Art.BAND_JUMP,
        "Wciąganie na wyciągu" to Art.CABLE_ONLY,
        "Odwodzenie nogi w bok na wyciągu" to Art.CABLE_ABDUCTION,
        "Zakroki z podwyższenia" to Art.ELEVATED_LUNGE,
        "Gorilla row" to Art.GORILLA,
        "Wznosy hantli na boki + w górę" to Art.LATERAL_OVERHEAD,
        "Facepull z gumą" to Art.BAND_FACE_PULL,
        "Spięcia brzucha na wydłużonej dźwigni" to Art.LONG_CRUNCH,
        "Martwy ciąg na prostych nogach" to Art.DUMBBELL_STIFF,
        "Martwy ciąg z hantlami na prostych nogach" to Art.DUMBBELL_STIFF
    ).mapKeys { CuratedExercisePhotos.mediaKey(it.key) }
    private fun art(exercise: String): Art? = names[CuratedExercisePhotos.mediaKey(exercise)]
    fun has(exercise: String, stage: Int = 0): Boolean =
        art(exercise)?.let { stage in 0..1 || (stage in 2..3 && it.twoPoses) } == true
    fun label(exercise: String): String? = art(exercise)?.label
    fun equipmentOnly(exercise: String): Boolean = art(exercise) == Art.CABLE_ONLY
    const val CREDIT = "Ilustracje poglądowe FITMango"

    private data class P(val x: Float, val y: Float)
    private fun p(x: Int, y: Int) = P(x.toFloat(), y.toFloat())

    fun draw(exercise: String, stage: Int, thumbnail: Boolean): Bitmap? {
        val art = art(exercise) ?: return null
        if (!has(exercise, stage)) return null
        val end = stage in 2..3
        val size = if (thumbnail) 144 else 384
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { scale(size / 144f, size / 144f) }
        Diagram(canvas).apply {
            base()
            when (art) {
                Art.BAND_HIP -> {
                    // Side view, low fixed band in front of the standing leg.
                    pole(22); body(p(65,20),p(72,40),p(68,73),
                        p(74,98),p(73,124),if (end) p(89,97) else p(65,99),if (end) p(105,115) else p(64,124),
                        p(48,55),p(25,55),p(66,56),p(63,70))
                    band(p(22,121), if (end) p(101,113) else p(65,118))
                }
                Art.BAND_TRI -> {
                    pole(22)
                    val hand = if (end) p(72,91) else p(50,65)
                    body(p(73,22),p(75,42),p(77,77),p(77,102),p(80,124),
                        p(68,101),p(67,124),p(70,65),hand,p(74,65),p(hand.x.toInt()+5,hand.y.toInt()))
                    band(p(22,25),hand)
                }
                Art.NEUTRAL_PRESS -> {
                    bench(29,88,103)
                    val elbow = if (end) p(53,58) else p(66,76)
                    val hand = if (end) p(52,34) else p(65,55)
                    body(p(28,76),p(45,79),p(87,82),p(108,99),p(104,124),
                        p(115,103),p(119,124),elbow,hand,p(elbow.x.toInt()+5,elbow.y.toInt()+3),
                        p(hand.x.toInt()+6,hand.y.toInt()+4))
                    dumbbell(hand, false)
                }
                Art.BAND_SKIER -> {
                    pole(20)
                    val hand = if (end) p(78,83) else p(35,46)
                    val elbow = if (end) p(70,65) else p(46,42)
                    body(p(60,22),p(66,38),p(88,76),p(80,98),p(80,124),
                        p(103,100),p(103,124),elbow,hand,p(elbow.x.toInt()+5,elbow.y.toInt()+3),
                        p(hand.x.toInt()+4,hand.y.toInt()+4))
                    band(p(20,24),hand)
                }
                Art.SIDE_BAND -> {
                    mat()
                    val knee = if (end) p(94,87) else p(99,109)
                    val ankle = if (end) p(122,74) else p(128,109)
                    body(p(22,101),p(40,104),p(72,107),p(95,113),p(84,127),
                        knee,ankle,p(38,120),p(20,126),p(52,93),p(63,113))
                    bandLoop(p(91,113), if (end) p(92,89) else p(96,109))
                }
                Art.BAND_JUMP -> {
                    // Illustrative two positions only: feet close, then wide
                    // landed in a controlled squat with the loop above knees.
                    if (end) {
                        body(p(72,37),p(72,54),p(72,83),p(47,98),p(40,124),
                            p(97,98),p(104,124),p(51,72),p(66,64),p(94,72),p(79,64))
                        bandLoop(p(54,93),p(90,93))
                    } else {
                        body(p(72,17),p(72,38),p(72,72),p(64,98),p(64,124),
                            p(80,98),p(80,124),p(54,56),p(67,50),p(90,56),p(77,50))
                        bandLoop(p(65,88),p(79,88))
                    }
                }
                Art.CABLE_ONLY -> {
                    machine(55)
                    line("#435867", 5f, p(55,23),p(87,43))
                    line("#435867", 4f, p(79,40),p(99,50))
                    // The cable station is deliberately not a movement pose.
                }
                Art.CABLE_ABDUCTION -> {
                    machine(22)
                    val ankle = if (end) p(109,117) else p(80,124)
                    body(p(69,18),p(69,40),p(69,73),p(60,99),p(59,124),
                        if (end) p(92,95) else p(78,98),ankle,p(47,52),p(28,52),p(85,57),p(84,74))
                    line("#435867", 2.8f, p(22,121),ankle)
                    bandLoop(p(ankle.x.toInt()-2,ankle.y.toInt()-5),p(ankle.x.toInt()+2,ankle.y.toInt()-5))
                }
                Art.ELEVATED_LUNGE -> {
                    box(30,118,58,129)
                    if (end) body(p(58,38),p(62,55),p(65,84),p(46,92),p(46,115),
                        p(100,115),p(119,124),p(53,72),p(54,91),p(71,72),p(74,90))
                    else body(p(46,13),p(47,32),p(46,66),p(47,91),p(45,115),
                        p(58,92),p(56,115),p(36,49),p(35,70),p(57,50),p(59,70))
                }
                Art.GORILLA -> {
                    val left = p(45,111)
                    val right = if (end) p(79,82) else p(95,111)
                    body(p(72,41),p(72,58),p(72,82),p(40,93),p(34,124),
                        p(104,93),p(110,124),p(48,84),left,if (end) p(95,67) else p(94,84),right)
                    kettlebell(left); kettlebell(right)
                }
                Art.LATERAL_OVERHEAD -> {
                    // Frontal view, lateral arc in the plane of the shoulders.
                    val a = if (end) p(47,24) else p(27,41)
                    val b = if (end) p(97,24) else p(117,41)
                    val left = if (end) p(56,8) else p(10,40)
                    val right = if (end) p(88,8) else p(134,40)
                    body(p(72,23),p(72,44),p(72,76),p(61,102),p(60,124),
                        p(83,102),p(84,124),a,left,b,right)
                    dumbbell(left,true); dumbbell(right,true)
                }
                Art.BAND_FACE_PULL -> {
                    pole(18)
                    val hand = if (end) p(77,38) else p(30,43)
                    body(p(91,22),p(90,42),p(91,76),p(85,100),p(84,124),
                        p(101,100),p(102,124),if (end) p(105,48) else p(57,43),hand,
                        if (end) p(73,51) else p(60,47),p(hand.x.toInt(),hand.y.toInt()+5))
                    band(p(18,41),hand)
                }
                Art.LONG_CRUNCH -> {
                    mat()
                    val shoulder = if (end) p(45,92) else p(38,114)
                    val head = if (end) p(37,79) else p(20,110)
                    body(head,shoulder,p(77,119),p(100,85),p(122,126),
                        p(106,88),p(132,126),if (end) p(25,83) else p(21,118),
                        if (end) p(13,72) else p(5,118),if (end) p(29,80) else p(23,112),
                        if (end) p(16,68) else p(6,112))
                }
                Art.DUMBBELL_STIFF -> {
                    val hand = if (end) p(42,103) else p(68,74)
                    body(if (end) p(27,57) else p(72,17),if (end) p(42,67) else p(73,39),
                        p(76,74),p(79,99),p(80,124),p(69,98),p(69,124),
                        if (end) p(41,87) else p(68,55),hand,
                        if (end) p(47,85) else p(79,57),p(hand.x.toInt()+7,hand.y.toInt()+3))
                    dumbbell(hand,true)
                }
            }
        }
        return bitmap
    }

    private class Diagram(private val canvas: Canvas) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private fun color(value: String) { paint.color = Color.parseColor(value) }
        fun line(value: String, width: Float, vararg points: P) {
            if (points.size < 2) return
            color(value); paint.strokeWidth = width; paint.style = Paint.Style.STROKE
            val path = Path().apply { moveTo(points[0].x,points[0].y); points.drop(1).forEach { lineTo(it.x,it.y) } }
            canvas.drawPath(path,paint)
        }
        private fun circle(center: P, r: Float, value: String) {
            color(value); paint.style = Paint.Style.FILL; canvas.drawCircle(center.x,center.y,r,paint)
        }
        private fun rect(left: Int, top: Int, right: Int, bottom: Int, value: String, radius: Float = 3f) {
            color(value); paint.style = Paint.Style.FILL
            canvas.drawRoundRect(left.toFloat(),top.toFloat(),right.toFloat(),bottom.toFloat(),radius,radius,paint)
        }
        fun base() {
            canvas.drawColor(Color.parseColor("#E1F4F2"))
            line("#BCD8D7",2f,p(10,130),p(134,130))
        }
        fun mat() = rect(6,127,138,132,"#92BDBA")
        fun box(l: Int,t: Int,r: Int,b: Int) = rect(l,t,r,b,"#8198A0")
        fun bench(l: Int,y: Int,r: Int) {
            rect(l,y,r,y+6,"#697D88")
            line("#71848D",5f,p(l+9,y+5),p(l+9,129));line("#71848D",5f,p(r-9,y+5),p(r-9,129))
        }
        fun pole(x: Int) {
            line("#9AAEB5",7f,p(x,12),p(x,128));line("#798D98",4f,p(x-8,129),p(x+9,129))
        }
        fun machine(x: Int) {
            pole(x);pole(x+18);line("#71848D",5f,p(x,14),p(x+18,14))
            for (y in 89..119 step 7) rect(x-3,y,x+21,y+5,"#71848D",1f)
        }
        fun band(anchor: P, hand: P) {
            line("#C94A57",3f,anchor,hand)
        }
        fun bandLoop(a: P,b: P) {
            line("#C94A57",4f,a,b)
            line("#E8646D",2f,p(a.x.toInt(),a.y.toInt()+3),p(b.x.toInt(),b.y.toInt()+3))
        }
        fun dumbbell(at: P, horizontal: Boolean) {
            val x=at.x.toInt();val y=at.y.toInt()
            if (horizontal) {
                line("#334C55",4f,p(x-7,y),p(x+7,y));rect(x-10,y-5,x-6,y+5,"#526B71",1f);rect(x+6,y-5,x+10,y+5,"#526B71",1f)
            } else {
                line("#334C55",4f,p(x,y-7),p(x,y+7));rect(x-5,y-10,x+5,y-6,"#526B71",1f);rect(x-5,y+6,x+5,y+10,"#526B71",1f)
            }
        }
        fun kettlebell(at: P) {
            val x=at.x.toInt();val y=at.y.toInt()
            line("#334C55",3f,p(x-5,y+5),p(x-5,y),p(x+5,y),p(x+5,y+5))
            circle(p(x,y+9),7f,"#526B71")
        }
        fun body(head: P,shoulder: P,hip: P,kneeA: P,ankleA: P,kneeB: P,ankleB: P,
            elbowA: P,handA: P,elbowB: P,handB: P) {
            // Layer distant limbs, torso and foreground limbs; all joint
            // coordinates are explicit for the named movement and phase.
            fun leg(k: P,a: P,near: Boolean) {
                line(if (near) "#526B71" else "#789096",14f,hip,k)
                line(if (near) "#D8A482" else "#B78368",10f,k,a)
                line("#536C74",6f,a,p(a.x.toInt()+7,a.y.toInt()))
            }
            fun arm(e: P,h: P,near: Boolean) {
                line(if (near) "#D8A482" else "#B78368",9f,shoulder,e,h)
                circle(h,4.5f,if (near) "#D8A482" else "#B78368")
            }
            leg(kneeB,ankleB,false);arm(elbowB,handB,false)
            line("#3A8586",20f,shoulder,hip)
            circle(hip,9f,"#526B71")
            leg(kneeA,ankleA,true);arm(elbowA,handA,true)
            circle(head,10f,"#D8A482")
            // A clean, non-identifying hair silhouette.
            rect(head.x.toInt()-9,head.y.toInt()-11,head.x.toInt()+7,head.y.toInt()-5,"#4C6269",4f)
        }
    }
}
