package io.github.sudantha1.nexus.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Custom lightweight geometric vector icons — zero 25MB material-icons-extended bloat.
 */
object NexusIcons {

    private fun icon(
        name: String,
        build: ImageVector.Builder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply(build).build()

    val ArrowBack: ImageVector by lazy {
        icon("ArrowBack") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(19f, 12f)
                lineTo(5f, 12f)
                moveTo(11f, 18f)
                lineTo(5f, 12f)
                lineTo(11f, 6f)
            }
        }
    }

    val ArrowForward: ImageVector by lazy {
        icon("ArrowForward") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(5f, 12f)
                lineTo(19f, 12f)
                moveTo(13f, 6f)
                lineTo(19f, 12f)
                lineTo(13f, 18f)
            }
        }
    }

    val Reload: ImageVector by lazy {
        icon("Reload") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(20f, 11f)
                arcTo(8f, 8f, 0f, true, false, 18f, 17.3f)
                moveTo(20f, 6f)
                lineTo(20f, 11f)
                lineTo(15f, 11f)
            }
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(6f, 6f)
                lineTo(18f, 18f)
                moveTo(18f, 6f)
                lineTo(6f, 18f)
            }
        }
    }

    val Add: ImageVector by lazy {
        icon("Add") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(12f, 5f)
                lineTo(12f, 19f)
                moveTo(5f, 12f)
                lineTo(19f, 12f)
            }
        }
    }

    val ShieldLock: ImageVector by lazy {
        icon("ShieldLock") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 3f)
                lineTo(19f, 6f)
                lineTo(19f, 11.5f)
                quadTo(19f, 17.5f, 12f, 21f)
                quadTo(5f, 17.5f, 5f, 11.5f)
                lineTo(5f, 6f)
                close()
                moveTo(9.5f, 12f)
                lineTo(11.2f, 13.7f)
                lineTo(14.8f, 10.1f)
            }
        }
    }

    val Warning: ImageVector by lazy {
        icon("Warning") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 3.5f)
                lineTo(21f, 19.5f)
                lineTo(3f, 19.5f)
                close()
                moveTo(12f, 9.5f)
                lineTo(12f, 13.8f)
                moveTo(12f, 16.8f)
                lineTo(12.01f, 16.8f)
            }
        }
    }

    val MoreVert: ImageVector by lazy {
        icon("MoreVert") {
            path(fill = SolidColor(Color.White), pathFillType = PathFillType.NonZero) {
                moveTo(12f, 6.5f)
                arcTo(1.5f, 1.5f, 0f, true, true, 11.99f, 6.5f)
                close()
                moveTo(12f, 12f)
                arcTo(1.5f, 1.5f, 0f, true, true, 11.99f, 12f)
                close()
                moveTo(12f, 17.5f)
                arcTo(1.5f, 1.5f, 0f, true, true, 11.99f, 17.5f)
                close()
            }
        }
    }

    val Search: ImageVector by lazy {
        icon("Search") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(11f, 4f)
                arcTo(7f, 7f, 0f, true, true, 10.99f, 4f)
                moveTo(16.2f, 16.2f)
                lineTo(20f, 20f)
            }
        }
    }

    val ChevronUp: ImageVector by lazy {
        icon("ChevronUp") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(6f, 15f)
                lineTo(12f, 9f)
                lineTo(18f, 15f)
            }
        }
    }

    val ChevronDown: ImageVector by lazy {
        icon("ChevronDown") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(6f, 9f)
                lineTo(12f, 15f)
                lineTo(18f, 9f)
            }
        }
    }

    val Play: ImageVector by lazy {
        icon("Play") {
            path(fill = SolidColor(Color.White)) {
                moveTo(8f, 5.2f)
                lineTo(19f, 12f)
                lineTo(8f, 18.8f)
                close()
            }
        }
    }

    val Pause: ImageVector by lazy {
        icon("Pause") {
            path(fill = SolidColor(Color.White)) {
                moveTo(6.5f, 5f)
                horizontalLineTo(10.5f)
                verticalLineTo(19f)
                horizontalLineTo(6.5f)
                close()
                moveTo(13.5f, 5f)
                horizontalLineTo(17.5f)
                verticalLineTo(19f)
                horizontalLineTo(13.5f)
                close()
            }
        }
    }

    val ExternalPlayer: ImageVector by lazy {
        icon("ExternalPlayer") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4f, 6f)
                horizontalLineTo(20f)
                verticalLineTo(18f)
                horizontalLineTo(4f)
                close()
                moveTo(10f, 9.5f)
                lineTo(15f, 12f)
                lineTo(10f, 14.5f)
                close()
            }
        }
    }

    val Pip: ImageVector by lazy {
        icon("Pip") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(3f, 5f)
                horizontalLineTo(21f)
                verticalLineTo(19f)
                horizontalLineTo(3f)
                close()
                moveTo(12f, 12f)
                horizontalLineTo(19f)
                verticalLineTo(17f)
                horizontalLineTo(12f)
                close()
            }
        }
    }

    val Reader: ImageVector by lazy {
        icon("Reader") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(5f, 6f)
                horizontalLineTo(19f)
                moveTo(5f, 10f)
                horizontalLineTo(19f)
                moveTo(5f, 14f)
                horizontalLineTo(16f)
                moveTo(5f, 18f)
                horizontalLineTo(13f)
            }
        }
    }

    val Download: ImageVector by lazy {
        icon("Download") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 4f)
                lineTo(12f, 15f)
                moveTo(7.5f, 10.8f)
                lineTo(12f, 15.3f)
                lineTo(16.5f, 10.8f)
                moveTo(5f, 19f)
                horizontalLineTo(19f)
            }
        }
    }

    val Bookmark: ImageVector by lazy {
        icon("Bookmark") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(6f, 4f)
                horizontalLineTo(18f)
                verticalLineTo(20f)
                lineTo(12f, 15.5f)
                lineTo(6f, 20f)
                close()
            }
        }
    }

    val BookmarkFilled: ImageVector by lazy {
        icon("BookmarkFilled") {
            path(fill = SolidColor(Color.White)) {
                moveTo(6f, 4f)
                horizontalLineTo(18f)
                verticalLineTo(20f)
                lineTo(12f, 15.5f)
                lineTo(6f, 20f)
                close()
            }
        }
    }

    val SplitPane: ImageVector by lazy {
        icon("SplitPane") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(3f, 5f)
                horizontalLineTo(21f)
                verticalLineTo(19f)
                horizontalLineTo(3f)
                close()
                moveTo(12f, 5f)
                verticalLineTo(19f)
            }
        }
    }

    val Fullscreen: ImageVector by lazy {
        icon("Fullscreen") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4f, 9f)
                verticalLineTo(4f)
                horizontalLineTo(9f)
                moveTo(15f, 4f)
                horizontalLineTo(20f)
                verticalLineTo(9f)
                moveTo(20f, 15f)
                verticalLineTo(20f)
                horizontalLineTo(15f)
                moveTo(9f, 20f)
                horizontalLineTo(4f)
                verticalLineTo(15f)
            }
        }
    }

    val PanicWipe: ImageVector by lazy {
        icon("PanicWipe") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(13f, 3f)
                lineTo(5f, 14f)
                horizontalLineTo(12f)
                lineTo(11f, 21f)
                lineTo(19f, 10f)
                horizontalLineTo(12f)
                close()
            }
        }
    }

    val Terminal: ImageVector by lazy {
        icon("Terminal") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4f, 7f)
                lineTo(10f, 12f)
                lineTo(4f, 17f)
                moveTo(12f, 17f)
                horizontalLineTo(20f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        icon("Settings") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(4f, 7f)
                horizontalLineTo(20f)
                moveTo(4f, 12f)
                horizontalLineTo(20f)
                moveTo(4f, 17f)
                horizontalLineTo(20f)
                moveTo(8f, 5f)
                verticalLineTo(9f)
                moveTo(15f, 10f)
                verticalLineTo(14f)
                moveTo(10f, 15f)
                verticalLineTo(19f)
            }
        }
    }

    val Trash: ImageVector by lazy {
        icon("Trash") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(5f, 7f)
                horizontalLineTo(19f)
                moveTo(9f, 7f)
                verticalLineTo(4.5f)
                horizontalLineTo(15f)
                verticalLineTo(7f)
                moveTo(7f, 7f)
                lineTo(8f, 19.5f)
                horizontalLineTo(16f)
                lineTo(17f, 7f)
            }
        }
    }

    val Share: ImageVector by lazy {
        icon("Share") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(16f, 8f)
                lineTo(8f, 12f)
                lineTo(16f, 16f)
                moveTo(18f, 6.5f)
                arcTo(2f, 2f, 0f, true, true, 17.99f, 6.5f)
                moveTo(6f, 12f)
                arcTo(2f, 2f, 0f, true, true, 5.99f, 12f)
                moveTo(18f, 17.5f)
                arcTo(2f, 2f, 0f, true, true, 17.99f, 17.5f)
            }
        }
    }

    val Archive: ImageVector by lazy {
        icon("Archive") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4f, 5f)
                horizontalLineTo(20f)
                verticalLineTo(9f)
                horizontalLineTo(4f)
                close()
                moveTo(5.5f, 9f)
                verticalLineTo(19f)
                horizontalLineTo(18.5f)
                verticalLineTo(9f)
                moveTo(10f, 13f)
                horizontalLineTo(14f)
            }
        }
    }
}
