package si.valplayer.music

private val artFolders = listOf("covers","cover","artwork","scans","images","art")
private val front = Regex("""(?:^|[^a-z])(?:front|cover|albumart)(?:[^a-z]|$)""")
private val otherSide = Regex("""(?:^|[^a-z])(?:back|rear|disc|cd|tray|inside|inlay)(?:[^a-z]|$)""")

// Paths have already been normalized by the scanner.
internal fun coverPath(dir: String, album: String, images: Map<String,List<String>>): String? {
    val paths = images[dir].orEmpty() + artFolders.flatMap { images["$dir/$it"].orEmpty() }
    val names = listOf("front","cover","folder","albumart","album","front cover",album.lowercase())
    return paths.mapNotNull { path ->
        val name = path.substringAfterLast('/').substringBeforeLast('.')
        val priority = when {
            name in names -> 0
            otherSide.containsMatchIn(name) -> return@mapNotNull null
            front.containsMatchIn(name) -> 1
            name == "01" || name == "1" || name == "001" -> 2
            paths.size == 1 -> 3
            else -> return@mapNotNull null
        }
        path to priority
    }.minWithOrNull(compareBy({ it.second }, { it.first.substringBeforeLast('/') != dir }, { it.first }))?.first
}
