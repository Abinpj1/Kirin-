package com.raman.coverflix.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Tabler icon set (tabler.io/icons) as Compose vectors: 24 px grid, 2 px round stroke, tinted by `Icon(tint = …)`.
 * Every icon in the app comes from here. To add one, copy the `d` attribute(s) of its SVG paths into [tabler].
 */
private fun tabler(name: String, vararg paths: String, filled: Boolean = false): ImageVector {
    val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
    paths.forEach { d ->
        b.addPath(
            pathData = PathParser().parsePathString(d).toNodes(),
            fill = if (filled) SolidColor(Color.Black) else null,
            stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
        )
    }
    return b.build()
}

/** Solid (fill-only) variant: the Tabler "filled" icons, which have no stroke. */
private fun tablerSolid(name: String, vararg paths: String): ImageVector {
    val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
    paths.forEach { d -> b.addPath(pathData = PathParser().parsePathString(d).toNodes(), fill = SolidColor(Color.Black)) }
    return b.build()
}

/** Lucide (lucide.dev) outline icons: 24 px grid, round caps/joins, one shared stroke weight. */
private fun lucide(name: String, vararg paths: String): ImageVector {
    val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
    paths.forEach { d ->
        b.addPath(
            pathData = PathParser().parsePathString(d).toNodes(), fill = null,
            stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
        )
    }
    return b.build()
}

private fun lucideFilled(name: String, fill: List<String>, strokes: List<String> = emptyList(), evenOdd: Boolean = false): ImageVector {
    val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
    fill.forEach { d ->
        b.addPath(
            pathData = PathParser().parsePathString(d).toNodes(), fill = SolidColor(Color.Black),
            pathFillType = if (evenOdd && d.contains(" M")) androidx.compose.ui.graphics.PathFillType.EvenOdd else androidx.compose.ui.graphics.PathFillType.NonZero,
            stroke = if (evenOdd) null else SolidColor(Color.Black), strokeLineWidth = 1.2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
        )
    }
    strokes.forEach { d ->
        b.addPath(
            pathData = PathParser().parsePathString(d).toNodes(), fill = null,
            stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
        )
    }
    return b.build()
}

object Ti {
    val LuClapperboardFilled by lazy {
        lucideFilled(
            "clapperboard-filled",
            listOf(
                "M20.2 6 3 11l-.9-2.4c-.3-1.1.3-2.2 1.3-2.5l13.5-4c1.1-.3 2.2.3 2.5 1.3Z M6.9 4.74 L10 8.64 L8.6 9.76 L5.5 5.86 Z M13.11 2.85 L16.21 6.85 L14.79 7.95 L11.69 3.95 Z",
                "M3 12.4h18v6.6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z"
            ),
            evenOdd = true
        )
    }
    val LuSparklesFilled by lazy {
        lucideFilled(
            "sparkles-filled",
            listOf("M9.937 15.5A2 2 0 0 0 8.5 14.063l-6.135-1.582a.5.5 0 0 1 0-.962L8.5 9.936A2 2 0 0 0 9.937 8.5l1.582-6.135a.5.5 0 0 1 .963 0L14.063 8.5A2 2 0 0 0 15.5 9.937l6.135 1.581a.5.5 0 0 1 0 .964L15.5 14.063a2 2 0 0 0-1.437 1.437l-1.582 6.135a.5.5 0 0 1-.963 0z"),
            listOf("M20 3v4", "M22 5h-4", "M4 17v2", "M5 18H3")
        )
    }
    val LuTvFilled by lazy {
        lucideFilled("tv-filled", listOf("M4 7h16a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2z"), listOf("m17 2-5 5-5-5"))
    }

