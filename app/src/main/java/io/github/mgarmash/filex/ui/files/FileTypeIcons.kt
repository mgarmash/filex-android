package io.github.mgarmash.filex.ui.files

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.mgarmash.filex.open.FileTypeFamily

fun fileTypeIcon(family: FileTypeFamily): ImageVector = when (family) {
    FileTypeFamily.IMAGE -> Icons.Default.Image
    FileTypeFamily.VIDEO -> Icons.Default.Movie
    FileTypeFamily.AUDIO -> Icons.Default.AudioFile
    FileTypeFamily.PDF -> Icons.Default.PictureAsPdf
    FileTypeFamily.TEXT_DOCUMENT -> Icons.Default.Description
    FileTypeFamily.MARKDOWN -> Icons.Default.Description
    FileTypeFamily.SPREADSHEET -> Icons.Default.TableChart
    FileTypeFamily.PRESENTATION -> Icons.Default.Slideshow
    FileTypeFamily.ARCHIVE -> Icons.Default.Archive
    FileTypeFamily.CODE -> Icons.Default.Code
    FileTypeFamily.APK -> Icons.Default.Android
    FileTypeFamily.UNKNOWN -> Icons.AutoMirrored.Filled.InsertDriveFile
}
