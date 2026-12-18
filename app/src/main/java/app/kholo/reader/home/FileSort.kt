package app.kholo.reader.home

import androidx.annotation.StringRes
import app.kholo.reader.R
import app.kholo.reader.recents.RecentFile

/** Recent list ka order. Sirf is session ke liye yaad rehta hai. */
enum class FileSort(@param:StringRes val label: Int) {
    Newest(R.string.sort_newest),
    Name(R.string.sort_name),
    Size(R.string.sort_size),
}

internal fun sortedFiles(files: List<RecentFile>, sort: FileSort): List<RecentFile> = when (sort) {
    FileSort.Newest -> files
    FileSort.Name -> files.sortedBy { it.name.lowercase() }
    FileSort.Size -> files.sortedByDescending { it.size }
}