    val LuClapperboard by lazy {
        lucide("clapperboard", "M20.2 6 3 11l-.9-2.4c-.3-1.1.3-2.2 1.3-2.5l13.5-4c1.1-.3 2.2.3 2.5 1.3Z", "m6.2 5.3 3.1 3.9", "m12.4 3.4 3.1 4", "M3 11h18v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z")
    }
    val LuSparkles by lazy {
        lucide("sparkles", "M9.937 15.5A2 2 0 0 0 8.5 14.063l-6.135-1.582a.5.5 0 0 1 0-.962L8.5 9.936A2 2 0 0 0 9.937 8.5l1.582-6.135a.5.5 0 0 1 .963 0L14.063 8.5A2 2 0 0 0 15.5 9.937l6.135 1.581a.5.5 0 0 1 0 .964L15.5 14.063a2 2 0 0 0-1.437 1.437l-1.582 6.135a.5.5 0 0 1-.963 0z", "M20 3v4", "M22 5h-4", "M4 17v2", "M5 18H3")
    }
    val LuTv by lazy { lucide("tv", "m17 2-5 5-5-5", "M4 7h16a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2z") }
    val LuBook by lazy { lucide("book-open", "M12 7v14", "M3 18a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1h5a4 4 0 0 1 4 4 4 4 0 0 1 4-4h5a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1h-6a3 3 0 0 0-3 3 3 3 0 0 0-3-3z") }
    val LuBookFilled by lazy { tablerSolid("book-solid", "M3 4a1 1 0 0 1 1-1h4a4 4 0 0 1 3 1.35V21a3.6 3.6 0 0 0-2.4-1H4a1 1 0 0 1-1-1z", "M21 4a1 1 0 0 0-1-1h-4a4 4 0 0 0-3 1.35V21a3.6 3.6 0 0 1 2.4-1H20a1 1 0 0 0 1-1z") }
    val LuUserRound by lazy { lucide("user-round", "M12 3a5 5 0 1 0 0 10a5 5 0 1 0 0-10", "M20 21a8 8 0 0 0-16 0") }

    // ── Navigation bar tabs (Movies / Anime / Manga) ──
    val MovieFilled by lazy {
        tablerSolid("movie-filled",
            "M3 6a3 3 0 0 1 3 -3h1v4h-4v-1zm4 3v2h-4v-2h4zm0 4v2h-4v-2h4zm0 4v4h-1a3 3 0 0 1 -3 -3v-1h4zm2 -14h6v8h-6v-8zm6 10v8h-6v-8h6zm2 -10h1a3 3 0 0 1 3 3v1h-4v-4zm4 6v2h-4v-2h4zm0 4v2h-4v-2h4zm0 4v1a3 3 0 0 1 -3 3h-1v-4h4z"
        )
    }
    val SparklesFilled by lazy {
        tablerSolid("sparkles-filled",
            "M16 19a1 1 0 0 1 0 -2a1 1 0 0 0 1 -1c0 -1.333 2 -1.333 2 0a1 1 0 0 0 1 1c1.333 0 1.333 2 0 2a1 1 0 0 0 -1 1c0 1.333 -2 1.333 -2 0a1 1 0 0 0 -1 -1",
            "M3 11a5 5 0 0 0 5 -5c0 -1.333 2 -1.333 2 0a5 5 0 0 0 5 5c1.333 0 1.333 2 0 2a5 5 0 0 0 -5 5a1 1 0 0 1 -2 0a5 5 0 0 0 -5 -5c-1.333 0 -1.333 -2 0 -2",
            "M16 7a1 1 0 0 1 0 -2a1 1 0 0 0 1 -1c0 -1.333 2 -1.333 2 0a1 1 0 0 0 1 1c1.333 0 1.333 2 0 2a1 1 0 0 0 -1 1c0 1.333 -2 1.333 -2 0a1 1 0 0 0 -1 -1"
        )
    }
    val Book by lazy {
        tabler("book",
            "M3 19a9 9 0 0 1 9 0a9 9 0 0 1 9 0",
            "M3 6a9 9 0 0 1 9 0a9 9 0 0 1 9 0",
            "M3 6l0 13",
            "M12 6l0 13",
            "M21 6l0 13"
        )
    }
    val BookFilled by lazy {
        tablerSolid("book-filled",
            "M21.5 5.134a1 1 0 0 1 .493 .748l.007 .118v13a1 1 0 0 1 -1.5 .866a8 8 0 0 0 -7.5 -.266v-15.174a10 10 0 0 1 8.5 .708m-10.5 -.707l.001 15.174a8 8 0 0 0 -7.234 .117l-.327 .18l-.103 .044l-.049 .016l-.11 .026l-.061 .01l-.117 .006h-.042l-.11 -.012l-.077 -.014l-.108 -.032l-.126 -.056l-.095 -.056l-.089 -.067l-.06 -.056l-.073 -.082l-.064 -.089l-.022 -.036l-.032 -.06l-.044 -.103l-.016 -.049l-.026 -.11l-.01 -.061l-.004 -.049l-.002 -13.068a1 1 0 0 1 .5 -.866a10 10 0 0 1 8.5 -.707"
        )
    }

    val Download by lazy { tabler("download",
            "M4 17v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2 -2v-2",
            "M7 11l5 5l5 -5",
            "M12 4l0 12"
        ) }


    val NavMovie by lazy {
        tabler("video",
            "M15 10l4.553 -2.276a1 1 0 0 1 1.447 .894v6.764a1 1 0 0 1 -1.447 .894l-4.553 -2.276v-4",
            "M3 8a2 2 0 0 1 2 -2h8a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-8a2 2 0 0 1 -2 -2l0 -8"
        )
    }
    val NavMovieSolid by lazy {
        tablerSolid("video-filled",
            "M20.117 7.625a1 1 0 0 0 -.564 .1l-4.553 2.275v4l4.553 2.275a1 1 0 0 0 1.447 -.892v-6.766a1 1 0 0 0 -.883 -.992z",
            "M5 5c-1.645 0 -3 1.355 -3 3v8c0 1.645 1.355 3 3 3h8c1.645 0 3 -1.355 3 -3v-8c0 -1.645 -1.355 -3 -3 -3z"
        )
    }
    val NavAnime by lazy {
        tabler("mickey",
            "M5.5 3a3.5 3.5 0 0 1 3.25 4.8a7.017 7.017 0 0 0 -2.424 2.1a3.5 3.5 0 1 1 -.826 -6.9",
            "M18.5 3a3.5 3.5 0 1 1 -.826 6.902a7.013 7.013 0 0 0 -2.424 -2.103a3.5 3.5 0 0 1 3.25 -4.799",
            "M5 14a7 7 0 1 0 14 0a7 7 0 1 0 -14 0"
        )
    }
    val NavAnimeSolid by lazy {
        tablerSolid("mickey-filled",
            "M18.501 2a4.5 4.5 0 0 1 .878 8.913a8 8 0 1 1 -15.374 3.372l-.005 -.285l.005 -.285a7.991 7.991 0 0 1 .615 -2.803a4.5 4.5 0 0 1 -3.187 -6.348a4.505 4.505 0 0 1 3.596 -2.539l.225 -.018l.281 -.007l.244 .009a4.5 4.5 0 0 1 4.215 4.247a8.001 8.001 0 0 1 4.013 0a4.5 4.5 0 0 1 4.493 -4.256z"
        )
    }
    val NavTv by lazy {
        tabler("device-tv-old",
            "M3 9a2 2 0 0 1 2 -2h14a2 2 0 0 1 2 2v9a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2l0 -9",
            "M16 3l-4 4l-4 -4",
            "M15 7v13",
            "M18 15v.01",
            "M18 12v.01"
        )
    }
    val NavTvSolid by lazy {
        tablerSolid(
            "device-tv-old-filled",
            "M8.707 2.293l3.293 3.292l3.293 -3.292a1 1 0 0 1 1.32 -.083l.094 .083a1 1 0 0 1 0 1.414l-2.293 2.293h4.586a3 3 0 0 1 3 3v9a3 3 0 0 1 -3 3h-14a3 3 0 0 1 -3 -3v-9a3 3 0 0 1 3 -3h4.585l-2.292 -2.293a1 1 0 0 1 1.414 -1.414m10.293 5.707h-2a1 1 0 0 0 -1 1v9a1 1 0 0 0 1 1h2a1 1 0 0 0 1 -1v-9a1 1 0 0 0 -1 -1",
            "M18 14a1 1 0 0 1 .993 .883l.007 .127a1 1 0 0 1 -1.993 .117l-.007 -.127a1 1 0 0 1 1 -1",
            "M18 11a1 1 0 0 1 .993 .883l.007 .127a1 1 0 0 1 -1.993 .117l-.007 -.127a1 1 0 0 1 1 -1"
        )
    }

    val ArrowLeft by lazy { tabler("arrow-left",
            "M5 12l14 0",
            "M5 12l6 6",
            "M5 12l6 -6"
        ) }
    val ChevronRight by lazy { tabler("chevron-right",
            "M9 6l6 6l-6 6"
        ) }
    val ChevronDown by lazy { tabler("chevron-down",
            "M6 9l6 6l6 -6"
        ) }
    val Maximize by lazy { tabler("maximize",
            "M4 8v-2a2 2 0 0 1 2 -2h2",
            "M4 16v2a2 2 0 0 0 2 2h2",
            "M16 4h2a2 2 0 0 1 2 2v2",
            "M16 20h2a2 2 0 0 0 2 -2v-2"
        ) }
    val Minimize by lazy { tabler("minimize",
            "M15 19v-2a2 2 0 0 1 2 -2h2",
            "M15 5v2a2 2 0 0 0 2 2h2",
            "M5 15h2a2 2 0 0 1 2 2v2",
            "M5 9h2a2 2 0 0 0 2 -2v-2"
        ) }
    val DotsHorizontal by lazy { tabler("dots",
            "M4 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0",
            "M11 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0",
            "M18 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0"
        ) }
    val VolumeOn by lazy { tabler("volume",
            "M15 8a5 5 0 0 1 0 8",
            "M17.7 5a9 9 0 0 1 0 14",
            "M6 15h-2a1 1 0 0 1 -1 -1v-4a1 1 0 0 1 1 -1h2l3.5 -4.5a.8 .8 0 0 1 1.5 .5v14a.8 .8 0 0 1 -1.5 .5l-3.5 -4.5"
        ) }
    val VolumeOff by lazy { tabler("volume-3",
            "M6 15h-2a1 1 0 0 1 -1 -1v-4a1 1 0 0 1 1 -1h2l3.5 -4.5a.8 .8 0 0 1 1.5 .5v14a.8 .8 0 0 1 -1.5 .5l-3.5 -4.5",
            "M16 10l4 4m0 -4l-4 4"
        ) }
    val Minus by lazy { tabler("minus",
            "M5 12l14 0"
        ) }
    val Plus by lazy { tabler("plus",
            "M12 5l0 14",
            "M5 12l14 0"
        ) }
    val ExternalLink by lazy { tabler("external-link",
            "M12 6h-6a2 2 0 0 0 -2 2v10a2 2 0 0 0 2 2h10a2 2 0 0 0 2 -2v-6",
            "M11 13l9 -9",
            "M15 4h5v5"
        ) }
    val Check by lazy { tabler("check",
            "M5 12l5 5l10 -10"
        ) }
    val PictureInPicture by lazy {
        tabler(
            "picture-in-picture",
            "M11 19h-6a2 2 0 0 1 -2 -2v-10a2 2 0 0 1 2 -2h14a2 2 0 0 1 2 2v4",
            "M14 15a1 1 0 0 1 1 -1h5a1 1 0 0 1 1 1v3a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1l0 -3"
        )
    }
    val CalendarEvent by lazy {
        tabler(
            "calendar-event",
            "M4 7a2 2 0 0 1 2 -2h12a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2l0 -12",
            "M16 3l0 4",
            "M8 3l0 4",
            "M4 11l16 0",
            "M8 15h2v2h-2l0 -2"
        )
    }
    val World by lazy {
        tabler(
            "world",
            "M3 12a9 9 0 1 0 18 0a9 9 0 0 0 -18 0",
            "M3.6 9h16.8",
            "M3.6 15h16.8",
            "M11.5 3a17 17 0 0 0 0 18",
            "M12.5 3a17 17 0 0 1 0 18"
        )
    }
    val Language by lazy {
        tabler("language",
            "M9 6.371c0 4.418 -2.239 6.629 -5 6.629",
            "M4 6.371h7",
            "M5 9c0 2.144 2.252 3.908 6 4",
            "M12 20l4 -9l4 9",
            "M19.1 18h-6.2",
            "M6.694 3l.793 .582"
        )
    }
    val X by lazy { tabler("x",
            "M18 6l-12 12",
            "M6 6l12 12"
        ) }
    val Search by lazy { tabler("search",
            "M3 10a7 7 0 1 0 14 0a7 7 0 1 0 -14 0",
            "M21 21l-6 -6"
        ) }
    val Refresh by lazy {
        tabler("refresh",
            "M20 11a8.1 8.1 0 0 0 -15.5 -2m-.5 -4v4h4",
            "M4 13a8.1 8.1 0 0 0 15.5 2m.5 4v-4h-4"
        )
    }
    val Play by lazy { tabler("player-play-filled",
            "M7 4v16l13 -8l-13 -8",
            filled = true
        ) }
    val Star by lazy {
        tabler("star-filled",
            "M12 17.75l-6.172 3.245l1.179 -6.873l-5 -4.867l6.9 -1l3.086 -6.253l3.086 6.253l6.9 1l-5 4.867l1.179 6.873l-6.158 -3.245",
            filled = true
        )
    }
    val Bookmark by lazy { tabler("bookmark",
            "M18 7v14l-6 -4l-6 4v-14a4 4 0 0 1 4 -4h4a4 4 0 0 1 4 4"
        ) }
    val BookmarkFilled by lazy { tabler("bookmark-filled",
            "M18 7v14l-6 -4l-6 4v-14a4 4 0 0 1 4 -4h4a4 4 0 0 1 4 4",
            filled = true
        ) }
    val Movie by lazy {
        tabler(
            "movie",
            "M4 6a2 2 0 0 1 2 -2h12a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2l0 -12",
            "M8 4l0 16",
            "M16 4l0 16",
            "M4 8l4 0",
            "M4 16l4 0",
            "M4 12l16 0",
            "M16 8l4 0",
            "M16 16l4 0"
        )
    }
    val DeviceTv by lazy {
        tabler("device-tv",
            "M3 9a2 2 0 0 1 2 -2h14a2 2 0 0 1 2 2v9a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2l0 -9",
            "M16 3l-4 4l-4 -4"
        )
    }
    val DeviceMobile by lazy {
        tabler("device-mobile",
            "M6 5a2 2 0 0 1 2 -2h8a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-8a2 2 0 0 1 -2 -2v-14",
            "M11 4h2",
            "M12 17v.01"
        )
    }
    val Sparkles by lazy {
        tabler(
            "sparkles",
            "M16 18a2 2 0 0 1 2 2a2 2 0 0 1 2 -2a2 2 0 0 1 -2 -2a2 2 0 0 1 -2 2m0 -12a2 2 0 0 1 2 2a2 2 0 0 1 2 -2a2 2 0 0 1 -2 -2a2 2 0 0 1 -2 2m-7 12a6 6 0 0 1 6 -6a6 6 0 0 1 -6 -6a6 6 0 0 1 -6 6a6 6 0 0 1 6 6"
        )
    }
    val User by lazy { tabler("user",
            "M8 7a4 4 0 1 0 8 0a4 4 0 0 0 -8 0",
            "M6 21v-2a4 4 0 0 1 4 -4h4a4 4 0 0 1 4 4v2"
        ) }
    val InfoCircle by lazy { tabler("info-circle",
            "M3 12a9 9 0 1 0 18 0a9 9 0 0 0 -18 0",
            "M12 9h.01",
            "M11 12h1v4h1"
        ) }
    val Palette by lazy {
        tabler(
            "palette",
            "M12 21a9 9 0 0 1 0 -18c4.97 0 9 3.582 9 8c0 1.06 -.474 2.078 -1.318 2.828c-.844 .75 -1.989 1.172 -3.182 1.172h-2.5a2 2 0 0 0 -1 3.75a1.3 1.3 0 0 1 -1 2.25",
            "M7.5 10.5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0",
            "M11.5 7.5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0",
            "M15.5 10.5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0"
        )
    }
    val Puzzle by lazy {
        tabler(
            "puzzle",
            "M4 7h3a1 1 0 0 0 1 -1v-1a2 2 0 0 1 4 0v1a1 1 0 0 0 1 1h3a1 1 0 0 1 1 1v3a1 1 0 0 0 1 1h1a2 2 0 0 1 0 4h-1a1 1 0 0 0 -1 1v3a1 1 0 0 1 -1 1h-3a1 1 0 0 1 -1 -1v-1a2 2 0 0 0 -4 0v1a1 1 0 0 1 -1 1h-3a1 1 0 0 1 -1 -1v-3a1 1 0 0 1 1 -1h1a2 2 0 0 0 0 -4h-1a1 1 0 0 1 -1 -1v-3a1 1 0 0 1 1 -1"
        )
    }
    val Pencil by lazy { tabler("pencil",
            "M4 20h4l10.5 -10.5a2.828 2.828 0 1 0 -4 -4l-10.5 10.5v4",
            "M13.5 6.5l4 4"
        ) }
    val Photo by lazy {
        tabler(
            "photo",
            "M15 8h.01",
            "M3 6a3 3 0 0 1 3 -3h12a3 3 0 0 1 3 3v12a3 3 0 0 1 -3 3h-12a3 3 0 0 1 -3 -3v-12",
            "M3 16l5 -5c.928 -.893 2.072 -.893 3 0l5 5",
            "M14 14l1 -1c.928 -.893 2.072 -.893 3 0l3 3"
        )
    }
    val Typography by lazy { tabler("typography",
            "M4 20l3 0",
            "M14 20l7 0",
            "M6.9 15l6.9 0",
            "M10.2 6.3l5.8 13.7",
            "M5 20l6 -16l2 0l7 16"
        ) }
    val TextSize by lazy {
        tabler("text-size",
            "M3 7v-2h13v2",
            "M10 5v14",
            "M12 19h-4",
            "M15 13v-1h6v1",
            "M18 12v7",
            "M17 19h2"
        )
    }
    val Database by lazy {
        tabler(
            "database",
            "M4 6a8 3 0 1 0 16 0a8 3 0 1 0 -16 0",
            "M4 6v6a8 3 0 0 0 16 0v-6",
            "M4 12v6a8 3 0 0 0 16 0v-6"
        )
    }
    val Presentation by lazy {
        tabler(
            "presentation",
            "M3 4l18 0",
            "M4 4v10a2 2 0 0 0 2 2h12a2 2 0 0 0 2 -2v-10",
            "M12 16l0 4",
            "M9 20l6 0",
            "M8 12l3 -3l2 2l3 -3"
        )
    }
    val Share by lazy {
        tabler(
            "share",
            "M3 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
            "M15 6a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
            "M15 18a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
            "M8.7 10.7l6.6 -3.4",
            "M8.7 13.3l6.6 3.4"
        )
    }
    val Adjustments by lazy {
        tabler(
            "adjustments-horizontal",
            "M12 6a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
            "M4 6l8 0",
            "M16 6l4 0",
            "M6 12a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
            "M4 12l2 0",
            "M10 12l10 0",
            "M15 18a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
            "M4 18l11 0",
            "M19 18l1 0"
        )
    }
    val Bolt by lazy { tabler("bolt",
            "M13 3l0 7l6 0l-8 11l0 -7l-6 0l8 -11"
        ) }
    val Bell by lazy {
        tabler("bell",
            "M10 5a2 2 0 1 1 4 0a7 7 0 0 1 4 6v3a4 4 0 0 0 2 3h-16a4 4 0 0 0 2 -3v-3a7 7 0 0 1 4 -6",
            "M9 17v1a3 3 0 0 0 6 0v-1"
        )
    }
    val Stack by lazy { tabler("stack-2",
            "M12 4l-8 4l8 4l8 -4l-8 -4",
            "M4 12l8 4l8 -4",
            "M4 16l8 4l8 -4"
        ) }
    val History by lazy { tabler("history",
            "M12 8l0 4l2 2",
            "M3.05 11a9 9 0 1 1 .5 4m-.5 5v-5h5"
        ) }
    val LayoutGrid by lazy {
        tabler(
            "layout-grid",
            "M4 5a1 1 0 0 1 1 -1h4a1 1 0 0 1 1 1v4a1 1 0 0 1 -1 1h-4a1 1 0 0 1 -1 -1l0 -4",
            "M14 5a1 1 0 0 1 1 -1h4a1 1 0 0 1 1 1v4a1 1 0 0 1 -1 1h-4a1 1 0 0 1 -1 -1l0 -4",
            "M4 15a1 1 0 0 1 1 -1h4a1 1 0 0 1 1 1v4a1 1 0 0 1 -1 1h-4a1 1 0 0 1 -1 -1l0 -4",
            "M14 15a1 1 0 0 1 1 -1h4a1 1 0 0 1 1 1v4a1 1 0 0 1 -1 1h-4a1 1 0 0 1 -1 -1l0 -4"
        )
    }
    val ListCheck by lazy {
        tabler(
            "list-check",
            "M3.5 5.5l1.5 1.5l2.5 -2.5",
            "M3.5 11.5l1.5 1.5l2.5 -2.5",
            "M3.5 17.5l1.5 1.5l2.5 -2.5",
            "M11 6l9 0",
            "M11 12l9 0",
            "M11 18l9 0"
        )
    }
    val Heart by lazy { tabler("heart",
            "M19.5 12.572l-7.5 7.428l-7.5 -7.428a5 5 0 1 1 7.5 -6.566a5 5 0 1 1 7.5 6.572"
        ) }
    val Trash by lazy {
        tabler(
            "trash",
            "M4 7l16 0",
            "M10 11l0 6",
            "M14 11l0 6",
            "M5 7l1 12a2 2 0 0 0 2 2h8a2 2 0 0 0 2 -2l1 -12",
            "M9 7v-3a1 1 0 0 1 1 -1h4a1 1 0 0 1 1 1v3"
        )
    }
    val Moon by lazy { tabler("moon",
            "M12 3c.132 0 .263 0 .393 0a7.5 7.5 0 0 0 7.92 12.446a9 9 0 1 1 -8.313 -12.454l0 .008"
        ) }
    val Category by lazy {
        tabler("category",
            "M4 4h6v6h-6l0 -6",
            "M14 4h6v6h-6l0 -6",
            "M4 14h6v6h-6l0 -6",
            "M14 17a3 3 0 1 0 6 0a3 3 0 1 0 -6 0"
        )
    }
    val AspectRatio by lazy {
        tabler(
            "aspect-ratio",
            "M3 7a2 2 0 0 1 2 -2h14a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-10",
            "M7 12v-3h3",
            "M17 12v3h-3"
        )
    }
    val Tag by lazy {
        tabler(
            "tag",
            "M6.5 7.5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0",
            "M3 6v5.172a2 2 0 0 0 .586 1.414l7.71 7.71a2.41 2.41 0 0 0 3.408 0l5.592 -5.592a2.41 2.41 0 0 0 0 -3.408l-7.71 -7.71a2 2 0 0 0 -1.414 -.586h-5.172a3 3 0 0 0 -3 3"
        )
    }

    // ── Player icons ──
    // Fill only: a stroke on top of the bars would close the gap between them.
    val Pause by lazy {
        tablerSolid(
            "player-pause-filled",
            "M9 4h-2a2 2 0 0 0 -2 2v12a2 2 0 0 0 2 2h2a2 2 0 0 0 2 -2v-12a2 2 0 0 0 -2 -2z",
            "M17 4h-2a2 2 0 0 0 -2 2v12a2 2 0 0 0 2 2h2a2 2 0 0 0 2 -2v-12a2 2 0 0 0 -2 -2z"
        )
    }
    val SkipNext by lazy {
        tablerSolid("player-skip-forward-filled",
            "M3 5v14a1 1 0 0 0 1.504 .864l12 -7a1 1 0 0 0 0 -1.728l-12 -7a1 1 0 0 0 -1.504 .864z",
            "M20 4a1 1 0 0 1 .993 .883l.007 .117v14a1 1 0 0 1 -1.993 .117l-.007 -.117v-14a1 1 0 0 1 1 -1z"
        )
    }
    val SkipPrevious by lazy {
        tablerSolid("player-skip-back-filled",
            "M19.496 4.136l-12 7a1 1 0 0 0 0 1.728l12 7a1 1 0 0 0 1.504 -.864v-14a1 1 0 0 0 -1.504 -.864z",
            "M4 4a1 1 0 0 1 .993 .883l.007 .117v14a1 1 0 0 1 -1.993 .117l-.007 -.117v-14a1 1 0 0 1 1 -1z"
        )
    }
    val RotateCw by lazy { tabler("rotate-clockwise",
            "M4.05 11a8 8 0 1 1 .5 4m-.5 5v-5h5"
        ) }
    val Lock by lazy {
        tabler(
            "lock",
            "M5 13a2 2 0 0 1 2 -2h10a2 2 0 0 1 2 2v6a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-6",
            "M11 16a1 1 0 1 0 2 0a1 1 0 0 0 -2 0",
            "M8 11v-4a4 4 0 1 1 8 0v4"
        )
    }
    val LockOpen by lazy {
        tabler(
            "lock-open",
            "M5 13a2 2 0 0 1 2 -2h10a2 2 0 0 1 2 2v6a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2l0 -6",
            "M11 16a1 1 0 1 0 2 0a1 1 0 1 0 -2 0",
            "M8 11v-5a4 4 0 0 1 8 0"
        )
    }
    val Captions by lazy {
        tabler(
            "badge-cc",
            "M3 7a2 2 0 0 1 2 -2h14a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-10",
            "M10 10.5a1.5 1.5 0 0 0 -3 0v3a1.5 1.5 0 0 0 3 0",
            "M17 10.5a1.5 1.5 0 0 0 -3 0v3a1.5 1.5 0 0 0 3 0"
        )
    }
    val Headphones by lazy {
        tabler(
            "headphones",
            "M4 15a2 2 0 0 1 2 -2h1a2 2 0 0 1 2 2v3a2 2 0 0 1 -2 2h-1a2 2 0 0 1 -2 -2l0 -3",
            "M15 15a2 2 0 0 1 2 -2h1a2 2 0 0 1 2 2v3a2 2 0 0 1 -2 2h-1a2 2 0 0 1 -2 -2l0 -3",
            "M4 15v-3a8 8 0 0 1 16 0v3"
        )
    }
    val Sun by lazy {
        tabler(
            "sun",
            "M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0",
            "M3 12h1m8 -9v1m8 8h1m-9 8v1m-6.4 -15.4l.7 .7m12.1 -.7l-.7 .7m0 11.4l.7 .7m-12.1 -.7l-.7 .7"
        )
    }
    val Server by lazy {
        tabler(
            "server",
            "M3 7a3 3 0 0 1 3 -3h12a3 3 0 0 1 3 3v2a3 3 0 0 1 -3 3h-12a3 3 0 0 1 -3 -3v-2",
            "M3 15a3 3 0 0 1 3 -3h12a3 3 0 0 1 3 3v2a3 3 0 0 1 -3 3h-12a3 3 0 0 1 -3 -3l0 -2",
            "M7 8l0 .01",
            "M7 16l0 .01"
        )
    }
    val ChevronsLeft by lazy { tabler("chevrons-left",
            "M11 7l-5 5l5 5",
            "M17 7l-5 5l5 5"
        ) }
    val ChevronsRight by lazy { tabler("chevrons-right",
            "M7 7l5 5l-5 5",
            "M13 7l5 5l-5 5"
        ) }
    val PlayerForward by lazy { tabler("player-track-next",
            "M3 5v14l8 -7l-8 -7",
            "M14 5v14l8 -7l-8 -7"
        ) }
    val Clock by lazy { tabler("clock",
            "M3 12a9 9 0 1 0 18 0a9 9 0 0 0 -18 0",
            "M12 7v5l3 3"
        ) }
    val Gauge by lazy {
        tabler(
            "gauge",
            "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0",
            "M11 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0",
            "M13.41 10.59l2.59 -2.59",
            "M7 12a5 5 0 0 1 5 -5"
        )
    }
}
